"""Вымышленная музыка и история для скриншотов: demo.json и history.db."""
import base64, io, json, math, random, sqlite3, sys, time
from PIL import Image, ImageDraw, ImageFilter

random.seed(7)
NAMES = [("Ночной трамвай", "Синий понедельник"), ("Полароид", "Лето в Осаке"), ("Neon Rain", "Vela Nova"), ("Километры", "Тихий океан"),
         ("Сквозь помехи", "Радио Марс"), ("Golden Hour", "Marlow & June"), ("Последний рейс домой, если не считать завтрашнего", "Аэропорт Восток"),
         ("Мята", "Лето в Осаке"), ("Static Bloom", "Vela Nova"), ("Февраль", "Синий понедельник"), ("Картонный космос", "Радио Марс"), ("Tidal", "Marlow & June")]
COLORS = [("#12204a", "#4d7cff", "#ff5fa2"), ("#ff8a3d", "#ffd166", "#c2183c"), ("#0b1d1a", "#19e3b1", "#0c6e8a"), ("#274060", "#8fb8de", "#f2f4f8"),
          ("#3b0d0c", "#ff4d3d", "#ffb199"), ("#5a3300", "#ffb000", "#fff0c2"), ("#1c1c1c", "#8a8a8a", "#f0f0f0"), ("#0f3d2e", "#7ddf9a", "#eaffd0"),
          ("#2a0a3d", "#c45cff", "#ff9ae0"), ("#0d1b2a", "#415a77", "#e0e1dd"), ("#2b1055", "#7597de", "#ffd6f5"), ("#003049", "#00b4d8", "#caf0f8")]


def cover(i):
    a, b, c = COLORS[i]
    im = Image.new("RGB", (400, 400), a); d = ImageDraw.Draw(im)
    if i % 3 == 0:
        for r in range(190, 20, -24): d.ellipse([200 - r, 230 - r, 200 + r, 230 + r], outline=b if r % 48 else c, width=9)
    elif i % 3 == 1:
        d.ellipse([90, 60, 310, 280], fill=b)
        for y in range(200, 400, 22): d.rectangle([0, y, 400, y + 11], fill=c if y > 300 else a)
    else:
        for k in range(9): d.polygon([(k * 50 - 60, 400), (k * 50 + 40, 400), (k * 50 + 100 + 40 * math.sin(k), random.randint(40, 220))], fill=[b, c, a][k % 3])
    out = io.BytesIO(); im.filter(ImageFilter.SMOOTH).save(out, "JPEG", quality=82)
    return base64.b64encode(out.getvalue()).decode()


tracks = [{"i": 0, "w": 1000 - i, "c": 1, "m": 100 - i, "t": t, "a": a, "d": 170 + i * 13, "r": "", "u": "u%d" % i, "p": cover(i), "h": "", "s": 1} for i, (t, a) in enumerate(NAMES)]
json.dump(tracks, open(sys.argv[1], "w"), ensure_ascii=False)
db = sqlite3.connect(sys.argv[2])
db.execute("CREATE TABLE plays(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, artist TEXT NOT NULL, duration INTEGER NOT NULL, started_at INTEGER NOT NULL, listened_ms INTEGER NOT NULL, counted INTEGER NOT NULL)")
db.execute("CREATE INDEX plays_started ON plays(started_at)"); db.execute("PRAGMA user_version=1")
now = int(time.time() * 1000)
for day in range(40):
    for _ in range(random.randint(3, 5 if day == 0 else 22)):
        t, a = random.choice(NAMES[: random.randint(2, 12)])
        db.execute("INSERT INTO plays(title,artist,duration,started_at,listened_ms,counted) VALUES(?,?,?,?,?,1)", (t, a, 200, now - day * 86400000 - random.randint(0, 3000000), 200000))
for i in range(30):  # один трек на повторе
    db.execute("INSERT INTO plays(title,artist,duration,started_at,listened_ms,counted) VALUES(?,?,?,?,?,1)", (*NAMES[1], 200, now - 9000000 + i * 200000, 200000))
db.commit()

shelf = sqlite3.connect(sys.argv[3])
shelf.executescript("""CREATE TABLE playlists(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL);
CREATE TABLE items(playlist INTEGER NOT NULL, pos INTEGER NOT NULL, track TEXT NOT NULL);
CREATE INDEX items_playlist ON items(playlist, pos);
CREATE TABLE tags(id TEXT PRIMARY KEY, album TEXT NOT NULL, artist TEXT NOT NULL, number INTEGER NOT NULL);
INSERT INTO playlists(id, name) VALUES(1, 'Любимое'), (2, 'В дорогу'), (3, 'Для ночи');
PRAGMA user_version=1;""")
for playlist, ids in ((1, [1, 4]), (2, [3, 1, 5, 7, 0]), (3, [0, 9])):
    for pos, i in enumerate(ids): shelf.execute("INSERT INTO items VALUES(?,?,?)", (playlist, pos, json.dumps(tracks[i], ensure_ascii=False)))
for i, album in {0: "Депо", 9: "Депо", 1: "Плёнка", 7: "Плёнка", 2: "Bloom", 8: "Bloom", 4: "Частота"}.items():
    shelf.execute("INSERT INTO tags VALUES(?,?,?,?)", ("u%d" % i, album, "", 1))
shelf.commit()
WORDS = ["Мы сняли лето на плёнку", "и спрятали в стол", "Там белый катер и чайки", "и ветер солёный и злой", "Щёлкни ещё раз на память", "пока не погас горизонт",
         "Полароид помнит нас", "лучше, чем помним мы", "Полароид, ещё один раз", "до самой зимы"]
lines = []
for t, w in zip(range(50000, 200000, 6000), WORDS):
    parts = w.split(); step = 4800 // len(parts)
    lines.append({"t": t, "p": False, "w": [[p + (" " if k < len(parts) - 1 else ""), t + k * step, t + (k + 1) * step] for k, p in enumerate(parts)]})
lines.append({"t": 110000, "p": True, "w": [["●  ", 110000, 113000], ["●  ", 113000, 116000], ["●", 116000, 119000]]})
json.dump({"lines": lines, "plain": "", "instrumental": False, "exact": True, "source": "демо"}, open(sys.argv[4], "w"), ensure_ascii=False)
