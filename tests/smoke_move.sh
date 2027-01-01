# Часть smoke.sh: полный перенос
. tests/smoke_tools.sh

# Полный перенос: сохраняем, «переезжаем», стираем приложение, загружаем и сверяем
key() { dump; read -r a b c d <<< "$(grep -oP 'class="android.widget.EditText".*?bounds="\K[^"]+' out/w.xml | head -1 | tr '][,' '   ')"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 1; adb shell input text "$1"; sleep 1; }
saw() { for i in $(seq "${2:-15}"); do dump; grep -q "$1" out/w.xml && return 0; sleep 1; done; return 1; }
sed 's#</map>#<string name="home">often:1:2,buttons:0:0</string></map>#' s2.xml > s5.xml; adb shell am force-stop $P; adb push s5.xml $D/shared_prefs/settings.xml >/dev/null
# Переезд со старого имени: сохраняет прежняя прога, загружает эта
if [ -e last/xperia-music-last.apk ]; then
  NEW=$P; NEWD=$D; NEWU=$U; adb install -r last/xperia-music-last.apk >/dev/null || fail "старая прога не установилась"
  P=icu.xperia.music; D=/data/data/$P; U=$(adb shell stat -c %u $D | tr -d '\r'); adb shell pm grant $P android.permission.POST_NOTIFICATIONS
  adb shell "cp -r $NEWD/files $NEWD/databases $NEWD/shared_prefs $D/"
fi
go layer:move 7; see move1
was=$(adb shell "md5sum $D/databases/shelf.db $D/files/lyrics/u1.v2.json" | cut -c1-32 | tr '\n' ' '); home='name="home">often:1:2,buttons:0:0'
hit 'Сохранить всё в файл'; key parol123; see move2; hit Дальше; sleep 3; see move3; hit '(?i)save(?-i)'
saw 'Файл готов' 40 || { see move_fail; fail "файл переноса не сохранился"; }
see move4; hit Переезжаю; see move5; launch 5; saw 'Ты переехал' 5 || fail "переехавшая копия снова запустилась"
adb shell am force-stop $P
if [ -n "${NEW:-}" ]; then P=$NEW; D=$NEWD; U=$NEWU; fi
adb shell pm clear $P >/dev/null; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
launch 8; hit 'Другие параметры'; see move6; hit 'Перенести из файла'; sleep 1; hit 'Загрузить из файла'; sleep 3; see move7
saw 'xmfull' 3 || { hit 'Show roots'; hit 'Downloads'; sleep 2; see move7b; }
hit '(omut|xperia-music)-[^"]*xmfull[^"]*'; sleep 2; key netotparol; hit Загрузить; saw 'Неверный пароль' 15 || fail "чужой пароль подошёл"; see move8; hit Понятно
saw 'Загрузить из файла' 2 || { hit 'Другие параметры'; hit 'Перенести из файла'; }
hit 'Загрузить из файла'; sleep 3; hit '(omut|xperia-music)-[^"]*xmfull[^"]*'; sleep 2; key parol123; hit Загрузить; sleep 12; see move9
now=$(adb shell "md5sum $D/databases/shelf.db $D/files/lyrics/u1.v2.json" | cut -c1-32 | tr '\n' ' '); [ "$was" = "$now" ] || fail "после переноса файлы другие: $was / $now"
[ "$(adb shell cat $D/shared_prefs/settings.xml | grep -o 'name="home">often:1:2,buttons:0:0')" = "$home" ] || fail "настройки не переехали"
adb shell pidof $P >/dev/null || fail "после переноса приложение не запустилось"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"
