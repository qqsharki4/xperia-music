#!/usr/bin/env bash
# Плавность текста: старый APK против нового на одном и том же экране. Вызывается из smoke.sh, если рядом лежит old/*.apk
P=icu.xperia.music; D=/data/data/$P
python3 - <<'X'
import json
W="слово за словом течёт строка и не спотыкается".split(); L=[]
for t in range(0,88000,2500):
    s=2300//len(W); L.append({"t":t,"p":False,"w":[[w+(" " if k<len(W)-1 else ""),t+k*s,t+(k+1)*s] for k,w in enumerate(W)]})
json.dump({"lines":L,"plain":"","instrumental":False,"exact":True,"source":"тест"},open("lag.json","w"),ensure_ascii=False)
X
adb push lag.json $D/files/lyrics/u1.v2.json >/dev/null
measure() { # имя, x и y кнопки текста
  U=$(adb shell stat -c %u $D | tr -d '\r')
  adb shell "echo play > $D/files/demo_screen.txt; chown -R $U:$U $D/files $D/databases; restorecon -RF $D"
  adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 9
  adb shell input tap 400 "$4"; sleep 3; adb shell input tap "$2" "$3"; sleep 4
  adb shell dumpsys gfxinfo $P reset >/dev/null; sleep 12
  adb shell dumpsys gfxinfo $P > "out/gfx_$1.txt"; adb exec-out screencap -p > "out/lag_$1.png"
  echo "LAG $1: $(grep -E 'Total frames|Janky frames:|50th percentile|90th percentile|99th percentile' "out/gfx_$1.txt" | head -5 | tr -s ' \n' ' ')"
}
