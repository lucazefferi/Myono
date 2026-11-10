#!/bin/bash
# Unisce i cinque blocchi finiti nel montaggio a qualita' piena, senza canzone. Uso: bash script/unisci.sh, dalla cartella
# video. La sveglia del blocco 1 resta; gli altri blocchi prendono una traccia muta, perche' l'unione senza ricodifica
# vuole lo stesso audio in tutti. Dopo: canzone.sh mette sotto «Good Love», hevc.sh fa le versioni piu' leggere.
# Fino al 10/11 da qui passava anche la musica generata (musica.py), che Luca ha scartato.
set -e
mkdir -p unico
: > unico/elenco.txt
i=1
for f in "1 - colazione e programma" "2 - vestiti e viaggio" "3 - palestra" "4 - pranzo lavoro" "5 - investitori e casa"; do
  if [ $i -eq 1 ]; then cp "blocchi/$f.mp4" unico/b$i.mp4
  else ffmpeg -v error -y -i "blocchi/$f.mp4" -f lavfi -i anullsrc=r=48000:cl=mono -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -ar 48000 -ac 1 -shortest unico/b$i.mp4; fi
  echo "file 'b$i.mp4'" >> unico/elenco.txt
  i=$((i+1))
done
ffmpeg -v error -y -f concat -safe 0 -i unico/elenco.txt -c copy -movflags +faststart "unico/Myono POV - montaggio senza canzone.mp4"
ffprobe -v error -show_entries format=duration -of csv=p=0 "unico/Myono POV - montaggio senza canzone.mp4"
