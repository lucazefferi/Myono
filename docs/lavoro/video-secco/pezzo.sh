#!/bin/bash
# pezzo.sh primo ultimo : rifa' solo quei fotogrammi in quattro processi -> px-0..3.mkv
cd "$(dirname "$0")/web"; A=$1; B=$2; K=$(( (B-A+3)/4 )); rm -f ../px-*.mkv; for i in 0 1 2 3; do a=$((A+i*K)); b=$((a+K)); [ $b -gt $B ] && b=$B; node gira.mjs ../px-$i.mkv $a $b 1 1 .95 & done; wait; echo PEZZO PRONTO
