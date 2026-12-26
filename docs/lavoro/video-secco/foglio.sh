#!/bin/bash
# foglio.sh uscita larghezza colonne t1 t2 ... : fogli dai blocchi pz-*.mkv gia' resi a piena risoluzione
cd "$(dirname "$0")"; O=$1; L=$2; C=$3; shift 3; D=$(mktemp -d fogli/mas/XXXX); n=0
for t in "$@"; do i=$(python3 -c "print(int(round($t*30))//482)"); u=$(python3 -c "print((int(round($t*30))%482)/30)"); ffmpeg -y -v error -ss $u -i pz-$i.mkv -frames:v 1 -vf "scale=$L:-2:in_color_matrix=bt709:in_range=tv,format=rgb24" $D/f$(printf %02d $n).png & n=$((n+1)); [ $((n%4)) = 0 ] && wait; done; wait
R=$(( (n+C-1)/C )); ffmpeg -y -v error -i $D/f%02d.png -vf tile=${C}x$R -frames:v 1 $O; rm -r $D
