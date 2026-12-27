#!/usr/bin/env bash
# Запуск APK на эмуляторе без сети: старт, TDLib, Python-плагин. Скриншоты в out/
set -u
P=icu.xperia.music; D=/data/data/$P; mkdir -p out
fail() { echo "SMOKE FAIL: $1"; adb logcat -d > out/logcat.txt; adb exec-out screencap -p > out/fail.png; adb shell "cat $D/files/crash.txt" 2>/dev/null; grep -E "AndroidRuntime|FATAL|UnsatisfiedLink|SIGSEGV|SIGABRT|DEBUG   " out/logcat.txt | head -60; exit 1; }
shot() { adb exec-out screencap -p > "out/$1.png"; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > "out/$1.xml"; }
launch() { adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep "$1"; adb shell pidof $P >/dev/null || fail "процесс умер"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"; }

adb root >/dev/null; sleep 3; adb wait-for-device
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
adb logcat -d > out/logcat.txt
echo "SMOKE OK"
