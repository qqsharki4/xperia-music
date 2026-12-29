# Плагины

Плагин это один файл `.py` с классом, унаследованным от `Plugin`. Установка: Настройки → Плагины → «Установить .py».

```python
from xmusic import Plugin, Text

class MyScrobbler(Plugin):
    id = "my_scrobbler"          # строчные латинские буквы, цифры и _
    name = "Мой скробблер"
    version = "1.0"
    author = "я"
    description = "Шлёт прослушанное на мой сервер"

    settings = [Text("url", "Адрес сервера")]

    def on_scrobble(self, track):
        self.send_reliably(self.get("url"), track.to_dict())
```

Готовые примеры: [винил](plugins/vinyl.py) (свой плеер, экран, меню и перехват), [свой бэкенд](plugins/my_backend.py) и [ListenBrainz](plugins/listenbrainz.py).

Плагин может: слушать плеер и управлять им, рисовать свои экраны и целый плеер, добавлять пункты в меню трека, перекрашивать приложение, давать свои тексты песен и **перехватывать любые функции** приложения и Android.

## События

| Метод | Когда |
|---|---|
| `on_load()`, `on_unload()` | плагин включили или выключили |
| `on_start(track)` | трек заиграл |
| `on_pause(track)`, `on_resume(track)` | пауза и продолжение |
| `on_scrobble(track)` | трек засчитан: прослушана половина или 4 минуты, но не меньше 15 секунд |
| `on_finish(track)` | трек закончился или его переключили |
| `on_setting(key, value)` | изменили настройку |

У `track` есть `title`, `artist`, `duration`, `started_at` (Unix-время), `listened` (сколько реально слушали) и `to_dict()`. Время в секундах.

## Что умеет плагин

| Вызов | Что делает |
|---|---|
| `self.get(key)`, `self.set(key, value)` | настройки и свои данные |
| `self.request(method, url, json_data, headers)` | HTTP-запрос, вернёт JSON или текст |
| `self.send_reliably(url, json_data, headers)` | POST, который дождётся сети: хранится на диске и повторяется |
| `self.toast(text)`, `self.log(...)` | сообщение на экране, строка в журнал |
| `self.player.play()`, `.pause()`, `.next()`, `.previous()` | управление плеером |
| `self.player.toggle()`, `.seek(секунды)`, `.speed(1.5)` | пауза, перемотка, скорость |
| `self.player.now()` | что играет: `Track` с `position`, `playing`, `index`, или `None` |
| `self.player.tracks()`, `.queue()` | вся музыка и очередь. У трека есть `play()`, `play_next()`, `enqueue()` |
| `self.player.library()` | список всей музыки словарями |

Настройки: `Text(key, title, default, hint)`, `Secret(...)` (закрыт точками), `Switch(...)`, `Button(title, "имя_метода")`.

## Интерфейс

Метод с нужным именем возвращает дерево из `ui`, а приложение его рисует. Вернул `None`, и места как не было.

| Метод | Где |
|---|---|
| `ui_home()` | карточка над списком музыки |
| `ui_stats()` | карточка в статистике |
| `ui_player()` | весь плеер вместо обычного |
| `ui_mini()` | мини-плеер вместо обычного |
| `ui_overlay()` | поверх всего приложения |

```python
from xmusic import MenuButton, Plugin, Screen, ui

class Counter(Plugin):
    id = "counter"
    menu = [MenuButton("Посчитать", "count", icon="add")]     # пункт в меню любого трека
    screens = [Screen("Счётчик", "page", icon="star")]         # свой экран
    n = 0

    def count(self, track):
        self.n += 1

    def page(self):
        return ui.card(
            ui.text("Посчитано: %d" % self.n, "headline"),
            ui.button("Ещё", lambda: self.count(None), icon="add"))
```

После нажатия, событий плеера и изменения музыки место рисуется заново само. В остальных случаях вызови `self.refresh()`.
Экран открывает `self.open("page")` или кнопка на странице плагина.

**Кирпичики:** `column`, `row`, `box`, `card`, `scroll`, `text`, `icon`, `image`, `cover`, `button`, `icon_button`, `chip`, `item`, `track_row`, `switch`, `slider`, `input`, `progress`, `bars`, `draw`, `seek_bar`, `time`, `play_button`, `equalizer`, `spacer`, `divider` и `view`. Что принимает каждый, написано в [xmusic_ui.py](app/src/main/python/xmusic_ui.py).

`item` и `track_row` сами отступают от краёв, внутрь `card` их класть не надо. Чтобы несколько строк срослись в группу, передай им `index` и `count`.

**Общее для всех:** `width`, `height`, `size` (dp или `"fill"`), `weight`, `pad`, `gap`, `color`, `background`, `radius`, `alpha`, `rotate`, `align` (`"center"`, `"end"`), `spread="between"`, `animate` (`"spin"`, `"pulse"`), `on_click`, `on_long_click`.

**Значки:** extension play pause next previous shuffle repeat queue playlist note library album person heart heart_empty star search settings home stats share send link download upload add remove close check delete edit copy refresh sync back more menu down up info warning error clock timer alarm bolt fire moon sun palette image text volume headphones mic radio speed equalizer cloud code robot game trophy face bell lock key. Или свой: `"path:M4 4L20 12L4 20Z"` в поле 24×24.

**Обычный Android:** `ui.view(factory)` вставляет настоящий `View`, который создаст твоя функция. `self.activity` это окно приложения, а `self.run_on_ui(функция)` выполняет её на главном потоке, где только и можно трогать `View`.

**Цвета:** `self.theme(primary="#FF0055", background="#101010")` перекрашивает приложение, `self.theme()` возвращает как было. Имена из Material 3: primary, onPrimary, primaryContainer, secondary, tertiary, background, surface, onSurface, onSurfaceVariant, surfaceContainer, surfaceContainerHigh, outline, error и парные к ним.

## Свои тексты песен

```python
def on_lyrics(self, title, artist, seconds):
    return "[00:12.50]Первая строка\n[00:15.00]Вторая"   # LRC или просто текст, None: искать как обычно
```

## Перехват функций

Работает как Xposed, внутри [LSPlant](https://github.com/LSPosed/LSPlant). Можно поменять аргументы, ответ или всю функцию целиком.

```python
def on_load(self):
    self.hook("icu.xperia.music.player.Playback", "toggle", before=self.tapped)
    self.hook("icu.xperia.music.ui.CommonKt", "time", after=lambda call, result: "~" + result)
    self.hook("android.text.TextUtils", "isEmpty", replace=lambda call: call.proceed())

def tapped(self, call):
    self.log("нажали", call.self, list(call.args))
```

- `before(call)` до функции: можно менять `call.args[0] = ...`.
- `after(call, result)` после: что вернёт, то и станет ответом. `None` оставляет прежний.
- `replace(call)` вместо неё. Исходная вызывается через `call.proceed()`.
- `args=["int", "java.lang.String"]` выбирает одну из нескольких функций с одним именем. `"<init>"` это конструктор.
- `self.hook(...)` возвращает объект с `remove()`. Когда плагин выключают, все его перехваты снимаются сами.
- Если маленькая функция не перехватывается, Android встроил её в вызывающую. Помогает `self.deoptimize("класс вызывающей", "её имя")`.

Имена функций смотри в исходниках: в сборке они не спрятаны. Функции верхнего уровня из `Common.kt` лежат в классе `CommonKt`. Классы Java доступны через `from java import jclass`.

**Чего ждать:**
- Обработчик работает прямо в том потоке, который вызвал функцию. Сеть и долгие вычисления в нём подвесят приложение.
- Имена внутри приложения могут поменяться в новой версии, и тогда перехват нужно поправить. `ui` и события останутся.
- Экраны нарисованы на Compose, отдельных кнопок-объектов там нет. Меняй интерфейс через `ui`, а перехватывай логику.
- Если обработчик ошибся 20 раз, он отключается. Если приложение дважды закрылось сразу после запуска, на третий раз оно откроется без плагинов.

## Остальное

Доступна стандартная библиотека Python 3.12 и `requests`. У каждого плагина свой поток, поэтому сеть и ожидание не тормозят музыку. Ошибки видны в журнале на странице плагина.

**Безопасность:** плагин работает внутри приложения и имеет полный доступ к нему, включая сессию Telegram и любые его функции. Ставь только те, чьему автору доверяешь.
