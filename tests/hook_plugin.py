"""Проверка на эмуляторе: настоящий перехват из Python и все места интерфейса."""
import traceback
from java import jclass
from xmusic import MenuButton, Plugin, Screen, ui

COMMON = "icu.xperia.music.ui.CommonKt"


class Probe(Plugin):
    id = "probe"
    name = "Проба"
    menu = [MenuButton("Пункт плагина", "picked", icon="bolt")]
    screens = [Screen("Экран плагина", "page", icon="star")]

    def on_load(self):
        self.count = 0
        out = {}
        for name in [n for n in dir(self) if n.startswith("check_")]:
            try:
                out[name] = getattr(self, name)() or "ok"
            except Exception:
                out[name] = traceback.format_exc()
        self.set("checks", out)
        self.theme(primary="#00E5A0")

    def check_replace(self):
        common = jclass(COMMON)
        before = common.time(61000)
        h = self.hook(COMMON, "time", replace=lambda call: "<" + call.proceed() + ">")
        inside = common.time(61000)
        h.remove()
        assert (before, inside, common.time(61000)) == ("1:01", "<1:01>", "1:01"), (before, inside)

    def check_arguments(self):
        common = jclass(COMMON)
        def before(call): call.args[0] = 1
        h = self.hook(COMMON, "plural", before=before, after=lambda call, r: r.upper(), args=["int", "java.lang.String", "java.lang.String", "java.lang.String"])
        got = common.plural(5, "трек", "трека", "треков")
        h.remove()
        assert got == "1 ТРЕК", got

    def check_two_hooks_and_recursion(self):
        common = jclass(COMMON)
        a = self.hook(COMMON, "time", replace=lambda call: "a" + call.proceed())
        b = self.hook(COMMON, "time", replace=lambda call: "b" + call.proceed() + common.time(0))
        got = common.time(1000)
        a.remove(); b.remove()
        assert got == "ba0:01a0:00", got

    def check_broken_hook_keeps_working(self):
        common = jclass(COMMON)
        def bad(call): raise RuntimeError("нарочно")
        h = self.hook(COMMON, "time", before=bad)
        got = common.time(1000)
        h.remove()
        assert got == "0:01", got

    def check_android(self):
        utils = jclass("android.text.TextUtils")
        h = self.hook("android.text.TextUtils", "isEmpty", replace=lambda call: True if str(call.args[0]) == "xx" else call.proceed())
        got = [utils.isEmpty("xx"), utils.isEmpty("yy")]
        h.remove()
        assert got == [True, False] and not utils.isEmpty("xx"), got

    def check_original_exception(self):
        integer = jclass("java.lang.Integer")
        h = self.hook("java.lang.Integer", "parseInt", replace=lambda call: call.proceed(), args=["java.lang.String"])
        try:
            integer.parseInt("нет")
            raise AssertionError("нет исключения")
        except jclass("java.lang.NumberFormatException"):
            pass
        finally:
            h.remove()

    # Держится всё время: интерфейс должен показать подменённую строку
    def check_interface(self):
        self.hook("icu.xperia.music.ui.CommonKt", "plural", after=lambda call, r: r + " (перехвачено)")

    def tap(self):
        self.count += 1

    def ui_home(self):
        return ui.card(ui.row(ui.icon("star", color="primary"), ui.text("Карточка плагина %d" % self.count, "title", weight=1), ui.button("Нажми", self.tap)),
                       ui.progress(0.4), ui.bars([1, 3, 2, 5], ["a", "b", "c", "d"]))

    def ui_overlay(self):
        return ui.text("Поверх всего", "small", background="error", color="onError", pad=6, radius=8)

    def page(self):
        def button(context):
            b = jclass("android.widget.Button")(context)
            b.setText("Обычная кнопка Android")
            return b
        return ui.scroll(ui.text("Свой экран", "headline"), ui.view(button, width="fill", height=56), ui.switch("Переключатель", True, lambda v: None),
                         ui.slider(0.3, lambda v: None), ui.input("текст", lambda v: None, hint="Поле"), ui.chip("Чип", self.tap, selected=True),
                         *[ui.track_row(t) for t in self.player.tracks()[:3]], gap=12, pad=16)

    def picked(self, track):
        self.set("picked", track.title)
