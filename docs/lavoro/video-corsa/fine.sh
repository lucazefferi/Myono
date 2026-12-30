#!/bin/bash
# fine.sh uscita: rifa' solo la chiusura (dal fotogramma 1162), il resto dai blocchi gia' pronti
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")"; P=$(cat py); rm -f e??.mkv; (for i in $(seq 10 19); do echo "file b$i.mkv"; done; for i in $(seq 10 18); do echo "file c$i.mkv"; done; for i in $(seq 10 17); do echo "file e$i.mkv"; done) > l3.txt
seq 10 17 | xargs -P4 -I{} sh -c "$P film.py \$((1162+({}-10)*20)) \$((1162+({}-9)*20)) 1 .5 e{}.mkv"
ffmpeg -y -v error -f concat -i l3.txt -i col.wav -filter_complex "[1:a]volume=10dB,alimiter=limit=.8:level=0,loudnorm=I=-14.5:TP=-1.5:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf 22 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $1; echo PRONTO
