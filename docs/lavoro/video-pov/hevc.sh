#!/bin/bash
# Il POV in HEVC, dal montaggio a qualita' piena e dal mix di «Good Love» (musica/mix-goodlove.wav, lo scrive canzone.sh):
# si comprime una volta sola. «media» sta sotto i 30 MB, e Luca la salva anche dall'app; «alta», intorno ai 50 MB, e'
# molto piu' nitida e si scarica dal PC. La versione leggera in H.264 a 2,2 Mbit/s era «veramente pietosa» (Luca, 10/11).
# Uso: bash script/hevc.sh [media] [alta], dalla cartella video; senza argomenti le fa tutte e due.
set -e
IN="unico/Myono POV - montaggio senza canzone.mp4"
AUDIO="musica/mix-goodlove.wav"
for nome in ${@:-media alta}; do
  case $nome in media) kbit=2700 ;; alta) kbit=5000 ;; *) echo "versione sconosciuta: $nome"; exit 1 ;; esac
  OUT="unico/Myono POV - Good Love (HEVC $nome).mp4"
  ffmpeg -v error -y -i "$IN" -vf fps=30 -c:v libx265 -preset medium -b:v ${kbit}k -x265-params "pass=1:stats=unico/.x265-$nome.log:log-level=error" -an -f mp4 /dev/null
  ffmpeg -v error -y -i "$IN" -i "$AUDIO" -map 0:v -map 1:a -vf fps=30 -c:v libx265 -preset medium -b:v ${kbit}k -x265-params "pass=2:stats=unico/.x265-$nome.log:log-level=error" -tag:v hvc1 -pix_fmt yuv420p -c:a aac -b:a 160k -shortest -movflags +faststart "$OUT"
  ls -la "$OUT"
done
