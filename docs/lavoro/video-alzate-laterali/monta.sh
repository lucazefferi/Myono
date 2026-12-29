#!/bin/bash
cd "$(dirname "$0")"; N=$(python3 -c "import json;print(int(json.load(open('tempi.json'))['FINE']*30))"); K=$(((N+3)/4)); for i in 0 1 2 3; do a=$((i*K)); b=$((a+K)); [ $b -gt $N ] && b=$N; node gira.mjs video p$i.mp4 $a $b ${2:-.6667} & done; wait; for i in 0 1 2 3; do echo "file p$i.mp4"; done > l.txt
ffmpeg -y -v error -f concat -safe 0 -i l.txt -i col.wav -af "volume=13.6dB,alimiter=limit=0.80:attack=5:release=90:level=0" -c:v copy -c:a aac -b:a 256k -ac 2 -movflags +faststart -map_metadata -1 -shortest $1; echo PRONTO
