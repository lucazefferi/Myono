#!/bin/bash
# anteprima leggera: 540x960, 15 fotogrammi al secondo
cd "$(dirname "$0")/web"; N=$1; K=$(( ((N+7)/8)*2 )); rm -f ../av-*.mkv ../av.txt; for i in 0 1 2 3; do a=$((i*K)); b=$((a+K)); [ $b -gt $N ] && b=$N; node gira.mjs ../av-$i.mkv $a $b 2 .5 & echo "file 'av-$i.mkv'" >> ../av.txt; done; wait; cd ..
ffmpeg -y -v error -f concat -safe 0 -r 15 -i av.txt -i col-finale.wav -map 0:v -map 1:a -c:v libx264 -preset medium -crf 27 -pix_fmt yuv420p -r 15 -c:a aac -b:a 112k -movflags +faststart -map_metadata -1 -shortest anteprima.mp4; echo ANTEPRIMA PRONTA
