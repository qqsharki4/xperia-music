"""Кирпичики интерфейса для плагинов: from xmusic import ui.

Каждая функция возвращает словарь. Общие параметры у всех: width, height, size (dp или "fill"), weight, pad, gap,
color, background, radius, alpha, rotate, align, animate ("spin", "pulse"), on_click, on_long_click.
Цвет это имя из темы ("primary", "surfaceContainer", "onSurface"...) или "#RRGGBB" / "#AARRGGBB".
"""


def _node(kind, props, children=None):
    node = {"t": kind}
    node.update((k, v) for k, v in props.items() if v is not None)
    if children is not None:
        node["c"] = [c for c in children if c]
    return node


def column(*children, **p): return _node("column", p, children)
def row(*children, **p): return _node("row", p, children)
def box(*children, **p): return _node("box", p, children)


def card(*children, **p):
    """Скруглённая карточка с отступами, как в настройках."""
    return _node("card", p, children)


def scroll(*children, **p):
    """Колонка, которая прокручивается."""
    return _node("scroll", p, children)


def text(value, style="body", **p):
    """style: display, headline, title, body, small, label. Ещё: max_lines, bold=True, center=True."""
    return _node("text", dict(p, text=str(value), style=style))


def icon(name, **p):
    """Имя из списка в PLUGINS.md или "path:M4 4L20 20..." в поле 24x24."""
    return _node("icon", dict(p, icon=name))


def image(src, **p):
    """Картинка: https://..., путь к файлу или байты PNG/JPEG."""
    if isinstance(src, (bytes, bytearray)):
        import base64
        src = "data:" + base64.b64encode(src).decode()
    return _node("image", dict(p, src=src))


def cover(track=None, **p):
    """Обложка трека. Без track это тот, что играет."""
    return _node("cover", dict(p, key=track.key if track else ""))


def button(title, on_click, icon=None, style="filled", **p):
    """style: filled, tonal, text."""
    return _node("button", dict(p, text=title, on_click=on_click, icon=icon, style=style))


def icon_button(icon, on_click, **p): return _node("icon_button", dict(p, icon=icon, on_click=on_click))


def chip(title, on_click, selected=False, **p): return _node("chip", dict(p, text=title, on_click=on_click, selected=selected))


def item(title, subtitle="", icon=None, on_click=None, **p):
    """Строка списка, как в настройках."""
    return _node("item", dict(p, text=title, subtitle=subtitle, icon=icon, on_click=on_click))


def track_row(track, on_click=None, **p):
    """Строка с обложкой. Без on_click включает этот трек."""
    return _node("track", dict(p, key=track.key, text=track.title, subtitle=track.artist, on_click=on_click or (lambda: track.play())))


def switch(title, value, on_change, **p): return _node("switch", dict(p, text=title, value=bool(value), on_change=on_change))


def slider(value, on_change, min=0, max=1, **p):
    """on_change(число) вызывается, когда палец отпустили."""
    return _node("slider", dict(p, value=value, on_change=on_change, min=min, max=max))


def input(value, on_change, hint="", **p):
    """on_change(строка) вызывается по кнопке на клавиатуре."""
    return _node("input", dict(p, value=value, on_change=on_change, hint=hint))


def progress(value=None, **p):
    """Полоса от 0 до 1. Без value крутится кружок загрузки."""
    return _node("progress", dict(p, value=value))


def bars(values, labels=None, **p):
    """Столбики."""
    return _node("bars", dict(p, values=list(values), labels=labels))


def draw(*shapes, **p):
    """Свой рисунок. Фигуры: line, circle, rect, path, arc из ui.shape. Координаты в поле 100x100, см. view."""
    return _node("draw", dict(p, shapes=list(shapes)))


def shape(kind, *numbers, color="primary", fill=True, line=2, path=None):
    """line x1 y1 x2 y2; circle x y r; rect x y w h r; arc x y r от сколько (градусы); path с path="M..."."""
    return {"k": kind, "n": list(numbers), "color": color, "fill": fill, "line": line, "path": path}


def seek_bar(**p):
    """Живая полоса перемотки играющего трека."""
    return _node("seek", p)


def time(left=False, **p):
    """Сколько уже играет трек; left=True: сколько осталось."""
    return _node("time", dict(p, left=left))


def play_button(**p): return _node("play", p)
def equalizer(**p): return _node("equalizer", p)
def spacer(size=8, **p): return _node("spacer", dict(p, size=size) if "weight" not in p else p)
def divider(**p): return _node("divider", p)


def view(factory, **p):
    """Настоящий Android View: factory(context) возвращает его. Рисовать можно что угодно."""
    return _node("view", dict(p, on_view=factory))
