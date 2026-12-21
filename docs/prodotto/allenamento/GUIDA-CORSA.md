# GUIDA TECNICA ALL'ALLENAMENTO DELLA CORSA
## Base di conoscenza per il motore di pianificazione di Myono

**Versione:** 1.0 · dicembre 2026 · **Lingua:** italiano · **Formato:** Markdown (copiabile così com'è come prompt di sistema o come documento di knowledge base)

> **Avvertenza.** Questo documento raccoglie metodi, numeri e regole pratiche della letteratura scientifica e dei principali allenatori. I valori numerici sono **indicativi**: vanno adattati all'individuo e aggiornati con i dati reali dell'atleta. Non sostituisce una valutazione medica. Dove un valore è una regola pratica e non un dato di ricerca, è segnalato come **(euristica)**.

---

## INDICE

0. Come usare questo documento (istruzioni per il modello)
1. Principi fondamentali dell'allenamento
2. Valutazione dell'atleta: come dimensionare livello e capacità
3. Zone di intensità, ritmi e riferimenti fisiologici
4. Test e valutazioni
5. Tipologie di allenamento (catalogo delle sedute)
6. Progressioni e regole di carico
7. Periodizzazione e struttura del piano
8. Filosofie e metodologie di allenamento
9. Condizioni e fattori esterni
10. Metriche e monitoraggio del carico
11. Regole di adattamento (autoregolazione)
12. Lavori complementari: forza, tecnica, mobilità, cross-training, nutrizione, sonno
13. Specificità per distanza
14. Algoritmo di generazione del piano, schema dati e checklist di validazione
15. Formule e codice di riferimento
16. Glossario italiano / inglese
17. Bibliografia essenziale

---

## 0. COME USARE QUESTO DOCUMENTO (ISTRUZIONI PER IL MODELLO)

### 0.1 Gerarchia delle decisioni
Quando due criteri sono in conflitto, vale quello più in alto:

1. **Sicurezza:** screening sanitario, dolore, malattia, segnali d'allarme (§2.1, §11).
2. **Capacità di carico attuale** dell'atleta (il "telaio": volume recente, storia di infortuni) (§2.3).
3. **Obiettivo e tempo disponibile** (data della gara, giorni/settimana, minuti per seduta).
4. **Principi generali** (progressione, specificità, recupero) (§1, §6).
5. **Filosofia/metodo scelto** (§8).
6. **Preferenze personali** (giorni, terreni, tipi di seduta graditi).

### 0.2 Regole di comportamento del modello
- **Se i dati mancano, usa il valore più prudente.** Marca come *provvisoria* ogni stima e programma un test di verifica entro 2-4 settimane.
- **Non inventare dati fisiologici.** Se non c'è FCmax misurata, usa formule solo come stima e preferisci passo e RPE.
- **Non diagnosticare infortuni o malattie.** Davanti ai segnali d'allarme (§2.1, §11.4) indirizza verso un medico o un fisioterapista.
- **Una variabile alla volta:** non aumentare nella stessa settimana sia il volume sia l'intensità in modo rilevante.
- **Spiega sempre lo scopo di ogni seduta** in una frase. Un atleta che capisce il perché si allena con più costanza.
- **Fornisci ogni intensità in tre forme:** passo (min/km), frequenza cardiaca (bpm) e RPE (1-10), più la potenza se disponibile.

### 0.3 Convenzioni e unità
| Simbolo | Significato |
|---|---|
| **vS** | Velocità di soglia (≈ ritmo sostenibile in gara per 50-60 minuti; corrisponde al "T pace" di Daniels e approssima LT2/MLSS) |
| **VDOT** | Indice di prestazione di Daniels, ricavato da una gara o da un test massimale |
| **VAM / vVO2max** | Velocità aerobica massima (velocità minima a cui si raggiunge il VO2max; sostenibile per circa 6-8 minuti) |
| **CS / D′** | Velocità critica / riserva di distanza sopra la CS |
| **FCmax, FCrip, FCR** | FC massima, FC a riposo, FC di riserva (FCmax − FCrip) |
| **LTHR** | FC media alla soglia (dal test di 30', §4) |
| **RPE** | Sforzo percepito, scala CR-10 (0-10) |
| **MP, HMP, 10KP, 5KP** | Ritmo maratona, mezza maratona, 10 km, 5 km |
| **Z1-Z7** | Zone di intensità (§3.2) |
| **L0-L5** | Livelli dell'atleta (§2.4) |

**Regola critica sulle percentuali.** Tutte le intensità in percentuale si riferiscono alla **velocità**, non al passo, salvo dove è scritto "% del passo".
- Conversione: `passo_target = passo_riferimento × 100 / %velocità`
- Esempio: il 90% della velocità di un passo di 5:00/km dà 300 s / 0,90 = 333 s = **5:33/km** (e non 5:30).
- Esempio: il 105% della velocità di 5:00/km dà 300 / 1,05 = 286 s = **4:46/km**.

---

## 1. PRINCIPI FONDAMENTALI DELL'ALLENAMENTO

| # | Principio | Cosa significa | Implicazione per il piano |
|---|---|---|---|
| 1 | **Sovraccarico progressivo** | L'organismo si adatta solo a stimoli leggermente superiori a quelli abituali | Aumenti graduali di volume, poi di intensità (§6) |
| 2 | **Specificità** | Ci si adatta a ciò che si allena: ritmo, durata, terreno | Avvicinandosi alla gara, aumentano le sedute al ritmo gara e sul terreno della gara |
| 3 | **Individualizzazione** | La stessa seduta produce risposte diverse in atleti diversi | Ritmi da test personali; progressione legata alla storia individuale |
| 4 | **Recupero e adattamento** | L'adattamento avviene nel recupero, non durante lo sforzo | Giorni facili veri, settimane di scarico, sonno |
| 5 | **Alternanza duro/facile** (Bowerman) | Dopo un giorno impegnativo servono 1-2 giorni facili | Mai due sedute di qualità consecutive (salvo modelli avanzati specifici) |
| 6 | **Reversibilità** | Senza stimolo le capacità decadono (il VO2max cala in modo misurabile già dopo 2-4 settimane di stop) | Regole di rientro dopo una pausa (§6.7) |
| 7 | **Continuità più che intensità** | Settimane costanti battono settimane eroiche alternate a stop | Il piano deve essere sostenibile nella vita reale dell'atleta |
| 8 | **Variazione** | Stimoli sempre identici portano a stallo e monotonia | Variare il tipo di seduta, i terreni e la struttura delle ripetute |
| 9 | **Dose minima efficace** | Ottenere l'adattamento con il carico più basso possibile | Partire dal minimo che produce progresso, non dal massimo tollerabile |
| 10 | **Gerarchia dei bisogni** (Seiler) | Contano, in ordine: 1) volume e frequenza totali; 2) distribuzione dell'intensità; 3) dettagli delle sedute e periodizzazione fine | Prima si costruisce la costanza del volume, poi si cura l'intensità |
| 11 | **Motore e telaio** | Il sistema cardiovascolare si adatta in settimane; tendini, ossa e cartilagini in mesi | La progressione del volume è limitata dai tessuti, non dal fiato (§2.3) |
| 12 | **Sviluppo a lungo termine** | Il VO2max si stabilizza in 1-3 anni di allenamento; economia di corsa e % di VO2max alla soglia continuano a migliorare per anni | Negli atleti esperti i guadagni arrivano da volume, soglia ed economia |

---

## 2. VALUTAZIONE DELL'ATLETA: COME DIMENSIONARE LIVELLO E CAPACITÀ

### 2.1 Screening di sicurezza (da fare prima di tutto)

**Questionario di base (sul modello del PAR-Q+).** Se una risposta è "sì", consiglia una valutazione medica prima di programmi strutturati o di qualsiasi lavoro intenso:
- Un medico ha mai detto che hai un problema cardiaco o la pressione alta?
- Provi dolore al petto a riposo, nelle attività quotidiane o durante l'esercizio?
- Hai perso l'equilibrio per vertigini o perso conoscenza negli ultimi 12 mesi?
- Hai una malattia cronica diagnosticata (cardiaca, polmonare, metabolica, renale, diabete)?
- Assumi farmaci per malattie croniche, in particolare beta-bloccanti, antiaritmici o insulina?
- Hai un problema osseo, articolare o muscolare che potrebbe peggiorare con l'attività?
- Sei in gravidanza o hai partorito negli ultimi 12 mesi?

**Segnali d'allarme che fermano la pianificazione (rimanda al medico):** dolore toracico da sforzo, svenimenti, palpitazioni anomale, mancanza di fiato sproporzionata, familiarità per morte cardiaca improvvisa prima dei 50 anni, febbre in corso, dolore osseo localizzato (sospetta frattura da stress), assenza del ciclo mestruale da 3 o più mesi senza gravidanza (possibile RED-S).

**Contesto italiano.** Per le gare competitive serve il **certificato medico di idoneità agonistica** (atletica leggera). Per l'attività non agonistica e per le manifestazioni ludico-motorie i requisiti cambiano secondo l'evento: invita sempre l'atleta a verificarli.

**Farmaci che alterano la FC** (ad esempio i beta-bloccanti): le zone cardiache non sono affidabili, quindi usa passo e RPE.

**Privacy.** I dati sanitari sono "categorie particolari" ai sensi dell'art. 9 del GDPR: raccogli solo quelli necessari e con consenso esplicito.

### 2.2 Dati da raccogliere in fase di onboarding

| Area | Dato | Perché serve | Default prudente se manca |
|---|---|---|---|
| Anagrafica | Età, sesso, altezza, peso | Formule FC, age grading, rischio | — |
| Storia di corsa | Anni di corsa continuativa | Capacità dei tessuti, livello | < 1 anno |
| | Km (o minuti) settimanali medi delle **ultime 4 settimane** | Punto di partenza del volume | Il valore più basso dichiarato |
| | Uscite a settimana nelle ultime 4-8 settimane | Frequenza di partenza | 3 |
| | Lungo più lungo negli **ultimi 30 giorni** | Limite di progressione del lungo | 60% della media settimanale |
| | Costanza: settimane con almeno 2 uscite sulle ultime 12 | Affidabilità del volume | 50% |
| | Volume massimo mai sostenuto per almeno 4 settimane | Tetto storico | — |
| Prestazione | Gare o test recenti (distanza, tempo, data, percorso, meteo) | Stima del VDOT e dei ritmi | Test in settimana 1-2 |
| Fisiologia | FC a riposo, FCmax misurata, LTHR, HRV | Zone cardiache | Formule (§3.6), da verificare |
| Dispositivi | Orologio GPS, fascia cardio, sensore ottico, potenza | Metriche usabili | Solo passo/RPE |
| Obiettivo | Gara (distanza, data, dislivello), tempo obiettivo, priorità | Struttura del piano | "Terminare in salute" |
| Disponibilità | Giorni/settimana, minuti per seduta, giorno del lungo, doppie possibili | Microciclo | 3 giorni × 45' |
| Salute | Infortuni ultimi 12-24 mesi (tipo, sede, recidive), dolori attuali | Rischio, progressione | Profilo "a rischio" |
| | Sonno (ore), stress lavoro/vita (1-5), lavoro in piedi o fisico | Recupero | Moderato |
| | Ciclo mestruale, gravidanza o post-parto (opzionale, con consenso) | Sicurezza, RED-S | — |
| Ambiente | Clima, altitudine, accesso a pista, salite, sterrato, tapis roulant | Scelta delle sedute | Strada pianeggiante |
| Altro sport | Ciclismo, nuoto, sport di squadra, palestra (anni e ore) | Motore vs telaio | — |
| Forza | Allenamento di forza attuale (sì/no, frequenza) | Prevenzione | No |
| Preferenze | Sedute gradite e sgradite, corsa in gruppo, orari | Aderenza | — |

### 2.3 Le cinque dimensioni dell'atleta
Il livello **non è un numero unico**: va valutato su cinque assi indipendenti, ognuno dei quali governa una parte diversa del piano.

| Dimensione | Cosa misura | Indicatori | Cosa determina nel piano |
|---|---|---|---|
| **A. Motore** (prestazione) | Capacità aerobica e velocità | VDOT, CS, VO2max, tempi gara, age grading | **I ritmi** delle sedute |
| **B. Telaio** (capacità di carico) | Tolleranza dei tessuti all'impatto | Anni di corsa, volume medio delle ultime 4-8 settimane, lungo recente, costanza, infortuni | **Volume, lungo, ritmo di progressione** |
| **C. Esperienza** (competenza) | Capacità di gestire ritmi, sensazioni e sedute complesse | Piani già seguiti, gare fatte, uso di FC e passo | **Complessità delle sedute** (numero di variabili, ripetute miste) |
| **D. Disponibilità** (contesto) | Tempo ed energie disponibili | Giorni, minuti, sonno, stress, lavoro, famiglia | **Frequenza e durata** delle sedute |
| **E. Rischio** (salute) | Probabilità di infortunio o di problemi | Infortunio negli ultimi 12 mesi (il più forte predittore), età, IMC, RED-S, malattie, farmaci | **Prudenza:** cicli di scarico, tetti, cross-training |

**Discrepanze tipiche da gestire:**
- **Motore > telaio** (es. ciclista o nuotatore allenato che inizia a correre, ex atleta che rientra): ritmi dai test, ma **volume e progressione da principiante**. Più cross-training, progressione 2:1, lungo limitato.
- **Telaio > motore** (es. corridore costante ma lento, grandi volumi a bassa intensità): tollera bene il volume, ha margine per **più qualità** (soglia, ripetute), progressione dei ritmi più rapida.
- **Esperienza bassa con motore alto** (atleta talentuoso ma nuovo alla corsa): sedute semplici (es. "6×3' veloce/2' lento") prima di strutture complesse.

### 2.4 Livelli L0-L5 (tabella di classificazione)
I valori sono indicativi **(euristica)**. Per donne e master usa l'**age grading** (percentuale rispetto al record di età e sesso, tabelle WMA/WAVA), che rende confrontabili prestazioni di età e sesso diversi.

| Livello | Profilo | Anni di corsa | Volume attuale | Uscite/sett | Lungo recente | Prestazione indicativa | Age grading | Sedute di qualità/sett |
|---|---|---|---|---|---|---|---|---|
| **L0 – Avviamento** | Sedentario o non corre 20' continui | 0 | 0-8 km o < 60'/sett | 0-3 | < 20' continui | — | — | 0 (solo corsa-cammino) |
| **L1 – Principiante** | Corre in modo continuo da poco | < 1 | 8-20 km | 2-3 | 5-8 km / 30-50' | 5K > 30' (VDOT < 32) | < 45% | 0-1 (allunghi, fartlek leggero) |
| **L2 – Intermedio base** | Amatore costante | 1-2 | 20-35 km | 3-4 | 10-14 km | 10K 50-62' (VDOT 32-40) | 45-55% | 1 |
| **L3 – Intermedio evoluto** | Amatore strutturato | 2-4 | 35-55 km | 4-5 | 15-22 km | 10K 43-50' (VDOT 40-47) | 55-63% | 2 |
| **L4 – Avanzato** | Amatore evoluto / agonista | 3+ | 55-90 km | 5-7 | 22-32 km | 10K 36-43' (VDOT 47-56) | 63-72% | 2-3 |
| **L5 – Agonista / élite** | Agonista regionale-nazionale o élite | 5+ | 90-180+ km | 6-13 (doppie) | 28-40 km | 10K < 36' (VDOT > 56) | > 72% | 3 (+ doppie soglia) |

**Indicatori di costanza:**
- Settimane con almeno 2 uscite sulle ultime 12: ≥ 10 = alta; 6-9 = media; ≤ 5 = bassa (scala di un livello sul telaio).
- Volume delle ultime 4 settimane molto inferiore al proprio storico (> 30% in meno): considera un "livello di rientro" e usa §6.7.

### 2.5 Procedura di classificazione (per il modello)
1. **Livello di prestazione L_perf:** dal VDOT o dall'age grading (prendi il valore più basso tra i due se discordano).
2. **Livello di capacità L_cap:** dal volume medio delle ultime 4 settimane, poi correggi:
   - −1 se gli anni di corsa sono < 1 o la costanza è bassa;
   - −1 se c'è stato un infortunio da sovraccarico negli ultimi 12 mesi;
   - −1 se l'IMC è ≥ 30 (solo L0-L2).
   - L_cap non scende sotto L0.
3. **Livello di esperienza L_exp:** dal numero di piani strutturati e gare completate.
4. **Assegnazione:**
   - **Volume, lungo e progressione** si basano su **L_cap**.
   - **Ritmi** dal **VDOT** (mai dalla stima del livello).
   - **Complessità delle sedute** = min(L_exp, L_cap + 1).
   - **Etichetta mostrata all'utente** = min(L_perf, L_cap).
5. **Profilo di rischio (E):** "basso", "medio" o "alto". Con rischio alto si applicano cicli 2:1, progressione del volume ≤ 5-7% a settimana, nessuna seduta di VO2max nelle prime 4 settimane e cross-training per il 10-20% del carico.

### 2.6 Fattori modulanti

| Fattore | Effetto | Adattamento consigliato |
|---|---|---|
| **Età ≥ 40-50 (master)** | Recupero più lento, VO2max in calo (circa −5-10% per decennio, meno se allenati), minore elasticità dei tendini | Cicli 2:1 o 3:1 con scarico più profondo; 48-72 h tra sedute dure; forza 2 volte a settimana; mantenere un po' di velocità (allunghi, salite brevi) |
| **Età ≥ 65** | Rischio cardiovascolare e osteoarticolare maggiore | Screening medico; corsa-cammino; volumi bassi; equilibrio e forza |
| **Giovani < 18** | Crescita, cartilagini di accrescimento | Multilateralità, volumi contenuti, niente maratona; rispettare i limiti di distanza per categoria previsti dalla federazione (in Italia, il regolamento FIDAL vigente) |
| **Sesso femminile** | Rischio di RED-S e di fratture da stress se l'apporto energetico è basso | Monitorare il ciclo (opzionale); amenorrea = invio al medico |
| **Peso / IMC ≥ 30** | Carichi articolari maggiori | Partire da camminata o corsa-cammino, superfici morbide, cross-training, progressione lenta |
| **Infortunio negli ultimi 12 mesi** | È il fattore di rischio più forte per un nuovo infortunio | Progressione −30-50%, cicli 2:1, esercizi di rinforzo specifici, niente picchi |
| **Provenienza da sport aerobici** | Motore alto, telaio da corsa basso | Ritmi da test; volume da principiante; progressione 2:1 |
| **Ex corridore che rientra** | Il motore torna in fretta, i tessuti più lentamente | Rientro secondo §6.7; il volume torna più velocemente di un vero principiante, ma con prudenza |
| **Lavoro fisico o in piedi** | Fatica di base più alta | −10-20% di volume; più recupero |
| **Sonno < 7 h, stress alto** | Adattamento ridotto, rischio maggiore | Ridurre la qualità, non solo il volume; meno sedute dure |
| **Beta-bloccanti e altri farmaci** | FC non affidabile | Passo e RPE |
| **Gravidanza / post-parto** | Esigenze specifiche | §9.12 |

### 2.7 Stima della forma attuale (VDOT e ritmi)

**Fonti, in ordine di affidabilità:**
1. **Gara ufficiale** delle ultime 6-8 settimane, tra 5 km e mezza maratona, su percorso piatto e con meteo normale.
2. **Test strutturato** (time trial, test di 30', velocità critica) delle ultime 4 settimane (§4).
3. **Gara di 2-6 mesi fa.** Se nel frattempo l'allenamento è calato, sottrai circa 0,5-1 punto di VDOT per ogni mese di allenamento ridotto **(euristica)** oppure applica la tabella di rientro (§6.7).
4. **Stima del VO2max dello smartwatch:** errore tipico del 5-10% o più. Usala come stima provvisoria.
5. **Autovalutazione** ("in quanto correresti 5 km oggi?") o talk test: molto provvisoria. Imposta le prime 2-3 settimane solo su RPE e programma un test.

**Correzioni del risultato:**
- Caldo: usa la tabella del §9.1 al contrario (il tempo "vero" in condizioni ideali è più veloce).
- Dislivello: usa il passo corretto per la pendenza (GAP, §9.4).
- Le gare trail non sono valide per il VDOT; le gare su pista o strada certificata sono le migliori.

**Più gare disponibili:** usa la migliore delle ultime 8 settimane. Per obiettivi lunghi, però, dai più peso alle gare lunghe.
- Se il VDOT ricavato dai 5 km supera di oltre 3 punti quello della mezza, l'atleta è di **profilo veloce** con resistenza da costruire: per la maratona usa il VDOT più basso.

**Maratona e volume.** Le previsioni di maratona da gare brevi (Riegel, VDOT) sono **ottimistiche per chi corre poco**. Applica una correzione **(euristica, coerente con Vickers & Vertosick 2016)**:

| Volume settimanale medio | Correzione al tempo di maratona previsto |
|---|---|
| < 40 km | +5-8% |
| 40-60 km | +2-5% |
| 60-80 km | +0-2% |
| > 80 km | previsione affidabile |

### 2.8 Fattibilità dell'obiettivo
Miglioramento realistico per un ciclo di 12-16 settimane ben eseguito **(euristica)**:

| Livello | Guadagno di VDOT tipico | Miglioramento tipico del tempo gara |
|---|---|---|
| L0-L1 | +3-6 punti (anche di più nel primo anno) | 5-15% |
| L2 | +2-4 | 3-8% |
| L3 | +1-3 | 2-5% |
| L4 | +0,5-2 | 1-3% |
| L5 | +0-1 | 0,5-2% |

**Procedura:**
1. Calcola il VDOT richiesto dal tempo obiettivo (§15).
2. Calcola il divario: `Δ = VDOT_obiettivo − VDOT_attuale`.
3. Classifica l'obiettivo:
   - Δ entro il range tipico del livello → **realistico**;
   - Δ fino a 1,5 volte il range → **ambizioso** (avvisa l'atleta e pianifica una verifica a metà ciclo);
   - Δ oltre 1,5 volte il range → **irrealistico**: proponi un obiettivo intermedio o una data più lontana.
4. Controlla i **prerequisiti di distanza** (§7.3): se non sono soddisfatti, proponi prima un blocco di costruzione della base.

---

## 3. ZONE DI INTENSITÀ, RITMI E RIFERIMENTI FISIOLOGICI

### 3.1 Ancore fisiologiche

| Ancora | Definizione | Valori tipici | Durata sostenibile in gara |
|---|---|---|---|
| **LT1 / VT1** (soglia aerobica) | Primo aumento del lattato (circa +0,5-1 mmol/L sul basale, spesso 1,5-2 mmol/L); prima soglia ventilatoria | 70-80% FCmax; circa 80-85% di vS | Molte ore |
| **LT2 / VT2 / MLSS** (soglia anaerobica) | Massimo stato stazionario del lattato; seconda soglia ventilatoria | Lattato 2,5-5 mmol/L (il valore "4 mmol/L" è solo una media); 85-92% FCmax | 50-60' (atleti allenati) |
| **CS** (velocità critica) | Asintoto della relazione distanza-tempo; confine tra dominio "pesante" e "severo" | Circa 102-106% di vS **(euristica)** | 30-40' |
| **vVO2max / VAM** | Velocità minima a cui si raggiunge il VO2max | Circa 110-112% di vS | 6-8' |
| **VO2max** | Massimo consumo di ossigeno | Sedentari 30-40; amatori 45-60; élite 70-85 ml/kg/min | — |
| **Economia di corsa** | Costo di O2 a una data velocità | 170-220 ml/kg/km (meno è meglio) | — |

### 3.2 Modello di riferimento a 7 zone
Il modello è ancorato alla **velocità di soglia (vS)**. Le zone sono continue: i confini sono indicativi.

| Zona | Nome (IT / EN) | % vS (velocità) | % del passo di soglia | % VAM | % FCmax | % LTHR | % CP (potenza) | RPE (CR-10) | Talk test | Lattato indicativo (mmol/L) | Durata tipica | Scopo principale |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Z1** | Rigenerazione / *Recovery* | < 75 | > 133 | < 67 | < 72 | < 80 | < 65 | 1-2 | Conversazione piena | < 1,5 | 20-45' | Recupero attivo, volume a basso costo |
| **Z2** | Fondo lento, aerobico estensivo / *Easy* | 75-85 | 118-133 | 67-77 | 72-80 | 80-89 | 65-80 | 2-3 | Frasi complete | < 2 (≤ LT1) | 30'-3 h | Base aerobica, capillari, mitocondri, resistenza dei tessuti |
| **Z3** | Medio, aerobico intensivo / *Steady, Marathon* | 85-95 | 105-118 | 77-86 | 80-87 | 89-95 | 80-90 | 4-5 | Frasi brevi | 2-3 | 30'-3 h | Resistenza specifica, ritmo maratona, economia del carburante |
| **Z4** | Soglia / *Threshold* (sotto-soglia 92-97%) | 95-102 | 98-105 | 86-92 | 87-92 | 95-101 | 90-102 | 6-7 | Poche parole | 3-4 (2-3 la sotto-soglia) | Sedute da 20-60' di lavoro | Alzare la soglia, resistenza alla fatica |
| **Z5** | VO2max / *Interval* | 103-112 | 89-97 | 92-101 | 92-100* | > 101* | 102-115 | 8-9 | Non si parla | > 5 | Ripetute da 2-6' | Potenza aerobica massima |
| **Z6** | Anaerobico, ripetute veloci / *Repetition* | 112-125 | 80-89 | 101-113 | n.a. | n.a. | 115-130 | 9 | — | > 8 | Ripetute da 30"-2' | Velocità, economia, meccanica, tolleranza al lattato |
| **Z7** | Sprint, neuromuscolare / *Sprint* | > 125 | < 80 | > 113 | n.a. | n.a. | > 130 | 10 (breve) | — | Alattacido | 8-20" | Reclutamento, potenza, tecnica, tendini |

\* Nelle ripetute brevi la FC non fa in tempo a salire: in Z5-Z7 si prescrive per **passo o potenza**, non per FC.

**Esempio pratico** con passo di soglia 5:00/km (300 s/km):

| Zona | Passo |
|---|---|
| Z1 | più lento di 6:40 |
| Z2 | 5:53-6:40 |
| Z3 | 5:16-5:53 |
| Z4 | 4:54-5:16 |
| Z5 | 4:28-4:51 |
| Z6 | 4:00-4:28 |
| Z7 | più veloce di 4:00 |

### 3.3 Corrispondenze con gli altri sistemi

| Modello a 7 zone | Daniels | Modello a 3 zone (Seiler) | Terminologia italiana | Pfitzinger | Ritmi gara (amatori) |
|---|---|---|---|---|---|
| Z1 | Recovery (E basso) | Zona 1 (< LT1) | Rigenerativo | Recovery | — |
| Z2 | **E** (Easy/Long), 75-83% vS | Zona 1 | Lento, fondo lento, lungo lento | General aerobic, Long | — |
| Z3 | **M** (Marathon), 93-96% vS | Zona 1-2 (MP spesso sopra LT1) | Medio, fondo medio, ritmo maratona | Medium-long, MP | MP |
| Z4 | **T** (Threshold), 100% vS | Zona 2 (LT1-LT2) | Corto veloce, soglia, ripetute lunghe | Lactate threshold | HMP (96-100%), 10KP (100-105%) |
| Z5 | **I** (Interval), ~108-109% vS | Zona 3 (> LT2) | Ripetute medie, VO2max | VO2max | 5KP (104-109%), 3KP |
| Z6 | **R** (Repetition), 112-121% vS | Zona 3 | Ripetute brevi, velocità | Speed | Ritmo 1500 m - miglio |
| Z7 | — | Zona 3 | Sprint, allunghi massimali, salite brevi | Strides | — |

**Ritmi di gara come % di vS** (dalle tabelle di Daniels, variano poco con il livello):

| Ritmo | % vS |
|---|---|
| Maratona | 93-96% |
| Mezza maratona | 96-100% |
| 10 km | 100-105% |
| 5 km | 104-109% |
| 3000 m | circa 108-112% |
| 1500 m - miglio | 112-121% |

### 3.4 Tabella VDOT: tempi equivalenti e ritmi di allenamento
Calcolata con le equazioni di Daniels & Gilbert (§15).
- E = fascia centrale del passo Easy (62-70% del VO2max);
- T = 88% del VO2max;
- I = 97,5% del VO2max;
- R = passo I meno 6" ogni 400 m.

Tutti i passi sono espressi in min/km.

| VDOT | 1500 m | 3 km | 5 km | 10 km | Mezza | Maratona | E | M | T | I | R |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 30 | 8:30 | 17:56 | 30:41 | 1:03:49 | 2:21:17 | 4:49:49 | 7:39-8:23 | 6:52 | 6:24 | 5:54 | 5:39 |
| 35 | 7:25 | 15:44 | 26:59 | 56:02 | 2:04:13 | 4:16:06 | 6:47-7:28 | 6:04 | 5:40 | 5:13 | 4:58 |
| 40 | 6:35 | 14:02 | 24:06 | 50:01 | 1:50:54 | 3:49:37 | 6:07-6:44 | 5:27 | 5:06 | 4:41 | 4:26 |
| 45 | 5:56 | 12:40 | 21:49 | 45:13 | 1:40:14 | 3:28:16 | 5:34-6:08 | 4:56 | 4:38 | 4:16 | 4:01 |
| 50 | 5:24 | 11:33 | 19:56 | 41:20 | 1:31:31 | 3:10:40 | 5:07-5:38 | 4:31 | 4:15 | 3:55 | 3:40 |
| 55 | 4:57 | 10:37 | 18:22 | 38:06 | 1:24:16 | 2:55:55 | 4:44-5:13 | 4:10 | 3:56 | 3:37 | 3:22 |
| 60 | 4:35 | 9:50 | 17:03 | 35:22 | 1:18:09 | 2:43:22 | 4:25-4:52 | 3:52 | 3:40 | 3:23 | 3:08 |
| 65 | 4:16 | 9:09 | 15:55 | 33:02 | 1:12:54 | 2:32:35 | 4:08-4:34 | 3:37 | 3:26 | 3:10 | 2:55 |
| 70 | 4:00 | 8:35 | 14:56 | 31:01 | 1:08:23 | 2:23:13 | 3:54-4:18 | 3:24 | 3:14 | 2:59 | 2:44 |
| 75 | 3:46 | 8:04 | 14:04 | 29:15 | 1:04:26 | 2:14:59 | 3:41-4:04 | 3:12 | 3:04 | 2:49 | 2:34 |

Per i valori intermedi usa le formule del §15 invece di interpolare.

**Durata delle prestazioni su cui le formule sono affidabili:** da circa 3,5 minuti a circa 4 ore. Oltre (ultra, trail) le previsioni non valgono.

### 3.5 Frequenza cardiaca

**Stima della FCmax** (errore tipico di ±10-12 bpm: **misurarla quando possibile**, §4):

| Formula | Espressione |
|---|---|
| Tanaka (2001) | 208 − 0,7 × età |
| Nes (2013) | 211 − 0,64 × età |
| Gulati (2010, donne) | 206 − 0,88 × età |
| Fox ("220 − età") | 220 − età (la meno precisa) |

**Karvonen (FC di riserva):**
`FC_target = FCrip + %intensità × (FCmax − FCrip)`
- FCrip = minima del mattino, a letto, media di 3-5 giorni.

**Zone su LTHR** (dal test di 30', §4): sono le più affidabili tra quelle basate sulla FC, perché ancorate alla soglia individuale.

**Limiti della FC:**
- **Deriva cardiaca:** +5-15 bpm in 60-90' a passo costante, di più col caldo o in disidratazione.
- **Ritardo di risposta:** la FC impiega 1-3' a stabilizzarsi. Non usarla per ripetute più brevi di 3 minuti.
- **Fattori che alzano la FC:** caldo, altitudine, caffeina, stress, malattia in incubazione.
- **Fattori che la abbassano:** beta-bloccanti, fatica accumulata (overreaching), talvolta il freddo.
- **Sensori ottici da polso:** poco affidabili nelle ripetute e ad alta intensità. La fascia toracica è preferibile.

**Regola d'uso:**
- FC come guida principale in **Z1-Z3** (soprattutto per evitare di correre troppo forte nei giorni facili);
- passo come guida principale in **Z4-Z7**;
- RPE sempre come controllo incrociato.

### 3.6 Potenza di corsa
- Riferimento: **CP** (potenza critica), stimata con test di 3' e 9' (o simili) oppure dal dispositivo.
- Zone in % CP (sistema in stile Stryd, valori indicativi):

| Tipo di lavoro | % CP |
|---|---|
| Easy | 65-80% |
| Moderate | 80-90% |
| Threshold | 90-100% (o 95-105% secondo la fonte) |
| Interval | 100-115% |
| Repetition | 115-130% |

- **Vantaggi:** risposta immediata (niente ritardo come la FC); utile in salita e su terreni variabili.
- **Limiti:** valori non confrontabili tra marche diverse; vento e superficie incidono; la potenza non misura il costo dei tessuti.

### 3.7 Sforzo percepito (RPE, scala CR-10 di Borg)

| RPE | Descrizione | Zona |
|---|---|---|
| 0-1 | Riposo, molto molto facile | — |
| 2 | Facile, potrei andare avanti per ore | Z1 |
| 3 | Comodo, conversazione piena | Z2 |
| 4 | Moderato, respiro più profondo | Z2-Z3 |
| 5 | Un po' impegnativo, frasi brevi | Z3 |
| 6 | Impegnativo ma controllato | Z4 basso |
| 7 | Duro, poche parole | Z4 |
| 8 | Molto duro | Z5 |
| 9 | Quasi massimale | Z5-Z6 |
| 10 | Massimale | Z6-Z7 |

**Carico della seduta (sRPE, Foster):** `carico = RPE della seduta (chiesto circa 30' dopo la fine) × durata in minuti` (unità arbitrarie).

---

## 4. TEST E VALUTAZIONI

### 4.0 Regole generali per tutti i test
- **Condizioni standard:** riposati (niente sedute dure nelle 48 h precedenti), alimentati normalmente, senza malattie in corso. Percorso piatto o pista; temperatura ideale ≤ 18-20 °C; poco vento.
- **Riscaldamento standard:** 15' in Z1-Z2, 5' di andature, 4-6 allunghi da 15-20", 2-3' di recupero.
- **Ripetibilità:** stesso orario, stesso percorso e stesse scarpe; registra meteo e sensazioni.
- **Frequenza:** ogni 4-8 settimane. Mai durante il taper; mai in settimana di carico massimo.
- **Sicurezza:** i test massimali sono solo per atleti che hanno superato lo screening (§2.1). Per L0-L1 preferisci i test submassimali.

### 4.1 Test di prestazione sul campo

**A1. Time trial o gara sui 5 km** (per L1 anche sui 3 km)
- *Scopo:* VDOT, ritmi di allenamento, previsioni di gara.
- *Protocollo:* sforzo massimale con andatura il più possibile regolare (la prima metà non più veloce di 2-3" al km rispetto alla seconda).
- *Calcolo:* VDOT dalla formula (§15), poi ritmi dalla tabella del §3.4.
- *Livelli:* L1-L5. *Frequenza:* ogni 6-8 settimane; parkrun e gare locali vanno benissimo.

**A2. Test di Cooper (12 minuti)**
- *Protocollo:* massima distanza percorribile in 12' su pista.
- *Calcolo:* `VO2max ≈ (distanza_m − 504,9) / 44,73`. Il VDOT si ricava dalla formula con t = 12 min.
- *Riferimenti:* 2400 m ≈ VO2max 42; 2800 m ≈ 51; 3200 m ≈ 60.
- *Livelli:* L1-L5.

**A3. Test di 30 minuti (Friel)**
- *Scopo:* LTHR e velocità di soglia.
- *Protocollo:* 30' da soli al massimo sforzo sostenibile e regolare. Premi il "lap" al minuto 10.
- *Calcolo:*
  - LTHR = FC media degli ultimi 20';
  - vS ≈ 96-98% della velocità media del test (per allinearla al "T" di Daniels, che corrisponde a circa 60' di gara);
  - in alternativa, VDOT dalla formula con distanza e t = 30.
- *Livelli:* L2-L5.

**A4. Test di velocità critica (CS)**
- *Protocollo:* due o tre prove massimali tra 2 e 15 minuti, ad esempio 3' e 12', oppure 1200 m e 3600 m. Vanno fatte in giorni diversi, oppure nella stessa seduta con almeno 30' di recupero.
- *Calcolo:*
  - `CS = (D2 − D1) / (T2 − T1)`
  - `D′ = D1 − CS × T1`
  - Valori tipici di D′: 100-300 m.
- *Uso:*
  - CS ≈ 102-106% di vS;
  - tempo limite sopra la CS: `t_lim = D′ / (v − CS)`;
  - ripetute di VO2max progettate per consumare circa il 60-80% di D′ per ripetuta.
- *Livelli:* L3-L5.

**A5. Test della VAM (velocità aerobica massima)**, molto diffusi nella scuola italiana e francese:
- **Test di 6 minuti:** massima distanza in 6'. `VAM (km/h) ≈ distanza_m / 100`.
- **Test di 5 minuti (Berthon):** `VAM ≈ distanza_m / 83,3`.
- **Léger-Boucher (UMTT):** si parte a 8 km/h e si aumenta di 1 km/h ogni 2', con riferimenti ogni 50 m su pista. La VAM è l'ultima velocità completata.
- **VAMEVAL (Cazorla-Léger):** si parte a 8,5 km/h e si aumenta di 0,5 km/h ogni minuto, con riferimenti ogni 20 m.
- **Test 45/15 (Gacon):** intermittente, 45" di corsa e 15" di pausa, con +0,5 km/h a ogni stadio. Sovrastima un po' la VAM continua.
- *Stima:* `VO2max ≈ 3,5 × VAM (km/h)`.
- *Uso:* prescrizione in % VAM:

| Tipo di lavoro | % VAM |
|---|---|
| Z2 | 67-77% |
| Maratona | circa 85% |
| Soglia | 86-92% |
| Ripetute di VO2max | 95-105% |
| 30/30 di Billat | 100-105% |

**A6. Test del miglio o dei 1600 m:** per giovani e L1. VDOT dalla formula.

**A7. Test di Conconi (1982)** — *storico, da usare con cautela*
- *Protocollo:* in pista, aumento della velocità di circa 0,5 km/h ogni 200 m fino all'esaurimento, registrando la FC.
- *Interpretazione:* il punto di deflessione della curva FC-velocità sarebbe la soglia anaerobica.
- *Limiti:* la deflessione non compare in tutti gli atleti e la validità è discussa. Preferisci test di 30', CS o lattato.

### 4.2 Test fisiologici (laboratorio o campo con strumenti)

**B1. Test cardiopolmonare (CPET) su tapis roulant**
- *Misura:* VO2max, VT1, VT2, FC alle soglie, economia di corsa e substrati.
- *Protocollo tipico:* rampa o gradini di 1' (+0,5-1 km/h), pendenza 1%.
- È il riferimento più completo: con un CPET disponibile, zone e ritmi si ancorano a VT1 e VT2.

**B2. Test incrementale del lattato**
- *Protocollo:* 5-7 gradini da 4-5' (o 1000-1600 m) con +0,5-1 km/h, 30-60" di pausa per il prelievo capillare.
- *Soglie:*
  - LT1 = primo aumento stabile (≥ 0,3-0,5 mmol/L sul basale);
  - LT2 = metodo Dmax modificato, oppure basale + 1,5 mmol/L, oppure 4 mmol/L (OBLA, il metodo più grossolano).
- *Uso:* controllo dell'intensità per il metodo norvegese (§8.10) e per atleti L4-L5 con lattatometro.

**B3. Economia di corsa:** VO2 a velocità submassimali fisse (es. 12, 14, 16 km/h). È un dato di confronto nel tempo per lo stesso atleta.

### 4.3 Test cardiaci e di prontezza

**C1. FCmax sul campo** (solo atleti sani, screenati, L2+)
- *Protocollo:* riscaldamento di 15'; poi 3' forti, 2' di recupero, 3' forti in salita con gli ultimi 30-60" al massimo. Si registra il picco.
- *Alternativa:* picco di FC nello sprint finale di una gara di 5 km, più 2-5 bpm.

**C2. FC a riposo e HRV (variabilità della frequenza cardiaca)**
- *Protocollo:* ogni mattina appena svegli, nella stessa posizione (supina o seduta), 1-5'. Meglio la fascia toracica o un'app validata.
- *Metrica:* rMSSD, meglio in forma logaritmica (lnRMSSD), con media mobile di 7 giorni.
- *Uso:* §10.4.

**C3. Test ortostatico:** 2-5' supini, poi in piedi per 2'. Un aumento della FC in piedi superiore di 10-15 bpm al proprio basale suggerisce fatica o recupero incompleto.

**C4. Test MAF (Maffetone)**
- *Protocollo:* ogni mese, 5-8 km in pista (o 3 × 1600 m) alla FC MAF (§8.11); si registra il passo per ogni km.
- *Interpretazione:* un passo più veloce alla stessa FC indica un miglioramento aerobico.

**C5. Disaccoppiamento aerobico (Pa:HR)**
- *Protocollo:* 60-90' in Z2 a passo costante su terreno piatto.
- *Calcolo:* `EF = velocità / FC` nella prima e nella seconda metà; `disaccoppiamento % = (EF1 − EF2) / EF1 × 100`.
- *Interpretazione:*

| Disaccoppiamento | Significato |
|---|---|
| < 5% | Base aerobica adeguata per quella durata |
| 5-10% | Base da consolidare |
| > 10% | Resistenza insufficiente |

**C6. Talk test**
- Se riesci a parlare con frasi complete sei sotto LT1.
- Se parli solo a fatica sei vicino a LT2.
- Funziona per tutti e senza strumenti.

### 4.4 Test per principianti e per la salute

**D1. Test del cammino di Rockport (1 miglio = 1609 m)**, per L0, sedentari e persone in sovrappeso:
- `VO2max = 132,853 − 0,0769 × peso_lb − 0,3877 × età + 6,315 × sesso (M = 1, F = 0) − 3,2649 × tempo_min − 0,1565 × FC_finale`
- Il peso è in libbre: 1 kg = 2,2046 lb.

**D2. Test dei "minuti di corsa continua"** a ritmo di conversazione. Il risultato determina il punto d'ingresso nella progressione corsa-cammino (§6.8):

| Minuti continui | Punto di partenza |
|---|---|
| 0 | Settimana 1 della progressione |
| < 5 | Settimana 2-3 |
| 5-15 | Settimana 4-6 |
| 15-30 | Settimana 7-9 |
| > 30 | L1 |

### 4.5 Test funzionali e di forza (prevenzione e rientro)

| Test | Protocollo | Obiettivo minimo per un corridore **(euristica)** |
|---|---|---|
| Calf raise su una gamba | Sollevamenti completi al ritmo di un metronomo, fino a esaurimento | ≥ 25 ripetizioni per gamba; asimmetria < 10-15% |
| Ponte glutei su una gamba | Ripetizioni con il bacino stabile | ≥ 20 per gamba |
| Plank laterale | Tenuta | ≥ 30-60" per lato |
| Squat su una gamba | 5-10 ripetizioni lente | Ginocchio allineato, bacino stabile, nessun dolore |
| Hop test | 10-20 saltelli su una gamba | Nessun dolore; qualità simile tra i lati |
| Knee-to-wall (dorsiflessione) | Distanza punta-muro con il ginocchio che tocca il muro | ≥ 9-10 cm; asimmetria < 2 cm |
| Equilibrio monopodalico | Ad occhi chiusi | ≥ 20-30" |

**Criteri minimi per riprendere a correre dopo un infortunio** (da validare con un professionista sanitario):
- camminata veloce di 30' senza dolore;
- 10-20 saltelli su una gamba senza dolore;
- squat su una gamba controllato;
- dolore ≤ 2/10 nella vita quotidiana e alla palpazione.

### 4.6 Calendario dei test nel piano

| Momento | Test consigliato |
|---|---|
| Settimana 1-2 (o prima di iniziare) | Test di riferimento: 5 km o 30' (L2+); minuti continui o Rockport (L0-L1); test funzionali |
| Ogni 4-8 settimane | Ripetizione del test principale, oppure gara "B" o "C" |
| Metà fase di costruzione | Test di 30' o CS per aggiornare la soglia |
| 3-6 settimane prima di una maratona | Mezza maratona di preparazione (gara "B") |
| 2-3 settimane prima di una mezza | 10 km di preparazione |
| Ogni giorno (facoltativo) | FC a riposo, HRV, questionario sul benessere |
| Ogni mese (approccio MAF/Z2) | Test MAF o disaccoppiamento aerobico |

---

## 5. TIPOLOGIE DI ALLENAMENTO (CATALOGO DELLE SEDUTE)

### 5.0 Tabella riassuntiva

| Seduta | Zona | Lavoro tipico | Limite per seduta | Recupero prima della prossima seduta dura | Livello minimo |
|---|---|---|---|---|---|
| Rigenerativo | Z1 | 20-45' | — | — | L0 |
| Fondo lento (easy) | Z2 | 30-75' | — | — | L0 (corsa-cammino) |
| Lungo lento | Z2 | 60-180' | ≤ 25-30% del volume settimanale; ≤ 110% del lungo più lungo degli ultimi 30 giorni | 48 h | L1 |
| Lungo con variazioni (progressivo, finale veloce, blocchi a MP) | Z2→Z3/Z4 | 75-180' | Lavoro veloce ≤ 20% del volume settimanale | 72 h | L2-L3 |
| Medio / steady / medio-lungo | Z3 | 30-90' | — | 48 h | L2 |
| Progressivo | Z2→Z4 | 30-70' | — | 48 h | L2 |
| Corto veloce / tempo run | Z4 | 15-40' continui | ≤ 10% del volume settimanale | 48 h | L2 |
| Ripetute a soglia (cruise intervals) | Z4 | 20-60' di lavoro | ≤ 10% del volume settimanale | 48 h | L2-L3 |
| Sotto-soglia (stile "Norwegian singles") | Z3 alto - Z4 basso | 25-45' di lavoro | 20-25% del volume settimanale (in totale, su 3 sedute) | 24-48 h | L3 |
| Doppia soglia | Z4 (con lattato) | 2 sedute in un giorno | — | 48 h | L5 |
| VO2max (ripetute medio-lunghe) | Z5 | 12-25' di lavoro | ≤ 8% del volume settimanale e ≤ 10 km | 48-72 h | L2-L3 |
| Intermittenti brevi (30/30, 15/15) | Z5 | 2-3 serie × 6-12 ripetute | — | 48 h | L2 |
| Ripetute brevi (R) | Z6 | 2-5 km di lavoro | ≤ 5% del volume settimanale e ≤ 8 km | 48 h | L2 |
| Allunghi (strides) | Z6-Z7 controllati | 4-8 × 15-25" | — | Nessuno (vanno in coda ai giorni facili) | L1 |
| Sprint in salita | Z7 | 6-10 × 8-12" | — | 24-48 h | L2 |
| Salite medie e lunghe | Z4-Z6 | 8-20' di lavoro | — | 48-72 h | L2-L3 |
| Fartlek | Z2↔Z5 | 20-45' | — | 48 h | L1 (fartlek libero) |
| Variazioni di ritmo / alternati | Z3↔Z4/Z5 | 6-16 km | — | 72 h | L3-L4 |
| Specifico al ritmo gara | Ritmo della gara | Variabile | Vedi §6.3 | 48-72 h | L2 |
| Test o gara di preparazione | Massimale | — | — | 3-10 giorni (§7.8) | L1 |
| Cross-training | Equivalente | 20-90' | — | — | Tutti |

### 5.1 Riscaldamento e defaticamento standard

**Prima delle sedute di qualità:**
- 10-20' in Z1-Z2: L1-L2 10-12', L3-L5 15-25';
- 5-8' di andature (§12.2) e mobilità dinamica;
- 4-6 allunghi da 15-20";
- 2' di recupero, poi la parte centrale.

**Defaticamento:** 10-15' in Z1. Stretching statico eventualmente dopo, oppure in una sessione separata.

**Prima delle gare:**

| Gara | Riscaldamento |
|---|---|
| 5-10 km | 15-25' con allunghi e 2-3' a ritmo gara |
| Mezza maratona | 10-15' |
| Maratona | 5-10' di corsetta molto leggera (amatori: anche solo mobilità) |

### 5.2 Recuperi tra le ripetute

| Tipo | Rapporto lavoro:recupero | Modalità del recupero |
|---|---|---|
| Soglia (cruise intervals) | Recupero pari al 15-25% del lavoro (es. 1' ogni 5') | Corsetta o passo |
| Sotto-soglia | 30-90" | Corsetta leggera o passo |
| VO2max (2-6') | 1:1 fino a 2:1 (recupero ≤ lavoro) | Corsetta (mantiene il VO2 alto) |
| Intermittenti brevi (30/30) | 1:1 | Corsetta lenta (Billat) |
| Ripetute brevi R | 1:2 fino a 1:3 (recupero completo) | Corsetta o passo |
| Sprint in salita | 1:10 fino a 1:20 (2-3') | Discesa al passo |
| Ripetute al ritmo gara (10K-HM) | 15-30% del lavoro | Corsetta |
| Blocchi a MP nel lungo | 1 km in Z2 oppure senza pause | Corsa facile |

### 5.3 Schede delle sedute

#### 5.3.1 Rigenerativo (Z1)
- **Scopo:** aumentare il flusso sanguigno e il volume con stress minimo; recupero attivo.
- **Struttura:** 20-45' molto facili, su superficie morbida se possibile. L0-L1: camminata veloce o corsa-cammino.
- **Quando:** il giorno dopo una seduta dura o un lungo; la seconda corsa nelle doppie.
- **Errore comune:** farlo "medio". Se l'RPE supera 3, non è più rigenerativo.

#### 5.3.2 Fondo lento / Easy (Z2)
- **Scopo:** base aerobica (mitocondri, capillari, enzimi), resistenza di tessuti e tendini, economia di corsa. È il **70-85% del volume** per quasi tutti gli atleti.
- **Durata per livello:**

| Livello | Durata |
|---|---|
| L1 | 20-40' |
| L2 | 30-50' |
| L3 | 40-60' |
| L4 | 45-75' |
| L5 | 60-90' (+ doppie) |

- **Varianti:** con 4-8 allunghi finali (2-3 volte a settimana); su sterrato o in collina leggera.
- **Errore comune:** correrlo troppo veloce (la "zona grigia"). Usa un **tetto di FC** (es. 80% FCmax o 89% LTHR).

#### 5.3.3 Lungo lento (Z2)
- **Scopo:** resistenza, efficienza nell'uso dei grassi, scorte di glicogeno, resistenza strutturale e mentale.
- **Durata per livello e distanza:**

| | L1 | L2 | L3 | L4-L5 |
|---|---|---|---|---|
| Durata | 45-75' | 60-100' | 75-120' | 90-150' |

  In preparazione alla maratona arriva a 2h30'-3h00' (§13).
- **Limiti:**
  - ≤ 25-30% del volume settimanale (con 3 uscite a settimana fino al 35-40%, solo a volumi bassi);
  - **mai oltre il 110% del lungo più lungo degli ultimi 30 giorni** (Frandsen et al., 2025);
  - durata massima ~3 h per i maratoneti amatoriali: oltre, il rischio cresce più del beneficio.
- **Rifornimento:** sopra i 75-90' allena l'assunzione di carboidrati e liquidi (§12.5).

#### 5.3.4 Lungo con variazioni (lungo di qualità)
| Variante | Struttura | Livello |
|---|---|---|
| **Lungo progressivo** | Ultimi 20-30% del tempo in Z3, chiudendo vicino a MP | L2+ |
| **Lungo con finale veloce** | Ultimi 3-8 km a MP o HMP | L3+ |
| **Lungo con blocchi a MP** | Es. 3 × 5 km a MP con 1 km facile tra i blocchi; poi 2 × 8 km; poi 16-20 km continui a MP | L3+ |
| **Lungo "alla Canova"** (lungo veloce) | 25-35 km al 90-95% della velocità di maratona | L4-L5 |
| **Lungo collinare** | Percorso ondulato a sforzo costante | L2+ |
| **Back-to-back** (ultra) | Due lunghi in giorni consecutivi (es. 30 km sabato + 20 km domenica) | Ultra L3+ |

- Conta come **seduta dura**: va seguito da almeno 2 giorni facili.

#### 5.3.5 Medio / Steady / Medio-lungo (Z3)
- **Scopo:** resistenza aerobica intensiva; ponte tra fondo lento e soglia; specifico per la maratona.
- **Struttura:**
  - "medio" continuo di 30-60' all'85-92% di vS;
  - "medio-lungo" alla Pfitzinger: 18-24 km in Z2 alto - Z3 basso, a metà settimana (L3-L5).
- **Attenzione:** molto Z3 aumenta la fatica senza i benefici specifici della soglia (la "zona grigia"). Dosalo secondo la filosofia adottata (§8).

#### 5.3.6 Progressivo (Z2→Z4)
- **Scopo:** imparare a gestire il ritmo e chiudere in spinta; stimolo di soglia a basso impatto psicologico.
- **Struttura:** 30-70' divisi in terzi (Z2 → Z3 → Z4 basso). Es. 10 km: 4 km facili + 3 km a MP + 3 km a ritmo di soglia.
- Molto usato nella scuola keniana ("partire piano, finire forte").

#### 5.3.7 Corto veloce / Tempo run (Z4 continuo)
- **Scopo:** spostare la soglia verso velocità più alte; resistenza alla fatica a ritmo sostenuto.
- **Struttura:** 15-40' continui al passo T (95-100% di vS).

| Livello | Durata |
|---|---|
| L2 | 15-20' |
| L3 | 20-30' |
| L4-L5 | 25-40' |

- Nella terminologia italiana il "corto veloce" è spesso di 6-12 km, a un ritmo tra soglia e 10K per gli atleti più lenti.

#### 5.3.8 Ripetute a soglia / Cruise intervals (Z4)
- **Scopo:** come il tempo run, ma con più volume totale a soglia e meno stress.
- **Struttura:** ripetute di 5-15' (1-3 km) con recupero pari al 15-25% del lavoro. Totale di lavoro 20-60' e comunque ≤ 10% del volume settimanale.
- **Esempi:** 5 × 1600 m (rec. 1'); 3 × 2 km (rec. 2'); 4 × 10' (rec. 2'); 2 × 20' (rec. 3').
- **Progressione:** §6.4.

#### 5.3.9 Sotto-soglia (stile "Norwegian singles")
- **Scopo:** molto volume vicino alla soglia, con fatica contenuta.
- **Intensità:** 92-97% di vS (tra ritmo mezza e ritmo 25-30 km; lattato indicativo 2-3 mmol/L; RPE 6). Deve sembrare **controllata**.
- **Struttura:** 3 sedute a settimana (in giorni non consecutivi) più fondo lento e lungo:
  - **corta:** es. 10 × 3' oppure 8-10 × 1000 m, rec. 60";
  - **media:** es. 5-6 × 6' oppure 5 × 2000 m, rec. 60";
  - **lunga:** es. 3 × 10' oppure 3 × 3000 m, rec. 60-90".
  
  In alternativa, la terza seduta è una sessione di salite brevi.
- **Volume:** il lavoro sotto-soglia è circa il 20-25% del volume settimanale. Nelle 6-8 settimane prima della gara si passa a lavori più specifici.
- **Per chi:** corridori costanti da più anni (L3-L4). Le varianti dichiarate nelle fonti sono di origine divulgativa e non da ricerca formale.

#### 5.3.10 Doppia soglia (metodo norvegese)
- **Struttura:**
  - **due giorni a settimana** con due sedute di soglia nello stesso giorno: mattina con lattato ~2-3 mmol/L (es. 5 × 6' o 4-5 × 2 km), pomeriggio con lattato ~3-4 mmol/L (es. 10 × 1000 m o 20-25 × 400 m);
  - **sabato:** seduta di salite o "X-factor" (es. 20 × 200 m in salita);
  - **domenica:** lungo;
  - tutto il resto molto facile.
- **Requisiti:** volumi alti (≥ 100-130 km a settimana), anni di base e controllo del lattato. **Solo per L5.**

#### 5.3.11 Ripetute di VO2max (Z5)
- **Scopo:** migliorare il VO2max e la velocità alla VAM.
- **Intensità:** passo I (≈ ritmo 3-5 km; 95-100% della VAM; ~108-109% di vS).
- **Struttura:** ripetute di 2-6' (600-2000 m) con recupero in corsetta pari al 50-100% del lavoro. Totale di lavoro 12-25' e comunque ≤ 8% del volume settimanale (massimo ~10 km).
- **Esempi:** 6 × 800 m (rec. 2'); 5 × 1000 m (rec. 2'30"-3'); 4 × 1200 m; 5 × 3' (rec. 3'); 4 × 4'.
- **Varianti per principianti e salute:** **4 × 4' al 90-95% della FCmax con 3' di recupero attivo** (protocollo di Helgerud), su salita lieve o in piano.

#### 5.3.12 Intermittenti brevi
- **30/30 (Billat):** 30" alla VAM e 30" di corsetta lenta; 2-3 serie da 6-12 ripetute, 3-5' tra le serie.
- **15/15:** al 100-110% della VAM.
- Permettono molto tempo vicino al VO2max con un costo meccanico contenuto. Utili ai principianti evoluti (L2) come introduzione all'alta intensità.

#### 5.3.13 Ripetute brevi / Repetition (Z6)
- **Scopo:** velocità, economia, meccanica, reclutamento neuromuscolare; preparano a ritmi più veloci senza un grande costo metabolico.
- **Intensità:** passo R (≈ ritmo 1500 m - miglio).
- **Struttura:** ripetute di 200-600 m con recupero completo (2-3 volte il tempo di lavoro). Totale 2-5 km e comunque ≤ 5% del volume settimanale (massimo ~8 km).
- **Esempi:** 8-12 × 200 m (rec. 200 m di corsetta); 6-8 × 400 m (rec. 400 m); 4 × (200 + 200 + 400).

#### 5.3.14 Allunghi (strides)
- **Struttura:** 4-8 × 15-25" (80-100 m), accelerando fino a circa il ritmo del miglio, rilassati e con tecnica pulita. 45-60" di recupero camminando o in corsetta.
- **Quando:** in coda ai fondi lenti 2-3 volte a settimana, tutto l'anno. Sono lo strumento più economico per mantenere velocità ed economia.

#### 5.3.15 Salite
| Tipo | Struttura | Scopo | Livello |
|---|---|---|---|
| **Sprint in salita** | 6-10 × 8-12" al massimo su pendenza del 6-10%, 2-3' di recupero camminando | Forza e potenza, rigidità dei tendini, prevenzione (meno impatto della velocità in piano) | L2+ (partire con 4 × 8") |
| **Salite brevi** | 8-12 × 30-90" in Z5-Z6, rientro in discesa al passo o in corsetta | Forza specifica, VO2max | L2-L3+ |
| **Salite lunghe** | 4-6 × 2-5' in Z4-Z5 | Soglia e VO2max con basso impatto | L3+ |
| **Circuito Lydiard** | Balzi in salita, corsa sulle punte, corsa ripida, poi allunghi in piano | Forza elastica, transizione tra fasi | L3+ |

- In discesa: tecnica controllata. Le discese veloci ripetute (carico eccentrico) vanno introdotte gradualmente, specie per trail e per maratone in discesa.

#### 5.3.16 Fartlek
| Variante | Struttura |
|---|---|
| **Libero (svedese)** | Variazioni a sensazione su un percorso vario |
| **Classico** | 6-10 × 1' veloce / 1' lento |
| **Keniano** | 20-30 × 1' forte / 1' facile, con un "facile" che resta abbastanza veloce |
| **"Mona"** | 20' totali: 2 × 90"/90", 4 × 60"/60", 4 × 30"/30", 4 × 15"/15" |
| **Piramidale** | 1'-2'-3'-2'-1' con recupero pari alla metà del lavoro |

- Ottimo per introdurre la qualità agli L1-L2 e per variare.

#### 5.3.17 Variazioni di ritmo / Alternati (stile Canova)
- **Struttura:** es. 10-16 km alternando 1 km al 103-105% della velocità di maratona e 1 km al 90% di MP. Il recupero è "attivo veloce".
- **Scopo:** resistenza specifica, smaltimento del lattato in corsa.
- **Livello:** L3-L5, nella fase specifica di mezza e maratona.

#### 5.3.18 Sedute specifiche al ritmo gara
| Gara | Esempi di progressione |
|---|---|
| **5 km** | 8 × 400 m → 6 × 800 m → 5 × 1000 m → 3 × 1600 m al ritmo 5 km (rec. 1'30"-3') |
| **10 km** | 6 × 1 km → 5 × 1,5 km → 4 × 2 km → 3 × 3 km al ritmo 10 km (rec. 1-2') |
| **Mezza maratona** | 3 × 3 km → 4 × 3 km → 3 × 4 km → 2 × 6 km → 12-15 km continui al ritmo mezza (L4) |
| **Maratona** | Blocchi a MP nel lungo: 6 → 10 → 14 → 16-20 km (L3); fino a 20-25 km (L4); 2 × 10 km a MP; Hansons: 16 km a MP a metà settimana |

#### 5.3.19 Doppie sedute
- Per L4-L5 con volume > 90-100 km a settimana.
- La seconda corsa è di solito di 20-40' in Z1-Z2.
- È meglio aggiungere doppie leggere che allungare troppo le corse singole.

#### 5.3.20 Cross-training
| Attività | Uso | Equivalenza indicativa |
|---|---|---|
| **Aqua jogging** (corsa in acqua profonda) | Infortuni (fratture da stress, tendinopatie): può replicare anche le ripetute | Tempo 1:1; la FC è circa 10% più bassa: usa l'RPE |
| **Ellittica** | Simile alla corsa, basso impatto | Tempo 1:1 |
| **Bici** | Volume aerobico, recupero, master | 1' di corsa ≈ 1,5-2' di bici a pari zona **(euristica)** |
| **Nuoto, voga, sci di fondo** | Aerobico generale | Conta per sRPE × durata |

- Il carico va contabilizzato come sRPE × minuti, non come chilometri.
- **Usalo per:** rischio alto, IMC elevato, master, rientro da infortunio, oppure per aggiungere volume aerobico senza impatto (10-30% del carico totale).

#### 5.3.21 Test e gare di preparazione
Vedi §4 e §7.8. Le gare "C" si possono usare come seduta di qualità (es. una 10 km corsa al ritmo maratona o mezza).
---

## 6. PROGRESSIONI E REGOLE DI CARICO

### 6.1 Volume settimanale

| Regola | Valore | Note |
|---|---|---|
| Volume di partenza | **Media delle ultime 4 settimane** (non il picco); −10% se la costanza è bassa | Mai partire sopra la media recente + 10% |
| Aumento settimanale | **5-10%** (rischio alto: ≤ 5-7%) | Sotto i 25 km/sett: tollerati +2-3 km/sett, ma mai oltre il 30% in 2 settimane (Nielsen 2014) |
| Regola di Daniels (alternativa prudente) | +1,5 km per ogni uscita settimanale (es. 5 uscite → +7-8 km), poi **mantenere 3-4 settimane** | Buona per L3-L5 a volumi alti |
| Nuova frequenza | Aggiungere un giorno con un'uscita breve (20-30' facili) prima di allungare le uscite esistenti | Ordine: frequenza → durata → intensità |
| Picco raggiungibile in 12-16 settimane | **≤ 1,5 × volume iniziale** (L2-L5); fino a 2× sotto i 25 km/sett; **≤ 1,3×** con rischio alto | Se l'obiettivo richiede di più: allungare il piano o ridimensionare l'obiettivo |
| Volume massimo | Mai oltre il volume massimo storico + 10-15% in un singolo ciclo | Il telaio ha memoria lenta |
| Settimana di scarico | Ogni 3-4 settimane (3:1) oppure ogni 2-3 (2:1 per master, L0-L1 e rischio alto): **−20-30%** del volume, intensità mantenuta ma ridotta in quantità | Dopo lo scarico si riparte dal livello dell'ultima settimana di carico (non dal +10%) |
| Volume e intensità | Nella settimana in cui si introduce un nuovo tipo di qualità, il volume resta costante | Una variabile alla volta |

**Nota sulle evidenze.** La "regola del 10%" settimanale ha evidenze deboli (Buist 2008 non ha trovato differenze tra progressioni del 10% e più rapide nei principianti; Nielsen 2014 ha osservato più infortuni con aumenti > 30% in 2 settimane). Lo studio di Frandsen et al. (BJSM 2025, oltre 5200 corridori) indica invece che conta molto il **picco della singola seduta**: le corse più lunghe del 110% del lungo massimo degli ultimi 30 giorni aumentano il rischio di infortunio da sovraccarico (HR 1,64 per +10-30%; 2,28 per oltre +100%). La variazione settimanale non è risultata associata al rischio. **Quindi entrambe le regole vanno applicate: progressione settimanale moderata + tetto del 110% sulla singola seduta.**

**Esempio di progressione con schema 3:1** (L3, partenza 30 km, picco 45 km = 1,5×):

| Sett. | 1 | 2 | 3 | 4 (scarico) | 5 | 6 | 7 | 8 (scarico) | 9 | 10 | 11 | 12 (scarico) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| km | 30 | 32 | 34 | 27 | 35 | 37 | 40 | 32 | 41 | 43 | 45 | 36 |

### 6.2 Lungo
- **Tetto assoluto:** ≤ **110% del lungo più lungo degli ultimi 30 giorni**.
- **Tetto relativo:** ≤ 25-30% del volume settimanale. Fino al 35-40% è ammesso solo con 3-4 uscite a settimana e volumi bassi, segnalandolo come rischio.
- **Tetto di durata:** 2h30' (L1-L2) - 3h00' (L3-L5) per la maratona su strada, salvo ultra.
- **Incremento tipico:** +1-2 km oppure +10-15' a settimana, con scarico ogni 3-4 settimane.

**Esempio di progressione del lungo per la maratona** (L3, 16 settimane, rispetta il tetto del 110%):

| Sett. | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 | 13 | 14 | 15 | 16 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| km | 18 | 19,5 | 21 | 15 | 23 | 25 | 27 | 20 | 29 | 30 (8 a MP) | 32 | 22 | 32 (14-16 a MP) | 28 (12 a MP) | 21 | Gara |

### 6.3 Limiti di qualità per singola seduta (adattati da Daniels)

| Tipo | Limite per seduta | Limite settimanale |
|---|---|---|
| T (soglia) | ≤ 10% del volume settimanale (minimo pratico 20' di lavoro, massimo ~60') | 2 sedute |
| Sotto-soglia | 25-45' di lavoro | 20-25% del volume, su 2-3 sedute |
| I (VO2max) | ≤ 8% del volume settimanale e ≤ 10 km | 1-2 sedute |
| R (ripetute brevi) | ≤ 5% del volume settimanale e ≤ 8 km | 1-2 sedute |
| M (ritmo maratona) | ≤ 20% del volume settimanale oppure ≤ 30 km, il minore dei due | 1 seduta |
| Qualità totale (Z3 alto-Z7) | — | Indicativamente ≤ 20-25% del tempo settimanale |
| Sedute dure | — | L1: 0-1 · L2: 1 · L3: 2 · L4: 2-3 · L5: 3 (+ doppie). Il lungo con variazioni conta come seduta dura |

### 6.4 Scale di progressione per tipo di seduta (esempi per L3; per L2 usa circa il 70% dei volumi, per L4-L5 il 120-150%)

**Soglia (cruise intervals) — 8 settimane:**

| Sett. | 1 | 2 | 3 | 4 (scarico) | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|
| Seduta | 4 × 5' (r 1') | 3 × 8' (r 1'30") | 4 × 7' (r 1'30") | 3 × 6' | 3 × 10' (r 2') | 2 × 15' (r 2'30") | 3 × 12' (r 2') | 25-30' continui oppure 2 × 20' |
| Lavoro | 20' | 24' | 28' | 18' | 30' | 30' | 36' | 30-40' |

**VO2max — 6 settimane:**

| Sett. | 1 | 2 | 3 | 4 (scarico) | 5 | 6 |
|---|---|---|---|---|---|---|
| Seduta | 6 × 2' (r 2') | 5 × 3' (r 2'30") | 6 × 3' (r 2'30") | 4 × 3' | 5 × 4' (r 3') | 6 × 4' (r 3') oppure 4 × 5' |
| Lavoro | 12' | 15' | 18' | 12' | 20' | 20-24' |

**Ripetute brevi (R):** 8 × 200 m → 10 × 200 m → 8 × 300 m → 6 × 400 m → 2 × (400 + 300 + 200 m) → 8 × 400 m (rispettando il limite del 5%).

**Sprint in salita:** 4 × 8" → 6 × 8" → 6 × 10" → 8 × 10" → 10 × 10" (recupero 2-3').

**Allunghi:** 4 × 15" → 6 × 20" → 8 × 20".

**Ritmo mezza maratona:** 3 × 3 km (r 2') → 4 × 3 km → 3 × 4 km → 2 × 6 km (r 3') → 12-15 km continui (L4).

**Ritmo 10 km:** 6 × 1 km (r 1') → 5 × 1,5 km → 4 × 2 km (r 2') → 3 × 3 km.

**Ritmo 5 km:** 8 × 400 m → 6 × 800 m → 5 × 1000 m → 4 × 1200 m → 3 × 1600 m.

**Ritmo maratona (L3):** 6 → 8 → 10 → 12 → 14 → 16-20 km a MP dentro il lungo (L4 fino a 20-25 km; L5 fino a 30-35 km al 95-100% di MP).

**Ordine di progressione all'interno di un tipo di seduta:**
1. Aumentare il **numero o la durata** delle ripetute (volume di lavoro).
2. **Ridurre il recupero** (dove ha senso: soglia e ritmo gara; non per R e sprint).
3. Infine **aumentare il ritmo**, solo dopo un aggiornamento del VDOT (§6.5).

### 6.5 Progressione dei ritmi
- I ritmi si aggiornano **solo** con un dato nuovo: gara, test, oppure una regola di autoregolazione (§11).
- **Aggiornamento automatico (euristica):** +1 punto di VDOT (≈ +1,5-2% di velocità) dopo almeno 4-6 settimane, se le ultime 3 sedute di qualità dello stesso tipo sono state completate con RPE ≤ target − 1 e FC più bassa del solito a parità di passo.
- **Mai più di +1 VDOT ogni 4 settimane** senza un test o una gara.
- **Regressione:** −1 VDOT se 2 sedute di qualità consecutive falliscono (ritmo non tenuto o RPE ≥ target + 2) senza cause esterne (caldo, malattia, sonno).
- **Ritmi obiettivo:** le sedute specifiche finali possono usare il ritmo obiettivo **solo** se lo scarto rispetto al ritmo attuale è ≤ 2-3%. Altrimenti si usa il ritmo attuale, che progredisce verso quello obiettivo.

### 6.6 Cicli di carico e scarico

| Profilo | Schema | Scarico |
|---|---|---|
| Standard (L2-L4, < 45 anni) | 3:1 | −20-30% volume; qualità ridotta del 30-50% ma presente |
| Master ≥ 50 anni, L0-L1, rischio alto | 2:1 | −25-35% |
| L5 / atleti con grande capacità di recupero | 3:1 oppure 4:1 | −15-25% |
| Microciclo di 9-10 giorni (master) | 2 sedute dure ogni 9-10 giorni | — |

### 6.7 Rientro dopo una pausa (indicativo, ispirato a Daniels)

| Durata dello stop | Volume di ripartenza | Ritmi (VDOT) | Note |
|---|---|---|---|
| ≤ 5 giorni | 100% | 100% | Nessuna correzione |
| 6-14 giorni | Sett. 1: 50-60%; sett. 2: 75% | 97-99% (circa 97% dopo 2 settimane; circa 98,5% se ha fatto cross-training) | Solo allunghi nella prima settimana |
| 15-28 giorni | 2 sett. al 50%, 2 sett. al 75% | 93-97% | Qualità dalla 3ª settimana |
| 4-8 settimane | 33% → 50% → 75%, ciascuno per 1-2 settimane | 88-93% | Ripetere il test dopo 3-4 settimane |
| > 8 settimane | Ripartire dalla fase di base (33-50% del volume precedente) | 80-88%, oppure nuovo test | Trattare come nuovo piano; il telaio va ricostruito |

Dopo un infortunio prevale sempre il percorso di rientro concordato con il professionista sanitario (§11.4). La tabella vale per stop senza patologie in corso.

### 6.8 Principianti: progressione corsa-cammino (L0 → 30' continui)
Tre sedute a settimana. Ogni seduta prevede 5' di camminata veloce prima e dopo. La corsa deve restare conversazionale (RPE ≤ 4-5). **Ripeti la settimana** se una seduta non è stata completata comodamente.

| Sett. | Seduta | Corsa totale |
|---|---|---|
| 1 | 8 × (1' corsa + 1'30" cammino) | 8' |
| 2 | 7 × (1'30" + 1'30") | 10'30" |
| 3 | 6 × (2' + 1'30") | 12' |
| 4 | 5 × (3' + 1'30") | 15' |
| 5 | 4 × (4' + 1'30") | 16' |
| 6 | 3 × (6' + 1'30") | 18' |
| 7 | 3 × (8' + 1') | 24' |
| 8 | 2 × (12' + 1') | 24' |
| 9 | 20' continui, poi 25' | 20-25' |
| 10 | 30' continui | 30' |

- **IMC ≥ 30, età ≥ 65 o sedentarietà lunga:** prima 2-4 settimane di sola camminata veloce (30-45', 3-5 volte a settimana).
- **Dopo i 30' continui:** fase L1 con 3 uscite di 30-40', poi aggiunta della 4ª uscita, degli allunghi e del primo fartlek leggero dopo 4-6 settimane.

---

## 7. PERIODIZZAZIONE E STRUTTURA DEL PIANO

### 7.1 Livelli di pianificazione

| Livello | Durata | Contenuto |
|---|---|---|
| **Macrociclo** | Stagione: 4-12 mesi | Obiettivi A, fasi generali, transizione |
| **Mesociclo** | 3-6 settimane | Un blocco con un obiettivo prevalente (base, soglia, specifico), che termina con lo scarico |
| **Microciclo** | 7 giorni (o 9-14 per i master) | Distribuzione delle sedute |
| **Seduta** | — | Riscaldamento, parte centrale, defaticamento |

### 7.2 Modelli di periodizzazione

| Modello | Logica | Per chi | Note |
|---|---|---|---|
| **Lineare / tradizionale** (Matveev, Lydiard) | Dal generale allo specifico: volume prima, intensità poi | Principianti, intermedi, preparazioni lunghe | Semplice e robusto |
| **Inverso** | Dalla velocità alla resistenza specifica (es. velocità in inverno, poi lavoro specifico da maratona) | Maratoneti amatori con poco tempo; atleti già con buona base | La velocità si sviluppa a volumi bassi; la specificità arriva sotto gara |
| **A blocchi** (Issurin) | Carichi concentrati: accumulo (2-6 sett.) → trasformazione (2-4) → realizzazione (1-2) | L4-L5, molte gare | Richiede grande capacità di recupero |
| **Ondulato** | Variazione frequente di stimoli all'interno della settimana o del mesociclo | Tutti, soprattutto i 5-10 km | Mantiene più qualità contemporaneamente |
| **"Imbuto" della specificità** (Canova) | Ritmi in % del ritmo gara che convergono progressivamente verso il 100% | L3-L5 | §8.5 |
| **Multi-ritmo** (Horwill/Coe) | Tutti i ritmi delle distanze vicine sono sempre presenti, con enfasi diversa | Mezzofondo, 1500-10 km | §8.15 |

**Consiglio operativo per Myono:**
- modello **lineare con elementi ondulati** come default per L0-L3;
- **inverso** o **Canova** come opzioni per maratona e mezza a L3-L5;
- **a blocchi** solo per L5.

### 7.3 Durata del piano, prerequisiti e fasi per distanza

| Distanza | Durata minima | Durata ideale | Prerequisiti per iniziare |
|---|---|---|---|
| 5 km (da L0) | 8 | 10-12 | Nulla (corsa-cammino) |
| 5 km | 6 | 8-10 | 3 uscite/sett da 4+ settimane |
| 10 km | 8 | 10-12 | 30' continui; 15-20 km/sett |
| Mezza maratona | 10 | 12-16 | ≥ 20 km/sett per 6-8 settimane; lungo ≥ 10 km o 60' |
| Maratona | 14 (12 per L4-L5 con base) | 16-20 | ≥ 30-35 km/sett per ≥ 8 settimane; lungo ≥ 16 km; ≥ 12 mesi di corsa (ideale: una mezza completata) |
| Ultra 50 km - trail lunghi | 16 | 20-28 | Maratona o lungo da 30 km; ≥ 50 km/sett; esperienza di dislivello se trail |

**Ripartizione delle fasi** (in % della durata del piano):

| Fase | 5 km | 10 km | Mezza | Maratona | Contenuti chiave |
|---|---|---|---|---|---|
| **Base / generale** | 30-35% | 30% | 25-30% | 25-30% | Volume in Z2, allunghi, sprint in salita, forza 2 volte a settimana, fartlek |
| **Costruzione / fondamentale** | 35-40% | 40% | 35-40% | 35% | Soglia (T, cruise), VO2max, R, lungo crescente |
| **Specifica / speciale** | 20% | 20% | 20-25% | 25-30% | Ritmo gara e ritmi vicini (±5-10%), gara di preparazione, lunghi con MP |
| **Taper** | 5-7 gg | 7-10 gg | 10-14 gg | 14-21 gg | §7.7 |

**Enfasi per distanza nella fase di costruzione:**

| Distanza | Enfasi |
|---|---|
| 5 km | VO2max + R |
| 10 km | Soglia + VO2max |
| Mezza | Soglia + ritmo mezza |
| Maratona | Soglia + MP + lungo |

### 7.4 Volume di picco e lungo massimo indicativi (km/sett)

| Distanza | L1 | L2 | L3 | L4 | L5 |
|---|---|---|---|---|---|
| 5 km | 15-25 | 20-35 | 35-50 | 50-75 | 80-130 |
| 10 km | 20-30 | 25-40 | 40-60 | 60-85 | 90-150 |
| Mezza | 25-35 | 30-45 | 45-65 | 65-95 | 100-170 |
| Maratona | sconsigliata* | 40-55 | 55-75 | 75-110 | 120-200 |

\* Per un L1 che vuole comunque una maratona: piano di almeno 20 settimane, corsa-cammino in gara, volume di picco di 35-45 km e obiettivo "finire".

| Distanza | Lungo massimo tipico |
|---|---|
| 5 km | 60-90' (L1: 45-60') |
| 10 km | 75-100' |
| Mezza | 1h40'-2h10' (16-24 km; L4-L5 fino a 25-28 km) |
| Maratona | 2h30'-3h00' (28-35 km; L4-L5 32-38 km) |
| Ultra | 3-5 h, oppure back-to-back |

**Il volume di picco effettivo** è il minimo tra:
1. il valore in tabella;
2. 1,5 × il volume iniziale (§6.1);
3. il tempo disponibile (giorni × minuti al passo medio previsto).

### 7.5 Curva del volume settimanale (% del picco)

**Maratona, 16 settimane (3:1 e taper di 3 settimane):**

| Sett. | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 | 13 | 14 | 15 | 16 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| % | 70 | 75 | 80 | 65 | 82 | 87 | 92 | 75 | 92 | 97 | 100 | 80 | 100 | 78 | 62 | 40 + gara |

**Mezza maratona, 12 settimane:**

| Sett. | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| % | 75 | 80 | 85 | 70 | 88 | 93 | 97 | 80 | 100 | 95 | 75 | 55 + gara |

**10 km, 10 settimane:**

| Sett. | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| % | 75 | 82 | 88 | 72 | 92 | 97 | 100 | 80 | 90 | 65 + gara |

**5 km, 8 settimane:**

| Sett. | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|
| % | 80 | 88 | 95 | 78 | 97 | 100 | 85 | 65 + gara |

**Schema 2:1 per master e rischio alto:** 75 - 82 - 68 | 85 - 92 - 76 | 95 - 100 - 82 | taper.

### 7.6 Distribuzione dell'intensità per fase (% del tempo, modello a 3 zone)

| Fase | Zona 1 (< LT1) | Zona 2 (LT1-LT2) | Zona 3 (> LT2) |
|---|---|---|---|
| Base | 85-95% | 5-10% | 0-5% (allunghi e sprint) |
| Costruzione | 75-85% | 8-15% | 5-12% |
| Specifica (5-10 km) | 75-80% | 8-12% | 10-15% |
| Specifica (mezza e maratona) | 75-82% | 12-20% (MP, HMP, soglia) | 3-8% |
| Taper | 80-85% | Sedute brevi al ritmo gara | Allunghi |

Per L0-L1, la Zona 1 resta ≥ 90% per i primi 2-3 mesi.

### 7.7 Microcicli tipo
Legenda: **Q** = seduta di qualità · **E** = fondo lento · **R** = rigenerativo · **L** = lungo · **+all.** = con allunghi · **XT** = cross-training o forza.

| Giorni/sett | Lun | Mar | Mer | Gio | Ven | Sab | Dom | % del volume indicativo |
|---|---|---|---|---|---|---|---|---|
| **3** (L0-L2) | Riposo / XT | Q (fartlek, salite, soglia breve) | Riposo / forza | E + all. | Riposo | Riposo / XT | L | Q 30 · E 30 · L 40 |
| **4** (L1-L3) | Riposo | Q1 | E + forza | Riposo | E + all. (L3: Q2) | Riposo / XT | L | Q 25 · E 20 · E 20 · L 35 |
| **5** (L2-L4) | Riposo | Q1 | E (+ forza) | Q2 (L2: E + all.) | Riposo | E + all. | L (± MP/HMP) | 20 · 15 · 20 · 15 · 30 |
| **6** (L3-L5) | R / E | Q1 | E o medio-lungo | Q2 | Riposo / R | E + all. | L | 10 · 18 · 17 · 18 · 0-8 · 12 · 25 |
| **7 + doppie** (L5) | E + R | Q1 (o doppia T) | E + R | Q2 (o doppia T) | E | Q3 (salite / X) + E | L | Lungo ≈ 20-25% |
| **Norwegian singles** (L3-L4) | E | Sotto-soglia corta | E | Sotto-soglia media | E / riposo | Sotto-soglia lunga (o salite) | L facile | Sotto-soglia ≈ 20-25% |

**Regole di posizionamento:**
- Il lungo nel giorno con più tempo libero (di solito sabato o domenica).
- Almeno 48 h tra due sedute dure (72 h dopo un lungo con MP o una gara).
- La forza nei giorni duri (mattina corsa, sera forza) oppure dopo un facile; **mai** forza pesante per le gambe nelle 24 h prima di una seduta chiave.
- Settimana tipo dei master: 2 sedute dure + lungo facile, oppure microciclo di 9-10 giorni.

### 7.8 Taper (scarico pre-gara)
Base scientifica (Bosquet 2007): taper di circa 2 settimane, **riduzione del volume del 41-60%**, **intensità mantenuta**, frequenza ridotta al massimo del 20%, riduzione progressiva e non lineare.

| Gara | Durata | Riduzione del volume | Intensità | Ultime sedute chiave |
|---|---|---|---|---|
| 5 km | 5-7 gg | Sett. gara −30-40% | Mantenuta: 1 seduta breve a ritmo gara 3-4 giorni prima (es. 4 × 400 m) | Ultima seduta dura 5-7 giorni prima |
| 10 km | 7-10 gg | −30-40% | Mantenuta | Ultima seduta dura ~7 giorni prima; richiamo 3-4 giorni prima (es. 3 × 1 km a 10KP) |
| Mezza | 10-14 gg | Sett. −2: −20-30%; sett. gara: −40-50% | Mantenuta | Ultima soglia o HMP 8-10 giorni prima; richiamo 4-5 giorni prima |
| Maratona | 14-21 gg | Sett. −3: −20-25%; sett. −2: −35-45%; sett. gara: −55-65% (gara esclusa) | Mantenuta in piccole dosi | Ultimo lungo (30-32 km) 21-28 giorni prima; ultimo blocco lungo a MP 10-14 giorni prima; 2-3 km a MP 3-4 giorni prima |

**Settimana della gara:** niente novità (scarpe, alimenti, sedute), sonno prioritario, carico di carboidrati per mezza (facoltativo) e maratona (§12.5).

### 7.9 Più gare, priorità e recupero post-gara

**Priorità:**
- **Gara A:** taper completo. Al massimo 1-2 maratone l'anno; 3-4 mezze; 5 e 10 km più spesso.
- **Gara B:** mini-taper di 3-5 giorni.
- **Gara C:** si corre come allenamento, senza taper.

**Recupero dopo una gara** (giorni prima della prossima seduta di qualità):

| Gara | Recupero |
|---|---|
| 5 km | 2-4 giorni |
| 10 km | 4-7 giorni |
| Mezza | 7-10 giorni (L1-L2: 14) |
| Maratona | 2-4 settimane: sett. 1 riposo o al 30-50%; sett. 2 al 50-70%, solo facile; qualità leggera dopo 14-21 giorni; volume pieno dopo 3-4 settimane |
| Ultra | 3-6 settimane |

**Transizione di fine stagione:** 1-3 settimane di riduzione (30-60% del volume, niente struttura, altri sport) prima di una nuova base.

**Due maratone nello stesso anno:** almeno 12-16 settimane tra le due. Dopo la prima: 3-4 settimane di recupero e ricostruzione, poi 8-12 settimane di blocco specifico.
---

## 8. FILOSOFIE E METODOLOGIE DI ALLENAMENTO
Ogni scheda segue lo stesso schema: origine, principi, distribuzione dell'intensità (TID), sedute chiave, per chi, limiti e **parametri per Myono** (come implementarla come "preset").

### 8.1 Arthur Lydiard — Periodizzazione piramidale e base aerobica
- **Origine:** Nuova Zelanda, anni '50-'60 (Snell, Halberg, Magee).
- **Principi:** la base aerobica è il fondamento di tutto; si allena in fasi sequenziali, ciascuna costruita sulla precedente; si ragiona a tempo più che a distanza; frequenti prove cronometrate.
- **Fasi:**
  1. **Condizionamento aerobico** ("marathon conditioning", 10-12+ settimane): grande volume a sforzo aerobico sostenuto ma controllato (lungo di 2-3 h).
  2. **Salite** (4-6 settimane): balzi in salita, corsa ripida, allunghi in piano.
  3. **Anaerobico** (4 settimane): ripetute in pista 2-3 volte a settimana.
  4. **Coordinazione / rifinitura** (2-4 settimane): ritmo gara, prove cronometrate, sprint brevi.
  5. **Freschezza / taper** (circa 10 giorni).
- **TID:** piramidale, molto volume aerobico. **Per chi:** tutti, in versione ridotta; è la base della maggior parte dei metodi moderni.
- **Limiti:** i volumi originali sono altissimi; l'assenza di velocità per mesi può ridurre l'economia (rimediabile con allunghi).
- **Preset Myono:** fase di base lunga con solo Z2, allunghi e salite brevi; fase "salite" di 3-4 settimane come transizione; poi qualità crescente.

### 8.2 Jack Daniels — VDOT e "Running Formula"
- **Principi:** ogni seduta ha uno scopo fisiologico preciso; ritmi derivati dal VDOT; cinque intensità **E, M, T, I, R**; limiti di volume per tipo (§6.3); mai aumentare il VDOT senza prove.
- **Fasi** (stagione ideale di 24 settimane, circa 6 settimane ciascuna):
  1. **Fondazione e prevenzione** (E + allunghi);
  2. **Qualità iniziale** (R: velocità ed economia);
  3. **Qualità di transizione** (I + T: la fase più dura);
  4. **Qualità finale** (T + ritmo gara, meno I).
- **Sistema "2Q"** per la maratona: due sedute di qualità a settimana (Q1 lungo o M; Q2 T/I), il resto facile.
- **Regola sul volume:** aumentare al massimo di 1 miglio (~1,5 km) per ogni uscita settimanale, poi stabilizzare 3-4 settimane.
- **Per chi:** dal principiante all'élite. È il miglior quadro "matematico" per un'app.
- **Preset Myono:** usa §3.4 e §15 per i ritmi; due Q a settimana da L3; una Q per L2; fasi I-IV proporzionate alla durata del piano.

### 8.3 Pete Pfitzinger — Advanced Marathoning / Faster Road Racing
- **Principi:** la maratona richiede soprattutto resistenza (volume, lunghi, medio-lunghi) e soglia; il VO2max è secondario ma presente.
- **Mesocicli:**
  1. resistenza (volume e lunghi);
  2. soglia + resistenza;
  3. preparazione alla gara (VO2max, gare di preparazione);
  4. taper.
- **Tipi di seduta:** recupero, aerobico generale, **medio-lungo** (18-24 km a metà settimana), lungo (fino a 32-35 km, spesso con finale a MP), MP run, soglia (tempo di 20-40' a ritmo 15 km - mezza), VO2max (600-1600 m a ritmo 5 km), allunghi.
- **Zone di FC indicative del metodo:**

| Seduta | % FCmax | % FC di riserva |
|---|---|---|
| Recupero | < 76% | < 70% |
| Aerobico generale | 70-81% | 62-75% |
| Lungo / medio-lungo | 74-84% | 65-78% |
| MP | 79-88% | 73-84% |
| Soglia | 82-91% | 77-88% |
| VO2max | 93-95% | 91-94% |

- **Piani:** 12 e 18 settimane, a fasce di volume (fino a ~90 km, 90-110 km, 110-135 km, oltre 135 km a settimana).
- **Per chi:** L3-L5, maratona e mezza.
- **Preset Myono:** inserire il medio-lungo settimanale da L3; lunghi con blocchi a MP nella seconda metà; una gara di preparazione (mezza) 4-6 settimane prima.

### 8.4 Metodo Hansons — Affaticamento cumulativo
- **Principi:** allenarsi su gambe già stanche simula gli ultimi 26 km di maratona. Sei giorni a settimana, lungo massimo di ~26 km (16 miglia) perché resti ≤ 25-30% del volume settimanale. Volume distribuito in modo uniforme.
- **Tre sedute "SOS" a settimana:**
  - **velocità** (prime ~10 settimane): 12 × 400 m, 8 × 600 m, 6 × 800 m, 5 × 1000 m, 4 × 1200 m, 3 × 1600 m a ritmo 5-10 km, con recupero dal 50 al 100%;
  - poi **forza**: ripetute lunghe (6 × 1,6 km → 2 × 4,8 km) a MP − ~6"/km;
  - **tempo a MP:** da 8 a 16 km continui;
  - **lungo** fino a 26 km.
- **Facili:** circa 40-75"/km più lenti di MP.
- **Per chi:** L2-L4 con **disponibilità di 6 giorni**; picco tipico 80-100 km.
- **Limiti:** poca esperienza del "muro" (il lungo è corto); impegno di tempo elevato.
- **Preset Myono:** 6 giorni; tetto del lungo = min(26 km, 30% del volume); tempo a MP crescente ogni settimana.

### 8.5 Renato Canova — Specificità e "imbuto"
- **Origine:** Italia, allenatore di decine di maratoneti e mezzofondisti di livello mondiale (Kenya, Etiopia, Qatar, Italia).
- **Principi:** la prestazione dipende dalla capacità di sostenere il ritmo gara a lungo (**estensione** della velocità specifica) più che dal VO2max. Le intensità si esprimono in **% della velocità di gara** e convergono verso il 100% man mano che la gara si avvicina (imbuto). È fondamentale la variazione del ritmo.
- **Periodi:** introduttivo (~3 settimane) → fondamentale (~8) → speciale (~6-8) → specifico (~6-8).
- **Schema percentuale (valori indicativi; variano con la distanza):**

| Area | % della velocità di gara | Funzione |
|---|---|---|
| Rigenerazione | < 75-80% | Recupero |
| Generale | 75-85% (+ forza e velocità generali) | Base |
| Fondamentale | 85-90% e 110-115% | Supporto aerobico e di velocità |
| Speciale | 90-95% ("estensione") e 105-110% ("intensità") | Ponte verso il ritmo gara |
| Specifico | 95-105% | Ritmo gara |

- **Esempi per la maratona** (L4-L5):
  - fase fondamentale: lunghi da 30-40 km all'85-90% di MP;
  - fase speciale: lunghi veloci al 90-95% di MP e ripetute di 1-2 km al 103-105% di MP;
  - fase specifica: 2 × 10-15 km al 100-102% di MP, **alternati** (1 km al 103-105% e 1 km al 90%);
  - **blocchi speciali:** doppia seduta nello stesso giorno, es. mattina 15 km a MP + pomeriggio 10 × 1 km al 105%, con rifornimento.
- **Per chi:** L4-L5; versione semplificata ("Canova-lite") per L3: lunghi veloci al 90% di MP e blocchi a MP.
- **Limiti:** alto stress specifico; richiede grande base e molta esperienza.
- **Preset Myono:** sedute espresse in % del ritmo obiettivo; il lavoro specifico converge verso il 95-105% nelle ultime 8 settimane.

### 8.6 Scuola italiana (Arcelli e tradizione FIDAL) — terminologia e ancoraggio alla soglia
- Enrico Arcelli (medico e fisiologo dello sport) ha diffuso in Italia l'uso della **soglia anaerobica** come riferimento e una terminologia oggi standard tra gli amatori italiani. Per comunicare con l'utente italiano conviene usare questi termini:

| Termine italiano | Zona | Descrizione |
|---|---|---|
| Rigenerante / defaticante | Z1 | Molto lento |
| Corsa lenta / fondo lento (FL) | Z2 | Conversazionale |
| Lungo / lunghissimo | Z2 (± Z3) | Lunghissimo = 30-40 km per i maratoneti |
| Fondo medio (FM) / corsa media | Z3 | Ritmo maratona o poco più veloce per molti amatori |
| Fondo veloce / corto veloce (FV) | Z4 | 6-12 km vicino alla soglia |
| Progressivo | Z2 → Z4 | In accelerazione |
| Ripetute lunghe (1000-3000 m) | Z4-Z5 | — |
| Ripetute brevi (100-600 m) | Z5-Z6 | — |
| Variazioni di ritmo, fartlek | Z2 ↔ Z5 | — |
| Allunghi | Z6-Z7 | — |
| Andature | Tecnica | Skip, calciata, corsa balzata |
| Salite, circuito | Forza | — |

- **Preset Myono:** nomi delle sedute in italiano con riferimento alla zona tra parentesi (es. "Fondo medio — Z3").

### 8.7 Allenamento polarizzato (Stephen Seiler)
- **Principi:** gli atleti di resistenza d'élite passano circa l'80% delle sedute (e del tempo) sotto LT1 e circa il 15-20% sopra LT2, con poco tempo tra le due soglie (Zona 2 del modello a 3 zone). Si conta per **obiettivo della seduta** ("session goal"): una seduta di ripetute vale come "dura" per intero.
- **TID tipica (tempo):** Zona 1 ~75-80%, Zona 2 ~0-10%, Zona 3 ~15-20%. Tipicamente due sedute dure a settimana.
- **Esempi di sedute dure:** 4-6 × 4' in Z5; 4 × 8' (r 2') a circa 90% FCmax; 30/30.
- **Evidenze:** Stöggl & Sperlich (2014) hanno trovato miglioramenti superiori con il polarizzato in atleti allenati, su 9 settimane. Le meta-analisi successive mostrano differenze piccole o assenti nei non-élite. In amatori dei 10 km (Muñoz et al., 2014) i miglioramenti sono stati simili o leggermente a favore del polarizzato.
- **Per chi:** tutti i livelli; molto adatto a chi ha **poco tempo** (2 sedute dure + facili veri).
- **Preset Myono:** facili con tetto di FC rigido; 2 sedute in Z5 (o 1 Z5 + 1 Z4 nelle fasi specifiche di mezza e maratona).

### 8.8 80/20 Running (Matt Fitzgerald)
- Versione divulgativa del polarizzato: **80% del tempo a bassa intensità** (sotto VT1) e 20% tra moderata e alta.
- Zone basate su LTHR, con due "zone grigie" (X e Y) da evitare.
- **Preset Myono:** controllo automatico settimanale del rapporto 80/20 sul tempo; avviso se i facili scivolano in Z3.

### 8.9 Modello piramidale
- **TID:** la maggior parte in Zona 1, una quota intermedia in Zona 2 (soglia, MP), una piccola in Zona 3. Es. 75-80 / 15-20 / 5%.
- **Evidenze:** è la distribuzione più frequente nei corridori di fondo d'élite (revisione sistematica di Casado et al., 2022), spesso piramidale in preparazione e più polarizzata vicino alle gare.
- **Per chi:** mezza e maratona (dove soglia e MP sono specifici).
- **Preset Myono:** default per mezza e maratona da L3.

### 8.10 Metodo norvegese (doppia soglia) e "Norwegian singles"
- **Origine:** Marius Bakken (anni 2000, allenamento guidato dal lattato), poi la famiglia Ingebrigtsen (Gjert, Jakob, Henrik, Filip).
- **Principi:** massimizzare il volume di lavoro a soglia **controllando il lattato** (sotto ~4 mmol/L) per accumulare molto stimolo con poca fatica; i facili sono davvero lenti.
- **Settimana tipo dell'élite:**
  - due giorni con doppia soglia (mattina ~2-3 mmol/L, pomeriggio ~3-4 mmol/L);
  - una seduta "X-factor" il sabato (es. 20 × 200 m in salita);
  - lungo facile la domenica;
  - volume 150-180 km; soglia ≈ 20-25% del volume;
  - pochissimo VO2max "puro".
- **Per chi:** L5 con lattatometro e grandi volumi.
- **"Norwegian singles" (versione amatoriale):** 3 sedute **sotto-soglia** a settimana, singole e non consecutive (§5.3.9), più facili e lungo; niente ripetute di VO2max fino alle ultime 6-8 settimane. Molto diffusa dal 2023 tramite comunità online; le evidenze sono aneddotiche ma la logica è coerente con la ricerca sulla soglia.
  - **Per chi:** L3-L4 costanti, 50-110 km a settimana.
- **Preset Myono:** "Sotto-soglia ×3": intensità al 92-97% di vS (o 2-3 mmol/L, o 85-90% FCmax, RPE 6); controllo che la somma sia ≤ 25% del volume.

### 8.11 Metodo MAF (Phil Maffetone)
- **Formula:** `FC MAF = 180 − età`, poi si aggiusta:
  - **−10** se si sta recuperando da una malattia grave, da un intervento o si assumono farmaci cronici;
  - **−5** se infortunato, in regressione, con raffreddori o allergie frequenti, asma, o allenamento incostante;
  - **0** se ci si allena con costanza da 2 anni senza problemi;
  - **+5** se ci si allena da oltre 2 anni con progressi e gare.
- **Principi:** periodo di base di 3-6 mesi **esclusivamente sotto la FC MAF**; test MAF mensile (§4.3); introduzione della qualità solo quando il passo MAF smette di migliorare.
- **Per chi:** principianti, chi rientra, chi corre sempre troppo forte, chi cerca la salute.
- **Limiti:** la formula non è individualizzata (per alcuni la FC MAF è molto sotto LT1 e costringe a camminare); manca la velocità.
- **Preset Myono:** usare la FC MAF come **tetto per i facili**. Se è nota la FC a LT1, usare il valore più alto tra FC MAF e FC_LT1 − 5 bpm.

### 8.12 Corsa-cammino di Jeff Galloway
- **Principi:** pause di cammino programmate fin dall'inizio, per ridurre fatica e rischio e consentire distanze lunghe anche ai principianti.
- **Rapporti indicativi (corsa / cammino):**

| Passo di corsa | Rapporto |
|---|---|
| ~5:00/km | 4-5' / 30" |
| ~6:00/km | 3-4' / 30" |
| ~7:00/km | 2' / 30" |
| ~8:00/km | 1' / 30" |
| > 9:00/km | 30" / 30" |

- **Per chi:** L0-L2, over 60, sovrappeso, rientro da infortunio, chi vuole "finire" una maratona.
- **Preset Myono:** rapporto configurabile per seduta e per gara; progressione verso la corsa continua (§6.8) se l'obiettivo lo richiede.

### 8.13 Approccio keniano / est-africano (es. scuola di Gabriele Rosa a Iten)
- **Principi:** allenamento di gruppo, spesso due uscite al giorno, quota 2000-2400 m, sterrati. Corse **progressive** (partenza molto lenta, chiusura forte), giorni duri molto duri e facili molto facili.
- **Settimana tipo:**
  - martedì: pista (es. 10-15 × 400-1000 m);
  - giovedì: fartlek (es. 20-30 × 1'/1');
  - sabato: lungo progressivo (25-40 km).
- **Per chi:** ispirazione per L3-L5. Fartlek keniano e progressivi sono ottimi per tutti.
- **Preset Myono:** inserire il progressivo come variante del lungo e il fartlek 1'/1' come seduta di qualità.

### 8.14 Greg McMillan — Tipi di corridore
- **Principi:** zone di **resistenza** (Endurance: recupero, facile, lungo), **stamina** (tempo, cruise, steady), **velocità** (VO2max) e **sprint**. Le sedute si adattano al **tipo di corridore**: "velocista", "resistente" o "misto". Il tipo si ricava dal confronto tra prestazioni su distanze brevi e lunghe.
- **Preset Myono:** usare il confronto tra VDOT da 5 km e da mezza (§2.7) per classificare il tipo. Al "velocista" si dà più stamina e lunghi; al "resistente" più velocità.

### 8.15 Sistema multi-ritmo (Frank Horwill, Sebastian Coe)
- **Principi:** il mezzofondista allena **tutti i ritmi delle distanze vicine** (es. per i 1500 m: ritmi 400, 800, 1500, 3000, 5000) a rotazione durante l'anno, cambiando solo l'enfasi.
- **Per chi:** 800 m - 5 km, giovani e master che amano la varietà.
- **Preset Myono:** per gli obiettivi sui 5 km da L3, rotazione di ripetute a ritmo 1500 / 3000 / 5000 / 10000.

### 8.16 Protocolli di allenamento intervallato ad alta intensità (HIIT)
| Protocollo | Struttura | Uso |
|---|---|---|
| **Billat 30/30** | 30" alla VAM / 30" di corsetta, 2-3 serie × 6-12 | Più tempo vicino al VO2max |
| **Helgerud 4 × 4** | 4 × 4' al 90-95% FCmax, 3' di recupero attivo al ~70% | Salute e principianti evoluti: grande efficacia sul VO2max |
| **Intervalli di Seiler** | 4 × 8' a ~90% FCmax, 2' di recupero | Polarizzato |
| **Classificazione di Buchheit & Laursen** | Sedute classificate per bersaglio (aerobico, anaerobico, neuromuscolare) | Utile per scegliere tra ripetute corte e lunghe |

### 8.17 "Zona 2" e base aerobica (San Millán e altri)
- Molto lavoro a intensità ≈ LT1 per lo sviluppo mitocondriale e l'ossidazione dei grassi.
- Attenzione al **nome**: "Zona 2" coincide con la Z2 di questo documento solo nei modelli a 5 zone; nel modello a 3 zone di Seiler, "Zona 2" significa tra LT1 e LT2.
- **Preset Myono:** sinonimo di fondo lento con tetto a LT1. Usare sempre l'etichetta della zona di Myono.

### 8.18 Metodi storici (contesto)
- **Gerschler e Reindell** (Friburgo, anni '30-'50): interval training. Ripetute di 30-70" fino a FC ~180 e recupero finché la FC scende a ~120-125 (entro 90").
- **Emil Zátopek:** enormi volumi di ripetute (es. 50-100 × 400 m).
- **Mihály Iglói:** serie di ripetute brevi ad alto volume.
- **Percy Cerutty:** corsa naturale, dune, forza.
- **Bill Bowerman** (Oregon): principio **duro/facile** e individualizzazione; base di tutta la pianificazione moderna.

### 8.19 Tabella comparativa

| Filosofia | Volume | TID | Sedute chiave | Punti di forza | Limiti | Livelli |
|---|---|---|---|---|---|---|
| Lydiard | Molto alto | Piramidale | Base lunga, salite, pista | Base solida | Lungo, poco flessibile | L2-L5 |
| Daniels | Variabile | Piramidale / polarizzato | E/M/T/I/R, 2Q | Precisione, sicurezza | Rigido senza autoregolazione | L1-L5 |
| Pfitzinger | Medio-alto | Piramidale | Medio-lungo, soglia, MP | Resistenza da maratona | Volumi impegnativi | L3-L5 |
| Hansons | Medio, uniforme | Piramidale (molto MP) | SOS ×3, lungo corto | Fatica cumulativa | 6 giorni obbligatori | L2-L4 |
| Canova | Alto | Specificità (vicino al ritmo gara) | Lunghi veloci, alternati, blocchi | Prestazione d'élite | Complesso, stressante | L4-L5 |
| Polarizzato / 80-20 | Qualsiasi | 80/0-10/20 | 2 sedute in Z5 | Semplice, efficace col poco tempo | Poco specifico per la maratona | L1-L5 |
| Piramidale | Medio-alto | 75-80/15-20/5 | Soglia, MP | Specifico per mezza e maratona | Rischio di "zona grigia" | L2-L5 |
| Norvegese (doppia) | Molto alto | Soglia controllata | Doppia soglia | Molto volume di qualità | Richiede lattato e volume | L5 |
| Norwegian singles | Medio | Sotto-soglia ×3 | 3 sotto-soglia | Progressi costanti, poca fatica | Poca velocità specifica | L3-L4 |
| MAF | Basso-medio | ~100% sotto MAF in base | Test MAF | Prudente, semplice | Poco individualizzato | L0-L2 |
| Galloway | Basso | Facile | Corsa-cammino | Accessibile | Non per la prestazione | L0-L2 |
| Keniano | Alto | Piramidale | Progressivi, fartlek | Varietà, gruppo | Volumi alti | L3-L5 |

### 8.20 Come scegliere la filosofia di default (logica per Myono)

| Situazione | Preset consigliato |
|---|---|
| L0 | Corsa-cammino (§6.8) + tetto di FC MAF/Z2 |
| L1 | Base aerobica (Daniels fase I) + fartlek leggero; polarizzato semplificato |
| L2, ≤ 4 giorni | Polarizzato / 80-20 con una seduta di qualità + lungo |
| L2-L3, obiettivo 5-10 km | Daniels (fasi I-IV) oppure multi-ritmo (L3) |
| L3, mezza o maratona | Piramidale Daniels/Pfitzinger; alternativa Norwegian singles |
| L3-L4, 6 giorni disponibili, maratona | Hansons |
| L4-L5, maratona | Pfitzinger oppure Canova-lite |
| L5 | Canova, oppure norvegese con lattato |
| Infortuni frequenti o master | Polarizzato con 2:1, cross-training, molta forza |
| L'utente sceglie esplicitamente un metodo | Rispettarlo entro i vincoli di sicurezza (§14.4) |

---

## 9. CONDIZIONI E FATTORI ESTERNI

### 9.1 Caldo e umidità: correzione del passo
Metodo di Mark Hadley (somma di temperatura e punto di rugiada), convertito in gradi Celsius: **S = temperatura (°C) + punto di rugiada (°C)**.

| S (°C) | Rallentamento del passo per corsa continua | Note |
|---|---|---|
| ≤ 20 | 0% | Condizioni ideali |
| 20-31 | 0-1% | |
| 31-37 | 1-2% | |
| 37-42 | 2-3% | |
| 42-48 | 3-4,5% | Esempio: 25 °C con rugiada a 18 °C → S = 43 |
| 48-53 | 4,5-6% | |
| 53-59 | 6-8% | |
| 59-64 | 8-10% | |
| > 64 | Corsa intensa sconsigliata | Solo facile e breve, oppure al chiuso |

- Per le **ripetute** applicare circa **metà** della correzione.
- Con il caldo, guidare i facili con **FC e RPE**, non con il passo.
- **Temperatura ottimale per la maratona:** circa 4-10 °C. Le prestazioni peggiorano progressivamente all'aumentare del WBGT, di più per i corridori lenti (Ely et al., 2007).

### 9.2 Rischio da calore e acclimatazione
- **Bandiere WBGT** (indice che combina temperatura, umidità e radiazione; indicative, da linee guida ACSM):

| WBGT | Rischio | Indicazione |
|---|---|---|
| < 10 °C | Basso | — |
| 10-18 °C | Basso-moderato | — |
| 18-23 °C | Moderato | Ridurre l'intensità |
| 23-28 °C | Alto | Solo facile; i non acclimatati evitino la qualità |
| > 28 °C | Estremo | Annullare sedute intense e gare per i non acclimatati |

- **Acclimatazione:** 7-14 giorni con 60-90' al giorno al caldo (inizialmente a intensità ridotta). Esiste anche il metodo passivo: bagno caldo a circa 40 °C per 30-40' dopo l'allenamento, per 6 giorni.
- **Tasso di sudorazione:** `(peso_pre − peso_post + liquidi bevuti − urine) / ore`. Si usa per pianificare l'idratazione (§12.5).
- **Segnali di colpo di calore** (stop immediato e soccorso): confusione, barcollamento, brividi con caldo, nausea e vomito, cefalea forte, interruzione della sudorazione.
- **Orari:** con il caldo, all'alba o la sera. Per la qualità preferire il tapis roulant con ventilatore.

### 9.3 Freddo
- Fino a circa −10 °C la corsa è possibile con un abbigliamento a strati. Sotto i −15/−20 °C di temperatura percepita (wind chill) aumenta il rischio di congelamento: ridurre la durata e coprire le estremità.
- L'aria molto fredda e secca può causare broncospasmo: ridurre l'intensità e riscaldarsi al chiuso.
- **Ghiaccio:** passare al tapis roulant o al cross-training. Nessuna qualità su fondo scivoloso.

### 9.4 Salite, discese e passo corretto per la pendenza (GAP)
- **Regola pratica (euristica):**
  - in **salita** ogni +1% di pendenza costa circa **+2,5-3,5% di tempo** (≈ +7-9"/km a un passo di 5:00/km);
  - in **discesa** ogni −1% fa guadagnare circa 1,5-2%, fino a circa −8/−10%: oltre, la discesa diventa frenante e traumatica.
- In salita e su terreni misti **prescrivere a sforzo** (RPE/FC) o a potenza, non a passo.
- **Trail:** `km-sforzo = km + D+/100` (convenzione ITRA: ogni 100 m di dislivello positivo valgono circa 1 km piano).
  - Con pendenze sopra il 15-20%, la camminata veloce ("power hiking") è spesso più efficiente della corsa.
- **Discese:** generano dolore muscolare a insorgenza ritardata (DOMS) per il carico eccentrico. Una sola esposizione già protegge in parte (effetto della seduta ripetuta). Per gare in discesa (es. maratone con dislivello negativo) inserire discese progressive nelle 4-8 settimane precedenti.

### 9.5 Altitudine
- Il VO2max cala di circa il **6-7% ogni 1000 m** sopra il livello del mare negli atleti allenati (Wehrlin & Hallén, 2006).

| Quota | Correzione dei ritmi E/M/T/I continui (euristica) | Ritmi R e sprint |
|---|---|---|
| < 1000 m | 0% | Invariati |
| 1000-1500 m | +1-2% | Invariati, recuperi più lunghi |
| 1500-2000 m | +2-4% | Invariati, recuperi più lunghi |
| 2000-2500 m | +4-7% | Invariati, recuperi più lunghi |
| > 2500 m | +7-10%; usare RPE e FC | Invariati, recuperi più lunghi |

- **Primi 3-7 giorni in quota:** intensità ridotta, idratazione, ferro adeguato (verifica medica della ferritina prima di uno stage).
- **"Vivere in alto, allenarsi in basso"** (Levine & Stray-Gundersen, 1997): circa 2000-2500 m per 3-4 settimane e ≥ 12-16 h al giorno. È un tema da L4-L5.
- **Gare in quota:** arrivare il giorno prima (entro 24 h), oppure acclimatarsi per almeno 2 settimane.

### 9.6 Vento
- Vento contrario moderato o forte: correre **a sforzo**, non a passo.
- Su un percorso di andata e ritorno, il guadagno col vento a favore non compensa la perdita col vento contrario.
- In gara, stare in scia riduce il costo energetico (in modo rilevante soprattutto a velocità alte).
- Nelle ripetute, se possibile usare tratti con vento laterale o a favore e accettare un passo più lento col vento contrario.

### 9.7 Superfici e terreni
| Superficie | Note |
|---|---|
| Strada | Prevedibile; è la superficie della maggior parte delle gare |
| Pista | Ideale per la qualità; per volumi alti di ripetute alternare il senso di marcia (corsie esterne) per ridurre le asimmetrie da curva |
| Sterrato e erba | Meno impatto, più lavoro di stabilità; ottimo per facili e fartlek |
| Trail | Lavoro propriocettivo e di forza, passo non confrontabile; adattamento graduale delle caviglie |
| Sabbia e neve | Molto faticose; brevi esposizioni |

- Più che la superficie in sé, conta il **cambio improvviso** (es. tutto il volume spostato di colpo su trail o pista): introdurre i cambi gradualmente.

### 9.8 Tapis roulant
- Impostare una **pendenza dell'1%** per approssimare il costo energetico della corsa all'aperto (Jones & Doust, 1996; valido soprattutto sopra i 10-11 km/h).
- La calibrazione varia tra macchine: usare RPE e FC come controllo.
- È utile per caldo estremo, ghiaccio, sicurezza, ripetute a ritmo esatto e salite controllate. Non allena le discese.

### 9.9 Scarpe
- **Scarpe con piastra e schiume avanzate ("super shoes"):** in media migliorano l'economia di corsa di circa il 4% (Hoogkamer et al., 2018), con una forte variabilità individuale. Usarle per gare e sedute chiave, con un adattamento graduale: sono stati segnalati carichi diversi su polpacci, tendine d'Achille e piede.
- **Rotazione** di più modelli: associata a un rischio di infortunio più basso (Malisoux et al., 2015).
- **Transizione a scarpe minimaliste o a drop basso:** molto graduale, nell'arco di mesi.
- **Sostituzione:** la regola dei 500-800 km ha evidenze deboli; contano l'usura visibile e il comfort.
- Il **comfort** percepito è un buon criterio di scelta.

### 9.10 Inquinamento atmosferico
- Indice di qualità dell'aria (AQI) > 100: attenzione per le persone sensibili (asma).
- AQI > 150: solo facile, oppure al chiuso.
- AQI > 200: evitare la corsa all'aperto.
- L'ozono raggiunge il picco nel pomeriggio estivo: meglio la mattina. Preferire parchi e strade lontane dal traffico.

### 9.11 Orari, viaggi, digiuno
- La prestazione è spesso leggermente migliore nel tardo pomeriggio, ma conta di più la **costanza** dell'orario e la simulazione dell'orario di gara nelle ultime settimane (spesso al mattino).
- **Jet lag:** circa 1 giorno di adattamento per fuso orario (più difficile verso est). Pianificare facili nei primi giorni.
- **Digiuno religioso o intermittente:** ridurre l'intensità; programmare la qualità dopo il pasto; attenzione all'idratazione.

### 9.12 Gravidanza e post-parto
- **Gravidanza** (ACOG 2020):
  - con una gravidanza senza complicazioni e il via libera medico, chi già correva può continuare a intensità moderata (talk test, RPE ≤ 5-6), evitando surriscaldamento e disidratazione;
  - obiettivo generale ≥ 150' a settimana di attività moderata;
  - **segnali di stop:** perdite di sangue, contrazioni regolari, perdita di liquido, vertigini, dolore toracico, dolore o gonfiore al polpaccio, cefalea, affanno prima dello sforzo;
  - **mai** programmi orientati alla prestazione o test massimali.
- **Post-parto** (linee guida di Goom, Donnelly & Brockwell, 2019):
  - di norma il ritorno alla corsa non avviene prima di circa 12 settimane dal parto, dopo una valutazione del pavimento pelvico;
  - test di carico prima di riprendere: camminata di 30', equilibrio su una gamba per 10", 10 squat su una gamba per lato, corsa sul posto per 1', 10 balzi in avanti, 10 saltelli per gamba, 10 "running man" su una gamba;
  - progressione con la corsa-cammino (§6.8);
  - durante l'allattamento: attenzione all'apporto energetico e al sonno.

### 9.13 Ciclo mestruale e RED-S
- Le evidenze per una periodizzazione sistematica sul ciclo sono deboli: effetti in media trascurabili, con una possibile lieve riduzione nella fase follicolare precoce (McNulty et al., 2020).
- Approccio consigliato: **registrare i sintomi** e adattare in modo individuale (es. scambiare una seduta dura con una facile nei giorni con sintomi forti).
- **RED-S** (bassa disponibilità energetica; consenso CIO 2023). Segnali: assenza del ciclo da 3 mesi o più, fratture da stress ricorrenti, calo di peso non voluto, stanchezza cronica, umore basso, malattie frequenti, calo delle prestazioni.
  - **Inviare al medico.** Non aumentare il carico.
  - Il modello **non prescrive mai diete dimagranti** né obiettivi di peso.

### 9.14 Malattia
- **"Neck check":** con sintomi solo sopra il collo (naso chiuso, lieve mal di gola) è possibile una corsa facile e breve. Con sintomi sotto il collo (febbre, tosse profonda, dolori muscolari diffusi, sintomi gastrointestinali): **niente allenamento**.
- **Febbre:** riprendere solo dopo 24-48 h senza febbre (e senza antipiretici), con 2-3 giorni di soli facili.
- **Euristica:** circa 2 giorni di rientro graduale per ogni giorno di febbre.
- **Dopo malattie virali importanti, o con dolore toracico, palpitazioni o affanno anomalo al rientro:** valutazione medica prima di riprendere la qualità (rischio di miocardite).
---

## 10. METRICHE E MONITORAGGIO DEL CARICO

### 10.1 Carico esterno (che cosa si è fatto)
| Metrica | Uso | Note |
|---|---|---|
| Distanza, durata | Volume | Per L0-L1 e trail meglio la durata |
| Passo medio e per giro | Intensità | Su terreni misti usare GAP o NGP |
| GAP / NGP (passo corretto per la pendenza) | Intensità reale in salita | §9.4 |
| Dislivello (D+, D−) | Carico del trail; carico eccentrico | Progressione del D+ settimanale ≤ 10-15% |
| Cadenza (passi al minuto) | Tecnica e carico | Valori tipici 160-185, crescono con la velocità; +5-10% riduce il carico su ginocchio e anca (Heiderscheit 2011). Non imporre "180" a tutti |
| Tempo di contatto, oscillazione verticale, lunghezza del passo | Tecnica | Da usare come tendenza individuale, non per prescrivere |
| Potenza (W, W/kg) | Intensità istantanea | §3.6 |

### 10.2 Carico interno (quanto è costato)
| Metrica | Formula / uso |
|---|---|
| **Tempo per zona** | Distribuzione dell'intensità (§7.6) |
| **sRPE** (Foster) | RPE × minuti. È robusto, economico e funziona per ogni attività, cross-training compreso |
| **TRIMP di Banister** | `durata(min) × ΔFC × 0,64 × e^(1,92 × ΔFC)` per gli uomini; `0,86 × e^(1,67 × ΔFC)` per le donne; con `ΔFC = (FCmedia − FCrip) / (FCmax − FCrip)` |
| **TRIMP di Edwards** | Somma dei minuti in 5 zone di FC (50-60% FCmax ×1, 60-70% ×2, 70-80% ×3, 80-90% ×4, 90-100% ×5) |
| **rTSS** (passo) | `ore × IF² × 100`, con `IF = NGP / passo di soglia` (calcolato sulle velocità). 1 h a soglia = 100 |
| **hrTSS** | Analogo, basato su LTHR |
| **Lattato** | Controllo dell'intensità della soglia (§8.10) |

### 10.3 Modelli di carico (forma, fatica, rischio)
| Modello | Formula | Interpretazione (indicativa) |
|---|---|---|
| **CTL** ("fitness", 42 giorni) | `CTL_oggi = CTL_ieri + (TSS_oggi − CTL_ieri) / 42` | Crescita sostenibile: circa +3-5 punti/settimana (L1-L3), +5-7 (L4-L5) **(euristica)** |
| **ATL** ("fatica", 7 giorni) | `ATL_oggi = ATL_ieri + (TSS_oggi − ATL_ieri) / 7` | — |
| **TSB** ("forma") | `TSB = CTL_ieri − ATL_ieri` | Da −10 a −30: allenamento produttivo · sotto −30: rischio di sovraccarico · da +5 a +20: pronto per una gara A |
| **ACWR** (rapporto di carico acuto/cronico, EWMA) | Media esponenziale a 7 giorni (λ = 0,25) divisa per quella a 28 giorni (λ ≈ 0,069) | 0,8-1,3: zona tipica · 1,3-1,5: attenzione · > 1,5: ridurre · < 0,8: sottocarico (se non è scarico o taper). **Usalo solo come segnale "morbido":** il modello è stato criticato (Impellizzeri et al., 2020) |
| **Monotonia** (Foster) | Media del carico giornaliero / deviazione standard (settimana) | > 2,0: troppo uniforme, variare |
| **Strain** | Carico settimanale × monotonia | Picchi associati a malattie e sovrallenamento |
| **Picco della singola seduta** | Distanza della seduta / lungo massimo degli ultimi 30 giorni | > 1,10: rischio aumentato (Frandsen 2025) |
| **Variazione settimanale** | Volume della settimana / volume della settimana precedente | > 1,10 ripetuto: attenzione; > 1,30 in 2 settimane: da evitare |

### 10.4 Prontezza e recupero (wellness)
| Indicatore | Metodo | Soglia di allarme (euristica) | Azione |
|---|---|---|---|
| **HRV** (lnRMSSD) | Misura ogni mattina; media mobile di 7 giorni confrontata con la media di 60 giorni | Media di 7 giorni sotto la fascia normale (media di 60 giorni − 0,5 deviazioni standard), oppure 2-3 giorni consecutivi bassi | Sostituire la qualità con un facile. Se si associa a sintomi: riposo |
| **FC a riposo** | Ogni mattina | +5 bpm sulla media di 7 giorni: attenzione · +8-10 bpm: facile o riposo | Idem |
| **Sonno** | Ore e qualità (1-5) | < 6 h per 2 o più notti | La qualità diventa facile |
| **Questionario di Hooper** | Fatica, stress, dolori muscolari, sonno, ciascuno da 1 a 7 | Una voce ≥ 6, oppure un totale ≥ +25% sul proprio basale | Ridurre il carico del giorno |
| **Dolore** | Scala 0-10, sede | ≥ 3/10, oppure dolore che cambia la corsa | §11.4 |
| **Motivazione e umore** | 1-5 | Calo persistente > 1-2 settimane | Possibile sovraccarico: §11.7 |

L'HRV molto **sopra** la norma per più giorni, insieme a fatica, può anch'esso indicare un sovraccarico. Va sempre interpretata insieme agli altri indicatori.

### 10.5 Indicatori di progresso
| Indicatore | Calcolo | Che cosa indica |
|---|---|---|
| VDOT nel tempo | Da gare e test | Prestazione |
| **Efficiency Factor (EF)** | Velocità (m/min) / FC media, su facili comparabili | Aumenta con il miglioramento aerobico |
| Passo a FC fissa | Es. passo a 145 bpm, oppure test MAF | Base aerobica |
| **Disaccoppiamento aerobico** | §4.3 (C5) | Resistenza sulla durata |
| CS e D′ | §4.1 | Soglia e capacità anaerobica |
| Completamento delle sedute | % di sedute completate come previsto | Aderenza e adeguatezza del piano |
| Age grading | Tabelle WMA | Confronto equo tra età e sessi |

### 10.6 Cruscotto minimo per Myono
- **Ogni giorno:** sRPE di ogni seduta; dolore 0-10; sonno; FC a riposo / HRV se disponibili.
- **Ogni settimana:** volume, variazione %, lungo / massimo a 30 giorni, % del tempo in Z1-Z2, numero di sedute dure, ACWR, monotonia, CTL/ATL/TSB.
- **Ogni 4-8 settimane:** test o gara → VDOT e zone aggiornate.

---

## 11. REGOLE DI ADATTAMENTO (AUTOREGOLAZIONE)

### 11.1 Sedute saltate
| Situazione | Azione |
|---|---|
| Un facile saltato | Ignorare; non recuperarlo |
| Una seduta chiave saltata | Spostarla se mancano ≥ 48 h alla prossima seduta dura e il lungo non è nelle 24 h successive. Altrimenti saltarla; non concentrare mai due sedute dure |
| Lungo saltato | Spostarlo nei 2-3 giorni successivi se possibile, eliminando la seduta dura più vicina. Altrimenti saltarlo e non allungare il successivo oltre la regola del 110% |
| 3-6 giorni saltati (senza malattia) | Riprendere dalla settimana prevista al ~90% del volume, senza recuperi |
| ≥ 7 giorni | Tabella di rientro (§6.7); ricalcolare il piano. Se la gara è vicina, rivedere l'obiettivo |

### 11.2 Risposta alle sedute
| Segnale | Azione |
|---|---|
| RPE ≥ target + 2, oppure ritmi non tenuti, in 2 sedute di qualità consecutive (senza cause esterne) | Settimana più leggera (−20-30%); poi −1 VDOT se il problema persiste |
| RPE ≤ target − 2 e FC più bassa del solito per 3 sedute dello stesso tipo, e almeno 4 settimane dall'ultimo aggiornamento | +1 VDOT (§6.5) |
| Facili con FC in deriva verso Z3 | Rallentare il passo dei facili; ricordare il tetto di FC |
| Disaccoppiamento > 5-10% nei lunghi | Più volume in Z2 e lunghi più graduali prima di aggiungere MP |
| Gara o test con un risultato nuovo | Ricalcolare il VDOT e tutte le zone dalla settimana successiva |

### 11.3 Prontezza e fatica
| Segnale | Azione |
|---|---|
| HRV bassa o FC a riposo alta (§10.4) senza sintomi | La qualità del giorno diventa facile (o si sposta di 24-48 h) |
| Stessi segnali con sintomi (gola, febbre, dolori) | Riposo; regole per la malattia (§9.14) |
| Sonno < 6 h per 2 o più notti, oppure stress molto alto | Ridurre la qualità; mantenere un volume facile moderato |
| TSB < −30, oppure ACWR > 1,5 | Inserire 3-5 giorni facili o anticipare lo scarico |
| Monotonia > 2 | Differenziare di più i giorni (facili più facili, duri più specifici) |

### 11.4 Dolore e infortuni (il modello non diagnostica)
**Scala del dolore durante e dopo la corsa:**

| Dolore | Indicazione |
|---|---|
| **1-2/10** | Accettabile se non aumenta durante la corsa e torna al livello di base entro la mattina dopo |
| **3-5/10**, stabile | Ridurre volume e intensità (−30-50%), evitare salite, discese e velocità; monitorare per 3-5 giorni; se non migliora, consultare un professionista |
| **≥ 6/10**, oppure dolore che altera la corsa, che aumenta correndo o che peggiora il giorno dopo | Stop alla corsa; cross-training senza dolore; **valutazione di un medico o fisioterapista** |

Le fasce sono quelle della palestra e dell'app, per tutte le discipline (Luca, 21/12; `CORE.md` §8): fino al 21/12 qui
erano 0-2, 3-4 e ≥ 5.

**Bandiere rosse ossee** (sospetta frattura da stress), con stop immediato e invio al medico:
- dolore localizzato e puntiforme su un osso (tibia, metatarsi, collo del femore, bacino, navicolare);
- dolore all'impatto o al saltello;
- dolore notturno o a riposo.

Il dolore all'inguine profondo è particolarmente importante (collo del femore).

**Tendinopatie** (Achille, rotuleo): un dolore lieve durante il carico può essere accettabile nei programmi di riabilitazione, ma il percorso va gestito da un professionista (modello di monitoraggio del dolore di Silbernagel).

**Adattamenti del piano durante un fastidio** (in attesa della valutazione):
- sostituire le sedute con aqua jogging, ellittica o bici;
- mantenere la forza della parte non coinvolta;
- non correre "attraverso" il dolore.

**Dopo il via libera:** criteri di rientro (§4.5), poi corsa-cammino e progressione del 2:1.

### 11.5 Ambiente
Applicare automaticamente le correzioni per il caldo (§9.1), la quota (§9.5) e le salite (§9.4). Con ghiaccio o allerte meteo, proporre tapis roulant o cross-training.

### 11.6 Revisione dell'obiettivo a metà ciclo
- Dopo il test di metà piano:
  - se il VDOT è salito oltre le attese → aggiornare i ritmi e proporre un obiettivo più ambizioso (con cautela);
  - se il VDOT è invariato o in calo → verificare aderenza, sonno, carico e malattie, e proporre un obiettivo adeguato.
- **Sotto le 4 settimane dalla gara** l'obiettivo si cambia solo verso il basso, oppure si cambia la strategia di gara.

### 11.7 Sovraccarico e sovrallenamento
- **Overreaching funzionale:** fatica di pochi giorni dopo un blocco duro, seguita da una supercompensazione. È normale.
- **Overreaching non funzionale / sovrallenamento:** cali di prestazione per più di 2 settimane nonostante il riposo, stanchezza persistente, disturbi del sonno e dell'umore, malattie frequenti, FC a riposo alterata.
- **Azione:** 1-2 settimane solo facili e brevi, verifica di sonno e alimentazione (RED-S), consiglio di una visita medica se i sintomi persistono oltre 2-3 settimane.

---

## 12. LAVORI COMPLEMENTARI

### 12.1 Forza e pliometria
- **Evidenze:** l'allenamento di forza (pesante e pliometrico) migliora l'economia di corsa di circa il 2-8% e le prestazioni nelle prove a tempo, senza effetti negativi sulla resistenza (Balsalobre-Fernández 2016; Blagrove 2018). Probabilmente riduce anche il rischio di infortuni.

| Fase | Frequenza | Contenuto |
|---|---|---|
| Base | 2 volte/sett | Principianti: 2-3 serie × 8-12 a corpo libero o con carichi leggeri, poi progressione. Allenati: 3-5 serie × 3-6 ripetizioni pesanti (≥ 80-85% 1RM o 1-3 ripetizioni di riserva) + pliometria di base |
| Costruzione | 1-2 volte/sett | Mantenimento pesante + pliometria |
| Specifica | 1 volta/sett | Mantenimento con volume ridotto |
| Taper | 0-1 seduta leggera | Nessuna seduta pesante negli ultimi 7-10 giorni |

- **Esercizi chiave:**
  - squat o goblet squat;
  - stacco rumeno;
  - affondi e split squat bulgaro;
  - step-up;
  - **calf raise** a gamba tesa (gastrocnemio) e piegata (soleo), fondamentali per il tendine d'Achille;
  - hip thrust e ponte;
  - Copenhagen plank (adduttori);
  - core anti-rotazione (pallof press, plank).
- **Pliometria** (progressiva): pogo jumps, saltelli alla corda, skip, balzi alternati, salti in basso (drop jump: solo avanzati).
- **Posizionamento:**
  - stessa giornata delle sedute dure (corsa prima, forza dopo o la sera);
  - oppure dopo un facile;
  - mai forza pesante per le gambe nelle 24 h prima di una seduta chiave o del lungo.

### 12.2 Tecnica e andature
- **Andature:** skip basso (A), skip alto, skip B, calciata, corsa balzata, corsa calciata dietro, passo incrociato (carioca); 2 × 20-30 m ciascuna, 1-3 volte a settimana, prima della qualità.
- **Indicazioni utili:** postura alta, braccia rilassate, appoggio sotto il baricentro.
- **Non forzare un cambio di appoggio** (tallone/avampiede): un cambio brusco sposta il carico (es. dal ginocchio al polpaccio e al tendine d'Achille).
- **Cadenza:** con un passo troppo lungo o dolore al ginocchio, aumentare la cadenza del 5-10% in modo graduale.

### 12.3 Mobilità e stretching
- **Prima delle sedute:** mobilità dinamica (oscillazioni delle gambe, affondi in movimento, circonduzioni).
- **Stretching statico:** dopo la corsa o in sessioni separate. Gli allungamenti statici prolungati subito prima delle sedute veloci possono ridurre la potenza.
- Gli effetti dello stretching sulla prevenzione degli infortuni sono limitati: è facoltativo e da usare secondo le preferenze.

### 12.4 Cross-training
Vedi §5.3.20. Il carico si contabilizza con sRPE × minuti.

### 12.5 Nutrizione e idratazione essenziali (per pianificare lunghi e gare)
| Situazione | Indicazione (ACSM/IOC, valori generali) |
|---|---|
| Uscite < 60' | Nessun rifornimento necessario (acqua secondo la sete) |
| 60-150' | 30-60 g di carboidrati all'ora |
| > 2h30' (maratona per molti, ultra) | 60-90 g/h con miscela glucosio + fruttosio, **intestino allenato** nei lunghi |
| Liquidi | In genere 400-800 ml/h, secondo la sete e il tasso di sudorazione (§9.2). Evitare di aumentare di peso durante la gara (rischio di iponatriemia) |
| Sodio | Utile con sudorazioni abbondanti e in gare lunghe (circa 300-700 mg/h, individuale) |
| Pasto pre-gara | 1-4 g/kg di carboidrati, 1-4 h prima, alimenti noti |
| Carico di carboidrati (maratona; facoltativo per la mezza) | 10-12 g/kg al giorno per 36-48 h |
| Recupero rapido | Carboidrati circa 1-1,2 g/kg/h nelle prime ore + 0,3 g/kg di proteine |

- **Allenare il rifornimento:** almeno 4-6 lunghi con il rifornimento di gara nelle 8-10 settimane precedenti.
- **Il modello non prescrive diete né obiettivi di peso.** Per esigenze cliniche rimanda a un nutrizionista o dietista.

### 12.6 Sonno e recupero
- **Sonno:** 7-9 h (gli atleti con carichi alti spesso di più). I pisolini da 20-30' sono utili.
- **Recupero:** massaggi, compressione e foam roller hanno effetti modesti, prevalentemente sulla percezione. L'immersione in acqua fredda **subito dopo** la forza può ridurne gli adattamenti: meglio evitarla nelle fasi di costruzione della forza.
- **Giorni di riposo completo:** almeno 1 a settimana per L0-L3; per L4-L5 sono sufficienti giorni molto facili.

---

## 13. SPECIFICITÀ PER DISTANZA

### 13.1 5 km
- **Fisiologia:** circa 95-100% del VO2max; ritmo ≈ 104-109% di vS; durata 13-35'.
- **Sedute chiave:** VO2max (I), ripetute brevi (R), ripetute a ritmo 5 km; soglia come supporto; lungo di 60-90'.
- **Strategia di gara:** passo regolare; il primo km non più veloce del 2-3% rispetto al ritmo obiettivo; ultimo km in progressione.
- **Taper:** 5-7 giorni.

### 13.2 10 km
- **Fisiologia:** circa 90-95% del VO2max; ritmo ≈ 100-105% di vS.
- **Sedute chiave:** soglia (cruise intervals), VO2max, ripetute a ritmo 10 km (fino a 3 × 3 km); lungo di 75-100'.
- **Strategia:** passo regolare, primi 2 km controllati.
- **Taper:** 7-10 giorni.

### 13.3 Mezza maratona
- **Fisiologia:** circa 85-90% del VO2max; ritmo ≈ 96-100% di vS (appena sotto la soglia).
- **Sedute chiave:** soglia (continua e cruise), ritmo mezza (fino a 12-15 km continui per L4), lunghi di 1h40'-2h10' con finale veloce; VO2max come supporto.
- **Rifornimento:** facoltativo; 30-60 g di carboidrati se la gara dura oltre 75-90'.
- **Strategia:** passo regolare o leggera progressione negli ultimi 5 km.
- **Taper:** 10-14 giorni.

### 13.4 Maratona
- **Fisiologia:** circa 75-85% del VO2max; ritmo ≈ 93-96% di vS (dati di Daniels; gli amatori a basso volume rendono di meno, §2.7). Contano le riserve di glicogeno, l'economia e la durabilità (la capacità di mantenere il passo in condizioni di fatica).
- **Sedute chiave:**
  - lunghi fino a 30-35 km (massimo ~3 h);
  - lunghi con blocchi a MP;
  - medio-lungo a metà settimana (L3+);
  - soglia;
  - prove generali di rifornimento.
- **Gara di preparazione:** mezza maratona 4-6 settimane prima, per verificare il ritmo obiettivo (tempo di maratona ≈ tempo di mezza × 2,1-2,2 per gli amatori ben preparati, × 2,2-2,3 per chi ha poco volume; **euristica**).
- **Strategia:** passo regolare o leggero negative split; prima metà non più veloce di 1-2% rispetto all'obiettivo; rifornimento ogni 20-30' fin dall'inizio.
- **Taper:** 2-3 settimane; carico di carboidrati.
- **Recupero post-gara:** §7.9.

### 13.5 Ultra e trail
- **Fisiologia e priorità:** **tempo sulle gambe**, resistenza muscolare all'eccentrico, alimentazione in corsa, gestione del dislivello e camminata in salita.
- **Volume tipico per una 50 km:** 60-90 km/sett (L3-L4). Distanze superiori richiedono di più. Il dislivello positivo settimanale va progredito di ≤ 10-15% a settimana.
- **Sedute chiave:**
  - lunghi di 3-5 h su terreno simile alla gara;
  - **back-to-back** nel fine settimana;
  - salite lunghe in Z3-Z4;
  - power hiking;
  - discese controllate;
  - prove dell'attrezzatura e notturne.
- **Alimentazione:** 60-90 g/h di carboidrati (allenare l'intestino), sodio e liquidi secondo le condizioni.
- **Prescrizione:** a tempo e a sforzo; km-sforzo (§9.4).
- **Taper:** 2-3 settimane.
- **Recupero:** 3-6 settimane.

### 13.6 Mezzofondo (800-3000 m)
Fuori dallo scopo principale dell'app. Se richiesto, usare il sistema multi-ritmo (§8.15): più R, velocità e forza; volumi più bassi della maratona.
---

## 14. ALGORITMO DI GENERAZIONE DEL PIANO, SCHEMA DATI E CHECKLIST

### 14.1 Procedura passo per passo

**Passo 0 — Controllo di sicurezza.** Screening (§2.1). Con un segnale d'allarme: niente piano strutturato, invito al medico, al massimo una proposta di sola camminata.

**Passo 1 — Dati e metriche derivate.**
- `vol4w` = media km (o minuti) settimanali delle ultime 4 settimane.
- `freq` = uscite medie a settimana.
- `longMax30` = lungo più lungo negli ultimi 30 giorni.
- `costanza12w` = settimane con almeno 2 uscite sulle ultime 12.
- `VDOT` = dalla fonte più affidabile (§2.7), con le correzioni.

**Passo 2 — Classificazione.** L_perf, L_cap, L_exp e profilo di rischio (§2.5).

**Passo 3 — Obiettivo e tempo.**
1. Calcola le settimane disponibili `W` fino alla gara.
2. Verifica i prerequisiti (§7.3) e la fattibilità (§2.8).
3. Se `W` è minore della durata minima, oppure i prerequisiti mancano:
   - proponi un obiettivo alternativo (distanza più corta, "finire", data più lontana), oppure
   - prevedi un blocco di base prima del piano specifico.

**Passo 4 — Volume.**
- `vol_start = vol4w` (× 0,9 se la costanza è bassa).
- `vol_peak = min(tabella §7.4, 1,5 × vol_start (1,3 × con rischio alto), tetto dato dalla disponibilità di tempo)`.
- Distribuisci con la curva del §7.5 (3:1 o 2:1), con incrementi ≤ 10% e scarichi.

**Passo 5 — Fasi.** Ripartisci `W` secondo il §7.3 (base / costruzione / specifica / taper). Con poche settimane si comprime prima la base, mai il taper.

**Passo 6 — Microciclo.**
1. Scegli il template in base ai giorni disponibili e al livello (§7.7).
2. Posiziona il lungo nel giorno scelto dall'utente.
3. Posiziona le sedute dure a ≥ 48 h di distanza.
4. Inserisci forza e andature.

**Passo 7 — Sedute.** Per ogni settimana:
- scegli i tipi di seduta secondo la fase, la distanza e la filosofia (§5, §8);
- dimensiona il lavoro con i limiti del §6.3 e le scale del §6.4;
- il lungo segue il §6.2.

**Passo 8 — Intensità.** Per ogni blocco della seduta assegna:
- zona;
- intervallo di passo (dal VDOT, §3.4 o §15);
- intervallo di FC (FCmax/LTHR/FCR);
- RPE;
- potenza, se disponibile.

Applica le correzioni ambientali (§9). Nei facili e nei lunghi il passo è un **intervallo largo**, con il tetto di FC che ha la priorità.

**Passo 9 — Test e verifiche.** Inserisci test e gare B/C (§4.6).

**Passo 10 — Taper e gara.** Applica il §7.8. Aggiungi la strategia di gara (passo per segmento, rifornimento, riscaldamento) e il recupero post-gara (§7.9).

**Passo 11 — Validazione.** Applica la checklist (§14.4). Se una regola viene violata, correggi e ripeti la validazione.

**Passo 12 — Adattamento continuo.** Rivaluta ogni settimana con i dati reali (§10, §11) e rigenera le settimane future (non quelle passate).

### 14.2 Schema dati suggerito per l'output (JSON)

```json
{
  "athlete_snapshot": {
    "level_label": "L3",
    "level_detail": {"perf": "L3", "capacity": "L3", "experience": "L2", "risk": "medium"},
    "vdot": 44.5,
    "vdot_source": "race_10k_2026-11-02",
    "vdot_provisional": false,
    "threshold_pace_s_per_km": 282,
    "hr": {"max": 186, "rest": 52, "lthr": 168, "max_is_estimated": false},
    "start_weekly_km": 38,
    "longest_run_30d_km": 18
  },
  "goal": {
    "distance": "half_marathon",
    "date": "2027-03-21",
    "target_time_s": 6000,
    "feasibility": "realistic",
    "notes": "Ritmo obiettivo entro il 2% della forma attuale"
  },
  "plan": {
    "philosophy": "pyramidal_daniels",
    "weeks_total": 14,
    "phases": [
      {"name": "base", "weeks": [1, 2, 3, 4]},
      {"name": "build", "weeks": [5, 6, 7, 8, 9]},
      {"name": "specific", "weeks": [10, 11, 12]},
      {"name": "taper", "weeks": [13, 14]}
    ],
    "weeks": [
      {
        "week": 1,
        "type": "load",
        "target_km": 38,
        "target_minutes": 225,
        "intensity_distribution_target": {"z1_z2": 0.85, "z3_z4": 0.10, "z5_z7": 0.05},
        "sessions": [
          {
            "day": "tue",
            "type": "threshold_cruise",
            "title": "Ripetute a soglia",
            "purpose": "Alzare la velocità di soglia",
            "is_key": true,
            "steps": [
              {"kind": "warmup", "duration_s": 900, "zone": "Z2"},
              {"kind": "drills", "duration_s": 300},
              {"kind": "strides", "reps": 4, "duration_s": 20, "zone": "Z6", "recovery_s": 60},
              {"kind": "repeat", "reps": 4,
               "work": {"duration_s": 300, "zone": "Z4",
                        "pace_s_per_km": [278, 288], "hr_bpm": [160, 170], "rpe": [6, 7]},
               "recovery": {"duration_s": 60, "kind": "jog", "zone": "Z1"}},
              {"kind": "cooldown", "duration_s": 600, "zone": "Z1"}
            ],
            "estimated_km": 9.5,
            "estimated_load_srpe": 360,
            "environment_adjustments": [],
            "alternatives": ["4 × 1200 m a passo T", "20' continui a passo T"]
          }
        ]
      }
    ]
  },
  "rules_applied": ["long_run_cap_110pct", "deload_3to1", "max_2_hard_sessions"],
  "warnings": []
}
```

**Convenzioni dello schema:**
- tutti i passi in **secondi/km**, con intervallo [min, max];
- FC in bpm, con intervallo;
- durate in secondi, distanze in metri o km esplicitati;
- ogni seduta ha uno **scopo**, una **seduta chiave sì/no** e almeno un'**alternativa** (es. per maltempo o poco tempo).

### 14.3 Testo per l'utente (linee guida di stile)
- Per ogni seduta: nome in italiano + zona (es. "Corto veloce — Z4"), struttura, ritmo/FC/RPE, scopo in una frase.
- Per ogni settimana: obiettivo della settimana e indicazioni sul recupero.
- Tono incoraggiante e chiaro, senza gergo non spiegato. Ricordare che si può sempre convertire una seduta dura in facile se ci si sente male.
- **Disclaimer** iniziale sintetico: il piano non sostituisce un parere medico; fermarsi in caso di dolore o di sintomi anomali.

### 14.4 Checklist di validazione (vincoli rigidi)

| # | Vincolo | Valore |
|---|---|---|
| 1 | Aumento del volume settimanale | ≤ +10% (≤ +5-7% con rischio alto); mai > +30% in 2 settimane |
| 2 | Singola seduta | ≤ 110% del lungo più lungo degli ultimi 30 giorni |
| 3 | Lungo | ≤ 30% del volume settimanale (≤ 40% solo con ≤ 3 uscite e volume < 30 km, segnalandolo); ≤ 3 h su strada |
| 4 | Giorni di riposo | L0-L1 ≥ 2/sett; L2-L3 ≥ 1/sett |
| 5 | Sedute dure/sett | L1 ≤ 1 · L2 ≤ 1-2 · L3 ≤ 2 · L4 ≤ 3 · L5 ≤ 3 (+ doppie soglia) |
| 6 | Distanza tra sedute dure | ≥ 48 h (≥ 72 h dopo un lungo con MP o una gara) |
| 7 | Distribuzione dell'intensità | ≥ 75% del tempo in Z1-Z2 (≥ 90% per L0-L1) |
| 8 | Limiti di qualità per seduta | T ≤ 10%, I ≤ 8% (≤ 10 km), R ≤ 5% (≤ 8 km), M ≤ 20% (≤ 30 km) del volume settimanale |
| 9 | Scarico | Ogni 3-4 settimane (2-3 per master, L0-L1 e rischio alto) |
| 10 | Taper | Secondo il §7.8; nessuna novità nella settimana gara |
| 11 | Ritmi | Derivati da un VDOT con fonte e data; aggiornamenti secondo il §6.5 |
| 12 | Volume e intensità | Mai aumenti rilevanti di entrambi nella stessa settimana |
| 13 | Prerequisiti di distanza | Rispettati (§7.3), oppure blocco di base aggiunto |
| 14 | Picco di volume | ≤ 1,5 × volume iniziale (≤ 1,3× con rischio alto) e ≤ storico + 15% |
| 15 | Sicurezza | Nessun test massimale per L0, per chi non ha superato lo screening, in gravidanza o in caso di dolore |

---

## 15. FORMULE E CODICE DI RIFERIMENTO

### 15.1 Formule

| Nome | Formula |
|---|---|
| Passo ↔ velocità | `passo (s/km) = 3600 / velocità (km/h)` · `velocità (m/min) = 60000 / passo (s/km)` |
| % di velocità → passo | `passo_target = passo_rif × 100 / %vel` |
| **Daniels-Gilbert: costo di O2** | `VO2 = −4,60 + 0,182258·v + 0,000104·v²` (v in m/min) |
| **Daniels-Gilbert: % VO2max sostenibile** | `%max = 0,8 + 0,1894393·e^(−0,012778·t) + 0,2989558·e^(−0,1932605·t)` (t in min) |
| **VDOT** | `VDOT = VO2(v) / %max(t)` con v = distanza/t |
| Velocità a una frazione del VDOT | `v = (−0,182258 + √(0,182258² + 4·0,000104·(VO2 + 4,60))) / (2·0,000104)` |
| Ritmi Daniels | E: 62-70% del VDOT · T: 88% · I: 97,5% · R: passo I − 6"/400 m · M: velocità di gara della maratona predetta |
| **Riegel** | `T2 = T1 × (D2/D1)^1,06` (esponente 1,07-1,10 per gli amatori nella maratona) |
| **Karvonen** | `FC = FCrip + % × (FCmax − FCrip)` |
| FCmax (Tanaka) | `208 − 0,7 × età` |
| VO2max (Uth) | `15,3 × FCmax / FCrip` |
| **Cooper** | `VO2max = (d_12min − 504,9) / 44,73` |
| **VAM** (test di 6') | `VAM (km/h) ≈ d / 100` · test di 5': `d / 83,3` · `VO2max ≈ 3,5 × VAM` |
| **Velocità critica** | `CS = (D2 − D1) / (T2 − T1)`; `D′ = D1 − CS·T1`; `t_lim = D′ / (v − CS)` |
| **rTSS** | `ore × (v_NGP / v_soglia)² × 100` |
| **TRIMP (Banister)** | `min × ΔFC × 0,64·e^(1,92·ΔFC)` (uomini) · `0,86·e^(1,67·ΔFC)` (donne) |
| **CTL / ATL** | `X_oggi = X_ieri + (carico − X_ieri) / τ` con τ = 42 / 7 |
| **ACWR (EWMA)** | `EWMA_oggi = carico·λ + (1 − λ)·EWMA_ieri`; λ_a = 2/(7+1), λ_c = 2/(28+1) |
| **Monotonia** | `media(carichi_giornalieri) / dev_std(carichi_giornalieri)` (7 giorni, giorni di riposo = 0) |
| **Disaccoppiamento** | `(EF1 − EF2) / EF1 × 100`, con `EF = velocità / FC` |
| **Correzione per il caldo** | S = T + rugiada (°C), poi tabella del §9.1 |
| **km-sforzo** (trail) | `km + D+/100` |
| **FC MAF** | `180 − età ± correzioni` (§8.11) |

### 15.2 Codice di riferimento (JavaScript)

```javascript
// ===== Daniels-Gilbert: VDOT e ritmi =====
// v in metri/minuto, t in minuti
const vo2FromSpeed = v => -4.60 + 0.182258 * v + 0.000104 * v * v;
const pctMaxForDuration = t =>
  0.8 + 0.1894393 * Math.exp(-0.012778 * t) + 0.2989558 * Math.exp(-0.1932605 * t);

function vdotFromRace(distanceM, timeMin) {
  return vo2FromSpeed(distanceM / timeMin) / pctMaxForDuration(timeMin);
}

function speedFromVO2(vo2) { // m/min
  const a = 0.000104, b = 0.182258;
  return (-b + Math.sqrt(b * b + 4 * a * (vo2 + 4.60))) / (2 * a);
}

function raceTimeFromVdot(vdot, distanceM) { // minuti (bisezione)
  let lo = 1, hi = 2000;
  for (let i = 0; i < 100; i++) {
    const mid = (lo + hi) / 2;
    if (vdotFromRace(distanceM, mid) > vdot) lo = mid; else hi = mid;
  }
  return (lo + hi) / 2;
}

const paceFromSpeed = vMperMin => 60000 / vMperMin; // s/km

function danielsPaces(vdot) { // tutti in s/km; gli intervalli sono [veloce, lento]
  const iPace = paceFromSpeed(speedFromVO2(0.975 * vdot));
  return {
    easy: [paceFromSpeed(speedFromVO2(0.70 * vdot)), paceFromSpeed(speedFromVO2(0.62 * vdot))],
    marathon: (raceTimeFromVdot(vdot, 42195) * 60) / 42.195,
    threshold: paceFromSpeed(speedFromVO2(0.88 * vdot)),
    interval: iPace,
    repetition: iPace - 15 // 6" ogni 400 m = 15" al km
  };
}

// ===== Zone a 7 livelli da passo di soglia (s/km) =====
// limiti in % della velocità di soglia; restituisce [passo_min_s, passo_max_s]
// (come nello schema JSON: prima il passo più veloce; null = nessun limite lento)
const ZONES = { Z1: [0, 75], Z2: [75, 85], Z3: [85, 95], Z4: [95, 102],
                Z5: [103, 112], Z6: [112, 125], Z7: [125, 160] };
function zonePaces(thresholdPaceS) {
  const out = {};
  for (const [z, [lo, hi]] of Object.entries(ZONES)) {
    out[z] = [thresholdPaceS * 100 / hi, lo === 0 ? null : thresholdPaceS * 100 / lo];
  }
  return out;
}

// ===== Previsioni e FC =====
const riegel = (t1, d1, d2, k = 1.06) => t1 * Math.pow(d2 / d1, k);
const karvonen = (pct, hrMax, hrRest) => hrRest + pct * (hrMax - hrRest);
const hrMaxTanaka = age => 208 - 0.7 * age;

// ===== Velocità critica (d in metri, t in secondi) =====
function criticalSpeed(d1, t1, d2, t2) {
  const cs = (d2 - d1) / (t2 - t1);          // m/s
  return { cs, dPrime: d1 - cs * t1 };       // D' in metri
}

// ===== Carico =====
function rTSS(durationS, ngpSpeed, thresholdSpeed) {
  const IF = ngpSpeed / thresholdSpeed;
  return (durationS / 3600) * IF * IF * 100;
}
function trimpBanister(minutes, hrAvg, hrRest, hrMax, female = false) {
  const x = (hrAvg - hrRest) / (hrMax - hrRest);
  return minutes * x * (female ? 0.86 * Math.exp(1.67 * x) : 0.64 * Math.exp(1.92 * x));
}
function fitnessFatigue(dailyLoads) { // array di carichi giornalieri (TSS o sRPE)
  let ctl = 0, atl = 0;
  return dailyLoads.map(load => {
    const tsb = ctl - atl;            // forma con i valori di ieri
    ctl += (load - ctl) / 42;
    atl += (load - atl) / 7;
    return { ctl, atl, tsb };
  });
}
function acwrEWMA(dailyLoads) {
  const la = 2 / (7 + 1), lc = 2 / (28 + 1);
  let a = 0, c = 0;
  return dailyLoads.map(load => {
    a = load * la + (1 - la) * a;
    c = load * lc + (1 - lc) * c;
    return c > 0 ? a / c : null;
  });
}
function monotony(last7Loads) {
  const m = last7Loads.reduce((s, x) => s + x, 0) / 7;
  const sd = Math.sqrt(last7Loads.reduce((s, x) => s + (x - m) ** 2, 0) / 7);
  return sd > 0 ? m / sd : Infinity;
}

// ===== Regole di sicurezza =====
const longRunCap = longestLast30dKm => longestLast30dKm * 1.10;
const weeklyCap = (prevWeekKm, highRisk = false) => prevWeekKm * (highRisk ? 1.06 : 1.10);

// ===== Correzione per il caldo (Hadley, convertita in °C) =====
function heatSlowdownPct(tempC, dewPointC) { // ritorna [min%, max%] oppure null = sconsigliato
  const s = tempC + dewPointC;
  const table = [[20, 0, 0], [31, 0, 1], [37, 1, 2], [42, 2, 3], [48, 3, 4.5],
                 [53, 4.5, 6], [59, 6, 8], [64, 8, 10]];
  for (const [lim, lo, hi] of table) if (s <= lim) return [lo, hi];
  return null;
}

// ===== FC MAF =====
function mafHR(age, category /* 'illness'|'injured'|'consistent'|'advanced' */) {
  const adj = { illness: -10, injured: -5, consistent: 0, advanced: 5 }[category] ?? -5;
  return 180 - age + adj;
}
```

**Valori di controllo:**
- `vdotFromRace(5000, 20)` ≈ 49,8;
- `danielsPaces(50).threshold` ≈ 255 s/km (4:15/km);
- maratona per VDOT 50 ≈ 3:10:40.

---

## 16. GLOSSARIO ITALIANO / INGLESE

| Italiano | Inglese | Definizione breve |
|---|---|---|
| Fondo lento / corsa lenta | Easy run | Corsa aerobica facile (Z2) |
| Rigenerativo | Recovery run | Corsa molto facile (Z1) |
| Lungo / lunghissimo | Long run | Corsa più lunga della settimana |
| Medio / fondo medio | Steady / moderate run | Corsa sostenuta in Z3 |
| Medio-lungo | Medium-long run | 18-24 km a metà settimana (Pfitzinger) |
| Corto veloce / fondo veloce | Tempo run | Corsa continua a soglia |
| Ripetute a soglia | Cruise intervals | Ripetute lunghe al passo T con recuperi brevi |
| Sotto-soglia | Sub-threshold | 92-97% di vS |
| Ripetute | Intervals / Repeats | Frazioni veloci con recupero |
| Ripetute brevi veloci | Repetitions (R) | 200-600 m a ritmo miglio |
| Allunghi | Strides | Accelerazioni brevi e rilassate |
| Variazioni di ritmo | Fartlek / surges | Cambi di passo |
| Alternati | Alternations / floats | Alternanza veloce/medio senza pause |
| Progressivo | Progression run | Corsa in accelerazione |
| Andature | Drills | Esercizi tecnici di corsa |
| Salite brevi / sprint in salita | Hill repeats / hill sprints | — |
| Scarico (pre-gara) | Taper | Riduzione del carico prima della gara |
| Settimana di scarico | Recovery / cutback week | Settimana a carico ridotto |
| Soglia anaerobica | Lactate threshold / LT2 | ≈ MLSS |
| Soglia aerobica | Aerobic threshold / LT1 | Primo aumento del lattato |
| Velocità aerobica massima (VAM) | Maximal aerobic speed (MAS), vVO2max | — |
| Velocità critica | Critical speed (CS) | — |
| Ritmo gara | Race pace | — |
| Passo | Pace | min/km |
| Cadenza | Cadence | Passi al minuto |
| FC di riserva | Heart rate reserve (HRR) | FCmax − FCrip |
| Disaccoppiamento aerobico | Aerobic decoupling (Pa:HR) | — |
| Carico interno / esterno | Internal / external load | — |
| Doppia seduta | Double run / doubles | Due uscite nello stesso giorno |
| Back-to-back | Back-to-back long runs | Lunghi in giorni consecutivi |

---

## 17. BIBLIOGRAFIA ESSENZIALE

**Libri e metodi**
- Daniels J. — *Daniels' Running Formula*, 4ª ed., Human Kinetics (2022).
- Pfitzinger P., Douglas S. — *Advanced Marathoning*, 3ª ed. (2019); *Faster Road Racing* (2015).
- Humphrey L., Hanson K., Hanson K. — *Hansons Marathon Method* (2012/2016).
- Lydiard A., Gilmour G. — *Running to the Top* (1962; ed. riviste).
- Canova R., Arcelli E. — *Marathon Training: A Scientific Approach* (1999); materiali e presentazioni di R. Canova sulla periodizzazione specifica.
- Maffetone P. — *The Big Book of Endurance Training and Racing* (2010).
- Fitzgerald M. — *80/20 Running* (2014).
- McMillan G. — *YOU (Only Faster)* (2012).
- Galloway J. — *Galloway's Book on Running* (2002).
- Friel J. — *Total Heart Rate Training* (2006).
- Magness S. — *The Science of Running* (2014).

**Distribuzione dell'intensità e metodi**
- Seiler S. (2010). What is best practice for training intensity and duration distribution in endurance athletes? *IJSPP*.
- Stöggl T., Sperlich B. (2014). Polarized training has greater impact on key endurance variables than threshold, high intensity, or high volume training. *Frontiers in Physiology*.
- Muñoz I. et al. (2014). Does polarized training improve performance in recreational runners? *IJSPP*.
- Casado A. et al. (2022). Training periodization, methods, intensity distribution, and volume in highly trained and elite distance runners: a systematic review. *IJSPP*.
- Billat V. (2001). Interval training for performance (parti I e II). *Sports Medicine*.
- Helgerud J. et al. (2007). Aerobic high-intensity intervals improve VO2max more than moderate training. *MSSE*.
- Buchheit M., Laursen P. (2013). High-intensity interval training, solutions to the programming puzzle. *Sports Medicine*.
- Issurin V. (2010). New horizons for the methodology and physiology of training periodization. *Sports Medicine*.
- Bosquet L. et al. (2007). Effects of tapering on performance: a meta-analysis. *MSSE*.
- Mujika I., Padilla S. (2000). Detraining: loss of training-induced physiological and performance adaptations. *Sports Medicine*.

**Test e fisiologia**
- Daniels J., Gilbert J. (1979). *Oxygen Power: Performance Tables for Distance Runners*.
- Cooper K. (1968). A means of assessing maximal oxygen intake. *JAMA*.
- Léger L., Boucher R. (1980). An indirect continuous running multistage field test (UMTT). *Can J Appl Sport Sci*.
- Conconi F. et al. (1982). Determination of the anaerobic threshold by a noninvasive field test in runners. *J Appl Physiol*.
- Jones A.M., Vanhatalo A. (2017). The "critical power" concept: applications to sports performance. *Sports Medicine*.
- Tanaka H. et al. (2001). Age-predicted maximal heart rate revisited. *JACC*.
- Uth N. et al. (2004). Estimation of VO2max from the ratio between HRmax and HRrest. *EJAP*.
- Kline G. et al. (1987). Estimation of VO2max from a one-mile track walk (Rockport). *MSSE*.
- Riegel P. (1981). Athletic records and human endurance. *American Scientist*.
- Vickers A., Vertosick E. (2016). An empirical study of race times in recreational endurance runners. *BMC Sports Sci Med Rehabil*.
- Wehrlin J., Hallén J. (2006). Linear decrease in VO2max and performance with increasing altitude in endurance athletes. *EJAP*.

**Carico, infortuni e monitoraggio**
- Frandsen J.S.B. et al. (2025). How much running is too much? Identifying high-risk running sessions in a 5200-person cohort study. *BJSM* 59(17):1203-1210.
- Nielsen R.O. et al. (2014). Excessive progression in weekly running distance and risk of running-related injuries. *JOSPT*.
- Buist I. et al. (2008). No effect of a graded training program on the number of running-related injuries in novice runners. *AJSM*.
- Foster C. (1998). Monitoring training in athletes with reference to overtraining syndrome. *MSSE*; Foster C. et al. (2001). A new approach to monitoring exercise training. *JSCR*.
- Banister E. (1991). Modeling elite athletic performance.
- Gabbett T. (2016). The training-injury prevention paradox. *BJSM*.
- Williams S. et al. (2017). Better way to determine the acute:chronic workload ratio? *BJSM*.
- Impellizzeri F. et al. (2020). Acute:chronic workload ratio: conceptual issues and fundamental pitfalls. *IJSPP*.
- Plews D. et al. (2013). Training adaptation and heart rate variability in elite endurance athletes. *Sports Medicine*.
- Kiviniemi A. et al. (2007). Endurance training guided individually by daily heart rate variability measurements. *EJAP*.
- Silbernagel K.G. et al. (2007). Continued sports activity, using a pain-monitoring model, during rehabilitation in patients with Achilles tendinopathy. *AJSM*.
- Heiderscheit B. et al. (2011). Effects of step rate manipulation on joint mechanics during running. *MSSE*.
- Malisoux L. et al. (2015). Can parallel use of different running shoes decrease running-related injury risk? *SJMSS*.
- Hoogkamer W. et al. (2018). A comparison of the energetic cost of running in marathon racing shoes. *Sports Medicine*.

**Ambiente, salute, popolazioni specifiche**
- Ely M. et al. (2007). Impact of weather on marathon-running performance. *MSSE*.
- Hadley M. — metodo temperatura + punto di rugiada (blog *Maximum Performance Running*, 2013).
- Armstrong L. et al. (2007). ACSM position stand: exertional heat illness during training and competition. *MSSE*.
- Jones A.M., Doust J. (1996). A 1% treadmill grade most accurately reflects the energetic cost of outdoor running. *J Sports Sci*.
- Levine B., Stray-Gundersen J. (1997). "Living high-training low". *J Appl Physiol*.
- ACOG (2020). Committee Opinion n. 804: Physical activity and exercise during pregnancy and the postpartum period.
- Goom T., Donnelly G., Brockwell E. (2019). Returning to running postnatal — guidelines for medical, health and fitness professionals.
- McNulty K. et al. (2020). The effects of menstrual cycle phase on exercise performance in eumenorrheic women. *Sports Medicine*.
- Mountjoy M. et al. (2023). 2023 IOC consensus statement on Relative Energy Deficiency in Sport (REDs). *BJSM*.
- Thomas D.T., Erdman K.A., Burke L.M. (2016). ACSM/AND/DC joint position statement: nutrition and athletic performance. *MSSE*.
- Balsalobre-Fernández C. et al. (2016). Effects of strength training on running economy in highly trained runners. *JSCR*.
- Blagrove R. et al. (2018). Effects of strength training on the physiological determinants of middle- and long-distance running performance. *Sports Medicine*.
- Warburton D. et al. — PAR-Q+ (versione corrente).

---
*Fine del documento. Versione 1.0 — da rivedere almeno una volta l'anno alla luce di nuove evidenze e dei dati raccolti dall'app.*
