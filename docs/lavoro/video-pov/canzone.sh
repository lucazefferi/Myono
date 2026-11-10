#!/bin/bash
# «Good Love» (Hannah Laing e RoRo, Extended Mix) sotto il POV. Il file lo compra Luca e non va nel repository.
# Uso: bash script/canzone.sh <goodlove.mp3> <video senza musica.mp4> <uscita.mp4>, dalla cartella video.
# La canzone e' a 140 battiti esatti, primo battito a 0,04 s; il primo drop e' la battuta 48 (82,33 s). Partendo dalla
# battuta 46 (78,897 s) il drop cade a 3,43 s del video, quando ci si alza dal letto, e la sveglia suona sulla
# battuta 47, quasi muta. Sotto la sveglia la canzone e' a -9 dB, poi sale al drop; sfuma sul cartello finale.
# Il limitatore con level=false: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.
set -e
CANZONE="$1"; VIDEO="$2"; USCITA="$3"
T=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$VIDEO")
FINE=$(python3 -c "print(round($T - 2.78, 3))")
ffmpeg -v error -y -i "$VIDEO" -vn -ac 1 -ar 48000 /tmp/.sveglia.wav
ffmpeg -v error -y -ss 78.8971 -t "$T" -i "$CANZONE" -i /tmp/.sveglia.wav -filter_complex "[0:a]aresample=48000,volume='if(lt(t,2.9),0.35,if(lt(t,3.43),0.35+0.65*(t-2.9)/0.53,1))':eval=frame,afade=t=out:st=$FINE:d=2.78[c];[1:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=1.4[s];[c][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=60:level=false[a]" -map "[a]" -ac 2 /tmp/.mix.wav
ffmpeg -v error -y -i "$VIDEO" -i /tmp/.mix.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -shortest -movflags +faststart "$USCITA"
