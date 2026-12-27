import requests
from xmusic import Plugin, Switch


class Smoke(Plugin):
    id = "smoke"
    name = "Проверка"
    settings = [Switch("on", "Тест", default=True)]

    def on_load(self):
        self.set("loaded", [self.player.library(), requests.__version__])
        self.toast("Плагин загружен")
