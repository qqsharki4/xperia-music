"""Пример скробблера: отправляет прослушанное на твой собственный сервер."""
from xmusic import Button, Plugin, Secret, Switch, Text


class MyBackend(Plugin):
    id = "my_backend"
    name = "Свой бэкенд"
    version = "1.0"
    author = "Xperia Music"
    description = "Шлёт каждый дослушанный трек POST-запросом на твой адрес"

    settings = [
        Text("url", "Адрес", hint="https://example.com/scrobble"),
        Secret("token", "Токен", hint="Уйдёт в заголовке Authorization: Bearer …"),
        Switch("now_playing", "Сообщать, что играет сейчас", default=True),
        Button("Проверить", "test"),
    ]

    def _headers(self):
        token = self.get("token")
        return {"Authorization": "Bearer " + token} if token else {}

    def on_start(self, track):
        if self.get("url") and self.get("now_playing"):
            # «Сейчас играет» быстро устаревает, поэтому без повторов
            self.request("POST", self.get("url"), {"event": "now_playing", **track.to_dict()}, self._headers())

    def on_scrobble(self, track):
        if self.get("url"):
            self.send_reliably(self.get("url"), {"event": "scrobble", **track.to_dict()}, self._headers())

    def test(self):
        try:
            self.request("POST", self.get("url"), {"event": "test"}, self._headers())
            self.toast("Сервер ответил, всё работает")
        except Exception as e:
            self.toast("Не получилось: %s" % e)
