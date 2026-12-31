#!/bin/bash
# MAGLIA=fluo|ciano|nera cad/monta2.sh uscita scala crf   (.5 23 = anteprima leggera, 1 14 = finale)
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")/.."; P=$(cat py); N=$(python3 -c "import json;print(int(json.load(open('cad/tempi2.json'))['FINE']*30)//8*8)"); Q=$((N/8)); V=${MAGLIA:-fluo}; rm -f cad/$V.txt cad/$V?.mkv
for i in $(seq 0 7); do echo "file $V$i.mkv" >> cad/$V.txt; done
seq 0 7 | xargs -P4 -I{} sh -c "$P cad/film2.py \$(({}*$Q)) \$((({}+1)*$Q)) 1 $2 cad/$V{}.mkv"
for i in $(seq 0 7); do n=$(ffprobe -v error -count_packets -select_streams v -show_entries stream=nb_read_packets -of csv=p=0 cad/$V$i.mkv); [ "$n" = $Q ] || { echo "pezzo $i incompleto: $n su $Q"; exit 1; }; done
ffmpeg -y -v error -f concat -i cad/$V.txt -i cad/col.wav -filter_complex "[1:a]volume=10dB,alimiter=limit=.8:level=0,loudnorm=I=-14.5:TP=-2.2:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf $3 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $1; echo PRONTO
