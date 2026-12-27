#!/usr/bin/env bash
# Запуск APK на эмуляторе без сети: старт, TDLib, Python-плагин. Скриншоты в out/
set -u
P=icu.xperia.music; D=/data/data/$P; mkdir -p out
fail() { echo "SMOKE FAIL: $1"; adb logcat -d > out/logcat.txt; adb exec-out screencap -p > out/fail.png; adb shell "cat $D/files/crash.txt" 2>/dev/null; grep -E "AndroidRuntime|FATAL|UnsatisfiedLink|SIGSEGV|SIGABRT|DEBUG   " out/logcat.txt | head -60; exit 1; }
shot() { adb exec-out screencap -p > "out/$1.png"; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > "out/$1.xml"; }
launch() { adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep "$1"; adb shell pidof $P >/dev/null || fail "процесс умер"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"; }

adb root >/dev/null; sleep 3; adb wait-for-device
adb shell wm size 1080x2340; adb shell wm density 420
adb shell svc wifi disable; adb shell svc data disable
adb install -r "$1" || fail "установка"
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
launch 12; shot 1_keys
grep -q api_hash out/1_keys.xml || fail "нет экрана ключей"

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
launch 25; shot 2_phone
grep -q 'Номер телефона' out/2_phone.xml || fail "TDLib не дошёл до ввода номера"
adb shell cat $D/files/plugins/smoke/settings.json | tee out/plugin.json | grep -q loaded || fail "плагин не загрузился"
xy=$(grep -oP 'text="Прокси этого аккаунта".*?bounds="\K[^"]+' out/2_phone.xml | head -1 | tr '][,' '   ')
read -r a b c d <<< "$xy"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 5; shot 3_proxy
grep -q 'Без прокси' out/3_proxy.xml || fail "нет экрана прокси"
adb shell pidof $P >/dev/null || fail "процесс умер"

# Экраны с демо-данными
python3 tests/demo_data.py demo.json history.db || fail "демо-данные"
adb shell am force-stop $P
adb shell "rm -f $D/shared_prefs/plugins.xml $D/databases/*; mkdir -p $D/databases"
sed 's/"name":"","target":0,"chats":\[\]/"name":"Ник","target":1,"chats":[{"id":1,"title":"Моя музыка"},{"id":2,"title":"Для дороги"}]/' settings.xml > s2.xml
adb push s2.xml $D/shared_prefs/settings.xml >/dev/null
adb push demo.json $D/files/demo.json >/dev/null; adb push history.db $D/databases/history.db >/dev/null
for theme in yes no; do
  adb shell cmd uimode night $theme >/dev/null
  for s in 0 1 2 3 player queue proxy plugins; do
    [ $theme = no ] && case $s in 1|queue|proxy|plugins) continue;; esac
    adb shell am force-stop $P
    adb shell "echo $s > $D/files/demo_screen.txt; chown -R $U:$U $D/shared_prefs $D/files $D/databases; restorecon -RF $D"
    launch 5
    adb exec-out screencap -p > out/demo_${s}_night_$theme.png
  done
done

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
adb logcat -d > out/logcat.txt
echo "SMOKE OK"
