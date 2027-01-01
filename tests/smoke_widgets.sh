# Часть smoke.sh: главная из блоков, экраны настройки виджетов и настоящие виджеты на рабочем столе лаунчера
python3 /tmp/wav.py; adb push demo.wav $D/files/demo.wav >/dev/null
see() { adb exec-out screencap -p > "out/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > out/w.xml; }
# hit "регулярка" [какой по счёту]
hit() { dump; read -r a b c d <<< "$(grep -oP "(text|content-desc)=\"$1\".*?bounds=\"\K[^\"]+" out/w.xml | sed -n "${2:-1}p" | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "на экране нет «$1»"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; }
go() { adb shell am force-stop $P; adb shell "echo '$1' > $D/files/demo_screen.txt; chown -R $U:$U $D; restorecon -RF $D"; launch "$2"; }
playing() { adb shell dumpsys media_session | grep -A25 "package=$P" | grep -m1 -oE 'state=(PLAYING|PAUSED)'; }
title() { adb shell dumpsys media_session | grep -A40 "package=$P" | grep -m1 -oP 'description=\K[^,]+'; }

# Стили едут вбок: докручиваем ряд, пока нужный не покажется
style() { for i in 1 2 3 4 5 6 7 8 9; do dump; grep -q "Стиль: $1" out/w.xml && { hit "Стиль: $1"; return; }; y=$(grep -oP 'content-desc="Стиль: .*?bounds="\[\d+,\K\d+' out/w.xml | head -1); y=$((${y:-1200}+120)); [ $i -lt 6 ] && adb shell input swipe 900 $y 300 $y 400 || adb shell input swipe 200 $y 1000 $y 300; sleep 1; done; fail "нет стиля $1"; }

# Главная: включаем блоки, двигаем, смотрим
go layer:home 6; see home_edit
for n in 3 4 7 8; do dump; read -r a b c d <<< "$(grep -oP 'checkable="true".*?bounds="\K[^"]+' out/w.xml | sed -n "${n}p" | tr '][,' '   ')"; [ -n "${d:-}" ] && adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 1; done
see home_on
dump; read -r a b c d <<< "$(grep -oP 'content-desc="Переставить: Часто слушаешь".*?bounds="\K[^"]+' out/w.xml | tr '][,' '   ')"
if [ -n "${d:-}" ]; then x=$(((a+c)/2)); y=$(((b+d)/2)); adb shell input motionevent DOWN $x $y; for k in 40 120 240 380 520; do adb shell input motionevent MOVE $x $((y-k)); done; see home_drag; adb shell input motionevent UP $x $((y-520)); sleep 1; see home_dropped; fi
adb shell cat $D/shared_prefs/settings.xml | grep -o 'name="home">[^<]*' | tee out/home_saved.txt
go 0 6; see home1; adb shell input swipe 540 1700 540 700 500; sleep 1; see home2; adb shell input swipe 540 1700 540 900 500; sleep 1; see home3
hit Статистика; hit Музыка; see home_back

go layer:widgets 9; see w_list; adb shell input swipe 540 1800 540 500 500; sleep 2; see w_list2
for k in Player Cover Stats Mixes; do
  go layer:widget/$k 8; see "w_${k}"; for i in 1 2 3; do adb shell input swipe 540 1700 540 1000 500; sleep 1; see "w_${k}_$i"; done
done
go layer:widget/Player 7
for s in Полоса Большой Квадрат Кнопка; do hit "$s"; see "w_size_$s"; done
hit Большой; for s in Постер Плитки; do style "$s"; see "w_style_$s"; done
hit Средний; for s in Сочный Плитки Постер Контраст Туман Чёрный Воздух; do style "$s"; see "w_mid_$s"; done

# Настоящие виджеты: ставим из приложения, лаунчер спросит разрешения
settle() { for i in 1 2 3 4; do dump; grep -qiE 'text="Add (to home screen|automatically)"' out/w.xml && break; sleep 2; done; see "pin_$1"; hit '(?i)Add (to home screen|automatically)(?-i)'; sleep 3; }
for k in Player Mixes Stats; do go layer:widget/$k 7; hit 'На рабочий стол'; settle $k; done
go play 9; [ "$(playing)" = state=PLAYING ] || fail "музыка не играет"
adb shell input keyevent HOME; sleep 5; see desk1; adb shell dumpsys appwidget > out/appwidget.txt
dump; cp out/w.xml out/desk.xml
if ! grep -q 'content-desc="Пауза"' out/w.xml; then adb shell input swipe 900 900 100 900 200; sleep 2; see desk2; dump; fi
grep -q 'content-desc="Пауза"' out/w.xml || fail "на рабочем столе нет виджета с паузой"
hit Пауза; sleep 2; see desk_paused; [ "$(playing)" = state=PAUSED ] || fail "пауза на виджете не сработала"
hit Играть; sleep 2; [ "$(playing)" = state=PLAYING ] || fail "«играть» на виджете не сработало"
t=$(title); hit Дальше; sleep 2; [ "$(title)" != "$t" ] || fail "«дальше» на виджете не сработало"
see desk_next
# Приложение выгружено: нажатие должно поднять его и вернуть музыку. force-stop нельзя, после него Android выключает и виджеты
adb shell "echo resume > $D/files/demo_screen.txt"; sleep 6; hit Пауза; sleep 3; adb shell am kill $P; sleep 2; adb shell pidof $P >/dev/null && adb shell kill -9 "$(adb shell pidof $P | tr -d '\r')"; sleep 3
adb shell pidof $P >/dev/null && echo "SMOKE NOTE: процесс ожил сам"
hit Играть; sleep 7; see desk_revived; [ "$(playing)" = state=PLAYING ] || fail "виджет не поднял выгруженное приложение: $(playing)"
adb shell "test -e $D/files/crash.txt" && fail "crash.txt"

# Полный перенос: сохраняем, «переезжаем», стираем приложение, загружаем и сверяем
key() { dump; read -r a b c d <<< "$(grep -oP 'class="android.widget.EditText".*?bounds="\K[^"]+' out/w.xml | head -1 | tr '][,' '   ')"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 1; adb shell input text "$1"; sleep 1; }
saw() { for i in $(seq "${2:-15}"); do dump; grep -q "$1" out/w.xml && return 0; sleep 1; done; return 1; }
go layer:move 7; see move1
was=$(adb shell "md5sum $D/databases/shelf.db $D/files/lyrics/u1.v2.json" | cut -c1-32 | tr '\n' ' '); home=$(cat out/home_saved.txt)
hit 'Сохранить всё в файл'; key parol123; see move2; hit Дальше; sleep 3; see move3; hit '(?i)save(?-i)'
saw 'Файл готов' 40 || { see move_fail; fail "файл переноса не сохранился"; }
see move4; hit Переезжаю; see move5; launch 5; saw 'Ты переехал' 5 || fail "переехавшая копия снова запустилась"
adb shell pm clear $P >/dev/null; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
launch 8; hit 'Другие параметры'; see move6; hit 'Перенести из файла'; sleep 1; hit 'Загрузить из файла'; sleep 3; see move7
saw 'xmfull' 3 || { hit 'Show roots'; hit 'Downloads'; sleep 2; see move7b; }
hit 'xperia-music[^"]*xmfull[^"]*'; sleep 2; key netotparol; hit Загрузить; saw 'Неверный пароль' 15 || fail "чужой пароль подошёл"; see move8; hit Понятно
saw 'Загрузить из файла' 2 || { hit 'Другие параметры'; hit 'Перенести из файла'; }
hit 'Загрузить из файла'; sleep 3; hit 'xperia-music[^"]*xmfull[^"]*'; sleep 2; key parol123; hit Загрузить; sleep 12; see move9
now=$(adb shell "md5sum $D/databases/shelf.db $D/files/lyrics/u1.v2.json" | cut -c1-32 | tr '\n' ' '); [ "$was" = "$now" ] || fail "после переноса файлы другие: $was / $now"
[ "$(adb shell cat $D/shared_prefs/settings.xml | grep -o 'name="home">[^<]*')" = "$home" ] || fail "настройки не переехали"
adb shell pidof $P >/dev/null || fail "после переноса приложение не запустилось"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"
