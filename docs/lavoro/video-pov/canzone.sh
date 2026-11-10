#!/bin/bash
# «Good Love» (Hannah Laing e RoRo, Extended Mix) sotto il POV. Il file lo compra Luca e non va nel repository.
# Uso: bash script/canzone.sh <goodlove.mp3> <video per l'immagine.mp4> <montaggio senza canzone.mp4> <uscita.mp4>.
# La sveglia si prende dal montaggio SENZA canzone: presa dal video con la musica generata, sotto «Good Love» finiva
# anche quella (10/11, scoperto prima di mandarlo).
# La canzone e' a 140 battiti esatti, primo battito a 0,04 s. Parte dalla sua parte cantata: la voce di «I got good
# loving for you» attacca a 54,5 s (Luca, 10/11), quattro decimi prima della battuta 32 (54,897 s), dove finisce la cassa
# dell'intro. La griglia resta quella: la battuta 32 cade a 3,43 s del video, quando ci si alza dal letto, e la canzone
# e' piena a 3,03 s, quando attacca la voce: parte a 0 s sotto la sveglia e sale lineare (Luca, 10/11: «sfumatura
# dall'inizio»; prima entrava a 3,03 s con 0,05 s di sfumatura e sotto la sveglia non c'era). Il drop, battuta 48,
# arriva 16 battute dopo, a 30,86 s: il primo taglio della palestra («parte dopo il basso, quindi fa dinamicita' al
# tutto»). Provata anche la battuta 31 (53,18 s): «non va bene». La canzone e' 3 dB sotto: e' masterizzata fortissima, e il
# limitatore la schiacciava. Sfuma sul cartello, dove comincia la pausa morbida dopo il drop.
# Il limitatore con level=false: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.
set -e
CANZONE="$1"; VIDEO="$2"; SOLO_SVEGLIA="$3"; USCITA="$4"
T=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$VIDEO")
FINE=$(python3 -c "print(round($T - 2.78, 3))")
ffmpeg -v error -y -i "$SOLO_SVEGLIA" -vn -ac 1 -ar 48000 /tmp/.sveglia.wav
ffmpeg -v error -y -ss 51.4684 -t "$T" -i "$CANZONE" -i /tmp/.sveglia.wav -filter_complex "[0:a]aresample=48000,volume=0.7,afade=t=in:st=0:d=3.03,afade=t=out:st=$FINE:d=2.78[c];[1:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=1.4[s];[c][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=60:level=false[a]" -map "[a]" -ac 2 /tmp/.mix.wav
ffmpeg -v error -y -i "$VIDEO" -i /tmp/.mix.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -shortest -movflags +faststart "$USCITA"
