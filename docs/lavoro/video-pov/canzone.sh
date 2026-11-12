#!/bin/bash
# «Good Love» (Hannah Laing e RoRo, Extended Mix) sotto il POV. Il file lo compra Luca e non va nel repository.
# Uso: bash script/canzone.sh <goodlove.mp3> <video per l'immagine.mp4> <montaggio senza canzone.mp4> <uscita.mp4>.
# Con il montaggio stesso come immagine l'uscita e' la versione a qualita' piena; il mix resta in musica/mix-goodlove.wav,
# da cui hevc.sh fa le versioni piu' leggere.
# La sveglia si prende dal montaggio SENZA canzone: presa dal video con la musica generata, sotto «Good Love» finiva
# anche quella (10/11, scoperto prima di mandarlo).
# La canzone e' a 140 battiti esatti, primo battito a 0,04 s. Parte dalla prima parte cantata: la voce di «I got good
# loving for you» attacca a 54,5 s, quattro decimi prima della battuta 32 (54,897 s), e qui entra a 3,03 s del video,
# subito dopo la sveglia, che suona nel silenzio. Sale in 1,24 s, in linea retta, fino a due battiti dopo che ci si
# alza (4,27 s): con 0,05 s di sfumatura era «un pugno in un occhio» (Luca, 12/11), e prima ancora erano state
# scartate le sfumature lunghe («troppo sfumata»). In linea retta la voce si sente gia' dalla prima parola: con la curva
# a S (hsin) i primi tre decimi restavano sotto i -30 dB, e «I got» spariva. In quei quattro decimi sotto la voce c'e' ancora la
# cassa dell'intro: si toglie con un passa-alto a 200 Hz (Luca, 10/11: «rimuovere il basso dall'intro e far partire con I
# got good loving for you»), e dalla battuta 32, quando ci si alza dal letto (3,43 s), la canzone torna intera con 20 ms di
# raccordo. Il drop, battuta 48, arriva sull'ingresso in palestra, 30,86 s. Provate e scartate: il primo drop quando ci si
# alza (bassi per tutto il reel), la canzone sotto la sveglia con la cassa dell'intro («orribile»), la seconda parte
# cantata («non mi piace»). La canzone e' 3 dB sotto: e' masterizzata fortissima, e il limitatore la schiacciava. Sfuma
# sul cartello.
# Il limitatore con level=false: di serie rialza tutto a 0 dB, e il primo mix usciva saturo.
set -e
CANZONE="$1"; VIDEO="$2"; SOLO_SVEGLIA="$3"; USCITA="$4"
mkdir -p musica
T=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$VIDEO")
FINE=$(python3 -c "print(round($T - 2.78, 3))")
ffmpeg -v error -y -i "$SOLO_SVEGLIA" -vn -ac 1 -ar 48000 /tmp/.sveglia.wav
ffmpeg -v error -y -ss 51.4684 -t "$T" -i "$CANZONE" -i /tmp/.sveglia.wav -filter_complex "[0:a]aresample=48000,volume=0.7,asplit=2[x][y];[x]highpass=f=200:poles=2,highpass=f=200:poles=2,volume='if(lt(t,3.4086),1,max(0,1-(t-3.4086)/0.02))':eval=frame[hp];[y]volume='if(lt(t,3.4086),0,min(1,(t-3.4086)/0.02))':eval=frame[intera];[hp][intera]amix=inputs=2:normalize=0,afade=t=in:st=3.0266:d=1.2391:curve=tri,afade=t=out:st=$FINE:d=2.78[c];[1:a]aresample=48000,pan=stereo|c0=c0|c1=c0,volume=1.4[s];[c][s]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:attack=5:release=60:level=false[a]" -map "[a]" -ac 2 musica/mix-goodlove.wav
ffmpeg -v error -y -i "$VIDEO" -i musica/mix-goodlove.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 192k -shortest -movflags +faststart "$USCITA"
