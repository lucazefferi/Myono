#!/bin/bash
# monta.sh uscita passo scala crf   (1 .5 23 = anteprima leggera, 1 1 17 = alta qualita'): 16 blocchi, 4 alla volta
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")"; P=$(cat py); N=$(python3 -c "import json;print(int(json.load(open('tempi.json'))['FINE']*30)//16*16)"); Q=$((N/16)); rm -f l.txt b??.mkv
for i in $(seq 10 25); do echo "file b$i.mkv" >> l.txt; done
seq 10 25 | xargs -P4 -I{} sh -c "$P film.py \$((({}-10)*$Q)) \$((({}-9)*$Q)) $2 $3 b{}.mkv"
ffmpeg -y -v error -f concat -i l.txt -i col.wav -filter_complex "[1:a]volume=10dB,alimiter=limit=.8:level=0,loudnorm=I=-14.5:TP=-2.2:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf $4 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $1; echo PRONTO
