#!/bin/bash
# pezzi.sh uscita blocchi...: dopo monta.sh, rifa' solo i blocchi indicati (10-25) e rimonta
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")"; P=$(cat py); O=$1; shift; Q=$(python3 -c "import json;print(int(json.load(open('tempi.json'))['FINE']*30)//16)")
printf '%s\n' "$@" | xargs -P4 -I{} sh -c "$P film.py \$((({}-10)*$Q)) \$((({}-9)*$Q)) 1 .5 b{}.mkv"
ffmpeg -y -v error -f concat -i l.txt -i col.wav -filter_complex "[1:a]volume=10dB,alimiter=limit=.8:level=0,loudnorm=I=-14.5:TP=-2.2:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf 23 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $O; echo PRONTO
