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

Готовые примеры: [свой бэкенд](plugins/my_backend.py) и [ListenBrainz](plugins/listenbrainz.py).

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
| `self.player.library()` | список всей музыки |

Настройки: `Text(key, title, default, hint)`, `Secret(...)` (закрыт точками), `Switch(...)`, `Button(title, "имя_метода")`.

Доступна стандартная библиотека Python 3.12 и `requests`. У каждого плагина свой поток, поэтому сеть и ожидание не тормозят музыку. Ошибки видны в журнале на странице плагина.

**Безопасность:** плагин работает внутри приложения и имеет полный доступ к нему, включая сессию Telegram. Ставь только те, чьему автору доверяешь.
