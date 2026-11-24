# Il catalogo degli allenamenti

Gli allenamenti di Hyrox (poi CrossFit e OCR), ognuno in tre versioni, una per livello. Oggi ne vengono i due
modelli di Hyrox di «Nuovo circuito»; il piano che sceglie da qui le sue sedute è ancora da fare
(`docs/lavoro/DA-FARE.md` §104). **Questa pagina è scritta dal file**
`src/main/resources/catalogo/allenamenti.json` (`TheWorkoutCataloguePageIsCurrentTest`): non si corregge
qui. Si corregge il file, la prova lascia la pagina giusta in `target/catalogo-allenamenti.txt`, e si copia.

**Le regole di allenamento le decide Davide.** Gli allenamenti sono stati scritti su delega, dai
formati della gara e dalla letteratura, e Davide li ha approvati il 24/11 («Il catalogo di allenamenti
va bene»). Per ognuno si può sempre dire «cambia questi numeri», «toglilo», o darne uno nuovo.

**Come si legge.** La corsa ha il passo dell'atleta: *lenta*, *al passo di gara* (dal tempo di Hyrox
dichiarato, o dal chilometro secco), *alla soglia*, *al passo delle ripetute*. Una stazione ha lo sforzo: per
quelle con un peso *leggero*, *peso gara*, *pesante*; per gli ergometri e i burpee *facile*,
*ritmo gara*, *forte*. **Il peso di gara l'atleta lo legge in chili**, quelli della categoria Open
per il suo sesso (la tabella qui sotto; «25 × 6 kg» sono 25 wall ball con la palla da 6); chi il sesso
non l'ha detto legge «peso gara». *Leggero* e *pesante* restano parole: di quanto non c'è una regola.
La durata è una stima. Il livello di Hyrox viene dal miglior tempo dichiarato: sotto 1:15:00 avanzato, sotto 1:40:00
intermedio (36:00 e 48:00 sul mezzo); senza un tempo, intermedio da un anno di allenamento in su.

| Peso di gara (Open) | Donne | Uomini |
|---|---|---|
| Sled push | 102 kg | 152 kg |
| Sled pull | 78 kg | 103 kg |
| Farmers carry | 2 × 16 kg | 2 × 24 kg |
| Sandbag lunges | 10 kg | 20 kg |
| Wall balls | 4 kg | 6 kg |

## Hyrox — 18 allenamenti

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

