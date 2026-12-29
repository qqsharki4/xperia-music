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
_PLACES = ("ui_home", "ui_stats", "ui_player", "ui_mini", "ui_overlay")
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
        self.dirty, self.lock, self.shown = set(), threading.Lock(), set()
        plugin._host_refresh = self.refresh
        self.queue = queue.Queue(maxsize=500)
        self.thread = threading.Thread(target=self._loop, name="plugin-" + plugin.id, daemon=True)
        self.thread.start()

    def post(self, method, *args):
        try:
            self.queue.put_nowait((method, args))
        except queue.Full:
            self.bridge.log(self.plugin.id, "Плагин завис, событие %s пропущено" % method)

    def places(self):
        own = [p for p in _PLACES if getattr(self.plugin, p, None)]
        return own + [p for p in self.shown if p not in own]

    def refresh(self, places=()):
        """Несколько просьб подряд рисуют место один раз."""
        for place in places or self.places():
            with self.lock:
                if place in self.dirty:
                    continue
                self.dirty.add(place)
            self.post("_draw", place)

    def _draw(self, place):
        with self.lock:
            self.dirty.discard(place)
        try:
            self.plugin._render(place)
        except Exception:
            # Сломанный экран не должен оставить человека без плеера
            self.bridge.show(self.plugin.id, place, 0, "")
            raise

    def _call(self, place, version, key, args):
        handler = self.plugin._handler(place, version, key)
        if handler:
            handler(*args)
            self.refresh((place,))

    def _loop(self):
        while True:
            try:
                method, args = self.queue.get(timeout=30)
            except queue.Empty:
                method, args = "_flush", ()
            if method is None:
                return
            try:
                getattr(self if method in ("_draw", "_call") else self.plugin, method)(*args)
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
    runner.refresh()
    buttons = [dict(b.describe(plugin), icon=b.icon) for b in list(plugin.menu) + list(plugin.screens)]
    bridge.ready(info["id"], json.dumps(buttons, ensure_ascii=False), bool(plugin.on_lyrics))


def unload(plugin_id):
    runner = _running.pop(plugin_id, None)
    if runner:
        runner.post("on_unload")
        runner.post(None)
        runner.bridge.gone(plugin_id)
        sys.modules.pop("xmusic_plugin_" + plugin_id, None)


def dispatch(event, data):
    data = json.loads(data)
    for runner in list(_running.values()):
        runner.post("on_" + event, xmusic.Track(data, runner.plugin.player))
        runner.refresh()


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


def refresh_all():
    for runner in list(_running.values()):
        runner.refresh()


def menu(plugin_id, method, track):
    runner = _running.get(plugin_id)
    if runner and any(b.key == method for b in runner.plugin.menu):
        runner.post(method, xmusic.Track(json.loads(track), runner.plugin.player))
        runner.refresh()


def screen(plugin_id, place, opened):
    """Открыли или закрыли экран плагина."""
    runner = _running.get(plugin_id)
    if runner and any(b.key == place for b in runner.plugin.screens):
        (runner.shown.add if opened else runner.shown.discard)(place)
        if opened:
            runner.refresh((place,))


def ui_event(plugin_id, place, version, key, value):
    runner = _running.get(plugin_id)
    if runner:
        runner.post("_call", place, version, key, () if value is None else (json.loads(value),))


def make_view(plugin_id, place, version, key, context):
    runner = _running.get(plugin_id)
    handler = runner and runner.plugin._handler(place, version, key)
    return handler(context) if handler else None


def lyrics(plugin_id, title, artist, seconds):
    """Вызывается из потока приложения, а не плагина: событие в очереди не должно задерживать текст."""
    runner = _running.get(plugin_id)
    if not runner or not runner.plugin.on_lyrics:
        return None
    try:
        found = runner.plugin.on_lyrics(title, artist, seconds)
        return str(found) if found else None
    except Exception:
        runner.bridge.log(plugin_id, traceback.format_exc())
        return None
