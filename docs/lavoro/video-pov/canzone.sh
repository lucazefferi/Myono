#!/bin/bash
# «Good Love» (Hannah Laing e RoRo, Extended Mix) sotto il POV. Il file lo compra Luca e non va nel repository.
# Uso: bash script/canzone.sh <goodlove.mp3> <video per l'immagine.mp4> <montaggio senza canzone.mp4> <uscita.mp4>.
# La sveglia si prende dal montaggio SENZA canzone: presa dal video con la musica generata, sotto «Good Love» finiva
# anche quella (10/11, scoperto prima di mandarlo).
# La canzone e' a 140 battiti esatti, primo battito a 0,04 s; il primo drop e' la battuta 48 (82,33 s). Partendo dalla
# battuta 46 (78,897 s) il drop cade a 3,43 s del video, quando ci si alza dal letto. La canzone entra di netto, senza
# dissolvenza, sulla frase «I got good loving for you» (Luca, 10/11): la voce attacca a 81,64 s della canzone, 0,7 s prima
# del drop, nella battuta quasi muta, quindi a 2,72 s del video, sulla fine della sveglia; 5 ms di raccordo contro il
# clic. Prima c'erano dissolvenze di 4 battute («troppo forte», «troppo sfumata») e di un quarto di secondo. Tutta la
# canzone 3 dB sotto: e' masterizzata fortissima, e a volume pieno il limitatore la schiacciava. Sfuma sul cartello.
# Il limitatore con level=false: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.
set -e
CANZONE="$1"; VIDEO="$2"; SOLO_SVEGLIA="$3"; USCITA="$4"
T=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$VIDEO")
FINE=$(python3 -c "print(round($T - 2.78, 3))")
ffmpeg -v error -y -i "$SOLO_SVEGLIA" -vn -ac 1 -ar 48000 /tmp/.sveglia.wav
ffmpeg -v error -y -ss 78.8971 -t "$T" -i "$CANZONE" -i /tmp/.sveglia.wav -filter_complex "[0:a]aresample=48000,volume=0.7,volume='min(1,max(0,(t-2.7226)/0.005))':eval=frame,afade=t=out:st=$FINE:d=2.78[c];[1:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=1.4[s];[c][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=60:level=false[a]" -map "[a]" -ac 2 /tmp/.mix.wav
ffmpeg -v error -y -i "$VIDEO" -i /tmp/.mix.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -shortest -movflags +faststart "$USCITA"
