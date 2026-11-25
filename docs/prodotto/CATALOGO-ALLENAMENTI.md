# Il catalogo degli allenamenti

Gli allenamenti di Hyrox e di CrossFit (poi OCR), ognuno in tre versioni, una per livello. Ne vengono i
modelli di «Nuovo circuito» e le sedute di Hyrox e di CrossFit di un piano, che Java sceglie per lo stimolo
del giorno e a giro (`docs/lavoro/DA-FARE.md` §104). **Questa pagina è scritta dal file**
`src/main/resources/catalogo/allenamenti.json` (`TheWorkoutCataloguePageIsCurrentTest`): non si corregge
qui. Si corregge il file, la prova lascia la pagina giusta in `target/catalogo-allenamenti.txt`, e si copia.

**Le regole di allenamento le decide Davide.** Gli allenamenti sono stati scritti su delega, dai
formati della gara, dagli allenamenti di riferimento del CrossFit e dalla letteratura. Quelli di Hyrox del
lotto 1 Davide li ha approvati il 24/11 («Il catalogo di allenamenti va bene»); **quelli di CrossFit e i tre
di Hyrox a tempo (AMRAP, EMOM) sono del lotto 2 e aspettano la sua rilettura**, carichi compresi. Per
ognuno si può sempre dire «cambia questi numeri», «toglilo», o darne uno nuovo.

**Come si legge.** La corsa ha il passo dell'atleta: *lenta*, *al passo di gara* (dal tempo di Hyrox
dichiarato, o dal chilometro secco), *alla soglia*, *al passo delle ripetute*. Una stazione ha lo sforzo: per
quelle con un peso *leggero*, *peso gara*, *pesante*; per gli ergometri e i burpee *facile*,
*ritmo gara*, *forte*. **Il peso di gara l'atleta lo legge in chili**, quelli della categoria Open
per il suo sesso (la tabella qui sotto; «25 × 6 kg» sono 25 wall ball con la palla da 6); chi il sesso
non l'ha detto legge «peso gara». **Leggero è due terzi del peso di gara, pesante il 110%**, arrotondati al
chilo (Luca, 25/11), e anche loro l'atleta li legge in chili; senza il sesso restano parole.
**Nel CrossFit i chili li dice il file**, per le donne e per gli uomini («29/43 kg»): l'atleta legge i
suoi. Un movimento a corpo libero si conta e basta («10 rip.»). Chi non ha ancora un movimento trova nella sua
versione quello più facile (il rematore inverso al posto delle trazioni). Il livello di CrossFit è quello
detto in «Cosa alleni»; chi non l'ha detto prende la versione del principiante.
**Al posto delle stazioni che mancano** (25/11): gli allenamenti di Hyrox per chi non si allena in una
palestra completa - senza slitta, SkiErg e vogatore - con esercizi che non sono stazioni (gli affondi con i
manubri al posto della spinta). Il piano li dà solo a chi ha detto dove si allena, e a lui al posto di quelli
che non può fare.
**AMRAP** è «più giri possibile» nel tempo dato; **EMOM** è un compito all'inizio di ogni finestra di tempo
(«ogni 1:00»), e il recupero è quello che resta della finestra.
La durata è una stima. Il livello di Hyrox viene dal miglior tempo dichiarato: sotto 1:15:00 avanzato, sotto 1:40:00
intermedio (36:00 e 48:00 sul mezzo); senza un tempo, intermedio da un anno di allenamento in su.

| Stazione (Open) | Donne: leggero · gara · pesante | Uomini: leggero · gara · pesante |
|---|---|---|
| Sled push | 68 kg · 102 kg · 112 kg | 101 kg · 152 kg · 167 kg |
| Sled pull | 52 kg · 78 kg · 86 kg | 69 kg · 103 kg · 113 kg |
| Farmers carry | 2 × 11 kg · 2 × 16 kg · 2 × 18 kg | 2 × 16 kg · 2 × 24 kg · 2 × 26 kg |
| Sandbag lunges | 7 kg · 10 kg · 11 kg | 13 kg · 20 kg · 22 kg |
| Wall balls | 3 kg · 4 kg · 4 kg | 4 kg · 6 kg · 7 kg |

## Hyrox — 27 allenamenti

| Allenamento | Forma | Stimolo | Durata (P · I · A) | Dove |
|---|---|---|---|---|
| Simulazione completa | simulazione | ritmo gara | 55′ · 95′ · 90′ | palestra completa |
| Prima metà di gara | simulazione | ritmo gara | 40′ · 50′ · 55′ | palestra completa |
| Seconda metà di gara | simulazione | ritmo gara | 40′ · 55′ · 60′ | palestra completa |
| Corsa e wall ball | a giri | ritmo gara | 35′ · 45′ · 55′ | palestra piccola |
| Corsa e slitte | a giri | forza resistente | 40′ · 50′ · 60′ | palestra completa |
| Corsa ed ergometri | a giri | soglia | 35′ · 45′ · 60′ | palestra completa |
| Corsa, farmers carry e affondi | a giri | forza resistente | 40′ · 50′ · 60′ | palestra completa |
| Corsa e burpee broad jump | a giri | ritmo gara | 35′ · 45′ · 55′ | ovunque |
| Ripetute agli ergometri | ripetute | soglia | 35′ · 45′ · 55′ | palestra completa |
| Ripetute di slitta | ripetute | forza resistente | 35′ · 45′ · 50′ | palestra completa |
| Wall ball e affondi | ripetute | forza resistente | 30′ · 40′ · 50′ | palestra completa |
| Presa e trasporti | ripetute | forza resistente | 30′ · 40′ · 50′ | palestra completa |
| Aerobico misto | a giri | aerobico | 35′ · 50′ · 65′ | palestra completa |
| Corsa veloce e stazioni brevi | a giri | soglia | 35′ · 45′ · 55′ | palestra piccola |
| Affondi e corsa | a giri | ritmo gara | 35′ · 45′ · 55′ | palestra completa |
| Giro delle stazioni | a giri | forza resistente | 45′ · 60′ · 75′ | palestra completa |
| Lungo con finale di stazioni | continuo | aerobico | 45′ · 60′ · 80′ | palestra completa |
| Blocchi a soglia | a giri | soglia | 40′ · 50′ · 65′ | palestra completa |
| EMOM wall ball e burpee broad jump | EMOM | forza resistente | 35′ · 40′ · 45′ | palestra piccola |
| AMRAP corsa, SkiErg e vogatore | AMRAP | soglia | 35′ · 40′ · 50′ | palestra completa |
| AMRAP trasporto, affondi e wall ball | AMRAP | forza resistente | 30′ · 35′ · 40′ | palestra completa |
| Corsa, affondi e burpee broad jump senza slitta | a giri | ritmo gara | 35′ · 45′ · 55′ | casa con i manubri |
| Corsa, trasporto e squat senza slitta | a giri | ritmo gara | 35′ · 45′ · 55′ | casa con i manubri |
| Corsa, salti e affondi a corpo libero | a giri | ritmo gara | 35′ · 45′ · 55′ | ovunque |
| Ripetute di devil press | ripetute | forza resistente | 30′ · 35′ · 40′ | casa con i manubri |
| AMRAP squat, rematore e burpee | AMRAP | soglia | 30′ · 35′ · 40′ | casa con i manubri |
| Soglia, affondi e piegamenti a corpo libero | continuo | soglia | 35′ · 45′ · 55′ | ovunque |

### Simulazione completa

`hyrox_full_simulation` · simulazione · ritmo gara · in inglese «Full simulation»

> Tutta la gara nel suo ordine, corsa e stazioni: si impara a dosare lo sforzo e si vede dove si perde tempo. Chi comincia la fa a metà distanza.

**Principiante** · circa 55′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 500 m di corsa al passo di gara → SkiErg 500 m (facile) → 500 m di corsa al passo di gara → Spinta della slitta 25 m (leggero) → 500 m di corsa al passo di gara → Traino della slitta con la fune 25 m (leggero) → 500 m di corsa al passo di gara → Burpee con salto in lungo 40 m (facile) → 500 m di corsa al passo di gara → Vogatore 500 m (facile) → 500 m di corsa al passo di gara → Farmer's walk 100 m (leggero) → 500 m di corsa al passo di gara → Affondi con sandbag 50 m (leggero) → 500 m di corsa al passo di gara → Wall ball (50 × leggero)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 95′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 1000 m di corsa al passo di gara → SkiErg 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Spinta della slitta 50 m (peso gara) → 1000 m di corsa al passo di gara → Traino della slitta con la fune 50 m (peso gara) → 1000 m di corsa al passo di gara → Burpee con salto in lungo 80 m (ritmo gara) → 1000 m di corsa al passo di gara → Vogatore 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Farmer's walk 200 m (peso gara) → 1000 m di corsa al passo di gara → Affondi con sandbag 100 m (peso gara) → 1000 m di corsa al passo di gara → Wall ball (100 × peso gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 90′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro: 1000 m di corsa al passo di gara → SkiErg 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Spinta della slitta 50 m (peso gara) → 1000 m di corsa al passo di gara → Traino della slitta con la fune 50 m (peso gara) → 1000 m di corsa al passo di gara → Burpee con salto in lungo 80 m (ritmo gara) → 1000 m di corsa al passo di gara → Vogatore 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Farmer's walk 200 m (peso gara) → 1000 m di corsa al passo di gara → Affondi con sandbag 100 m (peso gara) → 1000 m di corsa al passo di gara → Wall ball (100 × peso gara)
- Defaticamento: 1000 m di corsa lenta

### Prima metà di gara

`hyrox_first_half` · simulazione · ritmo gara · in inglese «First half of the race»

> Le prime quattro stazioni con la loro corsa: SkiErg, le due slitte e i burpee, dove la gara si può già perdere.

**Principiante** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 800 m di corsa al passo di gara → SkiErg 500 m (facile) → 800 m di corsa al passo di gara → Spinta della slitta 25 m (leggero) → 800 m di corsa al passo di gara → Traino della slitta con la fune 25 m (leggero) → 800 m di corsa al passo di gara → Burpee con salto in lungo 40 m (facile)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 50′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 1000 m di corsa al passo di gara → SkiErg 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Spinta della slitta 50 m (peso gara) → 1000 m di corsa al passo di gara → Traino della slitta con la fune 50 m (peso gara) → 1000 m di corsa al passo di gara → Burpee con salto in lungo 80 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro: 1000 m di corsa al passo di gara → SkiErg 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Spinta della slitta 50 m (peso gara) → 1000 m di corsa al passo di gara → Traino della slitta con la fune 50 m (peso gara) → 1000 m di corsa al passo di gara → Burpee con salto in lungo 80 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

### Seconda metà di gara

`hyrox_second_half` · simulazione · ritmo gara · in inglese «Second half of the race»

> Le ultime quattro stazioni con la loro corsa: vogatore, farmers carry, affondi e wall ball, con la fatica che sale.

**Principiante** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 800 m di corsa al passo di gara → Vogatore 500 m (facile) → 800 m di corsa al passo di gara → Farmer's walk 100 m (leggero) → 800 m di corsa al passo di gara → Affondi con sandbag 50 m (leggero) → 800 m di corsa al passo di gara → Wall ball (50 × leggero)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 55′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 1000 m di corsa al passo di gara → Vogatore 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Farmer's walk 200 m (peso gara) → 1000 m di corsa al passo di gara → Affondi con sandbag 100 m (peso gara) → 1000 m di corsa al passo di gara → Wall ball (100 × peso gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 60′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro: 1000 m di corsa al passo di gara → Vogatore 1000 m (ritmo gara) → 1000 m di corsa al passo di gara → Farmer's walk 200 m (peso gara) → 1000 m di corsa al passo di gara → Affondi con sandbag 100 m (peso gara) → 1000 m di corsa al passo di gara → Wall ball (100 × peso gara)
- Defaticamento: 1000 m di corsa lenta

### Corsa e wall ball

`hyrox_run_wall_balls` · a giri · ritmo gara · in inglese «Run and wall balls»

> Si corre al passo di gara subito dopo i wall ball, con le gambe già cariche: è l'ultima stazione, quella che decide il finale.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri con 1:30 di recupero: Wall ball (15 × leggero) → 800 m di corsa al passo di gara
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 4 giri con 1:00 di recupero: Wall ball (25 × peso gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 5 giri con 1:00 di recupero: Wall ball (30 × peso gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

### Corsa e slitte

`hyrox_run_sleds` · a giri · forza resistente · in inglese «Run and sleds»

> La corsa dopo le slitte è la più dura della gara: qui si riparte subito, con le gambe piene.

**Principiante** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri con 2:00 di recupero: Spinta della slitta 25 m (leggero) → Traino della slitta con la fune 25 m (leggero) → 600 m di corsa al passo di gara
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 50′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 4 giri con 1:30 di recupero: Spinta della slitta 25 m (peso gara) → Traino della slitta con la fune 25 m (peso gara) → 800 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 60′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 5 giri con 1:30 di recupero: Spinta della slitta 25 m (peso gara) → Traino della slitta con la fune 25 m (peso gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

### Corsa ed ergometri

`hyrox_run_ergs` · a giri · soglia · in inglese «Run and ergs»

> Tratti lunghi a ritmo sostenuto fra corsa, SkiErg e vogatore: alza il ritmo che si riesce a tenere per tutta la gara.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 2 giri con 2:00 di recupero: 1000 m di corsa alla soglia → SkiErg 500 m (ritmo gara) → Vogatore 500 m (ritmo gara)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 3 giri con 1:30 di recupero: 1000 m di corsa alla soglia → SkiErg 500 m (ritmo gara) → Vogatore 500 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 60′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 4 giri con 1:30 di recupero: 1000 m di corsa alla soglia → SkiErg 500 m (ritmo gara) → Vogatore 500 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

### Corsa, farmers carry e affondi

`hyrox_run_carry_lunges` · a giri · forza resistente · in inglese «Run, farmers carry and lunges»

> Presa e gambe sotto carico, e subito dopo la corsa: prepara la sesta e la settima stazione.

**Principiante** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri con 2:00 di recupero: Farmer's walk 50 m (leggero) → Affondi con sandbag 25 m (leggero) → 600 m di corsa al passo di gara
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 50′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 4 giri con 1:30 di recupero: Farmer's walk 100 m (peso gara) → Affondi con sandbag 50 m (peso gara) → 800 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 60′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 5 giri con 1:30 di recupero: Farmer's walk 100 m (peso gara) → Affondi con sandbag 50 m (peso gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

### Corsa e burpee broad jump

`hyrox_run_burpees` · a giri · ritmo gara · in inglese «Run and burpee broad jumps»

> I burpee con salto in lungo tolgono il fiato più di ogni altra stazione: si impara a tenerli regolari e a ripartire subito.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri con 1:30 di recupero: Burpee con salto in lungo 20 m (facile) → 800 m di corsa al passo di gara
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 4 giri con 1:00 di recupero: Burpee con salto in lungo 40 m (ritmo gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 5 giri con 1:00 di recupero: Burpee con salto in lungo 40 m (ritmo gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

### Ripetute agli ergometri

`hyrox_erg_intervals` · ripetute · soglia · in inglese «Erg intervals»

> Ripetute brevi e forti a SkiErg e vogatore: migliorano la potenza e la tecnica delle due stazioni più lunghe.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 4 × SkiErg 250 m (forte), con 1:00 di recupero
- Lavoro: 4 × Vogatore 250 m (forte), con 1:00 di recupero
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 5 × SkiErg 500 m (forte), con 1:30 di recupero
- Lavoro: 5 × Vogatore 500 m (forte), con 1:30 di recupero
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro: 6 × SkiErg 500 m (forte), con 1:15 di recupero
- Lavoro: 6 × Vogatore 500 m (forte), con 1:15 di recupero
- Defaticamento: 1000 m di corsa lenta

### Ripetute di slitta

`hyrox_sled_intervals` · ripetute · forza resistente · in inglese «Sled intervals»

> Tratti corti di spinta e di traino con recupero pieno: costruiscono la forza per le due slitte senza la fatica della corsa.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 4 × Spinta della slitta 25 m (leggero), con 2:00 di recupero
- Lavoro: 4 × Traino della slitta con la fune 25 m (leggero), con 2:00 di recupero
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 6 × Spinta della slitta 25 m (peso gara), con 1:30 di recupero
- Lavoro: 6 × Traino della slitta con la fune 25 m (peso gara), con 1:30 di recupero
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 50′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 6 × Spinta della slitta 25 m (pesante), con 2:00 di recupero
- Lavoro: 6 × Traino della slitta con la fune 25 m (pesante), con 2:00 di recupero
- Defaticamento: 1000 m di corsa lenta

### Wall ball e affondi

`hyrox_wall_balls_lunges` · ripetute · forza resistente · in inglese «Wall balls and lunges»

> Serie di wall ball e di affondi con poco recupero: le gambe imparano a lavorare stanche, come nelle ultime due stazioni.

**Principiante** · circa 30′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 4 × Wall ball (15 × leggero), con 1:00 di recupero
- Lavoro: 4 × Affondi con sandbag 20 m (leggero), con 1:00 di recupero
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 40′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 5 × Wall ball (20 × peso gara), con 1:00 di recupero
- Lavoro: 5 × Affondi con sandbag 25 m (peso gara), con 1:00 di recupero
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 50′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 6 × Wall ball (25 × peso gara), con 0:45 di recupero
- Lavoro: 6 × Affondi con sandbag 25 m (peso gara), con 0:45 di recupero
- Defaticamento: 1000 m di corsa lenta

### Presa e trasporti

`hyrox_carry_pull` · ripetute · forza resistente · in inglese «Grip and carries»

> Farmers carry e traino della slitta lavorano sulla presa, che in gara cede prima delle gambe.

**Principiante** · circa 30′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 4 × Farmer's walk 50 m (leggero), con 1:00 di recupero
- Lavoro: 4 × Traino della slitta con la fune 25 m (leggero), con 1:30 di recupero
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 40′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 5 × Farmer's walk 100 m (peso gara), con 1:00 di recupero
- Lavoro: 5 × Traino della slitta con la fune 25 m (peso gara), con 1:30 di recupero
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 50′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 6 × Farmer's walk 100 m (pesante), con 1:00 di recupero
- Lavoro: 6 × Traino della slitta con la fune 25 m (pesante), con 1:30 di recupero
- Defaticamento: 1000 m di corsa lenta

### Aerobico misto

`hyrox_aerobic_mix` · a giri · aerobico · in inglese «Mixed aerobic»

> Volume facile fra corsa ed ergometri: costruisce il motore senza pesare sulle gambe come la sola corsa.

**Principiante** · circa 35′

- Lavoro, 2 giri senza recupero: 1000 m di corsa lenta → SkiErg 500 m (facile) → Vogatore 500 m (facile)

**Intermedio** · circa 50′

- Lavoro, 3 giri senza recupero: 1500 m di corsa lenta → SkiErg 500 m (facile) → Vogatore 500 m (facile)

**Avanzato** · circa 65′

- Lavoro, 4 giri senza recupero: 1500 m di corsa lenta → SkiErg 750 m (facile) → Vogatore 750 m (facile)

### Corsa veloce e stazioni brevi

`hyrox_fast_runs_short_stations` · a giri · soglia · in inglese «Fast runs and short stations»

> Tratti corti e veloci alternati a stazioni brevi: abitua ai cambi di ritmo e alle ripartenze.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 2 giri con 2:00 di recupero: 400 m di corsa al passo delle ripetute → Wall ball (10 × peso gara) → 400 m di corsa al passo delle ripetute → Burpee con salto in lungo 10 m (ritmo gara)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 3 giri con 2:00 di recupero: 400 m di corsa al passo delle ripetute → Wall ball (15 × peso gara) → 400 m di corsa al passo delle ripetute → Burpee con salto in lungo 20 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 4 giri con 1:30 di recupero: 400 m di corsa al passo delle ripetute → Wall ball (15 × peso gara) → 400 m di corsa al passo delle ripetute → Burpee con salto in lungo 20 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

### Affondi e corsa

`hyrox_lunges_then_run` · a giri · ritmo gara · in inglese «Lunges then run»

> Si corre subito dopo gli affondi, quando le gambe non rispondono: è la sensazione dell'ultimo chilometro.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri con 2:00 di recupero: Affondi con sandbag 20 m (leggero) → 600 m di corsa al passo di gara
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 4 giri con 1:30 di recupero: Affondi con sandbag 30 m (peso gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 5 giri con 1:30 di recupero: Affondi con sandbag 40 m (peso gara) → 1000 m di corsa al passo di gara
- Defaticamento: 1000 m di corsa lenta

### Giro delle stazioni

`hyrox_station_tour` · a giri · forza resistente · in inglese «Station tour»

> Tutte e otto le stazioni di fila, senza la corsa in mezzo: si ripassa la tecnica di ognuna e ci si allena a passare da una all'altra.

**Principiante** · circa 45′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 2 giri con 3:00 di recupero: SkiErg 250 m (facile) → Spinta della slitta 25 m (leggero) → Traino della slitta con la fune 25 m (leggero) → Burpee con salto in lungo 20 m (facile) → Vogatore 250 m (facile) → Farmer's walk 50 m (leggero) → Affondi con sandbag 25 m (leggero) → Wall ball (25 × leggero)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 60′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 2 giri con 3:00 di recupero: SkiErg 500 m (ritmo gara) → Spinta della slitta 25 m (peso gara) → Traino della slitta con la fune 25 m (peso gara) → Burpee con salto in lungo 40 m (ritmo gara) → Vogatore 500 m (ritmo gara) → Farmer's walk 100 m (peso gara) → Affondi con sandbag 50 m (peso gara) → Wall ball (50 × peso gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 75′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 2 giri con 3:00 di recupero: SkiErg 750 m (ritmo gara) → Spinta della slitta 50 m (peso gara) → Traino della slitta con la fune 50 m (peso gara) → Burpee con salto in lungo 40 m (ritmo gara) → Vogatore 750 m (ritmo gara) → Farmer's walk 150 m (peso gara) → Affondi con sandbag 50 m (peso gara) → Wall ball (60 × peso gara)
- Defaticamento: 1000 m di corsa lenta

### Lungo con finale di stazioni

`hyrox_long_run_stations` · continuo · aerobico · in inglese «Long run with stations to finish»

> Un lungo facile e poi le stazioni a ritmo gara, con le gambe già stanche: resistenza per la seconda metà di gara.

**Principiante** · circa 45′

- Lavoro: 4000 m di corsa lenta → Vogatore 500 m (ritmo gara) → Farmer's walk 100 m (leggero) → Wall ball (30 × leggero)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 60′

- Lavoro: 6000 m di corsa lenta → Vogatore 1000 m (ritmo gara) → Farmer's walk 200 m (peso gara) → Wall ball (50 × peso gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 80′

- Lavoro: 8000 m di corsa lenta → Vogatore 1000 m (ritmo gara) → Farmer's walk 200 m (peso gara) → Affondi con sandbag 100 m (peso gara) → Wall ball (75 × peso gara)
- Defaticamento: 1000 m di corsa lenta

### Blocchi a soglia

`hyrox_threshold_bricks` · a giri · soglia · in inglese «Threshold bricks»

> Tratti lunghi di corsa a soglia seguiti dal SkiErg: ci si allena a tenere un ritmo alto per molti minuti di fila.

**Principiante** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 2 giri con 2:00 di recupero: 1500 m di corsa alla soglia → SkiErg 500 m (ritmo gara)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 50′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, 2 giri con 2:00 di recupero: 2000 m di corsa alla soglia → SkiErg 1000 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 65′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 3 giri con 2:00 di recupero: 2000 m di corsa alla soglia → SkiErg 1000 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

### EMOM wall ball e burpee broad jump

`hyrox_emom_wall_balls_burpees` · EMOM · forza resistente · in inglese «EMOM wall balls and burpee broad jumps»

> Le due stazioni che chiudono le gambe, a finestre di due minuti: si lavora, si recupera quello che resta. Abitua a ripartire sui wall ball con il fiato corto, come in fondo alla gara.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, ogni 2:00 per 16:00: Wall ball (15 × leggero) → Burpee con salto in lungo 15 m (facile)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, ogni 2:00 per 20:00: Wall ball (20 × peso gara) → Burpee con salto in lungo 20 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 45′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, ogni 2:00 per 24:00: Wall ball (25 × peso gara) → Burpee con salto in lungo 30 m (forte)
- Defaticamento: 1000 m di corsa lenta

### AMRAP corsa, SkiErg e vogatore

`hyrox_amrap_run_ski_row` · AMRAP · soglia · in inglese «AMRAP run, SkiErg and rower»

> Senza fermarsi fra la corsa e i due ergometri, a un ritmo che regge fino alla fine. Conta i giri: è la misura di quanto reggi il passo quando le braccia sono stanche.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 15:00: 300 m di corsa al passo di gara → SkiErg 200 m (facile) → Vogatore 200 m (facile)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 20:00: 400 m di corsa al passo di gara → SkiErg 250 m (ritmo gara) → Vogatore 250 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 50′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, più giri possibile in 25:00: 500 m di corsa al passo di gara → SkiErg 300 m (ritmo gara) → Vogatore 300 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

### AMRAP trasporto, affondi e wall ball

`hyrox_amrap_carry_lunges_wall_balls` · AMRAP · forza resistente · in inglese «AMRAP carry, lunges and wall balls»

> Le ultime tre stazioni della gara, in giri corti e senza correre: presa, gambe e spalle già stanche. Serve a non spezzare i wall ball quando ci arrivi dopo gli affondi.

**Principiante** · circa 30′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 10:00: Farmer's walk 40 m (leggero) → Affondi con sandbag 15 m (leggero) → Wall ball (10 × leggero)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 15:00: Farmer's walk 50 m (peso gara) → Affondi con sandbag 20 m (peso gara) → Wall ball (15 × peso gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 40′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, più giri possibile in 20:00: Farmer's walk 100 m (peso gara) → Affondi con sandbag 25 m (peso gara) → Wall ball (20 × peso gara)
- Defaticamento: 1000 m di corsa lenta

### Corsa, affondi e burpee broad jump senza slitta

`hyrox_home_run_lunges_broad_jumps` · a giri · ritmo gara · in inglese «Run, lunges and burpee broad jumps without a sled» · **al posto delle stazioni che mancano**

> La corsa sotto fatica per chi non ha la slitta: gli affondi con i manubri caricano le gambe come la spinta, e i burpee con salto sono quelli della gara.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 4 giri con 1:00 di recupero: 500 m di corsa al passo di gara → Affondi con manubri (16 × 6/10 kg) → Burpee con salto in lungo 20 m (facile)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 5 giri con 1:00 di recupero: 1000 m di corsa al passo di gara → Affondi con manubri (20 × 8/12 kg) → Burpee con salto in lungo 30 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 6 giri con 0:45 di recupero: 1000 m di corsa al passo di gara → Affondi con manubri (24 × 10/16 kg) → Burpee con salto in lungo 40 m (ritmo gara)
- Defaticamento: 1000 m di corsa lenta

### Corsa, trasporto e squat senza slitta

`hyrox_home_run_carry_squats` · a giri · ritmo gara · in inglese «Run, carry and squats without a sled» · **al posto delle stazioni che mancano**

> Presa e gambe sotto carico, e subito dopo la corsa: il trasporto con i manubri è quello della gara, e il goblet squat prende il posto degli affondi col sacco.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 4 giri con 1:00 di recupero: 800 m di corsa al passo di gara → Farmer's walk 100 m (leggero) → Goblet squat (15 × 8/12 kg)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 5 giri con 1:00 di recupero: 1000 m di corsa al passo di gara → Farmer's walk 150 m (peso gara) → Goblet squat (20 × 12/16 kg)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 6 giri con 0:45 di recupero: 1000 m di corsa al passo di gara → Farmer's walk 200 m (peso gara) → Goblet squat (20 × 16/24 kg)
- Defaticamento: 1000 m di corsa lenta

### Corsa, salti e affondi a corpo libero

`hyrox_bodyweight_run_jumps_lunges` · a giri · ritmo gara · in inglese «Run, jumps and lunges with no equipment» · **al posto delle stazioni che mancano**

> Quando non c'è niente: corsa, burpee con salto, affondi camminati e squat saltati. Le gambe arrivano alla corsa piene come dopo le stazioni.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri con 1:00 di recupero: 500 m di corsa al passo di gara → Burpee con salto in lungo 20 m (facile) → Affondi in camminata (30 rip.) → Squat jump (12 rip.)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 4 giri con 1:00 di recupero: 1000 m di corsa al passo di gara → Burpee con salto in lungo 30 m (ritmo gara) → Affondi in camminata (40 rip.) → Squat jump (15 rip.)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro, 4 giri con 0:45 di recupero: 1000 m di corsa al passo di gara → Burpee con salto in lungo 50 m (ritmo gara) → Affondi in camminata (60 rip.) → Squat jump (25 rip.)
- Defaticamento: 1000 m di corsa lenta

### Ripetute di devil press

`hyrox_home_devil_press_intervals` · ripetute · forza resistente · in inglese «Devil press intervals» · **al posto delle stazioni che mancano**

> Un movimento solo che prende tutto il corpo, come la slitta e il vogatore insieme: serie corte e pesanti, con un recupero vero.

**Principiante** · circa 30′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 5 × Devil press (8 × 5/7,5 kg), con 1:30 di recupero
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 6 × Devil press (10 × 7,5/12,5 kg), con 1:30 di recupero
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 40′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro: 8 × Devil press (12 × 10/17,5 kg), con 1:15 di recupero
- Defaticamento: 1000 m di corsa lenta

### AMRAP squat, rematore e burpee

`hyrox_home_amrap_squats_rows_burpees` · AMRAP · soglia · in inglese «AMRAP squats, rows and burpees» · **al posto delle stazioni che mancano**

> A ritmo costante con i manubri: gambe, schiena e fiato, come le stazioni di forza della gara, senza fermarsi.

**Principiante** · circa 30′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 10:00: Squat con manubri (12 × 6/10 kg) → Rematore con due manubri (10 × 6/10 kg) → Burpee (6 rip.)
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 15:00: Squat con manubri (15 × 8/14 kg) → Rematore con due manubri (12 × 8/14 kg) → Burpee (8 rip.)
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 40′

- Riscaldamento: 1500 m di corsa lenta
- Lavoro, più giri possibile in 20:00: Squat con manubri (15 × 12/20 kg) → Rematore con due manubri (12 × 12/20 kg) → Burpee (10 rip.)
- Defaticamento: 1000 m di corsa lenta

### Soglia, affondi e piegamenti a corpo libero

`hyrox_bodyweight_threshold_run_lunges` · continuo · soglia · in inglese «Threshold, lunges and push-ups with no equipment» · **al posto delle stazioni che mancano**

> Tratti lunghi alla soglia con il corpo libero in mezzo: alza il ritmo che si regge per tutta la gara, anche senza attrezzi.

**Principiante** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 1500 m di corsa alla soglia → Affondi in camminata (30 rip.) → 1000 m di corsa alla soglia → Piegamenti sulle braccia (15 rip.) → 1000 m di corsa alla soglia
- Defaticamento: 500 m di corsa lenta

**Intermedio** · circa 45′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 2000 m di corsa alla soglia → Affondi in camminata (40 rip.) → 1500 m di corsa alla soglia → Piegamenti sulle braccia (20 rip.) → 1500 m di corsa alla soglia
- Defaticamento: 1000 m di corsa lenta

**Avanzato** · circa 55′

- Riscaldamento: 2000 m di corsa lenta
- Lavoro: 2500 m di corsa alla soglia → Affondi in camminata (50 rip.) → 2000 m di corsa alla soglia → Piegamenti sulle braccia (25 rip.) → 2000 m di corsa alla soglia
- Defaticamento: 1000 m di corsa lenta

## CrossFit — 16 allenamenti

| Allenamento | Forma | Stimolo | Durata (P · I · A) | Dove |
|---|---|---|---|---|
| 21-15-9 thruster e trazioni | continuo | ritmo gara | 25′ · 25′ · 25′ | palestra completa |
| AMRAP trazioni, piegamenti e squat | AMRAP | soglia | 25′ · 30′ · 35′ | palestra completa |
| Corsa, swing e trazioni a giri | a giri | ritmo gara | 30′ · 30′ · 30′ | palestra piccola |
| EMOM swing e burpee | EMOM | soglia | 25′ · 27′ · 31′ | palestra completa |
| Lista lunga: dal vogatore ai thruster | continuo | forza resistente | 35′ · 40′ · 45′ | palestra completa |
| 21-15-9 stacchi e piegamenti in verticale | continuo | forza resistente | 25′ · 25′ · 25′ | palestra completa |
| Trenta slanci a tempo | continuo | ritmo gara | 20′ · 20′ · 20′ | palestra completa |
| AMRAP vogatore, wall ball e burpee | AMRAP | soglia | 25′ · 30′ · 35′ | palestra completa |
| EMOM girate al petto | EMOM | forza resistente | 20′ · 22′ · 24′ | palestra completa |
| Corsa, trazioni, piegamenti, squat, corsa | continuo | aerobico | 30′ · 40′ · 60′ | palestra completa |
| Scala di corda e sit-up | continuo | ritmo gara | 20′ · 22′ · 22′ | palestra completa |
| Ripetute al vogatore | ripetute | soglia | 30′ · 35′ · 40′ | palestra completa |
| Strappi con manubrio, burpee e corsa a giri | a giri | soglia | 30′ · 35′ · 40′ | casa con i manubri |
| Aerobico fra vogatore, bici e corsa | continuo | aerobico | 30′ · 40′ · 50′ | palestra completa |
| AMRAP ginnico | AMRAP | forza resistente | 25′ · 27′ · 27′ | palestra completa |
| EMOM a tre: wall ball, addome e vogatore | EMOM | soglia | 25′ · 28′ · 31′ | palestra completa |

### 21-15-9 thruster e trazioni

`cf_thruster_pull_up_21_15_9` · continuo · ritmo gara · in inglese «21-15-9 thrusters and pull-ups»

> Uno sprint di pochi minuti, senza pause: 21, 15 e 9 thruster, ogni volta seguiti dalle stesse trazioni. Nel CrossFit è il «Fran». Insegna a tenere il ritmo quando brucia.

**Principiante** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Thruster con kettlebell (21 × 8/12 kg) → Rematore inverso (21 rip.) → Thruster con kettlebell (15 × 8/12 kg) → Rematore inverso (15 rip.) → Thruster con kettlebell (9 × 8/12 kg) → Rematore inverso (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Thruster con bilanciere (21 × 20/30 kg) → Trazioni alla sbarra (21 rip.) → Thruster con bilanciere (15 × 20/30 kg) → Trazioni alla sbarra (15 rip.) → Thruster con bilanciere (9 × 20/30 kg) → Trazioni alla sbarra (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Thruster con bilanciere (21 × 29/43 kg) → Trazioni kipping (21 rip.) → Thruster con bilanciere (15 × 29/43 kg) → Trazioni kipping (15 rip.) → Thruster con bilanciere (9 × 29/43 kg) → Trazioni kipping (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### AMRAP trazioni, piegamenti e squat

`cf_amrap_pull_push_squat` · AMRAP · soglia · in inglese «AMRAP pull-ups, push-ups and squats»

> Più giri possibile di tre movimenti a corpo libero, a un ritmo che regge fino alla fine. Nel CrossFit è il «Cindy». Il numero di giri è il tuo riferimento: rifallo fra un mese.

**Principiante** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, più giri possibile in 12:00: Rematore inverso (5 rip.) → Piegamenti inclinati (8 rip.) → Squat a corpo libero (12 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 30′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, più giri possibile in 15:00: Trazioni alla sbarra (5 rip.) → Piegamenti sulle braccia (10 rip.) → Squat a corpo libero (15 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 35′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, più giri possibile in 20:00: Trazioni alla sbarra (5 rip.) → Piegamenti sulle braccia (10 rip.) → Squat a corpo libero (15 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### Corsa, swing e trazioni a giri

`cf_run_swing_pull_up` · a giri · ritmo gara · in inglese «Run, swings and pull-ups in rounds»

> Tre giri veloci di corsa, swing e trazioni, da finire nel minor tempo. Nel CrossFit è l'«Helen». La corsa svelta fa arrivare al kettlebell con il fiato corto: è lì che si impara.

**Principiante** · circa 30′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, 3 giri senza recupero: 200 m di corsa al passo delle ripetute → Swing con kettlebell (15 × 8/12 kg) → Rematore inverso (9 rip.)
- Defaticamento: 400 m di corsa lenta

**Intermedio** · circa 30′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, 3 giri senza recupero: 400 m di corsa al passo delle ripetute → Swing con kettlebell (21 × 12/16 kg) → Trazioni alla sbarra (9 rip.)
- Defaticamento: 400 m di corsa lenta

**Avanzato** · circa 30′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 3 giri senza recupero: 400 m di corsa al passo delle ripetute → Swing con kettlebell (21 × 16/24 kg) → Trazioni alla sbarra (12 rip.)
- Defaticamento: 600 m di corsa lenta

### EMOM swing e burpee

`cf_emom_swing_burpee` · EMOM · soglia · in inglese «EMOM swings and burpees»

> A ogni minuto un compito, alternando swing e burpee: il recupero è quello che resta del minuto. Se un minuto non ti lascia almeno quindici secondi, togli ripetizioni.

**Principiante** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, ogni 1:00 per 10:00: Swing con kettlebell (12 × 8/12 kg) → Burpee (6 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 27′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, ogni 1:00 per 12:00: Swing con kettlebell (15 × 12/16 kg) → Burpee (10 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 31′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, ogni 1:00 per 16:00: Swing con kettlebell (18 × 16/24 kg) → Burpee (12 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### Lista lunga: dal vogatore ai thruster

`cf_chipper_row_to_thruster` · continuo · forza resistente · in inglese «Chipper: from the rower to thrusters»

> Una lista di movimenti da finire una volta sola, in ordine, con le ripetizioni che scendono. Si spezza in serie piccole fin dall'inizio: chi parte forte si ferma a metà.

**Principiante** · circa 35′

- Riscaldamento: 800 m di corsa lenta
- Lavoro: Vogatore 500 m (facile) → Wall ball (30 × 3/4 kg) → Sit-up (25 rip.) → Box jump (15 rip.) → Burpee (10 rip.) → Thruster con kettlebell (10 × 8/12 kg)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 40′

- Riscaldamento: 800 m di corsa lenta
- Lavoro: Vogatore 1000 m (facile) → Wall ball (40 × 4/6 kg) → Sit-up (40 rip.) → Box jump (30 rip.) → Burpee (20 rip.) → Thruster con bilanciere (10 × 20/30 kg)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 45′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: Vogatore 1000 m (forte) → Wall ball (50 × 6/9 kg) → Toes to bar (40 rip.) → Box jump (30 rip.) → Burpee (20 rip.) → Thruster con bilanciere (10 × 29/43 kg)
- Defaticamento: Cyclette 5:00 (facile)

### 21-15-9 stacchi e piegamenti in verticale

`cf_deadlift_handstand_21_15_9` · continuo · forza resistente · in inglese «21-15-9 deadlifts and handstand push-ups»

> 21, 15 e 9 stacchi, ogni volta seguiti da una spinta sopra la testa a corpo libero. Nel CrossFit è il «Diane». Lo stacco si fa con la schiena ferma anche all'ultima ripetizione: se cede, si toglie peso.

**Principiante** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Stacco da terra (21 × 30/40 kg) → Piegamenti inclinati (21 rip.) → Stacco da terra (15 × 30/40 kg) → Piegamenti inclinati (15 rip.) → Stacco da terra (9 × 30/40 kg) → Piegamenti inclinati (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Stacco da terra (21 × 50/70 kg) → Piegamenti a V (21 rip.) → Stacco da terra (15 × 50/70 kg) → Piegamenti a V (15 rip.) → Stacco da terra (9 × 50/70 kg) → Piegamenti a V (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Stacco da terra (21 × 70/102 kg) → Piegamenti in verticale (21 rip.) → Stacco da terra (15 × 70/102 kg) → Piegamenti in verticale (15 rip.) → Stacco da terra (9 × 70/102 kg) → Piegamenti in verticale (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### Trenta slanci a tempo

`cf_clean_and_jerk_for_time` · continuo · ritmo gara · in inglese «Thirty clean and jerks for time»

> Un solo movimento, da terra a sopra la testa, ripetuto fino alla fine nel minor tempo. Nel CrossFit è il «Grace». Singole veloci con un respiro in mezzo battono le serie lunghe.

**Principiante** · circa 20′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Girata e spinta (20 × 15/20 kg)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 20′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Slancio (30 × 30/43 kg)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 20′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: Slancio (30 × 43/61 kg)
- Defaticamento: Cyclette 5:00 (facile)

### AMRAP vogatore, wall ball e burpee

`cf_amrap_row_wall_ball_burpee` · AMRAP · soglia · in inglese «AMRAP rower, wall balls and burpees»

> Un lavoro a ritmo costante fra vogatore, wall ball e burpee. Il primo giro deve sembrare facile: il lavoro vero comincia nella seconda metà.

**Principiante** · circa 25′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, più giri possibile in 10:00: Vogatore 200 m (facile) → Wall ball (10 × 3/4 kg) → Burpee (6 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 30′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, più giri possibile in 15:00: Vogatore 250 m (facile) → Wall ball (12 × 4/6 kg) → Burpee (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 35′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, più giri possibile in 20:00: Vogatore 300 m (forte) → Wall ball (15 × 6/9 kg) → Burpee (12 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### EMOM girate al petto

`cf_emom_power_clean` · EMOM · forza resistente · in inglese «EMOM power cleans»

> Poche girate pulite a ogni minuto, con un carico che resta veloce fino all'ultimo. È tecnica sotto un po' di fatica, non una prova di forza: se il bilanciere rallenta, si scarica.

**Principiante** · circa 20′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, ogni 1:00 per 8:00: Girata al petto (2 × 15/20 kg)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 22′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, ogni 1:00 per 10:00: Girata al petto (3 × 30/43 kg)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 24′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, ogni 1:00 per 12:00: Girata al petto (3 × 43/61 kg)
- Defaticamento: Cyclette 5:00 (facile)

### Corsa, trazioni, piegamenti, squat, corsa

`cf_run_pull_push_squat_run` · continuo · aerobico · in inglese «Run, pull-ups, push-ups, squats, run»

> Un lavoro lungo: si corre, si fanno tutte le trazioni, i piegamenti e gli squat spezzandoli come si vuole, e si corre di nuovo. Nel CrossFit è il «Murph». Chi comincia ne fa un quarto.

**Principiante** · circa 30′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: 400 m di corsa alla soglia → Rematore inverso (25 rip.) → Piegamenti inclinati (50 rip.) → Squat a corpo libero (75 rip.) → 400 m di corsa alla soglia
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 40′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: 800 m di corsa alla soglia → Trazioni alla sbarra (50 rip.) → Piegamenti sulle braccia (100 rip.) → Squat a corpo libero (150 rip.) → 800 m di corsa alla soglia
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 60′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro: 1600 m di corsa alla soglia → Trazioni alla sbarra (100 rip.) → Piegamenti sulle braccia (200 rip.) → Squat a corpo libero (300 rip.) → 1600 m di corsa alla soglia
- Defaticamento: Cyclette 5:00 (facile)

### Scala di corda e sit-up

`cf_rope_sit_up_ladder` · continuo · ritmo gara · in inglese «Jump rope and sit-up ladder»

> Una scala che scende: salti con la corda e sit-up, sempre meno a ogni gradino. Nel CrossFit è l'«Annie», con i double under. Chi non li ha salta il doppio dei singoli.

**Principiante** · circa 20′

- Riscaldamento: 800 m di corsa lenta
- Lavoro: Salto della corda (60 rip.) → Sit-up (30 rip.) → Salto della corda (40 rip.) → Sit-up (20 rip.) → Salto della corda (20 rip.) → Sit-up (10 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 22′

- Riscaldamento: 800 m di corsa lenta
- Lavoro: Salto della corda (100 rip.) → Sit-up (50 rip.) → Salto della corda (80 rip.) → Sit-up (40 rip.) → Salto della corda (60 rip.) → Sit-up (30 rip.) → Salto della corda (40 rip.) → Sit-up (20 rip.) → Salto della corda (20 rip.) → Sit-up (10 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 22′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: Double under (50 rip.) → Sit-up (50 rip.) → Double under (40 rip.) → Sit-up (40 rip.) → Double under (30 rip.) → Sit-up (30 rip.) → Double under (20 rip.) → Sit-up (20 rip.) → Double under (10 rip.) → Sit-up (10 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### Ripetute al vogatore

`cf_row_intervals` · ripetute · soglia · in inglese «Rower intervals»

> Tratti forti al vogatore con un recupero vero in mezzo. Il passo deve essere lo stesso dalla prima all'ultima: se l'ultima è più lenta di tre secondi, la prima era troppo forte.

**Principiante** · circa 30′

- Riscaldamento: 800 m di corsa lenta
- Lavoro: 4 × Vogatore 300 m (forte), con 2:00 di recupero
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 35′

- Riscaldamento: 800 m di corsa lenta
- Lavoro: 5 × Vogatore 500 m (forte), con 2:00 di recupero
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro: 6 × Vogatore 500 m (forte), con 1:30 di recupero
- Defaticamento: Cyclette 5:00 (facile)

### Strappi con manubrio, burpee e corsa a giri

`cf_dumbbell_snatch_burpee_run` · a giri · soglia · in inglese «Dumbbell snatches, burpees and run in rounds»

> Giri con un manubrio solo e poco spazio: strappi alternando il braccio, burpee e un tratto di corsa. Si fa ovunque. Il ritmo è quello a cui i burpee non si fermano mai.

**Principiante** · circa 30′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, 3 giri con 1:00 di recupero: Strappo con manubrio (8 × 7,5/10 kg) → Burpee (6 rip.) → 200 m di corsa alla soglia
- Defaticamento: 400 m di corsa lenta

**Intermedio** · circa 35′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, 4 giri con 0:45 di recupero: Strappo con manubrio (10 × 10/15 kg) → Burpee (8 rip.) → 200 m di corsa alla soglia
- Defaticamento: 400 m di corsa lenta

**Avanzato** · circa 40′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, 5 giri senza recupero: Strappo con manubrio (10 × 15/22,5 kg) → Burpee (10 rip.) → 200 m di corsa al passo delle ripetute
- Defaticamento: 600 m di corsa lenta

### Aerobico fra vogatore, bici e corsa

`cf_aerobic_row_bike_run` · continuo · aerobico · in inglese «Aerobic on the rower, the bike and the run»

> Un lavoro facile e lungo su tre attrezzi, a ritmo da conversazione: costruisce il motore che regge i WOD e fa recuperare da quelli duri.

**Principiante** · circa 30′

- Lavoro: Vogatore 8:00 (facile) → Cyclette 8:00 (facile) → 1500 m di corsa lenta → Vogatore 5:00 (facile)

**Intermedio** · circa 40′

- Lavoro: Vogatore 10:00 (facile) → Cyclette 10:00 (facile) → 2000 m di corsa lenta → Vogatore 10:00 (facile)

**Avanzato** · circa 50′

- Lavoro: Vogatore 12:00 (facile) → Cyclette 12:00 (facile) → 3000 m di corsa lenta → Vogatore 10:00 (facile)

### AMRAP ginnico

`cf_amrap_gymnastics` · AMRAP · forza resistente · in inglese «Gymnastics AMRAP»

> Movimenti ginnici in serie piccole e pulite, per più giri possibile. Conta la qualità: una ripetizione storta non vale, e chi non ha ancora il movimento usa quello più facile della sua versione.

**Principiante** · circa 25′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, più giri possibile in 10:00: Rematore inverso (6 rip.) → Sit-up (10 rip.) → Squat a corpo libero (12 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 27′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, più giri possibile in 12:00: Trazioni alla sbarra (5 rip.) → Sollevamento gambe alla sbarra (8 rip.) → Box jump (10 rip.)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 27′

- Riscaldamento: Vogatore 5:00 (facile)
- Lavoro, più giri possibile in 12:00: Muscle-up alla sbarra (3 rip.) → Toes to bar (6 rip.) → Box jump (9 rip.)
- Defaticamento: Cyclette 5:00 (facile)

### EMOM a tre: wall ball, addome e vogatore

`cf_emom_wall_ball_bar_row` · EMOM · soglia · in inglese «Three-way EMOM: wall balls, core and rower»

> Tre compiti che girano, uno a ogni minuto: gambe, addome, vogatore. Ogni minuto deve lasciare un po' di recupero: è un lavoro di ritmo, non uno sprint.

**Principiante** · circa 25′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, ogni 1:00 per 12:00: Wall ball (10 × 3/4 kg) → Sit-up (12 rip.) → Vogatore 150 m (facile)
- Defaticamento: Cyclette 5:00 (facile)

**Intermedio** · circa 28′

- Riscaldamento: 800 m di corsa lenta
- Lavoro, ogni 1:00 per 15:00: Wall ball (14 × 4/6 kg) → Sollevamento gambe alla sbarra (10 rip.) → Vogatore 180 m (forte)
- Defaticamento: Cyclette 5:00 (facile)

**Avanzato** · circa 31′

- Riscaldamento: 1000 m di corsa lenta
- Lavoro, ogni 1:00 per 18:00: Wall ball (18 × 6/9 kg) → Toes to bar (12 rip.) → Vogatore 220 m (forte)
- Defaticamento: Cyclette 5:00 (facile)

