#!/bin/bash
# «Good Love» (Hannah Laing e RoRo, Extended Mix) sotto il POV. Il file lo compra Luca e non va nel repository.
# Uso: bash script/canzone.sh <goodlove.mp3> <video per l'immagine.mp4> <montaggio senza canzone.mp4> <uscita.mp4>.
# La sveglia si prende dal montaggio SENZA canzone: presa dal video con la musica generata, sotto «Good Love» finiva
# anche quella (10/11, scoperto prima di mandarlo).
# La canzone e' a 140 battiti esatti, primo battito a 0,04 s; il primo drop e' la battuta 48 (82,33 s). Partendo dalla
# battuta 46 (78,897 s) il drop cade a 3,43 s del video, quando ci si alza dal letto, e la sveglia suona sulla
# battuta 47, quasi muta. La canzone entra in dissolvenza da zero in 4 battute (Luca: «inizia troppo forte, sfumata molto
# di piu' in ingresso», poi «un pelo meno»), lineare: al drop e' a meta' (circa -18 dB), piena a 6,9 s; la quadratica
# era troppo sfumata, l'esponenziale
# lasciava 2 s di silenzio dopo la sveglia. Tutta la canzone 3 dB sotto: e' masterizzata
# fortissima, e a volume pieno il limitatore la schiacciava al livello della dissolvenza. Sfuma sul cartello finale.
# Il limitatore con level=false: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.
set -e
CANZONE="$1"; VIDEO="$2"; SOLO_SVEGLIA="$3"; USCITA="$4"
T=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$VIDEO")
FINE=$(python3 -c "print(round($T - 2.78, 3))")
ffmpeg -v error -y -i "$SOLO_SVEGLIA" -vn -ac 1 -ar 48000 /tmp/.sveglia.wav
ffmpeg -v error -y -ss 78.8971 -t "$T" -i "$CANZONE" -i /tmp/.sveglia.wav -filter_complex "[0:a]aresample=48000,volume=0.7,afade=t=in:st=0:d=6.857:curve=tri,afade=t=out:st=$FINE:d=2.78[c];[1:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=1.4[s];[c][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=60:level=false[a]" -map "[a]" -ac 2 /tmp/.mix.wav
ffmpeg -v error -y -i "$VIDEO" -i /tmp/.mix.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -shortest -movflags +faststart "$USCITA"
