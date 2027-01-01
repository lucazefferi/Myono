# GUIDA TECNICA ALL'ALLENAMENTO IN PALESTRA
## Base di conoscenza per il motore di pianificazione di Myono (schede e piani di palestra)

**Versione:** 1.0 · dicembre 2026 · **Lingua:** italiano · **Formato:** Markdown (copiabile così com'è come prompt di sistema o come documento di knowledge base)

> **Avvertenza.** Questo documento raccoglie metodi, numeri e regole pratiche della letteratura scientifica e dei principali metodi di allenamento della forza. I valori numerici sono **indicativi**: vanno adattati all'individuo e aggiornati con i dati reali dell'atleta (carichi, ripetizioni, sforzo, dolore). Non sostituisce una valutazione medica. Dove un valore è una regola pratica e non un dato di ricerca, è segnalato come **(euristica)**.
>
> **Le regole di allenamento le decide Davide.** Dal 21/12 le regole che vanno al modello che disegna le schede sono quelle di `MODULO-PALESTRA.md`, con il nucleo (`CORE.md`); fino ad allora erano quelle di `GymRules.TEXT`. Dove questa guida e il modulo non dicono la stessa cosa vale il modulo: l'elenco puntuale, e come l'ha deciso Luca, è al §20.

---

## INDICE

0. Come usare questo documento (istruzioni per il modello)
1. Principi fondamentali dell'allenamento della forza
2. Valutazione dell'atleta e livelli L0-L5
3. Intensità: %1RM, ripetizioni in riserva (RIR), RPE
4. Volume: serie allenanti per gruppo muscolare
5. Frequenza
6. Recupero tra le serie, vicinanza al cedimento, velocità di esecuzione, densità
7. Scelta e ordine degli esercizi
8. Divisioni settimanali
9. Obiettivi
10. Metodi di allenamento
11. Progressioni, scarico e stallo
12. Test e valutazioni
13. Metriche e monitoraggio del carico
14. Regole di adattamento, dolore e infortuni
15. Popolazioni speciali
16. Algoritmo di generazione di una scheda e di un piano, schema dati e checklist di validazione
17. Formule
18. Glossario italiano / inglese
19. Bibliografia essenziale
20. Dove la guida e le regole di Davide non dicono la stessa cosa

---

## 0. COME USARE QUESTO DOCUMENTO (ISTRUZIONI PER IL MODELLO)

### 0.1 Gerarchia delle decisioni
Quando due criteri sono in conflitto, vale quello più in alto:

1. **Sicurezza:** screening sanitario, segnali d'allarme, dolore misurato dall'atleta, infortuni aperti (§2.1, §14.5).
2. **Quello che l'atleta ha chiesto per questa scheda:** esercizi voluti e rifiutati, parti del corpo, attrezzi, tempo, numeri di serie e di recupero detti con le sue parole (regola J di Davide). Se una richiesta non si può soddisfare, si soddisfa la cosa sicura più vicina.
3. **Capacità attuale:** livello, tecnica, recupero recente, altri sport della settimana (§2, §10.5).
4. **Obiettivo e tempo disponibile:** a cosa serve la palestra, quante volte, quanti minuti (§9).
5. **Principi generali:** sovraccarico, specificità, recupero (§1).
6. **Metodo scelto** (§10).
7. **Preferenze minori** (varianti gradite, ordine).

> Nel Core (`CORE.md` §2) le preferenze stanno in fondo. In palestra la richiesta esplicita sulla scheda sale al secondo posto, subito dopo la sicurezza: è la regola J di Davide.

### 0.2 Regole di comportamento del modello
- **Se i dati mancano, usa il valore più prudente**: il livello più basso compatibile, meno serie, più ripetizioni in riserva. Segnala la stima come provvisoria.
- **Non inventare massimali né carichi.** Il modello non scrive mai un carico: lo sceglie l'atleta, e la schermata della seduta lo propone (§0.4).
- **Non diagnosticare.** Il dolore lo misura l'atleta (1-10); il modello sceglie gli esercizi fra quelli che il catalogo gli lascia (§14.5).
- **Una variabile alla volta:** non aumentare nella stessa settimana in modo rilevante sia le serie sia l'intensità.
- **Spiega lo scopo** di ogni scheda in due o tre frasi vere (il campo `why`), e una nota per esercizio solo se è un'indicazione tecnica reale.
- **Conta prima di affermare:** ogni frase del `why` e delle note deve essere vera della scheda com'è (regola K di Davide).
- **Ripetizioni: un numero solo per esercizio**, mai un intervallo (regola E di Davide; la guida discute gli intervalli al §11 e al §20).

### 0.3 Convenzioni e unità
| Simbolo | Significato |
|---|---|
| **1RM** | Massimale: il carico più alto sollevato una volta con tecnica valida |
| **e1RM** | Massimale stimato da una serie di più ripetizioni (§17) |
| **nRM** | Carico massimo sollevabile per *n* ripetizioni (es. 5RM) |
| **%1RM** | Carico come percentuale del massimale |
| **RIR** | Ripetizioni in riserva: quante altre ripetizioni pulite si sarebbero potute fare a fine serie |
| **RPE** | Sforzo percepito; in palestra la scala 1-10 basata sulle ripetizioni in riserva (§3.3) |
| **sRPE** | Sforzo della seduta (1-10) × minuti (Foster) |
| **Serie allenante** (hard set) | Serie di lavoro chiusa a ≤ 4 RIR; le serie di riscaldamento non contano |
| **Volume-carico** | Serie × ripetizioni × kg (tonnellaggio) |
| **Tempo 3-1-X-0** | Secondi di eccentrica - pausa in basso - concentrica (X = più veloce possibile) - pausa in alto |
| **F1-F6** | Fasce di intensità (§3.4) |
| **L0-L5** | Livelli dell'atleta (§2.4) |
| **MEV / MAV / MRV** | Volume minimo efficace / adattivo massimo / massimo recuperabile **(euristica, §4.4)** |

**Unità nello schema di Myono:** ripetizioni intere; secondi per gli esercizi segnati `secs`; metri per quelli segnati `metres`; recupero in secondi, multiplo di 30, da 30 a 300.

### 0.4 Che cosa calcola l'app e che cosa il modello
| Cosa | Chi | Dove nel codice |
|---|---|---|
| Il catalogo permesso: luogo, dolore per fascia, spalla, esercizi rifiutati | Java | `GymCatalogue` |
| Il ritratto dell'atleta: record, carichi e storia degli esercizi, note, infortuni, check-up | Java | `AthletePortrait` |
| La settimana in cui cadono le schede: giorni liberi, sedute di altri sport, sedute dure | Java | `GymDesigner.requestBlock` |
| Divisione, nome, giorno, esercizi, ordine, serie, ripetizioni, recupero, note, `why` | Il modello | `GymDesigner` (contratto + nucleo e modulo della palestra, `TrainingGuide.gym`; fino al 21/12 `GymRules.TEXT`) |
| Il controllo dei fatti: id nel catalogo, doppioni, rifiutati, zone chieste, terzo esercizio dello stesso schema, numeri nelle misure, minuti | Java | `GymCardCheck` |
| Il riscaldamento | Java | `plan.fixed.warmUp` |
| Il carico di ogni serie | L'atleta; la schermata della seduta lo propone | `LoadProgression`, `StrengthTestLoads`, `GymPain` |
| Il massimale stimato di squat, panca e stacco | Java (Brzycki) | `StrengthTestLoads` |
| Il costo di un allenamento (sforzo detto, TRIMP, contenuto, durata) | Java | `WorkoutCosts` |
| La progressione fra le settimane | Java, sui carichi; le schede restano le stesse | `LoadProgression` |

---

## 1. PRINCIPI FONDAMENTALI DELL'ALLENAMENTO DELLA FORZA

| # | Principio | Cosa significa | Implicazione per la scheda |
|---|---|---|---|
| 1 | **Sovraccarico progressivo** | Ci si adatta solo a uno stimolo che supera quello abituale: più carico, più ripetizioni, più serie, o meno ripetizioni in riserva (Kraemer e Ratamess 2004; ACSM 2009) | Ogni esercizio ha una regola di progressione (§11); senza progressione la scheda mantiene, non sviluppa |
| 2 | **Specificità** (SAID: adattamento specifico alla richiesta) | La forza cresce soprattutto nel gesto, nell'angolo, nella velocità e nel range di carico allenati | Chi vuole una panca più forte fa panca; chi corre allena forza su una gamba e polpacci (§9) |
| 3 | **Variazione** | Lo stesso stimolo per mesi porta a stallo e a sovraccarico degli stessi tessuti | Cambiare variante o angolo ogni 4-8 settimane, non ogni seduta; due schede dello stesso tipo nella settimana non sono copie (regola A) |
| 4 | **Individualità** | La risposta allo stesso programma varia molto fra persone (volume tollerato, ripetizioni a una data %1RM) | Partire dal livello, poi correggere con i dati: ripetizioni chiuse, sforzo, dolore |
| 5 | **Reversibilità** | Senza stimolo forza e massa calano; la forza si conserva per circa 3 settimane di stop, poi scende (McMaster 2013) | Regole di rientro (§11.8); con poco tempo, il mantenimento costa poco (§4.6) |
| 6 | **Fatica e recupero** (modello fitness-fatica) | Ogni seduta produce adattamento e fatica; la prestazione è la differenza | Scarico ogni 4-8 settimane (§11.6); il cedimento costa recupero (§6.2) |
| 7 | **Dose minima efficace** | Gran parte del risultato arriva da poche serie dure ben fatte | Partire dal volume minimo efficace e salire solo se il progresso si ferma |
| 8 | **Gerarchia delle variabili** (Helms) | Contano, in ordine: aderenza; volume, intensità e frequenza; progressione; scelta degli esercizi; recupero tra le serie; tempo di esecuzione | Prima una scheda che l'atleta fa davvero, poi i dettagli |
| 9 | **Multiarticolari prima** | Gli esercizi fatti per primi ricevono più carico e più ripetizioni (Simão 2012) | I fondamentali aprono la scheda; quello che serve di più all'obiettivo sta in testa |
| 10 | **Effetto principiante** | Chi inizia migliora di seduta in seduta; un avanzato di mese in mese | La progressione si sceglie dal livello (§11.4) |
| 11 | **Interferenza** | La resistenza in grande volume riduce soprattutto la potenza e un po' l'ipertrofia, poco la forza massima (Wilson 2012; Schumann 2022) | Con un altro sport la palestra è pesante e corta, lontana dalle sedute dure (§10.5) |
| 12 | **Tessuti lenti** | Muscoli e sistema nervoso si adattano in settimane; tendini e ossa in mesi | La progressione dei carichi sui principianti è prudente anche quando "si sentono forti" |

---

## 2. VALUTAZIONE DELL'ATLETA E LIVELLI L0-L5

### 2.1 Screening di sicurezza (da fare prima di tutto)
Vale lo screening del Core (`CORE.md` §3): con una risposta positiva niente lavoro massimale né test, e si consiglia il medico. In palestra si aggiungono:

| Condizione | Che cosa cambia | Fonte |
|---|---|---|
| Pressione a riposo alta non controllata | Niente sforzi massimali, niente apnea prolungata (Valsalva) sotto carico, niente test di 1RM; consigliare il medico | ACSM 2009; **(euristica)** per la soglia |
| Retinopatia diabetica proliferativa, chirurgia oculare recente | Niente carichi alti con apnea | Colberg 2016 (ADA) |
| Ernia addominale o inguinale nota, chirurgia addominale recente | Niente carichi alti con apnea; esercizi guidati | **(euristica)** |
| Osteoporosi nota | Niente flessione del tronco caricata; il lavoro pesante guidato è utile e sicuro se supervisionato | Watson 2018 (LIFTMOR) |
| Gravidanza | §15 | ACOG 2020 |
| Farmaci che alterano la FC | In palestra non cambia nulla: l'intensità si guida con ripetizioni e RIR, non con la FC | — |

**Il dolore e gli infortuni non sono uno screening che ferma**: si gestiscono con le fasce del §14.5. Un referto medico non sospende l'allenamento di una zona e non aspetta un «via libera» che l'app non ha.

### 2.2 Dati da raccogliere
| Area | Dato | Perché serve | Default prudente se manca |
|---|---|---|---|
| Anagrafica | Età, sesso, peso | Forza relativa, popolazioni speciali | — |
| Esperienza | Anni di allenamento della forza continuativo; programmi seguiti | Livello, complessità degli esercizi | < 1 anno |
| Frequenza recente | Sedute di palestra a settimana nelle ultime 4-8 settimane | Capacità di lavoro | 0-1 |
| Volume recente | Serie per gruppo a settimana, o esercizi per seduta | Punto di partenza del volume | Volume minimo efficace (§4.3) |
| Record | Esercizio, kg × ripetizioni, data | e1RM, scelta delle varianti, livello | Nessun record: varianti guidate, RIR alto |
| Tecnica | Quali fondamentali esegue con tecnica valida | Complessità (tecnica 1-3 del catalogo) | Solo tecnica 1 |
| Test | 1RM o nRM; trazioni e piegamenti massimi | Livello, carichi della seduta | Test nelle prime 2-4 settimane (§12) |
| Obiettivo | Forza, massa, dimagrimento, condizione, sport, rientro | Parametri (§9) | Salute generale (§9.12) |
| Disponibilità | Volte a settimana (1-7), minuti per seduta (30/45/60/75/90) | Divisione e numero di esercizi | 3 × 60' |
| Luogo | Palestra completa, palestra piccola, casa con manubri, corpo libero, calisthenics | Esercizi possibili | Palestra completa |
| Altri sport | Giorni delle sedute dure, gare | Posizione delle schede (§10.5) | — |
| Salute | Dolori aperti (1-10, zona, lato), infortuni, referti | Esercizi permessi (§14.5) | — |
| Recupero | Sonno, stress, fatica e indolenzimento del check-up (1-5) | Serie in meno, progressione ferma | Moderato |
| Preferenze | Esercizi voluti e rifiutati, divisione, numeri detti | Regola J | — |

### 2.3 Le cinque dimensioni dell'atleta in palestra
Le stesse del Core (`CORE.md` §4), lette con gli indicatori della palestra:

| Dimensione | Cosa misura | Indicatori | Cosa determina nella scheda |
|---|---|---|---|
| **A. Motore** (forza) | Forza massima e relativa | e1RM / peso corporeo su squat, panca, stacco; trazioni massime | Le varianti, il range di ripetizioni, i carichi che l'app propone |
| **B. Telaio** (capacità di lavoro) | Quante serie dure tollera e recupera | Frequenza e serie delle ultime 4-8 settimane, anni, costanza, infortuni | Il volume settimanale e la velocità con cui sale |
| **C. Tecnica** (competenza) | Esercizi che sa eseguire bene | Fondamentali eseguiti, programmi seguiti | La tecnica massima degli esercizi (1-3) e la complessità dei metodi |
| **D. Disponibilità** | Tempo | Volte, minuti, luogo | Divisione, numero di esercizi |
| **E. Rischio** | Probabilità di dolore o infortunio | Infortuni negli ultimi 12 mesi, dolori aperti, età, sonno | Prudenza: RIR più alto, varianti guidate, scarichi più frequenti |

**Discrepanze tipiche:**
- **Motore > tecnica** (forte per natura o da un altro sport, tecnica da imparare): varianti guidate e macchine, carichi veri, fondamentali con il bilanciere introdotti uno alla volta.
- **Tecnica > motore** (sa eseguire, è debole, es. dopo una lunga pausa): fondamentali sì, volume e carichi da rientro (§11.8).
- **Telaio basso** (frequenza recente bassa, poche serie): il volume parte dal minimo anche se il livello di forza è alto.

### 2.4 Livelli L0-L5 (tabella di classificazione)
I valori sono indicativi **(euristica)**. La velocità di progresso (Rippetoe e Baker) è il criterio più robusto: un principiante migliora di seduta in seduta, un intermedio di settimana in settimana, un avanzato su blocchi di più settimane.

| Livello | Profilo | Anni di forza | Tecnica | Forza relativa (§2.5) | Progresso tipico | Serie allenanti/gruppo/sett di partenza |
|---|---|---|---|---|---|---|
| **L0 – Avviamento** | Non ha mai fatto un programma di forza, o fermo da più di un anno | 0 | Da imparare su tutti gli schemi | Non si testa | — | 4-6 |
| **L1 – Principiante** | Si allena da poco con continuità | < 1 | Buona sulle macchine; bilancieri in apprendimento | Sotto la fascia L2 | Di seduta in seduta | 6-8 |
| **L2 – Intermedio base** | Amatore costante | 1-2 | Buona su squat, panca, stacco | Fascia L2 | Di settimana in settimana | 8-12 |
| **L3 – Intermedio evoluto** | Amatore strutturato | 2-4 | Buona su varianti e monolaterali | Fascia L3 | Su 2-4 settimane | 10-16 |
| **L4 – Avanzato** | Amatore evoluto, agonista di altri sport | 4+ | Completa; olimpici se servono | Fascia L4 | Su blocchi di 4-8 settimane | 12-20 |
| **L5 – Agonista / élite** | Powerlifting, pesistica, culturismo agonistico | 5+ | Completa | Fascia L5 | Su mesi | Individuale |

### 2.5 Forza relativa indicativa (1RM / peso corporeo) **(euristica)**
Per master oltre i 50 anni e per pesi corporei alti i rapporti scendono: in quei casi pesa di più la velocità di progresso.

| Alzata | Sesso | L1 | L2 | L3 | L4 | L5 |
|---|---|---|---|---|---|---|
| Squat | U | < 0,75 | 0,75-1,25 | 1,25-1,6 | 1,6-2,0 | > 2,0 |
| | D | < 0,5 | 0,5-0,9 | 0,9-1,25 | 1,25-1,6 | > 1,6 |
| Panca piana | U | < 0,6 | 0,6-1,0 | 1,0-1,25 | 1,25-1,5 | > 1,5 |
| | D | < 0,35 | 0,35-0,6 | 0,6-0,8 | 0,8-1,0 | > 1,0 |
| Stacco da terra | U | < 1,0 | 1,0-1,5 | 1,5-2,0 | 2,0-2,5 | > 2,5 |
| | D | < 0,75 | 0,75-1,1 | 1,1-1,5 | 1,5-1,9 | > 1,9 |
| Trazioni (ripetizioni pulite) | U | 0-1 | 2-7 | 8-12 | 13-20 o zavorrate | Zavorra ≥ 50% del peso |
| | D | 0 | 1-3 | 4-7 | 8-12 | > 12 o zavorrate |

### 2.6 Procedura di classificazione (per il modello)
1. **Livello di forza L_forza:** dalla forza relativa del §2.5 sulla migliore delle tre alzate disponibili; senza record, dalla velocità di progresso; senza nessuno dei due, L1 (L0 se non si è mai allenato).
2. **Livello di capacità L_cap:** dagli anni e dalla frequenza recente, poi correggi:
   - −1 se le ultime 4 settimane hanno meno di metà delle sedute abituali (rientro);
   - −1 se c'è un infortunio negli ultimi 12 mesi o un dolore aperto ≥ 3;
   - L_cap non scende sotto L0.
3. **Livello di tecnica L_tec:** dai fondamentali eseguiti con tecnica valida e dai record (un atleta con carichi veri sul bilanciere non è un principiante: regola D).
4. **Assegnazione:**
   - **Volume e progressione** da **L_cap**.
   - **Varianti e tecnica massima degli esercizi** da **L_tec** (L0-L1: tecnica 1 e le più semplici di tecnica 2; sotto i due anni: tecnica 1-2, più squat, stacco e panca con il bilanciere anche se segnati 3 — regola D).
   - **Carichi:** dai record e dai test, sempre dall'app.
   - **Etichetta mostrata** = min(L_forza, L_cap).
5. **Rientro dopo una pausa:** si allena come il livello sotto (regola D) e con il §11.8.

### 2.7 Fattori modulanti
| Fattore | Effetto | Adattamento |
|---|---|---|
| **Età 50-60** | Recupero più lento, perdita di massa e di potenza | Scarico ogni 3-4 settimane; RIR 2-3 sui fondamentali; lavoro di potenza leggero (§15) |
| **Età ≥ 60-65** | Rischio di caduta, perdita ossea | Forza 2-3 volte a settimana, potenza, equilibrio, trasporti (§15; regola I) |
| **Under 18** | Crescita | Tecnica prima del carico, supervisione (§15) |
| **Sesso femminile** | Stessi principi; a una data %1RM spesso più ripetizioni | Stessi range; progressione relativa simile (Roberts 2020) |
| **Peso / IMC ≥ 30** | Passaggi a terra difficili, carico articolare | Macchine e panche, niente lavoro a terra all'inizio, niente salti |
| **Infortunio negli ultimi 12 mesi** | Rischio di ricaduta | La zona si allena con controllo (§14.6), progressione più lenta |
| **Altro sport di resistenza** | Interferenza, gambe stanche | Palestra pesante e corta, lontana dalle sedute dure (§9.7, §10.5) |
| **Lavoro fisico** | Fatica di base | Volume −20% **(euristica)** |
| **Sonno < 6-7 h, stress alto** | Recupero e progressione ridotti | Una serie in meno, prima dagli accessori (regola H); nessun aumento di carico |
| **Gravidanza / post-parto** | Esigenze specifiche | §15 |

---

## 3. INTENSITÀ: %1RM, RIPETIZIONI IN RISERVA (RIR), RPE

### 3.1 Le due facce dell'intensità
- **Intensità di carico:** quanto pesa la serie rispetto al massimale (%1RM). Decide soprattutto *quale* qualità si allena (forza massima sopra l'80-85%, ipertrofia in un range largo).
- **Intensità di sforzo:** quanto vicino al cedimento finisce la serie (RIR, RPE). Decide *quanto* stimolo produce la serie, a qualunque carico.

Le due vanno dette insieme: «4 × 8» a 0 RIR e a 5 RIR sono due allenamenti diversi. In Myono il carico non lo scrive il modello; lo sforzo si governa con il numero di ripetizioni, il recupero e la proposta dei carichi della schermata (§3.6).

### 3.2 Tabella %1RM - ripetizioni
Quante ripetizioni si fanno, fino al cedimento, a una data %1RM. **Le variazioni individuali sono grandi**: negli esercizi per le gambe e nei soggetti allenati in resistenza si fanno più ripetizioni a pari %; negli esercizi molto tecnici meno.

| Ripetizioni al cedimento (ripetizioni + RIR) | % 1RM (tabella NSCA, Haff e Triplett 2016) | % 1RM da Epley | % 1RM da Brzycki |
|---|---|---|---|
| 1 | 100 | 100 | 100 |
| 2 | 95 | 93,8 | 97,2 |
| 3 | 93 | 90,9 | 94,4 |
| 4 | 90 | 88,2 | 91,7 |
| 5 | 87 | 85,7 | 88,9 |
| 6 | 85 | 83,3 | 86,1 |
| 7 | 83 | 81,1 | 83,3 |
| 8 | 80 | 78,9 | 80,6 |
| 9 | 77 | 76,9 | 77,8 |
| 10 | 75 | 75,0 | 75,0 |
| 12 | 67 | 71,4 | 69,4 |
| 15 | 65 | 66,7 | (non valida) |
| 20 | ≈ 60 **(euristica)** | 60,0 | (non valida) |

**Come si usa:** una serie da 8 con 2 RIR equivale a 10 ripetizioni al cedimento, quindi a circa il 75% dell'1RM. È il conto che fa l'app quando propone i carichi dal test di forza (§12.7).

### 3.3 La scala RPE basata sulle ripetizioni in riserva (Zourdos 2016a; Helms 2016)
| RPE | RIR | Descrizione |
|---|---|---|
| 10 | 0 | Sforzo massimo: nessuna ripetizione in più possibile |
| 9,5 | 0-1 | Forse una in più, o un po' di carico in più |
| 9 | 1 | Una ripetizione in più sicura |
| 8,5 | 1-2 | Forse due |
| 8 | 2 | Due ripetizioni in più |
| 7,5 | 2-3 | Forse tre |
| 7 | 3 | Tre in più; il carico si muove veloce |
| 5-6 | 4-6 | Sforzo moderato |
| 1-4 | > 6 | Riscaldamento, sforzo leggero |

**Affidabilità:** chi si allena sottostima in media di circa una ripetizione quanto gli resta, e la stima migliora vicino al cedimento e con l'esperienza (Halperin 2022). Un principiante che dice «2 RIR» ne ha spesso 4-5: per lui il RIR è un'indicazione, non una misura.

### 3.4 Fasce di intensità F1-F6
| Fascia | Nome | % 1RM | Ripetizioni per serie | RIR tipico | RPE | Uso |
|---|---|---|---|---|---|---|
| **F1** | Tecnica e avvicinamento | < 50 | 5-10 | ≥ 5 | ≤ 5 | Serie di riscaldamento, apprendimento, primo rientro |
| **F2** | Resistenza muscolare | 40-65 | 15-30 | 1-4 | 6-9 | Resistenza locale, circuiti, condizione; BFR al 20-40% (§10.4) |
| **F3** | Ipertrofia | 65-80 | 6-15 | 0-3 | 7-10 | Massa muscolare; complementari di ogni obiettivo |
| **F4** | Forza | 80-90 | 3-6 | 1-3 | 7-9 | Forza; palestra degli sport di resistenza |
| **F5** | Forza massimale | 90-100 | 1-3 | 0-2 | 8-10 | Picco di forza, test; solo L3+ sui fondamentali |
| **F6** | Potenza | 30-80 secondo l'esercizio | 1-5 | ≥ 3, sempre alla massima velocità | 5-8 | Salti, lanci, olimpici, kettlebell swing; mai al cedimento |

### 3.5 Carico alto o carico basso: le evidenze
- **Ipertrofia:** cresce in modo simile con carichi dal 30% all'85% dell'1RM, **se le serie arrivano vicino al cedimento** (Schoenfeld 2017b; Lopez 2021).
- **Forza massima:** cresce di più con carichi alti (≥ 80% 1RM) (Schoenfeld 2017b; Lopez 2021; Currier 2023).
- **Più serie meglio di una** per forza e ipertrofia (Krieger 2010; Currier 2023).
- **Conseguenza pratica:** il range di ripetizioni si sceglie per l'obiettivo e per l'esercizio (un fondamentale pesante a 3-6, un isolamento a 10-15), non per «tonificare».

### 3.6 Come entra l'intensità in Myono
- Il modello scrive **ripetizioni e recupero**, mai un carico.
- La schermata della seduta propone i carichi: dalla storia dell'esercizio (`LoadProgression`), dal test di forza con **2 ripetizioni in riserva** (`StrengthTestLoads`), e li abbassa per un dolore (`GymPain`).
- Le ripetizioni si scelgono per l'obiettivo e per l'esercizio (§9, regola E). L'atleta sceglie il carico per chiuderle con le ripetizioni in riserva previste.
- Nelle note non si scrive «ripetizioni in riserva» (regola K): l'indicazione di sforzo, se serve, si dice a parole («chiudi le serie pulite, senza arrivare al limite»).

---

## 4. VOLUME: SERIE ALLENANTI PER GRUPPO MUSCOLARE

### 4.1 Definizioni
- **Serie allenante:** una serie di lavoro chiusa a 0-4 RIR. Le serie di avvicinamento non contano.
- **Serie diretta:** l'esercizio ha quel gruppo fra i muscoli principali (`primaryMuscles` del catalogo).
- **Serie indiretta:** il gruppo aiuta (`secondaryMuscles`): la panca per i tricipiti, il rematore per i bicipiti. Nei conti della ricerca recente vale circa **mezza serie** (Pelland 2024).
- **Volume settimanale per gruppo** = serie dirette + ½ delle indirette, sulla settimana.
- **Volume-carico** (tonnellaggio) = serie × ripetizioni × kg: utile per seguire un esercizio nel tempo, non per confrontare esercizi diversi.

### 4.2 Le evidenze
| Studio | Risultato |
|---|---|
| Rhea 2003 | Per la forza: nei non allenati circa il 60% 1RM, 3 volte a settimana, 4 serie per gruppo; negli allenati circa l'80%, 2 volte, 4 serie |
| Krieger 2010 | Più serie per esercizio producono più ipertrofia di una serie sola |
| Schoenfeld, Ogborn, Krieger 2017 | Relazione dose-risposta: ogni serie settimanale in più aumenta la crescita; ≥ 10 serie per gruppo a settimana meglio di meno di 5 |
| Ralston 2017 | Per la forza, 5-9 e ≥ 10 serie settimanali per gruppo meglio di < 5; il vantaggio oltre si riduce |
| Baz-Valle 2022 | Negli allenati, 12-20 serie settimanali per gruppo sembrano la fascia più efficace; oltre 20 nessun vantaggio chiaro |
| Pelland 2024 (preprint) | L'ipertrofia sale con il volume con rendimenti decrescenti; la forza raggiunge il plateau prima; conteggio frazionario delle indirette |
| Androulakis-Korakakis 2020 | Negli allenati, anche una serie da 6-12 ripetizioni al 70-85% per 2-3 volte a settimana aumenta l'1RM: la dose minima per la forza è bassa |
| Spiering 2021 | La forza si mantiene con circa un terzo del volume abituale e una seduta a settimana, se l'intensità resta alta |

### 4.3 Serie allenanti per gruppo a settimana, per livello e obiettivo
| Livello | Mantenimento | Salute e condizione | Ipertrofia | Forza (per alzata principale) | Palestra per un altro sport |
|---|---|---|---|---|---|
| L0-L1 | 3-4 | 6-8 | 8-10 | 4-6 | 4-6 |
| L2-L3 | 4-6 | 8-10 | 10-16 | 6-10 | 6-8 |
| L4-L5 | 6-8 | 10-12 | 12-20 (fino al proprio MRV) | 8-15 | 6-10 |

Il volume di partenza è quello che l'atleta ha fatto nelle ultime 4 settimane, se lo si conosce; altrimenti la colonna del livello. Le regole di Davide (E) fissano: ipertrofia 10-16 per i grandi gruppi e almeno 6-8 per ogni gruppo; la maggior parte degli altri circa 10; principianti e palestra per un altro sport 6-8.

### 4.4 MEV, MAV, MRV **(euristica)**
Il modello di Israetel: **MV** volume di mantenimento, **MEV** minimo che produce crescita, **MAV** fascia in cui si cresce di più, **MRV** massimo che si recupera. Non sono misure di ricerca: sono ordini di grandezza da cui partire, e il valore individuale si trova con la progressione (si sale di serie finché si recupera e si progredisce). Valori per un intermedio, in serie dirette a settimana:

| Gruppo | MV | MEV | MAV | MRV |
|---|---|---|---|---|
| Petto | 4 | 6-8 | 12-20 | 22+ |
| Dorso (gran dorsale, romboidi) | 6 | 8-10 | 14-22 | 25+ |
| Quadricipiti | 6 | 8 | 12-18 | 20+ |
| Femorali | 4 | 6 | 10-16 | 20 |
| Glutei | 0 (bastano squat e stacchi) | 0-4 | 4-12 | 16 |
| Deltoidi anteriori | 0 (bastano le spinte) | 0 | 6-8 | 12 |
| Deltoidi laterali e posteriori | 4-6 | 8 | 14-22 | 26 |
| Bicipiti | 4 | 6-8 | 12-20 | 24 |
| Tricipiti | 4 | 6 | 10-14 | 18 |
| Polpacci | 6 | 8 | 12-16 | 20 |
| Addominali | 0 | 0-4 | 10-16 | 20+ |

**Per principianti, master e chi fa un altro sport** i valori sono più bassi: partire dal MEV, non dal MAV.

### 4.5 Serie per gruppo in una seduta **(euristica)**
- Oltre **8-10 serie dure per lo stesso gruppo nella stessa seduta** il rendimento cala: il volume in più si sposta su un'altra seduta della settimana.
- Una scheda per gruppi muscolari (una zona al giorno) concentra il volume settimanale in una seduta: va bene fino a circa 10 serie per gruppo, oltre conviene la frequenza 2 (§5).

### 4.6 Mantenimento e dose minima
- **Per mantenere** forza e massa: 1 seduta a settimana per gruppo, circa un terzo delle serie abituali, **intensità invariata** (Spiering 2021).
- **Con poco tempo:** 1-2 serie dure per esercizio multiarticolare, 2-3 volte a settimana, mantengono e nei principianti fanno ancora progredire (Androulakis-Korakakis 2020; Iversen 2021).

---

## 5. FREQUENZA

### 5.1 Le evidenze
- **Ipertrofia:** a volume settimanale uguale, allenare un gruppo 1, 2 o 3 volte a settimana dà risultati simili (Schoenfeld 2019; Pelland 2024). A volume non uguale, 2 volte vince su 1 (Schoenfeld 2016a), soprattutto perché permette più volume di qualità.
- **Forza:** la frequenza più alta aiuta, in buona parte perché porta più volume e più pratica del gesto (Grgic 2018a; Ralston 2018).
- **Il vantaggio pratico della frequenza 2** è distribuire il volume: 16 serie in due sedute da 8 sono serie migliori di 16 in una.

### 5.2 Frequenza per gruppo muscolare
| Situazione | Frequenza per gruppo a settimana | Note |
|---|---|---|
| L0-L1 | 2-3 (full body) | Il gesto si impara ripetendolo (regola D) |
| Ipertrofia, ≤ 10 serie/gruppo | 1-2 | |
| Ipertrofia, > 10-12 serie/gruppo | 2-3 | Volume diviso in sedute da ≤ 8-10 serie |
| Forza su un'alzata (es. panca) | 2-3; L4-L5 3-4 con varianti | Regola J: un'alzata che si vuole più forte, almeno 2 volte |
| Mantenimento | 1 | §4.6 |
| Palestra per la corsa e gli altri sport di resistenza | 2 in base, 1-2 in costruzione, 1 in fase specifica | GUIDA-CORSA §12.1 |
| Over 60 | 2-3 | Fragala 2019 |
| Salute generale | ≥ 2 giorni con tutti i grandi gruppi | OMS 2020 (Bull 2020) |

---

## 6. RECUPERO TRA LE SERIE, VICINANZA AL CEDIMENTO, VELOCITÀ DI ESECUZIONE, DENSITÀ

### 6.1 Recupero tra le serie
**Evidenze:**
- Recuperi più lunghi (3' contro 1') danno più forza e più ipertrofia negli allenati, sugli esercizi multiarticolari (Schoenfeld 2016b).
- Per la forza, ≥ 2' negli allenati; nei principianti anche 1-2' bastano (Grgic 2018b).
- Per l'ipertrofia, oltre i 60" c'è un piccolo vantaggio; oltre i 90" il guadagno in più è piccolo (Grgic 2017; Singer 2024).

| Tipo di serie | Recupero | Sulla griglia di Myono (multipli di 30) |
|---|---|---|
| Multiarticolari pesanti, 1-6 ripetizioni (F4-F5) | 3-5' | 180-300 (240-300 per la forza massimale) |
| Multiarticolari a 6-12 ripetizioni (F3) | 2-3' | 120-180 |
| Isolamento e macchine, 8-15 ripetizioni | 1-2' | 60-120 |
| Resistenza muscolare, circuiti, core | 30-60" | 30-60 |
| Potenza, salti, olimpici | 2-5', recupero completo | 120-300 |
| Corpo libero vicino al massimo (trazioni, dip) | ≥ 2' | ≥ 120 (regola C) |
| Superserie di antagonisti | 1-2' fra una coppia e l'altra | 60-120 |

Le regole di Davide (F) danno il recupero dalle ripetizioni: sotto le 8, 180; a 8, 150; a 9-10, 120; a 11-12, 90; oltre 12 e core, 60; isolamento mai oltre 90; i fondamentali di chi cerca la forza massimale 240-300.

### 6.2 Vicinanza al cedimento
**Evidenze:**
- Il cedimento **non è necessario** per crescere: a volume simile, serie vicine al cedimento e serie al cedimento danno risultati simili (Refalo 2023; Grgic 2022).
- L'ipertrofia aumenta man mano che le serie si avvicinano al cedimento; la forza dipende poco dalla vicinanza (Robinson 2024).
- Il cedimento costa: il recupero neuromuscolare dopo serie al cedimento richiede fino a 24-48 h in più (Morán-Navarro 2017).

| Esercizio | L0-L1 | L2-L3 | L4-L5 | Sport di resistenza | Rientro o dolore |
|---|---|---|---|---|---|
| Fondamentali con il bilanciere, stacchi | 3-4 RIR | 2-3 | 1-3 (0-1 solo nei test) | 3-4 | ≥ 4 |
| Multiarticolari guidati (macchine, cavi, manubri) | 2-3 | 1-2 | 0-2 | 2-3 | ≥ 3 |
| Isolamento | 2-3 | 0-2 | 0-1 | 2-3 | ≥ 3 |
| Potenza | ≥ 4 | ≥ 3 | ≥ 3 | ≥ 3 | — |

**(euristica)** per i numeri della tabella, costruiti sulle evidenze sopra. Regole pratiche:
- **Mai al cedimento** su stacchi da terra, squat con il bilanciere e olimpici: la tecnica si rompe prima del muscolo.
- **Più vicino al cedimento** sulle macchine e nell'isolamento, dove il rischio tecnico è basso.
- **Il corpo libero** con un massimo noto: ogni serie al più due terzi del massimo (regola C), cioè circa 3-4 ripetizioni in riserva.

### 6.3 Velocità di esecuzione e tempo sotto tensione
- **Durata della ripetizione:** fra 0,5 e 8 secondi l'ipertrofia è simile; le ripetizioni lentissime (oltre 10 secondi) rendono meno (Schoenfeld 2015a).
- **Intenzione di velocità:** spingere la concentrica il più veloce possibile, anche se il carico si muove lento, dà più forza della concentrica volutamente lenta (González-Badillo 2014).
- **Eccentrica controllata** (2-3 secondi): utile per imparare il gesto, nel rientro e nei tendini; non serve contarla sempre.
- **Tempo sotto tensione per serie:** 20-60 secondi è la fascia tipica dell'ipertrofia **(euristica)**; non è una variabile da inseguire di per sé.
- **In Myono** non c'è un campo per il tempo: si scrive nella nota quando serve davvero («scendi in tre secondi»).

### 6.4 Densità
- **Densità** = lavoro per unità di tempo (serie o volume-carico al minuto).
- Si aumenta riducendo i recuperi, con superserie o con formati a tempo (EMOM, AMRAP, circuiti).
- **Superserie:** a pari volume la seduta dura meno, con uno sforzo percepito più alto (Weakley 2017); le coppie di antagonisti (spinta e trazione) costano poco alla prestazione.
- **Usi:** poco tempo (Iversen 2021), condizione, Hyrox e CrossFit. Per forza e ipertrofia la densità non è un obiettivo: lo è il volume di qualità.

---

## 7. SCELTA E ORDINE DEGLI ESERCIZI

### 7.1 Gli schemi di movimento (come li ha il catalogo)
Un allenatore riempie una seduta per schemi, e solo dopo pensa ai muscoli. Il catalogo di Myono (`catalogo/esercizi.json`, 462 esercizi) dà a ogni esercizio uno schema (`pattern`), un ruolo (`role`), una tecnica da 1 a 3, l'attrezzo, il luogo più povero in cui si fa (`minPlace`), cosa carica (`load`) e i muscoli principali e secondari.

| Schema (`pattern`) | Che cosa è | Esempi | Tipo |
|---|---|---|---|
| `SQUAT` | Piegamento di anche e ginocchia a due gambe | Squat, front squat, leg press, hack squat, goblet squat | Multiarticolare |
| `HINGE` | Piegamento d'anca con le ginocchia poco piegate | Stacco, stacco rumeno, hip thrust, good morning, swing | Multiarticolare |
| `SINGLE_LEG` | Una gamba alla volta | Affondi, split squat, bulgaro, step-up | Multiarticolare |
| `HORIZONTAL_PUSH` | Spinta orizzontale | Panca, panca con manubri, chest press, piegamenti | Multiarticolare |
| `VERTICAL_PUSH` | Spinta sopra la testa | Military press, lento con manubri, push press | Multiarticolare |
| `HORIZONTAL_PULL` | Trazione orizzontale | Rematore, pulley basso, T-bar | Multiarticolare |
| `VERTICAL_PULL` | Trazione verticale | Trazioni, lat machine | Multiarticolare |
| `KNEE_ISOLATION` | Ginocchio o anca isolati | Leg extension, leg curl, abduzioni | Isolamento |
| `CALVES` | Polpacci | Calf raise in piedi (ginocchio teso), seduto (ginocchio piegato) | Isolamento |
| `CHEST_ISOLATION`, `SHOULDER_ISOLATION`, `BICEPS`, `TRICEPS` | Isolamento del busto | Croci, alzate laterali, face pull, curl, push down | Isolamento |
| `CORE` | Tronco: anti-estensione, anti-rotazione, anti-flessione laterale | Plank, Pallof press, plank laterale, dead bug | Core |
| `CARRY` | Trasporti | Farmer's walk, trasporto sopra la testa | Trasporto |
| `POWER` | Esplosivi | Girate, strappi, salti, lanci, swing | Potenza |
| `CONDITIONING` | Fiato | Vogatore, SkiErg, slitta, burpee | Condizionamento |

**Ruoli:** `MAIN` (multiarticolare principale: apre la scheda), `ASSISTANCE` (multiarticolare di supporto, monolaterali), `ACCESSORY` (isolamento, core, condizionamento). Quando i minuti non bastano si toglie un accessorio, mai un principale.

### 7.2 I fondamentali
| Schema | Fondamentale classico (palestra) | Alternativa guidata | A casa o a corpo libero |
|---|---|---|---|
| Squat | Squat con bilanciere (`Barbell_Squat`), front squat | Leg press, hack squat, squat al multipower | Goblet squat, squat con manubri |
| Hinge | Stacco da terra (`Barbell_Deadlift`), stacco rumeno (`Romanian_Deadlift`), hip thrust | Stacco con trap bar | Stacco a gambe tese con manubri, ponte |
| Spinta orizzontale | Panca piana (`Barbell_Bench_Press_-_Medium_Grip`) | Chest press | Panca con manubri, piegamenti |
| Spinta verticale | Military press (`Standing_Military_Press`) | Shoulder press alla macchina | Lento con manubri |
| Trazione orizzontale | Rematore con bilanciere, pulley basso (`Seated_Cable_Rows`) | Rematore alla macchina | Rematore con manubrio |
| Trazione verticale | Trazioni (`Pullups`) | Lat machine (`Wide-Grip_Lat_Pulldown`), trazioni assistite | Trazioni alla sbarra |

Regola C di Davide: in una palestra che li ha, l'esercizio principale di ogni scheda è un fondamentale provato; goblet squat, piegamenti e squat a corpo libero sono principali solo a casa o per un vero principiante.

### 7.3 Criteri di scelta, in ordine
1. **Il catalogo permesso:** solo gli id ricevuti, copiati esattamente. Il catalogo arriva già senza quello che il luogo non permette e senza quello che un dolore toglie (§14.5).
2. **Quello che l'atleta ha chiesto:** gli esercizi voluti ci sono, i rifiutati no, le parti del corpo chieste e basta (regola J).
3. **Il livello e la tecnica:** tecnica 1 per i principianti; mai una variante più difficile della standard per chi inizia o rientra (prima due gambe, poi una; prima piegamenti inclinati, poi standard).
4. **I record:** la variante che l'atleta fa già e che serve l'obiettivo; mai una versione scarica di un movimento che fa con il peso; mai una variante leggera per chi solleva pesante (regola C, E).
5. **L'obiettivo:** gli esercizi del suo sport (§9.7-9.9), il gruppo che vuole sviluppare in testa alla scheda.
6. **Il caricabile:** un complementare si carica in modo che conti.
7. **Varietà nella settimana:** nessun esercizio in due schede, per nessuno (Luca, 23/12: *«Esercizi diversi di default»*), tranne un'alzata che l'atleta vuole più volte. Il principiante e chi rientra ritrovano gli stessi movimenti, ognuno con una variante facile diversa.

### 7.4 Ordine dentro la scheda
1. **Esplosivi** (se ci sono): salti, lanci, olimpici, a sistema nervoso fresco.
2. **Il multiarticolare più impegnativo** (bilanciere, trazioni) prima dei cavi e delle macchine per gli stessi muscoli.
3. **Il secondo multiarticolare.**
4. **Il lavoro monolaterale**, subito dopo i fondamentali delle gambe.
5. **Complementari e isolamento**, i gruppi grandi prima dei piccoli.
6. **Trasporti, slitta ed ergometri** dopo tutto il lavoro di forza.
7. **Core in fondo.**

Vincoli (regola B):
- mai un esercizio che stanca la presa o la zona lombare prima di un'alzata pesante che ne ha bisogno;
- mai un multiarticolare dopo l'isolamento dei muscoli che gli servono;
- al più due esercizi dello stesso schema in una scheda, e non con lo stesso attrezzo;
- mai due varianti dello stesso esercizio una dopo l'altra;
- al più due hinge in una scheda; nessuna alzata pesante che carica la colonna in due giorni di fila;
- per un principiante, mai due hinge tecnici uno dopo l'altro.

L'ordine conta: gli esercizi fatti prima ricevono più ripetizioni e più carico (Simão 2012). Quello che serve di più all'obiettivo dell'atleta sta in testa (regola J: le priorità occupano i primi due posti delle schede che le allenano).

### 7.5 Equilibrio spinta / trazione
- Sulla settimana **almeno tante serie di trazione quante di spinta**, con trazioni orizzontali e verticali presenti (regola A). Il rapporto 1:1 è un'**(euristica)** diffusa per la salute della spalla, senza un dato di ricerca forte che lo fissi.
- Per chi fa un altro sport la spinta del busto non ha mai più serie delle gambe o della trazione (regola E).

### 7.6 Esercizi monolaterali
- Producono adattamenti di forza simili ai bilaterali e si trasferiscono bene alla corsa e agli sport (Speirs 2016).
- Servono a chi corre (appoggio su una gamba), a chi ha un'asimmetria e a chi non può caricare la colonna.
- Nei minuti contano due volte: un lato e poi l'altro (`1side` nel catalogo).
- **Principianti:** prima le versioni a due gambe; poi le monolaterali stabili (split squat, step-up basso, con appoggio).

### 7.7 Core
- Tre funzioni: **anti-estensione** (plank, dead bug, rollout), **anti-rotazione** (Pallof press), **anti-flessione laterale** (plank laterale, trasporto con un manubrio).
- 1-2 esercizi e al più 6 serie di core in una scheda (regola E); tenute di 30-45 secondi, 20 per chi non si è mai allenato.

### 7.8 Riscaldamento
- **Generale** (5-8 minuti): lo scrive Java (`plan.fixed.warmUp`), e nel conto dei minuti vale 8 (regola G).
- **Specifico** per il primo fondamentale: 2-3 serie di avvicinamento a carico crescente (es. 50% × 8, 70% × 4, 85% × 2) **(euristica)**. Lo schema di Myono ha serie tutte uguali: le serie di avvicinamento si dicono nella nota quando servono («due serie leggere a salire prima della prima serie»).

---

## 8. DIVISIONI SETTIMANALI

### 8.1 Le divisioni
| Divisione | Volte/sett | Frequenza per gruppo | Per chi | Pregi | Limiti |
|---|---|---|---|---|---|
| **Full body** | 1-3 (anche 4) | 1-3 | L0-L2, sport di resistenza, poco tempo, over 60 | Ogni seduta completa; frequenza alta; una seduta saltata pesa poco | Con volume alto le sedute si allungano |
| **Upper / lower** | 4 (oppure 2) | 2 | L2-L4, ipertrofia e forza | Equilibrio, recupero fra le gambe | Servono 4 giorni |
| **Upper / lower / full** | 3 | 1,5-2 | Ipertrofia con 3 giorni | Più volume per seduta del full body | — |
| **Push / pull / legs** | 3 o 6 | 1 (3 giorni) o 2 (6 giorni) | L3-L5 | Volume alto per seduta, sedute focalizzate | Con 3 giorni la frequenza scende a 1 |
| **PPL + upper/lower** | 5 | ≈ 2 | L3-L5 | Frequenza 2 con 5 giorni | — |
| **Per gruppi muscolari** | 5-6 | 1 (2 per qualche gruppo) | L4-L5, ipertrofia | Molto volume per un gruppo in una seduta | Frequenza 1; da evitare con meno di 5 giorni |

**Evidenze:** a volume uguale, full body e split danno ipertrofia e forza simili (Schoenfeld 2015b; Schoenfeld 2019). La divisione si sceglie quindi per i giorni, il recupero e le preferenze, non perché una «costruisca di più».

### 8.2 La scelta per giorni disponibili (regola A di Davide)
| Volte a settimana | Divisione |
|---|---|
| 1-2 | Full body ogni volta |
| 3 | Full body; oppure upper / lower / full per chi vuole massa. Mai una zona al giorno con tre sedute |
| 4 | Upper / lower due volte |
| 5-6 | Push / pull / legs due volte, oppure una zona al giorno |
| 7 | Come 6, con una seduta leggera o di mobilità **(euristica)** |

Se l'atleta ha chiesto una divisione, si usa quella; se i suoi giorni non la reggono, la più vicina che ci sta. Se ha elencato gli esercizi che vuole, la divisione segue l'elenco (regola J).

### 8.3 Con un altro sport
- **1-2 sedute:** full body, con le gambe nella seduta lontana dalle sedute dure.
- **2 sedute con poche ore:** una gambe e core, una busto e core.
- **3 sedute:** solo per chi ha tempo e un obiettivo di forza o di composizione corporea; le gambe al più in due.
- Le regole di posizione sono al §10.5.

---

## 9. OBIETTIVI

### 9.1 Tabella riassuntiva
| Obiettivo | Ripetizioni: fondamentali / complementari | Intensità | Serie/gruppo/sett | Recupero | Frequenza per gruppo | Regola di Davide (E) |
|---|---|---|---|---|---|---|
| **Forza** | 3-6 / 6-10 | 80-90% (L4-L5 anche 90-95%), 1-3 RIR | 6-10 per alzata | 3-5' | 2-3 per alzata | 4 × 5 / 3 × 8; «pesante»: 4-5 × 3-5 |
| **Ipertrofia** | 6-10 / 10-15 | 65-80%, 0-3 RIR | 10-20 | 2-3' / 1-2' | 2 | 4 × 8 / 3 × 10-12 |
| **Resistenza muscolare** | 12-20 / 15-25 | 40-65%, 1-3 RIR | 6-10 | 30-90" | 2-3 | — |
| **Potenza** | 1-5 esplosive | 30-80% secondo l'esercizio, velocità massima | 3-6 serie per esercizio | 2-5' | 2-3 | Olimpici solo per esperti di sport che li chiedono (D) |
| **Dimagrimento / ricomposizione** | 5-10 / 10-15 | Come ipertrofia e forza | 8-16 | 1,5-3' | 2-3 | 3 × 10 / 3 × 15 |
| **Sport di resistenza** (corsa, bici, triathlon) | 3-6 / 8 | 80-88%, 2-4 RIR | 4-8 | 2-3' | 1-2 | 3-4 × 5 lontano dal cedimento / 2-3 × 8; gambe in al più due schede; braccia isolate solo se le chiede |
| **Hyrox, OCR** | 5-8 / 8-15, stazioni a metri e secondi | Forza + resistenza alla forza | 6-10 | 1-3' | 2 | Gli schemi della gara (H) |
| **Rientro dopo una pausa** | 10 / 12 | 60-70%, ≥ 3-4 RIR | 4-8 | 1,5-2' | 2-3 | 2 × 10 e 2 × 12, lontano dal cedimento |
| **Principianti** | 8-12 / 10-15 | 60-70%, 2-4 RIR | 6-10 | 1,5-2' | 2-3 (full body) | 3 × 10 / 2 × 12 |
| **Over 60** | 6-10 / 10-15, potenza leggera | 70-85% (potenza 40-60%) | 6-10 | 1,5-3' | 2-3 | Hinge o ponte, un trasporto, equilibrio sorretto (I) |
| **Nessun obiettivo detto** | 8 / 12 | 65-75%, 2-3 RIR | ≈ 10 | 1,5-2,5' | 2 | 3 × 8 / 2-3 × 12 |

### 9.2 Forza
- **Evidenze:** carichi ≥ 80% 1RM (Lopez 2021; Currier 2023); più serie meglio di una; frequenza 2-3 per alzata (Grgic 2018a); recuperi ≥ 2-3' (Grgic 2018b).
- **Struttura:** 1-2 fondamentali per seduta a 3-6 ripetizioni, poi complementari a 6-10 che ne rafforzano i punti deboli (tricipiti per la panca, femorali e dorso per lo stacco).
- **L4-L5:** periodizzazione (§10.1): blocchi con 1-3 ripetizioni al 90-95% vicino a un test o a una gara; varianti a rotazione.
- **Vicino a un test:** volume −30-50% negli ultimi 7-10 giorni, intensità mantenuta **(euristica)**.

### 9.3 Ipertrofia
- **Evidenze:** dose-risposta del volume (Schoenfeld 2017a; Baz-Valle 2022; Pelland 2024); range di carico largo se vicino al cedimento (Schoenfeld 2017b); frequenza 2 per distribuire il volume (Schoenfeld 2016a); recuperi > 60" (Singer 2024).
- **Struttura:** 2 multiarticolari per zona e 1-2 isolamenti; ogni gruppo 10-20 serie a settimana in 2 sedute; isolamento 0-2 RIR.
- **Allungamento:** esercizi che caricano il muscolo allungato (stacco rumeno, curl su panca inclinata, overhead per i tricipiti) sono una buona scelta, con evidenze ancora giovani **(euristica)**.
- **Regola J:** il gruppo chiesto ha il volume settimanale più alto (12-16 serie dirette) e apre almeno due sedute.

### 9.4 Resistenza muscolare
- 12-25 ripetizioni al 40-65%, recuperi brevi, circuiti; ACSM 2009 indica 10-25 ripetizioni per i livelli avanzati.
- Utile per Hyrox, OCR, sport di squadra, lavoro fisico. Non sostituisce la forza: una base di forza alza anche la resistenza alla forza.

### 9.5 Dimagrimento e ricomposizione corporea
- **Il dimagrimento lo decide il bilancio energetico, non la scheda.** L'app non prescrive diete (`CORE.md` §3; `SecureCoachPrompt.HEALTH_BOUNDARY`).
- **Il compito della palestra in deficit** è conservare muscolo e forza: in deficit la massa cresce poco o niente, la forza può ancora salire (Murphy e Koehler 2022).
- **Quindi:** si tengono l'intensità e i carichi dell'ipertrofia e della forza; se il recupero cala si riducono le serie, non i carichi (Helms 2015).
- Recuperi brevi e circuiti aumentano poco il dispendio della seduta: servono se il tempo è poco, non per «bruciare» **(euristica)**.

### 9.6 Potenza
- **Evidenze:** combinare forza pesante e lavoro esplosivo; carichi diversi secondo l'esercizio: salti 0-30%, lanci leggeri, olimpici 70-90% del loro 1RM (Cormie 2011).
- 3-6 serie da 1-5 ripetizioni, ogni ripetizione alla massima velocità, recupero completo, a inizio seduta.
- Fermare la serie quando la velocità cala: con un sensore, a una perdita di velocità del 10-20% (§10.3).
- Olimpici solo per esperti di sport che li chiedono (regola D); per gli altri salti, lanci della palla medica, kettlebell swing.

### 9.7 Corsa (e gli altri sport di resistenza: bici, triathlon, nuoto)
- **Evidenze:** forza pesante e pliometria migliorano l'economia di corsa (circa 2-8%) e la prestazione a tempo senza peggiorare la resistenza (Balsalobre-Fernández 2016; Blagrove 2018; Rønnestad e Mujika 2014). Probabilmente riducono anche gli infortuni (Lauersen 2018).
- **Struttura** (regole E e H): 1-2 fondamentali pesanti e pochi (3-4 × 5, lontano dal cedimento), poi almeno metà della scheda per quello che serve alla corsa: forza su una gamba, un esercizio per i femorali (stacco rumeno o leg curl), polpacci a ginocchio teso e piegato, anche (glutei e abduttori), core.
- **Le gambe in una o due schede a settimana, mai in nessuna** (Luca, 23/12: *«Gambe ogni giorno per uno che fa anche corsa nel piano?»*; Davide, 01/01, su quattro schede senza gambe: *«Non mette mai gambe»*), quante che siano le schede: le gambe lavorano già in ogni uscita. Le altre schede sono parte alta e core, complete; braccia e spalle isolate se le chiede, o se vuole schede complete. Il numero è di Myono, non di uno studio **(euristica)**.
- **Pliometria:** pogo jump, saltelli alla corda, balzi, salti sul box; 40-100 contatti a seduta secondo il livello **(euristica)**; mai stanchi, a inizio seduta.
- **Periodizzazione con la corsa** (GUIDA-CORSA §12.1): 2 volte in base, 1-2 in costruzione, 1 in fase specifica; nessuna seduta pesante negli ultimi 7-10 giorni prima della gara.
- **Ciclismo:** stessi principi; più squat, leg press e hinge, meno monolaterale e polpacci.
- **Nuoto:** più trazione verticale e rotatori della spalla; spinta sopra la testa con prudenza.

### 9.8 Hyrox e OCR
- **Che cosa chiede la gara:** 8 × 1 km di corsa e 8 stazioni (SkiErg, spinta e tiro della slitta, burpee broad jump, vogatore, farmer's carry, affondi con il sacco, wall ball). Resistenza alla forza con il fiato alto e con la presa stanca.
- **Struttura** (regola H): gli schemi della gara — slitta, trasporti, affondi caricati camminando, wall ball, vogatore e SkiErg — e gambe e presa sotto fatica, dopo uno o due fondamentali.
- **Dosi:** trasporti e slitta 20-40 metri; un pezzo di ergometro di gara 2-4 minuti (regola E).
- **Il giorno prima di una simulazione:** niente lavoro pesante per le spalle, niente slitta, niente ergometro, presa non esaurita (regola H).
- **OCR:** presa (sospensioni, trazioni, trasporti), trazione, core; meno slitta.
- Le evidenze specifiche su Hyrox sono poche: queste sono **(euristiche)** dalla struttura della gara.

### 9.9 Trail
- In più della corsa: **eccentrica dei quadricipiti** per le discese (step-down, squat con discesa lenta, affondi all'indietro), **step-up** alti, polpacci e caviglie, core e trasporto per lo zaino.
- In costruzione la palestra può pesare di più sulle gambe che nella corsa su strada; nelle 2 settimane prima di una gara lunga si scarica.

### 9.10 Ritorno dopo un infortunio
- **Il tessuto che si è fatto male si allena**: forza lenta e controllata, 2-3 volte a settimana (regola I).
- **Evidenze:** il carico pesante e lento è efficace nelle tendinopatie (Beyer 2015: tendine d'Achille); il Nordic curl dimezza gli infortuni ai femorali (van Dyk 2019); l'allenamento della forza riduce gli infortuni da sovraccarico (Lauersen 2018).
- **Progressione:** isometrie → movimento lento con range senza dolore → carico crescente → velocità e salti → gesto dello sport **(euristica)**.
- **Monitoraggio del dolore:** durante l'esercizio il dolore resta basso e stabile e torna al livello di partenza entro la mattina dopo (modello di Silbernagel 2007); altrimenti si cambia esercizio o si riduce.

### 9.11 Principianti
- **ACSM 2009:** 2-3 sedute full body, 1-3 serie da 8-12 ripetizioni al 60-70%, multiarticolari e monoarticolari, macchine e pesi liberi.
- **Regole di Davide:** 3 × 10 sui principali e 2 × 12 sugli altri; al più 6 esercizi; gli stessi movimenti in ogni seduta, dal 23/12 con un esercizio diverso per scheda (prima: le stesse cinque o sei basi, circa dieci esercizi nella settimana; Luca: *«Esercizi diversi di default»*); una nota tecnica per ogni esercizio; prima le versioni a due gambe e le macchine.
- **Progressione:** di seduta in seduta, finché dura (§11.4).

### 9.12 Salute generale
- **OMS 2020** (Bull 2020): esercizi di rinforzo per tutti i grandi gruppi almeno 2 giorni a settimana, oltre all'attività aerobica.
- **ACSM** (Garber 2011): ogni grande gruppo 2-3 giorni a settimana, 2-4 serie; 8-12 ripetizioni per la forza, 10-15 per chi è anziano o inizia, 15-20 per la resistenza muscolare.
- Full body 2-3 volte, 1-3 serie, 8-12 ripetizioni, 2-3 RIR; mobilità e core.

---

## 10. METODI DI ALLENAMENTO

### 10.1 Periodizzazione
**Evidenze d'insieme:** un programma periodizzato dà un po' più forza di uno non periodizzato (Williams 2017; Moesgaard 2022); per l'ipertrofia la differenza non si vede (Moesgaard 2022). Lineare e ondulata danno risultati di forza simili (Harries 2015). Il vantaggio della periodizzazione cresce con il livello: un principiante progredisce con qualunque programma ragionevole. I modelli sono descritti nei testi di riferimento (Bompa e Buzzichelli 2019; Zatsiorsky e Kraemer 2006; Verkhoshansky e Siff 2009).

| Modello | Come funziona | Esempio | Per chi | Evidenze |
|---|---|---|---|---|
| **Progressione semplice** (nessuna periodizzazione) | Stesse serie e ripetizioni; sale il carico | 3 × 5 per mesi, +2,5 kg a seduta | L0-L2 | Effetto principiante (Rippetoe e Baker) |
| **Lineare** (tradizionale) | Blocchi di 3-6 settimane: il volume scende, l'intensità sale | 3 × 12 → 4 × 8 → 5 × 5 → 5 × 3 | L2-L4 | Williams 2017; Harries 2015 |
| **Lineare inversa** | Dall'intensità al volume | 5 × 3 → 3 × 12 | Sport di resistenza verso la gara | Poche evidenze **(euristica)** |
| **Ondulata giornaliera** (DUP) | Range diversi nella stessa settimana | Lun 4 × 5 · Mer 3 × 10 · Ven 4 × 8 | L2-L5 | Rhea 2002; Zourdos 2016b |
| **Ondulata settimanale** (WUP) | Il range cambia di settimana in settimana | 3 × 10 · 4 × 8 · 5 × 5 · scarico | L2-L4 | Harries 2015 |
| **A blocchi** | Accumulo (volume) → trasformazione (intensità) → realizzazione (picco), 2-6 settimane ciascuno | 4 + 3 + 2 settimane verso un test | L4-L5, atleti | Issurin 2010 |
| **Coniugata** (Westside) | Nella stessa settimana sforzo massimale, sforzo dinamico e lavoro a ripetizioni; l'esercizio massimale cambia ogni 1-3 settimane | Lun squat massimale (variante), Gio squat dinamico 8-10 × 2 al 50-60% | L4-L5 powerlifting | Simmons 2007; pratica, poche evidenze controllate **(euristica)** |

**In Myono oggi:** le schede restano uguali e la progressione è sui carichi (`LoadProgression`). La variazione dentro la settimana è possibile (due schede dello stesso tipo cambiano variante e accessori: regola A), quindi una forma di ondulata giornaliera si scrive dando ripetizioni diverse allo stesso schema in due schede. La variazione fra le settimane (lineare, a blocchi) chiede schede nuove a ogni blocco: oggi non c'è.

### 10.2 Autoregolazione con RPE e RIR
- **Che cosa è:** il carico del giorno si sceglie per chiudere le ripetizioni previste a un RIR dato (es. 3 × 8 a 2 RIR), invece che da una %1RM fissa.
- **Evidenze:** a parità di serie e ripetizioni, l'autoregolazione con RPE dà guadagni di forza simili o un poco migliori del carico in percentuale (Helms 2018); si adatta da sola alle giornate buone e cattive.
- **Varianti:** carico dal RIR in tutte le serie; **serie di testa + serie a scalare** (una serie pesante a RPE 8, poi serie al −5-10%); **arresto per fatica** (serie finché l'RPE non sale di 1-2 punti) **(euristica)**.
- **Limiti:** i principianti stimano male il RIR (Halperin 2022): per loro un RIR alto (3-4) e il criterio delle ripetizioni chiuse.
- **In Myono:** l'atleta sceglie il carico, la schermata propone; lo schema ha serie uguali, quindi la serie di testa con le serie a scalare non si scrive.

### 10.3 Allenamento basato sulla velocità (VBT)
- **Il principio:** per ogni esercizio c'è una relazione quasi lineare fra carico e velocità della concentrica; la velocità di un carico dice la %1RM del giorno (González-Badillo 2010).
- **Velocità all'1RM** (velocità minima): circa 0,15-0,20 m/s nella panca, 0,25-0,35 m/s nello squat **(euristica, variabile per persona)**.
- **Perdita di velocità nella serie** come misura della fatica (Sánchez-Medina 2011): fermare la serie a una perdita del 10-20% dà forza simile e più potenza di una perdita del 40%, che dà più ipertrofia (Pareja-Blanco 2017).

| Zona di velocità (m/s, media della concentrica) | Qualità **(euristica)** |
|---|---|
| > 1,3 | Velocità |
| 1,0-1,3 | Velocità-forza |
| 0,75-1,0 | Potenza |
| 0,5-0,75 | Forza-velocità |
| < 0,5 | Forza massima |

- **In Myono:** la velocità non si misura; il metodo resta nella guida per chi usa un sensore (Weakley 2021).

### 10.4 Tecniche avanzate
| Tecnica | Come | Evidenze | Quando | Livello min. | Nello schema di Myono |
|---|---|---|---|---|---|
| **Superserie di antagonisti** | Due esercizi di muscoli opposti alternati (panca e rematore) | Stesso volume in meno tempo, poca perdita di prestazione (Weakley 2017) | Poco tempo | L1 | Ordine consecutivo + nota; recupero dopo la coppia |
| **Superserie stesso gruppo** | Due esercizi dello stesso muscolo senza pausa | Più fatica, risultati simili (Krzysztofik 2019) | Ipertrofia, poco tempo | L3 | Nota |
| **Drop set** | Al cedimento si scala il carico del 20-30% e si continua | Ipertrofia simile in meno tempo (Krzysztofik 2019) | Ultima serie di isolamento o macchina | L3 | Nota sull'ultima serie |
| **Rest-pause / myo-reps** | Serie al cedimento, 10-20" di pausa, mini-serie | Efficienti nel tempo (Krzysztofik 2019) | Ipertrofia, isolamento | L3 | Nota |
| **Cluster** | Pause di 10-30" dentro la serie | Forza e ipertrofia simili, velocità e potenza conservate (Tufano 2017; Davies 2021) | Forza e potenza, L4-L5 | L3 | Non si scrive (pausa dentro la serie) |
| **Piramidi** | Ripetizioni che scendono e carico che sale (o il contrario) | Nessun vantaggio dimostrato sulle serie uguali **(euristica)** | Preferenza | L2 | Non si scrive (ripetizioni diverse fra le serie) |
| **BFR** (restrizione del flusso) | Carichi del 20-40% con un manicotto alla radice dell'arto | Ipertrofia simile ai carichi alti, meno forza (Lixandrão 2018) | Rientro, chi non può caricare | L2, con strumento e misura della pressione | Non si propone: serve un manicotto e una misura (Patterson 2019) |
| **Eccentriche accentuate** | Fase eccentrica lenta o con sovraccarico | Leggero vantaggio di ipertrofia (Schoenfeld 2017c); Nordic per i femorali (van Dyk 2019) | Rientro, tendini, femorali | L1 (lente), L3 (sovraccarico) | Nota sul tempo; Nordic curl è nel catalogo |
| **Isometrie** | Tenute a un angolo | Forza specifica dell'angolo; a muscolo allungato anche ipertrofia (Oranchuk 2019); abbassano la pressione a riposo (Edwards 2023) | Core, rientro, ipertensione | L0 | Esercizi segnati `secs` |
| **Formati a tempo** (EMOM, AMRAP, circuiti) | Lavoro a tempo fisso | Condizione **(euristica)** | Hyrox, CrossFit, poco tempo | L2 | Allenamenti del catalogo (`WorkoutCatalog`), non le schede |
| **Pliometria** | Salti con contatto breve | Economia di corsa, potenza (Blagrove 2018) | Sport | L1 (salti bassi) | Schema `POWER` |

### 10.5 Allenamento concorrente e interferenza con la corsa
**Evidenze:**
- L'interferenza esiste soprattutto per la potenza e un po' per l'ipertrofia; la forza massima ne risente poco (Hickson 1980; Wilson 2012; Schumann 2022).
- È maggiore con la **corsa** che con la bici, e cresce con la frequenza e la durata della resistenza (Wilson 2012).
- È maggiore nella **stessa seduta** che a ore di distanza; separare le due sedute di più ore la riduce (Robineau 2016; Schumann 2022).
- Nella stessa seduta, la forza prima della resistenza dà più forza alle gambe (Murlasits 2018).

**Regole pratiche:**

| Regola | Valore |
|---|---|
| Forza pesante per le gambe prima di una seduta chiave di corsa | Mai nelle 24 h prima (MODULO-CORSA §2); niente gambe né polpacci il giorno prima di una seduta dura (regola H) |
| Stesso giorno di una seduta dura | Corsa prima, forza dopo, a ≥ 6 h di distanza se possibile **(euristica)**; tiene facili i giorni facili (GUIDA-CORSA §12.1) |
| Giorno libero | Le regole di Davide lo preferiscono: la scheda va su un giorno libero prima di uno con un'altra seduta (H); il §20 mette a confronto le due scelte |
| Volume | Basso: 4-8 serie per gruppo a settimana, 3-4 × 3-6 sui fondamentali |
| Sforzo | Lontano dal cedimento: 2-4 RIR |
| Settimane prima di una gara A | Mantenimento; nessuna seduta pesante negli ultimi 7-10 giorni (GUIDA-CORSA §12.1) |
| Con un dolore che la corsa carica | La zona si allena in palestra con controllo (§14.5) |

### 10.6 Che cosa si scrive nello schema di oggi
| Si scrive | Non si scrive (resta nella guida) |
|---|---|
| Esercizi, ordine, serie, un intervallo di ripetizioni (dal 21/12), un recupero sulla griglia di 30, un RIR o il cedimento dove serve (dal 21/12) | Un carico (mai) |
| Il giorno di ogni scheda | Ripetizioni diverse fra le serie (piramidi, serie di testa con serie a scalare) |
| Una nota per esercizio (un'indicazione tecnica: tempo, serie di avvicinamento, superserie) | Pause dentro la serie (cluster) |
| Il `why` della scheda | Nelle note «ripetizioni in riserva» (regola K): il RIR ha il suo campo dal 21/12 |
| Schede diverse nella stessa settimana (ondulata giornaliera) | La variazione fra le settimane (blocchi): le schede restano, cambiano i carichi |

---

## 11. PROGRESSIONI, SCARICO E STALLO

### 11.1 I modelli di progressione
| Modello | Regola | Per chi | Evidenze |
|---|---|---|---|
| **Per carico** (lineare) | Ripetizioni fisse; quando sono tutte chiuse, si sale di un passo | L0-L2; fondamentali | Rippetoe e Baker; pratica |
| **Doppia progressione** | Un intervallo (es. 3 × 8-12): si aggiungono ripetizioni finché tutte le serie arrivano in cima, poi un passo di carico e si riparte dal basso | L1-L4; complementari, ipertrofia, manubri e macchine | Plotkin 2022: progredire per ripetizioni o per carico dà risultati simili |
| **Per ripetizioni a carico fisso** | Stesso carico, una ripetizione in più alla volta | Casa con manubri, corpo libero | Plotkin 2022 |
| **Per serie** | +1 serie per gruppo a settimana dal MEV verso il MAV, poi scarico | L3-L5, ipertrofia | **(euristica)**, Israetel |
| **Per sforzo** | RIR che scende nel blocco: 3 → 2 → 1 → 0-1, poi scarico | L2-L5 | **(euristica)** |
| **A gradini** | 3 settimane a salire (+2-5% a settimana), 1 di scarico | L2-L4 | **(euristica)** |
| **Della difficoltà** (corpo libero, calisthenics) | Leva più lunga, appoggio ridotto, range più ampio, una gamba o un braccio, zavorra | Corpo libero | Pratica |
| **Della densità** | Stesso lavoro in meno tempo | Condizione | **(euristica)** |

**Ordine dentro un esercizio:** prima le ripetizioni (fino al bersaglio), poi il carico, poi le serie, poi la densità. Mai due variabili insieme nella stessa settimana.

### 11.2 La regola di Myono (`LoadProgression`)
La schermata della seduta propone di salire di carico su un esercizio solo quando:

| Domanda | Risposta |
|---|---|
| Le ripetizioni previste sono chiuse? | Sì, su tutte le serie dell'ultima seduta |
| È il momento? | Almeno 2 sedute di fila chiuse al carico di adesso, e almeno quante l'atleta ne fa di solito fra due aumenti di quell'esercizio (al più 4) |
| L'andamento? | Non in calo (`ExerciseTrends`) |
| Il check-up? | Fatica o indolenzimento sotto 4 su 5 |
| Di quanto? | Il salto abituale dell'atleta (la mediana dei salti fatti), sulla griglia dei suoi carichi |
| Tetti? | Mai più di 5 kg né di un decimo del carico, ma mai meno di un passo della griglia |

Con un numero solo di ripetizioni (regola E) la progressione di Myono è **per carico**, con una conferma su due sedute. La doppia progressione con un intervallo è al §20.

### 11.3 Il passo di carico per attrezzo
| Attrezzo | Passo tipico | In Myono |
|---|---|---|
| Bilanciere, gambe (squat, stacco, hip thrust) | 2,5-5 kg | 2,5 kg di partenza, poi la mediana dell'atleta; ≤ 5 kg e ≤ 10% |
| Bilanciere, spinte (panca, military) | 1-2,5 kg (dischi frazionari) | Come sopra |
| Manubri | 1-2 kg per manubrio | 2 kg (4 se l'atleta ha sempre saltato di più) |
| Macchina o cavo | Un piastrino della pila (2,5-5 kg) | 5 kg se i carichi dell'atleta sono multipli di 5 |
| Kettlebell | 4 kg (8, 12, 16, 20, 24) | 4 kg |
| Corpo libero | +1-2 ripetizioni, poi la variante più dura | — |

### 11.4 La progressione per livello
| Livello | Ritmo di progresso | Struttura **(euristica)** |
|---|---|---|
| L0-L1 | Di seduta in seduta | Progressione per carico su 3 × 10 o 3 × 5; nessuno scarico programmato nelle prime 8-12 settimane, scarico quando le ripetizioni non si chiudono più |
| L2 | Di settimana in settimana | Doppia progressione o ondulata; scarico ogni 5-8 settimane |
| L3 | Su 2-4 settimane | Mesocicli di 4-6 settimane, varianti a rotazione |
| L4-L5 | Su blocchi di 4-8 settimane | Blocchi e ondulata; picchi verso i test |

### 11.5 Un mesociclo tipo per l'ipertrofia (L3, 5 settimane) **(euristica)**
| Settimana | Serie per gruppo | Sforzo | Note |
|---|---|---|---|
| 1 | MEV (es. 10) | 3 RIR | Carichi dal blocco precedente |
| 2 | +1-2 | 2 RIR | |
| 3 | +1-2 | 1-2 RIR | |
| 4 | +1-2 (verso il MAV) | 0-1 RIR sull'isolamento | Se compaiono segnali di stallo (§11.7), scarico anticipato |
| 5 | Scarico: −40-50% delle serie | 3-4 RIR | Poi un nuovo blocco con varianti nuove |

### 11.6 Scarico (deload)
- **Che cosa è:** un periodo breve di stress ridotto per smaltire la fatica accumulata. Il consenso fra allenatori (Bell 2023): circa una settimana, ogni 4-8 settimane, riducendo soprattutto il volume e lo sforzo; il carico può restare simile.
- **Evidenze dirette:** poche. Una settimana di stop totale a metà di un programma non ha cambiato l'ipertrofia e ha ridotto un poco la forza (Coleman 2024): lo scarico non è un rischio, ma nemmeno un acceleratore.

| Scarico | Regola **(euristica)** |
|---|---|
| Quando, programmato | Ogni 4-8 settimane (L2-L5); ogni 3-4 per master e rischio alto; L0-L1 solo quando serve |
| Quando, reattivo | Due o più segnali di stallo del §11.7 |
| Durata | 5-7 giorni |
| Volume | −30-50% delle serie (in Myono: un esercizio o una serie in meno, dagli accessori) |
| Sforzo | +2-3 RIR |
| Carico | Uguale o −10% |
| Frequenza | Uguale |

**In Myono oggi:** la palestra non ha uno scarico programmato; lo scarico dei piani a schede (`LoadGrowth`, una settimana su quattro al 65%) vale per gli altri sport, non per la palestra. Con sonno, stress o fatica alti nei check-up le regole tolgono una serie, prima dagli accessori (regola H).

### 11.7 Segnali di stallo e che cosa fare
| Segnale | Soglia **(euristica)** | Azione |
|---|---|---|
| Ripetizioni non chiuse allo stesso carico | 2 sedute di fila su un esercizio | Ripetere il carico; alla terza, −5-10% e risalire |
| e1RM fermo o in calo | 3-4 settimane | Cambiare variante o range; controllare sonno e altro sport |
| Più sforzo per lo stesso lavoro | RPE di seduta +2 per 2 sedute | Una serie in meno; scarico se dura |
| Fatica o indolenzimento del check-up | ≥ 4 su 5 per 2-3 giorni | Niente aumenti (`LoadProgression`); una serie in meno |
| Dolore articolare nuovo | ≥ 3 | §14.5 |
| Motivazione e aderenza in calo | 2 settimane | Varianti nuove, sedute più corte |
| Stallo su tutti gli esercizi | 2-3 settimane | Scarico, poi un blocco nuovo |

### 11.8 Rientro dopo una pausa
La forza si conserva bene fino a circa 3 settimane di stop (McMaster 2013) e torna più in fretta di quanto si sia costruita. Il Core (`CORE.md` §6) dà la tabella del volume; in palestra **(euristica)**:

| Durata dello stop | Serie | Sforzo | Carichi (li propone l'app) | Varianti |
|---|---|---|---|---|
| ≤ 7 giorni | Come prima | Come prima | Come prima | Come prima |
| 8-21 giorni | −1 serie per esercizio per una settimana | +1 RIR | −5-10% | Come prima |
| 3-8 settimane | 2 × 10 e 2 × 12 (regola E) per 2 settimane | ≥ 3-4 RIR | −20-30% | Le stesse in ogni scheda della settimana (regola C) |
| > 8 settimane | Come il livello sotto (regola D), poi progressione da principiante | ≥ 3-4 RIR | Nuovo test dopo 3-4 settimane | Prima le più semplici |

---

## 12. TEST E VALUTAZIONI

### 12.0 Regole generali per tutti i test
- **Niente 1RM diretto** per L0-L1, con un dolore ≥ 3 nella zona che il test carica, in gravidanza, con uno screening positivo, oltre i 65 anni senza esperienza: per loro si stima (§12.2) o si usano i test funzionali (§12.5).
- Dopo almeno un giorno senza gambe pesanti; alla stessa ora e con lo stesso riscaldamento del test precedente.
- Mai nella settimana di scarico, né nei 7-10 giorni prima di una gara dello sport principale.
- Bilanciere con fermi di sicurezza o con un assistente.

### 12.1 1RM diretto (protocollo NSCA, adattato)
1. Riscaldamento generale 5-10 minuti.
2. 5-10 ripetizioni al 40-60% dell'1RM stimato; 1' di pausa.
3. 3-5 ripetizioni al 60-80%; 2' di pausa.
4. 2-3 ripetizioni all'80-90%; 2-4' di pausa.
5. Tentativi singoli: +5-10% (gambe) o +2,5-5% (busto) dopo ogni riuscita, 3-5' di pausa; l'1RM entro 3-5 tentativi.

L'1RM misurato così è molto ripetibile (Grgic 2020). Vale per L3+ su alzate eseguite con tecnica valida.

### 12.2 Massimale stimato (e1RM)
- Da una serie a **3-6 ripetizioni** chiusa vicino al cedimento la stima è più affidabile che da serie lunghe (Reynolds 2006); oltre 10 ripetizioni l'errore cresce molto (LeSuer 1997).
- Le formule sottostimano spesso lo stacco (LeSuer 1997) e variano fra esercizi e persone.

| Formula | e1RM | Note |
|---|---|---|
| **Brzycki** | `kg × 36 / (37 − rip)` | Usata da Myono per squat, panca e stacco (`StrengthTestLoads`); valida fino a circa 10 ripetizioni |
| **Epley** | `kg × (1 + rip / 30)` | Simile a Brzycki intorno a 10 ripetizioni, più alta sotto |
| **Lombardi** | `kg × rip^0,10` | Più bassa delle altre nelle serie lunghe |
| **Mayhew** | `100 × kg / (52,2 + 41,9 × e^(−0,055 × rip))` | Fra le più accurate in panca (LeSuer 1997) |
| **Wathan** | `100 × kg / (48,8 + 53,8 × e^(−0,075 × rip))` | Come Mayhew |
| **Con il RIR** | Nella formula si mette `rip + RIR` | **(euristica)**: una serie da 5 a 2 RIR vale come 7 ripetizioni al cedimento |

### 12.3 Test a ripetizioni massime
| Test | Come | Uso |
|---|---|---|
| Piegamenti massimi | Ripetizioni pulite senza pausa (inclinati per chi non ne fa 5) | Forza-resistenza del busto, livello a corpo libero |
| Trazioni massime | Presa prona, dal braccio teso al mento sopra la sbarra | Livello (§2.5), dose delle trazioni (regola C: serie ≤ ⅔ del massimo) |
| Ripetizioni a una % fissa | Massime ripetizioni al 70% dell'1RM | Resistenza muscolare |
| Ultima serie al massimo (AMRAP) | L'ultima serie di un fondamentale fino a 1 RIR | Aggiornare l'e1RM senza un test **(euristica)** |
| Tenuta del plank | Secondi con la posizione corretta | Riferimento per il core, non una misura di forza |

### 12.4 Forza relativa
- `forza relativa = 1RM / peso corporeo`: la scala del §2.5.
- Per confrontare persone di peso diverso le federazioni usano coefficienti (Wilks, DOTS, IPF GL); in Myono basta il rapporto, con la cautela del §2.5 per i pesi alti.

### 12.5 Test per principianti, over 60 e rientro
| Test | Come | Riferimento |
|---|---|---|
| **Alzarsi dalla sedia in 30"** | Ripetizioni complete con le braccia incrociate | Jones 1999: forza delle gambe nell'anziano |
| **Timed Up and Go** | Alzarsi, camminare 3 m, girarsi, sedersi | Podsiadlo 1991: mobilità, rischio di caduta |
| **Forza della presa** (dinamometro) | Migliore di 2-3 prove per mano | Leong 2015: predice la salute nel tempo |
| **5RM o 10RM su una macchina** | Leg press, chest press, lat machine | Stima dell'1RM senza bilanciere |
| **Equilibrio su una gamba** | Secondi a occhi aperti, poi chiusi | **(euristica)** |

### 12.6 Potenza
- **Salto con contromovimento:** altezza (con un'app o un tappeto); segue la fatica neuromuscolare.
- **Lancio della palla medica:** distanza; potenza del busto.
- In Myono non si misurano: restano come riferimento.

### 12.7 Il test di forza di Myono (come lo fa l'app)
- **Una scheda per atleta** (`StrengthTestCard`): squat con bilanciere, panca piana, stacco da terra; tre serie per alzata, due a salire e una al carico più alto che si solleva 5 volte pulite (8, 5, 5), 3' di recupero.
- **Il risultato** viene dalla serie spuntata più pesante di ogni alzata; l'atleta lo conferma.
- **Il massimale stimato** lo calcola Java con Brzycki; il carico per le ripetizioni di una scheda con **2 ripetizioni in riserva**, al mezzo disco (2,5 kg) per difetto, proposto quando cambia di almeno un mezzo disco. L'atleta lo accetta o no.
- **Vale 60 giorni**; un test della disciplina nei 60 giorni prima dell'inizio di un piano vale come il test d'inizio.

### 12.8 Calendario dei test
| Livello | Frequenza **(euristica)** | Dove nel blocco |
|---|---|---|
| L0-L1 | Nessun 1RM; e1RM dalle serie di ogni seduta; test funzionali ogni 8-12 settimane | — |
| L2-L3 | e1RM dai record; test di 3-5RM ogni 8-12 settimane | Alla fine di un blocco, dopo lo scarico |
| L4-L5 | 1RM o 2-3RM a fine blocco, o prima di una gara | Settimana di realizzazione |
| Sport di resistenza | All'inizio del piano e a metà; mai nelle 2 settimane prima della gara | Fase di base |

---

## 13. METRICHE E MONITORAGGIO DEL CARICO

### 13.1 Carico esterno (che cosa si è fatto)
| Metrica | Calcolo | Uso | Note |
|---|---|---|---|
| **Serie allenanti per gruppo** | Serie dirette + ½ delle indirette, per settimana | Il volume (§4) | La metrica più utile per l'ipertrofia |
| **Volume-carico** (tonnellaggio) | Σ serie × ripetizioni × kg | Andamento di un esercizio nel tempo | Non confronta esercizi diversi; cresce anche con le serie leggere |
| **e1RM per esercizio** | Brzycki o Epley sulla serie migliore della seduta | Andamento della forza | Più stabile se dalle serie a 3-6 ripetizioni |
| **Intensità relativa media** | kg medio delle serie di lavoro / 1RM | Quanto pesante è il blocco | — |
| **Ripetizioni chiuse** | % delle serie con tutte le ripetizioni previste | Adeguatezza della scheda, base della progressione | In Myono la usa `LoadProgression` |
| **INOL** **(euristica)** | Σ ripetizioni / (100 − %1RM), per esercizio e seduta | Dose di un'alzata (Hristov) | 0,4-1 per seduta tipico; > 2 molto duro |

### 13.2 Carico interno (quanto è costato)
| Metrica | Calcolo | Note |
|---|---|---|
| **RPE della seduta** | Scala 1-10, 10-30 minuti dopo la fine | Valido anche per la palestra (Day 2004). In Myono: «Quanto hai spinto?», da 1 a 10 |
| **sRPE-carico** | RPE della seduta × minuti | Somma con la corsa e gli altri sport sulla stessa scala (Foster 2001) |
| **RPE per serie** | Scala del §3.3 | Utile agli L3+; ai principianti con cautela |

### 13.3 Modelli di carico **(euristica)**
| Modello | Formula | Interpretazione |
|---|---|---|
| **Monotonia** (Foster) | Media del carico giornaliero / deviazione standard, sulla settimana | > 2: settimana troppo uniforme |
| **Strain** | Carico settimanale × monotonia | Picchi associati a malattie e sovraccarico (Foster 1998) |
| **ACWR** | Carico acuto (7 giorni) / cronico (28 giorni) | Solo segnale «morbido» (Impellizzeri 2020) |
| **Variazione settimanale delle serie** | Serie della settimana / della precedente | > 1,2 per gruppo: salita rapida |

### 13.4 Prontezza
| Indicatore | Soglia **(euristica)** | Azione |
|---|---|---|
| Fatica del check-up | ≥ 4 su 5 | Niente aumenti di carico; una serie in meno dagli accessori |
| Indolenzimento (DOMS) | ≥ 4 su 5, o un DOMS segnalato | Carichi della zona −5-10% (la schermata lo fa) |
| Sonno | < 6 h per 2 notti | Una serie in meno; niente test |
| Dolore | ≥ 3 nella zona | §14.5 |
| Prestazione del primo fondamentale | −5% o più sulle stesse ripetizioni | Seduta più leggera; niente serie al limite |

### 13.5 Indicatori di progresso
| Indicatore | Calcolo | Che cosa indica |
|---|---|---|
| e1RM nel tempo | Per alzata, a 4-8 settimane | Forza |
| Ripetizioni allo stesso carico | Per esercizio | Forza-resistenza, progressione |
| Record | Carico × ripetizioni migliori | Motivazione, livello |
| Aderenza | Sedute fatte / previste | Adeguatezza del piano |
| Misure corporee | Circonferenze, foto (non conservate dall'app) | Ipertrofia, ricomposizione |

### 13.6 Cruscotto minimo per Myono
- **Ogni seduta:** serie spuntate con carico e ripetizioni; RPE della seduta; dolore se c'è.
- **Ogni settimana:** serie per gruppo; ripetizioni chiuse; sRPE-carico con gli altri sport.
- **Ogni 4-8 settimane:** e1RM dei fondamentali; test se serve.

---

## 14. REGOLE DI ADATTAMENTO, DOLORE E INFORTUNI

### 14.1 Sedute saltate **(euristica)**
| Situazione | Azione |
|---|---|
| Una scheda saltata | Si riprende dalla scheda successiva nell'ordine; non si fanno due schede in un giorno |
| La scheda delle gambe saltata e la settimana ha una seduta dura vicina | Si sposta solo se resta il giorno libero prima della seduta dura (regola H); altrimenti si salta |
| 1 settimana senza palestra | Si riprende come prima |
| 2-3 settimane | §11.8 |
| > 3 settimane | §11.8; nuovo test dopo 3-4 settimane |

### 14.2 Risposta alle sedute
| Segnale | Azione |
|---|---|
| Ripetizioni chiuse con margine (RIR ≥ 4 sull'ultima serie) | La schermata propone di salire prima (`LoadProgression`); il modello non cambia la scheda |
| Ripetizioni non chiuse in 2 sedute di fila | Carico −5-10% sull'esercizio (proposta della schermata) |
| RPE della seduta ≥ quello atteso + 2 per 2 sedute | Una serie in meno dagli accessori; scarico se dura |
| La seduta dura più dei minuti chiesti | Via prima l'isolamento (regola G) |
| La seduta finisce molto prima | Un movimento che manca o un gruppo che la settimana serve poco (regola E) |

### 14.3 Prontezza e fatica
- Sonno scarso, stress alto o fatica alta nei check-up recenti: una serie in meno, prima dagli accessori (regola H).
- Niente aumento di carico con fatica o indolenzimento ≥ 4 su 5 (`LoadProgression`).
- Con malattia e febbre niente allenamento; si riprende 24-48 h dopo (`CORE.md` §8).

### 14.4 Indolenzimento muscolare (DOMS)
- Il DOMS non è un infortunio e non è una misura dello stimolo.
- La zona indolenzita si allena: la schermata abbassa i carichi (95% da 3-4, 90% da 5 in su, `PainAdaptation`).
- È più forte dopo eccentriche nuove e dopo una pausa: per questo i primi rientri sono lontani dal cedimento.

### 14.5 Dolore e infortuni (il modello non diagnostica)
**Chi fa che cosa:**
- Il **dolore lo dice l'atleta**, con un numero da 1 a 10 chiesto dai bottoni, e una zona e un lato da elenchi chiusi.
- Il **catalogo lo applica Java** prima che il modello lo veda (`GymCatalogue`), per fascia:

| Dolore nella zona | Che cosa toglie il catalogo | Che cosa fa la schermata della seduta | Che cosa fa il modello |
|---|---|---|---|
| **1-2** (lieve) | Niente | Propone i carichi della zona al 90% | Tiene gli esercizi |
| **3-5** (medio), o un infortunio che limita ancora | Gli esercizi **pesanti** della zona: multiarticolari a peso libero, trasporti, esplosivi | Propone di sostituire l'esercizio della zona; se resta, carichi all'80% | Usa le varianti guidate e sorrette che restano (pressa, macchina, cavo, isolamento) |
| **≥ 6** (forte) | **Ogni** esercizio che carica la zona | Propone di lasciare fuori l'esercizio della zona; se resta, carichi al 50% nei primi tre giorni, poi all'80% | Allena il resto del corpo; non cerca un sostituto della zona |
| **Spalla ≥ 3**, o infortunio aperto | Spinte e trazioni verticali, tutto il lavoro sopra la testa | — | Niente curl su panca inclinata, distensioni da sdraiato, dip, bilanciere dietro la schiena; prese neutre e sorrette (regola I) |
| **≥ 4** su un'articolazione | — | — | Niente isolamento dei muscoli di quell'articolazione (regola I) |

- **Per ogni altro dolore o limite letto nel ritratto** (un infortunio scritto a parole, un esercizio sconsigliato): niente carico pesante sulla zona, esercizi sorretti e controllati intorno, mai un esercizio che all'atleta è stato detto di evitare (regola I).
- **Un esercizio che carica una zona dolente in modo indiretto** si cambia, o ha una nota che dice come farlo.

**Un referto medico non sospende l'allenamento di una zona.** Un referto (una visita, un'ecografia, una risonanza) che nomina un infortunio:
- non toglie la zona dalla settimana e non fa aspettare un «via libera» che l'app non ha;
- la zona si allena **con controllo**: esercizi guidati e sorretti, macchine e cavi, isometrie, range senza dolore, ripetizioni lente; **senza il lavoro pesante a carico libero**;
- il `why` e le note dicono **cosa fare**, non cosa manca («per il ginocchio, la pressa con discesa lenta e la leg extension leggera», non «niente squat finché il medico non dà l'ok»);
- quando un dolore ha fatto lasciare fuori qualcosa, si nomina il dolore, non la palestra (regola K).

**Restano i segnali d'allarme del Core** (`CORE.md` §3): dolore toracico, svenimenti, palpitazioni, dolore osseo localizzato, febbre. Lì non si progetta lavoro intenso e si consiglia il medico o il fisioterapista. Non si diagnostica e non si danno consigli di cura.

**Durante l'esercizio** **(euristica, dal modello di Silbernagel 2007):** un dolore che resta basso e stabile e torna al livello di partenza entro la mattina dopo è accettabile; uno che sale di più di 2 punti durante la serie o il giorno dopo chiede di cambiare esercizio o di ridurre il range.

### 14.6 Un infortunio guarito
- Si allena, non si dimentica: il tessuto che si è fatto male riceve il suo lavoro di forza controllato **due volte a settimana** (regola I).
- Esempio della regola: dopo un problema al tendine d'Achille o al polpaccio, calf raise a ginocchio teso e a ginocchio piegato, 3-4 serie lente ogni volta (coerente con Beyer 2015).
- Dopo i femorali: Nordic curl o leg curl con eccentrica lenta (van Dyk 2019).

### 14.7 Vicino a una gara dello sport principale
- Regola H di Davide: **entro 14 giorni** dalla gara la palestra è di mantenimento: le stesse alzate, una serie in meno.
- GUIDA-CORSA §12.1 e MODULO-CORSA §8: **nessuna seduta pesante negli ultimi 7-10 giorni**.
- La letteratura sul taper: volume −40-60%, intensità mantenuta (Bosquet 2007). Il confronto è al §20.

### 14.8 Sovraccarico e sovrallenamento
- **Sovraccarico funzionale:** pochi giorni di prestazione in calo dopo un blocco duro, poi ripresa. È normale.
- **Non funzionale:** prestazione in calo per più di 2 settimane nonostante il riposo, sonno e umore alterati, dolori diffusi.
- **Azione:** 1-2 settimane di scarico (§11.6), controllo del carico degli altri sport e del sonno; un medico se i sintomi durano oltre 2-3 settimane.

---

## 15. POPOLAZIONI SPECIALI

| Popolazione | Regole | Fonte |
|---|---|---|
| **Over 60** | Forza 2-3 volte a settimana, 1-3 serie, 6-12 ripetizioni al 70-85%; lavoro di potenza (concentrica veloce al 40-60%); equilibrio e trasporti. Regola I: ogni settimana un hinge o un ponte a due gambe e un trasporto caricato, e in ogni scheda un esercizio di equilibrio facile e sorretto (step-up tenendosi). Prima le varianti a due gambe e le macchine | Fragala 2019; Peterson 2010; Sherrington 2019 |
| **Osteoporosi o osteopenia** | Il carico alto e gli impatti, introdotti con gradualità e supervisione, migliorano densità ossea e funzione; niente flessione del tronco caricata | Watson 2018 (LIFTMOR) |
| **Under 18** | Programmi supervisionati, tecnica prima del carico, 2-3 sedute; i carichi alti non sono vietati dopo una tecnica valida; niente 1RM senza supervisione | Faigenbaum 2009; Lloyd 2014 |
| **Gravidanza** | Con l'ok del medico (Core §9); intensità moderata; dopo il primo trimestre niente posizione supina prolungata; niente apnea; niente esercizi con rischio di caduta o di colpo all'addome; niente test | ACOG 2020; Mottola 2018 |
| **Post-parto** | Pavimento pelvico e addome prima dei carichi alti e degli impatti; progressione lenta | ACOG 2020 |
| **Ipertensione** | Forza dinamica e isometrie abbassano la pressione a riposo; niente apnea prolungata; carichi moderati, RIR 2-3; con pressione non controllata, medico prima | Edwards 2023; ACSM 2009 |
| **Diabete di tipo 2** | Forza 2-3 volte a settimana, tutti i grandi gruppi; con retinopatia proliferativa niente carichi alti con apnea | Colberg 2016 |
| **Obesità (IMC ≥ 30)** | Macchine e panche, niente lavoro a terra e salti all'inizio; il volume conta più del dispendio della seduta | **(euristica)** |
| **Mal di schiena cronico aspecifico** | L'esercizio è indicato; progressione dal controllato al libero; hinge con range e carico che non aumentano il dolore | **(euristica)**; §14.5 |
| **Donne** | Stessi principi e range; adattamenti relativi simili agli uomini | Roberts 2020 |
| **Beta-bloccanti** | In palestra non cambia niente: ripetizioni e RIR | — |
| **Principianti oltre i 40 anni senza esperienza** | Come L0 per 4-8 settimane, poi la progressione normale | **(euristica)** |

---

## 16. ALGORITMO DI GENERAZIONE DI UNA SCHEDA E DI UN PIANO, SCHEMA DATI E CHECKLIST

### 16.1 Procedura per le schede di una settimana

**Passo 0 — Sicurezza.** Screening (§2.1). Con un segnale d'allarme del Core: niente lavoro intenso, si consiglia il medico. Il dolore e gli infortuni non fermano: sono già applicati nel catalogo (§14.5).

**Passo 1 — Dati.** Dall'app: la richiesta (volte, scheda unica o una per volta, divisione, minuti, scopo, luogo, parole dell'atleta, esercizi scelti), il ritratto (record, carichi, storia, note, infortuni, check-up), la settimana (giorni, sedute degli altri sport, sedute dure), il catalogo permesso.

**Passo 2 — Classificazione.** L_forza, L_cap, L_tec e rischio (§2.6). Un atleta con carichi veri sul bilanciere non è un principiante.

**Passo 3 — Obiettivo e parametri.** Dalla tabella del §9.1 e dalla regola E: ripetizioni dei principali e degli altri, volume settimanale per gruppo, recuperi.

**Passo 4 — Divisione.** Dalla regola A (§8.2), o quella chiesta; con un elenco di esercizi, la divisione segue l'elenco.

**Passo 5 — Scheletro per schemi.** Per ogni scheda, gli spazi da riempire:

| Scheda | Spazi |
|---|---|
| Full body | Squat o pressa · spinta · trazione · hinge o ponte · core (+ un monolaterale o un isolamento se c'è tempo) |
| Upper | Spinta orizzontale · trazione orizzontale · spinta verticale · trazione verticale · braccia o spalle |
| Lower | Squat o pressa · hinge · monolaterale · un secondo esercizio per i quadricipiti · femorali o polpacci · core |
| Push / pull / legs | Due multiarticolari dello schema, poi complementari e isolamento dei suoi muscoli |
| Per chi corre | 1-2 fondamentali · forza su una gamba · femorali · polpacci a ginocchio teso e piegato · anche · core |
| Hyrox | 1-2 fondamentali · slitta o trasporto · affondi caricati · wall ball o ergometro · presa |
| Over 60 | Hinge o ponte a due gambe · squat guidato · spinta · trazione · trasporto · equilibrio sorretto |

**Passo 6 — Esercizi.** Per ogni spazio un id dal catalogo permesso, con i criteri del §7.3: richiesta, livello e tecnica, record, obiettivo, caricabilità. Nessun esercizio in due schede, se l'atleta non lo vuole più volte.

**Passo 7 — Ordine.** §7.4.

**Passo 8 — Dosi.** Serie, ripetizioni e recupero dalla regola E e dalla tabella F (§6.1), adattati all'esercizio: il numero sta bene all'esercizio, non solo all'obiettivo.

**Passo 9 — Volume della settimana.** Contare le serie dirette per gruppo: dentro le fasce della regola E e del §4.3; le priorità dell'atleta con il volume più alto; spinta e trazione in equilibrio.

**Passo 10 — Tempo.** `minuti = 8 + Σ serie × (40" di lavoro, 80" per un esercizio a un lato alla volta, + recupero) / 60`. Entro 5' dei minuti chiesti. Se avanza tempo: prima un movimento che manca, poi serie fino ai tetti, poi recuperi più lunghi sui principali. Se manca: via prima l'isolamento.

**Passo 11 — Giorni.** Regola H e §10.5: un giorno libero prima di uno con un'altra seduta; niente gambe né polpacci il giorno prima di una seduta dura; la scheda più pesante per le gambe ad almeno 2 giorni da una seduta dura e 3 dalla prossima; un giorno fra due palestre quando la settimana lo permette.

**Passo 12 — Testi.** Nome, `why` e note (§16.4).

**Passo 13 — Validazione.** La checklist del §16.5; si correggono le schede che non passano e si ricontrolla.

### 16.2 Procedura per un piano di più settimane
Oggi Myono ripete le stesse schede e fa progredire i carichi (`LoadProgression`). Quello che segue è la struttura che la guida raccomanda, da applicare quando l'app scriverà schede nuove a ogni blocco.

1. **Durata:** 8-16 settimane, divise in blocchi di 4-6 settimane (L2-L3) o di 3-6 (L4-L5).
2. **Blocco 1 (accumulo o tecnica):** varianti più semplici, ripetizioni nella parte alta del range, RIR 3 → 1, serie dal MEV verso il MAV.
3. **Scarico** di una settimana (§11.6).
4. **Blocco 2 (intensificazione):** varianti più specifiche, ripetizioni più basse sui fondamentali, accessori nuovi per almeno metà.
5. **Scarico**, poi **blocco 3** (realizzazione o un nuovo accumulo) e un **test** (§12.8).
6. **Con un altro sport:** il piano segue le fasi di quello sport (GUIDA-CORSA §12.1): più palestra in base, meno in fase specifica, mantenimento vicino alla gara.
7. **Ogni settimana:** adattamento con i dati reali (§14), solo sulle settimane future.

### 16.3 Schema dati dell'output (JSON, quello che l'app chiede oggi)
Il modello risponde **con il solo JSON**, senza testo prima o dopo e senza blocchi di codice. Esempio: un corridore L2, una volta a settimana, 60 minuti, palestra completa; corre le ripetute il martedì e il lungo la domenica.

```json
{
  "cards": [
    {
      "name": "Gambe e core",
      "day": "THURSDAY",
      "why": "Una seduta di forza al servizio della corsa: due fondamentali a poche ripetizioni, poi il lavoro su una gamba, i polpacci a ginocchio teso e piegato, le anche e il core. Cade giovedì, due giorni dopo le ripetute e tre prima del lungo.",
      "exercises": [
        {"id": "Barbell_Squat", "sets": 3, "reps": 5, "rest": 180, "note": "Scendi controllato e risali deciso: ogni ripetizione pulita, la tecnica prima del carico."},
        {"id": "Romanian_Deadlift", "sets": 3, "reps": 5, "rest": 180, "note": "Anche indietro e schiena lunga; scendi finché senti tirare i femorali, non oltre."},
        {"id": "Split_Squat_with_Dumbbells", "sets": 2, "reps": 8, "rest": 150, "note": "Busto alto, il ginocchio dietro sfiora il pavimento; parti dalla gamba più debole."},
        {"id": "Standing_Calf_Raises", "sets": 3, "reps": 12, "rest": 90, "note": "Pausa di un secondo in alto e discesa in tre secondi."},
        {"id": "side-lying-hip-abduction", "sets": 2, "reps": 15, "rest": 60, "note": ""},
        {"id": "Seated_Calf_Raise", "sets": 3, "reps": 12, "rest": 90, "note": "A ginocchio piegato lavora soprattutto il soleo: stessa discesa lenta."},
        {"id": "Pallof_Press", "sets": 2, "reps": 12, "rest": 60, "note": "Braccia tese davanti al petto: il busto non ruota verso il cavo."}
      ]
    }
  ],
  "unwanted": [],
  "wanted": [],
  "zones": [],
  "asked": {"sets": [], "everySets": null, "restMin": null, "restMax": null}
}
```

Il conto dei minuti dell'esempio: 8 + (660 + 660 + 460 + 390 + 280 + 390 + 200) / 60 ≈ 59. Con una volta a settimana i quadricipiti hanno 5 serie dirette, sotto le 6-8 della regola E: è la dose di una seduta sola, e la si dice solo se è vera.

| Campo | Regola |
|---|---|
| `cards` | Esattamente quante ne ha chieste l'atleta, nell'ordine della settimana |
| `name` | Corto, quello che la scheda allena di più (dove ha più serie), coerente con il primo esercizio; mai «Giorno 1» |
| `day` | `MONDAY`…`SUNDAY`, uno diverso per scheda; assente quando i giorni li decide un piano o la scheda si ripete |
| `why` | 2-3 frasi, < 350 caratteri, vere della scheda; senza nomi di esercizi, senza carichi, senza dire che qualcosa manca |
| `exercises` | 4-9 (contratto); `id` copiato esattamente dal catalogo |
| `sets` | Contratto 1-6; regola E: 2-4, 5 sul solo principale del giorno |
| `reps` | Un intero: ripetizioni, oppure secondi (`secs`) o metri (`metres`) |
| `rest` | Secondi, multiplo di 30, da 30 a 300 |
| `note` | < 160 caratteri, un'indicazione tecnica vera per questo atleta, o vuota; mai un carico, una dieta, un integratore, un farmaco |
| `unwanted` | Gli id che l'atleta ha detto di non volere |
| `wanted` | Gli id di ogni esercizio che l'atleta nomina come voluto: ci sono tutti nelle schede |
| `zones` | Le parti del corpo a cui l'atleta limita le schede (`CHEST`, `BACK`, `SHOULDERS`, `ARMS`, `LEGS`, `GLUTES`, `ABS`, `NECK`) |
| `asked` | I numeri detti dall'atleta: serie per esercizio, serie per tutti, recupero minimo e massimo |

**Niente carichi in nessun campo.** Il riscaldamento lo aggiunge Java.

### 16.4 Testo per l'atleta (linee guida di stile)
- **Nome:** quello che la scheda allena davvero («Spinta», «Gambe e core», «Total body A»).
- **`why`:** che cosa allena, come è costruita, quale bisogno dell'atleta risponde; se cade il giorno dopo una seduta dura, lo dice. Ogni numero detto («due fondamentali») si conta prima.
- **Note:** un'indicazione tecnica reale o niente. Le parole «il più pesante», «come in gara», «lontano dal cedimento», «riposato» solo se i numeri della scheda lo mostrano; mai «ripetizioni in riserva» (regola K).
- **Quando un dolore ha fatto lasciare fuori qualcosa:** si nomina il dolore, non la palestra.
- **Lingua:** quella dell'atleta, con gli accenti.

### 16.5 Checklist di validazione (vincoli rigidi)
| # | Vincolo | Valore | Chi controlla |
|---|---|---|---|
| 1 | Esercizi | Solo id del catalogo ricevuto; una volta per scheda; nessuno fra gli `unwanted` | Il modello; `GymCardCheck` chiede di sostituire, poi toglie |
| 2 | Esercizi per scheda | Contratto 4-9; regola E: ≤ 6 per L0-L1 e rientro, ≤ 7 per gli altri, ≤ 8 con sedute da ≥ 75'; il server tiene una scheda fra 3 e 10 | Il modello; il server |
| 3 | Serie | Mai 1; ≤ 4, 5 sul solo principale del giorno (regola E) | Il modello; il server tiene 1-6 |
| 4 | Ripetizioni | Un intero; ≤ 5 solo su bilanciere e multiarticolari caricati; stacco da terra ≤ 6; rematore ≥ 8; isolamento 10-15; cavi, macchine e corpo libero 8-15 | Il modello; il server tiene 1-30 ripetizioni, 10-120 secondi, 5-200 metri |
| 5 | Recupero | Multiplo di 30, 30-300; dalla regola F | Il server lo porta sulla griglia |
| 6 | Corpo libero con un massimo noto | Ogni serie ≤ ⅔ del massimo, ≥ 120" di recupero | Il modello |
| 7 | Schemi | ≤ 2 dello stesso schema e non con lo stesso attrezzo; mai due varianti dello stesso esercizio di fila; ≤ 2 hinge | Il modello; il server rifiuta il terzo dello stesso schema |
| 8 | Completezza | Full body: squat o pressa, spinta, trazione, hinge o ponte, core; scheda delle gambe: squat o pressa e un secondo esercizio per i quadricipiti | Il modello |
| 9 | Settimana | Ogni grande gruppo allenato; trazioni ≥ spinte, orizzontali e verticali presenti; nessun esercizio in due schede; con uno sport delle gambe, le gambe in al più due schede | Il modello; il server cambia l'esercizio ripetuto e rifiuta le gambe nella terza scheda |
| 10 | Volume | Fasce della regola E; priorità dell'atleta 12-16 serie dirette e in testa a due schede | Il modello |
| 11 | Altro sport | Il giorno prima di una seduta dura niente per i muscoli che usa; nessuna alzata pesante per la colonna in due giorni di fila | Il modello |
| 12 | Tempo | Entro 5' dei minuti chiesti | Il modello; il server taglia gli ultimi esercizi oltre il 20% in più |
| 13 | Richiesta | Ogni `wanted` c'è; con `zones` ogni esercizio allena una di quelle parti; i numeri di `asked` ci sono | Il modello; il server li mette |
| 14 | Dolore | Solo esercizi del catalogo permesso; con un dolore ≥ 4 niente isolamento dei muscoli di quell'articolazione; spalla (§14.5) | Java (catalogo); il modello |
| 15 | Over 60 | Hinge o ponte a due gambe e un trasporto nella settimana; un esercizio di equilibrio sorretto in ogni scheda | Il modello |
| 16 | Carichi | Mai, in nessun campo | Il modello; il server non ne legge |
| 17 | Testi | `why` < 350 (il server taglia a 360), note < 160; ogni frase vera della scheda | Il modello |

---

## 17. FORMULE

| Nome | Formula |
|---|---|
| **Brzycki** (e1RM) | `e1RM = kg × 36 / (37 − rip)` |
| **Brzycki inversa** (carico per *n* ripetizioni con *r* in riserva) | `kg = e1RM × (37 − (n + r)) / 36` — è la regola di `StrengthTestLoads` con r = 2, arrotondata per difetto a 2,5 kg |
| **Epley** | `e1RM = kg × (1 + rip / 30)` · inversa: `kg = e1RM / (1 + (n + r) / 30)` |
| **Lombardi** | `e1RM = kg × rip^0,10` |
| **Mayhew** | `e1RM = 100 × kg / (52,2 + 41,9 × e^(−0,055 × rip))` |
| **Wathan** | `e1RM = 100 × kg / (48,8 + 53,8 × e^(−0,075 × rip))` |
| **%1RM** | `kg / 1RM × 100` |
| **Forza relativa** | `1RM / peso corporeo` |
| **Volume-carico** | `Σ serie × ripetizioni × kg` |
| **Serie settimanali per gruppo** | `Σ serie dirette + 0,5 × Σ serie indirette` |
| **INOL** **(euristica)** | `Σ ripetizioni / (100 − %1RM)` per esercizio e seduta |
| **sRPE-carico** | `RPE della seduta (1-10) × minuti` |
| **Monotonia** | `media(carico giornaliero) / dev_std(carico giornaliero)` su 7 giorni, riposo = 0 |
| **Strain** | `carico settimanale × monotonia` |
| **Minuti di una scheda (regola G)** | `8 + Σ serie × (40" × (2 se un lato alla volta) + recupero) / 60` |
| **Serie del corpo libero (regola C)** | `ripetizioni per serie ≤ ⌊⅔ × massimo noto⌋` |
| **Arrotondamento al disco** | `kg = ⌊kg / 2,5⌋ × 2,5` (bilanciere); manubri a passi di 2 kg |

---

## 18. GLOSSARIO ITALIANO / INGLESE

| Italiano | Inglese | Definizione breve |
|---|---|---|
| Massimale | One-repetition maximum (1RM) | Carico sollevabile una volta |
| Massimale stimato | Estimated 1RM (e1RM) | Da una serie di più ripetizioni |
| Ripetizioni in riserva | Repetitions in reserve (RIR) | Ripetizioni che restavano a fine serie |
| Sforzo percepito | Rating of perceived exertion (RPE) | Scala 1-10 |
| Cedimento | (Momentary) muscular failure | Nessuna ripetizione in più possibile |
| Serie allenante | Hard / working set | Serie di lavoro a ≤ 4 RIR |
| Serie di avvicinamento | Warm-up / ramp-up set | Serie leggere prima del lavoro |
| Volume-carico, tonnellaggio | Volume load, tonnage | Serie × ripetizioni × kg |
| Fondamentale | Main / compound lift | Squat, panca, stacco, military, trazioni, rematore |
| Multiarticolare / monoarticolare | Multi-joint / single-joint | Più articolazioni o una sola |
| Complementare | Assistance / accessory exercise | Esercizio di supporto |
| Monolaterale | Unilateral | Un lato alla volta |
| Stacco rumeno | Romanian deadlift (RDL) | Hinge dalle anche, dall'alto |
| Distensione su panca | Bench press | — |
| Lento avanti | Overhead / military press | — |
| Rematore | Row | — |
| Trazioni | Pull-ups / chin-ups | Prona / supina |
| Trasporti | Loaded carries | Farmer's walk e simili |
| Superserie | Superset | Due esercizi alternati |
| Serie a scalare | Drop set | Scalare il carico al cedimento |
| Pausa-ripresa | Rest-pause | Mini-serie dopo pause brevi |
| Serie a grappolo | Cluster set | Pause dentro la serie |
| Doppia progressione | Double progression | Prima le ripetizioni, poi il carico |
| Periodizzazione ondulata | Undulating periodization (DUP, WUP) | Range che cambiano nella settimana o fra le settimane |
| Periodizzazione a blocchi | Block periodization | Accumulo, trasformazione, realizzazione |
| Scarico | Deload | Settimana a stress ridotto |
| Autoregolazione | Autoregulation | Carico scelto dallo sforzo del giorno |
| Allenamento basato sulla velocità | Velocity-based training (VBT) | Carico dalla velocità |
| Restrizione del flusso | Blood flow restriction (BFR) | Carichi bassi con manicotto |
| Tempo sotto tensione | Time under tension (TUT) | Durata della serie |
| Indolenzimento | Delayed-onset muscle soreness (DOMS) | Dolore muscolare dei giorni dopo |
| Allenamento concorrente | Concurrent training | Forza e resistenza insieme |
| Volume minimo efficace / massimo recuperabile | MEV / MRV | **(euristica)** di Israetel |

---

## 19. BIBLIOGRAFIA ESSENZIALE

**Linee guida e posizioni ufficiali**
- American College of Sports Medicine (2009). Position stand: Progression models in resistance training for healthy adults. *Med Sci Sports Exerc* 41(3):687-708.
- Garber C.E. et al. (2011). ACSM position stand: Quantity and quality of exercise for developing and maintaining cardiorespiratory, musculoskeletal, and neuromotor fitness in apparently healthy adults. *MSSE* 43(7):1334-1359.
- Kraemer W.J., Ratamess N.A. (2004). Fundamentals of resistance training: progression and exercise prescription. *MSSE* 36(4):674-688.
- Haff G.G., Triplett N.T. (a cura di) — *Essentials of Strength Training and Conditioning*, NSCA, 4ª ed., Human Kinetics (2016).
- Fragala M.S. et al. (2019). Resistance training for older adults: position statement from the National Strength and Conditioning Association. *JSCR* 33(8):2019-2052.
- Faigenbaum A.D. et al. (2009). Youth resistance training: updated position statement paper from the National Strength and Conditioning Association. *JSCR* 23(5 Suppl):S60-S79.
- Lloyd R.S. et al. (2014). Position statement on youth resistance training: the 2014 International Consensus. *BJSM* 48(7):498-505.
- Bull F.C. et al. (2020). World Health Organization 2020 guidelines on physical activity and sedentary behaviour. *BJSM* 54(24):1451-1462.
- Colberg S.R. et al. (2016). Physical activity/exercise and diabetes: a position statement of the American Diabetes Association. *Diabetes Care* 39(11):2065-2079.
- ACOG (2020). Committee Opinion n. 804: Physical activity and exercise during pregnancy and the postpartum period.
- Mottola M.F. et al. (2018). 2019 Canadian guideline for physical activity throughout pregnancy. *BJSM* 52(21):1339-1346.

**Libri e metodi**
- Zatsiorsky V.M., Kraemer W.J. — *Science and Practice of Strength Training*, 2ª ed., Human Kinetics (2006).
- Bompa T.O., Buzzichelli C. — *Periodization: Theory and Methodology of Training*, 6ª ed., Human Kinetics (2019).
- Verkhoshansky Y., Siff M.C. — *Supertraining*, 6ª ed. (2009).
- Rippetoe M., Baker A. — *Practical Programming for Strength Training*, 3ª ed. (2013).
- Helms E., Valdez A., Morgan A. — *The Muscle and Strength Pyramid: Training*, 2ª ed. (2019).
- Israetel M., Hoffmann J., Case C.W. — *Scientific Principles of Strength Training* (2015); Israetel M. et al. — *Scientific Principles of Hypertrophy Training* (2021). MEV, MAV e MRV vengono da qui e sono **euristiche**.
- Simmons L. — *Westside Barbell Book of Methods* (2007).

**Volume, frequenza, carico**
- Krieger J.W. (2010). Single vs. multiple sets of resistance exercise for muscle hypertrophy: a meta-analysis. *JSCR* 24(4):1150-1159.
- Rhea M.R., Alvar B.A., Burkett L.N., Ball S.D. (2003). A meta-analysis to determine the dose response for strength development. *MSSE* 35(3):456-464.
- Schoenfeld B.J., Ogborn D., Krieger J.W. (2016a). Effects of resistance training frequency on measures of muscle hypertrophy: a systematic review and meta-analysis. *Sports Med* 46(11):1689-1697.
- Schoenfeld B.J., Ogborn D., Krieger J.W. (2017a). Dose-response relationship between weekly resistance training volume and increases in muscle mass: a systematic review and meta-analysis. *J Sports Sci* 35(11):1073-1082.
- Schoenfeld B.J., Grgic J., Ogborn D., Krieger J.W. (2017b). Strength and hypertrophy adaptations between low- vs. high-load resistance training: a systematic review and meta-analysis. *JSCR* 31(12):3508-3523.
- Schoenfeld B.J., Grgic J., Krieger J. (2019). How many times per week should a muscle be trained to maximize muscle hypertrophy? *J Sports Sci* 37(11):1286-1295.
- Schoenfeld B.J., Ratamess N.A., Peterson M.D., Contreras B., Tiryaki-Sonmez G. (2015b). Influence of resistance training frequency on muscular adaptations in well-trained men. *JSCR* 29(7):1821-1829.
- Ralston G.W., Kilgore L., Wyatt F.B., Baker J.S. (2017). The effect of weekly set volume on strength gain: a meta-analysis. *Sports Med* 47(12):2585-2601.
- Ralston G.W. et al. (2018). Weekly training frequency effects on strength gain: a meta-analysis. *Sports Med Open* 4:36.
- Grgic J. et al. (2018a). Effect of resistance training frequency on gains in muscular strength: a systematic review and meta-analysis. *Sports Med* 48(5):1207-1220.
- Baz-Valle E., Balsalobre-Fernández C., Alix-Fages C., Santos-Concejero J. (2022). A systematic review of the effects of different resistance training volumes on muscle hypertrophy. *J Hum Kinet* 81:199-210.
- Pelland J.C. et al. (2024). The resistance training dose response: meta-regressions exploring the effects of weekly volume and frequency on muscle hypertrophy and strength gains. *SportRxiv* (preprint).
- Lopez P. et al. (2021). Resistance training load effects on muscle hypertrophy and strength gain: systematic review and network meta-analysis. *MSSE* 53(6):1206-1216.
- Currier B.S. et al. (2023). Resistance training prescription for muscle strength and hypertrophy in healthy adults: a systematic review and Bayesian network meta-analysis. *BJSM* 57(18):1211-1220.
- Androulakis-Korakakis P., Fisher J.P., Steele J. (2020). The minimum effective training dose required to increase 1RM strength in resistance-trained men: a systematic review and meta-analysis. *Sports Med* 50(4):751-765.
- Spiering B.A., Mujika I., Sharp M.A., Foulis S.A. (2021). Maintaining physical performance: the minimal dose of exercise needed to preserve endurance and strength over time. *JSCR* 35(5):1449-1458.
- Iversen V.M., Norum M., Schoenfeld B.J., Fimland M.S. (2021). No time to lift? Designing time-efficient training programs for strength and hypertrophy: a narrative review. *Sports Med* 51(10):2079-2095.

**Sforzo, cedimento, recupero, velocità**
- Zourdos M.C. et al. (2016a). Novel resistance training-specific rating of perceived exertion scale measuring repetitions in reserve. *JSCR* 30(1):267-275.
- Helms E.R., Cronin J., Storey A., Zourdos M.C. (2016). Application of the repetitions in reserve-based rating of perceived exertion scale for resistance training. *Strength Cond J* 38(4):42-49.
- Helms E.R. et al. (2018). RPE vs. percentage 1RM loading in periodized programs matched for sets and repetitions. *Front Physiol* 9:247.
- Halperin I. et al. (2022). Accuracy in predicting repetitions to task failure in resistance exercise: a scoping review and exploratory meta-analysis. *Sports Med* 52(2):377-390.
- Refalo M.C., Helms E.R., Trexler E.T., Hamilton D.L., Fyfe J.J. (2023). Influence of resistance training proximity-to-failure on skeletal muscle hypertrophy: a systematic review with meta-analysis. *Sports Med* 53(3):649-665.
- Robinson Z.P. et al. (2024). Exploring the dose-response relationship between estimated resistance training proximity to failure, strength gain, and muscle hypertrophy: a series of meta-regressions. *Sports Med* 54.
- Grgic J., Schoenfeld B.J., Orazem J., Sabol F. (2022). Effects of resistance training performed to repetition failure or non-failure on muscular strength and hypertrophy: a systematic review and meta-analysis. *J Sport Health Sci* 11(2):202-211.
- Morán-Navarro R. et al. (2017). Time course of recovery following resistance training leading or not to failure. *Eur J Appl Physiol* 117(12):2387-2399.
- Schoenfeld B.J. et al. (2016b). Longer interset rest periods enhance muscle strength and hypertrophy in resistance-trained men. *JSCR* 30(7):1805-1812.
- Grgic J., Lazinica B., Mikulic P., Krieger J.W., Schoenfeld B.J. (2017). The effects of short versus long inter-set rest intervals in resistance training on measures of muscle hypertrophy: a systematic review. *Eur J Sport Sci* 17(8):983-993.
- Grgic J., Schoenfeld B.J., Skrepnik M., Davies T.B., Mikulic P. (2018b). Effects of rest interval duration in resistance training on measures of muscular strength: a systematic review. *Sports Med* 48(1):137-151.
- Singer A. et al. (2024). Give it a rest: a systematic review with Bayesian meta-analysis on the effect of inter-set rest interval duration on muscle hypertrophy. *Front Sports Act Living* 6.
- Schoenfeld B.J., Ogborn D.I., Krieger J.W. (2015a). Effect of repetition duration during resistance training on muscle hypertrophy: a systematic review and meta-analysis. *Sports Med* 45(4):577-585.
- González-Badillo J.J., Sánchez-Medina L. (2010). Movement velocity as a measure of loading intensity in resistance training. *Int J Sports Med* 31(5):347-352.
- Sánchez-Medina L., González-Badillo J.J. (2011). Velocity loss as an indicator of neuromuscular fatigue during resistance training. *MSSE* 43(9):1725-1734.
- González-Badillo J.J. et al. (2014). Maximal intended velocity training induces greater gains in bench press performance than deliberately slower half-velocity training. *Eur J Sport Sci* 14(8):772-781.
- Pareja-Blanco F. et al. (2017). Effects of velocity loss during resistance training on athletic performance, strength gains and muscle adaptations. *Scand J Med Sci Sports* 27(7):724-735.
- Weakley J. et al. (2021). Velocity-based training: from theory to application. *Strength Cond J* 43(2):31-49.

**Ordine, metodi e periodizzazione**
- Simão R. et al. (2012). Exercise order in resistance training. *Sports Med* 42(3):251-265.
- Speirs D.E., Bennett M.A., Finn C.V., Turner A.P. (2016). Unilateral vs. bilateral squat training for strength, sprints, and agility in academy rugby players. *JSCR* 30(2):386-392.
- Rhea M.R., Ball S.D., Phillips W.T., Burkett L.N. (2002). A comparison of linear and daily undulating periodized programs with equated volume and intensity for strength. *JSCR* 16(2):250-255.
- Zourdos M.C. et al. (2016b). Modified daily undulating periodization model produces greater performance than a traditional configuration in powerlifters. *JSCR* 30(3):784-791.
- Harries S.K., Lubans D.R., Callister R. (2015). Systematic review and meta-analysis of linear and undulating periodized resistance training programs on muscular strength. *JSCR* 29(4):1113-1125.
- Williams T.D., Tolusso D.V., Fedewa M.V., Esco M.R. (2017). Comparison of periodized and non-periodized resistance training on maximal strength: a meta-analysis. *Sports Med* 47(10):2083-2100.
- Moesgaard L., Beck M.M., Christiansen L., Aagaard P., Lundbye-Jensen J. (2022). Effects of periodization on strength and muscle hypertrophy in volume-equated resistance training programs: a systematic review and meta-analysis. *Sports Med* 52.
- Issurin V.B. (2010). New horizons for the methodology and physiology of training periodization. *Sports Med* 40(3):189-206.
- Plotkin D. et al. (2022). Progressive overload without progressing load? The effects of load or repetition progression on muscular adaptations. *PeerJ* 10.
- Bell L. et al. (2023). Integrating deloading into strength and physique sports training programmes: an international Delphi consensus approach. *Sports Med Open* 9.
- Coleman M. et al. (2024). Gaining more from doing less? The effects of a one-week deload period during supervised resistance training on muscular adaptations. *PeerJ* 12.
- Weakley J.J.S. et al. (2017). The effects of traditional, superset, and tri-set resistance training structures on perceived intensity and physiological responses. *Eur J Appl Physiol* 117(9):1877-1889.
- Krzysztofik M., Wilk M., Wojdała G., Gołaś A. (2019). Maximizing muscle hypertrophy: a systematic review of advanced resistance training techniques and methods. *Int J Environ Res Public Health* 16(24):4897.
- Tufano J.J., Brown L.E., Haff G.G. (2017). Theoretical and practical aspects of different cluster set structures: a systematic review. *JSCR* 31(3):848-867.
- Davies T.B., Tran D.L., Hogan C.M., Haff G.G., Latella C. (2021). Chronic effects of altering resistance training set configurations using cluster sets: a systematic review and meta-analysis. *Sports Med* 51.
- Lixandrão M.E. et al. (2018). Magnitude of muscle strength and mass adaptations between high-load resistance training versus low-load resistance training associated with blood-flow restriction: a systematic review and meta-analysis. *Sports Med* 48(2):361-378.
- Patterson S.D. et al. (2019). Blood flow restriction exercise: considerations of methodology, application, and safety. *Front Physiol* 10:533.
- Schoenfeld B.J., Ogborn D.I., Vigotsky A.D., Franchi M.V., Krieger J.W. (2017c). Hypertrophic effects of concentric vs. eccentric muscle actions: a systematic review and meta-analysis. *JSCR* 31(9):2599-2608.
- Oranchuk D.J., Storey A.G., Nelson A.R., Cronin J.B. (2019). Isometric training and long-term adaptations: effects of muscle length, intensity, and intent: a systematic review. *Scand J Med Sci Sports* 29(4):484-503.
- Cormie P., McGuigan M.R., Newton R.U. (2011). Developing maximal neuromuscular power: part 2 — training considerations for improving maximal power production. *Sports Med* 41(2):125-146.

**Allenamento concorrente e sport di resistenza**
- Hickson R.C. (1980). Interference of strength development by simultaneously training for strength and endurance. *Eur J Appl Physiol* 45(2-3):255-263.
- Wilson J.M. et al. (2012). Concurrent training: a meta-analysis examining interference of aerobic and resistance exercises. *JSCR* 26(8):2293-2307.
- Schumann M. et al. (2022). Compatibility of concurrent aerobic and strength training for skeletal muscle size and function: an updated systematic review and meta-analysis. *Sports Med* 52(3):601-612.
- Robineau J. et al. (2016). Specific training effects of concurrent aerobic and strength exercises depend on recovery duration. *JSCR* 30(3):672-683.
- Murlasits Z., Kneffel Z., Thalib L. (2018). The physiological effects of concurrent strength and endurance training sequence: a systematic review and meta-analysis. *J Sports Sci* 36(11):1212-1219.
- Rønnestad B.R., Mujika I. (2014). Optimizing strength training for running and cycling endurance performance: a review. *Scand J Med Sci Sports* 24(4):603-612.
- Balsalobre-Fernández C., Santos-Concejero J., Grivas G.V. (2016). Effects of strength training on running economy in highly trained runners: a systematic review with meta-analysis of controlled trials. *JSCR* 30(8):2361-2368.
- Blagrove R.C., Howatson G., Hayes P.R. (2018). Effects of strength training on the physiological determinants of middle- and long-distance running performance: a systematic review. *Sports Med* 48(5):1117-1149.
- Bosquet L. et al. (2007). Effects of tapering on performance: a meta-analysis. *MSSE* 39(8):1358-1365.

**Test**
- Brzycki M. (1993). Strength testing — predicting a one-rep max from reps-to-fatigue. *JOPERD* 64(1):88-90.
- Epley B. (1985). *Poundage Chart*. Boyd Epley Workout, Lincoln (NE).
- LeSuer D.A., McCormick J.H., Mayhew J.L., Wasserstein R.L., Arnold M.D. (1997). The accuracy of prediction equations for estimating 1-RM performance in the bench press, squat, and deadlift. *JSCR* 11(4):211-213.
- Reynolds J.M., Gordon T.J., Robergs R.A. (2006). Prediction of one repetition maximum strength from multiple repetition maximum testing and anthropometry. *JSCR* 20(3):584-592.
- Grgic J., Lazinica B., Schoenfeld B.J., Pedisic Z. (2020). Test-retest reliability of the one-repetition maximum (1RM) strength assessment: a systematic review. *Sports Med Open* 6:31.
- Jones C.J., Rikli R.E., Beam W.C. (1999). A 30-s chair-stand test as a measure of lower body strength in community-residing older adults. *Res Q Exerc Sport* 70(2):113-119.
- Podsiadlo D., Richardson S. (1991). The timed "Up & Go": a test of basic functional mobility for frail elderly persons. *J Am Geriatr Soc* 39(2):142-148.
- Leong D.P. et al. (2015). Prognostic value of grip strength: findings from the Prospective Urban Rural Epidemiology (PURE) study. *Lancet* 386(9990):266-273.

**Carico, monitoraggio, infortuni**
- Foster C. (1998). Monitoring training in athletes with reference to overtraining syndrome. *MSSE* 30(7):1164-1168; Foster C. et al. (2001). A new approach to monitoring exercise training. *JSCR* 15(1):109-115.
- Day M.L., McGuigan M.R., Brice G., Foster C. (2004). Monitoring exercise intensity during resistance training using the session RPE scale. *JSCR* 18(2):353-358.
- Impellizzeri F. et al. (2020). Acute:chronic workload ratio: conceptual issues and fundamental pitfalls. *IJSPP* 15.
- McMaster D.T., Gill N., Cronin J., McGuigan M. (2013). The development, retention and decay rates of strength and power in elite rugby union, rugby league and American football: a systematic review. *Sports Med* 43(5):367-384.
- Lauersen J.B., Andersen T.E., Andersen L.B. (2018). Strength training as superior, dose-dependent and safe prevention of acute and overuse sports injuries: a systematic review, qualitative analysis and meta-analysis. *BJSM* 52(24):1557-1563.
- van Dyk N., Behan F.P., Whiteley R. (2019). Including the Nordic hamstring exercise in injury prevention programmes halves the rate of hamstring injuries: a systematic review and meta-analysis of 8459 athletes. *BJSM* 53(21):1362-1370.
- Beyer R. et al. (2015). Heavy slow resistance versus eccentric training as treatment for Achilles tendinopathy: a randomized controlled trial. *AJSM* 43(7):1704-1711.
- Silbernagel K.G. et al. (2007). Continued sports activity, using a pain-monitoring model, during rehabilitation in patients with Achilles tendinopathy: a randomized controlled study. *AJSM* 35(6):897-906.

**Popolazioni**
- Peterson M.D., Rhea M.R., Sen A., Gordon P.M. (2010). Resistance exercise for muscular strength in older adults: a meta-analysis. *Ageing Res Rev* 9(3):226-237.
- Sherrington C. et al. (2019). Exercise for preventing falls in older people living in the community. *Cochrane Database Syst Rev* 1:CD012424.
- Watson S.L. et al. (2018). High-intensity resistance and impact training improves bone mineral density and physical function in postmenopausal women with osteopenia and osteoporosis: the LIFTMOR randomized controlled trial. *J Bone Miner Res* 33(2):211-220.
- Edwards J.J. et al. (2023). Exercise training and resting blood pressure: a large-scale pairwise and network meta-analysis of randomised controlled trials. *BJSM* 57(20):1317-1326.
- Roberts B.M., Nuckols G., Krieger J.W. (2020). Sex differences in resistance training: a systematic review and meta-analysis. *JSCR* 34(5):1448-1460.
- Helms E.R., Fitschen P.J., Aragon A.A., Cronin J., Schoenfeld B.J. (2015). Recommendations for natural bodybuilding contest preparation: resistance and cardiovascular training. *J Sports Med Phys Fitness* 55(3):164-178.
- Murphy C., Koehler K. (2022). Energy deficiency impairs resistance training gains in lean mass but not strength: a meta-analysis and meta-regression. *Scand J Med Sci Sports* 32.

---

## 20. DOVE LA GUIDA E LE REGOLE DI DAVIDE NON DICONO LA STESSA COSA

Le regole di Davide erano il testo di `GymRules.TEXT` (lettere A-L), dicembre 2026. **Il 21/12 Luca ha risposto alle 16 domande** (§20.4, e `DECISIONI.md` 2026-12-21 (3)), e lo stesso giorno le risposte sono entrate nel modulo (`MODULO-PALESTRA.md`), che è nel prompt al posto di `GymRules.TEXT`. Restano fuori dal modulo il bersaglio di sforzo nella scheda (2: un campo e un'interfaccia nuovi, prima il mock) e lo scarico della palestra nel piano prima di una gara (6: c'è solo nelle regole del modello). Per ogni punto: la regola di prima, che cosa dice la guida, la fonte.

### 20.1 La guida e le regole

| # | Regola di Davide | Che cosa dice la guida | Fonte |
|---|---|---|---|
| 1 | **E** — *«One number of repetitions per exercise, never a range»* (decisione di Luca del 14/10, riportata nel javadoc di `GymRules`) | La doppia progressione classica usa un intervallo (es. 3 × 8-12): si aggiungono ripetizioni e poi carico. Con un numero solo la progressione è solo per carico: con manubri leggeri e macchine con la pila da 5 kg un passo vale il 15-25% del carico, che un intervallo assorbe aggiungendo ripetizioni (§11.1-11.2) | Plotkin 2022; Helms et al., *Pyramid* **(euristica)** |
| 2 | **K** — *«no "repetitions in reserve" in a note»*, e il contratto: mai un carico | L'intensità di sforzo è una delle variabili principali: serie e ripetizioni senza un bersaglio di sforzo non dicono la dose (4 × 8 a 0 RIR e a 5 RIR sono allenamenti diversi). La guida raccomanda un RIR bersaglio per esercizio, in un campo o nella schermata della seduta (§3.1, §6.2) | Zourdos 2016a; Helms 2016; Refalo 2023; Robinson 2024 |
| 3 | **E** — dimagrimento: *«3 sets of 10 on the main lifts, 3 sets of 15 on the rest»* (e `GymFocus.FAT_LOSS`: *«Short rests, compound movements, some density work»*) | In deficit la palestra serve a conservare muscolo e forza: si tengono i carichi e i range dell'ipertrofia e della forza (fondamentali 5-10), si riducono semmai le serie; recuperi brevi e densità non aumentano in modo utile il dimagrimento (§9.5) | Helms 2015; Murphy e Koehler 2022 |
| 4 | **E** — *«Never an exercise with a single set: at least 2 sets»* | Una serie dura per esercizio basta a mantenere la forza e fa ancora progredire i principianti: è una dose valida per il mantenimento vicino a una gara o con poco tempo. Più serie restano migliori per crescere (§4.6) | Spiering 2021; Androulakis-Korakakis 2020; Krieger 2010 |
| 5 | **H** — la scheda più pesante per le gambe va sul giorno libero *«at least 2 days after a hard session ... and at least 3 days before the next»*; prima un giorno libero di uno con un'altra seduta | GUIDA-CORSA §12.1 mette la forza **nello stesso giorno delle sedute dure** (corsa prima, forza dopo o la sera) oppure dopo un facile, per tenere facili i giorni facili: una palestra pesante su un giorno libero fra due sedute dure diventa una terza giornata dura. La separazione di più ore riduce l'interferenza (§10.5) | GUIDA-CORSA §12.1; Robineau 2016; Murlasits 2018; Schumann 2022 |
| 6 | **H** — *«Within 14 days of a race of their main sport the gym is maintenance: the same lifts, one set less»* | GUIDA-CORSA §12.1 e MODULO-CORSA §8: nessuna seduta pesante negli ultimi 7-10 giorni; taper con 0-1 seduta leggera. Una serie in meno su 3-4 è −25-33% di volume, meno del −40-60% del taper (§14.7) | GUIDA-CORSA §12.1; Bosquet 2007 |
| 7 | **H** — per chi corre: *«single-leg strength, one hamstring exercise, calves ..., hips and core»* | Manca la **pliometria**, che la guida della corsa e il suo modulo chiedono (pliometria progressiva) e che migliora l'economia di corsa. La regola non la vieta, ma non la chiede (§9.7) | MODULO-CORSA §8; Blagrove 2018; Balsalobre-Fernández 2016 |
| 8 | **E, I** — *«never a one-leg or unstable variant for a beginner or a person over 60 when a two-leg or machine one is in the catalogue»* | Per gli over 60 il lavoro su una gamba e l'equilibrio, progressivi e prima sorretti, sono fra gli esercizi che riducono le cadute; il divieto vale bene per il principiante, meno per l'over 60 allenato. La guida aggiunge il **lavoro di potenza** (concentrica veloce al 40-60%), che le regole non nominano (§15) | Sherrington 2019; Fragala 2019 |
| 9 | **F** — *«Above 12, and core work: 60»*; *«An isolation exercise never rests more than 90»* | Per l'ipertrofia oltre i 60" c'è un piccolo vantaggio: 60" vanno bene per core e circuiti, per le serie di isolamento vicine al cedimento la guida dà 60-120" (§6.1) | Singer 2024; Grgic 2017 |
| 10 | **E** — *«A row is never under 8»* | Nei programmi di forza il rematore con il bilanciere si fa anche a 5-6 ripetizioni (lavoro di forza della trazione); non c'è un'evidenza contro. È una scelta di stile, non un rischio | Pratica dei programmi di forza **(euristica)** |
| 11 | **I** — fasce del dolore in palestra 1-2 / 3-5 / ≥ 6 (con `GymCatalogue`) | Il Core (`CORE.md` §8) ha altre fasce: 0-2 si continua, 3-4 volume −30-50% e niente intensità, **≥ 5 o in peggioramento: stop e invio a un professionista**. Con un 5 in palestra si toglie solo il lavoro pesante. La guida segue l'app (§14.5); le due scale vanno allineate | `CORE.md` §8; `GymCatalogue`; Silbernagel 2007 per il dolore durante il carico |

### 20.2 Regole che non si accordano fra loro, o con il Core

| # | Dove | Che cosa non torna |
|---|---|---|
| 1 | **A** | *«every muscle they care about must be trained at least twice a week»*, ma con 5 o 6 volte *«or one body area a day»*, che allena ogni gruppo una volta. La guida (§5): a volume uguale la frequenza conta poco, e una zona al giorno regge fino a circa 10 serie per gruppo |
| 2 | **C** e **F** | C: corpo libero con un massimo noto *«with at least 120 seconds of rest»*; F: *«Bodyweight work ...: 60 or 90, whatever the repetitions»*. Per le trazioni e i dip le due regole danno recuperi diversi |
| 3 | **F** | *«Under 8 repetitions: 180»* e *«180 or more only for barbell compounds at 6 repetitions or fewer»*: una macchina a 6 o un bilanciere a 7 cadono fra le due |
| 4 | **E** e il contratto | E: serie 2-4 (5 sul principale), esercizi ≤ 6/7/8; il contratto (`GymDesigner.CONTRACT`): serie 1-6, esercizi 4-9; il server (`GymCardCheck`): serie ≤ 6, esercizi 3-10. Tre misure per la stessa cosa |
| 5 | **J** e `CORE.md` §2 | Nel Core le preferenze sono l'ultima priorità; in palestra quello che l'atleta chiede viene subito dopo la sicurezza. La guida segue la regola J (§0.1) |

### 20.3 Che cosa la guida dice e le regole non dicono
Non sono contraddizioni: sono parti del metodo che oggi non arrivano al modello né al codice.
- **La progressione fra le settimane e la periodizzazione** (§10.1, §16.2): il javadoc di `GymRules` dice che sono «lavoro a parte». Oggi le schede restano e salgono solo i carichi; per L3-L5 la guida chiede blocchi con varianti e range che cambiano.
- **Lo scarico della palestra** (§11.6): non è programmato; `LoadGrowth` scarica gli altri sport, non la palestra.
- **Un'intensità di sforzo** per esercizio (punto 2 sopra).
- **La forza massimale per L4-L5** (§9.2): 4 × 5 è forza submassimale; le regole danno 3-5 ripetizioni solo quando l'atleta dice «pesante».
- **Il calendario dei test** in palestra (§12.8).

### 20.4 Le risposte del 21/12
Luca, 21/12. I numeri sono quelli di §20.1 (1-11) e §20.2 (12-16).

| # | Risposta |
|---|---|
| 1 | Un intervallo (3 × 8-12): ripetizioni, poi carico |
| 2 | Un bersaglio di sforzo per esercizio, nella scheda |
| 3 | Dimagrimento come la guida |
| 4 | Sempre almeno 2 serie |
| 5 | Gambe pesanti come oggi, in un giorno a parte |
| 6 | Prima di una gara come la guida: niente di pesante negli ultimi 7-10 giorni |
| 7 | Salti progressivi per chi corre |
| 8 | Over 60 come oggi |
| 9 | Isolamento fino a 120" |
| 10 | Rematore a 5-6 nella forza |
| 11 | Le fasce del dolore della palestra (1-2 / 3-5 / 6 e oltre) per tutti, anche nel Core |
| 12 | Una zona al giorno permessa con 5-6 sedute |
| 13 | Trazioni e dip a corpo libero: 60-90" |
| 14 | 180" per tutto sotto le 8 ripetizioni |
| 15 | Valgono i numeri delle regole: 2-4 serie (5 sul principale), 6-8 esercizi |
| 16 | Per un atleta avanzato o esperto (2 anni o più in palestra) le sue preferenze, cosa vuole e non vuole fare, vengono prima di tutto, anche di un dolore, di un infortunio o di un referto; restano i segnali d'allarme del nucleo (§3) |

---
*Fine del documento. Versione 1.0 — da rivedere almeno una volta l'anno alla luce di nuove evidenze, dei dati raccolti dall'app e delle decisioni di Davide.*
