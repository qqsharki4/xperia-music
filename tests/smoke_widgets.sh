# Часть smoke.sh: главная из блоков, экраны настройки виджетов и настоящие виджеты на рабочем столе лаунчера
python3 /tmp/wav.py; adb push demo.wav $D/files/demo.wav >/dev/null
. tests/smoke_tools.sh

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
# Лаунчер раскладывает виджеты по разным страницам: листаем, пока не найдём плеер
n=1; for way in "100 900" "100 900" "900 100" "900 100" "900 100" "900 100"; do grep -q 'content-desc="Пауза"' out/w.xml && break; n=$((n+1)); adb shell input swipe ${way% *} 1100 ${way#* } 1100 200; sleep 2; see desk$n; dump; done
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
