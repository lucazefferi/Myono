#!/bin/bash
# unisci.sh : blocchi 0-3 con i fotogrammi 915-1265 rifatti, e il suono finale -> secco-myono-definitivo.mp4
# i fotogrammi si numerano a mano (setpts=N): con "-r 30" davanti ai blocchi ffmpeg congelava il primo secondo di ognuno
cd "$(dirname "$0")"; N="settb=1/30,setpts=N"
ffmpeg -y -v error -i pz-0.mkv -i pz-1.mkv -i px-0.mkv -i px-1.mkv -i px-2.mkv -i px-3.mkv -i pz-2.mkv -i pz-3.mkv -i col-finale.wav -filter_complex "[0:v]$N[a];[1:v]trim=end_frame=433,$N[b];[2:v]$N[c];[3:v]$N[d];[4:v]$N[e];[5:v]$N[f];[6:v]trim=start_frame=302,$N[g];[7:v]$N[h];[a][b][c][d][e][f][g][h]concat=n=8:v=1:a=0,$N[v]" -map "[v]" -map 8:a -c:v libx264 -preset ${2:-slow} -crf ${3:-17} -pix_fmt yuv420p -profile:v high -level 4.2 -r 30 -g 60 -colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv -c:a aac -b:a 320k -movflags +faststart -map_metadata -1 -shortest ${1:-secco-myono-definitivo.mp4}; echo UNITO $?
