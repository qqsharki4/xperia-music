#!/usr/bin/env bash
# Запуск APK на эмуляторе без сети: старт, TDLib, Python-плагин. Скриншоты в out/
set -u
P=icu.xperia.omut; D=/data/data/$P; mkdir -p out
fail() { echo "SMOKE FAIL: $1"; adb logcat -d > out/logcat.txt; adb exec-out screencap -p > out/fail.png; adb shell "cat $D/files/crash.txt" 2>/dev/null; grep -E "AndroidRuntime|FATAL|UnsatisfiedLink|SIGSEGV|SIGABRT|DEBUG   " out/logcat.txt | head -60; exit 1; }
shot() { adb exec-out screencap -p > "out/$1.png"; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > "out/$1.xml"; }
launch() { adb shell am force-stop $P; adb shell am start -W -n $P/icu.xperia.music.MainActivity >/dev/null; sleep "$1"; adb shell pidof $P >/dev/null || fail "процесс умер"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"; }

adb root >/dev/null; sleep 3; adb wait-for-device
adb shell wm size 1080x2340; adb shell wm density 420
adb shell settings put global hide_error_dialogs 1 # зависший лаунчер эмулятора иначе закрывает экран окошком
adb shell svc wifi disable; adb shell svc data disable
adb install -r "$1" || fail "установка"
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
# PART=widgets: виджеты на рабочем столе. PART=screens: вход, плагин и вид всех экранов. PART=live: жесты, музыка, шторка, плеер. Без PART идёт всё подряд
PART=${PART:-all}
if [ $PART = screens ] || [ $PART = all ]; then
launch 12; shot 1_keys
press() { read -r a b c d <<< "$(grep -oP "$1\".*?bounds=\"\K[^\"]+" "out/$2.xml" | head -1 | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "на входе нет «$1»"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 3; }
grep -q 'Номер телефона' out/1_keys.xml || fail "вход начинается не с номера"
press 'content-desc="Другие параметры' 1_keys; shot 1_menu; press 'text="Ключи Telegram API' 1_menu; shot 1_dialog
grep -q api_hash out/1_dialog.xml || fail "нет окошка с ключами"
fi

adb shell am force-stop $P
U=$(adb shell stat -c %u $D | tr -d '\r')
cat > settings.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="accounts">[{"id":0,"api_id":11111,"api_hash":"00000000000000000000000000000000","name":"","target":0,"chats":[]}]</string><int name="active" value="0" /></map>
X
cat > plugins.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="list">[{"id":"smoke","name":"s","version":"1","author":"","description":"","enabled":true}]</string></map>
X
adb shell "mkdir -p $D/shared_prefs $D/files/plugins"
adb push settings.xml plugins.xml $D/shared_prefs/ >/dev/null
adb push tests/smoke_plugin.py $D/files/plugins/smoke.py >/dev/null
adb shell "chown -R $U:$U $D/shared_prefs $D/files; restorecon -RF $D"
if [ $PART = screens ] || [ $PART = all ]; then
launch 25; shot 2_phone
grep -q 'Номер телефона' out/2_phone.xml || fail "TDLib не дошёл до ввода номера"
adb shell cat $D/files/plugins/smoke/settings.json | tee out/plugin.json | grep -q loaded || fail "плагин не загрузился"
press 'content-desc="Другие параметры' 2_phone; shot 2_menu; press 'text="Настройки прокси' 2_menu; shot 3_proxy
grep -q 'Без прокси' out/3_proxy.xml || fail "нет экрана прокси"
press 'text="WEB' 3_proxy; shot 3_web; grep -q 'Адрес сайта' out/3_web.xml || fail "нет веб-прокси"
adb shell input keyevent BACK; sleep 2; press 'content-desc="Выбрать страну' 2_phone; shot 4_list; press 'content-desc="Поиск' 4_list; adb shell input text 998; sleep 2; shot 4_country
grep -q 'Узбекистан' out/4_country.xml || fail "нет страны по коду"
press 'text="[^"]*Узбекистан' 4_country; sleep 1; shot 5_number
for k in 9 0 1; do press "text=\"$k" 5_number; done
adb shell input text 234567; sleep 1; shot 6_number
grep -q '+998 90 123 45 67' out/6_number.xml || fail "номер набрался неправильно"
press 'content-desc="Готово' 6_number; shot 7_sure; grep -q 'Правильно ли указан номер' out/7_sure.xml || fail "не спросил про номер"
press 'text="Изменить' 7_sure; shot 8_edit; grep -q 'Правильно ли' out/8_edit.xml && fail "вопрос про номер не закрылся"
adb shell pidof $P >/dev/null || fail "процесс умер"

fi

# Экраны с демо-данными
python3 tests/demo_data.py demo.json history.db shelf.db u1.json || fail "демо-данные"
adb shell am force-stop $P
adb shell "rm -f $D/shared_prefs/plugins.xml $D/databases/*; mkdir -p $D/databases $D/files/lyrics"
sed 's/"name":"","target":0,"chats":\[\]/"name":"Ник","target":1,"chats":[{"id":1,"title":"Моя музыка"},{"id":2,"title":"Для дороги"}]/' settings.xml > s2.xml
adb push s2.xml $D/shared_prefs/settings.xml >/dev/null
adb push demo.json $D/files/demo.json >/dev/null; adb push history.db $D/databases/history.db >/dev/null
adb push shelf.db $D/databases/shelf.db >/dev/null; adb push u1.json $D/files/lyrics/u1.v2.json >/dev/null
cat > /tmp/wav.py <<'X'
import wave,math,struct
w=wave.open('demo.wav','wb'); w.setparams((1,2,22050,0,'NONE','')); w.writeframes(b''.join(struct.pack('<h',int(6000*math.sin(i*0.06))) for i in range(22050*90)))
X
if [ $PART = widgets ] || [ $PART = move ] || [ $PART = artist ]; then . tests/smoke_$PART.sh; adb logcat -d > out/logcat.txt; echo "SMOKE OK $PART"; exit 0; fi

# Только плавность: коммит с [lag] в описании
if [ -n "${LAG:-}" ]; then
  python3 /tmp/wav.py; adb push demo.wav $D/files/demo.wav >/dev/null; . tests/lag.sh
  measure warm 770 1827 1630; measure new 770 1827 1630
  sed 's#</map>#<boolean name="glow" value="false" /></map>#' s2.xml > s3.xml; adb push s3.xml $D/shared_prefs/settings.xml >/dev/null; adb shell "chown -R $U:$U $D/shared_prefs; restorecon -RF $D"
  measure noglow 770 1827 1630
  adb install -r -d old/*.apk; measure old 820 142 1630; measure old2 820 142 1630
  adb logcat -d > out/logcat.txt; echo "SMOKE OK (только плавность)"; exit 0
fi
if [ $PART = screens ] || [ $PART = all ]; then
for theme in yes no; do
  adb shell cmd uimode night $theme >/dev/null
  for s in 0 1 2 3 player queue lyrics albums playlists artists "layer:album/плёнка|лето в осаке" layer:playlist/2 "layer:artist/Лето в Осаке" layer:fill/3 layer:history layer:transfer layer:icon layer:look proxy plugins scan login:phone login:code login:password login:qr login:chats; do
    [ $theme = no ] && case $s in 0|2|layer:look|player|lyrics|login:phone) ;; *) continue;; esac
    adb shell am force-stop $P
    adb shell "echo '$s' > $D/files/demo_screen.txt; chown -R $U:$U $D/shared_prefs $D/files $D/databases; restorecon -RF $D"
    launch 5
    n=$(echo "$s" | sed 's/layer://; s/:/_/; s#/.*##')
    adb exec-out screencap -p > "out/demo_${n}_night_$theme.png"
    if [ $s = scan ]; then for k in 1 2 3 4 5 6 7 8; do adb exec-out screencap -p > out/scan_$k.png; sleep 1; done; fi
    case $s in layer:playlist/2) adb shell input swipe 400 1500 400 1500 900; sleep 2; adb exec-out screencap -p > out/demo_menu.png;; esac
    if [ $s = 2 ] && [ $theme = yes ]; then for k in 1 2 3 4 5; do adb shell input swipe 540 1450 540 300 500; sleep 1; adb exec-out screencap -p > out/demo_2_$k.png; done; fi
  done
done

# Другое оформление: тема, свой цвет, скругление, фон плеера
adb shell cmd uimode night yes >/dev/null; k=0
for v in "1 2 145 8 0 1" "3 2 25 34 1 2" "2 0 284 26 1 3" "1 0 284 0 0 3" "3 1 284 26 1 1"; do
  read -r th so hu co ga ba <<< "$v"; k=$((k+1))
  sed "s#</map>#<int name=\"look_theme\" value=\"$th\" /><int name=\"look_source\" value=\"$so\" /><int name=\"look_hue\" value=\"$hu\" /><int name=\"look_corner\" value=\"$co\" /><int name=\"look_gap\" value=\"$ga\" /><int name=\"look_back\" value=\"$ba\" /></map>#" s2.xml > s4.xml
  for s in 0 player layer:look; do
    adb shell am force-stop $P; adb push s4.xml $D/shared_prefs/settings.xml >/dev/null
    adb shell "echo '$s' > $D/files/demo_screen.txt; chown -R $U:$U $D/shared_prefs $D/files; restorecon -RF $D"
    launch 5; adb exec-out screencap -p > "out/look${k}_${s#layer:}.png"
  done
done
adb shell am force-stop $P; adb push s2.xml $D/shared_prefs/settings.xml >/dev/null; adb shell "chown -R $U:$U $D/shared_prefs; restorecon -RF $D"

fi
if [ $PART = screens ]; then adb logcat -d > out/logcat.txt; echo "SMOKE OK $PART"; exit 0; fi

# Жест «назад»: экран тянется за пальцем, под ним виден предыдущий. Отпустил, и он закрылся
adb shell am force-stop $P
adb shell "echo back > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"
launch 5
adb exec-out screencap -p > out/back_half.png; sleep 7
adb exec-out screencap -p > out/back_done.png; adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/back.xml
grep -q 'Недавно добавлено' out/back.xml || fail "жест назад не вернул на главную"
# Свайп вправо посреди экрана: экран едет за пальцем. Чуть потянул и отпустил: остаётся, дальше четверти: закрывается
where() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/where.xml; grep -q "$1" out/where.xml; }
adb shell "echo layer:history > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"; launch 5
adb shell input swipe 300 1300 480 1310 900; sleep 2; where 'text="История"' || fail "короткий свайп закрыл экран"
where 'Недавно добавлено' && fail "закрытый экран виден чтецу"
adb shell input swipe 200 1300 900 1500 2500 & sleep 1.6; adb exec-out screencap -p > out/swipe_half.png; wait $!; sleep 2
adb exec-out screencap -p > out/swipe_done.png; where 'Недавно добавлено' || fail "свайп вправо не закрыл экран"
where 'text="История"' && fail "экран остался после свайпа"
adb shell pidof $P >/dev/null || fail "процесс умер"

# Настоящее воспроизведение: музыка идёт, в шторке есть обложка
python3 -c "
import wave,math,struct
w=wave.open('demo.wav','wb'); w.setparams((1,2,22050,0,'NONE','')); w.writeframes(b''.join(struct.pack('<h',int(6000*math.sin(i*0.06))) for i in range(22050*90)))"
adb push demo.wav $D/files/demo.wav >/dev/null
adb shell am force-stop $P
adb shell "echo play > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"
launch 12
adb exec-out screencap -p > out/play_app.png
adb shell input keyevent HOME; sleep 2; adb shell cmd statusbar expand-notifications; sleep 4
adb exec-out screencap -p > out/play_shade.png
adb shell dumpsys media_session > out/media_session.txt
adb shell dumpsys notification --noredact | grep -A60 "pkg=$P" > out/notification.txt
grep -A25 "package=$P" out/media_session.txt | grep -qE 'state=(PLAYING|3)' || fail "музыка не играет в фоне"
grep -q "Повтор: выключен" out/notification.txt || fail "нет кнопки повтора"
# Кнопки в шторке нажимаются (координаты для экрана 1080x2340, как задано выше)
adb shell input tap 974 904; sleep 2; adb shell input tap 848 904; sleep 3
adb exec-out screencap -p > out/play_shade2.png
adb shell dumpsys notification --noredact | grep -A60 "pkg=$P" > out/notification2.txt
grep -q "Повтор: вся очередь" out/notification2.txt || fail "повтор из шторки не переключился"
grep -q "Вперемешку: включено" out/notification2.txt || fail "перемешивание из шторки не переключилось"
grep -qE 'android.largeIcon=Icon' out/notification.txt || fail "в уведомлении нет обложки"
# Поиск по своей музыке: клавиатура не закрывается после первой буквы. Повторное нажатие на трек ставит паузу
tap() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > "out/$2.xml"
  read -r a b c d <<< "$(grep -oP "text=\"$1\".*?bounds=\"\K[^\"]+" "out/$2.xml" | head -1 | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "не нашёл «$1»"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); }
playing() { adb shell dumpsys media_session | grep -A25 "package=$P" | grep -m1 -oE 'state=(PLAYING|PAUSED)'; }
adb shell cmd statusbar collapse; adb shell am start -n $P/icu.xperia.music.MainActivity >/dev/null; sleep 3
tap 'Найти в моей музыке' list; sleep 2; adb shell input text n; sleep 2; adb shell input text eon; sleep 2
adb exec-out screencap -p > out/typing.png
tap 'Neon Rain' typing
grep -q 'text="neon"' out/typing.xml || fail "поле поиска потеряло фокус при вводе"
sleep 3; [ "$(playing)" = state=PLAYING ] || fail "трек из списка не включился"
tap 'Neon Rain' typing2; sleep 2; [ "$(playing)" = state=PAUSED ] || fail "повторное нажатие не поставило паузу"
tap 'Neon Rain' typing3; sleep 2; [ "$(playing)" = state=PLAYING ] || fail "третье нажатие не продолжило"
# Нашли трек поиском, а играет весь список: «дальше» включает другой трек, а не тот же самый
adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 2
now=$(adb shell dumpsys media_session | grep -A40 "package=$P" | grep -m1 -oP 'description=\K[^,]+'); [ -n "$now" ] && [ "$now" != "Neon Rain" ] || fail "после поиска в очереди один трек: $now"
# Свернули и вернулись: клавиатура сама не вылезает
adb shell input keyevent HOME; sleep 2; adb shell am start -n $P/icu.xperia.music.MainActivity >/dev/null; sleep 3
adb exec-out screencap -p > out/return.png
adb shell dumpsys input_method | grep -q 'mInputShown=true' && fail "после возврата открылась клавиатура"

# Ушли на другую вкладку и вернулись: поиск на месте
desc() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/tabs.xml
  read -r a b c d <<< "$(grep -oP "content-desc=\"$1\".*?bounds=\"\K[^\"]+" out/tabs.xml | tail -1 | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "не нашёл кнопку «$1»"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; }
desc Поиск; adb exec-out screencap -p > out/tab_search.png; desc Музыка
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'text="neon"' || fail "поиск сбросился после другой вкладки"

# Удаление: меню, вопрос, и трек пропадает из списка
desc Ещё; adb exec-out screencap -p > out/track_menu.png; tap 'Удалить из чата' delete; sleep 2; adb exec-out screencap -p > out/delete.png
tap Удалить delete2; sleep 2; adb exec-out screencap -p > out/deleted.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'Ничего не нашлось' || fail "удалённый трек остался в списке"

# Нажатие сбоку от нижнего меню ничего под ним не включает
desc Музыка; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 1; tap neon beside; sleep 1; adb shell input keyevent KEYCODE_MOVE_END; for k in 1 2 3 4; do adb shell input keyevent DEL; done; sleep 1; adb shell input keyevent BACK; sleep 2
desc Музыка; y=$(((b+d)/2)); before=$(adb shell dumpsys media_session | grep -A40 "package=$P" | grep -m1 -oP 'description=\K[^,]+')
adb exec-out screencap -p > out/beside.png
for x in 25 60 1020 1055; do adb shell input tap $x $y; sleep 1; done; adb exec-out screencap -p > out/beside2.png
[ "$(playing)" = state=PLAYING ] && [ "$(adb shell dumpsys media_session | grep -A40 "package=$P" | grep -m1 -oP 'description=\K[^,]+')" = "$before" ] || fail "нажатие сбоку от меню задело список"

# Выбор иконки: лаунчер получает другую, приложение при этом не закрывается
entry() { adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER $P | tail -1 | tr -d '\r'; }
[ "$(entry)" = "$P/icu.xperia.music.IconFunnel" ] || fail "иконка по умолчанию не та: $(entry)"
desc Настройки; adb shell input swipe 540 1500 540 900 600; sleep 2; tap 'Оформление' settings; sleep 3
tap 'Чёрная' look; adb exec-out screencap -p > out/look_curtain.png; sleep 2; adb exec-out screencap -p > out/look_black.png; tap 'Динамические цвета' look2; sleep 2; adb exec-out screencap -p > out/look_own.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/look3.xml; grep -q 'Мятный' out/look3.xml || fail "не открылся выбор своего цвета"
adb shell input swipe 540 1700 540 500 500; sleep 2; adb exec-out screencap -p > out/look_down.png; adb shell input swipe 540 1700 540 300 400; sleep 2; adb exec-out screencap -p > out/look_end.png
tap 'Вернуть как было' look4; sleep 2; adb shell input swipe 540 600 540 2000 200; sleep 2; adb exec-out screencap -p > out/look_reset.png
tap 'Иконка приложения' look5; sleep 3; adb exec-out screencap -p > out/icons.png
tap Смерч icons; sleep 3; [ "$(entry)" = "$P/icu.xperia.music.IconTornado" ] || fail "иконка не сменилась: $(entry)"
tap Cyberpunk icons2; sleep 4; adb exec-out screencap -p > out/icons2.png
[ "$(entry)" = "$P/icu.xperia.music.IconTornadoCyberpunk" ] || fail "стиль иконки не сменился: $(entry)"
[ "$(adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER | grep -c "$P/")" = 1 ] || fail "у приложения не один значок"
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'Стиль' || fail "приложение закрылось при смене иконки"
adb shell input swipe 540 1500 540 500 500; sleep 3; adb exec-out screencap -p > out/icons3.png
adb shell input keyevent HOME; sleep 2; adb shell input swipe 540 1900 540 500 300; sleep 3; adb exec-out screencap -p > out/launcher.png; adb shell input keyevent HOME; sleep 1
adb shell am start -W -n $P/icu.xperia.music.IconTornadoCyberpunk | grep -q 'Status: ok' || fail "новая иконка не открывает приложение"; sleep 2; adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 2; desc Музыка

# «Добавить аккаунт» и назад: снова настройки, а не главная
desc Настройки; adb shell input swipe 540 700 540 1800 200; sleep 2; adb exec-out screencap -p > out/add0.png; tap 'Добавить аккаунт' add; sleep 9; seen0() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q "$1"; }
adb exec-out screencap -p > out/add1.png; seen0 'Номер телефона' || fail "новый аккаунт начинается не с номера"
# Палец ведёт вход вправо: из-под него видны настройки. Вернул палец, и вход остался
adb shell input motionevent DOWN 300 500; for x in 400 500 600 700; do adb shell input motionevent MOVE $x 500; done; sleep 1; adb exec-out screencap -p > out/add_drag.png
for x in 600 500 400 310; do adb shell input motionevent MOVE $x 500; done; sleep 1; adb shell input motionevent UP 310 500; sleep 2; seen0 'Номер телефона' || fail "вход закрылся, хотя палец вернули"
# Увёл дальше четверти: вход закрылся, снова настройки (жеста системы здесь нет, у эмулятора кнопки)
adb shell input motionevent DOWN 2 1000; for x in 60 160 300 420; do adb shell input motionevent MOVE $x 1000; done; sleep 1; adb exec-out screencap -p > out/add_out.png; adb shell input motionevent UP 420 1000; sleep 4
adb exec-out screencap -p > out/add2.png; seen0 'Добавить аккаунт' || fail "после отмены входа открылись не настройки"
seen0 'Новый аккаунт' && fail "отменённый аккаунт остался в списке"; desc Музыка

# Закрыли приложение совсем: трек и место в нём остались
info() { adb shell dumpsys media_session | grep -A40 "package=$P"; }
# Демо-трек идёт 90 секунд. Под самый конец он успел бы смениться сам, поэтому тогда начинаем его заново
[ "$(info | grep -m1 -oP ' position=\K[0-9]+' | head -1)" -gt 60000 ] && adb shell input keyevent KEYCODE_MEDIA_PREVIOUS
sleep 6; adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2
was=$(info | grep -m1 -oP 'description=\K[^,]+'); ms=$(info | grep -m1 -oP ' position=\K[0-9]+' | head -1); echo "остановились: $was, $ms мс"
[ "${ms:-0}" -gt 4000 ] || fail "слишком рано остановились: ${ms:-нет}"
adb shell am force-stop $P
adb shell "echo resume > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"
launch 5; adb exec-out screencap -p > out/resume.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/resume.xml; grep -q "$was" out/resume.xml || fail "после перезапуска нет трека $was"
[ "$(playing)" = state=PLAYING ] && fail "после перезапуска музыка включилась сама"
adb shell input tap 794 1630; sleep 2
[ "$(playing)" = state=PLAYING ] || fail "после перезапуска трек не продолжается"
[ "$(info | grep -m1 -oP 'description=\K[^,]+')" = "$was" ] || fail "после перезапуска играет другой трек"
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 2; now=$(info | grep -m1 -oP ' position=\K[0-9]+' | head -1); echo "продолжили: $now мс"
[ "${now:-0}" -ge "$ms" ] && [ "$now" -lt $((ms+15000)) ] || fail "место в треке забылось: было $ms, стало ${now:-нет}"

# Звук забрало другое приложение (на 8-й и 16-й секунде). Одного нажатия хватает: сначала с наушников, потом в приложении
until_state() { for k in $(seq 20); do [ "$(playing)" = "state=$1" ] && return 0; sleep 0.5; done; return 1; }
adb shell am force-stop $P
adb shell "echo focus > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"
launch 3
until_state PLAYING || fail "музыка не включилась"
# Повтор и перемешивание, включённые до перезапуска, остались включены
sleep 1; adb shell dumpsys notification --noredact | grep -A60 "pkg=$P" > out/notification3.txt
grep -q "Повтор: вся очередь" out/notification3.txt || fail "повтор забылся после перезапуска"
grep -q "Вперемешку: включено" out/notification3.txt || fail "перемешивание забылось после перезапуска"
until_state PAUSED || fail "звук не перехватился"
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1; [ "$(playing)" = state=PLAYING ] || fail "кнопка на наушниках не вернула звук с одного раза"
until_state PAUSED || fail "звук не перехватился второй раз"
adb shell input tap 794 1630; sleep 1; [ "$(playing)" = state=PLAYING ] || fail "кнопка в приложении не вернула звук с одного раза"

# Большой плеер вживую: обложка едет за пальцем, смахивание включает следующий, текст течёт, меню и перемотка работают
title() { adb shell dumpsys media_session | grep -A40 "package=$P" | grep -m1 -oP 'description=\K[^,]+'; }
adb shell am force-stop $P
adb push settings.xml $D/shared_prefs/ >/dev/null # дальше без повтора и перемешивания
adb shell "echo flow > $D/files/demo_screen.txt; chown -R $U:$U $D/files $D/shared_prefs; restorecon -RF $D"
launch 7
for k in 1 2 3; do adb exec-out screencap -p > out/flow_$k.png; done
adb shell input tap 770 1827; sleep 2; adb exec-out screencap -p > out/live_cover.png
[ "$(title)" = Полароид ] || fail "играет не тот трек: $(title)"
adb shell input motionevent DOWN 800 700; for x in 740 680 600 520; do adb shell input motionevent MOVE $x 700; done
adb exec-out screencap -p > out/live_drag.png
adb shell input motionevent MOVE 300 700; adb shell input motionevent UP 300 700; sleep 2
[ "$(title)" = "Neon Rain" ] || fail "смахивание обложки не переключило трек: $(title)"
adb exec-out screencap -p > out/live_next.png
adb shell input motionevent DOWN 762 1637; sleep 1; adb exec-out screencap -p > out/live_hold.png; adb shell input motionevent UP 762 1637; sleep 1
[ "$(title)" = "Neon Rain" ] || fail "удержание переключило трек"
adb shell input tap 1000 140; sleep 2; adb exec-out screencap -p > out/live_menu.png
adb shell input tap 800 1104; sleep 12; adb exec-out screencap -p > out/live_sources.png; adb shell input keyevent BACK; sleep 2
adb shell input tap 945 1827; sleep 2; adb exec-out screencap -p > out/live_queue.png
adb shell input tap 400 300; sleep 3; adb exec-out screencap -p > out/live_find.png; adb shell input keyevent BACK; sleep 1
# Первое «назад» убрало клавиатуру, второе закончило поиск, третье сворачивает плеер, а не открывает обложку
adb shell input keyevent BACK; sleep 1
adb shell input keyevent BACK; sleep 2; adb exec-out screencap -p > out/live_back.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'Найти в моей музыке' || fail "жест назад не свернул плеер"
adb shell input tap 300 1630; sleep 3; adb exec-out screencap -p > out/live_again.png
# До сворачивания была открыта очередь, она и должна вернуться: её кнопка залита тёмным, кнопка текста бледная
python3 - out/live_again.png <<'X' || fail "плеер забыл, что была открыта очередь"
import sys
from PIL import Image
p=Image.open(sys.argv[1]).convert("L"); text,queue=p.getpixel((720,1800)),p.getpixel((900,1800))
print("кнопки: текст",text,"очередь",queue); sys.exit(not queue+60<text)
X
# Плеер стягивается вниз и со списка, и с кнопки «играть», а музыка при этом не останавливается
drag() { adb shell input motionevent DOWN $1 $2; for d in 40 90 150 220 280; do adb shell input motionevent MOVE $1 $(($2+d)); done; adb exec-out screencap -p > out/$3.png; adb shell input motionevent UP $1 $(($2+280)); sleep 2
  adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'Найти в моей музыке' || fail "свайп вниз не свернул плеер: $3"; [ "$(playing)" = state=PLAYING ] || fail "свайп задел кнопку: $3"; adb shell input tap 300 1630; sleep 2; }
drag 540 600 drag_list
drag 540 1600 drag_play
adb shell input tap 945 1827; sleep 2
adb shell input motionevent DOWN 540 500; for y in 600 800 1000; do adb shell input motionevent MOVE 540 $y; done; adb exec-out screencap -p > out/live_pull.png
adb shell input motionevent UP 540 1000; sleep 2; adb exec-out screencap -p > out/live_closed.png
adb shell pidof $P >/dev/null || fail "процесс умер"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"

if [ $PART != screens ]; then
# Поиск в большом плеере: найденный трек включается, а очередь остаётся целой
adb shell input tap 300 1630; sleep 3; adb shell input tap 945 1827; sleep 2; adb shell input tap 400 300; sleep 2; adb shell input text tidal; sleep 2; adb exec-out screencap -p > out/find_typed.png
tap Tidal find; sleep 3; adb exec-out screencap -p > out/find_done.png
[ "$(title)" = Tidal ] || fail "найденный в плеере трек не включился: $(title)"
# Как в етг: запрос после нажатия остаётся, «назад» убирает клавиатуру, следующее стирает запрос
seen() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/seen.xml; grep -q "$1" out/seen.xml; }
seen 'text="tidal"' || fail "запрос в плеере стёрся после нажатия на трек"
adb shell input keyevent BACK; sleep 2; adb exec-out screencap -p > out/find_kept.png; seen 'text="tidal"' || fail "запрос стёрся вместе с клавиатурой"
adb shell input keyevent BACK; sleep 2; adb exec-out screencap -p > out/find_left.png; seen 'text="tidal"' && fail "«назад» не закончило поиск"
seen 'Картонный космос' || fail "после поиска очередь не на играющем треке"
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q 'Трек 12 из 12' || fail "после поиска в плеере очередь обрезалась"
# Сердечко ставится сразу, а снимается только после подтверждения
heart() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/heart.xml
  read -r a b c d <<< "$(grep -oP "content-desc=\"$1\".*?bounds=\"\K[^\"]+" out/heart.xml | head -1 | tr '][,' '   ')"; [ -n "${d:-}" ]; }
if heart "В любимое"; then adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; fi
heart "Убрать из любимого" || fail "сердечко не поставилось"
adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; adb exec-out screencap -p > out/unlike.png
tap Отмена unlike; sleep 2; heart "Убрать из любимого" || fail "сердечко снялось без подтверждения"
adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; tap Убрать unlike; sleep 2
heart "В любимое" || fail "сердечко не снялось после подтверждения"
# «Играть следующим» переносит трек, а не добавляет второй: играл 12-й из 12, стал 11-м из 12
adb shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1
read -r a b c d <<< "$(grep -oP 'text="Февраль".*?bounds="\K[^"]+' out/heart.xml | head -1 | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "в очереди не видно трека «Февраль»"
adb shell input swipe $(((a+c)/2)) $(((b+d)/2)) $(((a+c)/2)) $(((b+d)/2)) 900; sleep 2; tap 'Играть следующим' next_menu; sleep 2; adb exec-out screencap -p > out/next.png
seen 'Трек 11 из 12' || fail "трек «следующим» не переехал, а добавился ещё раз"
adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 3; [ "$(title)" = Февраль ] || fail "следующим сыграл не тот трек: $(title)"
# «Дальше от него»: Golden Hour стоит шестым. Он играет следующим, за ним седьмой, а три перепрыгнутых остаются выше
adb shell am force-stop $P; adb shell "echo flow > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"; launch 6
adb shell input tap 945 1827; sleep 2; adb exec-out screencap -p > out/rules_queue.png
adb shell input keyevent KEYCODE_MEDIA_PREVIOUS; sleep 1 # на начало трека: демо короткое и сменилось бы само
desc 'Настройки очереди'; tap 'Дальше от него' rules; sleep 2; adb exec-out screencap -p > out/rules.png; adb shell input keyevent BACK; sleep 2
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/jump.xml
read -r a b c d <<< "$(grep -oP 'text="Golden Hour".*?bounds="\K[^"]+' out/jump.xml | head -1 | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "в очереди не видно Golden Hour"
adb shell input swipe $(((a+c)/2)) $(((b+d)/2)) $(((a+c)/2)) $(((b+d)/2)) 900; sleep 2; tap 'Играть следующим' jump_menu; sleep 2; adb exec-out screencap -p > out/jump.png
[ "$(title)" = Полароид ] || fail "прыжок прервал играющий трек: $(title)"
seen 'Трек 5 из 12' || fail "перепрыгнутые треки не остались выше"
adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 2; [ "$(title)" = "Golden Hour" ] || fail "после прыжка сыграл не тот трек: $(title)"
adb shell input keyevent KEYCODE_MEDIA_NEXT; sleep 2; [ "$(title)" = "Последний рейс домой" ] || fail "очередь не пошла дальше от поставленного трека: $(title)"
# Длина не указана ни в Telegram, ни в файле (tests/nolength.m4a, 40 секунд): её надо измерить, показать и запомнить
python3 -c "
import json
t=json.load(open('demo.json'))
for x in t: x['d']=0
json.dump(t,open('demo0.json','w'),ensure_ascii=False)"
adb shell am force-stop $P
adb push demo0.json $D/files/demo.json >/dev/null; adb push tests/nolength.m4a $D/files/demo.wav >/dev/null
adb shell "echo play > $D/files/demo_screen.txt; chown -R $U:$U $D/files; restorecon -RF $D"
launch 10
[ "$(playing)" = state=PLAYING ] || fail "файл без длины не играет"
adb shell cat $D/shared_prefs/lengths.xml | tee out/lengths.xml | grep -qE 'value="(39|40)"' || fail "длина трека не измерена"
adb shell input tap 300 1630; sleep 3; adb exec-out screencap -p > out/length_player.png
adb shell input keyevent BACK; sleep 1; adb shell input swipe 540 1450 540 700 500; sleep 2; adb exec-out screencap -p > out/length_list.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml > out/length.xml; grep -qE '· 0:(39|40)' out/length.xml || fail "в списке нет измеренной длины"
# История: повторы склеены и раскрываются, день выбирается в календаре
adb shell am force-stop $P; adb shell "rm -f $D/databases/history.db*"; adb push history.db $D/databases/history.db >/dev/null
adb shell "echo layer:history > $D/files/demo_screen.txt; chown -R $U:$U $D/files $D/databases; restorecon -RF $D"
launch 5; adb exec-out screencap -p > out/history.png; adb shell input swipe 540 1500 540 900 600; sleep 2
tap '×[1-3][0-9]' history; sleep 2; adb exec-out screencap -p > out/history_open.png; seen 'text="Включить"' || fail "повторы в истории не раскрылись"
tap Включить history_play; sleep 3; [ "$(playing)" = state=PLAYING ] || fail "трек из истории не включился"
size=$(adb shell dumpsys media_session | grep -A60 "package=$P" | grep -m1 -oP 'queueTitle=.*size=\K[0-9]+'); [ "${size:-0}" = 12 ] || fail "из истории включился не весь плейлист: ${size:-нет}"
tap Вчера history2; sleep 2; adb exec-out screencap -p > out/history_day.png; seen 'Вчера · ' || fail "фильтр «Вчера» пустой"
tap 'Сегодня' history3; sleep 1; adb shell input swipe 900 400 200 400 300; sleep 1; tap 'Выбрать день' history4; sleep 2; adb exec-out screencap -p > out/history_pick.png
tap Показать history5; sleep 2; adb exec-out screencap -p > out/history_picked.png
adb shell pidof $P >/dev/null || fail "процесс умер"
fi

adb logcat -d > out/logcat.txt
echo "SMOKE OK $PART"
