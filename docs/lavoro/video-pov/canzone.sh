#!/bin/bash
# «Good Love» (Hannah Laing e RoRo, Extended Mix) sotto il POV. Il file lo compra Luca e non va nel repository.
# Uso: bash script/canzone.sh <goodlove.mp3> <video per l'immagine.mp4> <montaggio senza canzone.mp4> <uscita.mp4>.
# La sveglia si prende dal montaggio SENZA canzone: presa dal video con la musica generata, sotto «Good Love» finiva
# anche quella (10/11, scoperto prima di mandarlo).
# La canzone e' a 140 battiti esatti, primo battito a 0,04 s. Si usa la sua seconda parte cantata: sotto la sveglia la
# pausa morbida delle battute 78-79, quando ci si alza dal letto (3,43 s) la battuta 80, dove rientrano cassa e basso con la
# voce; poi la parte cantata che sale, con bassi moderati, e il secondo drop (battuta 96) all'ingresso in palestra, 30,86 s.
# La sveglia comincia nel silenzio; la musica sale da 0,43 s a 3,43 s, piano all'inizio e in fretta verso la fine (Luca,
# 10/11: «la sveglia inizi nel silenzio e poi salga gradualmente la musica fino al drop in cui mi alzo»). Provata la prima
# parte cantata (battuta 32, 54,9 s): li' la cassa dell'intro sparisce proprio quando ci si alza, e salendo da sotto la
# sveglia la musica si svuotava nel momento clou, «orribile». La canzone e' 3 dB sotto: e' masterizzata fortissima, e il
# limitatore la schiacciava. Sfuma sul cartello.
# Il limitatore con level=false: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.
set -e
CANZONE="$1"; VIDEO="$2"; SOLO_SVEGLIA="$3"; USCITA="$4"
T=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$VIDEO")
FINE=$(python3 -c "print(round($T - 2.78, 3))")
ffmpeg -v error -y -i "$SOLO_SVEGLIA" -vn -ac 1 -ar 48000 /tmp/.sveglia.wav
ffmpeg -v error -y -ss 133.7543 -t "$T" -i "$CANZONE" -i /tmp/.sveglia.wav -filter_complex "[0:a]aresample=48000,volume=0.7,afade=t=in:st=0.43:d=3.0:curve=qua,afade=t=out:st=$FINE:d=2.78[c];[1:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=1.4[s];[c][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=60:level=false[a]" -map "[a]" -ac 2 /tmp/.mix.wav
ffmpeg -v error -y -i "$VIDEO" -i /tmp/.mix.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -shortest -movflags +faststart "$USCITA"
