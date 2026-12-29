#!/bin/bash
# Fenicottero 1080x1920 a 30: 4 blocchi con lo stesso numero di fotogrammi, poi unione con la colonna
cd "$(dirname "$0")/web"; N=1684; K=421; for i in 0 1 2 3; do a=$((i*K)); node gira-t.mjs ../fin$i.mkv $a $((a+K)) 1 1 .96 & done; wait; echo FOTOGRAMMI; cd ..; P="settb=1/30,setpts=N"
ffmpeg -y -v error -i fin0.mkv -i fin1.mkv -i fin2.mkv -i fin3.mkv -i ../feni/col10.wav -filter_complex "[0:v]$P[a];[1:v]$P[b];[2:v]$P[c];[3:v]$P[d];[a][b][c][d]concat=n=4:v=1:a=0,$P[v]" -map "[v]" -map 4:a -c:v libx264 -preset medium -crf 17 -pix_fmt yuv420p -profile:v high -level 4.2 -r 30 -g 60 -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -c:a aac -b:a 320k -movflags +faststart -map_metadata -1 -shortest ../feni/fenicottero-myono-finale.mp4; echo FINITO
