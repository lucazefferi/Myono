#!/bin/bash
# coda.sh uscita da: tiene i blocchi b10-b19 (73 fotogrammi l'uno) e rifa' dal fotogramma 730 alla fine
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")"; P=$(cat py); rm -f c??.mkv l2.txt; for i in $(seq 10 19); do echo "file b$i.mkv" >> l2.txt; done; for i in $(seq 10 21); do echo "file c$i.mkv" >> l2.txt; done
seq 10 21 | xargs -P4 -I{} sh -c "$P film.py \$((730+({}-10)*48)) \$((730+({}-9)*48)) 1 .5 c{}.mkv"
ffmpeg -y -v error -f concat -i l2.txt -i col.wav -filter_complex "[1:a]volume=10dB,alimiter=limit=.8:level=0,loudnorm=I=-14.5:TP=-1.5:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf 23 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $1; echo PRONTO
