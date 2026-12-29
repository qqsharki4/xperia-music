# Перехват функций для плагинов

`libxhook.so` это [LSPlant](https://github.com/LSPosed/LSPlant) (LGPL-3.0) вместе с [Dobby](https://github.com/jmpews/Dobby) (Apache-2.0)
и [xDL](https://github.com/hexhacking/xDL) (MIT). Здесь только тонкая прослойка к ним и проверки.
Собирает и проверяет на эмуляторах `.github/workflows/hook.yml`: берёт исходники LSPlant по номеру коммита и подставляет
эту папку вместо его модуля `test`. Готовые файлы лежат в релизе, их забирает сборка приложения.
