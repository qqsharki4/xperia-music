#!/usr/bin/env bash
# Плавность текста: старый APK против нового на одном и том же экране. Вызывается из smoke.sh, если рядом лежит old/*.apk
P=icu.xperia.omut; D=/data/data/$P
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
  adb shell am force-stop $P; adb shell am start -W -n $P/icu.xperia.music.MainActivity >/dev/null; sleep 9
  adb shell input tap 400 "$4"; sleep 3; adb shell input tap "$2" "$3"; sleep 4
  adb shell dumpsys gfxinfo $P reset >/dev/null; sleep 12
  adb shell dumpsys gfxinfo $P > "out/gfx_$1.txt"; adb exec-out screencap -p > "out/lag_$1.png"
  : > frames.txt; adb shell dumpsys gfxinfo $P reset >/dev/null
  for _ in 1 2 3 4 5 6 7; do sleep 2; adb shell dumpsys gfxinfo $P framestats >> frames.txt; done
  python3 - "$1" <<'X'
# Работа самого приложения на кадр. Время видеочипа не считаем: на эмуляторе его роль играет процессор
import sys
seen={}; head=None
for l in open("frames.txt"):
    p=l.strip().rstrip(",").split(",")
    if p[0]=="Flags": head=p; continue
    if head and len(p)==len(head) and p[0]=="0":
        f=dict(zip(head,map(int,p))); seen[f["IntendedVsync"]]=((f["SyncQueued"]-f["HandleInputStart"])/1e6,(f["IssueDrawCommandsStart"]-f["SyncStart"])/1e6)
        T=["HandleInputStart","AnimationStart","PerformTraversalsStart","DrawStart","SyncQueued"]
        if seen[f["IntendedVsync"]][0]>12: print("LAG",sys.argv[1],f["IntendedVsync"]//10**6,"spike input/anim/layout/draw",*[round((f[b]-f[a])/1e6) for a,b in zip(T,T[1:])])
def q(v,k): v=sorted(v); return round(v[min(len(v)-1,int(len(v)*k))],1)
for name,i in (("ui",0),("sync",1)):
    v=[x[i] for x in seen.values()]
    if v: print("LAG",sys.argv[1],name,"frames",len(v),"p50",q(v,.5),"p90",q(v,.9),"p99",q(v,.99),"max",q(v,1))
X
  echo "LAG $1: $(grep -E 'Total frames|Janky frames:|50th percentile|90th percentile|99th percentile' "out/gfx_$1.txt" | head -5 | tr -s ' \n' ' ')"
}
