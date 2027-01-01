#!/usr/bin/env bash
# Плагины на эмуляторе: перехват функций (сборка под x86_64) и места в интерфейсе. Скриншоты в out/
set -u
P=icu.xperia.omut; D=/data/data/$P; mkdir -p out
fail() { echo "SMOKE FAIL: $1"; adb logcat -d > out/logcat.txt; adb exec-out screencap -p > out/fail.png; adb shell "cat $D/files/crash.txt" 2>/dev/null; grep -E "AndroidRuntime|FATAL|SIGSEGV|SIGABRT|DEBUG   |python" out/logcat.txt | head -60; exit 1; }
shot() { adb exec-out screencap -p > "out/$1.png"; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > "out/$1.xml"; }
launch() { adb shell am force-stop $P; adb shell am start -W -n $P/icu.xperia.music.MainActivity >/dev/null; sleep "$1"; adb shell pidof $P >/dev/null || fail "процесс умер"; adb shell "test -e $D/files/crash.txt" && fail "crash.txt"; }
own() { adb shell "chown -R $U:$U $D/shared_prefs $D/files $D/databases; restorecon -RF $D"; }
screen() { adb shell am force-stop $P; adb shell "echo '$1' > $D/files/demo_screen.txt"; own; }
BAD=0; miss() { echo "SMOKE MISS: $1"; BAD=1; } # не останавливает проверку, чтобы за раз увидеть все ошибки
has() { grep -q "$1" "out/$2.xml" || miss "на экране $2 нет «$1»"; }
press() { read -r a b c d <<< "$(grep -oP "$1\".*?bounds=\"\K[^\"]+" "out/$2.xml" | head -1 | tr '][,' '   ')"; [ -n "${d:-}" ] || { miss "нет «$1»"; return; }; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; }

adb root >/dev/null; sleep 3; adb wait-for-device
adb shell wm size 1080x2340; adb shell wm density 420
adb shell settings put global hide_error_dialogs 1
adb install -r "$1" || fail "установка"
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
launch 5; adb shell am force-stop $P
U=$(adb shell stat -c %u $D | tr -d '\r')
python3 tests/demo_data.py demo.json history.db shelf.db u1.json || fail "демо-данные"
cat > settings.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="accounts">[{"id":0,"api_id":11111,"api_hash":"00000000000000000000000000000000","name":"Ник","target":1,"chats":[{"id":1,"title":"Моя музыка"}]}]</string><int name="active" value="0" /></map>
X
plugins() { printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="list">[%s]</string>%s</map>' "$(for i in $1; do printf '{"id":"%s","name":"%s","version":"1","author":"","description":"","enabled":true},' $i $i; done | sed 's/,$//')" "${2:-}" > plugins.xml; adb push plugins.xml $D/shared_prefs/plugins.xml >/dev/null; own; }
adb shell "mkdir -p $D/shared_prefs $D/files/plugins $D/databases"
adb push settings.xml $D/shared_prefs/ >/dev/null; adb push demo.json $D/files/demo.json >/dev/null
adb push history.db $D/databases/history.db >/dev/null; adb push shelf.db $D/databases/shelf.db >/dev/null
adb push tests/hook_plugin.py $D/files/plugins/probe.py >/dev/null; adb push plugins/vinyl.py $D/files/plugins/vinyl.py >/dev/null

plugins probe; screen 0; launch 14; shot 1_home
adb shell cat $D/files/plugins/probe/settings.json > out/probe.json
python3 - <<'X' || miss "перехват"
import json
checks = json.load(open("out/probe.json"))["checks"]
for k, v in checks.items(): print("HOOK", k, v)
assert len(checks) == 7 and all(v == "ok" for v in checks.values())
X
has 'Карточка плагина 0' 1_home; has 'Поверх всего' 1_home
press 'text="Нажми' 1_home; shot 2_tapped; has 'Карточка плагина 1' 2_tapped
# Долгое нажатие на строку «Все треки»
adb shell input swipe 540 1500 540 500 600; sleep 1; adb shell input swipe 540 1400 540 700 600; sleep 2; shot 2_scrolled
read -r a b c d <<< "$(grep -oP 'text="Синий понедельник · [^"]*".*?bounds="\K[^"]+' out/2_scrolled.xml | head -1 | tr '][,' '   ')"
[ -n "${d:-}" ] && adb shell input swipe $a $b $a $b 900 || miss "нет строки трека"; sleep 2; shot 3_menu; has 'Пункт плагина' 3_menu; press 'text="Пункт плагина' 3_menu; sleep 1
adb shell cat $D/files/plugins/probe/settings.json | grep -q '"picked"' || miss "пункт меню не дошёл до плагина"
press 'content-desc="Настройки' 1_home; shot 3_settings; has 'перехвачено' 3_settings
screen layer:plugin/probe/page; launch 14; shot 4_page; has 'Свой экран' 4_page; grep -qi 'обычная кнопка android' out/4_page.xml || miss 'нет настоящего View'

plugins vinyl; screen 0; launch 12; shot 5_vinyl
# Настоящий звук: пластинка во весь плеер, пауза нажатием на неё считается перехватом
python3 -c "
import wave,struct,math
w=wave.open('demo.wav','wb'); w.setparams((1,2,22050,0,'NONE','')); w.writeframes(b''.join(struct.pack('<h',int(6000*math.sin(i*0.06))) for i in range(22050*90)))"
adb push demo.wav $D/files/demo.wav >/dev/null
adb shell "mkdir -p $D/files/plugins/vinyl; echo '{\"taps\": true}' > $D/files/plugins/vinyl/settings.json"
screen flow; launch 14; shot 6_vinyl_player; has 'Полароид' 6_vinyl_player; grep -q 'Моя музыка' out/6_vinyl_player.xml && miss "открыт не плеер плагина"
adb shell input tap 540 800; sleep 3; shot 6_vinyl_paused
adb shell dumpsys media_session | grep -A40 "package=$P" | grep -q 'state=PAUSED' || miss "нажатие на пластинку не поставило паузу"
screen layer:plugin/vinyl/collection; launch 12; shot 7_collection

# Дважды упали сразу после запуска: третий раз без плагинов
printf 'import os\nfrom xmusic import Plugin\nclass Bad(Plugin):\n    id = "bad"\n    def on_load(self): os.abort()\n' > bad.py
adb push bad.py $D/files/plugins/bad.py >/dev/null; plugins bad; screen 0
for i in 1 2; do adb shell am start -W -n $P/icu.xperia.music.MainActivity >/dev/null; sleep 9; adb shell pidof $P >/dev/null && miss "плагин должен был уронить приложение"; done
launch 9; shot 8_safe; has 'Плагины отключены' 8_safe
[ $BAD = 0 ] || fail "см. SMOKE MISS выше"
adb logcat -d > out/logcat.txt; echo "SMOKE OK plugins"
