"""Скробблер в ListenBrainz: открытый аналог Last.fm."""
from xmusic import Button, Plugin, Secret

API = "https://api.listenbrainz.org/1/"


class ListenBrainz(Plugin):
    id = "listenbrainz"
    name = "ListenBrainz"
    version = "1.0"
    author = "Xperia Music"
    description = "Отправляет прослушанное в твой профиль listenbrainz.org"

    settings = [
        Secret("token", "Токен", hint="Возьми на listenbrainz.org/settings"),
        Button("Проверить токен", "check"),
    ]

    def _headers(self):
        return {"Authorization": "Token " + self.get("token")}

    def _meta(self, track):
        info = {"media_player": "Xperia Music", "duration": track.duration}
        return {"artist_name": track.artist, "track_name": track.title, "additional_info": info}

    def on_start(self, track):
        if self.get("token"):
            self.request("POST", API + "submit-listens", {
                "listen_type": "playing_now", "payload": [{"track_metadata": self._meta(track)}],
            }, self._headers())

    def on_scrobble(self, track):
        if self.get("token"):
            self.send_reliably(API + "submit-listens", {
                "listen_type": "single",
                "payload": [{"listened_at": track.started_at, "track_metadata": self._meta(track)}],
            }, self._headers())

    def check(self):
        try:
            r = self.request("GET", API + "validate-token", headers=self._headers())
            self.toast("Привет, %s!" % r["user_name"] if r.get("valid") else "Токен не подходит")
        except Exception as e:
            self.toast("Не получилось: %s" % e)
