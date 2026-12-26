#!/bin/bash
# massima qualita': 1080x1920, 30 fotogrammi al secondo. uso: massima.sh fotogrammi [uscita]
# i fotogrammi si numerano a mano (setpts=N): con "-r 30" davanti ai blocchi ffmpeg congelava il primo secondo di ognuno
cd "$(dirname "$0")/web"; N=$1; O=${2:-secco-myono-logo.mp4}; K=$(( (N+3)/4 )); for i in 0 1 2 3; do a=$((i*K)); b=$((a+K)); [ $b -gt $N ] && b=$N; node gira.mjs ../pl-$i.mkv $a $b 1 1 .95 & done; wait; echo FOTOGRAMMI PRONTI; cd ..; P="settb=1/30,setpts=N"
ffmpeg -y -v error -i pl-0.mkv -i pl-1.mkv -i pl-2.mkv -i pl-3.mkv -i col-finale.wav -filter_complex "[0:v]$P[a];[1:v]$P[b];[2:v]$P[c];[3:v]$P[d];[a][b][c][d]concat=n=4:v=1:a=0,$P[v]" -map "[v]" -map 4:a -c:v libx264 -preset slow -crf 17 -pix_fmt yuv420p -profile:v high -level 4.2 -r 30 -g 60 -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -c:a aac -b:a 320k -movflags +faststart -map_metadata -1 -shortest $O; echo MASSIMA PRONTA
