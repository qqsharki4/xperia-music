"""API плагинов Xperia Music. Описание и примеры: PLUGINS.md в репозитории."""
import json
import os
import threading
import time
import urllib.error
import urllib.request

import xmusic_ui as ui

API_VERSION = 2


class Track:
    """Трек и сколько его слушали. Время в секундах, started_at в Unix-времени."""

    def __init__(self, data, player=None):
        self.title = data["title"]
        self.artist = data["artist"]
        self.duration = data["duration"]
        self.started_at = data.get("started_at", 0)
        self.listened = data.get("listened", 0)
        self.key = data.get("key", "")
        self._player = player

    def play(self):
        """Включить этот трек. Очередью становится вся музыка."""
        return self._player._track("play", self)

    def play_next(self): return self._player._track("next", self)
    def enqueue(self): return self._player._track("last", self)

    def to_dict(self):
        return {k: getattr(self, k) for k in ("title", "artist", "duration", "started_at", "listened")}

    def __repr__(self):
        return "Track(%r, %r)" % (self.artist, self.title)


class _Setting:
    kind = ""

    def __init__(self, key, title, default=None, hint=""):
        self.key, self.title, self.default, self.hint = key, title, default, hint

    def describe(self, plugin):
        return {"kind": self.kind, "key": self.key, "title": self.title, "hint": self.hint, "value": plugin.get(self.key)}


class Text(_Setting):
    kind = "text"

    def __init__(self, key, title, default="", hint=""):
        super().__init__(key, title, default, hint)


class Secret(Text):
    """Как Text, но на экране закрыт точками: токены и пароли."""
    kind = "secret"


class Switch(_Setting):
    kind = "switch"

    def __init__(self, key, title, default=False, hint=""):
        super().__init__(key, title, default, hint)


class Button(_Setting):
    """Кнопка. method это имя метода плагина, который вызовется по нажатию."""
    kind = "button"

    def __init__(self, title, method, hint=""):
        super().__init__(method, title, None, hint)


class MenuButton(_Setting):
    """Пункт в меню любого трека. method(track) вызовется по нажатию."""
    kind = "menu"

    def __init__(self, title, method, icon="extension"):
        super().__init__(method, title)
        self.icon = icon


class Screen(_Setting):
    """Свой экран. method() возвращает его содержимое из ui. Открывается со страницы плагина и через self.open(method)."""
    kind = "screen"

    def __init__(self, title, method, icon="extension", hint=""):
        super().__init__(method, title, None, hint)
        self.icon = icon


class Player:
    """Управление плеером."""

    def __init__(self, bridge):
        self._bridge = bridge

    def play(self): self._bridge.control("play")
    def pause(self): self._bridge.control("pause")
    def next(self): self._bridge.control("next")
    def previous(self): self._bridge.control("previous")

    def library(self):
        """Вся «моя музыка»: список словарей title, artist, duration, key."""
        return json.loads(str(self._bridge.library()))

    def tracks(self):
        """То же, но объектами Track: их можно включать."""
        return [Track(t, self) for t in self.library()]

    def queue(self):
        return [Track(t, self) for t in json.loads(str(self._bridge.queue()))]

    def now(self):
        """Что играет: Track с полями position (секунды), playing, index. None, если ничего."""
        data = json.loads(str(self._bridge.now()))
        if not data:
            return None
        track = Track(data, self)
        track.position, track.playing, track.index = data["position"], data["playing"], data["index"]
        return track

    def seek(self, seconds): self._bridge.control("seek:%s" % float(seconds))
    def speed(self, value): self._bridge.control("speed:%s" % float(value))
    def toggle(self): self._bridge.control("toggle")
    def _track(self, how, track): return bool(self._bridge.track(how, track.key))


class Plugin:
    id = ""
    name = ""
    version = "1.0"
    author = ""
    description = ""
    settings = []
    menu = []
    screens = []

    # Места в интерфейсе. Метод возвращает дерево из ui или None. После нажатий и событий плеера вызывается снова,
    # в остальных случаях просит self.refresh().
    ui_home = None      # карточка над списком музыки
    ui_stats = None     # карточка на экране статистики
    ui_player = None    # весь плеер вместо обычного
    ui_mini = None      # мини-плеер вместо обычного
    ui_overlay = None   # поверх всего приложения

    # on_lyrics(self, title, artist, seconds): вернуть LRC или простой текст. None: текста нет, искать как обычно
    on_lyrics = None

    # Эти методы переопределяет плагин. Они идут в своём потоке, сеть в них разрешена.
    def on_load(self): pass
    def on_unload(self): pass
    def on_start(self, track): pass
    def on_pause(self, track): pass
    def on_resume(self, track): pass
    def on_scrobble(self, track): pass
    def on_finish(self, track): pass
    def on_setting(self, key, value): pass

    def _attach(self, bridge, folder):
        self._bridge = bridge
        self._folder = folder
        self._lock = threading.RLock()
        self._values = self._read("settings.json", {})
        self._outbox = self._read("outbox.json", [])
        self._retry_at = 0
        self._delay = 30
        self.player = Player(bridge)
        self._handlers = {}
        self._hooks = []

    # ---------- Интерфейс ----------

    def refresh(self, *places):
        """Нарисовать заново. Без имён обновляются все места и открытые экраны."""
        self._host_refresh(places)

    def open(self, method):
        """Открыть свой экран."""
        self._bridge.open(self.id, method)

    def theme(self, **colors):
        """Перекрасить приложение: theme(primary="#FF0055", background="#101010"). Имена как в Material 3. Без цветов вернуть обычную тему."""
        self._bridge.theme(self.id, json.dumps(colors))

    @property
    def activity(self):
        """Окно приложения (android.app.Activity) или None, если оно закрыто."""
        return self._bridge.activity()

    def run_on_ui(self, function):
        """Выполнить на главном потоке: только на нём можно трогать View."""
        self._bridge.onUi(self.id, function)

    def _render(self, place):
        method = getattr(self, place, None)
        handlers, tree = {}, method() if method else None

        def pack(value):
            if callable(value):
                key = str(len(handlers))
                handlers[key] = value
                return key
            if isinstance(value, dict):
                return {k: pack(v) for k, v in value.items()}
            if isinstance(value, (list, tuple)):
                return [pack(v) for v in value]
            return value

        packed = json.dumps(pack(tree), ensure_ascii=False) if tree else ""
        old = self._handlers.get(place, (0, {}, {}))
        # Нажатие могло уйти со старой картинки, поэтому прошлые обработчики ещё живут
        self._handlers[place] = (old[0] + 1, handlers, old[1])
        self._bridge.show(self.id, place, old[0] + 1, packed)

    def _handler(self, place, version, key):
        now, fresh, old = self._handlers.get(place, (0, {}, {}))
        return (fresh if version == now else old if version == now - 1 else {}).get(key)

    # ---------- Перехват функций ----------

    def hook(self, cls, method, before=None, after=None, replace=None, args=None):
        """Перехватить метод приложения или Android.

        cls: имя класса ("icu.xperia.music.player.Playback") или сам класс из java.jclass. method: имя, "<init>" это конструктор.
        before(call) до него, after(call, result) после: что вернёт, то и станет ответом, None оставляет прежний.
        replace(call) вместо него: исходный вызывается через call.proceed(). У call есть self, args (их можно менять) и method.
        args: список имён типов, если методов с таким именем несколько; без него перехватываются все.
        Работает прямо в вызывающем потоке, часто в главном, поэтому без сети и ожиданий. Возвращает объект с remove().
        """
        if replace is None:
            def replace(call):
                if before:
                    before(call)
                result = call.proceed()
                if after:
                    changed = after(call, result)
                    if changed is not None:
                        return changed
                return result
        name = cls if isinstance(cls, str) else cls.getName() if hasattr(cls, "getName") else cls.__module__ + "." + cls.__name__
        hook = self._bridge.hook(self.id, name, method, None if args is None else ",".join(args), replace)
        self._hooks.append(hook)
        return hook

    def deoptimize(self, cls, method):
        """Если перехват маленького метода не срабатывает, Android встроил его в вызывающий: назови здесь вызывающий."""
        return bool(self._bridge.deoptimize(cls if isinstance(cls, str) else cls.getName(), method))

    def _path(self, name):
        return os.path.join(self._folder, name)

    def _read(self, name, default):
        try:
            with open(self._path(name), encoding="utf-8") as f:
                return json.load(f)
        except (OSError, ValueError):
            return default

    def _write(self, name, value):
        os.makedirs(self._folder, exist_ok=True)
        tmp = self._path(name + ".tmp")
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(value, f, ensure_ascii=False)
        os.replace(tmp, self._path(name))

    def get(self, key, default=None):
        """Значение настройки. Можно хранить и свои данные, лишь бы они ложились в JSON."""
        with self._lock:
            if key in self._values:
                return self._values[key]
        for s in self.settings:
            if s.key == key:
                return s.default
        return default

    def set(self, key, value):
        with self._lock:
            self._values[key] = value
            self._write("settings.json", self._values)

    def log(self, *args):
        """Строка в журнал плагина, он виден на его странице."""
        self._bridge.log(self.id, " ".join(str(a) for a in args))

    def toast(self, text):
        self._bridge.toast(str(text))

    def request(self, method, url, json_data=None, headers=None, timeout=15):
        """HTTP-запрос. Возвращает разобранный JSON или текст. Код 400+ это urllib.error.HTTPError."""
        headers = {"User-Agent": "XperiaMusic-plugin/%d" % API_VERSION, **(headers or {})}
        body = None
        if json_data is not None:
            body = json.dumps(json_data, ensure_ascii=False).encode("utf-8")
            headers.setdefault("Content-Type", "application/json")
        req = urllib.request.Request(url, data=body, headers=headers, method=method)
        with urllib.request.urlopen(req, timeout=timeout) as r:
            text = r.read().decode("utf-8", "replace")
        try:
            return json.loads(text)
        except ValueError:
            return text

    def send_reliably(self, url, json_data, headers=None):
        """POST, который не потеряется без сети: хранится на диске и повторяется, пока сервер не примет."""
        with self._lock:
            self._outbox.append({"url": url, "json": json_data, "headers": headers or {}})
            del self._outbox[:-2000]
            self._write("outbox.json", self._outbox)
        self._flush(force=True)

    def _flush(self, force=False):
        if not self._outbox or (not force and time.time() < self._retry_at):
            return
        while self._outbox:
            item = self._outbox[0]
            try:
                self.request("POST", item["url"], item["json"], item["headers"])
            except urllib.error.HTTPError as e:
                # 4xx повторять бесполезно, кроме "слишком часто" и таймаута; остальное временно
                if e.code >= 500 or e.code in (408, 429):
                    return self._later("сервер ответил %d" % e.code)
                self.log("Сервер отклонил данные (%d), пропускаю" % e.code)
            except (OSError, ValueError) as e:
                if isinstance(e, ValueError):
                    self.log("Неверный адрес, пропускаю: %s" % e)
                else:
                    return self._later(e)
            with self._lock:
                self._outbox.pop(0)
                self._write("outbox.json", self._outbox)
            self._delay = 30

    def _later(self, why):
        self._retry_at = time.time() + self._delay
        self.log("Не отправилось (%s), в очереди %d, повтор через %d с" % (why, len(self._outbox), self._delay))
        self._delay = min(self._delay * 2, 3600)
