#!/bin/bash
# monta.sh uscita passo scala crf   (2 .5 23 = anteprima leggera, 1 1 17 = alta qualita')
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")"; P=$(cat py); N=$(python3 -c "import json;print(int(json.load(open('tempi.json'))['FINE']*30)//4*4)"); Q=$((N/4)); [ $((Q%2)) = 1 ] && Q=$((Q+1)); rm -f l.txt
for i in 0 1 2 3; do a=$((i*Q)); b=$((a+Q)); [ $b -gt $N ] && b=$N; $P film.py $a $b $2 $3 f$i.mkv & echo "file f$i.mkv" >> l.txt; done; wait
ffmpeg -y -v error -f concat -i l.txt -i col.wav -filter_complex "[1:a]loudnorm=I=-14.5:TP=-1.5:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf $4 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $1; echo PRONTO
