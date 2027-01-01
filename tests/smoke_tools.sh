# Общее для частей smoke.sh, которые нажимают на кнопки по надписям
see() { adb exec-out screencap -p > "out/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > out/w.xml; }
# hit "регулярка" [какой по счёту]
hit() { dump; read -r a b c d <<< "$(grep -oP "(text|content-desc)=\"$1\".*?bounds=\"\K[^\"]+" out/w.xml | sed -n "${2:-1}p" | tr '][,' '   ')"; [ -n "${d:-}" ] || fail "на экране нет «$1»"; adb shell input tap $(((a+c)/2)) $(((b+d)/2)); sleep 2; }
go() { adb shell am force-stop $P; adb shell "echo '$1' > $D/files/demo_screen.txt; chown -R $U:$U $D; restorecon -RF $D"; launch "$2"; }
playing() { adb shell dumpsys media_session | grep -A25 "package=$P" | grep -m1 -oE 'state=(PLAYING|PAUSED)'; }
title() { adb shell dumpsys media_session | grep -A40 "package=$P" | grep -m1 -oP 'description=\K[^,]+'; }
