#!/bin/bash
# hyrox/monta.sh uscita scala crf   (.5 23 = anteprima leggera)
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1; cd "$(dirname "$0")/.."; P=$(cat py); N=$(python3 -c "import json;print(int(json.load(open('hyrox/tempi_r.json'))['FINE']*30)//8*8)"); Q=$((N/8)); rm -f hyrox/w/m.txt hyrox/w/m?.mkv
for i in $(seq 0 7); do echo "file m$i.mkv" >> hyrox/w/m.txt; done
seq 0 7 | xargs -P4 -I{} sh -c "$P hyrox/rotto.py \$(({}*$Q)) \$((({}+1)*$Q)) 1 $2 hyrox/w/m{}.mkv"
for i in $(seq 0 7); do n=$(ffprobe -v error -count_packets -select_streams v -show_entries stream=nb_read_packets -of csv=p=0 hyrox/w/m$i.mkv); [ "$n" = $Q ] || { echo "pezzo $i incompleto: $n su $Q"; exit 1; }; done
ffmpeg -y -v error -f concat -i hyrox/w/m.txt -i hyrox/col_r.wav -filter_complex "[1:a]volume=10dB,alimiter=limit=.8:level=0,loudnorm=I=-14.5:TP=-2.2:LRA=11[a]" -map 0:v -map "[a]" -c:v libx264 -preset fast -crf $3 -pix_fmt yuv420p -c:a aac -b:a 160k -ar 48000 -movflags +faststart -map_metadata -1 -shortest $1
ffmpeg -y -v error -i $1 -vf "fps=1.3,scale=200:-1,tile=12x3" -frames:v 1 hyrox/w_r.png; $P scatti.py $1 | cut -c1-420; ffprobe -v error -show_entries format=duration,size -of csv=p=0 $1; echo PRONTO
