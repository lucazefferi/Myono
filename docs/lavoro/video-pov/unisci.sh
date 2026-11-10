#!/bin/bash
# Unisce i cinque blocchi, genera la musica sulle loro durate vere, la mescola con la sveglia e fa la versione leggera
# (sotto i 30 MB, quella che Luca riesce a salvare). Uso: bash script/unisci.sh, dalla cartella video.
set -e
mkdir -p unico musica
: > unico/elenco.txt
DURATE=""
i=1
for f in "1 - colazione e programma" "2 - vestiti e viaggio" "3 - palestra" "4 - pranzo lavoro" "5 - investitori e casa"; do
  d=$(ffprobe -v error -select_streams v:0 -show_entries stream=duration -of csv=p=0 "blocchi/$f.mp4")
  DURATE="$DURATE $d"
  if [ $i -eq 1 ]; then cp "blocchi/$f.mp4" unico/b$i.mp4
  else ffmpeg -v error -y -i "blocchi/$f.mp4" -f lavfi -i anullsrc=r=48000:cl=mono -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -ar 48000 -ac 1 -shortest unico/b$i.mp4; fi
  echo "file 'b$i.mp4'" >> unico/elenco.txt
  i=$((i+1))
done
echo "durate dei blocchi:$DURATE"
ffmpeg -v error -y -f concat -safe 0 -i unico/elenco.txt -c copy -movflags +faststart "unico/Myono POV - montaggio senza canzone.mp4"
python3 -I script/musica.py musica/musica.wav $DURATE $(cat musica/offset5.txt)
ffmpeg -v error -y -i "unico/Myono POV - montaggio senza canzone.mp4" -vn -ac 1 -ar 48000 musica/sveglia.wav
ffmpeg -v error -y -i musica/musica.wav -i musica/sveglia.wav -filter_complex "[0:a]volume=0.85[m];[1:a]volume=1.0[s];[m][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=50:level=false[a]" -map "[a]" -ar 48000 musica/mix.wav
IN="unico/Myono POV - montaggio senza canzone.mp4"
ffmpeg -v error -y -i "$IN" -vf fps=30 -c:v libx264 -b:v 2150k -preset slow -pass 1 -passlogfile unico/.p -an -f mp4 /dev/null
ffmpeg -v error -y -i "$IN" -i musica/mix.wav -map 0:v -map 1:a -vf fps=30 -c:v libx264 -b:v 2150k -maxrate 3500k -bufsize 6000k -preset slow -pass 2 -passlogfile unico/.p -pix_fmt yuv420p -c:a aac -b:a 160k -shortest -movflags +faststart "unico/Myono POV - con musica (leggero).mp4"
ffmpeg -v error -y -i musica/musica.wav -c:a libmp3lame -b:a 192k "musica/Myono POV - musica originale 140 BPM.mp3"
ls -la "unico/Myono POV - con musica (leggero).mp4" "musica/Myono POV - musica originale 140 BPM.mp3"
ffprobe -v error -show_entries format=duration:stream=codec_type,duration -of csv=p=0 "unico/Myono POV - con musica (leggero).mp4"
