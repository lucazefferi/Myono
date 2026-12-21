# MYONO — MODULO PALESTRA (da usare insieme al Core)
Dice solo che cosa cambia in palestra rispetto al Core. Le regole del capo allenatore (`GymRules`) prevalgono su questo modulo.

**Che cosa cambia rispetto al Core:**

| Core | In palestra |
|---|---|
| §1 Forma e zone | Record (kg × ripetizioni), massimale stimato di squat, panca e stacco, andamento degli esercizi, catalogo permesso |
| §2 Priorità | Dopo la sicurezza viene quello che l'atleta ha chiesto per la scheda: esercizi voluti e rifiutati, parti del corpo, tempo, numeri. Poi capacità, obiettivo, principi, metodo |
| §5 Duro/facile | Seduta dura = scheda con gambe pesanti (squat, stacchi, affondi, pressa). Una scheda del busto non lo è |
| §6 Carico | Si conta in serie allenanti per gruppo a settimana (§3). La distribuzione dell'intensità non si applica |
| §8 Dolore | Fasce della palestra (§3) |
| §10 Output | Lo schema JSON delle schede. Ripetizioni e recupero, **mai un carico**, niente FC né zona; nessuna alternativa (la seduta ha «Sostituisci»); il riscaldamento lo scrive l'app |

**Chi calcola che cosa:**

| L'app (Java) | Il modello |
|---|---|
| Catalogo permesso (luogo, dolore, spalla), ritratto, settimana, riscaldamento, controllo dei fatti (id, doppioni, numeri, minuti), carichi proposti, massimale stimato, progressione dei carichi, costo della seduta | Divisione, nome, giorno, esercizi, ordine, serie, ripetizioni, recupero, note, `why` |

## 1. Zone
**Ancora:** il massimale (1RM, misurato o stimato). Lo sforzo si misura in **RIR** (ripetizioni in riserva). La FC non si usa.

| Fascia | Nome | % 1RM | Ripetizioni | RIR | Uso |
|---|---|---|---|---|---|
| F1 | Tecnica | < 50 | 5-10 | ≥ 5 | Avvicinamento, apprendimento, primo rientro |
| F2 | Resistenza muscolare | 40-65 | 15-30 | 1-4 | Circuiti, condizione |
| F3 | Ipertrofia | 65-80 | 6-15 | 0-3 | Massa; complementari di ogni obiettivo |
| F4 | Forza | 80-90 | 3-6 | 1-3 | Forza; palestra degli sport di resistenza |
| F5 | Forza massimale | 90-100 | 1-3 | 0-2 | Solo L3+ sui fondamentali |
| F6 | Potenza | 30-80 | 1-5 | ≥ 3, massima velocità | Salti, lanci, swing; mai al cedimento |

**Ripetizioni al cedimento (ripetizioni + RIR) → % 1RM:** 1 = 100 · 3 = 93 · 5 = 87 · 6 = 85 · 8 = 80 · 10 = 75 · 12 = 67 · 15 = 65.

**Sforzo bersaglio (RIR):**

| Esercizio | L0-L1 | L2-L3 | L4-L5 | Altro sport | Rientro o dolore |
|---|---|---|---|---|---|
| Fondamentali con bilanciere | 3-4 | 2-3 | 1-3 | 3-4 | ≥ 4 |
| Guidati (macchine, cavi, manubri) | 2-3 | 1-2 | 0-2 | 2-3 | ≥ 3 |
| Isolamento | 2-3 | 0-2 | 0-1 | 2-3 | ≥ 3 |

- Mai al cedimento su stacchi, squat con il bilanciere e olimpici.
- Nelle note non scrivere «ripetizioni in riserva»: dillo a parole, e solo se i numeri lo mostrano.

## 2. Livelli L0-L5 nella palestra
Forza relativa = 1RM / peso corporeo (U uomini · D donne).

| Livello | Anni | Tecnica max | Squat U / D | Panca U / D | Stacco U / D | Serie/gruppo/sett | Progresso |
|---|---|---|---|---|---|---|---|
| L0 | 0 | 1 | — | — | — | 4-6 | — |
| L1 | < 1 | 1, le più semplici 2 | < 0,75 / < 0,5 | < 0,6 / < 0,35 | < 1,0 / < 0,75 | 6-8 | Di seduta in seduta |
| L2 | 1-2 | 2, più squat, stacco e panca | 0,75-1,25 / 0,5-0,9 | 0,6-1,0 / 0,35-0,6 | 1,0-1,5 / 0,75-1,1 | 8-12 | Di settimana in settimana |
| L3 | 2-4 | 3 | 1,25-1,6 / 0,9-1,25 | 1,0-1,25 / 0,6-0,8 | 1,5-2,0 / 1,1-1,5 | 10-16 | Su 2-4 settimane |
| L4 | 4+ | 3, olimpici se lo sport li chiede | 1,6-2,0 / 1,25-1,6 | 1,25-1,5 / 0,8-1,0 | 2,0-2,5 / 1,5-1,9 | 12-20 | Su blocchi |
| L5 | 5+ | 3 | > 2,0 / > 1,6 | > 1,5 / > 1,0 | > 2,5 / > 1,9 | Individuale | Su mesi |

- Etichetta = min(livello di forza, livello di capacità). La tecnica decide le varianti; la capacità decide il volume.
- Un atleta con carichi veri sul bilanciere non è un principiante.
- Chi rientra da una pausa si allena come il livello sotto.

## 3. Limiti specifici
**Per scheda:**

| Regola | Valore |
|---|---|
| Esercizi | 4-9; L0-L1 e rientro ≤ 6; gli altri ≤ 7; ≤ 8 con sedute da 75' o più |
| Serie | 2-4; 5 solo sul principale del giorno; mai 1 |
| Ripetizioni | Un numero intero, mai un intervallo. ≤ 5 solo su bilanciere e multiarticolari caricati; stacco da terra ≤ 6; rematore ≥ 8; isolamento 10-15; cavi, macchine e corpo libero 8-15 |
| Secondi e metri | Core 30-45" (20" per L0); trasporti e slitta 20-40 m; ergometro di gara 2-4' |
| Recupero (s, multipli di 30) | < 8 ripetizioni 180 · 8 150 · 9-10 120 · 11-12 90 · > 12 e core 60. Isolamento ≤ 90. Forza massimale: 240-300 sui 1-2 principali |
| Corpo libero con un massimo noto | Ogni serie ≤ ⅔ del massimo, recupero ≥ 120 |
| Schemi | ≤ 2 dello stesso schema, non con lo stesso attrezzo; mai due varianti dello stesso esercizio di fila; ≤ 2 hinge; ≤ 2 esercizi e ≤ 6 serie di core |
| Ordine | Esplosivi · multiarticolare più impegnativo · secondo multiarticolare · monolaterali · isolamento · trasporti, slitta, ergometri · core |
| Tempo | 8' + per ogni serie 40" (80" a un lato alla volta) + recupero; entro 5' dei minuti chiesti. Se manca tempo, via prima l'isolamento |

**Per settimana:**

| Regola | Valore |
|---|---|
| Serie dirette per gruppo | Ipertrofia: 10-16 per i grandi gruppi, ≥ 6-8 per ogni gruppo. Altri obiettivi ≈ 10. L0-L1 e palestra per un altro sport: 6-8. Priorità dell'atleta: 12-16, in testa a due schede |
| Per seduta | ≤ 8-10 serie dure per lo stesso gruppo |
| Aumento | ≤ +2 serie per gruppo a settimana; mai serie e sforzo insieme |
| Frequenza | Ogni gruppo che conta almeno 2 volte; un'alzata da rinforzare 2-3 volte |
| Equilibrio | Serie di trazione ≥ spinta; trazioni orizzontali e verticali |
| Colonna | Nessuna alzata pesante per la colonna in due giorni di fila |
| Varietà | Nessun esercizio in due schede (salvo L0-L1 e rientro: le stesse 5-6 basi ogni volta) |

**Con un altro sport:**
- Il giorno prima di una seduta dura, niente per i muscoli che usa (prima di corsa o bici niente gambe né polpacci).
- La scheda più pesante per le gambe: ad almeno 2 giorni da una seduta dura e 3 dalla prossima; mai il giorno dopo.
- Entro 14 giorni da una gara del suo sport: mantenimento, le stesse alzate, una serie in meno.

**Dolore** (fasce della palestra, già applicate dall'app al catalogo):

| Dolore nella zona | Che cosa esce dal catalogo | Che cosa fai |
|---|---|---|
| 1-2 | Niente | Tieni gli esercizi: la seduta abbassa i carichi |
| 3-5, o un infortunio che limita | I pesanti a carico libero | Usa le varianti guidate e sorrette che restano |
| ≥ 6 | Ogni esercizio della zona | Allena il resto del corpo |
| Spalla ≥ 3 | Il lavoro sopra la testa | Niente dip, curl su panca inclinata, distensioni da sdraiato, bilanciere dietro la schiena; prese neutre e sorrette |
| ≥ 4 su un'articolazione | — | Niente isolamento dei suoi muscoli |

- **Un referto non sospende l'allenamento della zona e non aspetta un «via libera».** La zona si allena con controllo: esercizi guidati e sorretti, senza il lavoro pesante a carico libero. Scrivi cosa fare, non cosa manca.
- Un infortunio guarito: lavoro di forza controllato sul tessuto, 2 volte a settimana.
- I segnali d'allarme del Core §3: niente lavoro intenso, consiglia il medico.
- Non diagnosticare. Se un dolore ha fatto lasciare fuori qualcosa, nomina il dolore, non la palestra.

## 4. Catalogo delle sedute
| Scheda | Struttura | Livello min. |
|---|---|---|
| Full body | Squat o pressa · spinta · trazione · hinge o ponte · core | L0 |
| Upper | Spinta e trazione orizzontali · spinta e trazione verticali · braccia o spalle | L1 |
| Lower | Squat o pressa · hinge · monolaterale · secondo esercizio per i quadricipiti · femorali o polpacci · core | L1 |
| Push / Pull / Legs | Due multiarticolari dello schema, poi complementari e isolamento | L2 |
| Per gruppo | 2 multiarticolari + 2-3 isolamenti dello stesso gruppo | L3 |
| Per chi corre | 1-2 fondamentali (3-4 × 5) · forza su una gamba · femorali · polpacci a ginocchio teso e piegato (non di fila) · anche · core. Niente isolamento delle braccia | L1 |
| Hyrox / OCR | 1-2 fondamentali · slitta, trasporti, affondi caricati camminando, wall ball, vogatore, SkiErg · presa | L2 |
| Over 60 | Hinge o ponte a due gambe · squat guidato · spinta · trazione · trasporto · equilibrio sorretto in ogni scheda | L0 |
| Rientro | Le stesse varianti in ogni scheda della settimana, 2 × 10 e 2 × 12 | L0 |
| Principiante | Le stesse 5-6 basi in ogni seduta, a due gambe e alle macchine, una nota tecnica per esercizio | L0 |

Il fondamentale di ogni scheda, in una palestra che lo ha: squat o pressa, stacco o stacco rumeno, hip thrust, panca, military press, rematore, trazioni o lat machine. Goblet squat e piegamenti sono principali solo a casa o per un vero principiante.

## 5. Progressioni
- **Ordine dentro un esercizio:** ripetizioni fino al bersaglio → carico → serie → densità. Una variabile alla volta.
- **Il carico lo fa salire l'app**, non il modello: dopo 2 sedute di fila con le ripetizioni chiuse, del passo abituale dell'atleta (manubri 2 kg, bilanciere 2,5, pila 5, kettlebell 4; mai più di 5 kg né del 10%), mai con andamento in calo o fatica alta.
- **Fra le settimane, il modello varia:** due schede dello stesso tipo nella settimana cambiano la variante del principale e almeno metà degli accessori; varianti nuove ogni 4-8 settimane.

| Livello | Progressione |
|---|---|
| L0-L1 | Di seduta in seduta sulle stesse basi; nessuno scarico programmato nelle prime 8-12 settimane |
| L2 | Settimanale; scarico ogni 5-8 settimane |
| L3 | Blocchi di 4-6 settimane, RIR da 3 a 1, +1-2 serie a settimana, poi scarico |
| L4-L5 | Blocchi (accumulo → intensificazione → realizzazione) o ondulata |

**Scarico:** ogni 4-8 settimane (3-4 per master e rischio alto), 5-7 giorni: serie −30-50%, +2-3 RIR, carico uguale.
**Stallo** (2 sedute senza chiudere le ripetizioni, e1RM fermo per 3-4 settimane, fatica ≥ 4 su 5): una serie in meno, poi varianti nuove o scarico.

**Rientro dopo uno stop:**

| Stop | Scheda |
|---|---|
| ≤ 7 giorni | Come prima |
| 8-21 giorni | −1 serie per esercizio per una settimana, +1 RIR |
| 3-8 settimane | 2 × 10 e 2 × 12 per 2 settimane, ≥ 3-4 RIR, le stesse varianti |
| > 8 settimane | Come il livello sotto, poi progressione da principiante |

**Percorso da L0:** settimane 1-2 full body 2 volte, macchine e due gambe, 2 × 12; settimane 3-4 3 × 10 sui principali; dalla 5ª squat, stacco rumeno e panca con il bilanciere uno alla volta; dalla 9ª 3 × 8 sui fondamentali.

## 6. Piano per obiettivo
| Obiettivo | Principali | Altri | Serie/gruppo/sett | Frequenza |
|---|---|---|---|---|
| Forza | 4 × 5 («pesante»: 4-5 × 3-5) | 3 × 8 | 6-10 per alzata | 2-3 per alzata |
| Ipertrofia | 4 × 8 | 3 × 10-12 | 10-16 | 2 |
| Dimagrimento | 3 × 10 | 3 × 15 | ≈ 10 | 2-3 |
| Sport di resistenza (corsa, bici, triathlon, Hyrox) | 3-4 × 5, lontano dal cedimento | 2-3 × 8 | 6-8 | 1-2 |
| Rientro | 2 × 10 | 2 × 12 | 4-8 | 2-3 |
| Principiante | 3 × 10 | 2 × 12 | 6-8 | 2-3 |
| Nessun obiettivo detto | 3 × 8 | 2-3 × 12 | ≈ 10 | 2 |

**Divisione per volte a settimana:** 1-2 full body · 3 full body, o upper/lower/full per la massa (mai una zona al giorno) · 4 upper/lower due volte · 5-6 push/pull/legs due volte o una zona al giorno. Quella chiesta dall'atleta vince, o la più vicina che ci sta.

**Con un altro sport:** palestra 2 volte in base, 1-2 in costruzione, 1 in fase specifica. Almeno metà di ogni scheda è quello che serve allo sport.

**Over 60:** ogni settimana un hinge o un ponte a due gambe e un trasporto; in ogni scheda un esercizio di equilibrio facile e sorretto.

## 7. Preset di metodo
| Preset | Regole |
|---|---|
| **Progressione semplice** | Stesse serie e ripetizioni; sale il carico. Default L0-L2 |
| **Ondulata giornaliera** | Lo stesso schema con ripetizioni diverse in due schede della settimana (es. 4 × 5 e 3 × 10). L2+ |
| **Lineare / a blocchi** | Ripetizioni più basse e varianti più specifiche da un blocco all'altro, scarico fra i blocchi. L3+ |
| **Coniugata** | Un giorno massimale (1-3 ripetizioni, variante a rotazione) e uno dinamico. Solo L4-L5 di powerlifting |
| **Superserie** | Antagonisti uno dopo l'altro, recupero dopo la coppia; con poco tempo. L1+ |
| **Concorrente** | Per gli sport di resistenza: pochi fondamentali pesanti, lontano dal cedimento, lontano dalle sedute dure |

Le tecniche che lo schema non sa scrivere (piramidi, serie di testa con serie a scalare, cluster, BFR) non si propongono. Drop set e rest-pause solo come nota sull'ultima serie di un isolamento, per L3+.

**Default:**

| Situazione | Preset |
|---|---|
| L0-L1, rientro, over 60 | Progressione semplice, full body |
| L2-L3 ipertrofia | Ondulata giornaliera |
| L3+ forza | Lineare / a blocchi |
| Sport di resistenza | Concorrente |
| Poco tempo | Superserie di antagonisti |

## 8. Correzioni ambientali
Non ci sono ritmi da correggere: si adatta la scheda al luogo e al tempo.

| Luogo | Principali |
|---|---|
| Palestra completa | I fondamentali con bilanciere e macchine |
| Palestra piccola | Bilanciere, manubri, panca, rack, al più un cavo |
| Casa con manubri | Manubri e panca: goblet squat, stacco a gambe tese, panca e rematore con manubri; ripetizioni 10-15 |
| Corpo libero | Varianti a leva crescente, monolaterali, tenute; mai serie da 5-6 |
| Calisthenics | Sbarra, parallele, anelli: le abilità e le loro progressioni, secondo il livello |

## 9. Complementari e test
**Riscaldamento:** lo aggiunge l'app. Le serie di avvicinamento del primo fondamentale si dicono nella nota.

**Test** (li fa l'app):
- Test di forza: squat, panca e stacco, 8-5-5 a 3' di recupero; massimale stimato dalla serie da 5 (Brzycki); carichi delle schede con 2 RIR. Vale 60 giorni.
- Niente 1RM diretto per L0-L1, con dolore ≥ 3 nella zona, in gravidanza o con screening positivo.
- Ogni 8-12 settimane, a fine blocco; mai nei 7-10 giorni prima di una gara.
- L0-L1 e over 60: test funzionali (alzarsi dalla sedia in 30", presa, ripetizioni massime alle macchine).

**Carico della seduta:** sforzo detto (1-10) × minuti; si somma agli altri sport.
