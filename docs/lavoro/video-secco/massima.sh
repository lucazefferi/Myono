#!/bin/bash
# massima qualita': 1080x1920, 30 fotogrammi al secondo. uso: massima.sh fotogrammi
cd "$(dirname "$0")/web"; N=$1; K=$(( (N+3)/4 )); rm -f ../pz-*.mkv ../pz.txt; for i in 0 1 2 3; do a=$((i*K)); b=$((a+K)); [ $b -gt $N ] && b=$N; node gira.mjs ../pz-$i.mkv $a $b 1 1 .95 & echo "file 'pz-$i.mkv'" >> ../pz.txt; done; wait; echo FOTOGRAMMI PRONTI; cd ..
ffmpeg -y -v error -f concat -safe 0 -r 30 -i pz.txt -i col-finale.wav -map 0:v -map 1:a -c:v libx264 -preset slow -crf 17 -pix_fmt yuv420p -profile:v high -level 4.2 -r 30 -g 60 -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -c:a aac -b:a 320k -movflags +faststart -map_metadata -1 -shortest secco-myono.mp4; echo MASSIMA PRONTA
