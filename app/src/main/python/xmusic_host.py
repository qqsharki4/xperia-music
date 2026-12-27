"""Загружает плагины и раздаёт им события. Вызывается из Kotlin (PluginHost)."""
import ast
import json
import queue
import re
import sys
import threading
import traceback
import types

import xmusic

_running = {}
_FIELDS = ("id", "name", "version", "author", "description")


def inspect_source(source):
    """Читает сведения о плагине, не запуская его код."""
    try:
        tree = ast.parse(source)
    except SyntaxError as e:
        raise ValueError("Ошибка в файле, строка %s: %s" % (e.lineno, e.msg))
    for node in tree.body:
        if not isinstance(node, ast.ClassDef):
            continue
        if not any((getattr(b, "id", None) or getattr(b, "attr", None)) == "Plugin" for b in node.bases):
            continue
        info = {"id": "", "name": "", "version": "1.0", "author": "", "description": ""}
        for item in node.body:
            if isinstance(item, ast.Assign) and isinstance(item.value, ast.Constant):
                for target in item.targets:
                    if getattr(target, "id", None) in _FIELDS:
                        info[target.id] = str(item.value.value)
        if not re.fullmatch(r"[a-z0-9_]{2,40}", info["id"]):
            raise ValueError("Нужен id: от 2 до 40 символов, строчные латинские буквы, цифры и _")
        info["name"] = info["name"] or info["id"]
        return json.dumps(info, ensure_ascii=False)
    raise ValueError("Это не плагин Xperia Music: нет класса, унаследованного от Plugin")


class _Runner:
    """У каждого плагина свой поток: зависший плагин не мешает ни музыке, ни остальным."""

    def __init__(self, plugin, bridge):
        self.plugin, self.bridge = plugin, bridge
        self.queue = queue.Queue(maxsize=500)
        self.thread = threading.Thread(target=self._loop, name="plugin-" + plugin.id, daemon=True)
        self.thread.start()

    def post(self, method, *args):
        try:
            self.queue.put_nowait((method, args))
        except queue.Full:
            self.bridge.log(self.plugin.id, "Плагин завис, событие %s пропущено" % method)

    def _loop(self):
        while True:
            try:
                method, args = self.queue.get(timeout=30)
            except queue.Empty:
                method, args = "_flush", ()
            if method is None:
                return
            try:
                getattr(self.plugin, method)(*args)
                if method != "_flush":
                    self.plugin._flush()
            except Exception:
                self.bridge.log(self.plugin.id, traceback.format_exc())


def load(source, folder, bridge):
    info = json.loads(inspect_source(source))
    unload(info["id"])
    module = types.ModuleType("xmusic_plugin_" + info["id"])
    sys.modules[module.__name__] = module
    exec(compile(source, info["id"] + ".py", "exec"), module.__dict__)
    cls = next(c for c in vars(module).values()
               if isinstance(c, type) and issubclass(c, xmusic.Plugin) and c.__module__ == module.__name__
               and c.id == info["id"])
    plugin = cls()
    plugin._attach(bridge, folder)
    runner = _Runner(plugin, bridge)
    _running[info["id"]] = runner
    runner.post("on_load")


def unload(plugin_id):
    runner = _running.pop(plugin_id, None)
    if runner:
        runner.post("on_unload")
        runner.post(None)
        sys.modules.pop("xmusic_plugin_" + plugin_id, None)


def dispatch(event, data):
    data = json.loads(data)
    for runner in list(_running.values()):
        runner.post("on_" + event, xmusic.Track(data))


def describe(plugin_id):
    runner = _running.get(plugin_id)
    if not runner:
        return "[]"
    return json.dumps([s.describe(runner.plugin) for s in runner.plugin.settings], ensure_ascii=False)


def set_value(plugin_id, key, value):
    runner = _running.get(plugin_id)
    if runner:
        value = json.loads(value)
        runner.plugin.set(key, value)
        runner.post("on_setting", key, value)


def press(plugin_id, method):
    runner = _running.get(plugin_id)
    if runner and any(s.kind == "button" and s.key == method for s in runner.plugin.settings):
        runner.post(method)
