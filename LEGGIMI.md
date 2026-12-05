# POV corsa — le clip originali del 21/11

Le 20 clip del Drive (cartella «POV corsa»), messe qui per lavorarci da un'altra sessione. Il nome comincia con il
numero in ordine di registrazione, da R01 a R20, dalle 15:05 alle 17:14 del 21/11. Sono codificate 1920x1080 ma si vedono
in verticale (metadato di rotazione); R01–R13 sono a 50 fps, R14–R20 a 24 fps.

Cosa c'è (dal catalogo fatto il 24/11):
- R01 colazione col telefono
- R02–R05 preparazione e scarpe
- R06 il pettorale 1419
- R07–R09 monopattino
- R10 selfie
- R11 gambe in corsa
- R12–R15 corsa con lo schermo di Myono sul telefono (170/180/190, 240/250, 400, fine)
- R16 corsa al tramonto
- R17 amico con la felpa (serve il suo consenso)
- R18 monopattino al tramonto
- R19 le scale
- R20 la stanza buia e il letto

Per scaricarle in un'altra sessione:

    git fetch origin media/pov-corsa
    git checkout origin/media/pov-corsa -- .

oppure una sola:

    git show "origin/media/pov-corsa:R11_VID_20261121_153618_00_249_02_12.mp4" > R11.mp4

Il ramo è solo per i file: non va su `main`. Si cancella quando il POV corsa è finito.
