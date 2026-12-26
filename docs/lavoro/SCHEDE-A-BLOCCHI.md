# Le regole delle schede a blocchi — il piano

Le domande «Per Davide» della §37 di `DA-FARE.md` (corsa, trail, nuoto, camminata, trekking, Hyrox: le schede fatte di blocchi
e non di esercizi), con le risposte di Luca del 03/11 e, dove Luca ha delegato (*«crea te una logica algoritmica sensata e delle
linee guida sensate sulla base di quello che è tutta la conoscenza umana finora»*), le regole proposte da Claude con le fonti.
**Niente qui è ancora nel codice**: la §2 dice cosa fa il codice oggi (fotografia del 03/11), la §5 le fasi. Le regole di
allenamento restano di Davide: quelle della §3 si rivedono con lui quando vuole, e un numero cambiato qui si cambia anche
nelle costanti che lo portano.

## 1. Le risposte di Luca (03/11), testuali

1. **La crescita del carico**: *«Sarebbe bene che la cresta del carico ogni tot, tipo ogni 2 settimane, si ricalibrasse in base
   ai risultati negli allenamenti e di conseguenza aumentasse volume, ripetute e anche il passo.»*
2. **Lo scarico**: *«Lo scarico ogni 4ª settimana, sì, va bene, e anche prima della gara.»*
3. **Le zone**: *«Le zone all'inizio si caricano sulla frequenza cardiaca massima e poi in base ai risultati del test.»* E: *«adesso
   i test, non è previsto inserire il risultato di un test. C'è solo scritto in descrizione cosa fare [...] Dobbiamo studiarci
   qualcosa per quello.»*
4. **Quando una scheda vale come fatta**: *«se è per palestra quando viene spuntata termine allenamento e per gli altri sport
   quando viene riconosciuto un allenamento previsto della stessa disciplina di quella scheda.»*
5. **Pausa o settimana saltata**: *«si fa slittare di 1 settimana tutto il programma e si va avanti.»*
6. **Il dolore su una seduta a blocchi**: *«Fino a 4 si accorcia al lavoro. Da 4, cioè da 5 in su, diventa un lento. Però poi
   bisogna trovare un modo eventualmente per recuperarla.»*
7. **Il fartlek**: *«per adesso lascialo in sospeso, poi valutiamo.»*
8. **Il resto** (quante ripetute, a che ritmo, quanto recupero, quanto dura una seduta, per sport e per livello): delegato, la §3.

**Il secondo giro, sulle regole proposte (03/11)**: *«ogni due settimane l'app dà un giudizio sulle sedute fatte, ma non deve
chiedere avanti, tieni o indietro all'utente. Deve solo dirgli, ho visto che stai migliorando, propongo di andare in questa
direzione, proponi l'avanti o di rimanere. E deve crescere tutto. Un po' il volume, un po' le ripetute, un po' il passo, un po'
il chilometraggio. Al massimo del 2% per volta mi sembra poco.»* Lo scarico: *«passerei a 7 giorni per il 10 km, 2 settimane per
una maratona»*. Approvati così come sono: la FC massima con 208 − 0,7 × età, le zone dal test di corsa, il test del nuoto, la
settimana saltata, il dolore sui blocchi. E *«Per il nuoto riproduci e risolvi l'errore»*: fatto (fase 0).

**Il terzo giro (03/11)**: *«prima il piano prevedeva già degli incrementi standard, rimettili più conservativi (regola del 2% ad
esempio) e dopo i risultati dei test si confermano o migliorano o abbassano»*; e *«Test e carta test devono esserci per tutte le
discipline disponibili nei piani»*. La simulazione e i problemi trovati, mandati a Luca lo stesso giorno, sono nella §4: la §3.1
qui sotto è da riscrivere quando li ha decisi.

## 2. Cosa fa il codice oggi (03/11)

| Tema | Oggi | Rispetto alle risposte |
|---|---|---|
| Crescita | +7% a settimana fisso (`PlanWriter.IMPROVE_STEP`, `LoadGrowth.factor`), tetto 1,25 (nuoto 1,30); cresce solo il totale di metri o minuti, ~~mai le ripetute né il passo~~ *(dal 20/12 nei piani di corsa e trail le sedute dure salgono a gradini e il lungo al più +10%, DECISIONI 2026-12-20 (5))*. Le gare con `Periodisation` e `ProgrammeWriter.VOLUME_RAMP`, mai più del +10% a settimana | **da cambiare**: non guarda i risultati |
| Scarico | ogni 4ª settimana al 65% (`LoadGrowth.isDeload`, `PlanWriter.DELOAD`), solo se il piano cresce; nei piani verso una gara al 72% ~~a fine BASE e BUILD~~ *(dal 20/12 a fine di ogni ciclo di tre o quattro settimane, `Periodisation.isDeload`, DECISIONI 2026-12-20 (4))*. Avvicinamento: maratona 3 settimane, mezza e Hyrox 2, altre gare 1 (`Periodisation.taperWeeksFor`); i piani di schede solo gli ultimi 6 giorni | **va bene**, tranne i 6 giorni dei piani di schede |
| Zone | 50/60/70/80/90% della FC massima (`HeartRateZoneCalculator`), dalla FC dichiarata o da 220−età; servono solo per il tempo in zona delle attività. I passi sono scarti fissi sul chilometro secco dichiarato (`PlanWriter`: lento +95, lungo +85, soglia +25, ripetute +10 s/km) | **metà**: la FC c'è, il test no |
| Test | `RUN_TEST`, `SWIM_TEST`, `HYB_TEST`… nella prima e nell'ultima settimana dei piani scritti da Myono, **solo come testo** («Segna il tempo»). Nessun campo per il risultato; `AthleteResult` esiste per le gare e i test segnati come data, e nessuno lo rilegge | **manca**: la §3.4 |
| Fatta | `PlannedSessionService.onWorkoutRecorded`: giorno dell'atleta più famiglia di sport (`SportType.closes()`), la prima seduta aperta vince; «Termina» passa dalla stessa strada | **già così**, la regola 4 è quella di oggi |
| Pausa | i piani di schede si mettono in pausa e riprendono con `paused_weeks` (la settimana di carico riparte da dove era, la fine slitta, tranne una gara); i piani scritti da Myono non hanno pausa, ma ripianificano da lunedì dopo due sedute chiave perse in tre settimane | **da estendere**: la settimana saltata senza pausa non sposta niente |
| Dolore | `PainAdaptation`, da 1 a 10: da 1 a 2 niente, da 3 a 5 il 20% in meno, da 6 il 50% o il salto nei primi tre giorni; una seduta a blocchi perde il 20% del totale e la qualità diventa «a ritmo facile» solo nel testo; i blocchi non si accorciano | **da cambiare**: la §3.6 |
| Modelli | `ScheduleTemplates`: corsa (lento 8 km, 6×1000, 3×10′, lungo 16 km, progressivo, fartlek 8×2′), camminata, trekking, nuoto (1000, 10×100, 2000), Hyrox (8×1 km + stazione); parametri solo i passi dichiarati, nessun livello | **da cambiare**: la §3.7 |

**Un difetto trovato rileggendo, corretto il 03/11** (fase 0): `ScheduleTemplates.fill` leggeva il passo del nuoto da
`paceOneKm` diviso dieci, ma dal 31/10 (V190) il nuoto dichiara `paceHundredM` e `paceOneKm` è vuoto: i modelli del nuoto
usavano sempre il ripiego di 120 s/100 m (riprodotto: 1:45 dichiarato, serie a 1:55).

## 3. Le regole

### 3.1 La crescita e il passo (risposta 1, decisa al terzo giro del 03/11)

Luca, al terzo giro: *«Il 2%, mi riferivo solamente alla tua proposta di movimento sul passo [...] Prima che facessimo i piani di
allenamento avevano delle progressioni che erano ben fatte e anche la stima del passo delle ripetute era ben fatta, quindi
applica quelle regole.»* Quindi:

- **Volume, ripetute e carichi crescono come prima**: +7% a settimana nei piani per migliorare, tre settimane su e una di
  scarico al 65%, il tetto a +25% (+30% in vasca), le ripetute che salgono con il livello della settimana *(dal 20/12, nella
  corsa e nel trail, a gradini come i blocchi gara: DECISIONI 2026-12-20 (5))* (`PlanWriter`,
  `LoadGrowth`); i piani verso una gara con la loro crescita (`Periodisation`, `ProgrammeWriter`, mai oltre il +10% a
  settimana); la palestra con la sua progressione per esercizio (`LoadProgression`).
- **Il passo si stima come prima**, dal chilometro secco dichiarato con gli scarti dei piani (ripetute +10 s/km, soglia +25,
  lento +95, lungo +85), e **si muove solo con i test, al più del 2% per test**, sempre come proposta con «Applica» e
  «Lascia com'è»:
  - entro il 2% dal passo di riferimento il test **conferma**, e non si propone niente;
  - meglio di così **propone di alzare**, del 2% al più (circa 6 s/km a 5′/km);
  - peggio di oltre il 3% **propone di ripeterlo** entro dieci giorni, e solo se il secondo conferma **propone di abbassare**,
    del 2% al più. *Dal 26/12 la ripetizione è una proposta concreta: il test al posto di una seduta dura della sua disciplina,
    nel primo giorno senza conflitti con le sedute attorno, per ogni disciplina (`TestPlacement`, DECISIONI 2026-12-26 (9)).*
- **Un test ogni sei settimane almeno**, nella settimana di scarico (si arriva riposati), oltre a quello della prima settimana
  e a quello dell'ultima; mai nell'avvicinamento a una gara. **Fatto il 03/11** nei piani per migliorare
  (`PlanWriter.TEST_EVERY_WEEKS`, `Load.DELOAD_TEST`).
- **Il test d'inizio c'è sempre, ed è la prima seduta di ogni disciplina** (Luca, 03/11: *«il test deve stare sempre anche a
  inizio piano»*): in ogni piano, nei piani di più discipline e nei blocchi verso una gara; non nel rientro da un infortunio.
  «Applica» riscrive il piano con il passo del test. **Fatto il 03/11** (`docs/DECISIONI.md`, 2026-11-03 (19)).
- **Niente proposta ogni due settimane**: il passo lo muove solo il test, e una seconda strada direbbe cose diverse.
- **Fonti**: Daniels, *Daniels' Running Formula* (passi da una prestazione); Mujika e Padilla 2003 (scarico); Gabbett 2016
  (salti di carico e infortuni).

### 3.2 Lo scarico e l'avvicinamento (risposta 2)

- **Ogni 4ª settimana** (tre di carico e una di scarico): volume al 65% (come oggi), **le sedute chiave restano** con un terzo
  delle ripetute in meno, il passo non cambia. L'intensità tenuta e il volume tolto è quello che conserva la forma (Mujika e
  Padilla 2003).
- **Prima di una gara**, per distanza (Bosquet 2007, meta-analisi: circa due settimane, volume giù del 40-60%, intensità e
  frequenza tenute):

  | Gara | Avvicinamento (Luca, 03/11: 7 giorni per il 10 km, 2 settimane per la maratona) | Volume |
  |---|---|---|
  | fino a 10 km, sprint di nuoto | 7 giorni | −40% |
  | mezza, Hyrox, trail fino a 30 km, nuoto di fondo | 10 giorni | −40%, poi −50% gli ultimi 4 giorni |
  | maratona, trail lungo | 14 giorni | −30%, poi −50% l'ultima settimana |

  Gli ultimi due giorni restano leggeri come oggi (`EASY_BEFORE_RACE`); i piani di schede passano dai 6 giorni di oggi a questa
  tabella.

### 3.3 Le zone (risposta 3)

- **All'inizio, dalla FC massima**: quella dichiarata, o stimata con **Tanaka (208 − 0,7 × età)** al posto di 220 − età, che
  sbaglia di più dopo i 40 anni (Tanaka, Monahan e Seals 2001; approvato da Luca il 03/11). Le cinque zone restano 50/60/70/80/90%.
- **Dopo un test, dalla soglia**:
  - **Corsa**: dal tempo del test, la prestazione equivalente sulle altre distanze con Riegel (t₂ = t₁ × (d₂/d₁)^1,06). Il passo
    delle **ripetute** è quello dei 5 km, la **soglia** quello di circa un'ora di gara (i 15 km), il **lento** e il **lungo** la
    soglia più 20-30%. Se il test ha la FC, la **soglia cardiaca** è la media dell'ultimo 60% del test × 0,97, e le zone si
    contano da lì (Friel: Z1 sotto 85%, Z2 85-89, Z3 90-94, Z4 95-99, Z5 da 100%). Il ×0,97 su un test da 3-5 km è una stima:
    da rivedere con Davide.
  - **Nuoto**: la **velocità critica** (CSS) da due prove, 400 m e 200 m con il recupero in mezzo: CSS = (T₄₀₀ − T₂₀₀) / 2 in
    secondi ogni 100 m. Il lento è CSS + 10-15 s, le serie al passo CSS − 2-5 s. Il test di oggi è una prova sola: diventa due.
  - **Hyrox**: il passo della corsa dal test di corsa; le stazioni restano quelle della scheda.
- **Un test vale finché non ne arriva un altro**, e se ne propone uno ogni 6-8 settimane: oggi c'è all'inizio e alla fine del
  piano; nei piani lunghi uno in mezzo.

### 3.4 Il risultato di un test (risposta 3, «studiarci qualcosa»)

Proposta: una seduta di test ha, dove oggi c'è solo la descrizione, **i campi del suo risultato**: il tempo (e la distanza, se il
test è a tempo), la FC media se l'atleta ce l'ha; per il nuoto i due tempi. Si riempiono da soli quando l'attività abbinata ha
i dati (orologio o tracker), e si scrivono a mano altrimenti. Salvato, il risultato **ricalcola i passi e le zone** (§3.3) e la
pagina lo dice: «Soglia: da 5:05 a 4:58/km». **È una funzionalità nuova**: si fa vedere prima con i mock.

**Luca, 03/11, come deve essere** (*«crea una card apposita in "in programma" con triangolo giallo con stessa foto della disciplina
del test e trattalo come fosse una gara, quindi dopo l'orario previsto o quando entra un allenamento della stessa disciplina deve
apparire un form come quello attuale per registrare risultati di una gara e da lì il coach deve capire condizione di partenza
dell'utente e calibrare i futuri allenamenti nel piano, comunicare sempre che propone delle modifiche e chiedere conferma a
utente. Per palestra ricalibra solo i carichi nelle schede alla successiva esecuzione sempre chiedendo conferma o meno, non tocca
esercizi né rep né test»*). Mock mandati lo stesso giorno, in attesa del via:

- **la carta «Test»** in «In programma», il giorno del test: triangolo giallo, la foto della disciplina (non le medaglie della
  gara), il cronometro, l'ora, e nella piega cosa fare;
- **la carta «Risultato»** dopo l'ora prevista o quando arriva un allenamento della stessa disciplina, con i numeri trovati;
- **il modulo del risultato** è quello delle gare: tempo, distanza e frequenza, già riempiti dall'attività trovata; per la
  palestra peso e ripetizioni della serie migliore di squat, panca e stacco;
- **la proposta** in «Myono propone», con «Applica» e «Lascia com'è»: i passi e le zone delle prossime sedute, e nient'altro;
- **la palestra**: alla prossima esecuzione di una scheda, nella scheda in corso, i carichi nuovi con «Applica» e «Lascia com'è»;
  esercizi, serie e ripetizioni restano.

**Per ogni disciplina dei piani** (Luca, 03/11: *«Test e carta test devono esserci per tutte le discipline disponibili nei
piani»*; la tabella approvata con *«Va bene a tutte le tue proposte»*):

| Disciplina | Il test | Il modulo del risultato |
|---|---|---|
| Corsa, trail | 5 km (3 km sotto i 15 km a settimana) | tempo, distanza, frequenza media |
| Nuoto | 400 m e 200 m | due tempi |
| Palestra | 5 ripetizioni massime su squat, panca e stacco | chili e ripetizioni per alzata |
| Camminata | 3 km a passo svelto | tempo, frequenza media |
| Trekking | una salita fissa, sempre la stessa | tempo, dislivello, frequenza media |
| Hyrox, CrossFit, OCR | il circuito di riferimento | tempo totale |
| Bici, canottaggio e gli altri di resistenza | 20 minuti a tutta (nuovo: oggi non c'è) | distanza, frequenza media |

### 3.5 Fatta, e la settimana saltata (risposte 4 e 5)

- **Fatta**: è la regola di oggi, e resta: palestra con «Termina», gli altri sport con un'attività della stessa famiglia lo
  stesso giorno.
- **Una settimana saltata** è una settimana con meno di un terzo delle sedute fatte e nessuna seduta chiave. Il lunedì dopo,
  **tutto il programma slitta di una settimana**: le sedute da fare vanno avanti di sette giorni, la fine del piano con loro, e la
  settimana di carico riparte da quella saltata (come `paused_weeks` per la pausa).
- **Con una gara la data non si sposta**: la settimana persa si toglie dal blocco di costruzione, mai dall'avvicinamento; se
  mancano meno di tre settimane alla gara non slitta niente.
- **Dopo due o più settimane saltate di fila** si riparte con una settimana più leggera (volume al 70%), come il ritorno dopo
  una pausa che c'è già (`returnFrames`).

### 3.6 Il dolore su una seduta a blocchi (risposta 6)

| Dolore | Seduta a blocchi |
|---|---|
| 1-2 | niente, come oggi |
| 3-4 | **si accorcia il lavoro**: riscaldamento e defaticamento restano, le ripetute dei blocchi di lavoro scendono di un terzo (arrotondate per difetto, almeno una), il passo resta |
| 5 o più | **diventa un lento**: zona 2, lunga quanto riscaldamento e defaticamento più metà del lavoro, al più 40 minuti; dal 7 resta il consiglio di farsi vedere (`SEE_SOMEONE_FROM`) e il salto nei primi tre giorni di oggi |

È diversa dalle fasce di oggi (da 3 a 5 il 20% in meno su tutta la seduta): per le schede a blocchi vale questa, per il resto
(palestra, sedute senza blocchi) restano quelle della settimana adattiva.

**Il recupero di una seduta diventata un lento** (o accorciata di più della metà): si riprova **una volta**, nel primo giorno dei
sette dopo in cui il dolore è a 1-2, che non è attaccato a un'altra seduta chiave o al lungo (48 ore in mezzo), non è in una
settimana di scarico o di avvicinamento, e ha il tempo libero negli orari. Se non c'è, la seduta si perde e **la ricalibrazione
non la conta come fallita**. Al più un recupero in sospeso; se due, si recupera la più importante (ripetute, poi soglia, poi
progressivo). È una **proposta** sulla carta del mattino, mai uno spostamento da solo.

### 3.7 Quante ripetute, a che passo, quanto dura (risposta 8)

**Una settimana**: almeno il 75-80% del tempo nelle zone 1-2 (Seiler 2010); sedute chiave: principiante 1, intermedio 2,
avanzato 2-3, con 48 ore fra due chiavi.

**Corsa** (passi dalla §3.3; recupero in corsa lenta):

| | Principiante | Intermedio | Avanzato |
|---|---|---|---|
| Ripetute (passo 5 km) | 5×400-600 m, recupero quanto la ripetuta | 5-6×800-1000 m, 90″-2′ | 6-8×1000 m o 5×1200 m, 2-3′ |
| Soglia | 2×8′, 2′ | 3×10′, 1′ | 4×10′ o 25-30′ continui |
| Lungo | 60-75′ | 75-105′ | 90-150′ |
| Lento | 30-40′ | 40-60′ | 45-75′ |

Il lavoro al passo delle ripetute non supera l'8% dei km della settimana né 10 km; la soglia il 10% (Daniels).

**Nuoto** (dalla CSS):

| | Principiante | Intermedio | Avanzato |
|---|---|---|---|
| Totale seduta | 1500-2000 m | 2500-3500 m | 3500-5000 m |
| Serie al passo | 8×50-100 m a CSS + 3″, 20-30″ di riposo | 10×100 m a CSS, 15″ | 15×100 m o 5×400 m a CSS, 10-20″ |

**Hyrox**: simulazione 4 (principiante), 6 (intermedio) o 8 (avanzato) × (1 km al passo di gara + una stazione); il passo di
gara è quello dei 5 km più 5-10%. **Camminata e trekking**: zona 2-3, crescono per durata e dislivello, non per passo.
**Durata di una seduta**: principiante 30-50′, intermedio 45-75′, avanzato 60-120′ (il lungo a parte). Il livello è quello di
«Cosa alleni» (V190); per la corsa, senza livello, lo dicono i km a settimana: sotto 20 principiante, sotto 50 intermedio.

**Il fartlek** resta com'è, in sospeso (risposta 7).

## 4. Le domande aperte

**La simulazione del terzo giro** (03/11, +2% a settimana con i blocchi di oggi: tre settimane su, una di scarico al 65%, il
blocco dopo che riparte dal secondo gradino; una corsa con lento da 8 km, lungo da 16 e 6×1000): in dodici settimane il lento va
da 8 a 8,5 km, il lungo da 16 a 17,5, le ripetute restano 6. I problemi, ognuno con la proposta:

1. **Lo scarico al 65% su una crescita del 2% allena meno di prima**: la media di un blocco è il 93% della settimana di partenza.
   Proposta: con il 2%, scarico all'80%.
2. **Le ripetute non crescono mai**: con il 2% una ripetuta in più arriva solo oltre l'8%. Proposta: +1 ripetuta a ogni blocco.
3. **Il 2% sul passo ogni settimana non regge**: in dodici settimane sarebbe da 4:40 a circa 3:50/km. Proposta: il passo si
   muove solo con i test.
4. **Il test di fine piano non calibra niente**, perché il piano è finito. Proposta: un test ogni 6-8 settimane, nella settimana
   di scarico (si arriva riposati), mai nell'avvicinamento a una gara.
5. **Un test andato male per un giorno storto abbassa tutto**. Proposta: entro il 2% conferma; meglio di così alza; peggio di
   oltre il 3% propone di ripeterlo entro dieci giorni, e abbassa solo se il secondo conferma.
6. **Due cose che muovono il passo** (la proposta ogni due settimane e il test) si contraddicono. Proposta: resta il test, e la
   proposta ogni due settimane si toglie.
7. **I piani verso una gara** hanno la loro crescita (BASE, BUILD, PEAK). Con il 2% una maratona non costruisce il lungo.
   Proposta: il 2% solo per i piani senza gara; quelli verso una gara tengono la loro crescita, con il tetto del +10% a
   settimana.

**Come è finita** (Luca, 03/11): *«Va bene a tutte le tue proposte»*, e poi la correzione: il 2% era per il passo, non per il
volume. Quindi i problemi 1, 2 e 3 non ci sono (nascevano dal 2% sul volume), il 4 è fatto, il 5, il 6 e il 7 sono la §3.1.

- ~~**Il risultato dei test (§3.4)**~~ e ~~**le fasi**~~: decisi il 03/11 (*«Va bene a tutte le tue proposte»*), una fase per volta.
- **Davide** può rivedere i numeri della §3 quando vuole; restano provvisori il ×0,97 della soglia cardiaca e le fasce della §3.7.

## 5. Le fasi

| | Fase | Cosa | Stato |
|---|---|---|---|
| 0 | Il passo del nuoto | `ScheduleTemplates` legge `paceHundredM`; la prova lo vede rosso prima | **fatto (03/11)**: `ScheduleTemplates.swimPaceOf`, `ScheduleTemplatesTest.theSwimTakesThePaceOverAHundred` (1:45 dava 1:55) |
| 1 | Il dolore sui blocchi | §3.6 in `PainAdaptation`: il lavoro accorciato, il lento, poi il recupero come proposta | da fare |
| 2 | Lo scarico e l'avvicinamento | §3.2: le chiavi tenute nello scarico, l'avvicinamento per distanza anche nei piani di schede | da fare |
| 3 | La settimana saltata | §3.5 | da fare |
| 4 | I modelli per livello | §3.7 in `ScheduleTemplates` e nei generatori | da fare |
| 5 | Il test che muove il passo | §3.1: il test ogni sei settimane nello scarico, il risultato che conferma, alza o abbassa del 2% al più, con la carta della proposta; i carichi dal test di forza | **fatto (03/11)**: `PlanWriter.TEST_EVERY_WEEKS`, `TestCalibration`, `StrengthTestLoads` |
| 6 | Il risultato dei test e le zone | §3.3 e §3.4: le date «Test» del piano (**fatte il 03/11**, `PlanTests`), la carta in «In programma», la carta del risultato, i moduli di palestra e nuoto, il test della bici | in corso |
