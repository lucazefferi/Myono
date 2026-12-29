#!/bin/bash
# anteprima leggera 540x960 a 15: anteprima.sh fotogrammi uscita
cd "$(dirname "$0")/web"; N=$1; K=$(( ((N+7)/8)*2 )); for i in 0 1 2 3; do a=$((i*K)); b=$((a+K)); [ $b -gt $N ] && b=$N; node gira-t.mjs ../an$i.mkv $a $b 2 .5 .9 & done; wait; cd ..; P="settb=1/15,setpts=N"
ffmpeg -y -v error -i an0.mkv -i an1.mkv -i an2.mkv -i an3.mkv -i ../feni/col11.wav -filter_complex "[0:v]$P[a];[1:v]$P[b];[2:v]$P[c];[3:v]$P[d];[a][b][c][d]concat=n=4:v=1:a=0,$P[v]" -map "[v]" -map 4:a -c:v libx264 -preset fast -crf 22 -pix_fmt yuv420p -r 15 -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -c:a aac -b:a 192k -movflags +faststart -map_metadata -1 -shortest ../feni/$2; echo LEGGERA PRONTA
