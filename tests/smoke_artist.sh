# Страница исполнителя: альбомы листаются вбок, вид меняется в шторке и запоминается
. tests/smoke_tools.sh
python3 - <<'PY'
import json, sqlite3
t = json.load(open("demo.json"))
for x in t: x["a"] = "Лето в Осаке"
json.dump(t, open("demo.json", "w"), ensure_ascii=False)
db = sqlite3.connect("shelf.db"); db.execute("DELETE FROM tags")
for i, a in enumerate(["Плёнка"] * 4 + ["Берег"] * 3 + ["Депо"] * 2 + ["Bloom", "Космос", "Частота"]): db.execute("INSERT INTO tags VALUES(?,?,?,?)", ("u%d" % i, a, "", i))
db.commit()
PY
adb push demo.json $D/files/demo.json >/dev/null; adb push shelf.db $D/databases/shelf.db >/dev/null
page() { go "layer:artist/Лето в Осаке" 7; }
seen() { dump; grep -q "text=\"$1" out/w.xml; }
spot() { dump; grep -oP "text=\"$1.*?bounds=\"\[\K[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+" out/w.xml | head -1 | tr '][,' '   '; }
page; see artist_top; adb shell input swipe 540 1000 540 500 800; sleep 2; see artist_big
read -r x y _ <<< "$(spot 'Альбомы"')"; [ -n "${y:-}" ] || fail "нет альбомов исполнителя"
seen 'Плёнка"' || fail "самый большой альбом не первый"
seen 'Частота"' && fail "последний альбом виден сразу, листать нечего"
Y=$((y+250)); for k in 1 2 3; do adb shell input swipe 900 $Y 200 $Y 300; sleep 1; done; sleep 1; see artist_big_end
seen 'Плёнка"' && fail "альбомы не листаются вбок"
adb shell input swipe 300 $Y 900 $Y 300; sleep 2; seen 'Альбомы"' || fail "листание альбомов назад закрыло страницу"
page; hit 'Вид альбомов'; see artist_sheet
hit Списком; hit 'По алфавиту'; hit 'Под треками'; see artist_sheet2
page; see artist_below; adb shell input swipe 540 1600 540 200 300; adb shell input swipe 540 1600 540 200 300; sleep 2; see artist_list
seen 'Альбомы"' || fail "альбомов нет под треками"
read -r _ a _ <<< "$(spot 'Bloom"')"; read -r _ b _ <<< "$(spot 'Депо"')"; [ "${a:-9999}" -lt "${b:-0}" ] || fail "альбомы не по алфавиту"
hit Bloom; see artist_album; seen 'Bloom"' || fail "альбом не открылся"
page; hit 'Вид альбомов'; hit 'Над треками'; hit Сеткой; adb shell input keyevent BACK; sleep 2; see artist_grid
hit 'Вид альбомов'; hit Мелко; adb shell input keyevent BACK; sleep 2; see artist_small
hit 'Вид альбомов'; hit Скрыть; adb shell input keyevent BACK; sleep 2; see artist_hidden
seen 'Альбомы"' && fail "альбомы не скрылись"
adb shell pidof $P >/dev/null || fail "процесс умер"
