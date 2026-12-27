"""API плагинов Xperia Music. Описание и примеры: PLUGINS.md в репозитории."""
import json
import os
import threading
import time
import urllib.error
import urllib.request

API_VERSION = 1


class Track:
    """Трек и сколько его слушали. Время в секундах, started_at в Unix-времени."""

    def __init__(self, data):
        self.title = data["title"]
        self.artist = data["artist"]
        self.duration = data["duration"]
        self.started_at = data["started_at"]
        self.listened = data["listened"]

    def to_dict(self):
        return dict(self.__dict__)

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


class Player:
    """Управление плеером."""

    def __init__(self, bridge):
        self._bridge = bridge

    def play(self): self._bridge.control("play")
    def pause(self): self._bridge.control("pause")
    def next(self): self._bridge.control("next")
    def previous(self): self._bridge.control("previous")

    def library(self):
        """Вся «моя музыка»: список словарей title, artist, duration."""
        return json.loads(str(self._bridge.library()))


class Plugin:
    id = ""
    name = ""
    version = "1.0"
    author = ""
    description = ""
    settings = []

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
