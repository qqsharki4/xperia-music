"""Пример: свой плеер с пластинкой, карточка на главной, экран, пункт меню и перехват функции."""
import random

from xmusic import MenuButton, Plugin, Screen, Switch, ui


class Vinyl(Plugin):
    id = "vinyl"
    name = "Винил"
    version = "1.0"
    author = "Xperia Music"
    description = "Плеер в виде пластинки и случайный трек на главной"

    settings = [
        Switch("player", "Плеер с пластинкой", default=True),
        Switch("taps", "Считать нажатия на паузу", hint="Пример перехвата: пишет в журнал", default=False),
    ]
    menu = [MenuButton("Что за трек?", "about", icon="info")]
    screens = [Screen("Коллекция", "collection", icon="album")]

    def on_load(self):
        self.pick = None
        self.taps = 0
        self.watch()

    def on_setting(self, key, value):
        self.watch()
        self.refresh()

    # Перехват: узнаём о каждом нажатии на паузу, саму паузу не трогаем
    def watch(self):
        for h in self._hooks:
            h.remove()
        self._hooks.clear()
        if self.get("taps"):
            self.hook("icu.xperia.music.player.Playback", "toggle", before=self.tapped)

    def tapped(self, call):
        self.taps += 1
        self.log("Нажатий на паузу:", self.taps)

    def ui_player(self):
        now = self.player.now()
        if not self.get("player") or not now:
            return None
        spin = "spin" if now.playing else None
        return ui.column(
            ui.spacer(weight=1),
            ui.box(
                ui.draw(
                    ui.shape("circle", 50, 50, 50, color="#151515"),
                    *[ui.shape("circle", 50, 50, r, color="#2A2A2A", fill=False, line=0.4) for r in range(22, 50, 3)],
                    size=330),
                ui.cover(size=150, radius=75),
                ui.draw(ui.shape("circle", 50, 50, 50, color="background"), size=16),
                animate=spin, on_click=self.player.toggle),
            ui.spacer(weight=1),
            ui.text(now.title, "headline", max_lines=2, center=True, bold=True),
            ui.text(now.artist, "title", color="primary", max_lines=1, center=True),
            ui.spacer(16),
            ui.seek_bar(width="fill"),
            ui.row(ui.time(), ui.time(left=True), width="fill", spread="between"),
            ui.spacer(16),
            ui.row(
                ui.icon_button("previous", self.player.previous, size=64),
                ui.play_button(size=84),
                ui.icon_button("next", self.player.next, size=64),
                gap=24),
            ui.spacer(weight=1),
            width="fill", height="fill", align="center", pad=24, gap=4)

    def ui_home(self):
        if not self.pick:
            return None if not self.shuffle() else self.ui_home()
        t = self.pick
        return ui.card(
            ui.row(
                ui.cover(t, size=64, radius=32),
                ui.column(ui.text("Давно не слушали?", "label", color="primary"), ui.text(t.title, "title", max_lines=1), ui.text(t.artist, "small", max_lines=1), weight=1),
                ui.icon_button("refresh", self.shuffle),
                ui.icon_button("play", t.play, color="primary"),
                gap=12, width="fill"))

    def shuffle(self):
        tracks = self.player.tracks()
        self.pick = random.choice(tracks) if tracks else None
        return self.pick

    def collection(self):
        tracks = self.player.tracks()
        artists = {}
        for t in tracks:
            artists[t.artist] = artists.get(t.artist, 0) + 1
        top = sorted(artists.items(), key=lambda a: -a[1])[:7]
        return ui.column(
            ui.card(ui.text("Треков: %d" % len(tracks), "headline"), ui.bars([n for _, n in top], [a[:6] for a, _ in top])),
            ui.column(*[ui.track_row(t, index=i, count=min(30, len(tracks))) for i, t in enumerate(tracks[:30])]),
            gap=12, width="fill")

    def about(self, track):
        self.toast("%s, %d:%02d" % (track.title, track.duration // 60, track.duration % 60))
