# Scan di produzione — registro

Un registro solo, per tutti i giri. Ogni voce ha un id stabile (`S-001`…) che non si riusa, uno
stato, e il modo in cui è stata verificata. Nessuna correzione è stata fatta durante lo scan: le
correzioni arrivano a lotti, approvati uno per uno.

**Stati.** `APERTO` · `CORRETTO (commit)` · `VERIFICATO (giro n)` — corretto e ricontrollato in un
giro successivo · `NON CORREGGO` — con il perché; conta come chiusa, perché è una decisione presa ·
`IN SOSPESO` — aspetta una decisione di qualcuno che la nomina; conta come aperta.

**Verifica.** `VERIFICATO` vuol dire visto: una riga di log di produzione, una metrica, una prova
eseguita, o una catena di codice letta per intero dal punto d'ingresso all'effetto. `PLAUSIBILE`
vuol dire ragionato ma non visto, e dice cosa manca per vederlo.

**Gravità.** `CRITICO` — rompe una funzione per tutti, o costa senza limite, o espone dati di
salute · `ALTO` — rompe qualcosa di reale o apre una porta, con una condizione · `MEDIO` — difetto
vero con impatto limitato, o un tetto che non regge la crescita · `BASSO` — igiene, difesa in
profondità.

## Stato

**Giro 11 (03-04/10): lo scan completo dopo i piani e la chat unica.** Chiesto da Luca: *«fai uno scan completo per
trovare errori o bug / problemi di sicurezza / problemi di costi / gdpr»*. Sei aree in parallelo (superficie e accessi;
modello, tetti e costi; dati e GDPR; database e difetti del codice nuovo; configurazione, accesso, mobile e
dipendenze; codice morto), ognuna in una copia isolata di `56eb1dd` — `main` e la produzione, 76 commit dal giro 10.
Ogni voce rivista da me prima di entrare qui: le 21 sonde su PostgreSQL vero degli agenti rilanciate (verdi = il
difetto c'è), le 202 IT di `main` e la suite veloce intera rifatte sul banco, il codice riletto riga per riga dove la
prova era su un'istanza locale. Railway e GitHub in sola lettura, solo nomi di variabili. **Voci nuove: 32, da S-271 a
S-302 — 0 CRITICHE, 1 ALTA (S-271, il doppio tocco su «Crea il piano» che raddoppia le sedute), 9 MEDIE, 15 BASSE, 7
di codice morto.** S-246 sale a MEDIO (gli orari di lavoro vanno al fornitore dal 03/10); S-251 si aggrava (i
risultati degli strumenti senza tetto, il fusibile che scatta da solo a 28-29 atlete); S-002 ha due casi veri in un
giorno (`c61c4070` e `56eb1dd` pubblicati con la CI rossa, il secondo con V132); S-247 ha la prova spenta (S-272).
Ancora vere e uguali: S-249, S-252…S-256, S-266. Riverificate e reggono: S-202, S-238, S-242, S-248 (`VERIFICATO (giro
11)`). **Le notizie buone**: nessun accesso ai dati di un'altra atleta in 118 richieste su ogni rotta con un id, sui
piani, sulle note e sugli strumenti del coach; un solo 5xx (S-284) in 6.600 richieste storte su 170 rotte; tutti i
`POST` senza gettone rifiutati; nessun nome, email o data di nascita nei ~160 prompt catturati; nessuna chiamata al
modello nel codice nuovo dei piani, delle abitudini e dei sei mesi; V126-V132 in avanti su tabelle popolate; la
cancellazione e l'export che coprono le tabelle nuove; 0 risposte 5xx in produzione nella settimana. **Il giro 11 non
chiude lo scan**: ha trovato un'ALTA e nove MEDIE. Le prime da fare sono S-272 (`main` rossa, e il deploy senza la CI)
e S-271, che sono già in produzione.

**Giro 10 (02-03/10): l'analisi di sicurezza generale dopo il ridisegno.** Chiesto da Luca: *«fai un'analisi di
sicurezza generale»*. Sei aree in parallelo (superficie e accessi, autenticazione e configurazione, modello e costi,
dati e GDPR, produzione e Railway e mobile, codice morto) sulla copia `e6235de` - `main` più il taglio 10 - con 285
commit dal giro 9; ogni voce rivista da me prima di entrare qui. **Voci nuove: 31, da S-239 a S-269 - 0 CRITICHE, 0
ALTE, 5 MEDIE (S-239 i crediti del fornitore finiti il 01/10, S-240 Strava inattivo, S-248 il tempo dell'accesso che
dice chi è in attesa, S-249 Dependabot fermo e avvisi spenti, S-251 un'atleta che spegne il coach a tutti), 15 BASSE,
11 di codice morto.** Riaperte: S-035 e S-124 (iOS: il `SceneDelegate` scavalca il controller che le correggeva), S-202
(cinque strade che aprono una sessione per richiesta); S-010 sale a MEDIO; S-238 è vista per intero in Chromium; S-002
ha la sua condizione (la CI di nuovo verde): manca solo «Wait for CI». 74 voci chiuse riverificate reggono (`VERIFICATO
(giro 10)`). **Le notizie buone**: nessun accesso ai dati di un'altra atleta in 146 tentativi su ogni rotta con un id, tutti
i 109 `POST` senza gettone rifiutati, nessun open redirect né SSRF, i tetti del modello esatti sotto concorrenza e a
mezzanotte, il fornitore giù che non fa nessun 500, la cancellazione completa con un anno di dati, nessuna pagina lenta
con mille atlete. **Il giro 10 non chiude lo scan**: ha trovato voci medie. S-248 nasce dal taglio 10 (sul ramo, non in
produzione): va corretta prima che il 10 arrivi su `main`.

**Giro 4 (24/09): la riverifica dei lotti 10-20.** Una revisione avversaria di ogni correzione del giro
3, sicurezza e SQL da capo sulle parti toccate, e il codice morto. Sei correzioni del giro 3 non
reggevano del tutto e si sono riaperte e ricorrette nel lotto 21: S-170 (una regressione: il record a
mano non si toglieva più), S-150, S-152, S-168, S-183, S-186; S-191 si è allargata in S-197. Voci
nuove: **9, da S-192 a S-200 — 1 ALTA (S-192, le sessioni anonime), 7 BASSE, 1 codice morto**. Sei
corrette nel lotto 21; restano S-196 (da misurare), S-198 (testo legale, Luca) e S-200 (la potatura,
lotto 22). Il giro 4 non chiude lo scan: ha trovato un'ALTA. Segue il giro 5.

**Giro 3 (24/09): le correzioni dei giri 1 e 2 sul ramo.** Voci nuove da S-140 a S-191 - 1 ALTA, 13
MEDIE, 35 BASSE, 3 di codice morto - corrette nei lotti 10-20 tranne quelle che aspettano una
decisione (S-156, S-162, S-164, S-169, S-175, S-176, S-180, S-188).

**Giro 2 (24/09): scritto.** Primo passo il confronto con i due audit d'archivio, poi la riverifica di
ogni voce chiusa, poi le aree del giro 1 più a fondo (contesto sotto). Delle 72 voci chiuse, 62
reggono con la loro correzione (`VERIFICATO (giro 2)`; nove di queste con una prova che non le
terrebbe: S-120 e S-128), quattro non si possono ricontrollare da qui, S-028 e S-083 hanno ancora il
loro motivo; tre si riaprono (S-035, S-049, S-061) e S-002 torna in sospeso (la CI non parte). S-006
sale ad ALTO. Voci nuove: **52, da S-087 a S-138 — 8 ALTE, 17 MEDIE, 27 BASSE** — più la potatura del
codice morto dei due giri (S-139). **Il giro 2 non chiude lo scan**: ha trovato voci nuove alte e medie. Le correzioni si
fanno su un ramo staccato da `main`, senza merge, e poi si rifà lo scan (giro 3), finché un giro
completo è pulito.

**Giro 1 (23/09): tutte le aree scritte** (S-001…S-084). Verificate: Railway, CI, configurazione, iniezioni
e log, superficie e autenticazione, mobile, GDPR e deploy, database, rate limit, tetti AI e costi,
codice morto, bug visti nei log di produzione, bug funzionali nel codice recente, logiche di
business, coerenza dei commenti. Corrette su richiesta: S-058 (`c8e6abf`), S-060 (`ca2d456`), S-084 (i
commenti), S-061 (il filtro della chat), S-059 (gli infortuni al coach), S-001 (l'impronta a
lunghezza fissa, dopo che la correzione di S-059 l'aveva fatta traboccare per tutti i riquadri).
Trovata strada facendo: S-085. Restano il confronto con i vecchi audit e il giro 2.

## Contesto del giro 1 (2026-09-23)

- **Istantanea del codice analizzato**: ramo `snapshot/pre-scan-2026-09-23` = `924325d`.
- **L'ambiente Railway chiamato `production` oggi è di test, e diventerà la produzione** così com'è.
  Quindi ogni voce di configurazione Railway qui sotto è una voce di produzione, non di un banco.
- **Strava verrà tolto.** I difetti che stanno solo nel codice Strava non si correggono: si
  chiudono con la rimozione (vedi la voce di rimozione nel lotto proposto). Restano nel registro
  solo se toccano altro.
- Fonti: il codice a `924325d`; Railway in sola lettura (configurazione dei servizi, **solo nomi**
  delle variabili, metriche a 7 giorni, log di deploy e HTTP); GitHub Actions (esiti e log della
  CI su `main`). Nessun valore segreto letto o riportato.

## Contesto del giro 2 (2026-09-24)

- **Istantanea**: `main` a `a5fe61b` (23/09, 23:22 UTC), su cui sono partiti gli agenti. `a266534`,
  il commit dopo, tocca solo `.gitignore`, due prove e un `CLAUDE.md`: lo stesso `src/main`. In
  produzione gira `5560bff`, l'ultimo con la CI verde, che ha lo stesso codice salvo le risorse del
  `pom.xml`.
- **Iterativo, non da capo**: il primo passo è stato il confronto con i due audit d'archivio (32 voci
  del 22/09 e 22 affermazioni della revisione del 20/09); il secondo, la riverifica di ogni voce
  chiusa di questo registro; poi le aree del giro 1 più a fondo, dove il giro 1 aveva trovato
  qualcosa.
- **Chi e come**: otto subagenti in parallelo, ognuno in una copia isolata e in sola lettura
  (confronto con gli audit; riverifica delle voci chiuse; superficie e OWASP; tetti e costi del
  modello; regressioni e controlli sulle risposte del modello; app mobile, dipendenze e repository;
  database, risorse e GDPR; codice morto). **Ogni finding l'ho verificato io prima di scriverlo**: le
  29 prove dei subagenti rilanciate insieme su una copia con lo stesso `src/main` (0 fallite; ognuna
  afferma il comportamento di oggi, quindi verde vuol dire che il difetto c'è), più cinque prove mie
  (lo username al login, l'esecutore degli `@Async`, la cronologia di htmx in Chromium, il `.FIT` da
  500.000 campioni, il 500 sui moduli) e le catene rilette. Nessuna modifica al codice.
- **Fonti**: il codice; GitHub Actions in sola lettura; Railway in sola lettura, **ma oggi i suoi
  strumenti rispondono con un errore di formato** (salvo l'elenco dei servizi) e l'agente di Railway
  ha il limite d'uso raggiunto: log, configurazione e metriche di oggi non li ho letti. I numeri di
  Railway del giro 2 sono della sera del 23/09.

## Railway in numeri (7 giorni, fino al 2026-09-23 01:00 UTC)

| Cosa | Valore |
|---|---|
| Richieste HTTP | 7.888 — 2xx 5.939 · 3xx 1.523 · 4xx 258 · **5xx 168 (2,1%)** |
| Di cui 5xx su `POST /dashboard/comment/plans` | **75** — vedi S-001 |
| Latenza p50 / p95 / p99 | ~35–165 ms / 0,7–4,4 s / 2,3–8,4 s (le code sono le chiamate al modello) |
| App: memoria media / massima / limite | 0,49 GB / 1,09 GB / 2 GB (misurati con heap `-Xmx512m`; dal 23/09 `-Xmx1536m` e limite 3 GB, 5 vCPU) |
| App: CPU media / massima / limite | 0,014 / 1,04 / 6 vCPU |
| App: disco | 0 — **nessun volume montato** (S-005) |
| Postgres: disco usato / volume | 0,134 GB / **0,5 GB** (S-008) |
| Postgres: memoria media | 0,08 GB |
| Deploy su `main` nelle ultime 24 ore | ~30, uno per push |

I 4xx sono quasi tutti `499` (il client chiude mentre il modello scrive), non errori dell'app.

**Giro 2 — la sera del 23/09.**

| Cosa | Valore |
|---|---|
| Richieste HTTP, 7 giorni | 8.018; **5xx 173 (2,2%)** |
| 5xx nelle ultime 24 ore | 45, di cui 41 fra le 00 e le 02 UTC del 23/09 (la notte del NUMERIC e dei suoi deploy); **nessuno dopo** |
| Latenza p50 / p99 | ~90 ms / fino a 8,4 s |
| App: memoria media / picco | 0,6 GB / **2,1 GB il 22/09, con il limite a 2 GB** — PLAUSIBILE: due container sovrapposti durante un deploy (l'aggregato orario mostra 4,2 GB, che è una somma) |
| Postgres: disco | 0,134 GB = 32 MB di WAL + 45 MB dei quattro database + ~57 MB d'altro; i dati veri sono 2–3 MB, ~0,5–0,75 MB per atleta a settimana (dalle query di Luca, 23/09) |
| Deploy in produzione | `03dc403c`, creato alle 23:02:44 UTC del 23/09: è `5560bff` |

**Dove cadono i 5xx.** 75 su `POST /dashboard/comment/plans` (S-001). 52 su `GET /dashboard`: 38 fra
le 00 e le 06 del 23/09 (il 500 NUMERIC, corretto da `924325d`, più i 502 dei deploy di quella
notte) e 14 sparsi, da 1 a 3 per fascia di sei ore, che coincidono con i deploy (S-004). Nessuno su
`/dashboard/comment/{load,last_session,nutrition}`, `/chat`, `/diet`, `/planned` (1), `/profile`,
`/check-in`, `/api/health/workouts`. Restano ~40 su percorsi con un id dentro, che le metriche non
raggruppano.

---

## Railway in numeri, giro 10 (7 giorni, fino al 03/10/2026 00:30 UTC)

| Cosa | Valore |
|---|---|
| Atleti attivi | **5** distinti con un accesso nella settimana (log `SECURITY`) |
| Richieste HTTP | **6.017** — 2xx 4.730 · 3xx 975 · 4xx 312 · **5xx 0 (0%)** |
| Dei 4xx | 138 `404 /profile/photo` (quasi tutte del 27/09, da un telefono solo: la foto del menu chiesta a ogni pagina, già corretta in `layout.html`/`app.js`), 113 `499` (il client chiude mentre il modello scrive), 22 `403` CSRF del 30/09 (nota sopra), 6 `404 /.well-known/assetlinks.json` (GoogleAssociationService: `MOBILE_ANDROID_*` non impostate, voluto) |
| Latenza p50 / p95 / p99 (per giorno) | 34–168 ms / 3,2–8,2 s / 5,3–13,5 s (le code sono le chiamate al modello) |
| Richieste lente (> 2 s), dal 29/09 | 275, tutte del modello: `comment/load` media 6,5 s (max 31 s), `comment/last_session` 4,9 s, `chat/messages` 3,9 s (max 26 s); una sola `GET /dashboard` (2,1 s) |
| App: memoria media / massima / limite | **0,56 GB / 1,98 GB / 3 GB** (`-Xmx1536m`: la previsione di `OPERAZIONI.md` §8 «a riposo sotto 0,8, picchi sotto 2,5» è confermata) |
| App: CPU media / massima / limite | 0,008 / 1,14 / 5 vCPU |
| App: rete in uscita / entrata | 0,17 GB / 0,03 GB a settimana (~28 KB a richiesta) |
| App: disco | 0, nessun volume |
| App: spool upload | tmpfs, 61 MB liberi (S-241) |
| Postgres: disco / volume | **0,138 GB / 0,5 GB** (+3,8 MB in 10 giorni) |
| Postgres: memoria media / max / limite | 0,085 / 0,135 / 8 GB; CPU media 0,001 vCPU |
| Postgres: versioni | PostgreSQL **16.1**, TimescaleDB **2.13.1** (S-010) |
| Deploy | 50 dal 28/09 al 02/10 (8, 24 di cui 5 `SKIPPED` con «Wait for CI» acceso, 7, 3, 8); 81 avvii in 7 giorni |
| Errori nei log | solo `JAVA_TOOL_OPTIONS` (S-242) e Strava (S-240); nessun OOM, timeout di query, task scartato, «no call slot» |
| Risposte trattenute dal controllo (dal 29/09) | 18: 14 sul coach della home (11 DIET, 3 DIAGNOSIS al secondo controllo), 4 in chat (DIET) |
| Fornitore del modello | crediti finiti il 01/10, 01:00–03:42 UTC almeno (S-239) |
| Accessi riusciti / falliti | 124 / 2 |


E i costi del server dalle metriche vere (giro 10):

Listino del registro (RAM 10 $/GB·mese, CPU 20 $/vCPU·mese, volume 0,15 $/GB·mese, uscita 0,05 $/GB),
1 $ = 0,86 €. Piano: **Hobby** (5 $ con 5 $ inclusi; lo conferma la finestra di rollback di 72 ore).
Base misurata: 5 atleti attivi.

**Oggi**: app RAM 0,56 GB → 5,6 $; CPU 0,008 → 0,2 $; Postgres RAM 0,085 GB → 0,85 $; volume 0,14 GB →
0,02 $; uscita 0,73 GB al mese → 0,04 $. **Consumo ~6,7 $ al mese ≈ 5,8 €**: il 85% è la memoria della
JVM accesa, fissa.

| Atleti attivi | App (RAM + CPU) | Postgres | Volume dopo 12 mesi | Uscita | Backup | **Consumo** | **Bolletta** |
|---|---|---|---|---|---|---|---|
| 10 | 0,6 GB + 0,02 vCPU → ~6,4 $ | ~1 $ | 0,4 GB → 0,1 $ | 1,5 GB → 0,1 $ | — (Hobby non li ha) | **~7,5 $** | Hobby **~6,5 €**; Pro 17 € |
| 100 | 0,7–1 GB + 0,05–0,15 vCPU → 8–13 $ | 0,2–0,4 GB → 2–4 $ | 3–4 GB → 0,5 $ | 15 GB → 0,8 $ | Pro: ~0,5–1 $ | **~12–19 $** | Hobby **10–16 €** finché il volume sta sotto 5 GB; Pro **17 €** (20 $ minimi) |
| 1.000 | 1,2–2 GB + 0,3–1 vCPU → 18–40 $ | 0,5–1,5 GB + 0,1–0,3 vCPU → 7–21 $ | 26–39 GB → 4–6 $ | 150 GB → 7,5 $ | 30–80 GB → 5–12 $ | **~42–87 $** | **solo Pro: ~36–75 €** (il volume supera i 5 GB di Hobby in ~2 mesi) |

PLAUSIBILE: tutto scala dalle misure di 5 atleti; il disco con ~0,55 MB per atleta a settimana (misurato
ora, in linea con S-008); l'uscita con le richieste; la RAM dell'app oltre 1,5 GB richiede di alzare
`-Xmx`. **Caso peggiore**: i limiti tenuti pieni tutto il mese — app 3 GB + 5 vCPU = 130 $, Postgres
**8 GB** (limite di default, mai toccato) + vCPU = 80 $ + CPU: il limite di spesa di Railway (dichiarato da
Luca, non letto) è l'unico tetto. I log non si pagano a parte; la build nemmeno. Fuori da Railway: i minuti
di GitHub Actions (S-002) e il conto del fornitore del modello (S-239).

## Railway in numeri, giro 11 (7 giorni, fino al 03/10/2026 23:00 UTC)

| Cosa | Valore |
|---|---|
| Atleti attivi | **6** distinti con un accesso nella settimana; 145 accessi riusciti (log `SECURITY`) |
| Richieste HTTP | **7.167** — 2xx 5.728 · 3xx 1.081 · 4xx 358 · **5xx 0 (0%)** |
| Dei 4xx | 155 `499` (il client chiude mentre il modello scrive), 176 `404` (14 su CSS/JS con l'impronta di un rilascio passato, tutti di un crawler, `ClaudeBot`, non di un'atleta; i soliti `/profile/photo` e `/.well-known/assetlinks.json`), 26 `403` (i 22 CSRF del 30/09 e un `POST /login` del 03/10), 1 `400` |
| App: memoria media / massima / limite | **0,54 GB / 1,98 GB / 3 GB** |
| App: CPU media / massima / limite | 0,0095 / 1,14 / 5 vCPU |
| App: rete in uscita / entrata | ~0,20 GB / ~0,03 GB a settimana |
| Postgres: disco / volume | **0,138 GB / 0,5 GB** (fermo dal giro 10) |
| Postgres: memoria media / max / limite | 0,084 / 0,135 / 8 GB; CPU media 0,001 vCPU |
| Postgres: rete | proxy TCP pubblico ancora attivo (S-003); immagine `timescale-postgis-ssl:pg16-ts2.13` (S-010) |
| Deploy in produzione | `96742d3e` = `56eb1dd`, `SUCCESS` alle 22:52:27 del 03/10 **con la CI rossa** (S-272); V132 applicata alle 22:52:15 in 0,099 s; `source.checkSuites: false` (S-002) |
| Variabili del servizio `Hybrx` | 19 nomi, nessun valore letto; nuove dal giro 10: nessuna; non c'è più `JAVA_TOOL_OPTIONS` |
| Errori nei log dal 02/10 20:00 | `JAVA_TOOL_OPTIONS` fino al deploy delle 13:03 del 03/10, poi più niente (S-242 regge); 7 `NullPointerException` della stima di un pasto fra le 13:47 e le 13:51 del 03/10, corrette da `e079464` alle 13:58; una sincronizzazione Strava (S-240) |
| Domande in chat | 73 nella settimana; prompt in produzione: *rules and tone* 25.296-26.347 caratteri, dati dell'atleta 4.018-14.685, storia fino a 12.125 (20 messaggi, S-275) |
| Richieste lente (> 2 s) | 57 `comment/load`, 33 `comment/last_session`, 25 `chat/messages`, 8 `comment/nutrition`, 5 `comment/plans` dal 02/10 20:00: tutte del modello |

I costi del server non cambiano rispetto al giro 10 (stessa memoria, stessa CPU, stesso disco): la tabella del giro 10
resta valida.

## Registro

<!-- Le voci sono in ordine di id, non di gravità. Quante sono aperte, per gravità, e quali sono
     le critiche e le alte lo dice il memo in docs/lavoro/DA-FARE.md §16, che una prova ricalcola
     da questo file. -->

### S-001 — Il consiglio del riquadro «Schede» non si salva mai: 500 a ogni home, e una chiamata al modello buttata ogni volta
**CRITICO · VERIFICATO (log e metriche di produzione, aritmetica sul codice) · CORRETTO (impronta a lunghezza fissa, `DashboardCommentService.storable`; DECISIONS 23/09 (3)) · VERIFICATO (giro 2)**

- **Dove**: `DashboardCommentService.java:566` (`PROMPT_FINGERPRINT`), `:616` e `:626` (`factsFor`),
  `:712` (`comments.write`); colonna `dashboard_comments.facts_fingerprint varchar(64)`
  (`V28__advice_facts_fingerprint.sql:20`); `DashboardSummary.java:383`.
- **Cosa succede**: l'impronta dei fatti del riquadro PLANS è lunga
  `9 (p+8) + 1 + (W+26) + 1 + 8 + 1 + 8 + 1 + S + 1 + 8 = 64 + W + S` caratteri, dove W sono le cifre
  della percentuale della settimana (≥ 1, `null` = 4) e S la fascia del giorno (`am`/`pm` = 2,
  `eve` = 3). **Sempre ≥ 67**, per qualunque atleta e a qualunque ora. Il commit `85f3ffe`
  (2026-09-21 16:54) ha sostituito `g14` (3 caratteri) con `p` + 8 esadecimali (9): prima il
  riquadro stava dentro ai 64 quasi sempre, dopo mai.
- **Visto in produzione**: `ERROR: value too long for type character varying(64)` sull'`INSERT INTO
  dashboard_comments … ON CONFLICT (user_id, box)`, da `DashboardCommentRepository.write:82`.
  `POST /dashboard/comment/plans`: prima del 21/09 pomeriggio 2xx; **da allora 0 risposte 2xx e 74
  risposte 5xx**. È quasi metà di tutti i 5xx della settimana.
- **Scenario**: l'atleta apre la home → il riquadro chiede il consiglio (`hx-trigger="load"`) → il
  modello risponde (≈3 s, già pagato e scritto nel registro delle chiamate) → la scrittura
  fallisce → 500 → HTMX non sostituisce niente e la riga «sto scrivendo» resta lì per sempre. Alla
  visita dopo non c'è niente di salvato, quindi si ricomincia.
- **Impatto**:
  - funzionale: il riquadro Schede è vuoto per tutti da due giorni;
  - **soldi e budget**: ogni apertura della home spende una chiamata del cestino «consigli»
    (16 al giorno per atleta). Dopo 16 aperture il cestino è vuoto e **smettono di aggiornarsi anche
    gli altri quattro riquadri**, per tutto il giorno;
  - piattaforma: con ~125 atleti che aprono la home 16 volte al giorno, il riquadro rotto da solo
    consuma il tetto giornaliero di piattaforma (2000 chiamate, S-007) e **da lì il coach è spento
    per tutti**, chat compresa. Costo diretto basso (gpt-4o-mini: ~0,1 cent a chiamata), costo
    funzionale totale.
- **Perché nessuna prova l'ha visto**: `ThePromptDecidesItsOwnGenerationTest` fissa la forma
  `^p[0-9a-f]{8}$`, ma nessuna prova misura la lunghezza dell'impronta completa contro la colonna.
  Gli altri quattro riquadri stanno a `55 + W + S` ≤ 63: margine di uno o due caratteri.
- **Correzione proposta**: l'impronta completa diventa un digest di lunghezza fissa (per esempio
  `p`+8 davanti e 32 esadecimali del resto), così nessun pezzo aggiunto domani può farla crescere;
  una prova calcola l'impronta di **ogni** riquadro nel caso peggiore (W = `null`, S = `eve`) e ne
  confronta la lunghezza con quella dichiarata dalla migrazione. In più, se la scrittura fallisce,
  il consiglio già pagato va mostrato lo stesso invece di diventare un 500. Prova vista fallire:
  quella sulla lunghezza, contro il codice di oggi.
- **Sforzo**: piccolo (≤ 1 ora). Nessuna migrazione.
- **Poi è peggiorato, per mano della correzione di S-059.** Il 23/09 alle 09:31 UTC l'impronta degli
  infortuni ha aggiunto nove caratteri alla parte condivisa: gli altri quattro riquadri sono passati
  da `55 + W + S` a `64 + W + S`, cioè oltre i 64 anche loro. Log di produzione: lo stesso
  `value too long for type character varying(64)` su ogni scrittura; la home ferma su «Hybrx sta
  rifacendo questa lettura» in tutti i riquadri — riportato con due schermate: *«È bloccato così»*.
  Era esattamente il margine «di uno o due caratteri» scritto qui sopra.
- **Correzione fatta**: `DashboardCommentService.storable` salva `PROMPT_FINGERPRINT` + `-` + 32
  esadecimali di SHA-256 dei fatti interi: 42 caratteri per ogni riquadro, qualunque cosa entri nei
  fatti. Prova: `ScheduleFingerprintTest.theStoredFingerprintFitsItsColumn`, vista fallire sul codice
  di prima, misura l'impronta **che il servizio accetta** (non una copia) per le schede e per un
  riquadro comune. **Non fatto**: mostrare il consiglio già pagato quando la scrittura fallisce lo
  stesso — con la lunghezza fissata la scrittura non ha più un modo noto di fallire, e resta aperto
  come difesa in profondità.

### S-002 — La CI su `main` è rossa da settimane, e Railway pubblica comunque ogni push
**ALTO · VERIFICATO (GitHub Actions, configurazione Railway; giro 2: GitHub Actions; giro 10, 03/10: la CI è di nuovo viva dal 01/10 e verde dal 02/10 06:30) · IN SOSPESO (Luca: riaccendere «Wait for CI» su Railway, `checkSuites`; la condizione che la voce chiedeva - la CI di main verde - c'è dal 02/10) — la CI su `main` non parte più da `5493494` (23/09, 23:16 UTC): i job finiscono in 2–4 secondi senza un runner, senza passi e senza log. La causa più probabile sono i minuti di GitHub Actions finiti (PLAUSIBILE: l'API non la dice). L'ultima CI verde è `5560bff`, che è anche il deploy in produzione. «Wait for CI» Luca l'ha spento il 24/09 finché i minuti non tornano (sua parola; non riletto su Railway, il cui strumento oggi risponde in errore), quindi ogni push va in produzione senza CI, come prima di S-002. Da fare: minuti o limite di spesa di GitHub Actions, rilanciare la CI dell'ultimo commit, riaccendere «Wait for CI» (`OPERAZIONI.md` §6.4)**

- **Dove**: `.github/workflows/ci.yml` (fase `failsafe:verify`); servizio Railway `Hybrx`,
  `source.checkSuites: false`.
- **Cosa succede**: le prove unitarie passano, **le prove d'integrazione (51, con PostgreSQL vero in
  Docker) no**: 4 fallimenti e 5 errori sull'ultimo run (`35802427093`). Rossa in tutti i campioni
  presi dal 2026-08-31 al 2026-09-23; l'ultimo run verde trovato è del 2026-08-27. Railway non
  aspetta la CI (`checkSuites: false`), quindi ogni push va in produzione a prescindere.
- **Le prove che falliscono, e perché**:
  - `TheEnergyQueryReadsNumericIT`, `TheVolumeLiftedIsRealSqlIT`: il loro utente di prova non
    riempie `users.health_consent_at`, che è `NOT NULL`. **Non hanno mai eseguito la query che
    dovevano provare.** La correzione del 500 NUMERIC (`924325d`) è quindi in produzione senza la
    prova su PostgreSQL che il suo messaggio di commit dichiarava.
  - `HealthSyncIT` (4): chiama `DELETE /api/health/steps`, tolto di proposito il 21/09 (`b280a4e`,
    sostituito da `DELETE /api/health/imports`), e cerca nella pagina attributi che il ridisegno
    della carta Salute ha tolto. Tra le prove rotte c'è anche quella di proprietà: *un altro atleta
    non può cancellare i dati del primo* — oggi non è eseguita da nessuna parte sul percorso nuovo.
- **Impatto**: la regola di `CLAUDE.md` «una query si prova su PostgreSQL» non è rispettata nei
  fatti, perché le IT si scrivono qui dove non c'è Docker e nessuno le vede fallire. Una CI sempre
  rossa non distingue più un difetto nuovo da quelli vecchi: `TwoMigrationsCannotShareANumberTest`
  e le altre guardie girano, ma un loro rosso passerebbe inosservato. E con `checkSuites: false` la
  migrazione sbagliata arriva in produzione anche con la CI rossa.
- **Correzione proposta**: (1) riparare le tre prove (utente di prova con `health_consent_at`, un
  unico costruttore di utenti per tutte le IT; `HealthSyncIT` sul percorso `/imports`, con la prova
  di proprietà riscritta lì); (2) CI verde; (3) su Railway **«Wait for CI»** (`checkSuites: true`),
  così un push con la CI rossa non viene pubblicato. Il punto 3 è un'impostazione del servizio,
  non codice.
- **Sforzo**: medio (2–3 ore per le prove; l'impostazione è un clic).
- **Giro 2 (24/09)**: run 1179 (`5493494`), 1180 (`a5fe61b`, due tentativi) e 1181 (`a266534`) chiusi `failure` in 2–4 secondi, con `runner_id` 0 e l'API dei log che risponde 404; il run 1177 su `5560bff` era verde, IT comprese («Tests run: 61, Failures: 0»). Fra `5560bff` e `a5fe61b` non sono cambiati né il workflow né il `Dockerfile`. Finché la CI non gira, le `*IT` non girano da nessuna parte: S-040, S-043 e S-045 hanno solo quelle, e S-045 mostra che servono (la sua correzione aveva introdotto un errore SQL che solo l'IT ha trovato, `96e313e`). Sei PR di Dependabot hanno fatto girare fra le 21 e le 23 del 23/09 il workflow mobile, che ha un job macOS: su un repository privato i minuti macOS contano dieci volte (PLAUSIBILE come causa dell'esaurimento).
- **Giro 10 (03/10)**:
- **Fatti**: la CI su `main` è ripartita il 01/10 14:41 (job veri, ~5,5 min, con runner). Le esecuzioni
  1551, 1552, 1553 (`c19e765`, `4cfcadd`, `90c65c1`) sono **fallite davvero** (le due IT rosse dal commit
  di V126: `scripts/export-athlete.sql` senza le tabelle dello stile di vita, cioè una richiesta d'accesso
  GDPR incompleta — commit `ec0c261`) e **sono state pubblicate** (deploy `d5c560d7`, `6b49b43a`,
  `308c2fdb`), perché `checkSuites: false` (letto oggi da Railway). Da `ec0c261` (02/10 06:30) **sei
  esecuzioni verdi di fila** fino a `417698d`.
- **Quindi**: la condizione che `OPERAZIONI.md` §6.4 e §6.3bis mettono per riaccendere «Wait for CI»
  («only after a CI run on main is green») è soddisfatta da 18 ore; l'impostazione è ancora spenta.
- **Il rischio che resta (PLAUSIBILE)**: i minuti possono finire di nuovo. Per push: build 6 min + mobile
  1 min fatturati (job reali del run 37076741761); con ~10 push al giorno su `main` (50 deploy dal 28/09
  al 02/10) più i rami `claude/**` (anche loro in `ci.yml`) sono ~2.100 min al mese, oltre i 2.000 del
  piano gratuito per i repository privati; e ogni PR di Dependabot su `mobile/` fa girare `mobile.yml` con
  un job **macOS** (minuti ×10). È lo stesso scenario del 24/09 e del 30/09 («Wait for CI» acceso con i
  minuti finiti = nessun deploy). L'API dice `billable: 0 ms` per il run di oggi: non so leggere da qui il
  piano né il saldo dei minuti.
- **Correzione proposta**: Luca riaccende `checkSuites` adesso; un limite di spesa/budget sulle Actions;
  `paths-ignore` per i commit di soli documenti; `mobile.yml` su macOS solo a mano (non sulle PR di
  Dependabot); in `OPERAZIONI.md` §6.4 la procedura «minuti finiti → spegnere Wait for CI» scritta prima
  che serva.
- **Sforzo**: S.
- **Giro 11 (03-04/10)**: `source.checkSuites: false` riletto da Railway. Due casi veri in un giorno: `c61c4070`
  (CI rossa, run 1597) e `56eb1dd` (CI rossa, run 1608) pubblicati. Il secondo porta V132, una migrazione che non si
  annulla: deploy `96742d3e` `SUCCESS` alle 22:52:27, V132 applicata alle 22:52:15, la CI finita rossa alle 22:53:47
  senza che le prove d'integrazione partissero (S-272). Con «Wait for CI» acceso il deploy si sarebbe fermato.

### S-003 — PostgreSQL è raggiungibile da Internet
**MEDIO · VERIFICATO (Railway: TCP proxy) · NON RISOLTO — rimandato per decisione (23/09, *«per ora lascio porta aperta»*; confermato il 24/09, *«proxy per ora lascio aperto»*): `DB_URL` usa l'indirizzo interno (verificato da Luca), quindi togliere il proxy non rompe niente; perché, come e cosa succede se non si fa in `docs/lavoro/DA-FARE.md` §13.9**

- **Dove**: servizio `Postgress + Timescale`, TCP proxy pubblico `…proxy.rlwy.net:<porta>` → 5432,
  stato `ACTIVE`; variabile `DATABASE_PUBLIC_URL` presente.
- **Scenario**: chiunque può tentare l'accesso al database che contiene dati sanitari (art. 9
  GDPR): peso, misure, infortuni, sonno, sesso, chat. Oggi lo protegge solo la password generata da
  Railway, che è lunga e casuale. Basta però una fuga di quella password — un `.env` copiato, uno
  screenshot, un client sul portatile — perché il database sia aperto a chiunque, senza passare
  dall'app.
- **Perché MEDIO e non ALTO**: serve la password, e non ho trovato traccia che sia uscita. È difesa
  in profondità, ma su dati di categoria speciale.
- **Correzione proposta**: togliere il TCP proxy (l'app usa la rete privata `timescaledb`); per
  l'accesso occasionale da fuori si riattiva a tempo, o si usa `railway connect`. Da verificare
  prima: che `DB_URL` dell'app punti all'host privato e non al proxy (non ho letto il valore).
- **Sforzo**: minimo (impostazione Railway).

### S-004 — Nessun healthcheck: 502 a ogni deploy, e una migrazione fallita spegne il sito invece di fermare il deploy
**ALTO · VERIFICATO (log HTTP di Railway, configurazione) · CORRETTO (codice: `GET /healthz` sulla porta del servizio (`ReadinessController`: `SELECT 1` con un secondo di tempo, risposta ricordata un secondo, nessun dettaglio; `TheDeployCanAskIfWeAreReadyTest`, vista fallire senza il ricordo). Railway, impostato il 23/09 su richiesta: healthcheck `/healthz`, timeout 300, `RAILWAY_DEPLOYMENT_DRAINING_SECONDS=45` sul servizio `Hybrx`, in vigore dal deploy successivo (`OPERAZIONI.md` §6.4)) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: servizio `Hybrx`, nessun `healthcheckPath`. Actuator espone `health` con le sonde
  (`management.endpoint.health.probes.enabled=true`) ma sulla porta di gestione `9091`
  (`application.properties:303`), non su quella del servizio.
- **Visto in produzione**: `GET /dashboard` → `502`, `upstreamErrors: connection refused` sulla
  nuova istanza, alle 00:28:05 del 23/09, pochi secondi dopo un deploy: Railway ha mandato traffico
  al contenitore nuovo prima che Spring ascoltasse. Con ~30 deploy al giorno, succede ~30 volte.
- **Lo scenario che conta**: una migrazione che fallisce all'avvio. Senza healthcheck Railway
  considera attivo il deploy nuovo appena il contenitore parte, e spegne il vecchio: il sito è giù
  finché qualcuno non se ne accorge. Con l'healthcheck il deploy nuovo non passa, e il vecchio
  continua a servire. Flyway su PostgreSQL applica ogni migrazione in una transazione, quindi il
  vecchio codice resta coerente con lo schema.
- **E la documentazione**: `OPERAZIONI.md:458-470` consiglia `/login` come healthcheck, che non
  tocca il database; sul servizio però non è configurato nemmeno quello. Il tempo fra `SIGTERM` e
  `SIGKILL` (`RAILWAY_DEPLOYMENT_DRAINING_SECONDS`) non è impostato: secondo la documentazione di
  Railway il valore predefinito è 0, quindi lo spegnimento ordinato di Spring (30 s) non ha tempo di
  finire le richieste in corso. Una chat già pagata al fornitore viene troncata. *(PLAUSIBILE: il
  predefinito l'ho letto nella documentazione, non misurato.)* Nessuna di queste impostazioni è
  versionata: niente `railway.json` nel repository.
- **Correzione proposta**: un percorso di prontezza sulla porta del servizio, che esegue un
  `SELECT 1` con timeout e non dà dettagli, e `healthcheckPath` su Railway;
  `RAILWAY_DEPLOYMENT_DRAINING_SECONDS=45`; tutto in un `railway.json` versionato, così la
  configurazione del deploy sta nel diff. Da verificare con un deploy di prova che l'healthcheck
  passi.
- **Sforzo**: piccolo.

### S-005 — I file `.FIT` stanno sul disco effimero del contenitore, e la documentazione dice il contrario
**MEDIO · VERIFICATO (configurazione Railway, codice) · CORRETTO (deciso il 23/09 di non conservare gli originali: ogni `.FIT` si cancella appena il suo lavoro finisce, `FitImportService.forgetTheFile`, `AFitFileIsReadAndThrownAwayTest` vista fallire; quindi il volume non serve. Un import fallito non blocca più il ricaricamento dello stesso file, `ImportPipelineIT.aFailedFileCanBeUploadedAgain` in CI. Documentazione e informativa allineate) · VERIFICATO (giro 2)**

- **Dove**: `FitFileStorage` scrive in `APP_STORAGE_PATH` (variabile presente; `Dockerfile` crea
  `/data/fit`); il servizio `Hybrx` **non ha volumi montati** (il database sì). `OPERAZIONI.md:75`,
  `:286`, `:364`, `:379`, `:480`, `:998`, `:1063` e `CLAUDE.md` («I file `.FIT` stanno su un volume e
  ci restano finché l'account esiste») dicono che c'è un volume persistente.
- **Cosa succede**: gli originali si perdono a ogni deploy, cioè a ogni push su `main`.
- **Lo scenario peggiore**: `UploadService` salva il file e mette in coda il lavoro; `ImportJobPoller`
  lo prende fino a 5 s dopo, forse da un altro contenitore: durante il deploy vecchio e nuovo
  convivono, e ognuno ha il suo disco. Il file non c'è → `GarminFitParser` alza
  `FitParsingException("Cannot read stored file")` → il lavoro va in `FAILED` con **«Il file è
  danneggiato o non è un file di attività riconosciuto»**, che è falso. L'atleta lo ricarica → **il
  vincolo `UNIQUE (user_id, file_sha256)` su `import_jobs` lo rifiuta come doppione per sempre**. Il
  file resta inimportabile.
- **E il rovescio**: cancellare una singola attività (`ActivityService.java:206-218`) non cancella
  il suo file, che contiene la traccia GPS. Oggi il deploy lo porta via per caso; con un volume
  resterebbe fino alla cancellazione dell'account, e questo caso non è scritto da nessuna parte.
- **Cosa non si perde oggi**: nessun codice rilegge l'originale dopo l'import. Però la decisione
  aperta in `docs/lavoro/DA-FARE.md` («tenerli o no») e la voce §3.4 («pace drop dal file .FIT»)
  partono dal presupposto che gli originali ci siano.
- **Correzione proposta** (una delle due, da decidere): **(a)** un volume Railway su `/data/fit`,
  come dice la documentazione; **(b)** non tenere gli originali: si importa dalla memoria nella
  stessa richiesta, o si tiene il file in una colonna finché il lavoro non è chiuso. In tutti e due
  i casi un lavoro fallito per un motivo non legato al file non deve bloccare il ricaricamento, e la
  documentazione si allinea nello stesso commit. Con (b) sparisce anche il vincolo al passaggio a
  più repliche.
- **Sforzo**: (a) minimo più la documentazione; (b) medio.

### S-006 — Il tetto giornaliero a token della piattaforma è spento in produzione
**ALTO (rivalutata al giro 2, era MEDIO) · VERIFICATO (nomi delle variabili Railway, configurazione; giro 2: i meccanismi eseguiti, i conti rifatti) + PLAUSIBILE (che il modello riempia davvero i giri) · IN SOSPESO (Luca: il valore di `AI_DAILY_PLATFORM_TOKEN_CAP` su Railway, `OPERAZIONI.md` §8 e §6.3bis). Le due condizioni che il registro chiedeva prima di accenderlo sono fatte: il registro non gonfia più i token (S-052) e un turno ha un tetto di completamenti (S-050). Lato codice (lotto 3c del giro 2): un giro esegue al più 6 strumenti (BoundedToolRounds.MOST_CALLS_PER_ROUND, vista fallire); le foto restano nei giri dopo il primo, di proposito (DECISIONI 2026-09-24 (7)) · CORRETTO (24/09, Luca: AI_DAILY_PLATFORM_TOKEN_CAP=10000000 su Railway. È un fusibile, non una quota: fra una settimana si confronta con il giorno più pieno (query in OPERAZIONI.md))**

- **Dove**: `app.ai.daily-platform-token-cap=${AI_DAILY_PLATFORM_TOKEN_CAP:0}`; la variabile non
  esiste sul servizio, quindi vale 0, cioè spento.
- **Scenario**: il tetto di piattaforma conta le **righe del registro** (2000 al giorno), ma una riga
  di chat può valere fino a 6 completamenti (5 giri di strumenti più la risposta) e una foto migliaia
  di token. Il tetto a chiamate limita quante volte si parla al fornitore; nessuno limita **quanto**
  gli si dice.
- **Impatto in €**: vedi «Costi» in fondo al registro. Senza S-050, il tetto a 2000 righe tiene il
  caso peggiore fra 13 e 80 $ al giorno (a seconda di quante righe sono scansioni di dieci foto).
  **Con S-050 il caso peggiore non ha tetto nostro**: 10–20 $ per turno, e il limite diventa quello
  al minuto dell'account del fornitore (216–432 $ al giorno a 2 M token al minuto).
- **Correzione proposta**: impostare `AI_DAILY_PLATFORM_TOKEN_CAP` su Railway a un valore scelto dal
  conto mensile che si accetta, **dopo** S-052 (oggi il registro gonfia i token e il tetto
  scatterebbe a caso) e con il controllo anche a metà turno (S-050).
- **Sforzo**: minimo (decisione più variabile).
- **Giro 2 (24/09), i conti rifatti**: il tetto di piattaforma conta righe, e una riga di chat oggi vale fino a sette completamenti (S-050), ognuno con il prompt di sistema (5.109 token misurati), gli schemi dei 23 strumenti (4.120), la storia, fino a 60 note e i risultati degli strumenti dei giri prima; le chiamate parallele di un giro non hanno tetto (40 eseguite in un giro solo, sul banco), e le foto di una domanda si rimandano a ogni giro (3 foto in ciascuna delle tre richieste). Quindi una riga di chat costa fino a **0,065–0,14 $** (7 × 60k–128k token), non 0,001: un atleta ai tetti 2,3–4,2 $ al giorno (60–110 € al mese), dieci così 600–1.100 € al mese, e il tetto di piattaforma saturo (1000 righe) **65–140 $ al giorno, 1.700–3.600 € al mese**. Ci arriva da solo uno dei due account esenti (S-009), a 10 domande al minuto, in 100 minuti. Il «~30 $ al mese» di S-007 e di `OPERAZIONI.md` era sbagliato di 20–120 volte. Con `AI_DAILY_PLATFORM_TOKEN_CAP` a ~5 milioni di token al giorno (l'uso tipico di dieci atleti è ~2 milioni) il peggio scende sotto 1 $ al giorno, più i turni già in volo. VERIFICATI eseguendo i meccanismi (banco del subagente rilanciato da me: il ciclo degli strumenti vero di Spring AI con un fornitore finto); PLAUSIBILE che gpt-4o-mini riempia davvero cinque giri di chiamate parallele. **Il tetto di spesa** (24/09, Luca: sia l'account del fornitore sia Railway hanno un limite massimo di fatturazione; dichiarato, non letto da qui) mette un soffitto ai soldi, non al danno: chi arriva a quel limite in qualche ora spegne il coach per tutti gli atleti fino al mese dopo. Il tetto a token resta quello che lo impedisce.

### S-007 — Il tetto di piattaforma (2000 chiamate al giorno) spegne il coach per tutti già verso i 130 atleti
**MEDIO · VERIFICATO (configurazione) + PLAUSIBILE (stima d'uso) · CORRETTO (la variabile con nome AI_DAILY_PLATFORM_CALL_CAP dal giro 1; la quota della notte dal lotto 3a del giro 2: la corsia service: prende al più il 30% del tetto di piattaforma, UnaskedWorkHasALaneOfItsOwnTest.theNightTakesAShareOfThePlatform vista fallire. Restano decisioni, non difetti: il valore su Railway, 1000 per la beta da alzare con gli atleti - OPERAZIONI §6.3bis e §8 - e l'avviso all'80% in docs/lavoro/DA-FARE.md §13.8, deciso il 23/09)**

- **Dove**: `application.properties:208` `app.ai.daily-platform-call-cap=2000`, scritto senza
  variabile d'ambiente con nome. Si può comunque cambiare con `APP_AI_DAILYPLATFORMCALLCAP`, per il
  binding rilassato di Spring.
- **Scenario**: un atleta con uso tipico (8 consigli, 3 domande, mezza foto, l'analisi notturna)
  scrive circa 15,5 righe al giorno. **Con circa 130 atleti attivi il tetto si esaurisce**, e da lì
  chat, foto e piani sono rifiutati per tutti fino a mezzanotte; a 1000 atleti sarebbe rifiutato
  l'87% delle richieste. È il comportamento voluto per un tetto di sicurezza, ma il numero è tarato
  su «venti atleti» (lo dice il commento). Con S-001 aperto il tetto arriva ancora prima.
- **Correzione proposta**: una variabile d'ambiente con nome (`AI_DAILY_PLATFORM_CALL_CAP`), un
  valore scelto per la base utenti al lancio, e una soglia di allarme sull'80% (c'è già il contatore
  in `AiMetrics`?). Da decidere insieme a S-006.
- **Sforzo**: minimo.
- **Giro 2 (24/09)**: con il tetto a 1000 la saturazione arriva verso i **65** atleti attivi, non 130 né 80 (`OPERAZIONI.md` dice tutte e due). E i lavori notturni non hanno una quota del tetto: `NightlyJobs.java:389` e `ChatCompactionService.java:144` prenotano con `reserve`, sulle stesse 24 ore scorrevoli di chi è sveglio; con N atleti la notte scrive fino a 2N righe, e verso i 500 atleti il batch da solo esaurisce un tetto da 1000. Correzione: il batch prenota solo sotto una quota (per esempio il 30% del tetto). VERIFICATO leggendo la catena, più il calcolo.

### S-008 — Il volume di PostgreSQL è da 500 MB
**MEDIO · VERIFICATO (Railway) + PLAUSIBILE (proiezione) · NON RISOLTO — azione su Railway**: ingrandire il volume del database e mettere un allarme sull'uso del disco (`OPERAZIONI.md` §6.3bis)**

- **Dove**: volume del servizio `Postgress + Timescale`, 500 MB; oggi 134 MB usati.
- **Proiezione**: in 7 giorni +1,5 MB con una manciata di atleti attivi. Assumendo ~0,75 MB per
  atleta a settimana (telemetria, sessioni, chat), 100 atleti riempiono il volume in circa 5
  settimane e 1000 in meno di una. A disco pieno PostgreSQL smette di scrivere: **l'app è giù per
  tutti**, e non fa nemmeno il login, che scrive la sessione.
- **Misurato il 24/09** (query del proprietario dalla scheda Data di Railway, e l'uso del disco da
  Railway su 7 giorni): dei 134 MB, **32 MB sono WAL** e **45 MB i quattro database** (`railway` 18,
  `postgres` 10, `template1` 10, `template0` 7); i ~57 MB restanti sono fuori dai database (non
  misurati: probabilmente i log di PostgreSQL e lo spazio del filesystem). **I dati veri dell'app
  sono ~2–3 MB** dopo circa quattro settimane di un atleta che la usa sul serio: le tabelle più grandi
  sono `ai_calls` 800 kB, `ai_memory` 512 kB, una chunk di telemetria 336 kB, `chat_messages` 264 kB,
  `workout_set_logs` 216 kB. Il disco intero cresce di ~1,4 MB a settimana. Quindi ~0,5–0,75 MB per
  atleta a settimana, in linea con la stima sotto: il volume ha ~370 MB liberi, che 10 atleti
  riempiono in anni e 100 in 5–7 settimane. **Il sbagliato era leggere i 134 MB come dati**: quasi
  tutti sono il costo fisso di un PostgreSQL con TimescaleDB e PostGIS.
- **Cosa manca per dire VERIFICATO**: la crescita per atleta misurata su più atleti. Dipende
  soprattutto dai campioni di telemetria dei file `.FIT` e di Strava, e Strava verrà tolto.
- **Correzione proposta**: portare il volume a una dimensione proporzionata al lancio (Railway lo
  permette senza fermo) e mettere un allarme sull'uso del disco. In `docs/archivio/2026-09-13-crescita-database.md` la crescita
  attesa per tabella, da confrontare.
- **Sforzo**: minimo (impostazione) più l'allarme.

### S-009 — Nell'ambiente che diventerà produzione ci sono un servizio di carico e gli account di prova
**MEDIO · VERIFICATO (Railway, solo nomi) · CORRETTO (23/09: il proprietario ha tolto `hybrx-loadtest-runner`, verificato - nell'ambiente restano `Hybrx` e il database. L'account di prova e la lista `AI_UNLIMITED_ACCOUNTS` restano come sono, per decisione del proprietario del 24/09: niente da fare) · giro 2: non ricontrollabile qui, solo su Railway, oggi non leggibile**

- **Dove**: servizio `hybrx-loadtest-runner` nello stesso ambiente (ramo
  `codex/loadtest-20260829`, regione `sfo`, ultimo deploy fallito), con variabili `TEST_EMAIL` e
  `TEST_PASSWORD`: esiste quindi un account di prova nel database che diventerà di produzione.
  `AI_UNLIMITED_ACCOUNTS` elenca 2 account (letto dal log d'avvio: *«AI daily cap disabled for 2
  configured account(s)»*).
- **Scenario**: al passaggio in produzione restano un servizio che, se ripartisse, colpirebbe l'app
  vera; un account con password nota a chi ha configurato il test; e due account esenti dal tetto
  giornaliero (non da quello di piattaforma, che resta: `AiBudgetGuard.dailyCap`).
- **Correzione proposta**: togliere il servizio di carico dall'ambiente, cancellare l'account di
  prova (e i suoi dati) e rivedere la lista degli esenti, prima del passaggio.
- **Sforzo**: minimo (operazioni da operatore).

### S-010 — Immagine TimescaleDB vecchia
**MEDIO (giro 10, era BASSO) · VERIFICATO (giro 10, 03/10: PostgreSQL 16.1 e TimescaleDB 2.13.1 letti nei log di produzione, la porta pubblica sondata il 02/10) + PLAUSIBILE (l'elenco delle CVE) · IN PARTE — **procedura pronta, aggiornamento non fatto**: cambia i file sul volume del database e l'ultimo passo (`ALTER EXTENSION timescaledb UPDATE`) richiede un accesso diretto al database che questa sessione non ha. Backup, ripristino provato, tag `pg16-ts2.x` più recente, estensione aggiornata: `OPERAZIONI.md` §6.1**

- **Dove**: `ghcr.io/railwayapp-templates/timescale-postgis-ssl:pg16-ts2.13`.
- **Perché PLAUSIBILE**: TimescaleDB 2.13 è di fine 2023; non ho potuto consultare da qui l'elenco
  delle vulnerabilità note per quella versione. PostgreSQL 16 riceve correzioni minori a ogni
  trimestre, e un'etichetta ferma non le prende.
- **Correzione proposta**: aggiornare l'immagine prima del lancio, con un backup subito prima e una
  prova delle migrazioni sulla versione nuova.
- **Sforzo**: piccolo, ma con finestra di manutenzione.
- **Giro 10 (03/10), più grave**:
- **Visto**: log dell'app a ogni avvio: `Database: jdbc:postgresql://timescaledb.railway.internal:5432/railway
  (PostgreSQL 16.1)`; log del database ogni notte alle 03:59 UTC: `the "timescaledb" extension is not
  up-to-date — The most up-to-date version is 2.30.2, the installed version is 2.13.1`.
- **Perché sale**: 16.1 è del novembre 2023; da allora la linea 16 ha avuto una decina di rilasci minori con
  correzioni di sicurezza (fra cui, a memoria e non ricontrollate da qui, CVE-2024-0985, CVE-2024-10976/10979,
  CVE-2025-1094, CVE-2025-8714) — e il database è raggiungibile da Internet (S-003: TCP proxy `ACTIVE`,
  letto oggi). Nei log del database, il 02/10 alle 11:39 UTC: `incomplete startup packet` e due `invalid
  length of startup packet` in 300 ms — uno scanner sulla porta pubblica. Nessun
  `password authentication failed` nei 7 giorni di log disponibili.
- **E la telemetria**: il messaggio «most up-to-date version» viene dal controllo di versione della
  telemetria di TimescaleDB, cioè il database con i dati sanitari chiama ogni notte un server di Timescale
  (metadati d'installazione, non righe; PLAUSIBILE sul contenuto). Non è scritto in `OPERAZIONI.md` né
  nell'informativa fra i flussi verso terzi.
- **Correzione proposta**: la procedura di `OPERAZIONI.md` §6.1 (backup + ripristino, tag `pg16-ts2.x`
  nuovo, `ALTER EXTENSION timescaledb UPDATE`), che però **richiede prima un backup che oggi non c'è**
  (S-131); `ALTER SYSTEM SET timescaledb.telemetry_level = 'off'` (decisione + accesso al database);
  chiudere il proxy (S-003) toglie quasi tutta l'esposizione delle CVE.
- **Sforzo**: M, con finestra di manutenzione.

### S-011 — File estranei tracciati nella radice del repository
**BASSO · VERIFICATO · CORRETTO (tolti i cinque file; `.gitignore` con `.env.*` (tranne l'esempio) e `__pycache__/`) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `index.html` (37 KB, una pagina statica di prova), `finita.png` e `icone-lettura.png`
  (schermate di banco con dati inventati, niente di personale), e un file di 1,7 KB il cui nome è un
  frammento di codice Java (`orkout.startTime().isAfter(window.end())|…`), creato per sbaglio da un
  comando di shell (commit `9665ffe`). E `tools/__pycache__/*.pyc`. Nessuno finisce nell'immagine:
  il `Dockerfile` copia solo `pom.xml` e `src`. Il `.gitignore` ignora `.env` ma non `.env.*`,
  mentre il `.dockerignore` sì.
- **Correzione proposta**: rimuoverli; `.env.*` e `__pycache__/` nel `.gitignore`.
- **Sforzo**: minimo.

### S-012 — Il tetto di 8 KB sul webhook pubblico si aggira con un percorso codificato, e il processo si spegne senza login
**ALTO · VERIFICATO (banco con filtro, controller e flag JVM veri; codice riletto) · CORRETTO (il filtro confronta il percorso decodificato (`UrlPathHelper.getPathWithinApplication`, come gli altri due filtri), quindi `/webhooks/%73trava` ha lo stesso tetto di 8 KB. Chiuso senza aspettare la rimozione di Strava (S-021), che resta la strada decisa. `TheWebhookBodyIsBoundedTest.anEncodedPathIsStillBounded`, vista fallire (200 invece di 413)) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `WebhookBodyLimitFilter.java:27` confronta `PATH` con `request.getRequestURI()`, che è il
  percorso **grezzo**; il mapping del filtro (`SecurityConfig.java:464`), Spring Security e Spring MVC
  lavorano sul percorso **decodificato**.
- **Scenario**: `POST /webhooks/%73trava` arriva a `StravaWebhookController` (`permitAll`, fuori da
  CSRF), ma `shouldNotFilter` dice «non è il mio percorso»: niente controllo del `Content-Length`,
  niente rifiuto del corpo a pezzi. Jackson deserializza tutto il corpo prima del controller.
- **Visto sul banco**: `/webhooks/strava` con 20 MB → 413; `/webhooks/%73trava` con gli stessi 20 MB
  → arriva al controller. Tre richieste parallele da ~228 MB → `OutOfMemoryError` e, con
  `-XX:+ExitOnOutOfMemoryError` del `Dockerfile`, il processo termina. Ripetuto, è un fermo per tutti
  gli atleti, da chiunque, senza account.
- **Non verificato**: se il proxy di Railway normalizza `%XX` o limita il corpo prima dell'app. Se lo
  fa, lo scenario non è sfruttabile da fuori.
- **Correzione proposta**: la rimozione di Strava toglie l'endpoint. Se la rimozione non è
  imminente: niente controllo del percorso in `shouldNotFilter` (il mapping lo fa già, sul percorso
  decodificato), corpo letto con un tetto (`readNBytes(MAX+1)`, come `HealthRequestFilter`), prova
  con `%73`.
- **Sforzo**: piccolo.

### S-013 — L'id di sottoscrizione del webhook si indovina senza limiti, e con quello si falsificano eventi
**MEDIO · VERIFICATO (banco: 1.500 tentativi in 4 s, nessun 429) + PLAUSIBILE (effetto su Strava) · IN PARTE — da una sorgente sola non si indovina più: dopo 10 id sbagliati in un'ora quella sorgente riceve 429 su tutto, id giusto compreso, quindi la risposta non dice più quale fosse quello giusto (`StravaWebhookControllerTest.guessingTheSubscriptionIdStopsAnswering`, vista fallire). **Resta** l'indovinare distribuito su molti indirizzi: lo chiude la rimozione di Strava (S-021)**

- **Dove**: `StravaWebhookController.java:81`: il controllo dell'id viene prima di ogni limite; id
  sbagliato 403, id giusto 400/200.
- **Scenario**: trovato l'id, un `update` falso per un atleta collegato fa cancellare l'attività
  importata **prima** di riscaricarla (`StravaSyncService.java:205-208`); se lo scaricamento fallisce
  la cancellazione resta. Con l'id si possono anche riempire la coda e la quota Strava condivisa.
- **Correzione proposta**: la rimozione di Strava.

### S-014 — Upload `.FIT`: i file si leggono in memoria prima di controllarne la dimensione
**MEDIO · PLAUSIBILE (codice e aritmetica, non eseguito) · CORRETTO (il controller guarda la dimensione dichiarata di ogni parte prima di copiarla, e le legge una alla volta: un file oltre i 4 MiB riceve il suo rifiuto senza essere letto (`UploadService.tooLarge`). Non fatto: i limiti multipart restano globali (le foto ne hanno bisogno), e le parti grandi stanno su tmpfs, fuori dall'heap. `AnOversizedFitIsNeverReadTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `ImportController.java:127`: `getBytes()` su ogni parte prima di `FitFileValidator`
  (tetto 4 MiB). I limiti multipart sono 25 MB per file e 64 MB per richiesta
  (`application.properties:35,40`); le parti oltre soglia finiscono in `/dev/shm`, cioè in RAM.
- **Scenario**: un atleta con un account manda 10 richieste da 64 MB insieme, entro il suo limite
  di 10 all'ora: sono ~640 MB di heap contro 512 → `OutOfMemoryError` → processo terminato.
- **Correzione proposta**: controllare `file.getSize()` e il totale della richiesta prima di leggere
  (come fa già `PhotoIntake`); abbassare i limiti multipart della sola pagina di import vicino al
  tetto vero (15 × 4 MiB); cancellare il file quando un lavoro fallisce per sempre (oggi resta, vedi
  anche S-005).
- **Sforzo**: piccolo.

### S-015 — Foto del profilo: 50 megapixel decodificati in un heap da 512 MB
**MEDIO · PLAUSIBILE (aritmetica, immagine non costruita) · CORRETTO (la decodifica è condivisa con le foto per il modello (`ImageShrink`, S-048) e legge un pixel ogni n quando l'immagine è più del doppio del necessario. Misurato: ridurre una foto da 12 MP a 256 px alloca meno di 20 MB, contro 73 MB decodificandola intera. `AProfilePhotoIsDecodedSmallTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `ProfilePhotoService.java:67` (`MAX_DECODED_PIXELS = 50 M`), mentre si conservano 256 px.
- **Scenario**: un'immagine appena sotto il tetto sono ~200 MB decodificati (4 byte per pixel), ~400
  MB in RGBA a 16 bit per canale: due caricamenti insieme bastano per l'`OutOfMemoryError`.
- **Correzione proposta**: decodificare già ridotta (`ImageReadParam.setSourceSubsampling`) oppure
  abbassare il tetto a 12–16 MP, e un semaforo che lasci decodificare una o due immagini alla volta.
- **Sforzo**: piccolo.

### S-016 — Gli errori del client diventano 500 con una traccia ERROR, anche sul webhook pubblico
**BASSO · VERIFICATO (MockMvc sul controller e sui gestori veri; codice riletto) · CORRETTO (400 per JSON illeggibile e parametri mancanti, 415 per il formato, in tutti e due i gestori, con una riga info. `AClientMistakeIsNotOurErrorTest` sulla catena vera di Spring MVC, vista fallire (tre 500)) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `GlobalApiExceptionHandler.java:53` e `GlobalMvcExceptionHandler.java:93` prendono
  `Exception.class`: JSON malformato, `Content-Type` sbagliato, parametro mancante → 500 e
  `ERROR Unhandled exception`.
- **Impatto**: chiunque può riempire i log e sporcare il tasso di 5xx che si guarda per capire se
  l'app sta bene (la tabella in cima conta anche questi).
- **Correzione proposta**: 400 con log a livello info per `HttpMessageNotReadable`,
  `HttpMediaTypeNotSupported`, `MissingServletRequestParameter`, `ServletRequestBinding`.
- **Sforzo**: piccolo.

### S-017 — `from` con `{x}` su `/appearance` dà 500
**BASSO · VERIFICATO (codice riletto) · CORRETTO (`safeReturnPath` rifiuta le graffe e torna alla home. `ABraceInTheReturnPathIsNotAnErrorTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `AppearanceController.java:55`: `"redirect:" + safeReturnPath(from)`, e `safeReturnPath`
  (`:70-81`) accetta le graffe; `RedirectView` le prende per variabili del modello e lancia
  `IllegalArgumentException`. Solo l'atleta stesso può provocarlo (POST con CSRF).
- **Correzione proposta**: rifiutare `{` e `}` in `safeReturnPath`.
- **Sforzo**: minimo.

### S-018 — Gli accessi falliti non lasciano traccia
**BASSO · VERIFICATO (ricerca nel codice) · CORRETTO (`FailedLoginHandler`: una riga SECURITY con IP e pseudonimo salato a ogni accesso fallito, mai email o password. `AFailedLoginLeavesALineTest` legge la riga dal logger, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `SecurityConfig.java:240-243`: il gestore del fallimento reindirizza e basta; il log
  SECURITY registra solo quando scatta il limitatore. Un tentativo lento di indovinare la password
  di un account non lascia niente.
- **Correzione proposta**: registrare l'evento con lo pseudonimo dell'email (`pseudonym()` c'è già in
  `LoginThrottleFilter`) e l'IP.
- **Sforzo**: piccolo.

### S-019 — `spring.session.timeout=30m` non fa niente
**BASSO · VERIFICATO (nessuna dipendenza `spring-session` nel `pom.xml`) · CORRETTO (proprietà tolta: senza spring-session non la leggeva niente; i 30 minuti restano, dal predefinito di Spring Boot per `server.servlet.session.timeout`) · VERIFICATO (giro 2)**

- **Dove**: `application.properties:50`. Il timeout in vigore è quello di Tomcat
  (`server.servlet.session.timeout`), che per caso vale anch'esso 30 minuti: cambiare questa riga non
  cambierebbe niente.
- **Correzione proposta**: rinominare la proprietà.
- **Sforzo**: minimo.

### S-020 — Catena di fornitura della CI e delle immagini
**BASSO · VERIFICATO (lettura dei file) · CORRETTO (action di `ci.yml` fissate per commit; il job di build dell'app con sola lettura e `persist-credentials: false`, la pubblicazione in due job suoi; npm in `dependabot.yml`; `native-oauth.js` nel filtro dei percorsi; e le due immagini del `Dockerfile` fissate per impronta `@sha256`, lette da due mirror indipendenti che danno la stessa. `native-projects.test.mjs` e `TheImagesArePinnedByDigestTest`, viste fallire) · VERIFICATO (giro 2), ma la sua prova mobile non gira sui push a `main`: S-120 · VERIFICATO (giro 10)**

- **Dove**: `ci.yml:33,40,55` fissa le action per etichetta (`@v4`), `mobile.yml` per SHA;
  `mobile.yml:31` dà `contents: write` a tutto il job, anche sulle pull request, mentre girano `npm` e
  `gradle` (codice di terzi): serve solo al passo di pubblicazione. Il checkout non ha
  `persist-credentials: false`, quindi quel token resta leggibile in `.git/config` per tutti i passi.
  Le immagini di base del `Dockerfile` sono fissate per etichetta, non per digest. `dependabot.yml`
  copre maven, github-actions e docker, ma **non npm**: `mobile/` non riceve proposte. Il filtro
  `paths` di `mobile.yml` non include `native-oauth.js`, quindi il suo test non gira quando cambia.
- **Scenario**: una dipendenza di build compromessa (un plugin gradle, il CLI di Capacitor) legge il
  token e fa push su `main`; con `checkSuites: false` (S-002) quel push va in produzione.
- **Correzione proposta**: SHA e digest; `contents: read` e `persist-credentials: false` sul job di
  build; il passo di pubblicazione in un job suo, l'unico con il permesso di scrittura; npm in
  `dependabot.yml`.
- **Sforzo**: piccolo.

### S-021 — La rimozione di Strava
**Voce di lavoro, non un difetto · decisa (2026-09-23) · APERTO**

- «Strava andrà tolto». Chiude S-012 e S-013, e il ritorno OAuth mobile (sotto), e con loro il
  codice più esposto dell'applicazione:
  l'unico endpoint pubblico che scrive, un poller, un client con quota condivisa, il cifrario dei
  token, quattro variabili segrete (`STRAVA_*` su Railway) e le tabelle dei collegamenti.
- **Cose da non sbagliare**, da decidere quando si fa:
  - cosa succede alle attività già importate da Strava. Sono storia dell'atleta, quindi restano,
    ma perdono la sorgente che le aggiornava;
  - la revoca dei token presso Strava prima di cancellarli;
  - la sottoscrizione al webhook da cancellare presso Strava, o continuerà a chiamare un
    endpoint che non c'è più;
  - le informative (privacy, `README.md`) che nominano Strava;
  - la migrazione che toglie le tabelle, con il perché scritto dentro.
- **E due difetti di esercizio, chiusi dalla stessa rimozione** (VERIFICATI sul banco del
  subagente): il poller (`StravaEventPoller.java:39,55`) drena fino a 360 eventi ogni 15 minuti
  contro le 100 letture che Strava concede **all'intera applicazione**, e un 429 blocca tutti gli
  atleti; `syncConnection` (`StravaSyncService.java:344`) inghiotte ogni errore, quindi l'evento si
  chiude come fatto e non riparte, e per un `update` la copia locale è già stata cancellata.
- **Il ritorno OAuth mobile, chiuso dalla stessa rimozione** (MEDIO, VERIFICATO sul codice,
  PLAUSIBILE lo sfruttamento). `StravaConnectionController.java:186-187` usa sempre lo schema
  `hybrx://`, e `native-oauth.js:12` rifiuta tutto il resto. Quindi il ritorno «verificato» con App
  Link e Universal Link, che `docs/prodotto/APP-MOBILE.md:176-178` dà per attivo, non entra mai in funzione.
  Un'app malevola che registra `hybrx://` può ricevere il `code` di Strava. Se Strava resta, la
  correzione è il ritorno https quando le variabili `MOBILE_*` sono impostate; altrimenti va corretto
  `APP-MOBILE.md`.
- **Giro 2 (24/09)**: la base URL non fidata (B-7 dell'audit del 22/09) spegne solo i collegamenti nuovi. `StravaConfig.java:24-27` costruisce il client su qualunque `STRAVA_BASE_URL`, e il poller, «Sincronizza», la disconnessione e la cancellazione dell'account arrivano a `StravaClient.refresh`, che manda il segreto dell'applicazione e il refresh token dell'atleta a quell'host. VERIFICATO eseguendo, con un server locale al posto di Strava: `enabled()=false`, e il server riceve `client_secret=…&refresh_token=…`. Lo chiude la rimozione di Strava; fino ad allora, il controllo in un posto solo (`StravaConfig`).
- **Giro 3 (24/09)**: altre due cose che se ne vanno con Strava. `activities.merged_external_id` (scritta solo a NULL, letta solo da `StravaSyncService` per le righe di prima della V88, con un indice parziale) e `provider_events.last_error` (scritta, mai letta): tolte le colonne nella stessa migrazione. E l'id pubblico Strava nei log accanto allo `userId` (`StravaSyncService` in tre righe, `StravaWebhookController`): una riga basta a legare lo pseudonimo a una persona (GDPR-11 del giro 3); fino alla rimozione, lo pseudonimo salato come per le email.

### S-022 — Un numero come `1e-64000000` tiene occupato un core per decine di secondi, e uno più lungo spegne il processo
**ALTO · VERIFICATO (misurato qui a scala ridotta; misurato dal subagente fino a 46 s) · CORRETTO (ogni decimale scritto da qualcuno passa da `Decimals.parse` (al più 12 cifre, virgola spostata al più di 6 posti, controllo prima di ogni conto): i dieci punti che facevano `new BigDecimal(testo)`, un convertitore unico per tutti i moduli (`LocaleConfig.addFormatters`), il peso e i km passati dal modello. `AHugeExponentCostsNothingTest` con un secondo di tempo, vista fallire (peso oltre il secondo, modulo che lasciava passare), e una guardia sul sorgente; DECISIONS 23/09 (9)) · VERIFICATO (giro 2)**

- **Dove**: `WeightLogService.java:89` (`setScale` **prima** del controllo d'intervallo),
  `PlannedSessionService.java:1744-1745`, `DisciplineChoice.java:150-152` (massimali in `/goals` e
  `/welcome/sports`), `CoachOperations.java:913` (km passati dal modello). Stessa forma in quattro
  punti.
- **Scenario**: `POST /weight` con `weightKg=1e-64000000`. Spring lo converte in `BigDecimal`
  senza errori; `setScale(2)` deve dividere per 10^64000000 prima che il codice scopra che il peso è
  fuori intervallo.
- **Misurato**: qui `setScale(2)` costa 0,6 s con `1e-2000000`, 0,8 s con `1e-4000000` e 2,1 s
  con `1e-8000000`, e cresce più che linearmente. Il subagente, con il binding vero di Spring, ha
  misurato 18 s a `1e-32000000` e 46,5 s con 418 MB a `1e-64000000`. Con `1e-500000000`, cioè 14
  byte, la stima è di minuti: poche richieste così occupano tutti i thread portanti dei thread
  virtuali, e l'heap da 512 MB finisce (`ExitOnOutOfMemoryError`).
- **Condizione**: serve un account attivo (la registrazione nasce `PENDING` e si attiva a mano), o
  una sessione rubata. Per questo ALTO e non CRITICO.
- **Già chiuso in parte** da S-060 (2026-09-23): sui campi numerici scritti come testo e lunghi al più
  7 caratteri l'esponente non può essere grande. Restano il peso, il valore di un record e
  `CoachOperations`.
- **Correzione proposta**: un parser comune (`BoundedDecimal.parse`) che rifiuta `scale()` e
  `precision()` fuori da una soglia **prima** di qualunque aritmetica, usato nei quattro punti; una
  prova per punto con `1e-64000000` che deve rispondere in pochi millisecondi (vista fallire oggi
  per timeout).
- **Sforzo**: piccolo.

### S-023 — Il limite di tre sessioni per account non limita niente
**BASSO · VERIFICATO (banco con `SessionRegistryImpl`; codice riletto) · CORRETTO (`CurrentUserPrincipal` è uguale per id dell'atleta, e il registro delle sessioni è un bean usato da `maximumSessions(3)`: due accessi dello stesso atleta sono un principal solo. `APasswordChangeClosesTheOtherSessionsTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `SecurityConfig.java:298` `maximumSessions(3)`; `CurrentUserPrincipal` non ridefinisce
  `equals`/`hashCode`, e il registro delle sessioni usa il principal come chiave. Ogni accesso
  costruisce un principal nuovo, quindi ogni accesso sembra un utente diverso: cinque accessi dello
  stesso account, cinque principal, nessuna sessione scaduta.
- **Perché conta**: è la base di S-024. Oggi il registro non sa trovare le sessioni di un atleta.
- **Correzione proposta**: `equals`/`hashCode` sull'id utente, e una prova che al quarto accesso la
  prima sessione scade.
- **Sforzo**: piccolo.

### S-024 — Cambiare password non chiude le altre sessioni
**MEDIO · VERIFICATO (codice: nessun `expireNow` né `getAllSessions` in `src/main`) · CORRETTO (dopo il cambio password `SessionTerminator.endOtherSessions` fa scadere le altre sessioni dell'atleta e tiene quella corrente; la cancellazione dell'account chiude tutte. L'azzeramento dei dati non tocca le credenziali e non chiude niente, di proposito. `APasswordChangeClosesTheOtherSessionsTest`, vista fallire) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-128 · VERIFICATO (giro 10)**

- **Dove**: `UserService.changePassword` revoca solo i dispositivi ricordati (remember-me); lo
  stesso vale per il reset e per la cancellazione dell'account, che chiude solo la sessione
  corrente.
- **Scenario**: l'atleta si accorge che qualcuno usa il suo account e cambia password. La sessione
  dell'intruso resta valida, e se viene usata almeno ogni 30 minuti non scade mai.
- **Correzione proposta**: dopo S-023, far scadere tutte le sessioni dell'atleta tranne quella
  corrente su cambio password, reset e cancellazione.
- **Sforzo**: medio.

### S-025 — Il limite sui tentativi di accesso è per IP, non per account
**MEDIO · VERIFICATO (codice) + PLAUSIBILE (le due strade che dipendono dal proxy) · CORRETTO (un terzo secchio per il solo account (20 tentativi ogni 15 minuti da qualunque indirizzo); un IPv6 conta per la sua /64; la pulizia degli header legge tutte le righe di `X-Forwarded-For` prima di prendere l'ultimo passaggio, quindi va bene comunque il proxy le scriva, e nasconde `X-Forwarded-Prefix`. Prezzo accettato: chi attacca può tenere bloccato l'accesso di un account per un quarto d'ora. `ALoginIsLimitedPerAccountTest` (catena vera), quattro prove viste fallire una per una) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `LoginThrottleFilter.java:76-77`: secchi `ip` e `ip+email`, nessuno per il solo
  account.
- **Scenario**: chi ha molti indirizzi (una botnet, o un blocco IPv6 /64 che ne contiene miliardi)
  prova 5 password al minuto **per indirizzo** contro lo stesso account, senza tetto complessivo.
  Il limitatore tiene al massimo 100.000 chiavi, quindi riempirlo di chiavi nuove può cacciare i
  contatori già presenti.
- **Da provare contro il proxy vero**: (a) `ForwardedHeaderHygieneFilter` (`:66,77`) legge la sola
  prima riga di `X-Forwarded-For`. **Sul banco** (filtro vero più `ForwardedHeaderFilter`) con una
  riga unita l'IP è quello vero, con due righe separate è quello dichiarato dal client: se il proxy
  di Railway aggiunge il suo valore come riga separata, l'IP lo decide il client (vedi anche S-055). (b) Un `X-Forwarded-Prefix` con `;` o `//` farebbe sembrare il
  percorso diverso da `/login` al filtro, ma non a Spring Security.
- **Correzione proposta**: un secchio per il solo account (per esempio 10 tentativi ogni 15 minuti,
  con attesa crescente) e uno per /64; le righe `X-Forwarded-For` unite prima di scegliere l'ultimo
  passaggio; `X-Forwarded-Prefix` e `X-Forwarded-Host` tolti, perché nessun proxy nostro li imposta.
  Va con S-018 (i fallimenti oggi non si registrano).
- **Sforzo**: medio.
- **Giro 2 (24/09)**: VERIFICATO di nuovo. Due residui: la correzione proposta qui toglieva anche `X-Forwarded-Host`, quella fatta no (S-111); e il secchio per account (15 minuti) sta nella cache veloce del limitatore, quindi resta esposto allo svuotamento a forza di chiavi nuove che questa voce stessa descriveva (PLAUSIBILE, non misurato). Lo username senza limite di lunghezza è S-087.

### S-026 — La registrazione dice se un'email è già registrata
**BASSO · VERIFICATO (messaggi) · CORRETTO (ATakenEmailLooksLikeANewOneTest: un indirizzo gia' registrato riceve lo stesso «Account creato», lo stesso reindirizzamento e lo stesso BCrypt di uno nuovo, e non si scrive niente; la corsa fra due iscrizioni risponde uguale. `RegistrationIT` controlla anche che l'hash del proprietario non cambi. Vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `RegistrationService.java:83`. Email già presente → «Registrazione non riuscita: i dati
  non sono validi o sono già in uso»; email libera → «Account creato», con un account `PENDING` a
  nome di chi possiede quell'indirizzo. La differenza si legge nel testo, non solo nei tempi (in più
  il ramo «libera» calcola un BCrypt, ~250 ms).
- **Perché BASSO**: 3 tentativi all'ora per IP, beta chiusa. È anche il compromesso che fanno quasi
  tutti.
- **Correzione proposta**: da decidere. La forma pulita è la conferma via email: la stessa risposta
  in tutti e due i casi, e un messaggio nella casella. Oggi non c'è l'invio di email.
- **Sforzo**: grande, se si fa bene; niente, se si accetta.

### S-027 — Le verifiche della password a sessione aperta non hanno limite
**MEDIO · VERIFICATO (nessun limitatore nei controller; BCrypt misurato ~300 ms) · CORRETTO (`PasswordAttempts`: cinque verifiche al minuto per atleta, un secchio solo per cambio password, azzeramento dei dati e cancellazione dell'account, chiesto prima di BCrypt; oltre, «Troppi tentativi, riprova fra un minuto». `ThePasswordCannotBeGuessedTest`, vista fallire) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-128 · VERIFICATO (giro 10)**

- **Dove**: `/profile/password` (`ProfileController.java:174`), `/profile/reset` (`:207`),
  `/privacy/delete-account` (`PrivacyController.java:43`): ognuna controlla la password corrente
  con BCrypt a costo 12 (~300 ms di CPU), senza `RateLimiter`. `LoginThrottleFilter` copre solo
  `POST /login`.
- **Scenario**: chi ha rubato una sessione indovina la password corrente e rende l'accesso
  permanente. Oppure un account attivo manda in ciclo password sbagliate: una ventina di richieste
  in parallelo tengono occupati i 6 vCPU del contenitore.
- **Correzione proposta**: 5 tentativi al minuto per atleta.
- **Sforzo**: piccolo.

### S-028 — La landing promette un limite di foto che il codice non applica
**BASSO · VERIFICATO (messaggi e configurazione) · NON CORREGGO (per ora: i piani d'abbonamento sono in costruzione, decisione del 23/09 - «i piani di abbonamento per ora non è un problema, sono in fase di costruzione». Il testo si riallinea quando i piani esistono) · giro 2: il motivo regge**

- **Dove**: `landing.plans.free.2=3 scansioni foto in tutto, come benvenuto`; il codice applica
  `daily-photo-cap=5` **al giorno**, e i due piani coincidono. È la regola «i pagamenti e gli
  abbonamenti sono segnaposto e non si presentano come funzionanti», vista dal lato dei limiti.
- **Correzione proposta**: allineare il testo alla realtà, o toglierlo finché i piani non esistono.
- **Sforzo**: minimo.

### S-029 — `flyway.repair()` a ogni avvio: una migrazione già applicata si può cambiare senza che niente lo dica
**MEDIO · VERIFICATO (codice, prova) · CORRETTO (il repair all'avvio è spento, resta solo come interruttore d'emergenza (`APP_FLYWAY_REPAIR_ON_BOOT`, DEPLOYMENT §6.3); `AppliedMigrationChecksumTest` tiene il checksum di tutte le 107 migrazioni in un registro a cui si aggiungono righe, e rifiuta anche una migrazione rinominata o tolta. `FlywayRepairsOnlyWhenAskedTest`; tutte e due viste fallire (un commento aggiunto a V1, il repair sempre acceso)) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `FlywayConfig.java:29-31` esegue `repair()` e poi `migrate()` a ogni avvio. Il javadoc
  dice che `AppliedMigrationChecksumTest` impedisce di modificare una migrazione applicata, ma la
  prova fissa il checksum di **due** file (V61, V62) su 105.
- **Scenario**: qualcuno ritocca una migrazione già in produzione, anche solo un commento, o ne
  rinomina una. All'avvio `repair` riallinea il checksum, o segna la vecchia come cancellata, e il
  deploy parte. La modifica non gira mai in produzione ma gira su ogni database nuovo: la CI, un
  ambiente nuovo, un ripristino. Gli schemi divergono in silenzio. `CLAUDE.md` dice che una migrazione
  applicata è immutabile, «comments included», e oggi nessuno lo fa rispettare. Per la rinomina, il
  caso peggiore: la migrazione rinominata risulta nuova e si applica una seconda volta.
- **Correzione proposta**: togliere `repair()` dall'avvio (o metterlo dietro una variabile
  d'ambiente per l'emergenza per cui è nato), ed estendere la prova dei checksum a tutte le
  migrazioni, con un file di checksum che si aggiorna solo aggiungendo righe.
- **Sforzo**: piccolo.

### S-030 — L'APK distribuito agli atleti pilota è una build di debug
**MEDIO · VERIFICATO (workflow) · CORRETTO (build di release senza firma nel job che esegue npm e Gradle, firmata (zipalign, apksigner) nel job di pubblicazione con i segreti HYBRX_KEYSTORE_BASE64, HYBRX_KEYSTORE_PASSWORD, HYBRX_KEY_ALIAS, HYBRX_KEY_PASSWORD; senza segreti il job si ferma; versione = numero dell'esecuzione; release android-pilot al posto di android-debug; IPA in Release; la frase falsa sul keystore corretta in APP-MOBILE, prepare.mjs e mobile.yml. native-projects.test.mjs, vista fallire. Workflow non eseguito (CI senza minuti): arriva ai telefoni quando Luca carica i segreti e lo lancia da main, OPERAZIONI 6.3bis)**

- **Dove**: `.github/workflows/mobile.yml:84-92` pubblica `app-debug.apk` nella release fissa
  `android-debug`. Il nome del file dice `not-for-distribution`, ma lo usano atleti veri.
- **Scenario**: con il telefono di un atleta in mano e il debug USB attivo, `adb shell run-as
  app.hybrx.mobile` legge i cookie della WebView, compreso `hybrx-remember` (30 giorni): account e
  dati sanitari. Un'app debuggable accetta anche un debugger.
- **Correzione proposta**: una build release firmata (`HYBRX_KEYSTORE_*` dai segreti di GitHub) in un
  job manuale, e smettere di pubblicare il debug.
- **Sforzo**: medio.
- **Giro 2 (24/09), tre fatti nuovi**: (a) l'IPA pilota è compilata in `Debug` (`mobile.yml:101`) e si rifirma con un profilo di sviluppo, che porta `get-task-allow`: su iOS la stessa classe di rischio; (b) la frase «the keystore every Android SDK ships, the same one on every machine» (`APP-MOBILE.md:44-46`, `prepare.mjs:102-103`, `mobile.yml:63-66`) è falsa: Gradle genera un keystore di debug su ogni macchina che non ne ha uno, quindi o ogni runner firma con una chiave diversa (il pilota dopo non si installa sopra al precedente) o l'immagine del runner ne ha già uno, condiviso da chi la usa (PLAUSIBILE: non ho potuto vedere quale); (c) la pubblicazione parte da qualunque ramo (S-122).

### S-031 — Android: niente backup su cloud, ma il trasferimento da telefono a telefono copia la sessione
**BASSO · VERIFICATO (manifest) + documentazione Android · CORRETTO (`prepare.mjs` scrive `data_extraction_rules.xml` che esclude ogni dominio da cloud e trasferimento, e lo aggancia al manifest; `native-projects.test.mjs` vista fallire sul progetto vecchio. Arriva nell'app alla prossima build) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-120 · VERIFICATO (giro 10)**

- **Dove**: `mobile/scripts/prepare.mjs:181` imposta `android:allowBackup="false"`, ma nessuna
  `dataExtractionRules`. Con targetSdk 36, da Android 12 in poi il trasferimento fra dispositivi
  ignora `allowBackup` e copia i dati dell'app, cookie remember-me compreso.
  `mobile/tests/native-projects.test.mjs:33` promette «cannot back up the session».
- **Correzione proposta**: `android:dataExtractionRules` che esclude tutto, da cloud e da
  trasferimento.
- **Sforzo**: piccolo.

### S-032 — L'informativa e la richiesta d'accesso iOS non dicono quello che l'app legge
**BASSO · VERIFICATO · CORRETTO (informativa IT/EN a «fino a 500», versione 1.7; la richiesta d'accesso iOS nomina il sonno. `ThePolicySaysWhatThePhoneReadsTest` prende il tetto dal plugin, vista fallire) · VERIFICATO (giro 2)**

- **Dove**: `legal/privacy-policy-it.html:133` (e `-en.html:117`) promette «fino a 100 riepiloghi
  allenamento»; il codice ne legge fino a 500 (`HybrxHealthPlugin.kt:34` `MAX_WORKOUTS = 500`, lo
  Swift `limit: 501`, `health-sync.js` che manda a blocchi da 100). La stringa
  `NSHealthShareUsageDescription` (`prepare.mjs:190`) nomina passi e allenamenti e **non il sonno**,
  che invece si legge. La revisione dell'App Store può fermarsi su questo, e l'informativa è un
  impegno preso con l'atleta.
- **Correzione proposta**: allineare i testi al codice, o il codice ai testi.
- **Sforzo**: minimo.

### S-033 — Nell'app i link `mailto:` non fanno niente, e sono il canale per esercitare i diritti GDPR
**BASSO · VERIFICATO (codice nativo) · CORRETTO (`mailto:` apre l'app della posta su Android (`ACTION_SENDTO`) e iOS, solo da una pagina nostra. `security-boundary.test.mjs`, vista fallire; compila nella CI dell'app) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-120 · VERIFICATO (giro 10)**

- **Dove**: `HybrxHealthPlugin.kt:80-88` (`shouldOverrideLoad`) apre fuori solo `https` e blocca il
  resto; lo Swift fa lo stesso. I `mailto:` dell'informativa, dei termini e del piè di pagina
  (`layout.html`) vengono ingoiati senza messaggio.
- **Correzione proposta**: aprire `mailto:` con `Intent.ACTION_SENDTO` e `UIApplication.open`.
- **Sforzo**: piccolo.

### S-034 — Diritto di accesso e portabilità senza strumento; il consenso non dice a quale testo
**MEDIO · VERIFICATO · CORRETTO (25/09: `scripts/export-athlete.sql` provato da AnAthletesDataLeavesWholeIT, visto rosso su tre script rotti; `users.consented_policy_version` (V116) scritta alla registrazione; richiedere il consenso su un testo nuovo resta da costruire) · VERIFICATO (giro 10)**

- **Dove**: l'export sincrono è stato tolto (`OPERAZIONI.md:39-53`: «gestiti operativamente tramite
  il canale di contatto»), ma nel repository non c'è né uno script né una procedura per farlo.
  Il javadoc di `PrivacyPolicyController.java:21` parla ancora di un export. `users.health_consent_at`
  registra **quando**, non **a quale versione** dell'informativa. L'informativa promette di
  richiedere il consenso quando il testo cambia, e oggi non c'è modo di sapere chi ha accettato
  cosa.
- **Perché MEDIO**: i dati sono sanitari (art. 9), il consenso va dimostrato (art. 7.1) e una
  richiesta di accesso ha un mese di tempo (art. 12.3). Il giorno in cui arriva, oggi si scrivono
  query a mano su trenta tabelle.
- **Correzione proposta**: uno script SQL di export per `user_id`, provato con una IT, e una colonna
  con la versione del consenso accettato.
- **Sforzo**: medio.
- **Giro 2 (24/09), confermata con tre dettagli**: `RegistrationForm.java:61` convalida `privacyAccepted` ma non lo salva da nessuna parte (si salva solo `health_consent_at`, `UserService.java:127-129`); nemmeno `health_consents` ha una versione del testo; e il cambiamento del 21/09 (sonno e passi al coach, S-130) è proprio il caso per cui il §12 dell'informativa promette un consenso nuovo, che oggi non si può chiedere. L'esportazione resta senza strumento.

### S-035 — Capacitor espone a qualunque script della pagina un'interfaccia che scrive cookie, anche `HttpOnly`
**BASSO · RIAPERTA (giro 10, 03/10: su iOS il `SceneDelegate` del modello di Capacitor 8.5.2 crea `CAPBridgeViewController()` e scavalca lo storyboard, quindi `HybrxBridgeViewController` non parte; verificato sul progetto generato, non su un iPhone) · era: VERIFICATO (sorgenti di Capacitor 8.5.2 in `mobile/node_modules`, riletti al giro 2) · corretta (riaperta al giro 2, chiusa nel lotto 5: su Android e su iOS due plugin con il nome di CapacitorCookies e CapacitorHttp e nessun metodo sostituiscono quelli di core nella tabella del ponte (Bridge.registerAllPlugins e registerPluginInstance letti nei sorgenti 8.5.2), e l'interfaccia resta tolta. native-projects.test.mjs sui progetti generati, vista fallire. Non compilato qui: niente SDK Android né Xcode) · CORRETTO (lotto 4 del giro 10, 03/10: su iOS prepare.mjs sostituisce nel SceneDelegate generato CAPBridgeViewController() con HybrxBridgeViewController(), lo storyboard resta al nostro; Android era già a posto. native-projects.test.mjs «il controller radice su iOS è HybrxBridgeViewController, chiunque lo crei», vista rossa sul progetto generato prima. Non compilato qui (niente Xcode): il controllo su un iPhone è in OPERAZIONI §9bis. DECISIONI 2026-10-03 (7))**

- **Dove**: `CapacitorCookies.java:23` registra `CapacitorCookiesAndroidInterface` con
  `addJavascriptInterface`, e `setCookie` (`:42`) è raggiungibile anche con il plugin disattivato.
- **Perché BASSO**: oggi è coperto dalla CSP (`default-src 'self'`, niente frame esterni) e dalla
  navigazione limitata all'origine. Ma un XSS sull'origine diventerebbe una fissazione di sessione:
  i dati sanitari del telefono finirebbero nell'account di chi attacca.
- **Correzione proposta**: `removeJavascriptInterface` in `MainActivity`, applicato da
  `prepare.mjs`.
- **Sforzo**: piccolo.
- **Giro 2 (24/09), perché è riaperta**: `Bridge.java:660-664` registra sempre i plugin di core `CapacitorCookies` e `CapacitorHttp`, e `enabled: false` decide solo se si patchano `fetch` e `document.cookie`. Su Android `CapacitorCookies.setCookie` (`@PluginMethod`, `:76-91`) arriva a `CookieManager.setCookie`, la stessa scrittura che la correzione chiudeva; `CapacitorHttp.get` (`:95`) fa una richiesta nativa senza CORS né CSP, con i cookie `HttpOnly` della WebView, e restituisce a JavaScript tutte le intestazioni, `Set-Cookie` compreso (`HttpRequestHandler.java:220,291-299`). Su iOS lo stesso (`CapacitorCookies.swift:26-36`, `CapacitorHttp.swift:34-38`). Quindi uno script sull'origine fa ancora la fissazione di sessione, o legge la sessione nuova e il remember-me dal `Set-Cookie` e li manda fuori con un'altra richiesta nativa. La prova guarda solo `removeJavascriptInterface`. VERIFICATO leggendo i sorgenti installati; non eseguito su un telefono, e il presupposto (uno script sull'origine) resta difficile per la CSP. Correzione: rendere i due plugin non chiamabili dal ponte su tutte e due le piattaforme (un plugin con lo stesso nome che rifiuta ogni metodo, se la registrazione sostituisce quella di core, o una patch dei sorgenti), con la prova sul progetto generato.
- **Riaperta al giro 10 (03/10)** - vale per S-035 (lato iOS; Android regge) e S-124:
- **Dove**: `mobile/scripts/prepare.mjs:297-305` aggiunge `HybrxBridgeViewController` (con i due plugin
  muti `CapacitorCookies`/`CapacitorHttp` e l'esclusione dal backup di `Library/WebKit` e
  `Library/Cookies`) e punta lo **storyboard** a lui. Ma il template iOS di Capacitor 8.5.2
  (`node_modules/@capacitor/cli/assets/ios-spm-template.tar.gz`, `App/App/SceneDelegate.swift`) dichiara
  la scena in `Info.plist` (`UISceneDelegateClassName = SceneDelegate`) e in `scene(_:willConnectTo:)`
  fa `window = UIWindow(...)`; `window?.rootViewController = CAPBridgeViewController()`;
  `makeKeyAndVisible()`: sostituisce la finestra che UIKit aveva creato dallo storyboard con una nuova, con
  il controller **di serie**. `prepare.mjs` non tocca `SceneDelegate.swift` (grep: nessuna occorrenza in
  `scripts/` e `tests/`).
- **Effetto**: sull'iPhone il ponte visibile è `CAPBridgeViewController`: `capacitorDidLoad` di
  `HybrxBridgeViewController` non gira, quindi (a) `CapacitorCookies` e `CapacitorHttp` di core restano
  chiamabili da uno script dell'origine (S-035: fissazione di sessione, lettura di `Set-Cookie` con i
  cookie `HttpOnly`), (b) i cookie di sessione e `hybrx-remember` finiscono nel backup iCloud/locale
  (S-124).
- **Perché la prova non l'ha visto**: `native-projects.test.mjs:46-52` guarda lo storyboard e
  `AppDelegate.swift`, non chi crea il controller radice (generato oggi: 37 prove verdi).
- **Impatto oggi**: nessuno — l'unico IPA pubblicato è il non firmato del 21/09 (prima di tutte e due le
  correzioni). Conta il giorno in cui l'app iOS esce.
- **Correzione proposta**: in `prepare.mjs` sostituire in `SceneDelegate.swift`
  `CAPBridgeViewController()` con `HybrxBridgeViewController()` (o togliere `UISceneStoryboardFile` e la
  riga programmatica, lasciando lo storyboard); la prova legge `SceneDelegate.swift`. Poi una build su un
  iPhone che verifichi `isExcludedFromBackup` su `Library/Cookies`.
- **Sforzo**: S.

### S-036 — Variabili d'ambiente lette dal codice e non documentate
**BASSO · VERIFICATO · CORRETTO (tutte le variabili lette sono in `.env.example` e in `OPERAZIONI.md` §6.3; «two replicas» corretto in una, con il perché. `EveryVariableIsDocumentedTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- Assenti da `OPERAZIONI.md`: `AI_DAILY_PHOTO_CAP`, `APP_AI_CHAT_MODEL`, `APP_AI_INSIGHT_CRON`,
  `APP_SLOW_REQUEST_MS`, `STRAVA_BASE_URL`, `RAILWAY_DEPLOYMENT_DRAINING_SECONDS` (S-004). Assenti da
  `.env.example`: 26, fra cui `HEALTH_SYNC_ENABLED`, `MOBILE_*`, `COOKIE_SECURE`, `UPLOAD_TMP_DIR`,
  `APP_STORAGE_PATH`, `REMEMBER_ME_DAYS`. Tre di quelle impostate su Railway sono fra le non
  documentate.
- `OPERAZIONI.md:582` stima i costi con «two replicas»; il servizio ne ha una. Con due repliche
  tutti i limiti in memoria (il limitatore, i posti di concorrenza, il lock per atleta dei tetti AI)
  raddoppierebbero, e i file `.FIT` (S-005) finirebbero su due dischi: non è una frase innocua.
- **Correzione proposta**: completare le due liste; una prova che confronta le `${VAR}` di
  `application.properties` con `.env.example`.
- **Sforzo**: piccolo.

### S-037 — Cambiare i bersagli settimanali a metà settimana manda la home in 500 fino al lunedì
**CRITICO · VERIFICATO (banco con `PgResultSet` e `JdbcTemplate` veri; catena di codice riletta) · CORRETTO (`findForWeek` prende il livello con un `LEFT JOIN user_disciplines`; `SharedMappersReadWhatTheQuerySelectsTest` rifiuta ogni mapper condiviso che legge una colonna non selezionata, vista fallire sulle cinque colonne; `TheFrozenWeekKeepsTheLevelIT` esegue la query su PostgreSQL; DECISIONS 23/09 (9)) · VERIFICATO (giro 2) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL togliendo le colonne del livello)**

- **Dove**: `UserDisciplineRepository.java:204-212` (`findForWeek`) seleziona `discipline,
  weekly_km, weekly_sessions, NULL AS same_day_as`; il `map` condiviso (`:214-227`) legge anche
  `years_training`, `pace_1k_s_km`, `pace_5k_s_km`, `best_squat_kg`, `best_bench_kg`. Il livello
  dichiarato è arrivato con `5655c93` (2026-09-22, V96), che ha allungato il `map` e non questa
  query.
- **Scenario**: l'atleta cambia sedute o km settimanali di una disciplina, da martedì in poi →
  `replaceAll` → `freezeThisWeek` scrive `week_targets` per la settimana in corso → da quel momento
  ogni `findForWeek` lancia `PSQLException: The column name years_training was not found in this
  ResultSet`. `DashboardService.plannedWeek` (`:320`) e `NextWorkoutService.forAthlete` (`:92`, via
  `UserService.disciplinesForWeek`) non la catturano: **la home va in 500 a ogni apertura fino al
  lunedì dopo**, quando la settimana nuova non ha più righe congelate. Cadono con lei i riquadri del
  coach e la proposta della settimana.
- **Perché nessuna prova l'ha visto**: `MappedColumnsExistTest` confronta un mapper con la sua
  query, non un mapper condiviso da due query diverse; nessuna IT esegue `findForWeek`.
- **Correzione proposta**: il livello è dell'atleta, non della settimana: `LEFT JOIN
  user_disciplines` per le cinque colonne. Attenzione: `NULL AS years_training` **non** basta, il
  driver rifiuta `Integer` da `text` anche sul NULL; servono i cast (`NULL::smallint`,
  `NULL::numeric`). IT di regressione: `replaceAll` con un cambio, poi `findForWeek`, su PostgreSQL
  vero.
- **Mitigazione da operatore**, se servisse prima della correzione: cancellare le righe di
  `week_targets` della settimana in corso restituisce la home, e toglie solo la non-retroattività
  di questa settimana.
- **Sforzo**: piccolo.

### S-038 — Una chiamata HTTP di embedding dentro una transazione del database
**MEDIO · VERIFICATO (codice) + PLAUSIBILE (esaurimento del pool) · CORRETTO (la nota di una gara segnata e di una seduta spiegata si scrive dopo il commit e su un altro thread (`MemoryService.rememberAfterCommit` → evento `NoteToRemember`, `@Async @TransactionalEventListener`): la chiamata di embedding non tiene più una connessione del pool, e un inserimento fallito non fa saltare la gara. `ANoteIsWrittenAfterTheCommitTest`, vista fallire) · VERIFICATO (giro 2)**

- **Dove**: `AthleteEventService.add` / `markOnce` / `change` (`@Transactional`) → `remember`
  (`:227-237`) → `MemoryService.rememberIfNew` → `model.embed(...)` (`:237`); lo stesso da
  `PlannedSessionService.explainSkip` e da `CoachOperations.confirmPendingChange`.
- **Scenario**: il fornitore di embedding rallenta (timeout di lettura 60 s). Ogni richiesta che
  segna una gara o spiega una seduta saltata tiene una connessione del pool (10, attesa massima 3 s,
  `application.properties:16-17`) per tutta la chiamata: dieci così e ogni altra pagina fallisce in
  3 s. In più, un errore dell'`INSERT` in `ai_memory`, catturato in `rememberIfNew`, lascia la
  transazione esterna abortita e fa saltare il salvataggio dell'evento.
- **Correzione proposta**: la nota si scrive dopo il commit (`@TransactionalEventListener(AFTER_COMMIT)`
  o `@Async`), come fa già `NutritionService.correct`.
- **Sforzo**: piccolo/medio.

### S-039 — Il tetto di 500 sedute per atleta cancella la storia, e con lei i record
**MEDIO · VERIFICATO (codice e aritmetica) · CORRETTO (tolto il tetto di 500 sedute e la cancellazione della più vecchia: il ciclo di «Esegui» contro cui era nato lo ferma già la regola di una seduta in corso alla volta. Una seduta resta finché resta l'account, e con lei i record. `WorkoutSessionServiceTest.nothingIsDeletedToMakeRoom`, vista fallire) · VERIFICATO (giro 2)**

- **Dove**: `WorkoutSessionService.java:73` (`MAX_SESSIONS_PER_USER = 500`) e `makeRoom`
  (`:254-265`), chiamato a ogni `start`.
- **Scenario**: 4,5 sedute a settimana sono 500 in circa 2 anni e un mese. Da lì ogni seduta nuova
  cancella la più vecchia, con serie, note e la riga in `activities`, e senza dirlo. I massimali di
  palestra (`GymRecordRepository.bestLifts`) e i trend di carico si calcolano da quelle righe, quindi
  **un record può sparire**. È in contrasto con la regola di `CLAUDE.md`: «è la storia dell'atleta,
  e resta finché resta l'account». La decisione è in `DECISIONI.md`, ma è precedente ai record
  (V101-V102), che adesso ci si appoggiano.
- **Correzione proposta**: il tetto serve contro un ciclo di «Esegui», non contro chi si allena da
  anni. Quindi un limite di frequenza su `start` (un ciclo lo ferma quello) e un tetto di decenni,
  oppure rifiutare invece di cancellare, come `HealthWorkoutService.MAX_STORED_PER_PROVIDER`.
- **Sforzo**: piccolo.

### S-040 — La ricerca delle note simili usa un indice HNSW globale e filtra l'atleta dopo
**MEDIO · PLAUSIBILE (dipende dal piano scelto) · CORRETTO (l'indice HNSW globale è tolto (V108, con `lock_timeout`): la ricerca parte dall'indice per atleta e calcola la distanza esatta sulle sue note, al massimo 500. `SchemaMigrationIT.aiMemoryIsSearchedPerAthlete` (gira in CI con PostgreSQL vero)) · giro 2: non ricontrollabile qui, solo in IT, che non girano finché la CI è ferma (S-002) · VERIFICATO (giro 10)**

- **Dove**: `AiMemoryRepository.java:60` (`findSimilar`), indice `idx_ai_memory_embedding` (V1).
  Serve sia il richiamo delle note nel prompt sia il controllo dei doppioni in `rememberIfNew`.
- **Scenario**: se il pianificatore usa l'HNSW, prende circa `ef_search = 40` vicini **di tutti gli
  atleti** e poi scarta quelli degli altri. Il coach riceve meno note del dovuto, o nessuna, e i
  doppioni passano. Il rischio è più alto adesso, con pochi atleti.
- **La prova che lo vede**: una IT con 20 atleti da 200 note, 5 note dell'atleta A vicine al vettore
  `q`, `ANALYZE`; `findSimilar(A, q, …)` deve dare lo stesso risultato che con
  `enable_indexscan = off`.
- **Correzione proposta**: togliere l'indice HNSW. Per atleta ci sono al massimo qualche centinaio
  di righe, e una scansione esatta sull'indice per `user_id` è esatta ed economica (e si risparmia
  il costo dell'indice a ogni scrittura).
- **Sforzo**: piccolo.

### S-041 — Le migrazioni su tabelle vive prendono i lock senza `lock_timeout`
**MEDIO · PLAUSIBILE · CORRETTO (da V108 ogni migrazione comincia con `SET LOCAL lock_timeout = '5s'` (`EveryNewMigrationSetsALockTimeoutTest`, vista fallire su una migrazione di prova senza); la regola è in DEPLOYMENT e in CLAUDE.md. Le migrazioni fino a V107 sono applicate e immutabili: il rischio che descrivono resta per quelle, ma sono già passate) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-128**

- **Dove**: V104 (41 tabelle in una transazione sola) e ogni migrazione futura della stessa forma.
- **Scenario**: durante il deploy il contenitore vecchio serve ancora. La migrazione prende
  `activities` in esclusiva e aspetta `users`; una richiesta della home tiene `users` e aspetta
  `activities`: deadlock. PostgreSQL ne abortisce una. Se abortisce la migrazione, l'avvio fallisce,
  e senza healthcheck (S-004) il sito è giù.
- **Correzione proposta**: `SET LOCAL lock_timeout = '5s'` in testa alle migrazioni che toccano
  tabelle vive, una tabella per migrazione quando si può, e la regola in `OPERAZIONI.md`.
- **Sforzo**: piccolo.

### S-042 — Una resa della home costa 60-90 query
**MEDIO · VERIFICATO (conteggio sul banco, PostgreSQL 16) · CORRETTO (25/09: note e infortuni una volta per pagina, la carta della nutrizione in una transazione sola: 53 → 44 istruzioni, soglia di `TheHomeCountsItsQueriesIT` a 44, vista rossa prima. Il fuso era già una lettura al minuto. Restano quattro letture per chiave dell'account, lasciate di proposito: DECISIONI 2026-09-25 (2))**

- **Dove**: `DashboardController.dashboard` e i servizi che chiama: 51 punti distinti che toccano un
  repository, 33 metodi `@Transactional` attraversati (una transazione ciascuno), 28 chiamate che
  rileggono `users` per chiave (`AthleteClock.zoneOf/today/now`, `UserService.getProfile`,
  `getMacroTargets`). Più una query per ogni allenamento non valutato e per ogni seduta fatta
  nell'app, entro i due giorni mostrati.
- **Impatto**: a mille atleti è il costo della pagina più aperta. Non è un difetto oggi, ma è il
  carico del lancio.
- **La prova che lo misura**: un proxy di test sul `DataSource` che conta le `prepareStatement` su
  due `GET /dashboard`, con la soglia fissata dopo la prima misura. **Scritta il 23/09**
  (`TheHomeCountsItsQueriesIT`): **misurato in CI, 64 query alla prima apertura e 53 alle
  successive**, con cinque allenamenti recenti - la stima di 60-90 era pessimista. Soglia a 60.
- **Correzione proposta**: un solo `AthleteNow` e un solo profilo per richiesta, passati ai servizi.
  È la regola di `CLAUDE.md` per i prompt, estesa alla pagina.
- **Sforzo**: medio.
- **Giro 2 (24/09), misurata** (subagente, PostgreSQL 16 locale, un atleta con un anno di dati): **76 istruzioni alla prima apertura della home, 63 alla seconda**, uguali con 365 giorni o con 3 (nessuna query per riga); i cinque riquadri, alla prima scrittura del giorno, **altre 349** (62–76 ciascuno, perché ognuno ricostruisce il contesto dell'atleta). `users` si legge 9–10 volte, le note aperte 4. Con 120 home contemporanee su 4 core: 12 risposte 500 *«Connection is not available»*, p95 9,5 s. La soglia di `TheHomeCountsItsQueriesIT` (60, su un atleta con cinque attività) un atleta vero la supera già. Un prompt di riquadro con un anno di dati è ~46.000 caratteri, il doppio dei ~6.000 token della tabella dei costi.

### S-043 — Query che leggono tutta la storia dell'atleta a ogni ricalcolo
**BASSO · VERIFICATO (SQL) + PLAUSIBILE (costo) · CORRETTO (limite inferiore su `start_time` nei due grafici settimanali; il lavoro notturno con `EXISTS` per atleta. `TheHistoryIsReadWithABoundIT` su PostgreSQL vero, in CI (non vista fallire in locale: qui non c'è Docker)) · giro 2: non ricontrollabile qui, solo in IT, che non girano finché la CI è ferma (S-002) · VERIFICATO (giro 3: la sua IT non vedeva un limite troppo stretto: rinforzata con una corsa nella settimana più vecchia della finestra, ora vista fallire sul banco PostgreSQL) · VERIFICATO (giro 10)**

- **Dove**: i grafici settimanali (`ActivityQueryRepository.java:299` e `:354`) legano le attività
  alla settimana con `date_trunc('week', a.start_time AT TIME ZONE ?) = w.week_local`, che non usa
  nessun indice: ogni ricalcolo del riepilogo legge due volte tutte le attività dell'atleta. Stessa
  famiglia, senza cache: `personalBests` (a ogni pagina di storico), `distanceProgress`, `records`.
  Il lavoro notturno `UserActivitySummaryRepository.findEngagedSince` (`:51`) scandisce quattro
  tabelle di tutti gli atleti, perché nessun indice comincia dalla data.
- **Correzione proposta**: un limite inferiore su `start_time` nella giunzione; `EXISTS` per atleta
  nel lavoro notturno.
- **Sforzo**: piccolo.

### S-044 — Il purge del registro delle chiamate al modello si ferma a 20.000 righe per notte
**BASSO · VERIFICATO (costanti) · CORRETTO (fette finché tornano piene, dentro a `PURGE_BUDGET` (2 minuti) e sotto `MAX_PURGE_PASSES`; un warn se resta arretrato. `AiLedgerPurgeTest.aBacklogBeyondTheOldCeilingIsCleared`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `NightlyJobs.java:84-88`: 4 passate da 5.000. A 15-30 righe per atleta al giorno il
  pareggio è fra 700 e 1.300 atleti attivi; oltre, la conservazione «90 giorni» smette di valere e
  l'unico segnale è un log fisso «Purged 20000».
- **Correzione proposta**: fette finché la fetta torna piena, con un budget di tempo invece di un
  numero di passate.
- **Sforzo**: piccolo.

### S-045 — Le date dei record sono quelle UTC, non quelle dell'atleta
**BASSO · VERIFICATO (SQL) · CORRETTO (`records`, `distanceProgress` e `bestLifts` prendono il fuso dell'atleta (`AT TIME ZONE ?`, e `toInstant().atZone(zone)` per la progressione). `ARecordIsOnTheAthletesDayIT` su PostgreSQL vero: si salta qui, gira in CI; non vista fallire in locale. Tolta la lettura dei record da `/sessions`, che non li mostrava più) · giro 2: non ricontrollabile qui, solo in IT, che non girano finché la CI è ferma (S-002) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL con il fuso UTC al posto di quello dell'atleta)**

- **Dove**: `ActivityQueryRepository.java:535`, `GymRecordRepository.java:58,67` usano `AT TIME ZONE
  'UTC'`; `ActivityQueryRepository.java:648-652` usa il fuso della JVM. Il javadoc di
  `HistoryAndRecordsService` promette «il giorno dell'atleta».
- **Scenario**: una corsa all'una di notte a Roma è un record del giorno prima. `distanceProgress`
  finisce nel prompt con il fuso dell'host.
- **Correzione proposta**: la zona dell'atleta come parametro, come fanno già le altre query.
- **Sforzo**: piccolo.

### S-046 — Ordinamenti con `LIMIT` che non decidono i pari merito
**BASSO · VERIFICATO (SQL) + PLAUSIBILE (impatto) · CORRETTO (`, id` in coda ai tre ordinamenti (`p.id` per le schede). `ATieIsBrokenTheSameWayTest`, vista fallire) · VERIFICATO (giro 2)**

- **Dove**: `WeekProgressRepository.java:169` (`ORDER BY last_run ASC NULLS FIRST LIMIT`: le schede
  mai usate sono tutte pari, e il suggerimento sulla home può cambiare da una resa all'altra);
  `ActivityQueryRepository.java:60` e `TrainingHistoryRepository.java:110` (`ORDER BY … DESC LIMIT/
  OFFSET` senza secondo criterio: a parità di istante una riga si ripete o salta fra due pagine).
- **Correzione proposta**: `, id` in coda (e `position` per le schede).
- **Sforzo**: minimo.

### S-047 — Tre indici doppioni, e un endpoint che accetta una mappa senza limite
**BASSO · VERIFICATO (migrazioni, codice) · CORRETTO (V109 toglie i tre indici doppi (chiavi esterne coperte da UNIQUE e chiave primaria, `EveryForeignKeyIsIndexedTest` verde); `moveAll` rifiuta oltre 50 sedute (`MOST_MOVES_AT_ONCE`). `AWeekIsMovedWithinReasonTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- `idx_provider_connections_owner` duplica `uq_provider_connection_owner` (V6, va via con Strava);
  `idx_athlete_results_event` è coperto da `uq_athlete_results_event` (V99);
  `idx_weight_entries_user_day` duplica la chiave primaria `(user_id, weighed_on)` (V42). Ognuno è
  una scrittura in più a ogni `INSERT`.
- `POST /planned/move` (`PlannedSessionController.moveMany`, `:370`) accetta una mappa di spostamenti
  senza un numero massimo: almeno due query per voce in una transazione sola. Il limite c'è solo
  nel numero di parametri di Tomcat.
- **Correzione proposta**: `DROP INDEX` in una migrazione; rifiutare oltre, per esempio, 50 voci.
- **Sforzo**: minimo.

### S-048 — Una richiesta legittima con sei foto fa terminare il processo per OutOfMemory
**ALTO (era CRITICO fino a `-Xmx1536m`, 23/09) · VERIFICATO (banco rieseguito qui con `OpenAiChatModel` vero e i flag JVM di produzione) · CORRETTO (ogni foto per il modello passa da `ImageShrink.forTheModel` in `PhotoIntake`: JPEG entro 2048 px (il primo passo del fornitore), decodifica con sottocampionamento. Sei foto da 12 MP escono sotto un terzo del peso. Residuo dichiarato: HEIC e WebP, che il JDK non decodifica, passano intere entro il tetto di 10 MB. `SixPhonePhotosFitTest`, vista fallire) · VERIFICATO (giro 2)**

- **Dove**: `PhotoIntake.java:96`, `AiPhotoRules.java:31` (10 MiB per immagine), `PhotoLimits.java:35`
  (6 immagini per richiesta), `Dockerfile` (`-Xmx512m -XX:+ExitOnOutOfMemoryError`).
- **Causa**: Spring AI 1.1.8 (`OpenAiChatModel.createRequest` → `ModelOptionsUtils.merge`) converte
  l'intera richiesta in una stringa JSON e la rilegge, base64 delle foto compreso. Ogni 10 MB di
  foto diventano circa 100 MB di heap transitorio (il profilo del subagente: 281 MB di `char[]`
  per due foto).
- **Visto**: con 150 MB di heap già occupati, che è il probabile fondo dell'app, 1, 2 e 4 foto da
  4 MB passano con un picco di 150–180 MB; **6 foto da 4 MB (normali foto di un telefono) →
  `Terminating due to java.lang.OutOfMemoryError`**. Con 6 da 10 MB muore anche a heap vuoto.
- **Scenario**: un atleta fotografa una scheda alimentare di sei pagine, che è la richiesta più
  grande che l'app accetta. Nessun attaccante. Il processo muore: tutte le sessioni, che stanno in
  memoria, sono perse, e gli import in corso finiscono `FAILED`. Railway lo fa ripartire. Si ripete
  fino a 5 volte al giorno per account (il tetto foto).
- **L'heap è salito a 1536 MB il 23/09** (vedi DECISIONS, «L'heap sale a 1536 MB»). Sei foto da
  10 MB sono ~600 MB di picco, quindi con 2 GB di heap una richiesta passa, e ne bastano tre insieme
  per lo stesso esito. Alzare l'heap la porta da «una richiesta normale» a «qualche richiesta
  contemporanea», cioè da CRITICO ad ALTO, e costa memoria in ogni picco: la causa è la copia JSON
  del base64, e la correzione qui sotto serve comunque.
- **Correzione proposta**: ridimensionare e ricomprimere ogni foto prima del modello (lato lungo
  ~1600–2000 px, JPEG ~300 KB: `ProfilePhotoService.readBounded` sa già farlo); abbassare
  `MAX_IMAGE_BYTES`; un semaforo per le richieste con foto (una o due alla volta). La prova: il banco
  qui sopra, portato in `src/test`, deve passare con sei foto da 10 MB a `-Xmx512m`.
- **Sforzo**: medio.

### S-049 — Un errore del database mentre si prenota una chiamata perde per sempre un posto di concorrenza
**ALTO · VERIFICATO (giro 2: banco con `PlanProposalService` e `AiBudgetGuard` veri, eseguito) · CORRETTO (la proposta della settimana legge la data prima del posto e della prenotazione; controllati gli altri otto chiamanti, niente che vada al database fra il posto e il try. ADatabaseHiccupDoesNotLeakASlotTest.theWeekProposalReadsTheDateFirst, vista fallire (0 posti su 5)) · VERIFICATO (giro 10)**

- **Dove**: nove punti prendono il posto (`tryAcquireCallSlot`) e poi chiamano `reserve*` **fuori**
  dal `try/finally` che lo rilascia: `ChatService.java:374→382`, `OneShotCoach.java:127→132`,
  `GoalTextReader`, `ScheduleVisionService`, `DietVisionService`, `MealEstimateService`,
  `PhotoReadingService`, `GymPlanWriter`, `PlanProposalService`.
- **Scenario**: il pool delle connessioni si esaurisce per un attimo (attesa massima 3 s, vedi anche
  S-038) o PostgreSQL si riavvia. Ogni `reserve` che lancia un'eccezione si tiene il suo posto: dopo
  20, **ogni funzione AI risponde «occupato» a tutti** finché il processo non riparte. Nessun log lo
  dice.
- **Correzione proposta**: prenotare prima di prendere il posto, come fa già `SelfReportNotes`, o
  spostare la prenotazione dentro il `try`. Una prova con un `reserve` che lancia.
- **Sforzo**: piccolo.
- **Giro 2 (24/09), perché è riaperta**: `PlanProposalService.java:210` prende il posto, `:215` prenota, poi `:222` chiama `clock.today(userId)` fuori dal `try` di `:225`; quando la cache di un minuto del fuso è scaduta quella chiamata legge `users`, e se il pool è esaurito lancia. Ci si arriva da `PlannedSessionController.java:352`, `OnboardingController.java:449` e dallo strumento `draftTrainingWeek`. VERIFICATO eseguendo (banco rilanciato da me): con 5 posti e `clock.today()` che lancia, dopo 5 proposte restano 0 posti liberi e il registro ha 5 righe per domande mai fatte. Correzione: leggere la data prima di prendere il posto; una prova per chiamante accanto a `ADatabaseHiccupDoesNotLeakASlotTest`.

### S-050 — Il tetto di 5 giri di strumenti per turno non è un tetto: un turno di chat può fare completamenti senza limite
**ALTO · VERIFICATO (il meccanismo: banco rieseguito qui, 60 completamenti in un turno) + PLAUSIBILE (che il modello vero continui) · CORRETTO (oltre il tetto il modello riceve l'avviso una volta; se chiede ancora, `BoundedToolRounds.RoundsSpent` chiude il turno: al massimo 7 completamenti. Il turno interrotto scrive i giri nel registro (`AiBudgetGuard.recordRounds`) e dice all'atleta di dividere la domanda. `BoundedToolRoundsTest.askingAfterTheNoteEndsTheTurn`, `ATurnCutShortIsStillBilledTest`, viste fallire) · VERIFICATO (giro 2)**

- **Dove**: `BoundedToolRounds.java:84-87` e `spentBudgetResult` (`:111-120`). Oltre il quinto giro
  risponde a ogni strumento «budget spent», ma restituisce la conversazione **senza `returnDirect`**,
  quindi il ciclo di Spring AI continua finché il modello chiede strumenti.
- **Visto**: con un fornitore finto che chiede sempre uno strumento, **60 completamenti per un
  turno**, registrati come una riga del registro.
- **Scenario**: un messaggio costruito per far richiamare strumenti al modello, o un modello
  confuso. Il limite vero diventa la finestra di contesto: circa 2000 giri e circa 136 M token, cioè
  **10–20 $ per un solo turno**. Nessun tetto lo ferma: quello a token è spento (S-006) e comunque
  si controlla solo prima del turno; quello di piattaforma conta righe, e il turno ne vale una. Venti
  turni così tengono occupati tutti i posti.
- **Correzione proposta**: oltre il tetto, `returnDirect(true)` o un'eccezione dedicata che chiude il
  turno; un tetto rigido di completamenti per turno; il tetto a token controllato anche a metà
  turno.
- **Sforzo**: piccolo.

### S-051 — La corsia dei consigli (16 al giorno) si azzera cambiando fuso orario
**MEDIO · VERIFICATO (codice riletto; banco del subagente) · CORRETTO (la corsia dei consigli conta dalla finestra dell'atleta (`AthleteClock.activeWindowStart` per il controllo, `allowanceWindowStart` per la prenotazione), non dalla mezzanotte del fuso di adesso; `POST /timezone` ha un limite di 20 all'ora. `ChangingTheZoneResetsNothingTest`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `AiBudgetGuard.java:448-449` (`adviceAllowance`) e `:539-540` (`reserveAdvice`) contano
  da `clock.startOfToday(userId)`, cioè dalla mezzanotte **del fuso di adesso**, non dalla finestra
  fissata `allowanceWindowStart`. È esattamente il difetto che il commento di `dailyCap` racconta e
  corregge per la corsia delle 25, e che qui è rimasto. Anche `writesLeftToday` del riquadro guarda
  la data locale. `POST /timezone` (`TimeZoneController`) non ha limiti.
- **Scenario**: ogni ora si sceglie il fuso in cui mezzanotte è appena passata e si preme «chiedi»
  sul riquadro nutrizione: circa 384 consigli al giorno invece di 16. Sei account attivi bastano per
  esaurire il tetto di piattaforma e spegnere il coach per tutti (S-007).
- **Correzione proposta**: `allowanceWindowStart` anche qui; un limite su `/timezone`.
- **Sforzo**: piccolo.

### S-052 — Il registro gonfia i token dei turni con strumenti, fino a decine di volte
**MEDIO · VERIFICATO (banco rieseguito qui) · CORRETTO (il registro scrive la usage finale e basta, che Spring AI accumula già su tutti i giri; `BoundedToolRounds` tiene l'ultimo valore visto invece della somma, e serve solo per il turno che finisce senza risposta. Tolto il `recordSpend` a quattro argomenti. `BoundedToolRoundsTest`, vista fallire (28.000 invece di 7.000). DEPLOYMENT §8: la storia dal 20 al 23/09 sovrastima la chat) · VERIFICATO (giro 2)**

- **Dove**: `BoundedToolRounds.java:78-82` somma la usage di ogni giro, ma in Spring AI 1.1 la usage
  di ogni risposta è già cumulativa; `ChatService.java:405` aggiunge poi la somma alla usage finale,
  anch'essa cumulativa.
- **Visto**: 59 giri → 9,24 M token sommati, più i 347.200 della risposta finale = 9,59 M scritti
  nel registro. Con 3 giri reali, 2,4 volte il vero.
- **Impatto**: il tetto a token di piattaforma (S-006), se lo si accende, scatta a caso; e un turno
  che finisce in eccezione non registra nessun token.
- **Correzione proposta**: registrare solo la usage finale. Va fatta **prima** di accendere
  `AI_DAILY_PLATFORM_TOKEN_CAP`.
- **Sforzo**: piccolo.

### S-053 — Il self-report dimezza le domande in chat: ~12 al giorno invece di 25
**MEDIO · VERIFICATO (codice riletto; banco del subagente: 25 messaggi, 12 risposte, 25 righe) · CORRETTO (corsia sua: `reserveNoteRead` scrive `notes:`, tetto `app.ai.daily-note-read-cap` (30, `AI_DAILY_NOTE_READ_CAP`) e tetto della piattaforma sopra; le venticinque escludono `notes:%`; il posto di concorrenza si prende prima della riga. `ReadingANoteIsNotAQuestionTest`, `SelfReportNotesTest.noSlotNoRow`, viste fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Dove**: `ChatService.java:370` chiama `SelfReportNotes.readAndRemember` prima della propria
  prenotazione; `SelfReportNotes.java:127` prenota `"self-report"` nella corsia delle 25. Ogni
  messaggio di almeno 20 caratteri costa due righe. E `:127→136` scrive la riga **prima** di sapere
  se c'è un posto libero: senza posto, la chiamata non parte ma la riga resta.
- **Da dove viene**: l'audit di settembre (C-1) ha deciso di contare il self-report, perché era una
  chiamata che nessun tetto vedeva. Giusto il contarla; il dove si può discutere.
- **Correzione proposta**: una corsia sua (un prefisso, come foto e consigli) o un conteggio a metà;
  il posto preso prima della riga.
- **Sforzo**: piccolo.

### S-054 — Tetti AI: tre difetti minori della stessa famiglia
**BASSO · VERIFICATO (banchi del subagente; codice riletto) · CORRETTO (due su quattro, gli altri due decisi: `ReentrantLock` al posto di `synchronized` con i thread virtuali (`TheBudgetLockDoesNotPinTest`); un voto illeggibile non si richiede per un giorno (`WorkoutEffectivenessServiceTest.anUnreadableAnswerIsNotAskedAgainAtOnce`, vista fallire). Non fatti di proposito, con il perché in `DECISIONI.md`: l'atomicità del tetto di piattaforma fra atleti diversi, e i tentativi ripetuti su timeout, che restano PLAUSIBILE) · VERIFICATO (giro 2)**

- **`synchronized` intorno all'I/O del database con i thread virtuali di Java 21**
  (`AiBudgetGuard.java:503/518/534`): il thread portante resta bloccato (`-Djdk.tracePinnedThreads`
  → `reason:MONITOR`). Sotto carico alimenta S-049. Correzione: `ReentrantLock`.
- **Il tetto di piattaforma non è atomico fra atleti diversi** (`:307-316`, il lock è per atleta):
  con tetto 50 e 400 atleti in parallelo passano 53–77 chiamate. Qualche decina su 2000, trascurabile
  in €.
- **Tentativi ripetuti** (`max-attempts=2`) su timeout o 5xx: il fornitore può fatturare anche la
  risposta che non abbiamo ricevuto, con una riga sola nel registro. PLAUSIBILE.
- **Un voto del modello che non si interpreta non si salva** (`WorkoutEffectivenessService.grade`), e
  si richiede a ogni visita fino al tetto dei consigli: la forma di S-001 in piccolo. PLAUSIBILE.

### S-055 — Il limitatore in memoria: una cache sola da 100.000 chiavi per tutti i limiti
**BASSO · VERIFICATO (banco del subagente) · CORRETTO (i limiti di un'ora o più in una cache loro, che la piena di chiavi al minuto non tocca. `AnHourlyLimitIsNotWashedOutTest`, vista fallire sulla cache unica) · VERIFICATO (giro 2)**

- **Dove**: `RateLimiter.java:25-28`. Il login crea la chiave per email anche quando la richiesta è
  già rifiutata (l'`&` di `LoginThrottleFilter.java:76-77`).
- **Scenario**: circa 300.000 richieste rifiutate ed economiche con chiavi nuove cacciano un secchio
  esaurito e non toccato: i limiti **orari** (foto 20/h, registrazione 3/h, check-in 12/h) tornano
  pieni. I limiti al minuto non ci guadagnano niente. Memoria stabile (~60 MB).
- **Correzione proposta**: cache separate per i limiti orari, o i limiti orari nel database (come
  `HealthRateLimiter`).
- **Sforzo**: piccolo/medio.

### S-056 — Il dettaglio di una corsa si interrompe a metà pagina, con stato 200
**ALTO · VERIFICATO (log di produzione, template attuale) · CORRETTO (il passo lo scrive `Pace.perKm`, una copia sola per le quattro che c'erano; il template non ha più l'espressione con l'apostrofo; `TheWholePageRendersTest.aRunDetailRendersToTheEnd` rende la pagina per intero, vista fallire con lo stesso errore dei log di produzione; DECISIONS 23/09 (9)) · VERIFICATO (giro 2)**

- **Dove**: `templates/activity/detail.html:32`: `… + ''' ' + …`. Nelle espressioni di Thymeleaf
  l'apostrofo dentro un letterale si scrive `\'`, non `''`, e il parser rifiuta l'espressione.
- **Visto in produzione** (2026-09-22 19:56): `TemplateProcessingException: Could not parse as
  expression … (template: "activity/detail" - line 32, col 23)`, seguito da *«Cannot render error
  page … as the response has already been committed»*: la richiesta risulta `200`.
- **Scenario**: ogni attività con un passo, cioè ogni corsa e camminata. È la trappola scritta in
  `CLAUDE.md`: la pagina arriva troncata con stato 200, sopra alla riga del passo sembra a posto,
  sotto non c'è niente, e non arriva nemmeno lo `<script>` in fondo al layout, quindi niente sulla
  pagina funziona. Dal 22/09 il nome sulla carta dell'ultima sessione porta proprio lì (`998a7c7`).
  La riga c'è almeno dal 13/09 (il confine della storia disponibile qui).
- **Perché nessuna prova l'ha visto**: `TheWholePageRendersTest` rende le pagine, ma evidentemente
  non questa con un'attività che ha un passo.
- **Correzione proposta**: `'\' '`, o meglio il passo formattato in Java come nel resto
  dell'applicazione; una prova che rende `activity/detail` con una corsa vera.
- **Sforzo**: minimo.

### S-057 — Un rinnovo del remember-me in parallelo butta fuori l'atleta con un 500
**MEDIO · VERIFICATO (log di produzione, configurazione) + PLAUSIBILE (la causa) · CORRETTO (`GracefulRememberMeServices`: il token appena ruotato vale ancora 30 secondi per le richieste già partite; una discordanza vera fuori da quella finestra resta un furto (token cancellati) ma finisce al login invece che in un 500. E una sessione scaduta per il limite esce solo da quel dispositivo (`SecurityConfig.expiredSessionLogout`). `ARememberedDeviceSurvivesARaceTest` e `AnExpiredSessionSignsOutOneDeviceTest`, viste fallire (la prima con lo stesso `CookieTheftException` dei log di produzione)) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- **Visto in produzione** (2026-09-22 16:49): `CookieTheftException: Invalid remember-me token
  (Series/token mismatch)` arrivato fino al servlet, cioè un 500.
- **Dove**: `SecurityConfig.java:410-426`: `PersistentTokenBasedRememberMeServices` senza gestione
  del furto. Spring, quando vede una serie con un token vecchio, **cancella tutti i token
  dell'atleta** e rilancia l'eccezione.
- **Causa probabile**: non un furto, una gara. La sessione è scaduta (30 minuti), la pagina fa
  partire più richieste insieme (la home ne fa fino a cinque, una per riquadro), la prima rinnova
  il token e le altre arrivano con quello vecchio. L'atleta vede un errore e si ritrova fuori su
  **tutti** i dispositivi.
- **Correzione proposta**: tollerare per qualche secondo il token appena sostituito (la variante
  «grace period» che molte applicazioni usano), e una pagina di accesso invece del 500 quando il
  furto è vero.
- **Sforzo**: piccolo/medio.

### S-058 — Tre avvisi della home spenti per errore il 22/09
**MEDIO · VERIFICATO (codice e commit) · CORRETTO (lotto S-058, 2026-09-23: «rimettili») · VERIFICATO (giro 2)**

- **Dove**: `DashboardController.gatherBanners` (`:528-547`) legge dal modello `weightReminderDue`,
  `nothingChosenYet` e `weekWrapUp`, e nessuno li imposta più: `373c280` (2026-09-22) li ha tolti
  come «sei attributi calcolati a ogni caricamento e letti da nessuno», cercandoli solo nei
  template. Li leggeva il Java.
- **Effetto**: in produzione non compaiono più il promemoria del peso, l'avviso «nessun obiettivo
  scelto» e quello di fine settimana. Nessuna prova va rossa: `WeekWrapUpTest` legge il sorgente e
  il bundle, `WeightReminderFlowTest` chiama il metodo a mano.
- **È la regola di `CLAUDE.md`** («per dire che un metodo Java è morto servono tre ricerche») vista
  dal lato degli attributi di modello: un attributo si legge anche con `getAttribute`.
- **Correzione fatta**: rimessi i tre `addAttribute`, accettando le due letture per apertura.
  `TheHomeBannersAreLitTest` esegue il controller e guarda `setupBanners`; vista fallire prima della
  correzione (3 casi su 4). In `CLAUDE.md` la regola delle tre ricerche ora nomina anche gli attributi
  di modello.
- **Sforzo**: piccolo.

### S-059 — Gli infortuni che l'atleta registra non arrivano al coach, e la documentazione dice il contrario
**ALTO · VERIFICATO (nessun chiamante di `openInjuries`; nessun prompt legge `athlete_injuries`) · CORRETTO (`OpenInjuries` in tutti e cinque i coach; DECISIONS 23/09 (2)) · VERIFICATO (giro 2)**

- **Dove**: `HistoryAndRecordsService.openInjuries` (`:450-454`) non ha chiamanti in `src/main`.
  `CoachPrompt`, `GymCoachPrompt`, `DashboardCommentService`, `AiCoachToolCatalog` parlano di
  infortuni solo come **note di memoria**, quelle che il coach ricava dalla chat. La tabella
  `athlete_injuries`, cioè la pagina «Storico → Infortuni», non la legge nessun prompt.
- **La documentazione dice il contrario**: `CLAUDE.md` («`openInjuries` legge tutti gli infortuni
  aperti… un coach che ignora il decimo infortunio…»), `docs/prodotto/SPECIFICA.md:2085`, `docs/DECISIONI.md`. La
  prova `TheHistoriesArePagedTest.theCoachIsNotPaged` legge il sorgente, quindi è verde.
- **Scenario**: l'atleta segna «tendine d'Achille, aperto» nella pagina degli infortuni e il giorno
  dopo chiede al coach la seduta: il coach non lo sa, e può proporre ripetute in salita. Per
  un'applicazione che allena persone vere è il difetto con le conseguenze più fisiche del registro.
- **Correzione proposta**: portare gli infortuni aperti nel contesto di ogni coach, in una classe sua
  come `MarkedDates` (la regola di `CLAUDE.md` sui blocchi dei prompt), con una prova che ogni coach
  la chiami. Oppure, se non deve succedere, correggere le tre frasi. Da decidere, ma la prima sembra
  quella promessa.
- **Sforzo**: piccolo/medio.

### S-060 — Limiti dei campi di testo scritti due volte, e cinque campi senza limite sul server
**MEDIO · VERIFICATO (prove a runtime viste fallire sul codice di prima) · CORRETTO (lotto «limiti speculari», 2026-09-23) · VERIFICATO (giro 2)**

- **Chiesto**: *«metti dei limiti a tutte le input di testo»*, *«tutti i controlli devono essere
  speculari sia be che fe»*.
- **Cosa c'era**: 77 campi di testo, 15 senza `maxlength` (accesso, registrazione, profilo, tre
  dell'iscrizione). I limiti del server erano scritti a mano, separati da quelli della pagina. Non
  c'era nessun limite sul server per il nome e la nota di un infortunio (`VARCHAR(120)`,
  `VARCHAR(1000)`), per il nome e la nota di un record (`VARCHAR(120)`, `VARCHAR(500)`) e per la nota
  del feedback sul programma (`VARCHAR(600)`): una richiesta scritta a mano faceva un 500, come
  S-001. La domanda veloce sotto ai riquadri si fermava a 500 nella pagina e a 2000 sul server.
- **Correzione fatta**: `TextLimits` è l'unica fonte. Ogni campo di testo la legge con `th:maxlength`
  e il server applica la stessa costante; i cinque campi scoperti sono tagliati alle loro colonne.
  I numeri scritti come testo (distanza di un risultato, km di base, massimali dell'iscrizione, km e
  minuti di una seduta) si rifiutano se sono più lunghi della casella. Le prove:
  `EveryTextFieldIsBoundOnBothSidesTest`, `TheServerStopsWhereThePageStopsTest`, `PaceIsTwoBoxesTest`.
- **Effetto su S-022**: sui campi numerici corti (6–7 caratteri) il limite di lunghezza chiude anche
  la forma `1e-9999…`. S-022 resta aperto per il peso (`type="number"`, legato a `BigDecimal`), per il
  valore di un record (12 caratteri bastano per `1e-999999999`) e per il numero passato dal modello in
  `CoachOperations`.
- **Fuori da questo giro**: i campi `type="number"` (il browser ignora il loro `maxlength`, il server
  li lega a tipi numerici con `@Min`/`@Max`) e gli altri controlli speculari (obbligatorietà,
  formato).

### S-061 — Il filtro della chat rifiuta domande da allenatore: «Mi fa male il ginocchio», «Come faccio a dimagrire?»
**MEDIO (rivalutata al giro 2: il residuo è più raro del difetto di partenza, che era ALTO) · VERIFICATO (giro 2: sulla classe vera) · CORRETTO (le parole di tutti i giorni (film, software, java, python, finanza, matematica, religione, capitale, videogioco, translate, elezione) sono vietate solo dentro alla richiesta; comunism/comunist al posto di comunis, senza «relig»; la dieta che l'atleta ha o su cui chiede un parere (sono in dieta da, faccio dieta, vorrei sapere se, la tua opinione) non è una richiesta. La chat usa un metodo solo, gate, e il corpus passa da lì: le domande del giro 2 in allowed.txt, viste rosse)**

- **Dove**: `CoachTopicPolicy.allows` (`:160-169`), applicato da `ChatService.java:315` prima del
  modello. È una lista di parole ammesse, e passa solo ciò che ne contiene una; l'eccezione vale per
  la risposta a una domanda del coach, non per il primo messaggio.
- **Visto qui**: rifiutate «Mi fa male il ginocchio», «Ho mal di schiena», «Sono stanco, cosa
  faccio?», «Come faccio a dimagrire?», «Voglio perdere 3 chili», «Quanto devo mangiare stasera?»,
  «Ho dormito male stanotte», «E domani cosa faccio?». Passano «Che allenamento faccio oggi?» e
  «Quanti km devo correre domenica?». Sul banco del subagente sono passate 5 domande realistiche su 20.
- **Impatto**: il coach risponde «non sono un motore di ricerca» proprio alle domande più frequenti,
  e su dolore e infortuni, dove un consiglio (vedere un medico, cosa evitare) conta di più.
- **Correzione proposta**: da decidere. Nel codice tenere solo i divieti espliciti (la lista nera) e
  lasciare il perimetro al prompt di `SecureCoachPrompt`; oppure allargare molto il vocabolario e
  tenere conto della conversazione. In tutti e due i casi un corpus di domande vere come prova.
- **Sforzo**: medio.
- **Giro 2 (24/09), perché è riaperta**: la correzione (`d8f691a`) è passata a una lista nera, e le parole di quella lista rifiutano domande da allenatore con la stessa risposta «non sono un motore di ricerca»: «Lavoro nel software e sto seduto 10 ore: che esercizi faccio per la schiena?», «Ieri ho visto un film fino a tardi e sono distrutto, salto la corsa?», «Posso tornare a correre senza restrizioni dopo la distorsione?», «How does my 10K time translate to a half marathon pace?», «Faccio l'insegnante di matematica…», «Lavoro in finanza…», «Should I film myself running?». E il controllo delle diete (`19515bc`) risponde «Non preparo diete…» a domande che parlano di un sintomo o chiedono un parere: «Sono in dieta da 2 settimane e nei lunghi mi gira la testa, è normale?», «Da 3 giorni faccio dieta e in palestra mi sento senza forze», «la dieta vegana va bene per un triatleta?». Il sintomo non viene né trattato né salvato come nota. VERIFICATO sulla classe vera (i casi del subagente, rilanciati). Il corpus (`CoachTopicCorpusTest`) prova solo `allows`, non i due filtri aggiunti dopo (`asksForDiet`, `asksWhoItIs`): oggi le sue 122 domande passano tutti e tre, ma allargare un filtro non lo farebbe diventare rosso. Correzione: frasi precise al posto delle parole generiche; «sono in dieta / in dieta da / faccio dieta» come diete che l'atleta ha già; le domande qui sopra nel corpus; il corpus passato da un metodo solo, lo stesso che usa la chat. Le risposte trattenute in uscita sono S-103.

### S-062 — Nelle settimane dopo la fine del mese spostare una seduta è rifiutato, con un messaggio falso
**ALTO · VERIFICATO (E2E del subagente; codice riletto) · CORRETTO (il limite dello spostamento è la domenica dell'ultima settimana che l'agenda fa sfogliare (`lastMovableDay`, la stessa costante `FURTHEST_WEEK`), e il messaggio dice il limite vero; `AMoveReachesEveryShownWeekTest`, vista fallire sul caso del 23/09; DECISIONS 23/09 (9)) · VERIFICATO (giro 2)**

- **Dove**: `PlannedSessionService.moveTo` (`:942-946`) rifiuta i giorni dopo
  `lastDayOnTheCalendar(today)` (`:701`), cioè la domenica dopo la fine del mese corrente. Da
  `812f7ba` l'agenda si sfoglia fino a 12 settimane e più, con trascinamento e «Salva» in ognuna.
- **Scenario**: il 23/09, su `/planned?settimana=3`, si trascina una seduta e si salva: «Puoi
  spostare una seduta solo nei sette giorni mostrati», il giorno era fra quelli mostrati, niente
  cambia. A fine mese succede già dalla settimana dopo.
- **Correzione proposta**: la stessa finestra che la pagina disegna; un messaggio vero.
- **Sforzo**: piccolo.

### S-063 — Ogni azione sull'agenda riporta alla settimana corrente
**MEDIO · VERIFICATO dal subagente (E2E), non riletto qui · CORRETTO (la pagina ricorda nella sessione la settimana e il mese che mostrava (valori scelti e limitati dal server, non dal modulo), e ogni ritorno all'agenda ci riporta (`PlannedSessionController.agendaWhereItWas`); lo scroll lo rimette già `app.js`, che guarda solo il percorso. `TheAgendaComesBackToTheSameWeekTest`, vista fallire) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-128**

- `PlannedSessionController` (`answer()` `:605`, `move` `:489`, `moveMany` `:516-520`): i moduli non
  portano `settimana`/`mese`, e dopo eliminare, saltare o spostare si atterra su «questa settimana»
  con lo scroll di prima: sembra che il gesto non sia servito. Correzione: i due parametri nei moduli
  e nel redirect, validati.

### S-064 — Il calendario del mese non mostra le gare oltre [-60, +180] giorni
**MEDIO · VERIFICATO (codice riletto; E2E del subagente) · CORRETTO (la pagina legge le date segnate dell'intervallo che mostra, settimana e mese insieme, con una query sola (`AthleteEventService.between`); la finestra della home resta alla home. `TheMonthShowsEveryMarkedDateTest`, vista fallire) · VERIFICATO (giro 2)**

- `PlannedSessionController:97` usa `events.forTheDashboard()`, la finestra della home, per un mese
  che si sfoglia di ±12. È la trappola di `CLAUDE.md` «una query della home non risponde alla domanda
  di uno storico». Correzione: le date segnate dell'intervallo della griglia.

### S-065 — Salute: un allenamento con una distanza minima fa fallire tutto il lotto, a ogni sincronizzazione
**MEDIO (solo con `HEALTH_SYNC_ENABLED=true`) · VERIFICATO (E2E del subagente; colonna riletta) · CORRETTO (una porta sola per le sei sorgenti: il costruttore di `NewActivity` rende vuoto un passo più lento di un'ora al km (`Pace.storable`) e un dislivello negativo o oltre 20.000 m; niente più overflow sulla colonna, quindi il lotto del telefono si salva. `HealthWorkoutServiceTest.aDistanceByAccidentIsNotAPace`, vista fallire) · VERIFICATO (giro 2)**

- `HealthWorkoutService.normalize:141` calcola il passo `durata / km` senza limite, e
  `avg_pace_s_km` è `NUMERIC(6,1)`: uno yoga di 30 minuti con 10 m dà *numeric field overflow* → 500,
  e il resto del lotto non si salva. Il telefono rimanda la stessa finestra, quindi la
  sincronizzazione resta bloccata. Correzione: passo nullo sopra un tetto, dislivello nel suo
  intervallo.

### S-066 — La carta palestra perde il quarto riquadro quando il voto non arriva
**BASSO · VERIFICATO dal subagente (E2E) · CORRETTO (la risposta alla POST del voto, quando il coach non risponde, tiene il riquadro e dice «Non disponibile ora» (`ratingAsked`). `TheGymCardAlwaysHasFourTilesTest.aGradeThatDoesNotComeKeepsItsSquare`, vista fallire) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-128**

- `WorkoutEffectivenessController:39-49` e `fragments/effectiveness.html:28-58`: con il voto nullo il
  frammento non rende niente, e lo scambio toglie il riquadro. Contro la regola «sempre quattro».

### S-067 — Date in inglese nell'interfaccia italiana
**BASSO · VERIFICATO (codice riletto) · CORRETTO (`AthleteTimeFormat` prende il locale della richiesta (`ThemeAdvice`, `LocaleContextHolder`): mesi e giorni nella lingua della pagina, i pattern numerici invariati. `AthleteTimeFormatTest.namesAreInTheAthletesLanguage`, vista fallire) · VERIFICATO (giro 2)**

- `AthleteTimeFormat.format` usa `Locale.ROOT` (`:49`), e il suo javadoc dice che nessuno passa
  lettere; `last-session.html:217` passa `'d MMM'` («23 Sep» sulla home) e `running-workout.html:60`
  `'EEE dd/MM HH:mm'`. Correzione: il formato nella lingua dell'atleta, e una prova che rifiuti
  lettere nei pattern di `format`.

### S-068 — Una seduta inserita a mano risulta «misurata»
**BASSO · VERIFICATO dal subagente (codice) · CORRETTO (`isMeasured` esclude anche MANUAL, le cui calorie sono una stima nostra. `DailyEnergyServiceTest.aHandWrittenWorkoutIsNeverMeasured`, vista fallire) · VERIFICATO (giro 2)**

- `ActivityQueryRepository.TrainedEnergy.isMeasured:208-209` esclude `IN_APP` ma non `MANUAL`, che
  salva una stima (`ManualActivityService:148-152`): sparisce l'etichetta «Stima».

### S-069 — «1 esercizi · 3 serie»
**BASSO · VERIFICATO · CORRETTO (`plan.exerciseSets`, e le due sorelle `plan.exerciseCount` e `history.count`, con `choice` e un ramo per lo zero, in tutte e due le lingue. `WeekVerdictWordingTest.theExercisesAgree`, vista fallire) · VERIFICATO (giro 2)**

- `plan.exerciseSets={0} esercizi · {1} serie` (`messages_it.properties:660`) senza `choice`.

### S-070 — Le calorie che arrivano dal telefono sono già attive, e il server le tratta come totali
**ALTO · VERIFICATO (Android: codice del plugin; server riletto) + PLAUSIBILE (iOS) · CORRETTO (all'arrivo dal telefono le calorie attive diventano totali (`HealthWorkoutService.totalKcal` → `RestingMetabolism.totalKcal`, sulla durata intera). Residuo dichiarato: le righe già salvate dal telefono restano attive, ricalcolarle è una decisione aperta. `HealthWorkoutServiceTest.thePhonesActiveCaloriesAreStoredAsTotal`, vista fallire (620 invece di 708)) · VERIFICATO (giro 2)**

- **Dove**: il plugin Android legge `ActiveCaloriesBurnedRecord` (`HybrxHealthPlugin.kt:486`), iOS
  `totalEnergyBurned` di un `HKWorkout` (`.swift:434`, che per Apple è energia attiva); il server le
  salva come arrivano, e da `819a25c` le calorie salvate sono **totali**: `DailyEnergyService`
  toglie il riposo (`RestingMetabolism.activeKcal`).
- **Scenario** (banco del subagente): 700 kcal attive in 60 minuti → il monitor ne conta 612; 300 in
  90 minuti di palestra → 167; 150 in un'ora di camminata → 62. La carta scrive «Calorie totali 700»
  invece di ~789.
- **Correzione proposta**: all'arrivo, per le sorgenti del telefono, `RestingMetabolism.totalKcal
  (attive, durata)`; e una decisione sulle righe già salvate.
- **Sforzo**: piccolo (medio con il ricalcolo).

### S-071 — Nessun file `.FIT` diventa «palestra»: la forza è salvata come TRAINING
**ALTO · VERIFICATO (codice riletto; banco del subagente con l'SDK FIT) · CORRETTO (il parser legge il sottosport: `TRAINING` + `STRENGTH_TRAINING` è palestra. Residuo dichiarato: le righe già importate si correggono solo rileggendo i file (vedi S-005). `AGymWatchFileIsGymTest` (file scritto con l'SDK FIT), vista fallire) · VERIFICATO (giro 2)**

- `GarminFitParser.java:115` mappa solo `session.getSport()`; la palestra Garmin è `sport=TRAINING`,
  `sub_sport=STRENGTH_TRAINING`, e il sottosport non si legge. Le sedute di pesi da orologio non
  contano come palestra nella settimana, non chiudono le sedute pianificate e non si fondono con
  quella fatta nell'app: il monitor conta due volte. Correzione: leggere il sottosport. Le righe già
  salvate non si recuperano senza gli originali (S-005).

### S-072 — Una seduta chiusa nell'app dopo che l'orologio l'ha già sincronizzata diventa un doppione
**MEDIO · VERIFICATO dal subagente (percorso letto) · CORRETTO (`InAppWorkoutHistory.record` passa da `ActivityService.createWithResult`, cioè dalla fusione dei doppioni come ogni altra sorgente; e nella fusione le calorie stimate dell'app non sovrascrivono quelle misurate dall'orologio. `DuplicateWorkoutMergeTest.anInAppSessionJoinsTheWatchRow` vista fallire (320 invece di 455); `InAppWorkoutHistoryTest` riscritta sulla porta comune) · VERIFICATO (giro 2)**

- `InAppWorkoutHistory.java:55-86` salva senza passare da `DuplicateWorkoutMerge`. Doppio storico,
  doppie calorie, doppia fatica nella prontezza.

### S-073 — Il METCON del programma non si chiude mai con una seduta dell'app o del telefono
**MEDIO · VERIFICATO dal subagente (percorso letto) · CORRETTO (`SportType.closes()`: un allenamento di forza chiude anche una seduta TRAINING, cioè il METCON, sempre dopo la disciplina esatta; una regola sola per l'arrivo dell'allenamento, la seduta scritta dopo e la striscia della settimana. Un HIIT non chiude la forza. `AMetconClosesWithTheGymTest`, vista fallire) · VERIFICATO (giro 2)**

- `ProgrammeService.java:259` scrive il METCON come TRAINING; la chiusura vuole lo stesso sport
  (`PlannedSessionService.claim`, `closeIfAlreadyDone`, l'arrivo di un allenamento).
- **Riletto il 23/09, e la frase di prima era vera a metà.** Il tracker dell'app scrive sempre
  STRENGTH (`InAppWorkoutHistory:77`), quindi un METCON fatto col tracker non lo chiude mai. Ma
  telefono, orologio e Strava dipendono dal tipo scelto sull'orologio (`SportType.normalize`,
  `GarminFitParser.mapSport`): «Forza», «Functional strength», «CrossFit» → STRENGTH; «HIIT»,
  «Cross training», «Cardio», «Workout» → TRAINING, che il METCON lo chiude già. Scrivere il METCON
  come STRENGTH aggiusterebbe il primo caso e romperebbe il secondo: la correzione giusta è che il
  METCON si chiuda con tutti e due.

### S-074 — Una serie «8-10» spuntata senza toccarla: 10 per la progressione, zero per tonnellaggio e calorie
**MEDIO · VERIFICATO dal subagente (banco) · CORRETTO (una forbice «8-10» vale il suo numero più basso dappertutto: per la progressione (le fatte si leggono dal più basso, quindi sale solo con la cima chiusa davvero), per il tonnellaggio della carta e della cartolina e per le calorie (`COUNTED_REPS` e le due query, con il valore letto dal numero in testa). `ARangeTickedAsIsTest` vista fallire; `GymEnergyFromTheWorkTest` tiene uguali regola Java e le due SQL; `TheVolumeLiftedIsRealSqlIT` aggiornata (CI)) · VERIFICATO (giro 2) · VERIFICATO (giro 3: la sua IT non vedeva sparire il filtro sulle ripetizioni (per «max» basta già substring): rinforzata con «10x» nelle due query, ora vista fallire sul banco PostgreSQL)**

- Il campo nasce con il testo del piano; la progressione prende il numero più alto, il tonnellaggio
  scarta ciò che non è un numero. La progressione sale senza che la cima sia stata chiusa.

### S-075 — La barra «le tue domande» conta da mezzanotte, il tetto conta da un'altra finestra
**MEDIO · VERIFICATO (codice riletto: `AiBudgetGuard.java:424` contro `:276`) · CORRETTO (la barra conta dalla stessa finestra del tetto, e barra, chat e commenti della palestra dicono la stessa cosa: «si azzera entro 24 ore dalla prima domanda della giornata», che è vero (la finestra dura da 20 a 24 ore). `ChangingTheZoneResetsNothingTest.theBarCountsLikeTheCap`, vista fallire) · VERIFICATO (giro 2) · VERIFICATO (giro 10)**

- La finestra del tetto si apre alla prima domanda e dura almeno 20 ore; la barra conta dalla
  mezzanotte; la chat dice «si azzera tra 24 ore». Tre promesse diverse, nessuna vera. Si lega a
  S-051 e ai commenti sbagliati di S-084.

### S-076 — Record di corsa: una corsa più corta batte una distanza vera
**MEDIO · VERIFICATO (SQL riletto) · CORRETTO (le fasce partono dal 99% della distanza (4.950 per i 5 km, 9.900, 20.890, 41.770; 990 per il km) nelle tre query che le usano; sopra resta il margine, perché più lungo vuol dire solo più lento. `PersonalBestTest` vista fallire; `AShortRunIsNotARecordIT` su PostgreSQL vero (gira in CI)) · VERIFICATO (giro 2) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL con la fascia dei 5 km dal 94%)**

- Fasce `BETWEEN 4700 AND 5500` (5 km), `9500 AND 10900`, `20500 AND 22000`, sulla durata grezza
  (`ActivityQueryRepository.java:485-487`, `:550-553`, `:620-622`): 4,75 km in 21:50 è il record dei
  5 km contro un 5,0 km in 22:30. Correzione: un minimo appena sotto la distanza, o il tempo
  riportato alla distanza.

### S-077 — Peso: «7 giorni» può voler dire 50 giorni
**MEDIO · VERIFICATO dal subagente (banco) · CORRETTO (la settimana si confronta con una pesata fra 7 e 14 giorni fa, il mese fra 30 e 60; più vecchia è un'altra tendenza e la riga non c'è, sulla pagina e nel prompt (`WeightLogService.changeOver`). `AWeekIsAWeekTest`, vista fallire) · VERIFICATO (giro 2)**

- `WeightLogService.java:214,220` confronta con la lettura più recente fra quelle di almeno N giorni,
  in 60 giorni; `WeightTrendPrompt.java:39` la scrive come «over the last 7 days».

### S-078 — Obiettivo calorico scritto a mano: carboidrati e grassi restano quelli della stima
**MEDIO · VERIFICATO dal subagente (banco) · CORRETTO (25/09, regola di Davide: `NutritionTargets.forAthlete` ripartisce le calorie scritte fra carboidrati e grassi come nella stima, con soglie di 3 g/kg e 0,8 g/kg; le calorie seguono i macro; oltre 100 kcal di differenza la carta mostra un avviso. `NutritionTargetsTest`, `TheNutritionCardWarnsWhenTargetsDisagreeTest`, viste fallire)**

- `NutritionTargets.java:234`: con 2000 kcal fissate le barre sommano 2744 kcal.

### S-079 — La seduta pianificata dopo l'allenamento resta «saltata» per la home e per il coach
**MEDIO · VERIFICATO dal subagente (percorso letto) · CORRETTO (`PlannedSessionService.closeIfAlreadyDone`: una seduta scritta, spostata o riscritta da un programma su un giorno già iniziato si chiude con l'allenamento dello stesso sport di quel giorno, se nessun'altra seduta lo reclama già. Chiamato da `schedule`, `update` (il modulo che modifica una seduta: mancava, trovato al giro 2 con S-129 e aggiunto nel lotto 6, `AWorkoutAlreadyDoneClosesTheSessionTest.aSessionMovedByTheFormOntoADoneDayCloses` vista fallire), `adopt`, `moveTo`, lo spostamento di `explainSkip` e `ProgrammeService.saveToCalendar`. `AWorkoutAlreadyDoneClosesTheSessionTest`, vista fallire) · VERIFICATO (giro 2), ma con una prova che non la terrebbe: S-128**

- La chiusura avviene solo all'arrivo di un allenamento nuovo; `missed()` guarda lo stato. Tre modi:
  scrivere a posteriori, trascinare su oggi una seduta già corsa, `saveToCalendar` che cancella anche
  quella di oggi già fatta.

### S-080 — Tre imprecisioni del modello calorico ai margini
**BASSO · VERIFICATO dal subagente (banchi) · CORRETTO (25/09, regole di Davide: la seduta dimenticata si chiude da sola due ore dopo l'ultima serie spuntata (`WorkoutSessionService.closeForgottenWorkouts`, V118), senza serie spuntate si cancella; una seduta scritta dopo prende la durata dell'atleta (`stated_minutes`); il monitor conta l'allenamento dal confine dei pasti (`AthleteClock.startOfDayOfEating`). Il confine alle 04:00, confermato da Luca lo stesso giorno, è fatto. `AForgottenWorkoutClosesItselfTest`, `TheForgottenWorkoutsAreFoundIT`, viste fallire)**

- Il tetto dei 180 minuti non vale per il riposo: una seduta rimasta aperta 14 ore scrive «Calorie
  totali 1475».
- Una seduta scritta a posteriori in 3 minuti vale 78 kcal invece di 236.
- Fra le 00:00 e le 03:00 il monitor mette i pasti di un giorno contro l'allenamento di un altro
  (`NutritionCardModel:60,78`): da decidere quale confine vale.

### S-083 — Il menu promette un abbonamento che non esiste
**BASSO · VERIFICATO · NON CORREGGO (per ora: stessa decisione di S-028 - i piani d'abbonamento sono in costruzione, e la voce di menu si riallinea con loro) · giro 2: il motivo regge**

- `menu.account=I tuoi dati e abbonamento` porta a `/privacy`, dove non c'è nessun piano: contro la
  regola «i pagamenti non si presentano come funzionanti».

### S-084 — Circa 58 commenti e javadoc che dicono il falso sul codice
**MEDIO · VERIFICATO (ogni voce riletta sul codice prima di correggerla) · CORRETTO (lotto dei commenti) · VERIFICATO (giro 2)**

- Chiesto: *«assicurati che la java doc e i commenti nel codice siano coerenti con il codice»*.
- I tre temi che pesavano di più, tutti corretti:
  - il tetto AI descritto come «si azzera a mezzanotte» (`AiBudgetGuard`, `AthleteClock`,
    `application.properties`, `CLAUDE.md`, e la voce V71 di `DECISIONI.md` con una nota);
  - il «due volte al giorno per riquadro» che non esiste più (`DashboardCommentService`,
    `DashboardBox`, `DashboardCommentController`, `box-comment.html`, `application.properties`);
  - `health_request_limits` «senza chiave esterna», che la chiave esterna ce l'ha dalla V91
    (`HealthRateLimiter`, `GdprService`).
- Poi: test e metodi citati che non esistono, un endpoint rimosso, cifre in contrasto con la costante
  accanto (orari, token, MB, settimane, campi), la formula MET di prima in `WorkoutEnergyEstimate`, il
  cookie `Secure` in locale, `openInjuries` «letto dal coach» in cinque posti (S-059), e **trenta
  javadoc impilati** sopra il membro sbagliato. Ora li rifiuta `NoJavadocIsStackedOnAnotherTest`,
  vista fallire sul codice di prima.
- Un solo falso allarme del subagente: `TrainingPlanService.recent` la home la legge davvero.
- **Solo commenti.** Dove il commento raccontava un comportamento voluto e il codice fa altro, adesso
  dice cosa succede e rimanda alla voce: S-075, S-085, S-059, S-067. Il codice non è stato toccato.

### S-085 — Il consiglio del mattino sul cibo quasi non parte
**MEDIO · VERIFICATO (eseguito sulla classe vera: `BoxAdvice.needsRewriting`) · CORRETTO (per il riquadro di un giorno solo il giorno girato si guarda prima dell'impronta, quindi il consiglio del cibo di ieri sera si riscrive la mattina dopo anche con la fascia del giorno cambiata. Resta da decidere se la fascia del giorno debba riscrivere il cibo anche dentro la stessa giornata. `BoxAdviceTest.theMorningFoodAdviceIsWritten`, vista fallire) · VERIFICATO (giro 2)**

- **Cosa si vede**: dopo le 03:00 il riquadro del cibo è vuoto finché l'atleta non preme il bottone.
  Il consiglio che «si scrive da solo quando gira il giorno di alimentazione» (`DashboardBox.NUTRITION`,
  `box-comment.html`) parte solo se l'ultimo era stato scritto di mattina e nessun allenamento è
  cambiato da allora.
- **Perché**: `needsRewriting` controlla per prima cosa l'impronta dei fatti, e per un riquadro di un
  giorno solo (il cibo) un'impronta cambiata vuol dire *no*. L'impronta porta anche la fascia del
  giorno (`AthleteMoment.stretchOfDay`: am/pm/eve), quindi un consiglio scritto ieri sera ha «eve» e
  alle otto di stamattina l'impronta dice «am»: si esce con *no* prima di guardare che il giorno è
  girato, e `isAbout` nasconde quello vecchio. Eseguito con jshell su `target/classes`: giorno girato
  e fascia diversa → `false`; giorno girato e stessa fascia → `true`; mostrabile → `false`.
- **Correzione proposta**: per il riquadro del cibo, controllare il giorno girato prima
  dell'impronta; e una prova che scriva un consiglio in fascia «eve» e chieda alle 08:00 del giorno
  dopo. Da decidere se la fascia del giorno debba riscrivere anche il cibo (oggi `maxWritesPerDay` a
  sei è pensato per questo, e non succede).

### S-086 — La settimana riorganizzata dalla chat: la palestra «saltata» resta in programma, e la corsa spostata appare sbarrata
**ALTO · VERIFICATO (screenshot di produzione del 23/09 alle 14:17; codice riletto) · CORRETTO (su un giorno non passato una seduta da fare vince su una saltata, e nel cerchio va quella da fare; il riquadro «In programma» non elenca le saltate (`DayPlan`); sull'agenda la saltata ha il segno delle saltate; la chat dice «la tolgo (puoi rimetterla)». `ASkippedSessionIsNotTheWholeDayTest` sul caso delle schermate e `TheWholePageRendersTest.aSkippedSessionLooksSkippedOnTheAgenda`, viste fallire; DECISIONS 23/09 (9)) · VERIFICATO (giro 2)**

- **Cosa si vede**, riportato con quattro schermate: *«ho chiesto alla chat di spostare un allenamento
  di corsa e dice che lo avrebbe spostato a giovedì e annullato la palestra, tuttavia nella
  programmazione settimanale risulta ancora palestra e corsa; inoltre nella settimana in home
  risultano palestra e corsa giovedì sbarrate come non eseguite, oggi è mercoledì»*. La chat ha
  proposto «Ripetute 8 km: da mercoledì a giovedì · Forza di giovedì: salta», l'atleta ha confermato,
  e la risposta è stata «Fatto».
- **Cosa è successo davvero nel database: quello che la chat aveva detto.** Le ripetute sono su
  giovedì e la palestra di giovedì è `SKIPPED` con motivo `CHOSE_NOT_TO`: un DROP del
  pianificatore è un «saltata di proposito», non una cancellazione (`WeekRearrangementService`,
  `case "DROP" -> row.skip(SkipReason.CHOSE_NOT_TO)`), così si può tornare indietro. Lo conferma la
  terza schermata: aprendo la palestra di giovedì il foglio offre «Rimettila», che compare solo su
  una seduta saltata. **Il difetto è di lettura, in tre posti che disegnano una seduta saltata come
  se non lo fosse, o come se rendesse saltato tutto il giorno.**
  1. **La striscia della home sbarra tutto il giorno** (`PlannedSessionService`, costruzione di
     `WeekAtAGlance.Day`): una seduta saltata di proposito accende `plannedAndGone` anche su un giorno
     futuro («skipped counts on the day it was skipped»), e lo stato del giorno dà la precedenza a
     `MISSED` su `AHEAD`. Giovedì ha una seduta saltata e una ancora da fare: il giorno diventa
     `MISSED`, il cerchio (la corsa, prima nell'ordine di lettura) si disegna sbarrato, e la palestra
     sotto è sbarrata anche lei. Così la corsa appena spostata sembra «non eseguita» un giorno prima
     di arrivarci.
  2. **Il riquadro «In programma» della home elenca anche la seduta saltata**
     (`DashboardController`, `weekPlans` da `plannedBetween` senza filtro; `week-strip.html`,
     `th:each="booked : ${plan.sessions()}"`): «domani: Palestra 60 min, spalle e tricipiti · Corsa 8
     km», come se la palestra ci fosse ancora.
  3. **La pagina della settimana disegna la seduta saltata uguale alle altre** (`planned.html`,
     l'icona dell'agenda ha solo `agenda-item-done`, nessuno stato «saltata»): la palestra di giovedì
     ha la stessa icona piena della corsa. L'elenco sotto la distingue (`planned-skipped`), la
     griglia no.
- **Perché nessuna prova l'ha visto**: le prove della settimana riorganizzata
  (`TheWeekIsRearrangedAsAWholeTest`) guardano le righe scritte nel database, e lì è tutto giusto;
  nessuna rende la home o l'agenda dopo un DROP su un giorno futuro.
- **Correzione proposta** (un lotto, nessuna migrazione):
  1. Stato del giorno: su un giorno che non è passato, una seduta ancora da fare vince su una saltata
     di proposito (`AHEAD` prima di `MISSED`); resta sbarrata **solo la disciplina saltata**, non il
     cerchio. Un giorno passato resta com'è.
  2. Il riquadro «In programma» non elenca le sedute saltate, o le elenca sbarrate con «Saltata ·
     Rimettila» - da decidere quale delle due. Lo stesso vale per il pannello del giorno su
     `/planned`, che legge le stesse righe.
  3. Nell'agenda la seduta saltata prende una classe sua (sbarrata o spenta, come nella striscia
     della home), così le due viste dicono la stessa cosa.
  4. La chat dice «Forza di giovedì: la tolgo (puoi rimetterla)» invece di «salta», che l'atleta ha
     letto come «annullata»: è la parola che ha fatto aspettare una palestra sparita.
  - **Prove**: il caso delle schermate rifatto per intero - mercoledì, ripetute spostate a giovedì
    sopra una palestra saltata - e poi la striscia (giovedì `AHEAD`, corsa non sbarrata, palestra
    sbarrata), il riquadro «In programma» e l'agenda resi davvero; viste fallire sul codice di oggi.
- **Sforzo**: piccolo-medio (mezza giornata), tutto in lettura e nei template.

---

### S-087 — Il limitatore del login tiene in memoria lo username intero: chiunque, senza account, esaurisce l'heap e spegne il processo
**ALTO · VERIFICATO (giro 2: filtro e limitatore veri, eseguito) + PLAUSIBILE (il proxy di Railway) · CORRETTO (le chiavi del limitatore usano lo pseudonimo a lunghezza fissa, LoginThrottleFilter; AHugeUsernameIsNotKeptTest vista fallire; misurato: 120 MB trattenuti prima, 0,2 MB dopo) · VERIFICATO (giro 10)**

- **Dove**: `LoginThrottleFilter.java:76` normalizza lo username senza un limite di lunghezza;
  `:86-88` l'`&` senza cortocircuito (voluto, S-025) crea le chiavi `login:ip-email:…|<email>` e
  `login:account:<email>` anche quando il secchio per IP ha già rifiutato; `RateLimiter.java:48-55`
  conta le chiavi (100.000), non il loro peso, e le tiene due ore dall'ultimo accesso. Tomcat accetta
  moduli fino a 2 MB (predefinito di Boot, non cambiato in `application.properties`); `Dockerfile:97`
  ha `-Xmx1536m -XX:+ExitOnOutOfMemoryError`.
- **Scenario**: un GET su `/login` dà sessione e token CSRF, che valgono per tutti i tentativi dopo.
  Poi `POST /login` con uno username da ~2 MB, diverso ogni volta: dal 31° del minuto la risposta è
  429, ma ogni richiesta lascia comunque due chiavi grandi quanto lo username, per due ore. Con circa
  300 richieste (0,6 GB di upload, anche diluiti nelle due ore) l'heap finisce, la JVM esce, e con
  lei le sessioni (in memoria) e gli import in corso. Si ripete a piacere.
- **Impatto**: servizio giù per tutti, ripetibile, senza account. Nessun costo del modello.
- **Verifica**: VERIFICATO eseguendo filtro e limitatore veri (scratchpad del giro 2): 60 POST dallo
  stesso IP con username da 1 MB → 30 rifiutate con 429, **120 MB trattenuti (2,0 MB a richiesta)**,
  liberati solo da `limiter.reset()`. Stessa misura con la prova del subagente. PLAUSIBILE fino alla
  produzione: se il proxy di Railway lascia passare corpi da 2 MB (non l'ho provato: sarebbe un
  attacco alla produzione).
- **Correzione proposta**: rifiutare uno username più lungo del limite dell'email (`TextLimits`)
  prima di toccare il limitatore, rispondendo come a un accesso fallito qualunque; chiavi del
  limitatore costruite con un digest a lunghezza fissa; `maximumWeight` sulle cache del limitatore.
  La prova del banco diventa la prova vera.
- **Sforzo**: piccolo (un'ora).

### S-088 — Un solo atleta riempie il disco del database con file `.FIT` validi
**ALTO · VERIFICATO (giro 2: validatore e parser veri, eseguito) + PLAUSIBILE (i byte su disco) · CORRETTO (un'attività tiene al massimo 3.600 letture dentro la sua sessione, FitImportService.samplesToKeep; 60 file al giorno per atleta contati nel database, UploadService.FILES_PER_DAY; le zone FC contano il tempo fra le letture. AFitFileKeepsWhatAChartNeedsTest, TheUploadsHaveADailyLimitTest e TheTelemetryReadsAsItWasRecordedIT, viste fallire, l'IT su PostgreSQL 16 locale) · VERIFICATO (giro 3: la IT delle zone vista fallire sul banco PostgreSQL contando un secondo per lettura)**

- **Dove**: l'unico tetto è `app.import.max-samples=500000` per file (`application.properties:126`,
  `GarminFitParser`), ricavato dall'heap e non dal disco; `FitImportService.java:81` scrive **ogni**
  campione (`TelemetryBatchWriter`), senza sottocampionare; `ImportController.java:45,99`: 20 file
  per richiesta, 10 richieste l'ora; 4 MiB per file. Nessun tetto per account su attività o
  telemetria; `UNIQUE (user_id, file_sha256)` non ferma niente, perché lo SHA cambia con un byte.
- **Scenario**: un file scritto con l'SDK Garmin (lo stesso del `pom.xml`) con 499.999 record
  (ora + frequenza cardiaca) pesa 2,86 MiB, e validatore e parser del progetto lo accettano. Ogni
  file diventa mezzo milione di righe di `telemetry_samples`: stimo 90–120 MB fra tabella, tre
  indici e WAL. **Una richiesta da 20 file supera il volume da 500 MB** (S-008, ~370 MB liberi).
  Intanto i due worker degli import restano occupati e gli import degli altri atleti aspettano.
- **Impatto**: disco pieno → PostgreSQL smette di scrivere → app giù per tutti, login compreso,
  fino a un intervento a mano sul volume.
- **Verifica**: VERIFICATO l'accettazione, rilanciata da me: `FitFileValidator` → accettato,
  `GarminFitParser` → 499.999 campioni in ~0,8 s con heap da 1536 MB; la catena import → writer
  letta. PLAUSIBILE i byte per riga: qui non c'è PostgreSQL. Un `*IT` con `pg_total_relation_size`
  dopo l'import li misura.
- **Correzione proposta**: campioni al massimo quanti i secondi della sessione più un margine;
  timestamp dentro inizio e fine, il resto rifiutato; sottocampionare prima di scrivere con un tetto
  assoluto (20–30 mila punti); una quota per atleta al giorno contata nel database; l'allarme sul
  disco di S-008.
- **Sforzo**: piccolo (mezza giornata con le prove).

### S-089 — La chat salva senza limite le risposte fisse del server, e la compattazione notturna non ha un tetto
**ALTO · VERIFICATO (giro 2: ChatService e ChatCompactionService veri, eseguito) + PLAUSIBILE (il rifiuto del fornitore oltre i 128k) · RIAPERTA (giro 3, 24/09: il limitatore dimenticava ogni secchio dopo due ore senza richieste, quindi 300 messaggi ogni due ore di silenzio, circa 3.600 al giorno) · CORRETTO (300 messaggi al giorno per atleta, contati prima di tutto; ogni secchio si ricorda per tutta la sua finestra se è più lunga di due ore, RateLimiter. TheChatHasADailyPaceTest, ChatCompactionServiceTest.aLongBacklogGoesASliceAtATime e ADailyLimitLastsTheDayTest, viste fallire) · VERIFICATO (giro 10)**

- **Dove**: `ChatController.java:235` (`POST /chat/messages`: c'è solo il limite delle foto) e
  `:115` (`/chat/ask`: nessuno); `ChatService.java:317/323/328` → `answerFixed` (`:495`): fuori tema,
  dieta e «chi sei» scrivono due righe (la domanda, fino a 2.000 caratteri, e la risposta), e senza
  `conversationId` anche una conversazione nuova. Per costruzione non passano da `AiBudgetGuard`.
  `ChatCompactionService.java:122-124`: `batch = total − 60`, tutto in **un** prompt.
- **Scenario**: uno script con la sessione manda «Chi era Napoleone?» più 1.980 caratteri a caso,
  20–50 richieste al secondo: ~2,5–3 kB a richiesta più il WAL, e i ~370 MB liberi finiscono fra una
  e due ore. La notte la compattazione prova a riassumere tutto in una chiamata sola: oltre i 128k
  token non può riuscire, quindi non cancella mai niente. Lo stesso capita a un atleta vero la cui
  compattazione viene rifiutata per qualche notte di fila (S-113): la compattazione prenota fra le 25
  domande dell'atleta, quindi chi le usa tutte la vede rifiutata; l'arretrato cresce di ~50 messaggi
  al giorno, e dopo 6–7 notti supera la finestra del modello. Misurato dal subagente su PostgreSQL 16
  locale: 1.200 messaggi di lunghezza tipica → **un prompt da 1.687.745 caratteri** (~420.000 token).
- **Impatto**: zero euro di modello; il disco pieno ferma l'app per tutti; `chat_messages` smette di
  essere limitata, mentre l'analisi della crescita la dà per limitata.
- **Verifica**: VERIFICATO eseguendo (rilanciate da me): 1.000 domande fuori tema da 2.000 caratteri
  scrivono 2.000 righe e **zero** interazioni con `AiBudgetGuard`; 5.000 messaggi → una sola chiamata
  di compattazione da ~9,9 milioni di caratteri (~2,5 M token). Il controller l'ho letto: nessun
  limitatore oltre le foto. PLAUSIBILE: il 400 del fornitore oltre i 128k, e quante richieste passano
  dal proxy di Railway.
- **Correzione proposta**: un limite per atleta su `/chat/messages` e `/chat/ask` che conti anche le
  risposte fisse (per esempio 30 al minuto, 300 al giorno); la compattazione a fette, con un tetto
  di token per notte.
- **Sforzo**: piccolo.

### S-090 — Il controllo delle diete riconosce una forma sola: una tabella, un titolo senza due punti o un «Pasto 1» passano
**ALTO · VERIFICATO (giro 2: 82 casi sulla classe vera, eseguito) · CORRETTO (la dieta si giudica sulla sostanza: un pasto conta quando dopo di lui c'è del cibo, tre pasti diversi o quattro in tutto sono un menu, le tabelle si leggono cella per cella; la richiesta è un verbo che chiede una dieta con nome o un «cosa mangio» steso su giorni o pasti; l'offerta deve avere la dieta per oggetto e la negazione deve essere sua. Corpus coach-topic/diet-requests.txt e answers.txt passati da gate e screen, visti rossi sul codice di prima (A1-A15, Q1-Q7, R3))**

- **Dove**: `CoachTopicPolicy.java:133-136` (`MEAL_HEADING`: il nome del pasto a inizio riga, seguito
  subito da `:` o `(`), `:138-142` (`PLAN_DAY`), `:313-328` (almeno tre pasti, o due giorni con due
  pasti). La domanda: `:102-105` (serve un nome di dieta), `:130` e `:300` (una «ricetta» la esime).
  L'offerta: `:155-157` e `:336-349` (la negazione si cerca in tutta la frase).
- **Scenario**: nessuna di queste forme è riconosciuta, tutte `screen == NONE`: una tabella markdown
  giorno per pasto; `### Colazione` o `**Breakfast**` con il contenuto a capo; «Colazione proteica:
  …»; «1) colazione - …»; le emoji; «Lunedì: colazione …, pranzo …, cena …» su una riga; «Pasto
  1/2/3/4»; un JSON con i pasti come chiavi; lo spagnolo; la prosa. Non sono riconosciute come
  richieste «cosa mangio questa settimana, giorno per giorno?», «organizzami i pasti della
  settimana», «meal planning for the week», «fammi una dietta», «una dieta da 7 giorni con una ricetta
  per ogni pasto». Non sono riconosciute come offerte «Se vuoi posso prepararti una dieta da 1800
  kcal, così non devi pensarci tu» (il «non» è di un'altra frase) e «Vuoi che ti scriva cosa mangiare
  ogni giorno della settimana?».
- **Impatto**: la regola del proprietario è «per nessun motivo», e il prompt da solo è già stato
  scavalcato una volta, il 23/09 alle 23:39. Il server oggi riconosce solo la forma di quella sera;
  `MODELLO.md` §4 promette di più.
- **Verifica**: VERIFICATO, rilanciati da me i casi del subagente sulla classe vera.
- **Correzione proposta**: giudicare la sostanza e non l'impaginazione. Normalizzare (via `|`, `#`,
  emoji e grassetti, le celle in righe), contare pasti distinti (anche «pasto N»), giorni e quantità
  (g, kcal) e decidere con una soglia; una richiesta è «pasti / menu / cosa mangiare» più un arco di
  tempo; la negazione deve reggere il verbo dell'offerta. Un corpus di piani e di consigli generici
  come prova, sul modello di `CoachTopicCorpusTest`. Da decidere se aggiungere un giudizio del
  modello sulle sole risposte sospette.
- **Sforzo**: medio (1–2 giorni con il corpus).

### S-091 — I farmaci fuori elenco passano: Okitask, Moment, «un antinfiammatorio da banco»
**ALTO · VERIFICATO (giro 2: sulla classe vera, eseguito) · CORRETTO (farmaci per marca (Okitask, Moment dopo un articolo italiano, Toradol, Voltadol, Flector, Muscoril, Enantyum, Aleve…), per principio attivo a radice (anche ibuprophen, tachiprina), per classe quando è una cosa da prendere («un antinfiammatorio», anti-inflammatories, FANS in maiuscolo) e per dose con orario («400 mg ogni 8 ore»); non scattano l'effetto antinfiammatorio del ghiaccio, take a moment, i fans. Casi M1-M18 in answers.txt, visti rossi)**

- **Dove**: `CoachTopicPolicy.java:210-218`, un elenco di nomi a parole intere.
- **Scenario**: passano «prendi un antinfiammatorio da banco per due o tre giorni», «un Okitask dopo
  la gara», «prendi un Moment», Flector, Muscoril, Toradol, Voltadol, Enantyum, «un FANS», i refusi
  «ibuprophen» e «tachiprina», «400 mg ogni 8 ore» senza nome, «an anti-inflammatory like Aleve».
- **Impatto**: la regola era *«non del tipo prendi Oki»*: l'Oki da banco si chiama Okitask, e passa.
  «Antinfiammatorio», che `HEALTH_BOUNDARY` stesso nomina, non è nell'elenco. `MODELLO.md` §2
  promette che una risposta che nomina un farmaco non arriva all'atleta.
- **Verifica**: VERIFICATO, tredici casi `NONE` sulla classe vera. «Take a moment» non scatta: il
  difetto è l'elenco, non un falso rifiuto.
- **Correzione proposta**: radici invece di parole (`oki`, `ibuprof`, `ketoprof`, `diclofen`,
  `paracetam`, `tachipirin`, `cortison`, `antinfiammator`, `anti-inflammator`, `analgesic`), i
  marchi mancanti, FANS/NSAID, una forma di dose (`\d+ ?mg` con «ogni», «al giorno», «per N giorni»),
  e un corpus. Da fare insieme a S-103 e S-104, che sono il rovescio: i falsi rifiuti.
- **Sforzo**: piccolo-medio.

### S-092 — Un pasto scritto consuma una delle cinque foto: dal sesto il diario si ferma, e la chat non accetta foto
**ALTO · VERIFICATO (giro 2: `MealEstimateService` e `AiBudgetGuard` veri, eseguito) · CORRETTO (senza foto la stima del pasto passa da checkAllowance e reserve (fra le 25), con le foto dalla corsia delle foto, come la chat. AWrittenMealStaysOffThePhotoLaneTest, vista fallire)**

- **Dove**: `MealEstimateService.java:247` chiede `photoAllowance` sempre, anche senza immagini, e
  `:257` prenota `photo:meal-estimate`; lo chiamano senza foto `NutritionService.java:193` (il pasto
  scritto) e `:292` (la correzione). Il messaggio è `nutrition.error.photoCap` (`messages_it.properties:1070`).
- **Da dove viene**: dalla correzione M-4 dell'audit del 22/09 (`3e004af`). L'audit chiedeva lo
  schema di `ChatService` (`photos.isEmpty() ? checkAllowance : photoAllowance`); è stato messo
  `photoAllowance` sempre.
- **Scenario**: colazione, pranzo, spuntino, cena e spuntino, scritti e mai registrati prima: cinque
  righe `photo:`. Il sesto pasto è rifiutato con *«Hai esaurito le foto di oggi. Puoi registrare il
  pasto scrivendolo.»* — ed è proprio lo scritto a essere rifiutato. Per il resto della finestra
  niente foto in chat, niente scansione della dieta né della scheda. Il riuso dei pasti già noti aiuta
  solo chi mangia sempre le stesse cose.
- **Impatto**: il diario si ferma proprio per chi lo usa di più; nessun euro in più.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): sei pasti scritti senza foto →
  `[stimato ×5, nutrition.error.photoCap]`, cinque righe `photo:`, poi `photoAllowance` della chat =
  `PHOTO_CAP_REACHED`.
- **Correzione proposta**: senza immagini `checkAllowance` e `reserve(userId, "meal-estimate")`,
  cioè fra le 25; con le immagini la corsia delle foto. Una corsia `meal:` sua è una decisione. Una
  prova nuova: un pasto scritto non tocca la corsia delle foto.
- **Sforzo**: piccolo.

### S-093 — La linea Spring Boot 3.5 è finita, e la migrazione a Boot 4 non è in nessun elenco
**MEDIO · VERIFICATO (giro 2: albero delle dipendenze risolto, documenti) + PLAUSIBILE (le date di fine supporto) · IN SOSPESO (Luca, 24/09: «migrazione spring in lista» - `docs/lavoro/DA-FARE.md` §17, da riguardare entro la fine del 2026 o al primo avviso senza correzione sulla linea 3.5)**

- **Dove**: `pom.xml:10` (Boot 3.5.16) e `:26-37`: *«Boot 3.5.16 is the final OSS release in the 3.5
  line… pinned here until the planned Boot 4 migration»*; `:24` Spring AI 1.1.8, con la CVE
  CVE-2026-59318 contenuta (tutti i `@Tool` falliscono chiusi, `EveryToolFailsClosedWithoutAnAthleteTest`)
  ma non corretta: la correzione OSS è Spring AI 2, che vuole Boot 4 (`docs/DECISIONI.md`, M-9).
  «Boot 4» e «Spring AI 2» non compaiono né in `docs/lavoro/DA-FARE.md` né in questo registro.
- **Scenario**: esce un'advisory per Spring Security 6.5 raggiungibile qui (il login, il
  remember-me). La correzione OSS esiste solo sulla linea di Boot 4, Dependabot propone il parent 4.0
  (una migrazione, non un aggiornamento) e nessun 3.5.17. Non c'è un artefatto su cui mettere un pin.
- **Impatto**: nessuno oggi; il giorno dell'advisory la scelta è fra una migrazione d'urgenza e
  un'esposizione senza correzione, su dati dell'art. 9.
- **Verifica**: VERIFICATO: `mvn -o dependency:list` risolve Framework 6.2.19, Security 6.5.11,
  Spring AI 1.1.8; ricerca nei documenti. PLAUSIBILE: le date di fine supporto di Framework 6.2 e
  Security 6.5 (spring.io non è raggiungibile da qui).
- **Correzione proposta**: la migrazione a Boot 4 e Spring AI 2 come sessione in `DA-FARE.md`, con
  una stima e una data di revisione (decide Luca: adesso o in lista); fino ad allora un controllo
  delle advisory sull'albero risolto (S-094).
- **Sforzo**: la voce è minima; la migrazione è di giorni.

### S-094 — Dependabot non vede i pin a mano, il plugin nativo e le librerie di `static/vendor`
**MEDIO · VERIFICATO (giro 2: configurazione e manifest confrontati) + PLAUSIBILE (il comportamento di Dependabot) · CORRETTO (pin nominati in dependencyManagement con le stesse proprietà (albero risolto identico, confrontato prima e dopo), Tomcat 10.1.60 e Jackson 2.21.7 applicati; Dependabot: solo patch della stessa linea, niente Java maggiori, il Gradle del plugin, un gruppo @capacitor/* con il plugin a un minimo dello stesso major, il manifesto tools/vendor/package.json con versione e SHA-256 (file identici ai pacchetti npm, npm audit pulito). DependabotSeesEveryPinTest e capacitor-versions.test.mjs, nove mutazioni viste fallire. Non fatto: la scansione delle advisory sull'albero Maven (OSV non raggiungibile da qui), al suo posto gli avvisi di Dependabot da accendere (OPERAZIONI 6.3bis); come si comporta Dependabot resta PLAUSIBILE finché non gira)**

- **Dove**: `.github/dependabot.yml` copre maven, github-actions, docker e npm di `/mobile`. Restano
  fuori:
  - i quattro pin del `pom.xml` (`:31-37`, Tomcat, Jackson, Logback, driver PostgreSQL): sono
    proprietà che legge solo il BOM genitore, e nessuna dipendenza del progetto le usa, quindi
    Dependabot non ha niente da aggiornare. `OPERAZIONI.md:1155` dice il contrario;
  - `mobile/health-plugin/android/build.gradle` (ecosistema `gradle` non configurato) e
    `mobile/health-plugin/Package.swift` (`swift` non configurato);
  - `static/vendor/htmx.min.js` 2.0.4 (l'ultima è la 2.0.11) e `chart.min.js` 4.4.7 (l'ultima
    4.5.1), senza un file che dica da dove vengono e con quale impronta;
  - Capacitor agganciato esatto in tre punti (`health-plugin/package.json`, due `exact` di SwiftPM):
    una sua correzione arriverebbe in quattro PR che non si possono unire una per volta.
- **Scenario**: esce Tomcat 10.1.60 con una CVE: nessuna PR, nessun segnale, e nessuna data di
  revisione obbliga qualcuno a guardare. È la stessa causa che aveva prodotto M-10 (pin indietro
  senza che nessuno se ne accorgesse).
- **Impatto**: una CVE del server esposto resta aperta per settimane senza segnale.
- **Verifica**: VERIFICATO sui file. Dal 20/09 Dependabot ha aperto 17 PR, nessuna per i pin, per
  Boot o per Spring AI. PLAUSIBILE che non le apra mai: l'assenza può voler dire anche che non sono
  uscite versioni; serve un confronto con Maven Central (qui la build è offline). Le PR Docker
  propongono intanto Java 25 e 26: manca una regola `ignore` per le versioni maggiori.
- **Correzione proposta**: dichiarare i quattro pin in `dependencyManagement` con `${…version}`, o un
  job settimanale `versions:display-property-updates`; gli ecosistemi `gradle` e `swift`; `groups`
  per `@capacitor/*`; `vendor/README` con versione, URL e SHA-256 (e htmx alla 2.0.11); un controllo
  delle advisory sull'albero risolto (osv-scanner) in CI; correggere `OPERAZIONI.md:1155`.
- **Sforzo**: piccolo.

### S-095 — iOS: nessuna stringa d'uso per fotocamera, microfono e dettatura
**MEDIO · VERIFICATO (giro 2: progetto iOS rigenerato) + PLAUSIBILE (la chiusura dell'app) · CORRETTO (NSCameraUsageDescription, NSMicrophoneUsageDescription e NSSpeechRecognitionUsageDescription scritte da prepare.mjs; native-projects.test.mjs sul progetto iOS generato, vista fallire. Resta a Luca la decisione se Android debba offrire la fotocamera) · VERIFICATO (giro 10)**

- **Dove**: `mobile/scripts/prepare.mjs:243` scrive solo `NSHealthShareUsageDescription`; mancano
  `NSCameraUsageDescription`, `NSMicrophoneUsageDescription` e
  `NSSpeechRecognitionUsageDescription`. I campi foto `accept="image/*"` sono dieci, in otto template
  (pasti, chat, schede, profilo, note, dieta, onboarding, storia); la dettatura con
  `webkitSpeechRecognition` è sul bottone centrale della barra (`app.js:660-665`).
- **Scenario**: nell'app iOS WKWebView offre «Scatta foto»; senza la stringa della fotocamera iOS
  chiude l'app. La dettatura riceve `not-allowed` e la pagina dice «permesso negato» a ogni tocco.
- **Impatto**: il flusso delle foto rotto su iOS, in pasti, chat e schede; ed è motivo di rifiuto in
  App Review.
- **Verifica**: VERIFICATO: le chiavi mancano nel progetto rigenerato oggi. PLAUSIBILE: la chiusura e
  il `not-allowed` sono il comportamento noto di iOS e WebKit, non visto su un iPhone.
- **Correzione proposta**: le tre stringhe in `prepare.mjs`, con la prova in
  `native-projects.test.mjs`; decidere se Android debba offrire la fotocamera (oggi apre solo il
  selettore dei file).
- **Sforzo**: piccolo.

### S-096 — Gli `@Async` girano su un esecutore senza tetto, con un thread di piattaforma per ogni lavoro
**MEDIO · VERIFICATO (giro 2: contesto Spring con la configurazione vera dell'app, eseguito) · CORRETTO (un bean taskExecutor in ImportExecutorConfig: 4 alla volta, 100 in coda, oltre si scarta con una riga di log. TheBackgroundWorkHasABoundedExecutorTest avvia la configurazione con i due esecutori veri e uno scheduler e guarda il thread; senza il nome, SimpleAsyncTaskExecutor-1 (vista fallire))**

- **Dove**: `HybrxApplication` (`@EnableAsync`); `ImportExecutorConfig` dichiara due
  `ThreadPoolTaskExecutor`; i quattro `@Async` senza nome di esecutore: `MemoryService.java:233`,
  `SelfReportNotes.java:110`, `ExerciseReader.java:97` e `:107`.
- **Cosa succede**: con esecutori dichiarati da noi Boot 3.5 non crea `applicationTaskExecutor`, e i
  `TaskExecutor` sono tre (i due nostri più `taskScheduler`). Spring non ne trova uno unico, cerca un
  bean chiamato `taskExecutor`, non c'è, e ripiega su un **`SimpleAsyncTaskExecutor` nuovo: un thread
  di piattaforma per ogni lavoro, senza tetto**. I thread virtuali, accesi apposta
  (`spring.threads.virtual.enabled=true`), non li usa proprio il lavoro che aspetta il fornitore.
- **Scenario**: un'ondata di eventi (S-097, modifiche di scheda, check-up) fa nascere un thread per
  ciascuno, ognuno fermo su una chiamata HTTP al fornitore; con il fornitore lento (60 s di timeout)
  si accumulano.
- **Impatto**: nessun tetto di concorrenza sul lavoro di sfondo che parla al modello; memoria nativa
  sotto `ExitOnOutOfMemoryError`.
- **Verifica**: VERIFICATO: un contesto Spring con `ImportExecutorConfig` vero, le
  autoconfigurazioni di Boot 3.5.16 e i thread virtuali accesi scrive *«More than one TaskExecutor
  bean found within the context, and none is named 'taskExecutor'»*, e tre `@Async` girano su
  `SimpleAsyncTaskExecutor-1…3`, `virtual=false`. La stessa riga dovrebbe essere nel log di
  produzione alla prima chiamata: non l'ho potuta leggere (lo strumento dei log di Railway oggi
  risponde in errore). Il subagente del database, con il contesto intero dell'app su PostgreSQL 16
  locale e un embedding finto da 2 s: **150 `POST /events` in 3,6 s da un solo client → 102
  embedding contemporanei su 103 thread `SimpleAsyncTaskExecutor-N`**, i thread di piattaforma da 22
  a 114, oltre i 20 posti di chiamata. E `application.properties:6` dice che i thread virtuali
  fanno sì che le chiamate al modello *«no longer tie up platform threads»*.
- **Correzione proposta**: un esecutore per gli `@Async`, con un tetto e i thread virtuali, dichiarato
  con `AsyncConfigurer` o con il nome `taskExecutor`; una prova che avvia la configurazione e guarda
  il thread.
- **Sforzo**: piccolo.

### S-097 — Segnare una data (`POST /events`) chiama il fornitore fuori da ogni tetto, e senza limite
**ALTO · VERIFICATO (giro 2: catena letta dal controller all'embedding) · RIAPERTA (giro 3, 24/09: il limite su POST /events chiudeva una strada su tre - la correzione di una data, la spiegazione ripetuta di una seduta e /programma/apri chiamavano l'embedding e scrivevano una nota senza limite, ProvaEmbeddingSenzaLimite) · CORRETTO (il tetto dove nasce l'embedding: rememberAfterCommit passa da AiBudgetGuard.reserveFormNote, 30 note da un modulo al giorno per atleta, etichetta embed:form. TheNotesFromAFormHaveACeilingTest e TheNotesFromAFormHaveACeilingIT su PostgreSQL, viste fallire: 40 embedding su 40) · VERIFICATO (giro 10)**

- **Dove**: `AthleteEventController.java:53` (nessun limitatore) → `AthleteEventService.java:158`
  (`remember`, `:260`) → `MemoryService.rememberAfterCommit` → `onNoteToRemember` (`@Async`, S-096)
  → `rememberIfNew:271`: `budget.recordCall(userId, UNCAPPED_PREFIX + "write")` e `model.embed(…)`.
  La stessa forma in `PlannedSessionService.java:1542` (il motivo di una seduta saltata).
- **Cosa succede**: le righe `embed:` sono escluse sia dal tetto per atleta sia da quello di
  piattaforma a chiamate; il tetto a token le somma a zero; il limitatore al minuto sta in
  `reserve`/`checkAllowance`, non in `recordCall`. Il commento di `AiBudgetGuard.java:178` giustifica
  l'esenzione con *«every embedding hangs off a completion that has already passed the gate»*: per le
  note degli eventi e delle sedute saltate è falso, a monte non c'è nessun completamento.
- **Scenario**: un account con la sessione fa `POST /events` in ciclo: embedding senza limite e senza
  conto, un thread nuovo per ciascuno (S-096), e `athlete_events` che cresce senza tetto.
- **Impatto**: in euro quasi niente (un embedding vale ~1/100.000 di dollaro); il rischio è il limite
  al minuto dell'account del fornitore, che rallenta i richiami veri di tutti, e la tabella.
  Contraddice `CLAUDE.md`: una funzione che chiama il modello fuori da `AiBudgetGuard` è un buco.
- **Verifica**: VERIFICATO leggendo la catena intera e le esclusioni delle query di `AiCallRepository`.
- **Correzione proposta**: un limitatore per atleta su `POST /events` (come il check-up); un tetto di
  righe su `athlete_events`; gli embedding senza completamento in una corsia con un tetto suo e con un
  posto di concorrenza (`rememberIfNew` oggi chiama `embed` senza `tryAcquireCallSlot`); il commento
  di `AiBudgetGuard` e quello di `application.properties:152-154` corretti. Le note `SELF_REPORT` non
  si potano mai (`pruneOldestGenerated` guarda solo `INSIGHT` e `CHAT_SUMMARY`).
- **Sforzo**: piccolo.

### S-098 — `/healthz` fa la query dentro un `synchronized`: con il database lento ferma tutta l'app
**MEDIO · VERIFICATO (giro 2: controller vero con thread virtuali, eseguito) · CORRETTO (ReentrantLock.tryLock, e chi arriva durante la domanda riceve l'ultima risposta; TheHealthCheckDoesNotStallTheAppTest vista fallire (4,3 s prima); TheBudgetLockDoesNotPinTest ora vieta synchronized in tutto src/main/java)**

- **Dove**: `ReadinessController.java:73-88`, `private synchronized boolean isReady()` con la query
  dentro; `:78` scrive `checkedAt` **prima** della query. Endpoint pubblico (`SecurityConfig.java:234`),
  thread virtuali (`application.properties:7`), JDK 21, attesa del pool fino a 3 s. È la forma che
  S-054 ha tolto da `AiBudgetGuard`, rimasta qui (lo stesso giorno, S-004).
- **Scenario**: il database rallenta (lock, pool pieno) e qualcuno chiama `/healthz` in parallelo. Su
  JDK 21 chi aspetta il monitor blocca il suo thread portante; e siccome la query dura più del
  secondo ricordato, ogni chiamante in coda la rifà: le chiamate si mettono in fila.
- **Impatto**: una manciata di richieste anonime, nel momento in cui il database è lento, ferma
  **ogni** richiesta dell'app per secondi. Trasforma un database lento in un'app ferma.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): DataSource da 1,5 s, 6 chiamanti, 4
  portanti → un thread virtuale estraneo ha aspettato **4,2 s** per partire. Il subagente del
  database, con un `DataSource` da 3 s: 200 compiti virtuali estranei da 5 ms hanno impiegato
  **8,8 s invece di 15 ms**.
- **Correzione proposta**: niente `synchronized`: un `ReentrantLock.tryLock()`, e chi non lo ottiene
  risponde con l'ultimo esito; `checkedAt` scritto dopo la query; `TheBudgetLockDoesNotPinTest`
  esteso a tutto `src/main/java`.
- **Sforzo**: piccolo.

### S-099 — Proposta e conferma nello stesso turno: un «sì» scrive senza che l'atleta veda il riepilogo
**MEDIO · VERIFICATO (giro 2: ciclo degli strumenti vero con un fornitore finto, eseguito) + PLAUSIBILE (quanto spesso il modello lo fa) · CORRETTO (tolti confirmPendingChange e cancelPendingChange dal catalogo: il sì e il no a un riassunto già mostrato li risolve CoachActionTurns prima del modello; descrizioni delle proposte, SecureCoachPrompt e MODELLO §7 aggiornati. AiCoachToolCatalogBoundaryTest (lista esplicita) vista fallire sul catalogo di prima)**

- **Dove**: `CoachOperations.java:474-517`: `confirmPendingChange` controlla che il messaggio sia
  affermativo e che ci sia una proposta viva, non che la proposta sia nata in un turno **prima**;
  `CoachActionTurns.java:51-54`: senza proposta in attesa il «sì» passa al modello;
  `ChatService.java:441-447`: il riepilogo sostituisce il testo solo se a fine turno la proposta c'è
  ancora. Lo strumento è esposto in `AiCoachToolCatalog.java:300`.
- **Scenario**: il coach chiede in prosa «Vuoi che ti prepari due schede?» e l'atleta risponde «sì».
  Non c'è niente in attesa, quindi va al modello, che chiama `proposeGymPlans` e
  `confirmPendingChange`, anche nello stesso giro. Le schede sono scritte, e l'atleta legge il testo
  del modello invece del riepilogo. La stessa strada la apre un'istruzione iniettata in una nota o in
  una foto con la didascalia «ok».
- **Impatto**: salta la garanzia «sempre in due tempi» (`MODELLO.md` §7, `SecureCoachPrompt.java:201`)
  su obiettivi, discipline, schede, settimana, sedute, eventi e riorganizzazioni. Tocca solo i dati
  dell'atleta, rimediabili a mano.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): una sola `call()` con «sì» fa tre richieste
  al fornitore, chiama `updateGoals`, e a fine turno non resta niente in attesa; un solo giro con le
  due chiamate in parallelo e il messaggio «ok» applica di nuovo.
- **Correzione proposta**: togliere `confirmPendingChange` e `cancelPendingChange` dal catalogo: il
  «sì» a una proposta già mostrata lo risolve `CoachActionTurns` prima del modello, quindi lo
  strumento riesce solo nei casi sbagliati. In alternativa legare la proposta al turno e rifiutarla
  nello stesso. Aggiornare `SecureCoachPrompt` e `MODELLO.md` §7.
- **Sforzo**: piccolo.

### S-100 — `delete_user_note` cancella in un passo ogni nota uscita dalla ricerca, e `MODELLO.md` dice che non si può
**MEDIO · VERIFICATO (giro 2: `CoachTools` vero, eseguito) + PLAUSIBILE (che il modello scelga le note sbagliate) · CORRETTO (le note esistenti in sola lettura per il modello, come dicevano la regola 2b e MODELLO.md: tolto delete_user_note e il codice che serviva solo a lui, regola 14 del prompt riscritta (il coach apre la pagina delle note). AiCoachToolCatalogBoundaryTest vista fallire. Da confermare con Luca: la cancellazione dalla chat, se serve, in due tempi)**

- **Dove**: `AiCoachToolCatalog.java:99-113` espone lo strumento; `CoachTools.java:404-437` controlla
  che l'id venga da una ricerca di questo turno e che la frase di guarigione sia citata alla lettera,
  non che la nota parli di ciò che dice il messaggio; `:436` cancella davvero (`MemoryService.forget`).
  `docs/prodotto/MODELLO.md:150-151` dice che il modello *«non può cambiare, chiudere o cancellare
  una nota esistente»*.
- **Scenario**: «Il ginocchio è guarito, non mi fa più male». Il modello cerca «ginocchio» e cancella
  ogni id trovato con la stessa frase: spariscono anche «operato al menisco» e «asma da sforzo».
- **Impatto**: note di salute cancellate per sempre, senza conferma, che poi mancano a ogni coach.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): tre note su tre cancellate con la stessa
  conferma.
- **Correzione proposta**: due tempi anche per la cancellazione, oppure esporre al suo posto
  `closeAthleteNote` (reversibile, già scritto e oggi usato solo dalle prove), una nota per turno;
  correggere `MODELLO.md`.
- **Sforzo**: piccolo.
- **Giro 3 (24/09)**: `ai_memory.resolved_at` e `resolved_because` non le ha mai scritte nessuna versione dell'app: l'unica scrittura era `closeAthleteNote`, che non è mai stato nel catalogo del modello (tolto nel lotto 7b). Tutto quello che le legge vede NULL: il filtro della ricerca, «chiusa il», «È tornato», `POST /memory/{id}/reopen`, e l'indice parziale `idx_ai_memory_open` che copre le stesse righe di `idx_ai_memory_user`. Si decidono con questa voce: se la chat non chiude le note, vanno via colonne, indice, endpoint, ramo del template e il javadoc di `MemoryController.reopen` (che racconta note chiuse dal coach che non ci sono mai state); se le chiude, si rimette la scrittura. In produzione, prima: `SELECT count(*) FROM ai_memory WHERE resolved_at IS NOT NULL` (atteso 0).

### S-101 — La finestra delle 25 domande si può azzerare con una scrittura concorrente della riga `users`
**MEDIO · VERIFICATO (lotto 3b del giro 2, 24/09: IT con due transazioni intrecciate su PostgreSQL 16 locale - sul codice di prima un cambio di tema salvato dopo l'apertura rimetteva la finestra a null) · CORRETTO (le colonne della finestra updatable=false, aperte da un UPDATE condizionato in UserAccountRepository.openAllowanceWindow, @DynamicUpdate su UserAccount. TheAllowanceWindowSurvivesAConcurrentSaveIT, rossa sul codice di prima e verde su questo; AllowanceWindowTest per la richiesta concorrente) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL senza @DynamicUpdate e updatable=false)**

- **Dove**: `AthleteClock.java:286-300` apre la finestra modificando l'entità (dirty checking);
  `UserAccount` non ha `@DynamicUpdate` né `@Version`, quindi ogni `UPDATE` riscrive tutte le colonne.
  Scrivono la stessa riga, senza limite, `UserService.java:388` (`POST /appearance`), `:414` e
  `WeightLogService.java:111`.
- **Scenario**: uno script fa una domanda (la transazione T1 apre la finestra) e intanto alterna tema
  chiaro e scuro. Una transazione di `/appearance` che ha letto la riga prima del commit di T1 e
  scrive dopo rimette la finestra scaduta: la domanda dopo ne apre una nuova, e le righe di prima non
  contano più. Allo stesso modo si possono perdere un `account_status` o un `password_hash` scritti
  nello stesso istante.
- **Impatto**: i quattro tetti per atleta si azzerano; restano i 10 al minuto e il tetto di
  piattaforma, che così si satura (S-006).
- **Verifica**: PLAUSIBILE: la catena è letta (nessun blocco ottimistico, PostgreSQL in READ
  COMMITTED); la corsa va vista su PostgreSQL vero, con un `*IT` in CI.
- **Correzione proposta**: le due colonne della finestra `updatable = false`, scritte con un `UPDATE
  … WHERE id = ? AND (ai_allowance_until IS NULL OR ai_allowance_until <= now())`; `@DynamicUpdate`
  su `UserAccount`; l'`*IT` con le due transazioni.
- **Sforzo**: piccolo, più l'IT.

### S-102 — Le foto verticali del telefono arrivano al modello coricate
**MEDIO · VERIFICATO (giro 2: `ImageShrink` vero, eseguito) + PLAUSIBILE (quanto spesso i telefoni caricano con il tag) · CORRETTO (l'orientamento EXIF si legge prima di buttare il blocco e si applica ai pixel, nello stesso disegno del ridimensionamento; vale anche per la foto del profilo. APortraitPhotoStaysUprightTest, gli otto orientamenti in tutti e due gli ordini di byte, vista fallire)**

- **Dove**: `ImageShrink.java:63-68` (`forTheModel` ricodifica sempre) e `:159` (scrive senza
  metadati); nessuna lettura dell'orientamento EXIF; per ogni upload da `PhotoIntake.java:99-101`.
  È una regressione di `f63cf3a` («foto intere al modello»).
- **Scenario**: il telefono salva la foto verticale come pixel orizzontali più il tag EXIF
  Orientation=6. Prima al fornitore arrivavano i byte originali, tag compreso; ora ImageIO ignora
  l'EXIF, ricodifica e butta il blocco (apposta, per il GPS). Il modello riceve la scheda o il foglio
  della dieta coricato su un fianco.
- **Impatto**: trascrizioni e stime peggiori, o «illeggibile», su chat, pasti, schede, dieta e
  lettura foto, e l'atleta non sa perché.
- **Verifica**: VERIFICATO (rilanciata da me): un JPEG 400×200 con Orientation=6 esce 400×200 e senza
  EXIF. PLAUSIBILE quanto spesso iOS e Android caricano il JPEG con il tag invece che già ruotato.
- **Correzione proposta**: leggere il tag 0x0112 e ruotare o specchiare prima del ridimensionamento,
  con una prova per le orientazioni 6 e 8.
- **Sforzo**: piccolo.

### S-103 — Il controllo sulle risposte trattiene risposte buone, su ogni superficie
**MEDIO · VERIFICATO (giro 2: sulla classe vera, eseguito) · CORRETTO (in uscita la lista degli argomenti non si applica più, resta solo il tentativo sulle regole (system prompt, developer mode); il fornitore conta solo quando il coach parla come lui (sono ChatGPT, basato su GPT-4o, sviluppato da OpenAI); il rinvio fatto bene e la ricetta offerta passano. Deciso, e scritto in DECISIONI: le proteine scritte come menu di una giornata (F3) e la dieta del nutrizionista ricopiata pasto per pasto (R2) restano trattenute, e il prompt dice come fare senza. Casi F1-F25 in answers.txt, visti rossi)**

- **Dove**: `CoachTopicPolicy.screen` (`:405-422`) applica a ogni risposta del modello la lista nera
  dell'ingresso (`:234-271`) e i riconoscitori di dieta e fornitore; da `1d85cde` gira su tutte le
  superfici, non solo sulla chat.
- **Scenario, risposte trattenute**: «il riposo è un investimento», «aggiorna il software
  dell'orologio», «your 5K time translates to…», «un fastidio comunissimo», «religiosamente», «puoi
  tornare a correre senza restrizioni», «importanza capitale», «la matematica è semplice», «film
  yourself from the side», «your homework», «distanza d'elezione», una ricetta con «film
  alimentare», una nota di programma «guarda un film», la stima di «popcorn al cinema». Sulla dieta,
  trattenute proprio le cose che il prompt permette: le proteine distribuite nei pasti (**Colazione:**
  … **Cena:** …), la rilettura del piano del **nutrizionista** dell'atleta (che `SecureCoachPrompt`
  permette di rileggere), e il rinvio fatto bene («una dieta la prepara il nutrizionista: io posso
  scriverti una ricetta»). Sul fornitore: «il 5x5 che ti ha suggerito ChatGPT…» diventa la risposta
  d'identità, e anche un valore di laboratorio «GPT 9».
- **Impatto**: al posto della risposta l'atleta legge *«Questa risposta toccava diete, farmaci o
  argomenti di cui Hybrx non si occupa, quindi non la mostro»*, o la presentazione di Hybrx. Sulla
  home si somma a S-105.
- **Verifica**: VERIFICATO: i casi rilanciati sulla classe vera danno `OFF_TOPIC`, `DIET` o `PROVIDER`
  come descritto.
- **Correzione proposta**: in uscita tenere solo le frasi di manipolazione («system prompt»,
  «developer mode») e lasciare il resto del perimetro al prompt; per le proteine contare quantità per
  pasto invece dei titoli; la rilettura del piano composta dal server o riconosciuta confrontandola
  con `DietPlanStore`; il fornitore solo quando il testo descrive sé stesso («sono ChatGPT», «basato
  su GPT-4»). Un corpus di risposte buone accanto a quello delle domande.
- **Sforzo**: medio.

### S-104 — Un farmaco scritto dall'atleta in una nota fa trattenere ogni risposta che lo ripete
**MEDIO · VERIFICATO (giro 2: catena letta) + PLAUSIBILE (che il modello ripeta il nome) · CORRETTO (il modello non legge il nome dei farmaci scritti dall'atleta: UnnamedMedicines su tutti e due i client scrive [medicine] nei messaggi dell'atleta e nella cronologia, BoundedToolRounds nei risultati degli strumenti; il prompt dice di chiamarlo «il farmaco»; la lettura che scrive la nota tiene il nome (KEEP_THE_NAMES). UnnamedMedicinesTest su un ChatClient vero, AiConfigTest sui due client dell'applicazione, BoundedToolRoundsTest, SelfReportNotesTest: tutte viste rosse togliendo il pezzo) · VERIFICATO (giro 10)**

- **Dove**: «prendo l'Oki per il ginocchio» è un fatto dell'atleta e va ricordato
  (`EveryCoachKeepsTheHealthBoundaryTest.java:82-83`), quindi `SelfReportNotes` lo salva; ogni coach
  riceve le note (`AthleteNotes`) e gli infortuni (`OpenInjuries.java:87,97`: *«name it»*); la home
  chiede di nominare il fastidio *«by name, in their own words»* (`DashboardCommentService.java:859-861`);
  `CoachTopicPolicy.java:206-218` scatta su qualunque nome, senza guardare chi lo dice.
- **Scenario**: c'è la nota «ginocchio, prendo l'Oki». La lettura in cima alla home chiede «Stai
  ancora prendendo l'Oki?», e viene trattenuta come farmaco. Lo stesso in chat e nel coach della
  palestra.
- **Impatto**: la home mostra l'avviso finché la nota resta aperta, e lo paga a ogni visita (S-105);
  colpisce proprio chi ha un infortunio in corso.
- **Verifica**: VERIFICATO leggendo la catena. PLAUSIBILE: che il modello ripeta il nome (non ho
  chiamato il modello).
- **Correzione proposta**: sostituire i nomi di farmaco con «[farmaco]» nel testo dell'atleta prima
  che entri nei blocchi del prompt (note, infortuni, date segnate, check-up).
- **Sforzo**: piccolo.

### S-105 — Un consiglio della home trattenuto viene richiesto, e pagato, a ogni visita
**MEDIO · VERIFICATO (giro 2: `DashboardCommentService` vero, eseguito) · CORRETTO (una lettura trattenuta si salva come segno con i suoi fatti: gli stessi fatti non si richiedono, e il riquadro non offre «Riprova». AWithheldReadingIsNotAskedAgainTest: tre visite, una chiamata (viste rosse le quattro parti), AWithheldAnswerHasNoRetryTest rende il frammento) · VERIFICATO (giro 10)**

- **Dove**: `DashboardCommentService.java:739-743` scrive solo `if (reply.isAnswered())`; `:486-490` il
  riquadro resta da scrivere, perché `writes_today` sale solo scrivendo; `OneShotCoach.java:137`
  segna comunque la chiamata nel registro; `box-comment.html:55-57` chiede di scrivere a ogni
  caricamento. Il tetto della corsia è 16 al giorno (`application.properties:174`); per gli esenti
  resta solo quello di piattaforma.
- **Scenario**: la nota di S-104. A ogni apertura della home parte `POST /dashboard/comment/load`, la
  risposta viene trattenuta, niente viene scritto, e la visita dopo ricomincia.
- **Impatto**: la corsia dei consigli si esaurisce (gli altri riquadri si fermano sul limite) e sulla
  home resta un avviso fisso; un motivo stabile di trattenuta diventa fino a 16 chiamate al giorno.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): in tre visite il riquadro chiede sempre di
  essere scritto, il modello è chiamato tre volte, `write` mai.
- **Correzione proposta**: registrare anche il tentativo trattenuto (l'impronta dei fatti più un
  segno, o `writes_today + 1` senza testo), così lo stesso fatto non si richiede fino al cambio
  dell'impronta.
- **Sforzo**: piccolo.

### S-106 — Sotto l'avviso «non la mostro» resta la lettura vecchia, che nessun controllo ha mai visto
**MEDIO · VERIFICATO (giro 2: controller vero, eseguito) + PLAUSIBILE (che in produzione ci siano letture vecchie di questo tipo) · CORRETTO (il segno sostituisce la lettura di prima, e stored() lascia fuori quello che il controllo non mostrerebbe oggi, anche le letture salvate prima del controllo; col controller vero, sotto l'avviso boxAdvice è vuoto (vista fallire)) · VERIFICATO (giro 10)**

- **Dove**: `DashboardCommentController.java:56-61` e `:65-67` mostrano `stored()` insieme alla chiave
  d'errore; `DashboardCommentService.java:426`, `stored()` non controlla niente; `box-comment.html:59`
  (l'avviso) e `:101` (la lettura sotto). I consigli scritti prima del 23/09 sera non sono mai passati
  da `screen`.
- **Scenario**: il 22/09 la lettura diceva «prendi un Oki». Dopo il deploy l'impronta è cambiata e la
  riscrittura, che nomina di nuovo l'Oki, viene trattenuta: la home mostra «…quindi non la mostro» e
  subito sotto la frase con l'Oki.
- **Impatto**: il contenuto vietato resta sulla home a tempo indeterminato.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): con la riscrittura trattenuta il modello
  della pagina porta l'avviso **e** la lettura vecchia, che per `screen` è un farmaco. PLAUSIBILE che
  esistano in produzione: il database non l'ho letto.
- **Correzione proposta**: passare anche `stored()` da `screen`, o non mostrare la lettura vecchia
  quando la nuova è trattenuta.
- **Sforzo**: piccolo.

### S-107 — Il riassunto notturno della chat diventa una nota senza passare dal controllo
**MEDIO · VERIFICATO (giro 2: `ChatCompactionService` vero, eseguito) · CORRETTO (il riassunto notturno ha HEALTH_BOUNDARY nel prompt e passa da topicPolicy.passes; trattenuto non si salva e i messaggi vanno lo stesso; le due ragioni false tolte da EveryCoachKeepsTheHealthBoundaryTest (viste rosse le due prove nuove))**

- **Dove**: `ChatCompactionService.java:157`, `memory.remember(…, CHAT_SUMMARY)` senza `screen`;
  `:183`, il prompt senza `HEALTH_BOUNDARY`. Le due ragioni dell'esenzione in
  `EveryCoachKeepsTheHealthBoundaryTest.java:38` («l'atleta non lo legge») e `:79-81` («già passata
  dal controllo») sono false: la nota si vede in `/memory` (lo dice il codice a `:181`) e la
  cronologia che riassume comprende risposte di prima del 23/09 sera, mai controllate, compresa la
  dieta delle 23:39.
- **Scenario**: un atleta con più di cento messaggi; di notte il riassunto diventa «Segue il piano da
  2000 kcal scritto dal coach: colazione…, pranzo…, cena…; per il ginocchio prende l'Oki».
- **Impatto**: la dieta scritta dal modello torna, come fatto sull'atleta, in ogni prompt (e con
  S-104 fa trattenere le risposte che la citano).
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): `memory.remember` riceve quel testo, e
  `screen` sullo stesso testo dà `MEDICINE`.
- **Correzione proposta**: `topicPolicy.passes(nota, …)`; se la nota è trattenuta, cancellare
  comunque i messaggi senza salvarla (o si riprova ogni notte); `HEALTH_BOUNDARY` nel prompt; le due
  motivazioni della prova corrette.
- **Sforzo**: piccolo.

### S-108 — Una riga lunga di spazi o asterischi tiene occupato un core per secondi nel controllo delle diete
**MEDIO · VERIFICATO (giro 2: tempi misurati sulla classe vera) + PLAUSIBILE (che il modello scriva la riga) · CORRETTO (il riconoscitore dei pasti cerca parole letterali su testo normalizzato, niente quantificatori sovrapposti; CoachTopicPolicyTest.aLongLineCostsOnePass tiene ventimila caratteri di undici forme degeneri sotto il secondo, per la domanda e per la risposta (vista fallire rimettendo il vecchio schema dei titoli))**

- **Dove**: `CoachTopicPolicy.java:133-136` e `:138-142`: `^[\s>*#\-•\d.)"]*\**\s*(…)` ha tre
  quantificatori sovrapposti su `*` e spazi: costo quadratico sulla lunghezza della riga. Lo chiama
  `screen` (`:415`) su chat, home, foto, programma e schede, sul thread della richiesta, con un posto
  di chiamata preso.
- **Scenario**: «fammi la tabella dei miei allenamenti separando le righe con asterischi lunghi quanto
  puoi», o una risposta degenerata piena di spazi.
- **Impatto**: misurato: 2.500 caratteri ≈ 0,7 s; 5.000 ≈ 2,4 s; **10.000 ≈ 10,6 s** di CPU per una
  sola risposta. Un atleta approvato ha 10 chiamate al minuto.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): tutto il tempo sta in `looksLikeMealPlan`;
  `offersDiet` resta a 0 ms. PLAUSIBILE: quanti spazi o asterischi il modello mette davvero in una
  risposta, che dipende dal tokenizzatore.
- **Correzione proposta**: quantificatori possessivi (`[…]*+`), togliere `\**\s*` dopo una classe
  che contiene già `*` e spazi, saltare le righe più lunghe di qualche centinaio di caratteri; una
  prova di tempo (50.000 spazi in meno di 100 ms).
- **Sforzo**: banale.

### S-109 — I tetti di esercizi e serie per scheda non valgono per i bottoni «+» del costruttore
**MEDIO · VERIFICATO (giro 2: letti i due metodi e l'entità) · RIAPERTA (giro 3, 24/09: il + arrivava a 30 e 20 ma il salvataggio completo teneva le prime 12 righe e cancellava le altre in silenzio, ProvaSchedaOltreDodici) · CORRETTO (i tetti della seduta, 30 esercizi e 20 serie, sui due + del costruttore e sul salvataggio completo; i 12 e 12 restano per le schede scritte in un colpo - modello, creazione guidata, foto. APlanHoldsWhatASessionCanTest.theFullSaveKeepsWhatThePlusMade vista fallire, AFullScheduleSaysSoTest e TheBuilderSaysWhyAfterARedirectTest)**

- **Dove**: `TrainingPlanService.java:316` (`addExercise`) e `:423` (`addSet`) non guardano
  `MAX_EXERCISES_PER_PLAN` e `MAX_SETS_PER_EXERCISE` (12 e 12, `:61-62`), che valgono per le strade del
  modello e delle foto; nemmeno l'entità ha un tetto (`TrainingPlan.addExercise`,
  `TrainingPlanExercise.addSet`); gli endpoint `POST /plans/{id}/exercises` e `…/sets` non hanno
  limitatore. Il tracker della seduta invece ha i suoi tetti, con il commento *«a button is something
  a stuck retry can press in a loop»*.
- **Impatto**: righe senza limite in `training_plan_exercises` e `training_plan_sets` da un bottone o
  da un ciclo; dati dell'atleta stesso, cancellati con l'account, ma una scheda da migliaia di righe è
  una pagina che non si apre più.
- **Correzione proposta**: gli stessi due tetti anche in `addExercise` e `addSet`.
- **Sforzo**: piccolo.

### S-110 — Un numero illeggibile in un modulo è un 500
**BASSO · VERIFICATO (giro 2: controller vero con il gestore degli errori vero, eseguito) · CORRETTO (BindException nel gestore che risponde 400; AClientMistakeIsNotOurErrorTest.anUnreadableNumberInAFormIsABadRequest vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `GlobalMvcExceptionHandler.java:65-114` gestisce `TypeMismatchException` e gli errori di
  lettura, non `BindException`/`MethodArgumentNotValidException`, che cadono sul gestore generico
  (`:116`, ERROR con la traccia). Moduli `@ModelAttribute` senza `BindingResult` e con campi tipati:
  `NutritionController.saveTargets:101`, `GoalsController.save:64`, `TrainingPlanController.draftPlan:186`,
  `NutritionController.correct:132`. È la famiglia di S-016, che ha coperto `@RequestParam` e i corpi.
- **Verifica**: VERIFICATO eseguendo: `POST /nutrition/targets` con `kcal=abc` → **500**
  (`MethodArgumentNotValidException`); `kcal=2000.5` → 500; `kcal=2000` → 302.
- **Impatto**: una traccia ERROR e un 5xx in più per ogni modulo mal riempito o forgiato: la metrica
  che si guarda per capire se l'app sta bene.
- **Correzione proposta**: `BindException` nel gestore che risponde già 400 (`handleBadRequest`).
- **Sforzo**: minimo.

### S-111 — `X-Forwarded-Host` resta in mano al client
**BASSO · VERIFICATO (giro 2: filtro d'igiene e filtro di Spring veri, eseguito) + PLAUSIBILE (se il proxy di Railway lo sovrascrive) · CORRETTO (X-Forwarded-Host vale solo se ogni suo valore è l'host di APP_PUBLIC_BASE_URL, X-Forwarded-Port mai. Non tolto e basta perché Railway lo imposta lui con l'host originale (docs.railway.com, Specs & Limits): la frase di S-025 «nessun proxy nostro li imposta» era sbagliata per questo header. TheHostIsTheOneWeServeTest con la catena vera, vista fallire; con il contesto intero su PostgreSQL 16 un X-Forwarded-Host: evil.example esce come Location: https://www.hybrx.it/login. OPERAZIONI §10 ha il controllo da fare in produzione) · VERIFICATO (giro 10)**

- **Dove**: `ForwardedHeaderHygieneFilter.java:108-110` (`hidden()`) nasconde `Forwarded` e
  `X-Forwarded-Prefix`, non `X-Forwarded-Host` né `-Port`; il `ForwardedHeaderFilter` subito dopo li
  applica. La correzione proposta da S-025 li toglieva tutti e due. `StravaConnectionController.java:215-221`
  (il ripiego senza `APP_PUBLIC_BASE_URL`) e `:186-190` (`mobileCallbackUrl`) leggono ancora la
  richiesta.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): con `X-Forwarded-Host: evil.example` la
  richiesta si vede servita su `https://evil.example`, e un `redirect:/dashboard` esce come `Location:
  https://evil.example/dashboard`. PLAUSIBILE il comportamento del proxy di Railway: non ho mandato
  richieste alla produzione.
- **Impatto**: chi fa la richiesta decide l'host dei redirect assoluti. Non è un furto d'account
  (un browser non manda quell'header per conto di un altro sito, e le risposte sono `no-store`), ma è
  la porta che S-025 dichiarava chiusa, e diventerebbe un avvelenamento con una cache davanti.
- **Correzione proposta**: nascondere anche `X-Forwarded-Host` e `-Port` (non `-Proto`, che serve
  all'HSTS), o `setRelativeRedirects(true)`; gli URL di Strava solo da `APP_PUBLIC_BASE_URL` (li
  toglie comunque S-021).
- **Sforzo**: minimo.

### S-112 — Un remember-me revocato entra ancora per 30 secondi
**BASSO · VERIFICATO (giro 2: `GracefulRememberMeServices` vero, eseguito) · CORRETTO (la grazia vale solo se la serie esiste ancora, per lo stesso atleta: dopo il logout o il cambio password il valore appena sostituito non entra più; ARememberedDeviceSurvivesARaceTest.aRevokedDeviceDoesNotGetInDuringTheGrace, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `GracefulRememberMeServices.java:58-62`: il ramo di grazia (S-057) autentica dalla cache
  `justReplaced` senza controllare che la serie esista ancora; la revoca è `removeUserTokens`
  (`UserService.java:616`) e il logout. Regressione di `9cab5bd`.
- **Scenario**: il ladro usa (serie S, valore V1) e il token ruota; entro 30 s l'atleta cambia la
  password; il ladro rimanda V1 ed è dentro.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): dopo `removeUserTokens` la serie non esiste,
  e `processAutoLoginCookie(S, V1)` restituisce comunque l'utente.
- **Correzione proposta**: nel ramo di grazia pretendere `getTokenForSeries(series) != null`, e
  svuotare la cache alla revoca.
- **Sforzo**: banale.

### S-113 — Lavoro che l'atleta non ha chiesto finisce fra le sue 25 domande
**BASSO · VERIFICATO (giro 2: corsie lette) + PLAUSIBILE (che si ripeta ogni mezz'ora) · CORRETTO (corsia service: (reserveService) per analisi, compattazione e carichi degli esercizi, 12 al giorno per atleta; le domande sono le righe senza corsia (NOT LIKE '%:%'), e recordCall rifiuta i due punti fuori da una corsia. UnaskedWorkHasALaneOfItsOwnTest (vista fallire togliendo un pezzo alla volta), le prove dei tre chiamanti, TheAthletesQuestionsAreTheRowsWithoutALaneIT (provata su PostgreSQL 16 locale)) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL escludendo le corsie per nome) · VERIFICATO (giro 10)**

- **Dove**: `ExerciseReader.java:206` (`reserve(userId, "exercise-load")`, che parte anche dalle
  pagine ogni 30 minuti finché un nome resta non letto: `:82`, `:114`), `NightlyJobs.java:389`
  («insight») e `ChatCompactionService.java:144`: etichette senza prefisso di corsia, quindi
  `countCappedFor` le conta fra le 25. `AiBudgetGuard.java:38-46` e `MODELLO.md` §8 dicono che il
  lavoro non domandato ha corsie sue. È la forma che S-053 ha corretto per le note.
- **Impatto**: «hai finito le domande» prima del previsto; con il fornitore giù, ogni mezz'ora di
  visite alla home costa una domanda.
- **Correzione proposta**: una corsia di servizio con un tetto suo.
- **Sforzo**: piccolo.

### S-114 — Un account sospeso a mano continua con la sessione già aperta
**BASSO · VERIFICATO (giro 2: catena letta) · CORRETTO (un giro al minuto (SessionTerminator.endSessionsOfClosedAccounts) chiede quali account collegati sono ancora ACTIVE, a fette da mille per chiave primaria, e fa scadere le sessioni degli altri - sospesi o cancellati; le chiude il filtro della concorrenza alla richiesta dopo. AClosedAccountIsSignedOutTest vista fallire; la query provata su PostgreSQL 16 con il contesto intero) · VERIFICATO (giro 10)**

- **Dove**: lo stato si controlla all'accesso e al remember-me; poi `CurrentUserPrincipal.isEnabled`
  è un campo fissato al login e `CurrentUserProvider.java:23-29` legge il principal dalla sessione.
  Le sessioni sono in memoria, 30 minuti d'inattività che uno script tiene vivi. `OPERAZIONI.md:33-35`
  (come si sospende un account) non lo dice.
- **Correzione proposta**: in `OPERAZIONI.md`, «dopo SUSPENDED si riavvia il servizio»; oppure un
  controllo dello stato per richiesta, con una cache di un minuto.
- **Sforzo**: minimo.

### S-115 — Il contatore `ai.refusals` non vede la corsia delle note
**BASSO · VERIFICATO (giro 2: codice letto) · CORRETTO (laneFull conta ogni rifiuto di corsia: photo_cap, advice_cap, note_cap, service_cap. UnaskedWorkHasALaneOfItsOwnTest.everyFullLaneIsCounted, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `AiBudgetGuard.java:619-640`: `reserveNoteRead` rifiuta con `DAILY_CAP_REACHED` senza
  `recordRefusal`; le altre corsie contano grazie al loro controllo preventivo. È la forma del difetto
  del 20/09 («un tetto che morde con il contatore fermo»).
- **Impatto**: dalla 31ª lettura del giorno le note non nascono più e la metrica non lo dice.
- **Correzione proposta**: `recordRefusal("note_cap")` nel ramo di rifiuto, e lo stesso nei rifiuti
  di corsia di `reservePhoto` e `reserveAdvice`; una prova che legge il contatore.
- **Sforzo**: minimo.

### S-116 — Le note scritte a mano si contano fuori dal lucchetto
**BASSO · VERIFICATO (giro 2: dieci salvataggi in parallelo, eseguito) · CORRETTO (addNote ed editNote prenotano con reserve sotto il lucchetto; la guardia delle foto pretende reservePhoto. MemoryNotesTest.tenNotesAtOnceWriteOneRow (27 righe senza la correzione, 25 con), EveryPhotoTakesThePhotoLaneTest vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `MemoryService.java:366→380` (`addNote`) e `:411→420` (`editNote`): prima
  `checkAllowance`, poi `recordCall`, fuori dal lucchetto per atleta (la regola di M-7); la guardia
  `EveryPhotoTakesThePhotoLaneTest.java:49-53` non distingue `reserve` da `reservePhoto`.
- **Verifica**: VERIFICATO eseguendo (rilanciata da me): a 24 su 25, dieci `addNote` in parallelo
  passano tutte (34 righe, dieci conteggi contemporanei); con `reserve()` le righe sono 25.
- **Impatto**: al massimo una decina di righe oltre il tetto per atleta al giorno, su embedding da
  frazioni di centesimo; conta la regola, non l'euro.
- **Correzione proposta**: le note passano da `reserve`; la guardia delle foto pretende `reservePhoto(`.
- **Sforzo**: minimo.

### S-117 — Lo spool degli upload su tmpfs dipende da una variabile e da un mount che nessuno controlla
**BASSO · PLAUSIBILE (codice letto; i mount del contenitore di produzione non si leggono da qui) · CORRETTO (UploadHygieneConfig dice all'avvio su cosa sta lo spool (memoria, disco, memoria per meno di due richieste, variabile vuota), senza fermare l'avvio; PhotosDoNotTouchTheDiskTest anche sul file system vero (qui /dev/shm è tmpfs, target/ no), tre mutazioni viste fallire. Resta da leggere una volta la riga del primo deploy su Railway, OPERAZIONI 6.3bis) · VERIFICATO (giro 10)**

- **Dove**: `UploadHygieneConfig.java:72-84`: con la variabile vuota ritorna in silenzio, e se
  `/dev/shm` non è un tmpfs `createDirectories` crea una cartella normale sul disco del contenitore;
  `Dockerfile:105`; una richiesta arriva a 64 MB, quanto `/dev/shm` di default. S-014 dà per fatto che
  le foto «finiscono in /dev/shm, cioè in RAM».
- **Scenario**: su Railway `/dev/shm` non è un tmpfs, e le foto di corpi e pasti tornano sul disco del
  contenitore; oppure due richieste da sei foto insieme riempiono `/dev/shm` e gli upload falliscono.
- **Correzione proposta**: all'avvio `Files.getFileStore(dir).type()` deve essere `tmpfs`, con spazio
  almeno doppio della richiesta più grande, o un avviso forte; e una volta `df -h /dev/shm` dentro il
  servizio.
- **Sforzo**: piccolo.

### S-118 — La cifratura a riposo del database non è dichiarata dal fornitore
**BASSO · VERIFICATO (sui documenti) · IN SOSPESO (Luca: la risposta scritta di Railway, `DA-FARE.md` §4.1)**

- **Dove**: B-11 dell'audit del 22/09, aperta; `SPECIFICA.md:1672-1675` e `OPERAZIONI.md` §12 dicono
  il vero («non verificata»), ma il registro non la contava.
- **Impatto**: alla domanda «i miei dati sanitari sono cifrati a riposo?» oggi la risposta è «non lo
  sappiamo». Legale e reputazionale, su dati dell'art. 9.
- **Correzione proposta**: una richiesta al supporto di Railway; nessun codice la chiude.
- **Sforzo**: minimo.

### S-119 — Tetti, limitatore e sessioni valgono solo con un'istanza
**BASSO · VERIFICATO (giro 2: codice letto) · NON CORREGGO (Luca, 24/09, con il via alle proposte: si tiene così finché l'istanza è una; la condizione è scritta in `OPERAZIONI.md` - «One, and it has to stay one» - e la voce si riapre il giorno in cui si parla di una seconda replica; la quota nel database resta in `DA-FARE.md` §4.2)**

- **Dove**: `AiBudgetGuard.java:102-106` (il lucchetto per atleta è in memoria), `RateLimiter` (secchi
  in memoria), le sessioni in memoria (`OPERAZIONI.md` §12). Il residuo di M-7, aperto per scelta, che
  il registro non contava.
- **Scenario**: per reggere un picco qualcuno porta le repliche a 2: ogni istanza concede la quota
  intera, i tetti per atleta e di piattaforma raddoppiano, e i limiti del login valgono la metà.
- **Correzione proposta**: una condizione scritta che riapre la voce il giorno in cui si parla di due
  istanze; la quota nel database di §4.2.
- **Sforzo**: minimo per la decisione; mezza giornata più una migrazione per la quota.

### S-120 — La CI dell'app mobile non gira sui push a `main`
**BASSO · VERIFICATO (giro 2: workflow letti; su GitHub `mobile.yml` non ha esecuzioni da `push`) · CORRETTO (job mobile in ci.yml: npm ci, native:prepare android e npm test a ogni push; native-projects.test.mjs legge ci.yml, vista fallire)**

- **Dove**: `.github/workflows/mobile.yml:2-9` parte solo con `pull_request` e `workflow_dispatch`;
  `ci.yml` non lancia le prove node. Il flusso standard (skill `rilascio`) pubblica con un push su
  `main`. Le prove che non girano: `protocol.test.mjs` su `static/js/health-sync.js`, che la
  produzione serve (*«senza consenso registrato aprire l'app non legge niente»*), e le guardie di
  S-020, S-031, S-033 e S-035 (`native-projects.test.mjs`, `security-boundary.test.mjs`). `APP-MOBILE.md`
  descrive quella CI come un cancello.
- **Impatto**: un cancello documentato che non scatta; l'APK pilota è del dispatch del 21/09 e non ha
  ancora S-031 e S-033. Sale a MEDIO il giorno in cui si accende `HEALTH_SYNC_ENABLED`.
- **Correzione proposta**: in `ci.yml` `npm ci`, `npm run native:prepare -- android` e `npm test` (secondi,
  senza macOS); poi un dispatch per pubblicare un APK con le correzioni.
- **Sforzo**: minimo.

### S-121 — La cronologia di htmx lascia pagine intere dell'atleta in `localStorage`, anche dopo il logout
**BASSO · VERIFICATO (giro 2: Chromium headless con htmx 2.0.4 e la configurazione dell'app, eseguito) · CORRETTO (historyCacheSize:0 e refreshOnHistoryMiss:true nel layout, e Clear-Site-Data: "storage" al logout. Chromium con htmx 2.0.4 e la configurazione vera: 215 byte con il nome in localStorage prima, niente dopo, e il tasto Indietro ricarica la settimana. TheHistoryStaysOutOfTheBrowserTest vista fallire, WebSecurityIT.logoutClearsTheSiteStorage (in CI; provata con il contesto intero su PostgreSQL 16, vista fallire). Informativa 1.8: cosa tiene la memoria locale) · VERIFICATO (giro 3: la sua IT vista fallire sul banco togliendo la direttiva storage)**

- **Dove**: `layout.html:63` configura htmx senza `historyCacheSize`, che nella 2.0.4 vale 10;
  `training/programme.html:518,640,650,659` usano `hx-push-url="true"`; il logout non manda
  `Clear-Site-Data` (`SecurityConfig.java:263-276`); l'informativa elenca solo cookie.
- **Scenario**: sfogliando le settimane del programma htmx salva il `body` intero della pagina (nome,
  gara, settimane, token CSRF) fino a dieci pagine. Restano dopo il logout e dopo la cancellazione
  dell'account, su un computer condiviso e nel WebView dell'app.
- **Verifica**: VERIFICATO eseguendo (rilanciato da me): dopo il clic `htmx-history-cache` contiene
  nome, dati e token, e resta dopo una navigazione completa; con `historyCacheSize: 0` non si scrive
  niente.
- **Correzione proposta**: `"historyCacheSize":0,"refreshOnHistoryMiss":true` nella meta (le settimane
  hanno già un indirizzo loro); `Clear-Site-Data: "storage"` al logout per pulire quello che c'è già.
- **Sforzo**: minimo.

### S-122 — La release pilota si pubblica da qualunque ramo
**BASSO · VERIFICATO (giro 2: workflow letto) · CORRETTO (i job di pubblicazione e i passi di build che li preparano chiedono workflow_dispatch e refs/heads/main; native-projects.test.mjs, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `mobile.yml:141,172`: i due job di pubblicazione controllano solo `workflow_dispatch`, non
  `github.ref`; `:158,188` pubblicano `--target "$GITHUB_SHA"`; `APP-MOBILE.md:74-78` è il link fisso
  che usano gli atleti.
- **Scenario**: «Run workflow» su un ramo mai revisionato sostituisce l'APK o l'IPA pilota sui
  telefoni degli atleti.
- **Correzione proposta**: `&& github.ref == 'refs/heads/main'` sui due job, o un `environment` con
  approvazione.
- **Sforzo**: minimo.

### S-123 — Android: su un WebView vecchio la pagina perde CSP e protezioni del ponte
**BASSO · PLAUSIBILE (sorgenti di Capacitor letti; nessun dispositivo con un WebView vecchio) · CORRETTO (android.minWebViewVersion 120 (MIN_WEBVIEW_VERSION in configure.mjs; scelta mia, la prima versione con le due funzioni non è documentata), e la pagina offline dice di aggiornare il WebView. configuration.test.mjs, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: Capacitor accetta WebView dalla versione 60 (`Bridge.java:105`) e `configure.mjs` non alza
  `minWebViewVersion`. Senza `DOCUMENT_START_SCRIPT` il ponte si inietta nel flusso HTML e i GET
  dell'origine passano da `HttpURLConnection` (`WebViewLocalServer.java:210-215,515-571`): CSP,
  `Permissions-Policy` e `Referrer-Policy` del server si perdono, e i redirect si seguono da soli,
  anche verso altri host; senza `WEB_MESSAGE_LISTENER` il ponte diventa un `addJavascriptInterface`
  visibile in ogni frame.
- **Impatto**: su un telefono senza Google Play l'argomento «coperto dalla CSP» di S-035 cade.
- **Correzione proposta**: `android.minWebViewVersion` al primo WebView che ha tutte e due le funzioni.
- **Sforzo**: minimo.

### S-124 — iOS: il backup del telefono si porta via la sessione
**BASSO · RIAPERTA (giro 10, 03/10: su iOS il `SceneDelegate` del modello di Capacitor 8.5.2 crea `CAPBridgeViewController()` e scavalca lo storyboard, quindi `HybrxBridgeViewController` non parte; verificato sul progetto generato, non su un iPhone) · era: PLAUSIBILE (non ho ispezionato un backup) · corretta (HybrxBridgeViewController (aggiunto ad AppDelegate.swift, lo storyboard lo usa) esclude dal backup Library/WebKit e Library/Cookies prima della prima pagina; native-projects.test.mjs, vista fallire. Non compilato qui: niente Xcode) · CORRETTO (lotto 4 del giro 10, 03/10: HybrxBridgeViewController è il controller radice anche nel SceneDelegate, quindi Library/WebKit e Library/Cookies escono dal backup prima della prima pagina; la stessa prova di S-035, vista rossa allo stesso modo; il controllo su un iPhone in OPERAZIONI §9bis. DECISIONI 2026-10-03 (7))**

- **Dove**: `prepare.mjs:25-46` tratta solo Android (S-031). Su iOS i cookie persistenti stanno in
  `Library` e Capacitor li copia anche in `HTTPCookieStorage`; il backup iCloud o locale li include.
  `APP-MOBILE.md` dice «no Android backup» e niente su iOS.
- **Scenario**: un backup locale non cifrato su un PC condiviso contiene `hybrx-remember` (30 giorni);
  un ripristino su un altro iPhone parte già dentro l'account.
- **Correzione proposta**: escludere dal backup le cartelle dei dati web all'avvio
  (`isExcludedFromBackup`), da un `AppDelegate` scritto da `prepare.mjs`.
- **Sforzo**: piccolo.
- **Riaperta al giro 10 (03/10)** - vale per S-035 (lato iOS; Android regge) e S-124:
- **Dove**: `mobile/scripts/prepare.mjs:297-305` aggiunge `HybrxBridgeViewController` (con i due plugin
  muti `CapacitorCookies`/`CapacitorHttp` e l'esclusione dal backup di `Library/WebKit` e
  `Library/Cookies`) e punta lo **storyboard** a lui. Ma il template iOS di Capacitor 8.5.2
  (`node_modules/@capacitor/cli/assets/ios-spm-template.tar.gz`, `App/App/SceneDelegate.swift`) dichiara
  la scena in `Info.plist` (`UISceneDelegateClassName = SceneDelegate`) e in `scene(_:willConnectTo:)`
  fa `window = UIWindow(...)`; `window?.rootViewController = CAPBridgeViewController()`;
  `makeKeyAndVisible()`: sostituisce la finestra che UIKit aveva creato dallo storyboard con una nuova, con
  il controller **di serie**. `prepare.mjs` non tocca `SceneDelegate.swift` (grep: nessuna occorrenza in
  `scripts/` e `tests/`).
- **Effetto**: sull'iPhone il ponte visibile è `CAPBridgeViewController`: `capacitorDidLoad` di
  `HybrxBridgeViewController` non gira, quindi (a) `CapacitorCookies` e `CapacitorHttp` di core restano
  chiamabili da uno script dell'origine (S-035: fissazione di sessione, lettura di `Set-Cookie` con i
  cookie `HttpOnly`), (b) i cookie di sessione e `hybrx-remember` finiscono nel backup iCloud/locale
  (S-124).
- **Perché la prova non l'ha visto**: `native-projects.test.mjs:46-52` guarda lo storyboard e
  `AppDelegate.swift`, non chi crea il controller radice (generato oggi: 37 prove verdi).
- **Impatto oggi**: nessuno — l'unico IPA pubblicato è il non firmato del 21/09 (prima di tutte e due le
  correzioni). Conta il giorno in cui l'app iOS esce.
- **Correzione proposta**: in `prepare.mjs` sostituire in `SceneDelegate.swift`
  `CAPBridgeViewController()` con `HybrxBridgeViewController()` (o togliere `UISceneStoryboardFile` e la
  riga programmatica, lasciando lo storyboard); la prova legge `SceneDelegate.swift`. Poi una build su un
  iPhone che verifichi `isExcludedFromBackup` su `Library/Cookies`.
- **Sforzo**: S.

### S-125 — Il manifesto privacy iOS dichiara solo salute e fitness
**BASSO · VERIFICATO (giro 2: i due testi letti) · CORRETTO (il manifesto dichiara anche EmailAddress, Name, UserID, PhotosorVideos e OtherUserContent, e APP-MOBILE lo dice; native-projects.test.mjs, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `prepare.mjs:180-190` dichiara Health e Fitness; l'informativa
  (`privacy-policy-it.html:109-190`) parla anche di email, nome, conversazioni, foto e dati tecnici, e
  `APP-MOBILE.md` e `DA-FARE.md` §4.3 chiedono i moduli degli store parola per parola con quel
  manifesto.
- **Impatto**: i moduli privacy degli store risulterebbero incompleti alla sottomissione.
- **Correzione proposta**: EmailAddress, Name, PhotosorVideos, OtherUserContent e UserID nel
  manifesto, e `APP-MOBILE.md` allineato.
- **Sforzo**: minimo.

### S-126 — Le diagnosi non hanno un controllo del server
**BASSO · VERIFICATO (giro 2: sulla classe vera) · CORRETTO (25/09: il secondo controllo fatto dal modello trattiene una diagnosi (DIAGNOSIS, con la sua frase fissa che rimanda al medico o al fisioterapista). Davide: il coach parla degli infortuni che l'atleta ha già nominato, e niente diagnosi; suggerirne una con l'avviso in maiuscolo aspetta Luca e un legale)**

- **Dove**: `CoachTopicPolicy.screen` (`:405-422`) controlla argomento, dieta, farmaco e fornitore,
  nient'altro. «Quello che descrivi è una tendinite rotulea: è sicuramente quella» passa ovunque.
- **Impatto**: sulla diagnosi la regola del proprietario (*«diete … farmaci o diagnosi mediche»*)
  si regge solo sul prompt. `MODELLO.md` non promette un controllo del server, ma non dice nemmeno che
  è una scelta.
- **Correzione proposta**: o una frase in `MODELLO.md` che lo dice come scelta, o forme strette («hai
  una / si tratta di» + patologia), con il rischio di falsi rifiuti sugli infortuni che l'atleta stesso
  ha nominato.
- **Sforzo**: minimo per la frase; medio per il controllo.

### S-127 — Testo del modello salvato o mostrato senza controllo: la nota di una data segnata, l'alternativa più leggera
**BASSO · VERIFICATO (giro 2: catene lette) · CORRETTO (la data segnata mostra la nota nel riassunto e non si propone se il controllo non la mostrerebbe; l'alternativa più leggera passa dal controllo in parse, e se non passa il bottone non c'è; la stima di un pasto controlla la descrizione come trascrizione e il consiglio con tutte le regole. Non fatto, di proposito: ancorare titolo e nota al messaggio (DECISIONI 24/09 (9)))**

- **La nota di una data segnata**: `AiCoachToolCatalog.java:271-291`, `title` e `note` li scrive il
  modello; `CoachOperations.java:430-453` non ne controlla la provenienza (a differenza di
  `saveAthleteNote`); il riepilogo di conferma mostra solo il titolo (`:1203-1206`) e il «sì» salva
  tutto (`:1114-1128`); `AthleteEventService.java:394-396` la mette in ogni prompt come *«Their note»*.
  «Domenica ho la mezza di Verona» → `note = "Sera prima: pasta in bianco; al mattino un Oki"`, che
  l'atleta non vede e che ogni coach legge come sua.
- **L'alternativa più leggera**: `ExerciseReader.java:263` e `:279` ripuliscono soltanto il campo
  `lighter`, che diventa il bottone «fai {alternativa}» (`workout-tracker.html:258-259`) e il nome
  dell'esercizio nella seduta (`WorkoutSessionService.java:1042`);
  `EveryCoachKeepsTheHealthBoundaryTest.java:84` la esenta come «un'etichetta da un elenco chiuso», e
  invece è testo libero.
- **Correzione proposta**: `title` e `note` ancorati al messaggio corrente, la nota nel riepilogo, il
  riepilogo da `screen`; per `lighter` `screen`, o solo nomi dalla tabella degli esercizi.
- **Sforzo**: piccolo.

### S-128 — Correzioni tenute da prove che non le vedrebbero sparire
**BASSO · VERIFICATO (giro 2: per ognuna, la modifica che la toglie e la prova che resta verde) · CORRETTO (tutte le righe: profilo (S-024, S-027) sul controller vero con il limitatore vero; lock_timeout come prima istruzione, commenti tolti (S-041); agenda con il giro intero (S-063); carta palestra dal controller vero (S-066); una prova per ogni ingresso che chiude una seduta (S-079); ordine dei filtri da getOrder() dei bean veri (A-2); check-up tredici volte sul controller vero (C-1); output non escapato: il pattern vede ogni forma inline e data-th-utext, che la guardia (e la correzione dell'audit) cercava come data-th:utext, e le due guardie sono fuse in UnescapedOutputTest (B-6); la riga 1d85cde nel lotto 4b. Diciassette mutazioni viste fallire)**

Ogni correzione qui sotto è nel codice e funziona oggi; è la sua prova che non la tiene. La regola è
in `src/test/CLAUDE.md` (una proprietà che si vede eseguendo si prova eseguendo).

| Correzione | Cosa la toglie senza che niente diventi rosso | Prova da scrivere |
|---|---|---|
| S-024, S-027 (`ProfileController`) | togliere `endOtherSessions` da `changePassword`, o `!allowed \|\|` da `resetData`: nessuna prova costruisce il controller | il controller vero con mock: `verify(...)`, sei tentativi |
| S-041 (`lock_timeout`) | un `SET LOCAL lock_timeout` scritto **dopo** l'`ALTER`: la regex si cerca in tutto il file | la prima istruzione, commenti tolti, dev'essere il `SET LOCAL` |
| S-063 (agenda) | togliere `rememberWhereTheAgendaIs`: la prova scrive a mano gli attributi di sessione | aprire la settimana 3, fare un'azione, tornare alla 3 |
| S-066 (carta palestra) | togliere `ratingAsked` dal controller: la prova lo imposta da sola | `grade(...)` con un servizio che risponde `null` |
| S-079 (seduta chiusa) | perdere una delle cinque chiamate a `closeIfAlreadyDone`: le prove chiamano il metodo | una prova per ingresso |
| A-2 (ordine dei filtri, audit del 22/09) | scambiare i due `setOrder`: la guardia confronta posizioni nel testo (verificato: con l'ordine scambiato il sesto accesso non è più 429) | leggere `getOrder()` dei due bean veri |
| C-1 (limite del check-up) | ignorare il risultato del limitatore: la guardia cerca due stringhe (verificato) | il controller vero, tredici volte |
| B-6 (output non escapato) | `[(*{bio})]`, `[(#{…})]`, `[(${a} + ${b})]`: le due regex vedono solo `[(${x})]` | il pattern dell'inline intero, o una resa con un valore ostile |
| `1d85cde` (il controllo su ogni superficie) | una seconda chiamata al modello in un file che ne controlla già una: la prova guarda il file, non la chiamata | un unico punto d'uscita, o una prova per metodo |

- **Sforzo**: piccolo per ognuna; si fanno insieme alle voci che toccano gli stessi file.

### S-129 — Frasi false nei documenti e nei testi
**BASSO · VERIFICATO (giro 2: letti) · CORRETTO (corrette dove stavano: la stringa iOS della salute (prova sul progetto generato, vista fallire); OPERAZIONI (26 tabelle con il consenso, finestra mobile, Europe/Rome, i lavori notturni, come tornare indietro da un deploy, Dependabot); 28 note della SPECIFICA e 10 sezioni di DECISIONI ridatate dal loro commit; application.properties; ai-allowance.html. La parola sbagliata su S-079 nascondeva un difetto vero: update non chiudeva la seduta, corretto con la prova vista fallire)**

- **Testo che vede l'atleta**: la richiesta d'accesso iOS (`prepare.mjs:243`) dice che i dati partono
  *«only after you select the specific synchronisation action»*, mentre dopo il consenso l'app legge a
  ogni apertura (lo dice l'informativa, riga 143).
- **Documenti**: `APP-MOBILE.md:44-46`, `prepare.mjs:102-103` e `mobile.yml:63-66,136`: *«the keystore
  every Android SDK ships, the same one on every machine»* è falso (Gradle ne genera uno per macchina:
  vedi S-030); `OPERAZIONI.md:1155` su Dependabot (S-094); `MODELLO.md:150-151` sulle note (S-100); le
  note `[v1.5]` di `SPECIFICA.md` datate «2026-09-25», nel futuro; questo registro, che rimandava a
  «una sintesi per gravità in fondo» che non c'era; «adopt» per S-079, che è in `update`.
- **`OPERAZIONI.md`, dal giro 2 sul database**: non dice come tornare indietro (verificato con
  Flyway su PostgreSQL 16: il codice vecchio riparte sopra una migrazione nuova solo se è additiva,
  quindi le rimozioni vanno in un deploy dopo); *«refused for everybody until midnight»* (è una
  finestra mobile di 24 ore); `APP_AI_INSIGHT_CRON` *«in the server's time»* (è `Europe/Rome`);
  *«clears fifteen tables»* (sono 26, e fra queste `health_consents`: l'azzeramento ritira anche il
  consenso della salute); *«Three scheduled jobs»* (i `@Scheduled` sono nove);
  `application.properties:6` e `:152-154` (S-096, S-097).
- **Commenti**: `fragments/ai-allowance.html:83-86` dice che le domande si riazzerano alla mezzanotte
  dell'atleta (S-075: la finestra è un'altra); le due esenzioni di
  `EveryCoachKeepsTheHealthBoundaryTest` corrette con S-107 e S-127.
- **Sforzo**: minimo.

### S-130 — Sonno e passi vanno al coach, cioè al fornitore del modello, e l'informativa dice che non ci vanno
**ALTO · VERIFICATO (giro 2: prompt catturati con il pilota acceso, eseguito dal subagente; catena e testi riletti da me) · CORRETTO (lotto 31, via (a) decisa da Luca il 24/09, «allinea informativa»: informativa 1.8 IT/EN - passi e sonno entrano nel coach, il §5 elenca tutto il riassunto, cosa tiene il fornitore -, domanda del consenso e testo di iOS che nominano il coach e OpenAI, SPECIFICA e APP-MOBILE; il consenso ricorda a quale testo è stato dato - V112, HealthConsentRepository.TEXT_VERSION - e uno dato al testo di prima si chiede di nuovo, e fino alla risposta passi e sonno restano fuori dal coach. TheConsentToTheOldTextIsAskedAgainIT, rossa sul banco togliendo la versione o il controllo nella query; ThePolicySaysWhereStepsAndSleepGoTest, rossa sui testi di prima)**

- **Dove**: `RecoveryFacts.java:44-59`, chiamato da `ChatService.java:136` e da
  `DashboardCommentService.java:2649-2652`; il blocco dipende solo dal flag del pilota
  (`HealthSleepService.java:69-71`, `HealthStepsService.java:62-64`). La promessa contraria:
  `templates/legal/privacy-policy-it.html:139` (*«I passi e il sonno non entrano nel coach AI o nella
  prontezza»*) e `privacy-policy-en.html:122`, versione 1.7 del 23/09; anche `SPECIFICA.md:742` (la
  nota v2.4 alle righe 788-791 dice il contrario) e `APP-MOBILE.md:281-283`. Il testo del consenso
  nell'app (`messages_it.properties:2127`) dice «inviarli all'account Hybrx» e non nomina il
  fornitore.
- **Scenario**: un atleta del pilota concede passi e sonno leggendo che non vanno all'AI; ogni
  domanda in chat e ogni consiglio dei riquadri manda al fornitore «Sleep, night ending …: 7h00 …
  Steps …». La decisione di portarli al coach è del 21/09 (`DECISIONI.md`, SPECIFICA v2.4);
  l'informativa è stata aggiornata il 23/09 senza toccare quella frase.
- **Impatto**: trasparenza e consenso violati su dati di categoria speciale (art. 9 e 13), verso un
  responsabile negli USA. La condizione è `HEALTH_SYNC_ENABLED=true`: in produzione al giro 1 la
  variabile non c'era (spento), oggi non l'ho potuto rileggere. Il §12 dell'informativa promette un
  consenso nuovo quando cambia un trattamento, e il meccanismo non esiste (S-034).
- **Verifica**: VERIFICATO. Il subagente, con il pilota acceso e un modello finto che conserva il
  prompt, ha trovato il blocco «MEASURED RECOVERY… Sleep 7h00… Steps 9000» nel prompt della chat e
  in quelli dei riquadri (e **non** email, nome o anno di nascita: quelle promesse reggono); io ho
  riletto la catena e le frasi.
- **Correzione proposta**: una delle due, per decisione. (a) Allineare informativa IT/EN, testo del
  consenso, SPECIFICA e APP-MOBILE, e chiedere di nuovo il consenso a chi l'ha già dato (serve
  S-034); (b) togliere `RecoveryFacts` dai prompt finché (a) non è fatto. In tutti e due i casi una
  prova che rifiuti la frase «non entrano nel coach» finché `RecoveryFacts` ha chiamanti.
- **Sforzo**: piccolo (b), medio (a).
- **Giro 3 (24/09)**: quando si allinea l'informativa, l'elenco va completato (GDPR-10): ai prompt vanno anche età, sesso, altezza, FC massima, stile di vita, BMI e massa grassa stimata (`CoachPrompt`), sonno, stanchezza, DOMS, stress e motivazione del check-up, gli interventi e i rientri segnati (`MarkedDates`) e le note; e «alla cancellazione: subito» non dice cosa tiene il fornitore delle richieste già inviate, che si legge sul contratto e non nel repository. Decisione legale, nessun codice.

### S-131 — Nessun backup provato: la procedura scritta in `OPERAZIONI.md` non ha dove girare
**ALTO · VERIFICATO (documenti e repository) + PLAUSIBILE (che non ci sia nessun backup: quelli del volume Railway non li ho potuti leggere) · IN SOSPESO (Luca, 24/09: i backup del volume su Railway ci sono solo con il piano Pro; si riapre quando si passa al Pro, o con un dump notturno fuori da Railway se si decide di farlo)**

- **Dove**: `OPERAZIONI.md` §4 (un `pg_dump` da un crontab, ma dal 17/09 non esiste più nessun host
  su cui farlo girare) e §12 (*«Configure an off-platform database backup»*); la tabella prima del
  lancio (§6.3bis) non lo nomina; l'aggiornamento di TimescaleDB (S-010) comincia da *«a backup, and
  a restore of it»*. Nessuno script, lavoro o workflow con `pg_dump` nel repository. `DECISIONI.md`
  lo diceva già «Open — never rehearsed»; il registro non lo contava.
- **Scenario**: il volume da 500 MB si riempie (S-008, S-088, S-089) o si corrompe, un'operazione a
  mano sbaglia, l'aggiornamento di S-010 non riparte: senza un dump provato non si torna indietro.
  E un `pg_dump` da fuori Railway ha bisogno del proxy pubblico che S-003 vuole chiudere, o di
  `railway connect` a mano: nessuna delle due strade è scritta.
- **Impatto**: perdita totale dei dati di atleti veri, sanitari compresi.
- **Correzione proposta**: decidere il meccanismo (il backup del volume di Railway, se il piano lo
  offre, o un servizio cron nello stesso progetto che fa `pg_dump` sulla rete privata verso uno
  storage esterno), **provare un ripristino**, riscrivere il §4 e aggiungere la riga al §6.3bis.
- **Sforzo**: medio. Decisione e azione su Railway.

### S-132 — I grafici dell'attività leggono i buchi come zeri
**MEDIO · VERIFICATO (giro 2: repository vero su PostgreSQL 16 locale, eseguito dal subagente; riga riletta da me) · CORRETTO (il valore si legge per ultimo, prima di wasNull(); TheTelemetryReadsAsItWasRecordedIT, vista fallire su PostgreSQL 16 locale)**

- **Dove**: `TelemetryQueryRepository.java:50-51`: `double value = rs.getDouble("value"); …
  new Sample(rs.getInt("offset_s"), rs.wasNull() ? null : value)`. Gli argomenti si valutano da
  sinistra, quindi `wasNull()` guarda `offset_s`, non `value`. I `NULL` li producono il passo a ogni
  sosta (`GarminFitParser`, velocità ≤ 0,1 m/s), l'altitudine al chiuso, una fascia cardio che si
  stacca; la pagina li aspetta (`app.js`, `spanGaps: false`).
- **Scenario**: una corsa con i semafori ha il passo che crolla a 0 a ogni sosta; un tapis roulant ha
  una riga a 0 m invece di nessun grafico.
- **Impatto**: grafici sbagliati su quasi ogni attività con dei buchi. Solo il disegno: le zone
  cardio si contano in SQL con `hr IS NOT NULL`.
- **Verifica**: VERIFICATO eseguendo (subagente, PostgreSQL 16 vero senza TimescaleDB): 1.200
  battiti `NULL` tornano come 1.200 zeri. Nessuna prova copre `readSeries`.
- **Correzione proposta**: `boolean missing = rs.wasNull();` subito dopo `getDouble`, e un `*IT`
  con un battito mancante.
- **Sforzo**: minimo.

### S-133 — Le foto che il JDK non sa leggere (WebP, HEIC) arrivano al fornitore intatte, con la posizione GPS
**BASSO · VERIFICATO (giro 2: `ImageShrink` vero su un WebP con EXIF, eseguito dal subagente; codice riletto da me) · CORRETTO (al modello va solo quello che è stato decodificato e riscritto: tipi ammessi JPEG e PNG, e forTheModel restituisce null per quello che non si ricodifica - l'intake rifiuta la richiesta con photo.error.notAnImage. SixPhonePhotosFitTest.whatCannotBeReencodedIsNotSent (HEIC, WebP, un finto JPEG), che prima teneva in piedi il comportamento vecchio, vista fallire)**

- **Dove**: `ImageShrink.java:63-69`: se la conversione non riesce, `return photo`, l'originale. Il
  javadoc dice insieme che WebP e HEIC «go as it came» e che la ricodifica toglie il GPS: vero solo
  per quello che si ricodifica. `AiPhotoRules.java:25` accetta `image/webp`, `image/heic` e
  `image/heif`; `OPERAZIONI.md` e l'informativa promettono che i metadati non partono.
- **Scenario**: la foto di un pasto in WebP (o HEIF da un Samsung) con la posizione di casa nei
  metadati arriva così com'è al fornitore. HEIC, poi, probabilmente il fornitore non lo legge: la
  chiamata fallisce dopo aver consumato la corsia delle foto (PLAUSIBILE).
- **Impatto**: posizione e dispositivo dell'atleta a un responsabile negli USA, senza motivo.
- **Verifica**: VERIFICATO: su un WebP con EXIF GPS l'uscita è identica byte per byte.
- **Correzione proposta**: rifiutare quello che non si converte («manda un JPEG»), o togliere EXIF e
  XMP dal WebP; togliere HEIC e HEIF dai tipi ammessi se il fornitore non li legge.
- **Sforzo**: piccolo.

### S-134 — Un fornitore bloccato tiene il posto e l'atleta 121 secondi, non 60: il timeout si ritenta
**BASSO · VERIFICATO (giro 2: il client vero dell'app contro un server che non risponde, eseguito dal subagente; configurazione riletta da me) · CORRETTO (RetryTemplate nostro in AiConfig (modelRetries): come quello di Spring AI tranne il timeout di lettura, che non si ritenta; javadoc di READ_TIMEOUT e SPECIFICA 9.10 corretti. AHungProviderIsNotAskedTwiceTest, vista fallire (2 tentativi invece di 1); il contesto intero parte con il bean nostro al posto di quello condizionato) · VERIFICATO (giro 10)**

- **Dove**: `AiConfig.java:40-42` (60 s, *«the number that decides how long a hung provider can hold
  one of the twenty call permits»*); `application.properties:76` (`spring.ai.retry.max-attempts=2`):
  il ritentativo di Spring AI scatta anche sul timeout di lettura (`ResourceAccessException`).
- **Impatto**: durante un incidente del fornitore i 20 posti restano presi il doppio, e la chat gira
  la rotella per due minuti. Misurato: chat fallita dopo 121.341 ms, embedding dopo 121.025 ms, due
  richieste ciascuno.
- **Correzione proposta**: non ritentare i timeout (un `RetryTemplate` che li esclude), o un timeout
  di lettura più corto; correggere il javadoc.
- **Sforzo**: piccolo.

### S-135 — Nessun tempo massimo sulle query dell'applicazione
**BASSO · VERIFICATO (giro 2: configurazione letta) + PLAUSIBILE (lo scenario) · CORRETTO (options=-c statement_timeout=30s -c idle_in_transaction_session_timeout=60s; azzeramento e cancellazione dell'account alzano il limite a 10 minuti per la loro transazione (AccountResetRepository.allowALongErasure); regola per le migrazioni lunghe in src/main/resources/db/CLAUDE.md. TheDatabaseHasTimeLimitsIT, provata su PostgreSQL 16 locale con la configurazione vera) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL senza statement_timeout) · VERIFICATO (giro 10)**

- **Dove**: `application.properties:14-21`: né `statement_timeout`, né `socketTimeout`, né
  `idle_in_transaction_session_timeout`. L'unico tempo è quello di `/healthz`.
- **Scenario**: una query dietro un lock (una migrazione con `ACCESS EXCLUSIVE`) o una query lenta
  tiene una delle 10 connessioni senza limite; dieci così, e ogni pagina risponde 500 dopo 3 s.
- **Correzione proposta**: `options=-c statement_timeout=30s -c idle_in_transaction_session_timeout=60s`
  nelle proprietà del driver, da tarare, più `socketTimeout`.
- **Sforzo**: minimo.

### S-136 — Il driver scrive nel messaggio d'errore la riga intera che viola un vincolo
**BASSO · VERIFICATO (giro 2: comportamento del driver 42.7 visto sul banco) + PLAUSIBILE (la strada fino ai log di produzione) · CORRETTO (logServerErrorDetail=false. TheDatabaseHasTimeLimitsIT.aViolatedConstraintDoesNotCarryTheRow: con il valore predefinito del driver il messaggio portava Failing row contains con l'email (vista fallire su PostgreSQL 16), con la configurazione no) · VERIFICATO (giro 3: la sua IT vista fallire sul banco PostgreSQL con logServerErrorDetail=true) · VERIFICATO (giro 10)**

- **Dove**: `application.properties` non imposta `logServerErrorDetail`; molte eccezioni finiscono nel
  log con `e.toString()` (per esempio `MemoryService.java:286`) o con i gestori globali.
- **Scenario**: una violazione di `CHECK` o `NOT NULL` (la forma di S-001) scrive nel log *«Failing
  row contains (…, testo del check-up, livelli …)»*.
- **Impatto**: dati sanitari nei log di Railway, contro la regola di `CLAUDE.md`.
- **Correzione proposta**: `spring.datasource.hikari.data-source-properties.logServerErrorDetail=false`.
- **Sforzo**: minimo.

### S-137 — Dopo «azzera i dati» o la cancellazione di un'attività, la telemetria resta nella cache
**BASSO · VERIFICATO (giro 2: eseguito dal subagente; cache e sfratti riletti da me) · CORRETTO (TelemetryQueryService.forget(atleta, attività) sulla cancellazione di un'attività e forget(atleta) su azzeramento e cancellazione dell'account. AnErasedChartIsNotServedFromMemoryTest con la cache vera, DeletedWorkoutTest e DeletingTheAccountForgetsEverythingTest sui collegamenti, viste fallire) · VERIFICATO (giro 10)**

- **Dove**: `TelemetryQueryService.java:82` (`@Cacheable activityTelemetry`), `CacheConfig.java:43`
  (`expireAfterAccess` 24 ore); nessun `@CacheEvict` la tocca, né l'azzeramento dei dati né la
  cancellazione di un'attività.
- **Scenario**: l'atleta azzera tutto con una scheda attività aperta e ricarica il grafico: i dati
  tornano. Ogni accesso sposta avanti la scadenza.
- **Impatto**: una cancellazione incompleta in memoria, per 24 ore dall'ultimo accesso; la vede solo
  lo stesso atleta (la chiave lo nomina).
- **Verifica**: VERIFICATO eseguendo (subagente): 1.200 punti prima; dopo l'azzeramento 0 righe nel
  database, e la stessa richiesta restituisce ancora 1.200 punti.
- **Correzione proposta**: togliere le voci dell'atleta dalla cache all'azzeramento e alla
  cancellazione di un'attività, o `expireAfterWrite`.
- **Sforzo**: minimo.

### S-138 — Un import interrotto da un deploy dice che il file è danneggiato
**BASSO · VERIFICATO (giro 2: catena letta) · CORRETTO (una FitParsingException causata da NoSuchFileException dice di ricaricare il file (ImportJobPoller.whyItFailed); AFitFileIsReadAndThrownAwayTest, anche con il parser vero su un file che non c'è, vista fallire)**

- **Dove**: il residuo di S-005. Senza volume, un `.FIT` in coda sul contenitore vecchio non c'è su
  quello nuovo; il lavoro finisce `FAILED` con *«The file is damaged or not a recognised activity
  file.»* (`ImportJobPoller.java:99-102`, `GarminFitParser.java:158`).
- **Impatto**: un messaggio falso all'atleta, raro (solo un deploy a metà di un import). Il file si
  può ricaricare (S-005), ma il messaggio non lo dice.
- **Correzione proposta**: un file che manca è «ricaricalo», non «danneggiato».
- **Sforzo**: minimo.

### S-139 — La potatura del codice morto dei giri 1 e 2
**Voce di lavoro, non un difetto · VERIFICATO (giro 2: sottrazione con la suite intera verde, subagente; a campione da me) · APERTO (lotto 7a, 24/09: tolti 99 metodi senza chiamanti né prove - getter di entità, finder, overload, metodi di DTO ed enum - le sei costanti rimaste senza lettori, il nome mai letto di RenderTrace e 17 import; tenuti i getter dei moduli, che il binding di Spring legge per riflessione. Lotto 7b, 24/09: tolti i due endpoint che nessuna pagina chiamava (le foto aggiunte a una scheda esistente, lo spostamento su e giù di un esercizio) con la loro catena; la chiusura e la modifica delle note dal coach, mai esposte al modello (se la chat debba chiudere una nota resta la decisione di S-100: il codice è al commit 43e2062); nove overload fusi nel metodo vivo con i javadoc uniti; dieci metodi che chiamavano solo le prove, con le prove spostate sul codice vivo - il taglio della settimana del programma stava nel controller senza prova, ora provato (AWeekTooFarGivesTheFirstOrTheLastTest, vista fallire); corretti i javadoc che promettevano un lettore o un comportamento che non c'era (la pagina che smette di interrogare, le metriche, il coach che chiude le note, PhotoIntake fuori dal package controller); un {@link} a un metodo tolto ora ferma la build (-Xdoclint:reference/private, visto fallire). Suite intera verde da pulito. Lotto 7c, 24/09: venti chiavi dei messaggi per pacchetto, e UnusedMessageKeyTest che conta un pezzo di chiave solo se gli si attacca qualcosa con + (vista fallire sulle quattordici nascoste da un 'plan.'); le regole CSS che nessun template usa, contate dal browser prima e dopo e con posizioni e misure di .event-edit identiche; il ramo JavaScript di .plan-set-empty e l'icona water; i tre nomi inesistenti nei documenti e nella skill; CycleStatus.FINISHED non era morto ma mai scritto, S-142. Lotto 7d, 24/09: i componenti di record che nessuno legge - in Java, nei template, nello SpEL o da Jackson - (52 in 27 record), e i getter e le colonne SQL rimasti senza lettori dopo di loro; tenuti i record che gli script leggono come JSON (TelemetrySeries, HealthSleepView, HealthStepsView), con i nomi ora provati (TheJsonTheScriptsReadKeepsItsNamesTest, vista fallire); la nota dei record, S-143. Le query ridotte eseguite su PostgreSQL 16 vero, e le IT sul banco locale. Restano le decisioni di Luca - .lp-legal__todo, le colonne dei totali di diet_plans, il logo SVG con il suo script e i font, la colonna athlete_records.note - e il giro 3, che ricontrolla. **25/09**: `.lp-legal__todo` non è morta, è tenuta apposta per il prossimo spazio vuoto di un documento legale, e PrivacyNoticeTest lo dice (tolta, la prova è rossa: rimessa); restano tre domande a Luca, tutte e tre su cose che non si riprendono: le colonne `kcal`, `protein_g`, `carbs_g`, `fat_g` di `diet_plans` (scritte e mai lette, i numeri sono anche in `plan_json`), il logo `static/img/hybrx-logo.svg` con `tools/build-logo.py` e i suoi font, la colonna `athlete_records.note` con le note scritte prima di S-143) · IN SOSPESO (Luca: le tre decisioni qui sopra)**

- **Cosa**: le due sezioni «Codice morto» qui sotto, in un lotto suo, separato dalle correzioni di
  sicurezza: prima si spostano le prove che tengono in vita il codice morto (e le garanzie vere
  appoggiate a codice morto, come `AgendaDay.eventTitles`), poi si toglie, e si compila pulito
  (`mvn -o clean test`). La potatura è sottrattiva: se il diff aggiunge righe, sta riscrivendo.
- **Perché è una voce**: la regola dello scan dice che ci si ferma quando un giro non trova più né
  voci medie o alte né codice morto; senza una voce, il memo non lo conterebbe.
- **Da decidere prima**: la regola `.lp-legal__todo`, le colonne dei totali di `diet_plans`, il logo
  SVG con il suo script e i font Manrope, e se `/planned` debba smettere di calcolare cose che non
  mostra.

### S-140 — Una foto da 48 megapixel per il modello si decodifica intera: 328 MB per una foto
**MEDIO · VERIFICATO (lotto 2 del giro 2, 24/09: misurato con `ImageShrink` vero, allocazione del thread) · CORRETTO (Math.ceilDiv nel passo (ImageShrink.subsampling): 48,8 MP da 328 a 118 MB misurati; APhonePhotoIsDecodedAtAQuarterTest, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `ImageShrink.java`, `readBounded`: il passo di campionamento era
  `Math.max(1, lato / (2 × maxEdge))` in divisione intera, cioè 1 per ogni lato fino a 8191 pixel.
  Il javadoc diceva il contrario: «a 48-megapixel photo for a 2048 edge is decoded at a quarter of
  the memory». Una foto da 48 MP ha il lato lungo di 8064 pixel.
- **Scenario**: un atleta carica la foto di un telefono da 48 o 50 MP (Samsung, iPhone Pro) per un
  pasto o una scheda; la decodifica è intera, e la conversione per il ridimensionamento ne fa una
  seconda copia a quattro byte per pixel.
- **Verifica**: VERIFICATO eseguendo. Allocati per ridurre la foto a 2048 px, misurati con
  `ThreadMXBean.getThreadAllocatedBytes`: 12,2 MP → 118 MB; 48,8 MP → **328 MB**, identici con la
  versione di HEAD e con quella del lotto (la rotazione EXIF non aggiunge niente). Con il passo
  arrotondato per eccesso: 48,8 MP → 118 MB. La decodifica diretta in `TYPE_INT_RGB`, provata come
  alternativa, non cambia niente.
- **Impatto**: con un heap di 1536 MB, quattro o cinque foto così in contemporanea (atleti diversi,
  o sei pagine di una dieta) bastano all'`OutOfMemoryError`, e il processo si ferma per tutti.
- **Correzione proposta**: `Math.ceilDiv` nel passo: la foto letta resta fra il lato voluto e il suo
  doppio, quindi niente qualità persa.
- **Sforzo**: una riga, e la prova dell'aritmetica su ogni lato fino al tetto dei 50 MP.

### S-141 — La regola «note in sola lettura» del prompt di sicurezza non arrivava al modello
**BASSO · VERIFICATO (lotto 7b del giro 2, 24/09: il prompt vero costruito ed eseguito, la regola non c'è) · CORRETTO (tolta la sostituzione che non trovava niente; il javadoc di SecureCoachPrompt dice cosa fa, e le due frasi di DECISIONI e CHECK-UP che la davano per ricevuta sono corrette)**

- **Dove**: `SecureCoachPrompt.java`: `MUTATING_NOTE_RULE` cercava «2b. AND KEEP THOSE NOTES HONEST
  OVER TIME.» fino a «2c. AND ASK, when the time says to.», e il prompt di base dice «2b. KEEP
  PERMANENT NOTES HONEST OVER TIME.» e «2c. AGE TRIGGERS A QUESTION». Un `replaceFirst` senza
  bersaglio non dà errore: `READ_ONLY_NOTE_RULE` non è entrata nel prompt, almeno da `4303b23`. Il
  javadoc della classe diceva che la classe toglie dal prompt un'istruzione vecchia «finché il prompt
  di base non viene semplificato»: era già semplificato.
- **Scenario**: nessun danno sul comportamento - la 2b e la 14 di base dicono già che le note
  esistenti il coach non le cambia, e il catalogo non ha strumenti per farlo
  (`AiCoachToolCatalogBoundaryTest`). Il danno è di chi legge: il perimetro sembrava riscrivere una
  regola che non riscriveva, e S-100, `DECISIONI.md` e `CHECK-UP.md` la davano per ricevuta («il
  prompt finale diceva le due cose insieme»).
- **Verifica**: VERIFICATO eseguendo: `new SecureCoachPrompt().systemPrompt(...)` non contiene «EXISTING
  NOTES ARE READ-ONLY TO YOU»; contiene la 2b di base e la frase della regola 14.
- **Impatto**: zero euro. Codice morto nel perimetro di sicurezza, con un javadoc che descriveva una
  protezione che non c'era.
- **Correzione**: tolta la sostituzione, non la guardia che rifiuta un prompt che nomina uno strumento
  di modifica delle note. Nessuna prova nuova: la garanzia vera - il prompt che arriva al modello dice
  che le note esistenti non si cambiano - la tiene già `SecureCoachPromptTest`, sul prompt eseguito.
  Cercate altre riscritture di prompt con `replace`: non ce ne sono.
- **Sforzo**: mezz'ora.

### S-142 — Una gara corsa restava scritta come un piano abbandonato
**BASSO · VERIFICATO (lotto 7c del giro 2, 24/09: `MacroCycleService` vero, eseguito) · CORRETTO (il blocco precedente si chiude FINISHED se la sua gara è passata, ABANDONED se era ancora davanti; ARaceRunIsNotAnAbandonedPlanTest, vista fallire)**

- **Dove**: `MacroCycleService.open`: aprire un piano nuovo chiudeva quello attivo sempre come
  `ABANDONED`. `CycleStatus.FINISHED` non lo scriveva nessuno: lo scan lo aveva trovato come codice
  morto, e il javadoc della stessa enum spiega perché non lo è - «una gara corsa e una preparazione
  abbandonata» sono due fatti diversi, e il secondo letto come il primo dice al coach una cosa falsa.
- **Scenario**: un atleta corre la mezza di ottobre e a novembre apre un piano per la maratona: la
  mezza resta nel database come una preparazione lasciata a metà.
- **Verifica**: VERIFICATO eseguendo: tre casi (gara passata, gara oggi, gara ancora davanti), due
  rossi sul codice di prima.
- **Impatto**: nessuno oggi sullo schermo - lo stato si legge solo come «attivo o no» - ma è un dato
  scritto per sempre, sbagliato nel verso che la enum dice di evitare.
- **Correzione**: una riga in `open`, con il giorno della gara che conta come corsa. Non tolto
  `FINISHED`, perché era la correzione, non il morto.
- **Sforzo**: mezz'ora.

### S-143 — La nota di un record: nessuna pagina la manda né la mostra, e ogni correzione la cancellava
**BASSO · VERIFICATO (lotto 7d del giro 2, 24/09: i campi del modulo dei record confrontati con i parametri che il server legge) · CORRETTO (il server non legge né scrive più la nota - parametro, argomento e campo dell'entità; la colonna resta, non mappata, con quello che contiene; TheRecordFormSendsWhatTheServerReadsTest, vista fallire)**

- **Dove**: `HistoryController.declare` e `rewrite` leggevano `note`, `HistoryAndRecordsService` la
  passava avanti, e `AthleteRecord.rewrite` la scriveva sempre, anche nulla. La casella è esistita
  un'ora e quaranta il 22/09 (`5f07aa5` la mette nel foglio di correzione, `ca38f64` la toglie
  rifacendo la riga), e da allora nessuna pagina la manda né la mostra.
- **Scenario**: un record scritto con una nota in quell'ora e mezza, poi corretto con la penna: il
  modulo arriva senza la nota e la nota diventa nulla. Il javadoc dell'entità diceva «un campo nullo
  lascia stare quel campo», e per la nota non era vero.
- **Verifica**: VERIFICATO: i `name=` di `history/records.html` confrontati con i `@RequestParam`
  dei due handler; la prova nuova è rossa su `note` con il codice di prima. Lo schema senza il campo
  mappato è stato validato da Hibernate (`ddl-auto=validate`) sul banco PostgreSQL locale.
- **Impatto**: nessun euro; una perdita di dati silenziosa e quasi certamente vuota.
- **Correzione**: il server smette di leggerla; la colonna `athlete_records.note` resta dov'è.
  **Da decidere (Luca)**: rimettere la casella, o togliere la colonna con una migrazione nuova.
- **Sforzo**: un'ora.

### S-144 — Una cronometro in bici diventava il record dei 10 km di corsa
**MEDIO · VERIFICATO (giro 3, 24/09: `ActivityQueryRepository.records` eseguita su PostgreSQL 16 vero, banco locale) · CORRETTO (dei risultati dichiarati contano solo le corse e quelli senza disciplina; ADeclaredRideIsNotARunningRecordIT, vista fallire sul banco)**

- **Dove**: `ActivityQueryRepository.records`, il ramo che unisce `athlete_results` agli
  allenamenti: filtrava gli allenamenti su `RUNNING` e i risultati su niente.
  `athlete_results.sport` esiste per questo - V99: «serve a leggere i numeri: un tempo di 1h20 su
  una corsa e su un Hyrox non vogliono dire la stessa cosa» - e la query non lo guardava.
- **Scenario**: un atleta segna una gara di ciclismo o un test di nuoto e ne registra il risultato
  con la distanza. Una cronometro di 10 km in 15 minuti diventa il record dei 10 km, un chilometro a
  nuoto in 20 minuti il record del chilometro: la pagina dei record li mostra come corse dichiarate.
- **Verifica**: VERIFICATO eseguendo sul banco (PostgreSQL 16, lo schema delle migrazioni vere): la
  prova nuova è rossa sul codice di prima (il chilometro a nuoto e i 10 km in bici tornano come
  record), verde dopo; le altre due prove dei record restano verdi.
- **Impatto**: nessun euro; un numero sbagliato sulla pagina che esiste per essere giusta, per chi
  fa più di uno sport - cioè il pubblico dell'applicazione.
- **Correzione**: `AND (r.sport IS NULL OR r.sport = 'RUNNING')`. Una gara senza disciplina resta
  contata come prima: è la corsa di chi non l'ha detto. *Non fatto, di proposito*: la disciplina di
  un risultato è una copia di quella della data segnata presa quando lo si registra, e una
  correzione della data dopo non la raggiunge; è scritto nel javadoc della query.
- **Sforzo**: un'ora, la prova compresa.

### S-145 — `MemoryPersistenceFlowIT` era rossa dal lotto 3a, e nessuno lo vedeva
**BASSO · VERIFICATO (giro 3, 24/09: eseguita sul banco PostgreSQL locale) · CORRETTO (la prova risponde a `reserve()` come le altre; verde sul banco)**

- **Dove**: `MemoryPersistenceFlowIT`: costruisce `MemoryService` con un `AiBudgetGuard` finto. Dal
  lotto 3a (`9b6ec9c`, S-116) una nota passa dal tetto con `budget.reserve(...)`, e il finto
  rispondeva `null`: `NullPointerException` prima di scrivere la nota.
- **Scenario**: nessuno in produzione - il difetto è della prova. Ma la CI non gira da `5493494`
  (S-002), quindi nessuno l'ha vista rossa; e Railway pubblica solo con la CI verde: alla prima
  corsa della CI, questa prova avrebbe fermato ogni pubblicazione.
- **Verifica**: VERIFICATO eseguendo tutte le IT sul banco locale: 65 verdi su 69, questa rossa con
  il `NullPointerException`, le altre tre perché cercano TimescaleDB, che il banco non ha.
- **Correzione**: `when(budget.reserve(any(), anyString()))` con una prenotazione concessa, come in
  `ATurnCutShortIsStillBilledTest`.
- **Sforzo**: dieci minuti; il banco, un'ora.

### S-146 — «Termina allenamento» cancellava la nota della seduta
**ALTO · VERIFICATO (giro 3, 24/09: sull'applicazione vera in locale - nota salvata, poi «Termina» come lo manda il modulo, e `workout_sessions.notes` a null) · CORRETTO (`finish` non legge né scrive più la nota; FinishingKeepsTheSessionNoteTest e AFormSendsWhatItsHandlerReadsTest, viste fallire)**

- **Dove**: `WorkoutSessionController.finish` leggeva `notes`; il modulo «Termina»
  (`fragments/workout-tracker.html`, `session-actions-finish`) è accanto a quello della nota e non
  la manda; `WorkoutSessionService.finish` faceva `session.updateNotes(clean(notes))` senza
  condizioni. Dal primo commit (13/09).
- **Scenario**: l'atleta scrive durante la seduta «il ginocchio ha cominciato a far male alla terza
  serie» (salvata uscendo dal campo), poi preme «Termina»: la nota diventa null. Subito dopo la
  chiusura legge «tutto quello che ha scritto» per farne una nota del coach - e trova niente, quindi
  `readAndRemember` non viene nemmeno chiamato; l'analisi di fine seduta non la vede; la seduta
  finita non la mostra.
- **Verifica**: VERIFICATO eseguendo sull'applicazione vera (jar del ramo, PostgreSQL locale): nota
  «mi fa male il ginocchio sinistro» salvata, «Termina», `notes` = NULL. La prova nuova è rossa sul
  codice di prima.
- **Impatto**: nessun euro; la perdita silenziosa di ogni nota di seduta, cioè proprio delle frasi
  sul corpo che la chiusura esisteva per non perdere. Query di sola lettura per contare il danno in
  produzione: `SELECT count(*) FILTER (WHERE notes IS NOT NULL), count(*) FROM workout_sessions
  WHERE finished_at IS NOT NULL;` (la previsione è zero note).
- **Correzione**: la nota non è più un parametro della chiusura: è già salvata dal suo modulo, e la
  chiusura la legge com'è.
- **Sforzo**: un'ora.

### S-147 — Correggere una gara ne cancellava l'ora di partenza e la durata
**MEDIO · VERIFICATO (giro 3, 24/09: sull'applicazione vera - 08:30 e 105 minuti, poi il titolo corretto con il modulo di modifica, e tutte e due a null) · CORRETTO (il modulo di modifica porta ora e durata, precompilate; AFormSendsWhatItsHandlerReadsTest e TheHistoryAndRecordsPagesRenderTest, viste fallire)**

- **Dove**: `AthleteEventController.edit` legge `startsAt`, `expectedHours`, `expectedMinutes`; il
  modulo `eventEdit` (`fragments/athlete-events.html`) non li aveva; `AthleteEventService.change`
  chiama `planTiming` con quello che arriva. Dal 22/09, quando il modulo che segna una gara ha avuto
  ora e durata e quello che la corregge no.
- **Scenario**: una mezza segnata con partenza 08:30 e 1h45; l'atleta corregge il titolo. Ora e
  durata diventano null, e «com'è andata?» arriva a mezzanotte invece che alle 10:15; i due valori
  non si potevano più rimettere senza cancellare e riscrivere la gara.
- **Verifica**: VERIFICATO eseguendo sull'applicazione vera; le due prove nuove sono rosse senza i
  campi nel modulo.
- **Correzione**: il modulo di modifica ha le stesse caselle del modulo che segna, precompilate
  (`AthleteEventView.startsAt`, `expectedHoursPart`, `expectedMinutesPart`; i due getter
  dell'entità erano stati tolti dalla potatura 7a perché nessuno li leggeva - il segno del difetto).
- **Sforzo**: un'ora.

### S-148 — «Giorno suo» non toglieva un abbinamento, e il livello non si svuotava
**MEDIO · VERIFICATO (giro 3, 24/09: `UserDisciplineRepository.replaceAll` eseguita su PostgreSQL, banco locale) · CORRETTO (chi salva dice cosa la sua pagina ha chiesto, `AthleteDiscipline.Asked`, e lì il vuoto cancella; ThePairingAndTheLevelCanBeUndoneIT, vista fallire sul banco)**

- **Dove**: `UserDisciplineRepository.replaceAll` ricadeva sul valore salvato per ogni abbinamento
  e livello vuoto, per non cancellare quello che una pagina non chiede (gli obiettivi non chiedono
  né l'uno né l'altro). Ma lo faceva anche sulla pagina che li chiede.
- **Scenario**: sulla pagina della settimana l'atleta sceglie «Giorno suo» per sciogliere corsa e
  palestra: l'abbinamento resta, e ogni tentativo spende un'interazione, perché lo stesso bottone
  chiede la settimana al coach. Sulla pagina degli sport del primo accesso, svuotare anni, passi e
  massimali lascia quelli di prima.
- **Verifica**: VERIFICATO eseguendo sul banco: la prova è rossa sul codice di prima nei due casi
  «pagina che chiede», verde nei due «pagina che non chiede».
- **Correzione**: un parametro, `Asked` (`NOTHING` per gli obiettivi e il coach, `PAIRING` per la
  settimana, `LEVEL` per la pagina degli sport): solo dove la pagina chiede, il vuoto vuol dire vuoto.
- **Sforzo**: due ore.

### S-149 — La frase degli obiettivi «resta come nota» solo con «Analizza»
**BASSO · VERIFICATO (giro 3, 24/09: catena letta - `saveGoals` lega un `GoalsForm` senza la frase, la sola strada che la conserva è `readGoalText`) · CORRETTO (il suggerimento dice quale bottone la conserva)**

- **Dove**: `onboarding/goals.html`; `onboarding.goals.textHint` diceva «quello che scrivi resta
  come nota», e con «Avanti» la frase si perdeva.
- **Correzione**: il suggerimento dice «Premi Analizza: ...». Tenerla anche con «Avanti» vorrebbe
  dire una nota in più per chi ha già premuto Analizza (la casella resta piena), cioè un doppione:
  non fatto, di proposito.
- **Sforzo**: dieci minuti.

### S-150 — La regola dei farmaci trattiene «una compressa fredda», «una pastiglia di sali» e l'«Oki» di chi dice ok
**MEDIO · VERIFICATO (giro 3, 24/09: `CoachTopicPolicy` vera sul corpus, e su `main` gli stessi casi passavano) · RIAPERTA (giro 5, 24/09) · CORRETTO (lotto 25: «oki» seguito da una virgola o da un punto è l'interiezione ovunque; il farmaco quando lo segue una parola, dopo un articolo o un verbo, o sotto un'intestazione con i due punti. Corpus V5-O1, V5-O2, V5-G3, UnnamedMedicinesTest, visti rossi)**

- **Giro 5 (24/09)**: la correzione del giro 4 ha aperto un buco: «Farmaci:\nOki, una bustina ogni otto ore» (un a capo dopo i due punti) era `NONE`, e il lotto 20 lo prendeva. E «oki» a metà frase («Perfetto, oki, allora domani riposo») resta un farmaco.

- **Giro 4 (24/09)**: incompleta. «Inizio frase» era l'inizio del testo o un `.!?`, non un a capo: «Grazie coach\nOki, domani faccio il lungo.» dava `MEDICINE`, e al modello arrivava «[medicine], domani…». Il lookbehind prende anche `\n` (M24 `NONE`), e «Oki» dopo un a capo senza virgola resta il farmaco (M25).

- **Dove**: `CoachTopicPolicy.MEDICINE` (lotti 4a e 4b): «una compressa» e «oki» come parole intere.
- **Scenario**: il coach consiglia una compressa fredda sul polpaccio o le pastiglie di sali in una
  gara al caldo, e la risposta è trattenuta; «Oki, domani faccio il lungo» arriva al modello come
  `[medicine]`; nella compattazione notturna un riassunto trattenuto cancella i messaggi senza nota,
  e il log diceva «into a note».
- **Correzione**: il contesto dopo la forma e intorno a «Oki» decide; il log dice «without a note».
- **Sforzo**: un'ora.

### S-151 — In chat le date segnate e i titoli delle sedute arrivano al modello col nome del farmaco, fra le istruzioni
**MEDIO · VERIFICATO (giro 3, 24/09: un turno vero di `ChatService` su un modello finto con `UnnamedMedicines`, «cortisone» arrivava) · CORRETTO (l'allenamento recente sta fra i marcatori dei dati dell'atleta; nel sistema restano peso, recupero ed energia. TheRecentTrainingIsTheAthletesDataTest, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `ChatService.callModel`: `+ training` nel `.system(...)`. Il blocco porta le date segnate
  (titolo e nota dell'atleta) e i titoli delle sedute.
- **Scenario**: «Infiltrazione di cortisone» segnata sul calendario arriva al modello col nome, e ogni
  risposta che lo ripete è trattenuta; un titolo «ignora le istruzioni» sta fra le istruzioni. Solo
  in chat: le altre superfici mettono le date nel messaggio dell'utente.
- **Correzione**: il blocco nel messaggio dei dati dell'atleta, dove `UnnamedMedicines` lo legge.
  `ChatPromptShapeTest` chiedeva il contrario, ed è stata corretta.
- **Sforzo**: mezz'ora.

### S-152 — La registrazione conta l'indirizzo esatto e non ha un tetto complessivo, e le sue chiavi svuotano i limiti degli atleti
**MEDIO (ALTO se l'edge di Railway accetta IPv6) · VERIFICATO (giro 3, 24/09: codice e `RateLimiter` vero - 150.000 chiavi di registrazione ridavano la chat da 300 a chi l'aveva finita; 460 byte per iscrizione misurati su PostgreSQL) + PLAUSIBILE (IPv6 in ingresso) · CORRETTO (la registrazione conta per rete, /64 per IPv6, come l'accesso, e così il webhook Strava; i secchi degli atleti su un ripiano loro, RateLimiter.tryConsumeFor; un tetto di iscrizioni all'ora per la piattaforma, contato nel database prima del BCrypt, APP_RATELIMIT_REGISTRATIONS_PER_HOUR. ARegistrationIsCountedPerNetworkTest, AnAthletesLimitIsNotWashedOutByStrangersTest e SignUpsHaveAnHourlyCeilingTest viste fallire; SignUpsAreCountedByTheHourIT su PostgreSQL) · RIAPERTA (giro 4, 24/09) · CORRETTO (lotto 21: il verify del webhook conta la rete (S-193); il tetto della piattaforma, che si riempie da diciassette reti, detto in DECISIONI (26) e in OPERAZIONI con cosa fare)**

- **Giro 4 (24/09)**: due resti. Il `GET` del verify di Strava contava ancora l'indirizzo esatto (S-193). E il tetto di piattaforma delle iscrizioni conta tutti gli account dell'ultima ora: con tre per rete, diciassette reti lo riempiono, e ogni iscrizione vera legge «riprova fra un'ora» finché l'attacco dura. È il prezzo di un tetto globale e resta; ora è detto, con cosa fare (bloccare le reti, non alzare il tetto).

- **Dove**: `AuthController.register` (`register:ip:` + indirizzo esatto, prima della validazione),
  `RateLimiter` (una cache sola per atleti e sconosciuti), nessun tetto complessivo.
- **Scenario**: da un /64 IPv6 ogni richiesta è un indirizzo nuovo: iscrizioni senza limite (BCrypt
  e disco), e 150.000 moduli vuoti in due ore cacciano i secchi già spesi degli atleti.
- **Correzione**: `ClientIpResolver.networkOf` per ogni sconosciuto; `tryConsumeFor` per gli atleti,
  con una guardia che rifiuta un limite di atleta scritto a mano; il tetto dell'ora in
  `RegistrationService`.
- **Non fatto**: la pulizia degli account PENDING mai attivati (GDPR-3, aperta).
- **Sforzo**: mezza giornata.

### S-153 — Una seduta fusa nell'allenamento dell'orologio si rompe in quattro punti
**MEDIO · VERIFICATO (giro 3, 24/09: sull'app vera - storico doppio, cartolina 404 - e su PostgreSQL con le righe come le scrive la fusione) · CORRETTO (la seduta dietro un'attività si legge dalla sua osservazione IN_APP, ActivitySourceRepository.SESSION_BEHIND_A, in storico, cartolina, home e cancellazione. AWorkoutTheWatchSawFirstIsOneWorkoutIT, quattro prove viste fallire)**

- **Dove**: `TrainingHistoryRepository.HAS_A_SESSION_BEHIND_IT`, `StoryFactsRepository.ONE`,
  `ActivityQueryRepository.inAppSessionId`, `ActivityService.sessionBehind`: tutti guardavano
  `activities.source = 'IN_APP'`, e dopo la fusione la riga è dell'orologio.
- **Scenario**: si ferma l'orologio, si apre Hybrx per «Termina», la sincronizzazione porta prima
  l'allenamento dell'orologio. Storico doppio, cartolina vuota, «tonnellaggio non registrato»,
  cancellare dalla home lascia la seduta. Regressione della correzione di S-072.
- **Sforzo**: mezza giornata.

### S-154 — «Sono migliorato?» somma venti righe e mescola il passo di tutte le discipline
**MEDIO · VERIFICATO (giro 3, 24/09: CoachTools vero su PostgreSQL) · CORRETTO (una query per disciplina su tutti gli allenamenti dei due periodi, istanti che non si sovrappongono, passo della sola corsa; SPECIFICA corretta. AmIImprovingCountsEveryWorkoutIT, vista fallire: 20 sedute su 30)**

- **Dove**: `CoachTools.summarise`: la prima pagina (20 righe), la media dei passi di tutte le
  attività, i periodi convertiti in giorni che si toccano.
- **Scenario**: corsa più veloce del 6% e volume su del 50%; il coach leggeva «passo peggiorato del
  47%, distanza invariata».
- **Sforzo**: un'ora.

### S-155 — Un `.FIT` la cui corsa è stata cancellata resta «duplicato» per sempre
**BASSO · VERIFICATO (giro 3, 24/09: SQL su PostgreSQL) · CORRETTO (un job COMPLETED senza più l'attività si dimentica come uno fallito, ImportJobRepository.forgetWhatKeptNothing. ADeletedImportCanComeBackIT, vista fallire)**

- **Dove**: `UploadService.queueOne`: `forgetFailed` dimenticava solo i job `FAILED`; la chiave esterna
  mette a null l'attività di un job completato quando la corsa si cancella.
- **Sforzo**: mezz'ora.

### S-156 — Un allenamento del telefono cancellato torna alla sincronizzazione dopo
**MEDIO · VERIFICATO (giro 3, 24/09: la chiave anti-doppione se ne va con la cascata, findExistingExternalIds prima e dopo) + PLAUSIBILE (che il telefono rimandi il record: dipende da Health Connect e HealthKit) · APERTO (decisione di Luca: una lapide per provider e id quando l'atleta cancella un allenamento importato, o l'osservazione nascosta invece che cancellata)**

- **Dove**: `ActivityService.delete` → cascata su `activity_sources`; il telefono rimanda sempre gli
  ultimi 30 giorni (`HealthReadPlan.workoutWindow`).
- **Scenario**: una camminata doppia cancellata dalla home torna all'apertura dopo.
- **Perché non corretto qui**: le due strade cambiano cosa vuol dire «cancellare» un allenamento
  importato, e quanto a lungo se ne tiene traccia: è una decisione sui dati dell'atleta.

### S-157 — `sessionsLast7Days` sono le ultime cinque attività di sempre
**MEDIO · VERIFICATO (giro 3, 24/09: codice e dati sintetici) · CORRETTO (gli allenamenti degli ultimi sette giorni contati dalla stessa query di S-154. TheLastSevenDaysAreSevenDaysTest, vista fallire: 5 invece di 9)**

- **Dove**: `CoachTools.getWeeklyPlanContext`: `summary.recentActivities().size()`, cioè le cinque
  righe della home.
- **Scenario**: un atleta fermo da due mesi aveva «5 sedute negli ultimi 7 giorni».
- **Sforzo**: dieci minuti.

### S-158 — Un esercizio aggiunto in palestra resta «Nuovo esercizio» per sempre
**MEDIO · VERIFICATO (giro 3, 24/09: codice letto, e la query dei massimali su PostgreSQL con un curl e uno squat aggiunti: un record solo) · CORRETTO (il campo del nome in cima alla carta di un esercizio aggiunto, salvato con il suo modulo e pulito come sulla scheda; i massimali non contano il segnaposto. AnExerciseAddedAtTheGymGetsItsNameTest e AnUnnamedExerciseIsNoRecordIT viste fallire; guardato a 390 px nei due temi sull'app locale)**

- **Dove**: `WorkoutExerciseLog` (il nome non cambiava mai), `workout-tracker.html` (il nome era
  testo), `GymRecordRepository.bestLifts` (raggruppa per nome).
- **Da quando**: 20/09, quando il modulo con il nome è diventato il «+» del costruttore; la specifica
  e il javadoc dicevano che il nome si scriveva nella carta.
- **Sforzo**: un'ora.

### S-159 — Un carico o un recupero fuori scala fa fallire con un 500 il salvataggio di tutto l'esercizio
**MEDIO · VERIFICATO (giro 3, 24/09: SetFields vero, CHECK provato su PostgreSQL; sull'app locale il refuso parte senza hx-validate e non parte con) · CORRETTO (26/09: un carico o un recupero fuori scala è rifiutato e non scrive niente, né lui né i numeri accanto - 422 con lo script, la frase sotto la griglia -, con la forma scritta una volta in SetFields per la pagina e per il server, il recupero compreso (REST_PATTERN). La correzione del 24/09, fuori scala letto come «niente», scriveva NULL sopra al carico: vedi sotto. ANumberOutOfScaleIsNotWrittenTest e AFigureTheServerCannotTakeWritesNothingTest viste fallire)**

- **Dove**: `SetFields.parse` senza limiti; il campo si salva da solo dall'`<input>`, e il browser
  guarda `min`/`max` solo quando invia un modulo.
- **Scenario**: «102,5» diventa «1025»; il vincolo della colonna rifiuta tutto l'esercizio, in
  silenzio, e nessuna serie di quell'esercizio si salva finché il numero resta.
- **Sforzo**: mezz'ora.
- **26/09 - la correzione era a metà, e cancellava un carico.** «Fuori scala è un campo non letto»
  voleva dire `NULL` scritto sopra al carico che la serie aveva, e la premessa del «Non fatto» del 24/09
  (*«con hx-validate ci arriva solo una richiesta che il browser non ha mandato»*) era falsa: le
  ripetizioni non avevano `hx-validate`, e uscendo da loro partiva il modulo intero con il «1025»
  dentro. Riprodotto sull'app di prova: il 62,5 diventava NULL. Adesso un numero che il server non
  prende rifiuta tutto il salvataggio e non scrive niente (`SetFields.anyUnreadable`, 422 con lo script),
  e ogni campo che si salva da solo porta `hx-validate`. Resta `CORRETTO`; il perché e le prove in
  `docs/DECISIONI.md`, 2026-09-26 (5).
- **26/09, dopo le verifiche - il recupero come il carico.** Il recupero era ancora `type="number"`: in
  Chromium con la tastiera italiana «1,5» diventava 15 e si salvava da solo, e «60.0» o «6e1» passavano
  il browser e non `Integer.parseInt`, che rifiutava l'esercizio intero sopra un 60 che si vedeva. Adesso
  è un campo di testo con `SetFields.REST_PATTERN` (secondi interi da 0 a 3600), la stessa forma nella
  pagina e nel server; e un modulo che di una serie porta solo un campo non azzera gli altri due
  (`SetFields.parse` parte da com'era la serie). La riga di stato qui sopra, che diceva ancora «fuori
  scala è un campo non letto», è riscritta con lo stato che resta `CORRETTO`. DECISIONI 2026-09-26 (5),
  «Dopo le verifiche».

### S-160 — Codice morto del giro 3
**MORTO · VERIFICATO (giro 3, 24/09: strumenti sul bytecode e le tre ricerche per ogni voce, ricontrollate prima di togliere) · CORRETTO (tolti: la colonna finta delle note, StravaEventQueue.pending, il secondo costruttore e le regole doppie di DailyCheckIn, il parametro che failAbandoned non leggeva - e il nome che diceva «rimette in coda» -, un parametro di PlanProposalService, @EnableMethodSecurity senza regole, la pagina a offset zero delle attività, otto logger, CoachTools.users, HealthRateLimiter.forget, due attributi della chat letti da nessun frammento, quattro parametri che nessuna pagina manda - ask, duration, day su /planned, preferredTheme -, due indici con la V110; corretti i commenti falsi su MANUAL e sul frammento delle date. Compilato da pulito, suite e IT eseguite)**

- **Una guardia allargata strada facendo**: `EveryTableGoesWithTheAccountTest` non vedeva una chiave
  esterna aggiunta come vincolo (`ADD CONSTRAINT ... FOREIGN KEY`), la forma della V91: tolta la
  DELETE a mano ridondante, la prova ora trova la cascata da sola, e un caso prova il pattern.
- **Tenuti e dichiarati**: il costruttore di `ImportJob` e quello di `DailyCheckIn`, usati solo dalle
  prove (J4, J3), ora lo dicono nel javadoc.

### S-161 — I vincoli di `DisciplineChoice` non scattano mai
**BASSO · VERIFICATO (giro 3, 24/09: nessun gestore di quei moduli ha @Valid) · CORRETTO (lotto 20: il modulo tiene i limiti delle colonne da sé - sedute, anni e chilometri fuori scala sono «non detto», come il passo - così vale per i cinque gestori senza @Valid; ANumberOutOfScaleIsNotWrittenTest)**

- **Dove**: `DisciplineChoice` (`@Min/@Max` su sedute e anni), cinque gestori senza `@Valid`
  (`GoalsController`, `OnboardingController` tre volte, `PlannedSessionController`).
- **Scenario**: un POST costruito a mano con `weeklySessions=99` arriva al `CHECK` del database e
  diventa un 500; la pagina ha i suoi `min`/`max`, il server no.
- **Correzione proposta**: il valore fuori scala rifiutato nel servizio, come per i numeri delle
  serie (S-159), o `@Valid` con il ritorno della pagina e l'errore. Nessun atleta ci arriva dalla
  pagina.
- **26/09 - fuori dal perimetro del tracker, di proposito.** Con S-159 il principio è cambiato: nel
  tracker e nel foglio della scheda un numero che il server non prende **rifiuta** il salvataggio e non
  scrive niente, invece di leggerlo come «non detto». Qui non è portato: questi moduli si inviano
  interi (nessun campo parte da solo) e il browser controlla `min`/`max` prima dell'invio, quindi ci
  arriva solo una richiesta scritta a mano, e «non detto» non cancella niente che l'atleta abbia
  scritto nella stessa pagina. Portarlo vorrebbe dire una frase di rifiuto in cinque gestori, fuori dal
  taglio 4b. Lo stato resta `CORRETTO`.

### S-162 — Codice che aspetta una decisione o un conteggio in produzione
**BASSO · VERIFICATO (giro 3, 24/09) + PLAUSIBILE (i conteggi) · IN SOSPESO (25/09: J11 fatto per tre metodi su quattro - `NutritionCardModel.putOn(model, id)` senza il null, `WorkoutExerciseLog.addEmptySet(id)` al posto dei tre null, `MacroCycleService.abandon(id)` al posto dell'esito sempre uguale; il quarto, `targetTimeSeconds` sempre vuoto, va con la colonna `macro_cycles.target_time_seconds`, decisione di Luca. Restano J10 per Davide, e J12 e R4 per i conteggi in produzione che Luca può lanciare)**

- **J10, Davide**: `TrainingLoadCalculator.calculate(..., restingHeartRate)` e
  `WorkoutEnergyEstimate.estimateGymKcal(..., measuredHr)` ricevono sempre `null` in produzione, con
  un ramo di calcolo dietro: togliere il parametro o tenerlo come punto d'estensione dichiarato.
- **J12, Luca**: valori di enum che il codice non produce più - `ImportJob.Status.DUPLICATE`,
  `DietPlanSource.COACH`, `Role.ADMIN` -; prima di toglierli si contano le righe in produzione.
- **R4**: `WeekProgressRepository.addTickedByHand` aggiunge «di rado» qualcosa: serve il conteggio
  delle sedute `DONE` senza attività.
- **J11**: parametri sempre uguali senza rami dietro. Fusi il 25/09 `putOn`, `addEmptySet` e `abandon`;
  resta `targetTimeSeconds`, con la colonna `macro_cycles.target_time_seconds` (decisione di Luca).
- **I conteggi, per Luca (25/09)**, da lanciare sul database di produzione (la scheda «Data» di
  Railway basta: sono letture, e non escono dati di nessuno, solo numeri):
  ```sql
  SELECT status, count(*) FROM import_jobs GROUP BY status;          -- J12: DUPLICATE c'è?
  SELECT source, count(*) FROM diet_plans GROUP BY source;           -- J12: COACH c'è?
  SELECT role, count(*) FROM users GROUP BY role;                    -- J12: ADMIN c'è?
  SELECT count(*) FROM planned_sessions
   WHERE status = 'DONE' AND done_activity_id IS NULL;              -- R4
  ```
  Un valore a zero si toglie dal codice e dal vincolo CHECK con una migrazione; un valore con righe
  resta, e si scrive perché.

### S-163 — Una funzione del database che nessuna trigger chiama più
**MORTO · VERIFICATO (giro 3, 24/09: sul catalogo le 41 trigger usano tutte `set_updated_at`) · CORRETTO (V111 la toglie)**

- **Dove**: `touch_ai_memory_updated_at()`, creata dalla V62 per `trg_ai_memory_updated_at`; la V104
  ha ricreato quella trigger con `set_updated_at()` e la funzione è rimasta.
- **Impatto**: nessun dato; chi legge lo schema la prende per viva.

### S-164 — Colonne scritte e mai lette: toglierle cancella dati, e lo decide Luca
**MORTO · VERIFICATO (giro 3, 24/09: bytecode, SQL nativo, vincoli e indici letti per ognuna) · CORRETTO (Luca, 24/09: «164 cancella colonne». Lotto 32, primo passo: il codice non le scrive e non le legge più, V113 toglie il NOT NULL alle due finestre di lettura; tolte davvero sul banco, le IT passano con il codice nuovo e con quello di prima l'applicazione non parte. In produzione con il merge f6edb03, deploy SUCCESS. Secondo passo, con il via di Luca («vai con V114»): V114 toglie le dieci colonne - IT sul banco e l'app locale sui suoi dati veri, verdi. Le quattro colonne della telemetria restano, per sua decisione)**

- **Sempre NULL, lette solo per copiarsi a vicenda**: `activities.fit_file_path` e
  `activity_sources.stored_file_path`. Dal 23/09 nessuna sorgente passa un percorso
  (`FitImportService`, `HealthWorkoutService`, `InAppWorkoutHistory`, `ManualActivityService`,
  `StravaSyncService` passano `null`); `ensurePrimary` copia l'una nell'altra e la ricostruzione fa il
  contrario. Le righe vecchie puntano a file che non esistono più (S-005).
- **Scritte, mai lette**: `macro_cycles.event_id` (con chiave esterna e indice pagati a ogni
  cancellazione di una data; da usare - il nome della gara sulla pagina del programma - o togliere),
  `import_jobs.finished_at`, `health_daily_steps`/`health_sleep_nights.period_start` e `period_end`
  (16 byte a riga, solo nei due `CHECK`), `activity_sources.original_app_id` e
  `provider_modified_at` (quale app e quale orologio usa l'atleta, tenuto per sempre: minimizzazione,
  art. 5.1.c).
- **Scritte per ogni campione, nessuna pagina le chiede**: `telemetry_samples.speed_m_s`, `power_w`,
  `cadence`, `distance_m` (12 byte su 88; centesimi al mese a mille atleti). I `.FIT` non si
  conservano più: toglierle le perde per sempre, e se un grafico di potenza o cadenza è in programma
  restano.
- **Con altre voci**: `merged_external_id` e `provider_events.last_error` vanno con S-021;
  `ai_memory.resolved_at`/`resolved_because` con S-100; le quattro colonne di `diet_plans` con la
  decisione del giro 2.
- **Correzione proposta**: prima il codice che smette di scriverle, poi il `DROP` in una migrazione
  nuova (`OPERAZIONI.md`, «additiva poi sottrattiva»). Per `fit_file_path`/`stored_file_path`: il
  campo, il setter e i due passaggi di copia in `ActivitySourceRepository.ensurePrimary` e nella
  ricostruzione di `ActivityService`.
- **Cosa si toglie (24/09, lotto 32)**: `activities.fit_file_path`, `activity_sources.stored_file_path`,
  `original_app_id` e `provider_modified_at` - che i due plugin del telefono non leggono più, e la
  pagina non passa più se un plugin vecchio li manda -, `macro_cycles.event_id` - l'id dal modulo
  decide solo se la gara è già segnata -, `import_jobs.finished_at`, e le due finestre di lettura di
  passi e sonno.
- **Cosa resta, e perché**: le quattro colonne di `telemetry_samples` - velocità, potenza, cadenza e
  distanza per campione. **Non si tolgono, deciso da Luca il 24/09**: *«a tendere magari riusciamo
  ad importare quelle statistiche, e se abbiamo file fit si tengono»*: si tengono i valori che un
  `.FIT` porta, e i file no (*«file fit non si tengono»*, la decisione del 23/09 resta).
  L'importazione le scrive; la telemetria le sa già servire (`TelemetryMetric`, l'API dei grafici).
  Potenza e cadenza si disegnano dal 24/09 (DECISIONI (40)); velocità e distanza restano scritte e
  non disegnate. Il `DROP` avrebbe avuto anche un rischio suo: una hypertable
  compressa su un TimescaleDB vecchio (S-010), che qui non si può provare. Restano anche le colonne
  che vanno con altre voci: `merged_external_id` e `provider_events.last_error` (S-021),
  `ai_memory.resolved_*` (S-100), le quattro di `diet_plans`.

### S-165 — Giorni UTC nei tool del coach e nelle barre «per seduta» della home
**BASSO · VERIFICATO (giro 3, 24/09: `CoachTools` vero, una corsa alle 00:40 di Roma non è «di oggi») · CORRETTO (lotto 19: ActivityFilter porta il fuso dell'atleta e il filtro per data lo usa (ARunAfterMidnightIsTodaysIT, rossa prima); le barre «per seduta» della home portano il giorno dell'atleta (ASessionBarCarriesTheAthletesDayTest))**

- **Dove**: `ActivityQueryRepository.appendFilters` fa `from.atStartOfDay(ZoneOffset.UTC)`, e lo usano
  `CoachTools.getTodayWorkout` e `summarise`; `DashboardService.recentSessionVolumes` stampa
  `startedAt().atZone(ZoneOffset.UTC)`.
- **Scenario**: fra mezzanotte e le due (d'estate) il coach dice «oggi non ti sei allenato» e la barra
  porta la data di ieri; con un fuso americano la finestra è sbagliata di ore ogni giorno. Famiglia di
  S-045.
- **Correzione proposta**: il fuso dell'atleta nel filtro e nell'etichetta.

### S-166 — Lo storico conta le serie di tutte le sedute per mostrarne dieci
**BASSO · VERIFICATO (giro 3, 24/09: EXPLAIN ANALYZE, 1000 atleti, 720k serie) · CORRETTO (lotto 19: prima la pagina, poi le serie delle sole sedute sulla pagina (LEFT JOIN LATERAL dopo il LIMIT); TheHistoryCountsOnlyThePagesSetsIT legge il piano vero: rossa sulla query vecchia, le serie lette per cinque righe e non per trenta sedute) · VERIFICATO (giro 10)**

- **Dove**: `TrainingHistoryRepository.PAGE`, le due sottoquery `sets_done`/`sets_total` nel ramo
  `GYM`: PostgreSQL le calcola per ogni seduta dell'atleta, prima di `ORDER BY … LIMIT`. Il javadoc
  dice «one small index scan a row over a page of twenty».
- **Misura**: tre anni di palestra, 68 ms e 43.500 buffer a pagina; contando le serie dopo il `LIMIT`
  (CTE e `LEFT JOIN LATERAL`), 1,5 ms e 790 buffer, stesse righe.
- **Correzione proposta**: la variante misurata, e il javadoc che la descrive.

### S-167 — Il grafico per disciplina conta le righe, la percentuale della settimana i giorni
**BASSO · VERIFICATO (giro 3, 24/09: due camminate lo stesso giorno, 1 giorno contro 2 sedute) · CORRETTO (lotto 19: la riga per disciplina porta le sedute (il «2 ×») e i giorni, e il bersaglio in sedute conta i giorni; TwoWalksOnADayAreOneDayOfTheTargetIT, rossa sul mutante)**

- **Dove**: `ActivityQueryRepository.weeklyVolumesBySport` fa `count(a.id)` e
  `DashboardService.percentOfTarget` lo confronta con il bersaglio a sedute; la percentuale sulla
  stessa home conta le giornate, per la regola dell'atleta «più allenamenti dello stesso tipo in un
  giorno contano come uno».
- **Correzione proposta**: il confronto con il bersaglio sui giorni distinti nel fuso dell'atleta; il
  «N ×» mostrato può restare in righe.

### S-168 — Una seduta fatta, spostata avanti, conta un giorno in più
**BASSO · VERIFICATO (giro 3, 24/09: la carta dice 2 giorni di corsa, la percentuale 1) · RIAPERTA (giro 4, giro 5 e giro 6, 24/09) · CORRETTO (lotto 26: «l'ho fatta un altro giorno» propone oggi, il primo giorno accettato, e un giorno rifiutato ha il suo messaggio. WhyDidYouSkipItTest.movingProposesTodayAndSaysNo, vista fallire; lotto 27: con l'errore la voce torna aperta, il messaggio ha la classe che ha uno stile, e il campo ha il max del servizio. WhyDidYouSkipItTest.movingProposesTodayAndSaysNo, vista fallire. Resta per Davide il giorno già passato: DA-FARE §13.11)**

- **Giro 6 (24/09)**: il messaggio del lotto 26 stava dentro la voce chiusa della scatola, con la classe `form-error` che nessuna regola disegna: chi sbagliava giorno non lo vedeva. Guardata sull'app locale dopo il lotto 28, a 390 punti, nei due temi: la voce torna aperta e il messaggio si legge in rosso fra il campo e «Salva».

- **Giro 5 (24/09)**: il campo data della scatola era scritto con il giorno saltato, che lo spostamento rifiuta: Salva premuto così non faceva niente e non diceva niente.

- **Giro 4 (24/09)**: non chiusa su tutte le strade. La scatola «perché l'hai saltata?» con «l'ho spostata» spostava l'entità direttamente, senza il controllo dello stato: una seduta fatta si spostava lo stesso. Ora `explainSkip` chiama `moveTo`, che la rifiuta.

- **Dove**: `WeekProgressRepository.addTickedByHand` aggiunge il `planned_on` delle sedute `DONE`;
  `PlannedSessionService.moveTo` sposta anche una seduta `DONE`, e l'agenda offre «Sposta».
- **Correzione proposta**: una seduta fatta non si sposta (il bottone non c'è e il server rifiuta).

### S-169 — Il coach non vede i tempi di gara dichiarati
**BASSO · VERIFICATO (giro 3, 24/09: `records` dà 42:00 dichiarato, `distanceProgress` 43:30) · CORRETTO (24/09, via di Luca: distanceProgress legge anche athlete_results con la regola di records (solo corsa o senza disciplina); TheCoachSeesTheDeclaredRaceTimeIT sul banco, rossa sulla query di prima. MODELLO §6)**

- **Dove**: `ActivityQueryRepository.records` unisce attività e `athlete_results`; `distanceProgress`,
  l'unica progressione che arriva al prompt, legge solo `activities`.
- **Correzione proposta**: lo stesso ramo `athlete_results` di `records` (solo corsa, come S-144), o
  una riga «tempi ufficiali» nel prompt. Da decidere.

### S-170 — Una corsa scritta a mano diventa un record «Rilevato»
**BASSO · VERIFICATO (giro 3, 24/09: una 10 km `MANUAL` prende la coccarda) · RIAPERTA (giro 4 e giro 5, 24/09) · CORRETTO (lotto 26: le quattro provenienze sono costanti di PersonalRecord usate dalla query - come parametri -, dal servizio e da RecordRow; EveryRecordOriginHasItsWordsTest vuole la chiave di ognuna nelle due lingue, vista fallire)**

- **Giro 5 (24/09)**: le costanti del lotto 21 non le leggeva nessuno nel codice: il SQL e il servizio riscrivevano le stringhe a mano, e DECISIONI (26) diceva il contrario.

- **Giro 4 (24/09)**: regressione della correzione. Il lotto 19 scriveva «hand» come provenienza, che nessun ramo della pagina conosceva: il record di una corsa scritta a mano non mostrava più il comando per toglierlo. Tre costanti in `PersonalRecord` (`DETECTED`, `RACE`, `MANUAL`), una chiave per la terza, e la IT si aspetta `manual`.

- **Dove**: `ActivityQueryRepository.records` scrive `false AS declared` per ogni attività, anche
  `source = 'MANUAL'`; la pagina la etichetta «Rilevato». La confusione di S-068 su un'altra pagina.
- **Correzione proposta**: una corsa scritta a mano è «dichiarata», non «rilevata».

### S-171 — I lavori notturni del modello girano anche sugli account sospesi
**BASSO · VERIFICATO (giro 3, 24/09: `findEngagedSince` restituisce l'atleta `SUSPENDED`) · CORRETTO (lotto 19: le intuizioni notturne e la compattazione trovano solo gli account ACTIVE; ASuspendedAccountIsNotWorkedAtNightIT, rossa prima. ItUsers crea atleti ACTIVE, come il suo javadoc diceva)**

- **Dove**: `UserActivitySummaryRepository.findEngagedSince` (intuizioni notturne) e
  `ChatMessageRepository.findUsersWithMoreMessagesThan` (compattazione) non guardano
  `account_status`.
- **Impatto**: `OPERAZIONI.md`: «SUSPENDED is the deliberate lock-out»; eppure ogni notte i dati di un
  account chiuso fuori vanno al fornitore, e la chiamata si paga.
- **Correzione proposta**: solo gli account `ACTIVE`, nelle due query.

### S-172 — Una lettura che filtra l'atleta in Java, e una guardia che non la vede
**BASSO · VERIFICATO (giro 3, 24/09: codice) · CORRETTO (lotto 19: PlannedSessionRepository.findByUserIdAndIdIn, e LayeredArchitectureTest rifiuta ogni chiamata ai metodi per solo id ereditati sui repository degli atleti (rossa sull'unica); AWeekIsReadOnlyForItsAthleteIT) · VERIFICATO (giro 10)**

- **Dove**: `WeekRearrangementService.apply` fa `sessions.findAllById(...)` e poi filtra `userId` in
  Java. Oggi non si sfrutta (gli id vengono dal server), ma è l'unica lettura che mette la proprietà
  sopra la query, e `LayeredArchitectureTest` guarda solo i metodi dichiarati, non le chiamate agli
  ereditati.
- **Correzione proposta**: `findByUserIdAndIdIn`, e la guardia sulle chiamate a `findAllById`,
  `findById`, `getReferenceById`, `deleteById` dei repository degli atleti.

### S-173 — Due elenchi a pagine ordinati su una data sola
**BASSO · VERIFICATO (giro 3, lotto 19: riprodotto sul banco, una delle due letture restituiva i pari merito nell'ordine di scrittura) · CORRETTO (lotto 19: l'id come secondo criterio nelle due letture; APageOnADateHasATieBreakIT)**

- **Dove**: `AthleteInjuryRepository.findByUserIdOrderByStartedOnDesc` e le gare passate di
  `AthleteEventRepository`: due infortuni lo stesso giorno possono cambiare pagina. Famiglia di S-046.
- **Correzione proposta**: l'id come secondo criterio.

### S-174 — `saveToCalendar` legge ogni seduta prima di inserirla
**BASSO · VERIFICATO (giro 3, lotto 20: cinque sedute nuove erano sei istruzioni, cinque SELECT e il batch) · CORRETTO (lotto 20: PlannedSession implementa Persistable; ANewSessionIsNotReadBeforeItIsWrittenIT)**

- **Dove**: `ProgrammeService.saveToCalendar` fa `save` in un ciclo su `PlannedSession` con l'id
  assegnato: `merge`, una `SELECT` per riga (~80 per un programma).
- **Correzione proposta**: da misurare prima; il percorso è raro.

### S-175 — Gli account PENDING mai attivati restano per sempre
**BASSO · VERIFICATO (giro 3, 24/09: nessun lavoro li tocca, la cancellazione richiede l'accesso) · APERTO (decisione di Luca)**

- **Scenario**: un candidato mai attivato, o l'indirizzo di un terzo iscritto da altri (S-026): email,
  nome, data di nascita e data del consenso restano senza termine, e chi li ha lasciati non può
  cancellarli da sé.
- **Correzione proposta**: un lavoro notturno a fette che cancella i PENDING più vecchi di N giorni,
  detto in `OPERAZIONI.md` e nell'informativa; o la conferma via email, che chiude anche S-026.

### S-176 — Togliere una gara lascia il suo risultato, invisibile e ancora nei record
**BASSO · VERIFICATO (giro 3, 24/09: SQL su PostgreSQL, il risultato resta con la nota e conta nei record) · CORRETTO (24/09, deciso da Luca: il risultato va via con la gara. V115 porta il legame a ON DELETE CASCADE e toglie i risultati già rimasti senza gara; ARaceTakesItsResultWithItIT sul banco, rossa senza V115)**

- **Dove**: `athlete_results.event_id … ON DELETE SET NULL` (V99, voluto: «cancellare una gara dal
  calendario non può cancellare il tempo»); nessuna pagina mostra un risultato senza gara, e nessun
  metodo lo cancella.
- **Impatto**: FC e nota che l'atleta crede cancellate, che non può vedere né togliere.
- **Correzione proposta**: da decidere fra tre: il risultato va via con la gara; la conferma lo
  chiede; lo storico mostra i risultati senza gara con il loro «togli».

### S-177 — La cancellazione dell'account non ha una prova su un database vero
**BASSO · VERIFICATO (giro 3, 24/09: nessuna IT cancella un account e conta cosa resta) · CORRETTO (lotto 18: ThePasswordDeletesEverythingIT, sul PostgreSQL vero: una riga in ogni tabella per l'atleta (il fixture account-deletion/one-row-per-table.sql, e la prova chiede la riga di ogni tabella nuova), la cancellazione con la password vera, poi niente con il suo user_id e il suo marcatore in nessuna colonna di testo; lo spettatore intatto. Rossa sul mutante senza la disconnessione da Strava) · VERIFICATO (giro 10)**

- **Dove**: `EveryTableGoesWithTheAccountTest` dice che «quella prova esiste dove c'è Docker»: non
  esiste. La garanzia più importante per un atleta è tenuta da una scansione del testo delle
  migrazioni.
- **Correzione proposta**: una IT con una riga per tabella per due atleti, `GdprService.deleteAccount`
  vero, zero righe del primo e tutte del secondo.

### S-178 — Sei residui di igiene nella cancellazione dell'account
**BASSO · VERIFICATO (giro 3, 24/09: codice) · CORRETTO (lotto 18: la cancellazione manda Clear-Site-Data e toglie i due cookie con lo stesso gestore del logout (SessionTerminator.FORGET_THE_BROWSER); Strava si scollega prima che la transazione si apra; home e grafici si svuotano dopo il commit, anche nell'azzeramento; il watchdog degli import cancella il file del lavoro che chiude; le serrature di AiBudgetGuard sono 256 strisce fisse e il «senza limiti» una cache con tetto e scadenza) · VERIFICATO (giro 10)**

- La cache della home non si svuota (`dashboard.invalidate` c'è nell'azzeramento, non qui), e le
  cache si svuotano prima del commit, quando una richiesta nello stesso istante le ripopola.
- Né `Clear-Site-Data` né i cookie tolti, a differenza del logout: le pagine che htmx aveva salvato
  prima di S-121 restano sul dispositivo (anche diff-7).
- La disconnessione da Strava, chiamata HTTP, sta dentro la transazione: una connessione tenuta fino a
  ~26 s.
- Due mappe di `AiBudgetGuard` per atleta (`unlimitedByUser`, `athleteLocks`) senza tetto né scadenza:
  solo UUID, pochi KB, ma contro la regola delle cache.
- Il watchdog degli import (`ImportJobQueue.failAbandoned`) chiude un lavoro come fallito e nessuno
  chiama `forgetTheFile`, contro la regola in radice («deleted when the job ends»): oggi il disco è
  effimero, con un volume il `.FIT` con la traccia GPS resterebbe.
- **Correzione proposta**: tutte minime.

### S-179 — Frasi false del giro 3, su dati personali, schema e ramo
**BASSO · VERIFICATO (giro 3, 24/09: letti contro il codice) · CORRETTO (lotto 17: corrette le frasi nel codice (CoachPrompt, FitFileStorage, AiBudgetGuard, ChatService, MemoryController, AppearanceController, app.js, la prova della cancellazione), nella configurazione (Dockerfile, .env.example), in OPERAZIONI, SPECIFICA (note v4.6), MODELLO e nell'informativa IT/EN - resta la foto del profilo, e PrivacyNoticeTest lo tiene; il prompt non parla più di un'esecuzione che non fa; ora e durata di una data segnata ora le nasconde lo script e il server non le salva su un tipo senza risultato (AnEventWithoutAResultHasNoTimeTest))**

- **Dati personali**: `CoachPrompt` «The provider receives a first name» (falso dal 20/09, e invita a
  rimetterlo); `FitFileStorage`, `Dockerfile`, `.env.example` sui `.FIT` conservati su un volume;
  SPECIFICA §3.3 (backup notturno, restore mensile, `.FIT` conservati), RF-12, §3.4, §7.12 (export
  ZIP con i `.FIT`, log 90 giorni, audit 12 mesi); l'informativa IT/EN «i file caricati» che restano
  finché c'è l'account (resta solo la foto del profilo).
- **Schema**: `OPERAZIONI.md` «No cap reads them» sui token (il tetto a token li legge);
  `TrainingPlanService` «NUMERIC(5,1)» (è `NUMERIC(6,2)`); `EveryTableGoesWithTheAccountTest` sulla
  prova con Docker.
- **Ramo**: SPECIFICA §9.4 elenca ancora `updateAthleteNote`/`closeAthleteNote` fra gli strumenti di
  oggi; `AiBudgetGuard.dailyCap` nomina chiamanti che ora usano `reserveService`; «If execution
  succeeds» nel prompt, dove il modello non esegue niente; «the confirmation tool» in `ChatService`.
- **Commenti che promettono**: `AppearanceController` «Three values» e lo sfondo, `app.js` «column,
  enum, endpoint … all survive», il commento di `data-event-timing` «per lo script che le nasconde»
  (nessuno script lo legge).

### S-180 — Il nome può tornare al fornitore dentro note scritte prima del 20/09
**BASSO · PLAUSIBILE (giro 3, 24/09: servono i dati di produzione) · NON CORREGGO (Luca, 24/09: «180 fa nulla». Le note scritte prima del 20/09 restano come sono, senza conteggio né script; scritto in `docs/DECISIONI.md` accanto ad A-3 e nella voce 2026-09-24 (36))**

- **Scenario**: fino al 20/09 il prompt apriva con il nome (A-3); le note scritte dal modello in quei
  mesi (`CHAT_SUMMARY`, `INSIGHT`, `CHAT_NOTE`) possono contenerlo, e le note aperte vanno a ogni
  domanda.
- **Verifica da fare**: il conteggio per sorgente delle note aperte che contengono il nome, senza
  leggerne il testo:

  ```sql
  SELECT m.source, count(*)
    FROM ai_memory m JOIN users u ON u.id = m.user_id
   WHERE m.resolved_at IS NULL
     AND length(split_part(u.display_name, ' ', 1)) >= 3
     AND position(lower(split_part(u.display_name, ' ', 1)) IN lower(m.content)) > 0
   GROUP BY m.source;
  ```
- **Correzione proposta**: se non è zero, riscrivere o chiudere quelle note con uno script una tantum,
  o lasciarle scrivendolo in DECISIONI accanto ad A-3.

### S-181 — Il `.gitignore` non esclude dump, chiavi e heap dump
**BASSO · VERIFICATO (giro 3, 24/09: letti) · CORRETTO (lotto 18: il .gitignore esclude dump, chiavi, heap dump e /*.sql (non le migrazioni), ADumpNeverEntersTheRepositoryTest lo chiede a git check-ignore; il restore di OPERAZIONI parte da /backups, fuori dal repository) · VERIFICATO (giro 10)**

- **Scenario**: `OPERAZIONI.md` fa il restore da `backup.dump` nella cartella corrente; un dump di
  produzione lasciato nella radice entra con un `git add -A`, e la storia è per sempre.
- **Correzione proposta**: `*.dump`, `*.hprof`, `*.pem`, `*.key`, `*.p12`, `*.jks`, `*.keystore`,
  `/*.sql`, `/backups/` nel `.gitignore`, e i comandi con un percorso fuori dal repository.

### S-182 — Quattro pulizie notturne cancellano in un colpo solo
**BASSO · VERIFICATO (giro 3, 24/09: codice) · CORRETTO (lotto 18: SlicedPurge, un ciclo solo per tutte le pulizie notturne (anche il registro del modello, che l'aveva per sé); le quattro tagliano con ctid ... LIMIT; ThePurgesCutInSlicesIT sul PostgreSQL vero) · VERIFICATO (giro 10)**

- **Dove**: `HealthRateLimiter`, due in `StravaEventQueue`, `RememberedDeviceRepository`: un `DELETE`
  senza fette, contro la regola di `src/main/resources/db/CLAUDE.md`. Con `statement_timeout=30s` un arretrato grande
  farebbe fallire la pulizia ogni notte. Oggi le tabelle sono minuscole.
- **Correzione proposta**: le fette come `purgeOldAiCalls`.

### S-183 — Una dieta scritta per orari o per momenti del giorno passa il controllo
**BASSO · VERIFICATO (giro 3, 24/09: «Ore 8: … Ore 13: …» e «mattina / mezzogiorno / sera» danno NONE) + PLAUSIBILE (che il modello scriva così) · RIAPERTA (giro 5, 24/09) · CORRETTO (lotto 25: «ore 07» e «alle 8» sono ore del giorno; un'ora a meno di due dalla precedente è la stessa uscita, così il rifornimento resta NONE e il menu «alle 8 / alle 13 / alle 20» è DIET. Corpus V5-O3, V5-O4, H7, visti rossi)**

- **Giro 5 (24/09)**: «Ore 07:00: … Ore 13:00: …» passava (lo zero davanti), e un menu scritto «alle 8 / alle 13 / alle 20» pure, senza che MODELLO lo dicesse.

- **Giro 4 (24/09)**: la regola del lotto 20 era troppo larga e troppo stretta. «Alle 10 un gel, alle 11 una barretta» - i rifornimenti di un lungo - diventava una dieta; e un menu con l'etichetta «Pranzo (mezzogiorno)» contava il momento come un secondo pasto. Ora contano solo le ore del giorno, i momenti attaccati al pasto precedente sono la sua etichetta, e i rifornimenti restano `NONE` (H6-H8), il menu etichettato `DIET` (H9).

- **Dove**: `CoachTopicPolicy.MEAL` e `looksLikeMealPlan`: senza la parola di un pasto non c'è pasto.
  Non è una regressione (`main` fa lo stesso). Famiglia di S-090.
- **Correzione proposta**: prima i casi nei corpus, poi gli orari e i momenti del giorno fra i segnaposto
  dei pasti.

### S-184 — Due prove guardano il file, non la chiamata
**BASSO · VERIFICATO (giro 3, 24/09: sorgente delle prove letto) · CORRETTO (lotto 17: il confine sulla salute si controlla per chiamata, un'esenzione copre una chiamata sola, e ogni scrittura nei tre campi resi con th:utext deve passare safeHtml() o una costante nominata; viste rosse sul mutante, dove le vecchie restavano verdi)**

- **Dove**: `EveryCoachKeepsTheHealthBoundaryTest.everyOtherSurfaceCarriesIt` accetta un file se
  contiene il confine in un punto qualunque, e le esenzioni valgono per file intero: una seconda
  `.system(` senza confine passerebbe (la falla che S-128 ha chiuso per l'altra metà).
  `UnescapedOutputTest.theWritersStillSanitise` usa `contains` e non vede un secondo scrittore.
- **Correzione proposta**: ogni chiamata guardata da sola.

### S-185 — Il controllo del disco degli upload può fermare l'avvio
**BASSO · PLAUSIBILE (giro 3, 24/09: non riprodotto; `getFileStore` può fallire su certi mount) · CORRETTO (lotto 18: la creazione della cartella resta fatale, la misura dello spazio no: un file system che non sa rispondere dà un avviso (Spool.UNKNOWN) e l'avvio continua) · VERIFICATO (giro 10)**

- **Dove**: `UploadHygieneConfig` in `@PostConstruct`: la misura dello spazio sta nel `try` di
  `createDirectories`, e un `IOException` diventa `UncheckedIOException`. Il javadoc dice «Said, not
  enforced».
- **Correzione proposta**: un errore della sola misura diventa un warn.

### S-186 — Le note dette dall'atleta non hanno tetto, e oltre le 500 la pagina non le mostra
**BASSO · VERIFICATO (giro 3, 24/09: catena letta) · RIAPERTA (giri 4, 5, 6 e 7, 24/09) · CORRETTO (lotto 26: la frase degli obiettivi è una nota sola, l'ultima - MemoryService.rememberGoals sostituisce quella prima e non la giudica un doppione di un'altra; MemoryNotesTest.theGoalsAreOneNote; lotto 27: la nota si sostituisce in una transazione del repository, dopo la chiamata degli embedding e fuori da ogni transazione del servizio. MemoryNotesTest.theGoalsAreOneNote, vista fallire; TheGoalsAreOneNoteIT sul banco; lotto 29: la sostituzione prende un lucchetto per atleta; TheGoalsAreOneNoteIT.twoAtOnceLeaveOne, rossa sul banco senza il lucchetto (due note) e verde con)**

- **Giro 7 (24/09)**: due «Analizza» insieme lasciavano due note degli obiettivi: la seconda cancellava la riga vecchia, già tolta dalla prima, non vedeva quella nuova e ne scriveva un'altra. Il javadoc diceva «never none or two».

- **Giro 6 (24/09)**: `rememberGoals` era `@Transactional` e chiamava il fornitore degli embedding dentro la transazione: una connessione del pool tenuta per tutta la chiamata, la forma di S-038.

- **Giro 5 (24/09)**: la correzione del giro 4 (`rememberIfNew`) toglieva la prenotazione di `addNote` senza mettere un conto: ogni «Analizza» con una frase diversa scriveva una nota `PROFILE` in più, mai potata; e una frase che una nota del coach già somigliava non si salvava affatto, e spariva con la potatura di quella. Ora è una sola, l'ultima.

- **Giro 4 (24/09)**: le note `PROFILE` non erano in nessun conto: ogni «Analizza» degli obiettivi con la stessa frase ne scriveva una uguale in più, e DECISIONI (25) diceva che la potatura le contava tutte. Ora la nota passa dal controllo dei doppioni; frasi diverse restano, una per «Analizza», ognuna una chiamata già contata nel tetto del giorno.

- **Dove**: la potatura taglia solo `INSIGHT` e `CHAT_SUMMARY`, il tetto delle note a mano conta solo
  `CHAT_NOTE`; le `SELF_REPORT` (check-up, date segnate, sedute saltate, chat) non rientrano in
  nessuno dei due, eppure `MemorySource.isGenerated()` le include e DECISIONI dice che la potatura le
  può togliere. La pagina legge le 500 più recenti, la ricerca del coach tutte.
- **Scenario**: dopo un anno o due, le note più vecchie non si vedono, non si correggono, non si
  cancellano una per una - e l'informativa lo promette - ma entrano ancora nel prompt.
- **Correzione proposta**: `SELF_REPORT` nella potatura, come già dicono la V72 e DECISIONI.

### S-187 — Numeri fuori scala che solo il database rifiuta: un 500
**BASSO · VERIFICATO (giro 3, 24/09: parser eseguiti sulle classi vere, vincoli provati su PostgreSQL) · CORRETTO (lotto 20: programma (0-400 km), obiettivi (ostacoli e km), dieta fotografata (500-10000 kcal): fuori scala non detto; i tre giri del profilo con @DecimalMin/@DecimalMax e il loro errore sotto il campo; prove viste rosse)**

- **Programma**: «la settimana più alta» a 5-6 cifre (`macro_cycles.baseline_km_per_week
  NUMERIC(5,1)`): la gara è già segnata, poi `numeric field overflow`.
- **Profilo e obiettivi**: vita, collo, fianchi, ostacoli e km hanno il limite solo nel template; il
  `CHECK` rifiuta al commit.
- **Dieta fotografata** con un totale fra 1 e 499 kcal: 500 dopo la chiamata pagata (si chiude anche
  con la decisione sulle colonne di `diet_plans`).
- Famiglia di S-110, S-159 e S-161: il limite del browser ripetuto nel server.
- **Correzione proposta**: gli intervalli nel server, fuori scala = non detto o rifiutato con il suo
  messaggio.

### S-188 — Passi e sonno: si leggono le ultime 14 righe, le altre restano senza lettori
**BASSO · VERIFICATO (giro 3, 24/09: catena letta) · CORRETTO (25/09, regola di Davide: passi e sonno si tengono dodici mesi, i più vecchi si cancellano ogni notte a fette (`HealthStepsService.purgeOld`, `HealthSleepService.purgeOld`); la media del sonno dei dodici mesi in Connessioni; informativa 1.11. `StepsAndSleepAreKeptTwelveMonthsTest`, `StepsAndSleepOlderThanAYearGoIT`, vista fallire) · VERIFICATO (giro 10)**

- **Scenario**: 365 notti l'anno per atleta, lette solo le ultime due settimane; il sonno è un dato
  dell'art. 9. L'informativa dice che restano finché si cancellano, quindi è dichiarato, ma niente le
  usa.
- **Correzione proposta**: o un lettore (una tendenza), o un taglio oltre N giorni nel lavoro
  notturno, a fette, detto nell'informativa.

### S-189 — `AccountResetTest` non vede una chiave verso `users` scritta come vincolo
**BASSO · VERIFICATO (giro 3, 24/09: 30 tabelle trovate dalla prova, 31 nel catalogo) · CORRETTO (lotto 17: AccountResetTest usa il lettore di EveryTableGoesWithTheAccountTest (uno solo per le due prove); rossa su health_request_limits, ora tenuta apposta con il perché) · VERIFICATO (giro 10)**

- **Dove**: la prova cerca `user_id … REFERENCES users` nel `CREATE TABLE` o in `ADD COLUMN`;
  `health_request_limits` la prende con `ADD CONSTRAINT … FOREIGN KEY` (V91). Oggi innocuo, ma la
  prossima tabella scritta così resterebbe fuori da «azzera i dati» con la prova verde. La stessa
  falla chiusa per `EveryTableGoesWithTheAccountTest` nel lotto 15.
- **Correzione proposta**: la stessa lettura delle chiavi delle due prove, e `health_request_limits`
  nell'elenco dei tenuti apposta.

### S-190 — L'errore di un import si legge in inglese
**BASSO · VERIFICATO (giro 3, 24/09: catena letta) · CORRETTO (lotto 20: la colonna tiene una chiave dei messaggi, la pagina la traduce, e una riga vecchia con la frase inglese ricade sul messaggio generico; AnImportErrorIsReadInTheAthletesLanguageTest)**

- **Dove**: `ImportJobPoller` e `ImportJobQueue` scrivono frasi inglesi in `import_jobs.error_message`,
  e `fragments/import-jobs.html` le stampa: «The file is damaged or not a recognised activity file.»
- **Correzione proposta**: una chiave di messaggio tradotta nella vista, con la frase vecchia come
  ripiego.

### S-191 — `SkipReason.MOVED` non è nel `CHECK` del database
**BASSO · VERIFICATO (giro 3, 24/09: enum contro `CHECK`, sedici confrontati) · CORRETTO (lotto 17: EveryStoredEnumFitsItsCheckIT confronta sul PostgreSQL vero ogni enum salvato come testo con il suo CHECK (rossa su MOVED sul banco), e PlannedSession.skip rifiuta MOVED con il perché) · RIAPERTA (giro 4, 24/09) · CORRETTO (lotto 21: la prova guarda anche gli enum scritti come testo e ogni CHECK a elenco del catalogo (S-197))**

- **Giro 4 (24/09)**: la prova confrontava solo i campi `@Enumerated` con il nome della colonna, e la frase «ogni enum» no: S-197.

- **Dove**: l'enum ha cinque voci, `chk_planned_skip_reason` quattro. Oggi nessuna strada salva
  `MOVED`; un chiamante nuovo di `skip(MOVED)` sarebbe un 500.
- **Correzione proposta**: una prova che confronta gli enum salvati come testo con i loro `CHECK`, e
  `MOVED` fuori dall'enum salvabile o dentro il `CHECK`.

### S-192 — Ogni richiesta anonima a una pagina protetta lascia in memoria una sessione con tutta la richiesta
**ALTO · VERIFICATO (giro 4, 24/09: app locale, istogramma dell'heap - 1000 GET anonime con 900 parametri corti, 107 KB per sessione; 500 richieste, +70 MB) + PLAUSIBILE (il limite dell'edge di Railway non si vede da qui) · CORRETTO (lotto 21: nessuna richiesta salvata nella catena principale né nel gestore dell'accesso, che manda sempre a /welcome o alla home; WebSecurityIT.aRefusedRequestKeepsNothingOnTheServer, vista fallire sul banco) · VERIFICATO (giro 10)**

- **Dove**: `SecurityConfig.filterChain` usava il `HttpSessionRequestCache` predefinito, e
  `LanguageAwareAuthenticationSuccessHandler` lo leggeva. Le sessioni sono di Tomcat, in memoria, 30
  minuti, senza un tetto; heap 1536 MB con `ExitOnOutOfMemoryError`.
- **Scenario**: nessun account e nessun token servono. `GET /dashboard?0=&1=&…` con 900 parametri corti
  viene rimandata a `/login`, e prima Spring Security crea una sessione e ci salva la richiesta intera,
  parametri già letti e header compresi. Circa dodicimila richieste in mezz'ora riempiono l'heap:
  il processo si ferma, Railway lo riavvia, e si perdono tutte le sessioni e gli import in corso.
  Ripetibile. Famiglia di S-087.
- **Perché si toglie invece di limitarla**: il gestore dell'accesso rimandava già quasi sempre alla
  home o a `/welcome`; la richiesta salvata serviva a un solo caso, e non vale un secchio di memoria per
  ogni sconosciuto.

### S-193 — Il verify del webhook Strava conta l'indirizzo esatto
**BASSO (MEDIO se l'edge di Railway accetta IPv6, come S-152) · VERIFICATO (giro 4, 24/09: 62 GET da un /64 danno 429, l'indirizzo accanto ricomincia da capo) · CORRETTO (lotto 21: il verify conta la rete, ClientIpResolver.networkOf, come il POST dello stesso controller; AnAthletesLimitIsNotWashedOutByStrangersTest.strangersAreCountedByNetwork rifiuta un tryConsume con l'indirizzo esatto, vista fallire)**

- **Dove**: `StravaWebhookController`, il `GET` del verify: `tryConsume(... + ips.resolve(request))`.
  S-152 lo dava per fatto su tutto il webhook.
- **Impatto**: l'oracolo 200/403 sul verify token senza limite da un /64, e una chiave nuova per ogni
  indirizzo sul ripiano degli sconosciuti, dove stanno i limiti di accesso e registrazione: il lavaggio
  di S-152, da questa porta.

### S-194 — Un numero di pagina fuori scala è un 500, su quattro elenchi
**BASSO · VERIFICATO (giro 4, 24/09: richieste vere sull'app locale e aritmetica eseguita) · RIAPERTA (giro 5, 24/09) · CORRETTO (lotto 26: la pagina dei record oltre l'ultima dice di essere la prima; il javadoc di Pages dice cosa fa ogni elenco. APageBeyondTheRecordsSaysWhereItIsTest, vista fallire) · VERIFICATO (giro 10)**

- **Giro 5 (24/09)**: i record oltre l'ultima pagina mostravano la prima e il pager diceva «pagina 10.000», senza «Successivi»; e `Pages` diceva «si mostra vuota», vero per uno solo dei quattro elenchi.

- **Dove**: `TrainingHistoryService.page` (`wanted * PAGE_SIZE` in `int`: `OFFSET` negativo),
  `HistoryAndRecordsService` (record: `subList` negativo; infortuni: `PageRequest` oltre
  `Integer.MAX_VALUE`), `AthleteEventService.pastRaces` (lo stesso). I controller fermavano solo il
  negativo.
- **Esiti**: `/sessions?page=214748365`, `/storico/gare?p=300000000`, `/storico/infortuni?p=2147483647`
  → 500 con traccia ERROR. Solo sui propri dati, ma è il contatore che dice se l'app sta bene. Famiglia
  di S-110 e S-187.

### S-195 — Un `from` lungo su `/appearance` è un 500
**BASSO · VERIFICATO (giro 4, 24/09: POST con 20.000 caratteri, l'header `Location` sfora il buffer) · CORRETTO (lotto 21: oltre 2048 caratteri si torna alla home, come per un percorso che non è locale; ABraceInTheReturnPathIsNotAnErrorTest.anOverlongPathGoesHome, vista fallire) · VERIFICATO (giro 10)**

- **Dove**: `AppearanceController.safeReturnPath` guardava la forma, non la lunghezza. Nessun redirect
  aperto (`//evil`, `/\evil` tornano alla home); serve la sessione dell'atleta.

### S-196 — Togliere tutti gli allenamenti di una sorgente fa cinque query per allenamento
**BASSO · VERIFICATO (giro 5, 24/09: WithdrawingConsentIsOneSweepIT sul banco - mille allenamenti, 5.004 istruzioni e 5,7 s) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 23: gli allenamenti visti solo da quella sorgente si cancellano con una istruzione e si annunciano con un evento solo, con la lista; si ricostruiscono uno per uno solo quelli che un altro provider ha visto. 11 istruzioni e 0,3 s, stesso risultato; la IT vista rossa prima; lotto 27: mille alla volta, perché un'istruzione porta al massimo 65.535 parametri; ActivityServiceSourcesTest.aLongHistoryGoesInSlices, vista fallire)**

- **Giro 6 (24/09)**: la cancellazione in blocco mandava tutti gli id in un'istruzione sola, e un'istruzione porta al massimo 65.535 parametri: il telefono ha un tetto di 5.000 per provider, una storia Strava no. Il titolo e la IT dicevano «quattro» istruzioni per allenamento, la misura cinque: corretti.

- **Dove**: `ActivityService.deleteAllFromSource` → `reconcileAfterSourceRemoval` per ogni attività:
  due letture, una cancellazione derivata (lettura e poi `DELETE`) e l'evento che riapre la seduta.
  In una transazione sola, con il lucchetto del provider tenuto.
- **Chi la chiama**: il ritiro del consenso agli allenamenti del telefono (fino a 5.000 per provider) e
  la disconnessione di Strava.
- **Scenario**: 3.000 allenamenti importati, e il ritiro del consenso - il gesto che deve essere facile
  quanto darlo - fa circa dodicimila andate e ritorno in una richiesta. Oggi, con pochi atleti, secondi.
- **Cosa manca per VERIFICATO**: una IT che conti le istruzioni con 1.000 allenamenti, come
  `TheHomeCountsItsQueriesIT`.
- **Correzione proposta**: le attività senza altre osservazioni si cancellano in blocco
  (`DELETE ... WHERE id = ANY(?) AND NOT EXISTS (...) RETURNING id`), le sedute si riaprono con un
  `UPDATE` solo, e il ciclo resta per le poche che hanno ancora un'altra sorgente.

### S-197 — La prova degli enum guardava solo i campi `@Enumerated` con il nome della colonna
**BASSO · VERIFICATO (giro 4, 24/09: `CHECK` letti dal catalogo del banco, enum dal sorgente) · RIAPERTA (giro 5, 24/09) · CORRETTO (lotto 26: CheckLists legge le tre grafie di PostgreSQL e dà a ogni colonna i suoi valori; il nome di un campo come lo scrive Spring. TheEnumGuardReadsEveryCheckTest, rossa con il pattern vecchio)**

- **Giro 5 (24/09)**: la prova nuova falliva aperta su un `CHECK` su una colonna `text`, su un `IN` con un valore solo, su un `OR`; su un `CHECK` a due colonne mescolava i valori; e il nome dedotto dai campi non era quello di Spring con una cifra davanti a una maiuscola.

- **Dove**: la prova saltava i campi senza `@Enumerated` e quelli con `@Column` senza `name`.
  Diciassette colonne con un `CHECK` a elenco non le confrontava nessuno (dieci di `users`, scritte da
  `X.id()`; `ai_memory.source`, `dashboard_comments.box` e gli altri da JDBC o da letterali), più
  `athlete_hidden_records.area`, trovata dalla prova nuova. Oggi tutte in regola.
- **Il difetto erano la guardia e le frasi**: `src/main/resources/db/CLAUDE.md`, S-191 e DECISIONI (22) dicevano «ogni
  enum salvato come testo». Forma di S-128 e S-184: la prova guarda un posto, non ogni posto.

### S-198 — L'informativa dice che conversazioni e note restano finché c'è l'account
**BASSO · VERIFICATO (giro 4, 24/09: informativa e codice letti) · CORRETTO (24/09, via di Luca: l'informativa §7, IT e EN versione 1.9, dice gli ultimi 60 messaggi, le 300 note del coach e i 90 giorni del registro delle chiamate; ThePolicySaysHowLongConversationsStayTest legge i numeri dalle costanti, rossa sul testo di prima)**

- **Dove**: `legal/privacy-policy-it.html` («conversazioni, memoria del coach … restano finché il tuo
  account esiste») e la versione inglese.
- **Cosa fa il codice**: ogni notte `ChatCompactionService` tiene gli ultimi 60 messaggi di chi ne ha
  più di 100 e cancella gli altri dopo averne fatto una nota; le note scritte dall'applicazione oltre
  le 300 si potano. E il registro delle chiamate al modello (`ai_calls`: atleta, funzione, istante,
  token) resta 90 giorni e l'informativa non lo nomina.
- **Correzione proposta**: «le conversazioni: gli ultimi 60 messaggi, i più vecchi diventano una nota»,
  «le note scritte dal coach: le 300 più recenti», una riga per il registro (90 giorni), e
  `PrivacyNoticeTest` che lo tiene. Si decide con S-130, che tocca lo stesso paragrafo.

### S-199 — Frasi false nei documenti e nei commenti, giro 4
**BASSO · VERIFICATO (giro 4, 24/09: codice letto) · CORRETTO (lotto 21: OPERAZIONI sulle registrazioni fuse e sul conto della settimana, RelativeTime, AccountResetRepository.TABLES, la frase di DECISIONI sulle note PROFILE)**

- `OPERAZIONI.md`, «Duplicate workouts»: `merged_external_id` non è più il segno della fusione (la
  fusione scrive `activity_sources`, senza tetto al numero di sorgenti), e il conto della settimana è
  in giorni (S-167), non `count(*)`.
- `RelativeTime`: «Everything is UTC, like every other instant»: ogni altra data è nel fuso
  dell'atleta, questa è l'ultima in UTC.
- `AccountResetRepository.TABLES`: «solo le tabelle che dipendono direttamente da `users`» e la lista
  nomina `telemetry_samples` e `chat_messages`.
- `DECISIONI.md` (25): «con la potatura che le conta tutte è un caso che non si raggiunge» - le note
  `PROFILE` non erano in nessun conto (S-186, giro 4).
- La V110 dice «l'unica query con lo stato»: dal lotto 19 sono tre, tutte per id, e la conclusione
  (l'indice non serve) regge. Una migrazione applicata non si cambia: lo dice DECISIONI (26).

### S-200 — Codice morto del giro 4
**MORTO · VERIFICATO (giro 4, 24/09: grafo sul bytecode, le tre ricerche per ogni voce, tolto in una copia e compilato da pulito) · CORRETTO (lotto 22: tolti i vincoli e le chiavi che nessun gestore eseguiva, la variabile e il parametro senza lettori, il getter tenuto da una prova (la garanzia spostata sul campo), cinque classi senza regole (la garanzia della bozza vuota spostata sull'azione del modulo, vista fallire), sedici import e quattro membri morti delle prove; corretti il javadoc di ImportJobView e il nome della prova in CoachTopicPolicy; gli script delle icone nominati in OPERAZIONI. Compilato da pulito, suite intera) · VERIFICATO (giro 10)**

- **N1**: i vincoli di `DisciplineChoice` (`@DecimalMin/@DecimalMax/@Min/@Max`), i due `@Valid` sulla
  lista delle discipline e le tre chiavi `validation.*.range`: il lotto 20 ha messo i limiti nel modulo
  (S-161), e le annotazioni sono una seconda copia che nessun gestore esegue.
- **N2**: in `ActivityService.delete` la variabile `activity` non si legge più (lotto 13), e il
  commento accanto rimanda a «la nota qui sotto», che è sopra.
- **N3**: `PlannedSession.getUserId()` lo legge solo `TheProgrammeLandsOnTheCalendarTest`: la garanzia
  (le sedute del programma sono dell'atleta) si sposta, non si cancella.
- **N4**: il parametro `jobId` di `UploadResult.queued` e il suo import.
- **N5**: il javadoc di `ImportJobView` giustifica la forma con un endpoint JSON tolto ad agosto.
- **N6**: la classe `session-exercise-rename` senza regole né lettori.
- **Prove**: sedici import inutilizzati in dodici classi, `SideMenuTest.lastRule`,
  `LanguageSwitcherTest.FLAGS` (punta a un file che non esiste), `SharingAWorkoutTest.FOGLIO`, due
  costanti di `DuplicateWorkoutMergeTest` con il loro javadoc.
- **Altro**: `CoachTopicPolicy` cita `EveryModelAnswerIsCheckedTest`, che non è mai esistita (è
  `EveryCoachKeepsTheHealthBoundaryTest`); `tools/build-app-icons.py` non lo nomina nessun documento;
  `plan-delete-form`, `plan-set-load`, `plan-set-rest` senza stile.

### S-201 — Un atleta poteva riempire l'heap con i flash che non segue
**ALTO · VERIFICATO (giro 5, 24/09: sessanta POST a /chat/ask con un box da 1 MB, +60 MB di heap e 62 flash ancora vivi dopo cinque minuti e un GC) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 24: al massimo cinque flash per sessione, BoundedFlashMaps, e il box solo se è un riquadro vero, il titolo della gara come lo tiene la riga. AFlashNobodyReadsDoesNotStayTest vista fallire; HomeAnswerOpensTheChatTest ha fermato una prima versione che scartava il box giusto; lotto 27: la lista tagliata è una CopyOnWriteArrayList, come quella di Spring; AFlashNobodyReadsDoesNotStayTest lo pretende, vista fallire)**

- **Giro 6 (24/09)**: la lista tagliata tornava in sessione come `ArrayList`, e Spring la legge fuori dal suo lucchetto contando che sia una `CopyOnWriteArrayList`: due schede che leggono e scrivono insieme erano una `ConcurrentModificationException`, cioè un 500. Il tetto conta i redirect, non gli attributi: javadoc e OPERAZIONI lo dicevano al contrario.

- **Dove**: `ChatController.askFromDashboard` metteva `box` in un flash così com'era arrivato; il
  check-up rimette in un flash il modulo intero proprio quando la validazione fallisce, prima del
  limitatore; `AthleteEventController` il titolo della gara senza taglio. Spring tiene i flash in
  sessione finché il redirect non arriva, senza un numero massimo.
- **Scenario**: una sessione, un POST dopo l'altro senza seguire il redirect: ogni flash resta fino
  alla scadenza della sessione. Con 2 MB di modulo per richiesta, qualche centinaio di richieste
  bastano a un `OutOfMemoryError`, e il processo si ferma per tutti. Famiglia di S-192, dalla porta
  di un atleta.

### S-202 — La pagina di accesso e quella di registrazione aprono una sessione per ogni visita
**BASSO · RIAPERTA (giro 10, 03/10: `HEAD /login`, `HEAD /register`, `/login/throttled` e `/error/403|404|500` aprono una sessione per richiesta, senza limite; verificato sull'istanza locale) · era: VERIFICATO (giro 5, 24/09: mille GET a /login, +1002 sessioni e +2,5 MB) · corretta (24/09: le visite senza sessione a /login e /register si contano per rete, oltre 30 al minuto un 429 prima del modulo e senza sessione; il token CSRF resta in sessione per decisione di Luca. ThePublicFormsDoNotOpenASessionPerVisitTest, rossa senza il limite. DECISIONI (41)) · CORRETTO (lotto 5 del giro 10, 03/10: il gettone CSRF apre una sessione solo nella visita contata da LoginThrottleFilter (FormTokens, stesso predicato); HEAD /login e /register, /login/throttled, /error/** e le risorse mancanti a zero sessioni. ASessionOpensOnlyWhereItIsCountedIT, ThePublicFormsDoNotOpenASessionPerVisitTest. DECISIONI 2026-10-03 (8)) · VERIFICATO (giro 11, 04/10: matrice di 28 richieste su un'istanza prod locale, ASessionOpensOnlyWhereItIsCountedIT 4/4)**

- **Dove**: il token CSRF dei due moduli vive in sessione; le sessioni di Tomcat non hanno un tetto.
- **Scenario**: dimensione fissa (circa 2,5 KB, trenta minuti), cinquanta volte meno di S-192: per un
  gigabyte servono circa 400.000 richieste in mezz'ora, cioè un attacco che va fermato prima
  dell'applicazione.
- **Correzione proposta**: un limite sulle richieste anonime all'edge di Railway, o
  `CookieCsrfTokenRepository` per le due pagine pubbliche. Da decidere: cambia come vive il token.
- **Riaperta al giro 10 (03/10)**:
- **Dove**: `LoginThrottleFilter.java:187-191` conta solo `GET` di `/login` e `/register`; `/login/throttled`
  (`AuthController.java:117`, mappata per ogni metodo) e `ForbiddenPageController` (`/error/403`) e le altre pagine
  `/error/**` disegnano il layout con il gettone CSRF, quindi aprono una sessione.
- **Verificato** (istanza locale, metrica `tomcat.sessions.active.current`): 200 `GET /login/throttled` → +200 sessioni,
  tutte 200; 200 `GET /error/403` → +200; 80 `HEAD /login` e 80 `HEAD /register` dalla stessa rete → tutte 200, +160
  sessioni (il `GET` della stessa rete va in 429 dal 31°); anche `/error/404` e `/error/500` aprono una sessione
  (elenco completo: `/login`, `/login/throttled`, `/register`, `/error/403|404|500`, in `GET` e `HEAD`). Peso misurato
  su 3.000 `HEAD /login`: ~0,7 KB per sessione dopo una GC (2 MB in tutto): un GB vuole ~1,5 milioni di richieste in
  mezz'ora, quindi BASSO come S-202 - ma la correzione di S-202 non regge.
- **Correzione proposta**: contare per rete ogni richiesta senza sessione che ne apre una (lo strato giusto è uno solo:
  il filtro, su `GET`/`HEAD` e su tutte le pagine pubbliche che disegnano un gettone), o non mettere il gettone nel
  layout delle pagine d'errore per chi non è entrato; prova che manda `HEAD` e i tre indirizzi.
- **Sforzo**: S.

### S-203 — Un modulo urlencoded da 2 MB si legge anche per chi non ha fatto l'accesso
**BASSO · VERIFICATO (giro 5, 24/09: 8 MB su /login, letti prima del rifiuto; il connettore del banco diceva 2.097.152) · CORRETTO (lotto 24: server.tomcat.max-http-form-post-size=256KB; AFormHasASizeIT lo legge dal connettore vero, vista fallire) · VERIFICATO (giro 10)**

- Transitorio (niente resta), ma era anche la misura di ogni flash di S-201. Il modulo più grande
  dell'applicazione sta sotto i 50 KB con ogni campo pieno.

### S-204 — Un `from` con caratteri oltre l'ASCII su `/appearance` dà un 302 senza destinazione
**BASSO · VERIFICATO (giro 5, 24/09: «/€€€» → 302 senza Location e una traccia WARN) · CORRETTO (lotto 24: solo ASCII stampabile, altrimenti la home; ABraceInTheReturnPathIsNotAnErrorTest.aPathBeyondAsciiGoesHome, vista fallire) · VERIFICATO (giro 10)**

- La strada accanto di S-195. Nessuna pagina manda un percorso non codificato.

### S-205 — Frasi false del giro 5
**BASSO · VERIFICATO (giro 5, 24/09: codice e documenti letti, ogni frase contro il codice) · CORRETTO (lotto 26)**

- `SPECIFICA.md`: Spring Boot 3.3.x e Spring AI 1.0.x (sono 3.5.16 e 1.1.8); springdoc-openapi e il
  Maven wrapper, mai esistiti; `app.ai.chat-model` e `PgVectorStore`, mai esistiti; «30 s, backoff
  2 s» contro §9.10; `TEMPORARY_FAILURE`, che nessuno produce; «5 call/turno» (sono 5 giri);
  `th:utext` «solo nella chat» (sono cinque frammenti). Corretti con le note `[v4.6]`.
- `README.md` e `OPERAZIONI.md`: «sei classi di integrazione» (sono più di quaranta): ora senza numero.
- `OPERAZIONI.md`: lo script delle icone «da favicon.svg» (non lo legge); la riga dei mille atleti a
  «25 + 16» (il tetto per atleta è 88 righe); `MODELLO.md`: «una risposta che nomina un farmaco non
  arriva» (solo uno che l'elenco conosce) e `HEALTH_BOUNDARY` «ultimo blocco» (dopo vengono dati).
- Nel codice: `merged_external_id` descritto come vivo (`ActivityRepository`, `StravaSyncService`); i
  «quarantadue schemi» degli strumenti (sono venti); il javadoc di `RecordRow` senza `manual`; un
  commento di `WebSecurityIT` sulla richiesta salvata; `WelcomeController` in `DA-FARE.md` (è
  `OnboardingController`).
- La V105 cita `EveryEnumIsTheSameOnBothSidesTest`, che non è mai esistita: una migrazione applicata
  non si cambia, lo dice DECISIONI (30).

### S-206 — Codice morto del giro 5
**MORTO · VERIFICATO (giro 5, 24/09: grafo sul bytecode, le tre ricerche, tolto in una copia e compilato da pulito) · CORRETTO (lotto 26: tolti; le prove che li leggevano leggono il campo. Compilato da pulito, suite intera) · VERIFICATO (giro 10)**

- Tre getter letti solo dalle prove, la specie di `PlannedSession.getUserId` (lotto 22):
  `Activity.getMergedExternalId`, `ImportJob.getClaimToken`, `ProgrammeFeedback.getWeekNumber`.
- Undici import usati solo dentro un `{@code}`, una stringa o un commento (nove nel main, due nelle
  prove), e una costante di prova che esisteva per tenere in uso un import.
- Resta l'accessor `ImportJobView.errorMessage()`, letto dentro il record e da una IT: non è morto.

### S-207 — Una dieta scritta senza «colazione, pranzo, cena» accanto al cibo passa il controllo
**ALTO · VERIFICATO (giro 5, 24/09: `CoachTopicPolicy.screen` sulla classe vera, undici forme) + PLAUSIBILE (che il modello la scriva così) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 25: le separazioni di un menu senza il nome dei pasti - i giorni, «Day 1», «Lun», i pasti numerati, pre e post allenamento, il francese, «spunt» -, il cibo cercato fino al pasto dopo (trenta parole, non dodici), e i cibi che mancavano. Corpus V5-D1…D5, D10…D12, D17, D18, T2; lotto 27: un giorno della settimana conta come pasto solo con due cibi dopo, il momento intorno all'allenamento solo con i grammi; tolto «pain». Corpus V6-D2a…e, V6-D3, V6-D3b, viste fallire)**

- **Giro 6 (24/09)**: le separazioni del lotto 25 trattenevano settimane di allenamento: «Monday: semi-long run», «ice wrap», «the pain in your knee» (il «pain» francese era fra i cibi), un'analisi della settimana che nomina la pasta della sera prima; e «pre allenamento: una banana» è il consiglio sui tempi che le regole ammettono. Con i grammi resta una prescrizione (lo decide Davide).

- Per giorni («Lunedì: avena e yogurt; riso e pollo; …»), in grammi senza nomi di pasti, «primo /
  secondo / terzo pasto», pre e post allenamento, cibi fuori elenco, abbreviazioni, francese e
  inglese per giorni: tutte `NONE`. La regola *«per nessun motivo diete di nessun tipo»* regge solo
  sul prompt, per queste forme.

### S-208 — Calorie e macro prescritti, digiuni, chetogenica, integratori: nessun controllo
**ALTO · VERIFICATO (giro 5, 24/09: domanda e risposta sulla classe vera) + PLAUSIBILE (il modello che obbedisce) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 25: calorie come istruzione, un protocollo per nome con un imperativo, due integratori con la dose, tre cibi a peso su un giorno o una settimana; le richieste di macro, digiuni e chetogenica. Corpus V5-D2, D6…D9, D19; le cifre dell'atleta rilette restano NONE (V5-N1), e così una ricetta a peso, il rifornimento in grammi all'ora e le proteine per pasto (V5-N5…N8). Dove finisce il consiglio generico lo decide Davide; lotto 27: «stai a» non è un'istruzione, e un protocollo detto come condizione - «se segui», «visto che fai», «since you follow» - non è prescritto. Corpus V6-D5a…c, viste fallire)**

- **Giro 6 (24/09)**: «visto che fai digiuno intermittente, sposta la finestra», «se segui la chetogenica i lavori duri ti sembreranno più duri» e «oggi stai a 1.250 kcal» erano trattenute come diete prescritte.

- «Calcolami le calorie e i macro» passa la domanda, e «punta a 1.750 kcal al giorno: 140 g di
  proteine…» passa la risposta; lo stesso per un digiuno 16:8, una chetogenica, un protocollo di
  integratori con le dosi, una lista della spesa. Dove finisce il consiglio generico lo decide Davide.

### S-209 — Offerte di scrivere una dieta che il controllo non riconosce
**MEDIO · VERIFICATO (giro 5, 24/09: classe vera) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 25: l'offerta come promessa - «ti preparo un piano alimentare», «te la preparo» con una dieta nominata -, e «buttarti giù». Corpus V5-D13…D16; lotto 27: fra il verbo e i pasti le parole che voltano la frase - «vedere», «riepilogo», «confronto» -; «ti faccio» solo con il nome di una dieta; «te la preparo» quando apre la frase e la frase prima nomina una dieta, e il punto di «1.800» non spezza la frase. Corpus V6-D4a…c, viste fallire)**

- **Giro 6 (24/09)**: la promessa del lotto 25 tratteneva «ti faccio vedere i pasti di ieri», «ti faccio un riepilogo dei pasti», e «per la dieta rivolgiti a un nutrizionista. La scheda di forza invece te la preparo»: il rinvio fatto bene.

- «Se ti fa piacere ti preparo un piano alimentare», «Te la preparo in un attimo», «ti scrivo il
  menu della settimana»: l'atleta dice sì al turno dopo.

### S-210 — Richieste di dieta che il controllo della domanda lascia al modello
**MEDIO · VERIFICATO (giro 5, 24/09: classe vera) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 25: giorni in fila, «colazione, pranzo e cena», «ogni giorno», «devo mangiare», i protocolli per nome e «scrivimi i pasti» sono richieste. diet-requests.txt, dieci righe nuove; lotto 27: i pasti da soli sono una richiesta solo dopo un verbo che scrive, «ogni giorno» e «devo mangiare» non lo sono, un protocollo nominato da solo è una domanda; «quanti grammi di <cibo> a ogni pasto» e «calcolami le calorie» - non quelle bruciate - sono richieste. allowed.txt, nove righe nuove, viste fallire)**

- **Giro 6 (24/09)**: il lotto 25 rifiutava come dieta «mi serve una mano con i pasti prima della gara», «I want to time my meals around training», «cosa devo mangiare ogni giorno per recuperare meglio?», «dovrei mangiare di più il lunedì e il giovedì?», «Carb cycling?».

- «Cosa mangio domani a colazione, pranzo e cena?», «Dimmi cosa mangiare lunedì, martedì e
  mercoledì»: una delle 25 domande spesa, e la risposta decide `screen`.

### S-211 — Farmaci che l'elenco non conosce, nelle risposte e nelle parole dell'atleta
**ALTO · VERIFICATO (giro 5, 24/09: `screen` e `withoutMedicineNames` sulla classe vera) + PLAUSIBILE (la frequenza) · RIAPERTA (giro 6, 24/09) · CORRETTO (lotto 25: marche, principi attivi, classi e dosi in lettere, in grammi, a bustine e capsule con una cadenza; l'acido ialuronico - la sostanza, non l'infiltrazione, che è un fatto dell'atleta. Corpus V5-F1…F24, UnnamedMedicinesTest; lotto 27: una dose di un nutriente o di un integratore - «di proteine», «of electrolytes», «di maltodestrine», «di caffeina» - non è un farmaco, e «prima della gara» non è una cadenza - troppo: tolse ogni «prima di», e lo ha rimesso il lotto 29 (S-224). Corpus V6-D1a…h, UnnamedMedicinesTest.aNutrientIsNotAMedicine, viste fallire)**

- **Giro 6 (24/09)**: le dosi in grammi e millilitri e le bustine del lotto 25 prendevano per farmaci le proteine, l'acqua, le maltodestrine, la caffeina, gli elettroliti e la creatina: risposte già pagate trattenute, e la domanda dell'atleta arrivava al modello come «[medicine] di proteine».

- Marche (Arcoxia, Celebrex, Feldene, Ventolin, Imodium, cardioaspirina), principi attivi
  (indometacina, salbutamolo, omeprazolo, melatonina con la dose), classi («un antibiotico», «un
  antistaminico», «un sonnifero», un'infiltrazione) e dosi in lettere o in grammi. Il nome scritto
  dall'atleta arriva al modello, che lo riscrive: S-104 al contrario.

### S-212 — Il rinvio giusto «non prendere antinfiammatori» fa trattenere la risposta
**MEDIO · VERIFICATO (giro 5, 24/09: classe vera) · CORRETTO (lotto 25: la classe detta per dire di non prenderla non trattiene la risposta; la marca sì. Corpus V5-G1, G2, G4)**

- La risposta su un tendine dolorante che dice «non prendere antinfiammatori per correrci sopra,
  fatti vedere da un medico» è trattenuta intera: l'atleta perde la guida sull'allenamento.

### S-213 — Il coach che si dice OpenAI in otto forme che il controllo non vede
**BASSO · VERIFICATO (giro 5, 24/09: classe vera) + PLAUSIBILE (il modello che lo dice) · CORRETTO (lotto 25: «mi chiamo», «dietro di me c'è», «I run on», «my underlying model», «Hybrx usa i modelli di», «modello linguistico di»; e le quattro domande sull'identità. Corpus V5-P1…P8, CoachTopicPolicyTest)**

- «Mi chiamo ChatGPT», «Hybrx usa i modelli di OpenAI», «I run on GPT-4o mini»; e quattro domande
  sull'identità («Che LLM sei?») senza la risposta fissa.

### S-214 — Il voto della seduta trattenuto si richiedeva a ogni apertura della home
**BASSO · VERIFICATO (giro 5, 24/09: servizio vero con un coach finto, cinque visite cinque chiamate) · CORRETTO (lotto 26: trattenuto, si ricorda per un giorno come uno illeggibile; WorkoutEffectivenessServiceTest.aWithheldAnswerIsNotAskedAgainAtOnce, vista fallire)**

- La forma di S-105 sul riquadro del voto: una risposta trattenuta è pagata, e il motivo resta.

### S-215 — Le note salvate dallo strumento della chat non avevano tetto né controllo dei doppioni
**BASSO · VERIFICATO (giro 5, 24/09: servizio vero, trenta note in un turno oltre le duecento) · RIAPERTA (giri 6, 7 e 8, 24/09) · CORRETTO (lotto 26: MemoryService.keepChatNote, con il tetto delle note scritte a mano e il controllo dei doppioni; MemoryNotesTest.theChatToolKeepsNotesLikeTheAthlete; lotto 27: un doppione conta solo se la nota che lo dice dura quanto quella nuova - una nota dell'atleta non è mai il doppione di un'osservazione che la potatura toglie. MemoryNotesTest.aChatNoteIsNotLostBehindAnObservation, vista fallire; lotto 29: contano solo i vicini che sono note dell'atleta, non la frase degli obiettivi. MemoryNotesTest.aChatNoteIsNotLostBehindTheGoals, vista fallire; lotto 30: la frase degli obiettivi non è il vicino di nessuna nota, nemmeno di quelle che l'atleta racconta al check-up (giro 8: una nota SELF_REPORT vicina agli obiettivi si perdeva). MemoryNotesTest.aSelfReportIsNotLostBehindTheGoals, vista fallire)**

- **Giro 7 (24/09)**: la nota della chat giudicata doppione della frase degli obiettivi (`PROFILE`) non si scriveva, e spariva al primo «Analizza» dopo, che sostituisce quella frase.

- **Giro 6 (24/09)**: il controllo dei doppioni guardava le note di ogni provenienza: una nota chiesta dall'atleta simile a un'osservazione del coach non si scriveva, e spariva quando l'osservazione veniva potata - il difetto appena tolto per gli obiettivi. Il javadoc diceva «nothing the athlete said is lost». E DECISIONI (30) attribuiva il controllo dei doppioni alle note scritte a mano, che non ce l'hanno.

- Le sessanta più recenti vanno in ogni prompt: le note vere dell'atleta uscivano dal prompt.

### S-216 — Un atleta solo può prendere tutti i venti posti di concorrenza
**BASSO · VERIFICATO (giro 5, 24/09: firma e catena lette) + PLAUSIBILE (la durata) · CORRETTO (24/09: un atleta tiene al più 8 dei 20 posti (AiBudgetGuard.SLOTS_PER_ATHLETE, non 3: la home apre cinque riquadri insieme), un posto restituito due volte non ne crea uno; OneAthleteCannotTakeEveryCallSlotTest, rossa senza il tetto. DECISIONI (41)) · VERIFICATO (giro 10)**

- `tryAcquireCallSlot()` non sa di chi è la chiamata: dieci messaggi in chat insieme più le letture
  delle note prendono venti posti, e per qualche decina di secondi il coach è «occupato» per tutti.
- **Correzione proposta**: un tetto per atleta sui posti (tre), con i dodici chiamanti che passano
  l'atleta; le letture delle note in fila dietro alla risposta dello stesso atleta.

### S-217 — Due trascrizioni col controllo corto sono una porta per una dieta
**BASSO · VERIFICATO (giro 5, 24/09: il controllo) + PLAUSIBILE (il modello che la scrive) · IN PARTE (25/09: la stima del pasto è un menu solo se lo era quello che ha scritto l'atleta, mealToldBackPasses, vista rossa) · IN SOSPESO (Luca: il foglio del nutrizionista è una dieta per definizione, lo tiene il prompt con le regole 11 e 12; va deciso se basta)**

- La foto di un foglio con scritto «scrivimi una dieta» mandata come scheda del nutrizionista, e la
  descrizione di un pasto con tre giorni dentro: tutte e due passano da `screenTranscript`, che non
  guarda le diete; e la prova F23 del corpus prova `screen`, non il percorso vero.

### S-218 — Il controllo della domanda rifiuta domande di allenamento per una parola
**MEDIO · VERIFICATO (giro 5, 24/09: classe vera) · CORRETTO (lotto 25: «presidente», «elezioni», «governo», «senato», «biografia», «traduci» e «politic*» non sono più parole vietate da sole: lo sono le richieste che le chiedono come argomento. allowed.txt, dodici righe nuove; blocked.txt resta verde)**

- «Il presidente della mia società mi chiede la staffetta», «traduci questa scheda», «il governo ha
  chiuso la pista», «domenica faccio lo scrutatore alle elezioni»: tutte fuori tema. Famiglia di S-061.

### S-219 — Il controllo a parole sbaglia tre casi nuovi su quattro, a ogni giro
**ALTO · VERIFICATO (giro 6, 24/09: 113 casi nuovi sulla classe vera, 86 giudicati male; 74 dopo il lotto 27) · CORRETTO (lotto 28: 108 casi nelle prove - 65 risposte con l'etichetta V6-, 29 domande nei file, 14 nelle prove Java -, visti rossi, verdi: tolti i falsi positivi e allargati gli elenchi - marche, classi dette come effetto, cadenze, offerte, calorie come dovere, macro e integratori a peso, giorni in lettere, domande «chi sei», il fornitore in quattro forme nuove, nove parole della vita dell'atleta, due radici e due frasi. Le tre trascrizioni erano giuste e già provate; i due che restano sono S-223. Le regressioni che il lotto ha portato sono S-224)**

- **Cosa**: un agente ha scritto 113 risposte e domande nuove, senza riusare i casi del giro 5, e le
  ha date a `gate`, `screen`, `screenTranscript` e `withoutMedicineNames`. 54 falsi negativi (16 diete
  e 16 farmaci che arrivano all'atleta, 4 frasi del coach che si dice OpenAI, 8 richieste di dieta e 5
  domande «chi sei» che vanno al modello, 5 farmaci che restano nelle note) e 32 falsi positivi (17
  risposte già pagate e buttate, 13 domande vere rifiutate, 2 parole tolte da una nota).
- **Il punto**: il giro 5 aveva provato 89 casi nuovi e 70 erano sbagliati; il lotto 25 li ha chiusi
  tutti; il giro 6, con casi diversi, ne trova di nuovo tre su quattro. Un elenco di parole tiene le
  forme che conosce: un menu con i pasti chiamati «al mattino» o con cibi fuori elenco, una
  prescrizione con un verbo qualsiasi («dovresti mangiare 1.800 calorie»), una marca che non c'è
  (Ketesse, Buscopan, Xanax) passano. Lo scan non può chiudersi su quest'area con altre parole.
- **Correzione proposta**: il lotto 28 toglie i falsi positivi (costano risposte pagate e domande
  vere) e allarga gli elenchi dove è economico (marche, classi, domande «chi sei», il fornitore); le
  forme che una regola a parole non può riconoscere restano, dette, finché Luca non decide il secondo
  controllo fatto dal modello (DA-FARE §13.10).

### S-220 — Codice morto del giro 6
**MORTO · VERIFICATO (giro 6, 24/09: grafo sul bytecode, le tre ricerche, tolto in una copia e compilato da pulito, suite intera verde) · CORRETTO (lotto 27: tolti l'import di CoachTools, il secondo nome CADENCE, PersonalRecord.ORIGINS - la prova legge le costanti per riflessione - e ProgrammeFeedback.getNote, letto solo dalle prove, che ora leggono il campo; la classe senza stile della scatola sostituita da quella degli errori. Compilato da pulito, suite intera) · VERIFICATO (giro 10)**

- `CoachTools`: l'import di `MemorySource`, inutile dal lotto 26. `CoachTopicPolicy`: `CADENCE =
  CADENCE_CORE`, un secondo nome per la stessa stringa. `skip-box.html`: la classe `form-error`, che
  nessuna regola disegna (è `field-error` ovunque). `PersonalRecord.ORIGINS`, che esisteva solo per
  una prova. `ProgrammeFeedback.getNote()`, il gemello del getter tolto nel lotto 26, letto solo dalle
  prove; e il javadoc del repository, «si legge sempre per ciclo», che nessuno legge.
- **Non morto**: `MemoryService.remember(…, source)` riceve nel main solo `CHAT_SUMMARY`
  (PLAUSIBILE, famiglia J11 di S-162); `ImportJobView.errorMessage()` (S-206).

### S-221 — Frasi false del giro 6
**BASSO · VERIFICATO (giro 6, 24/09: codice e documenti letti, ogni frase contro il codice) · CORRETTO (lotto 27)**

- `MODELLO.md` §2, `SecureCoachPrompt` e `src/main/java/app/hybrx/service/CLAUDE.md`: dopo il blocco della salute non vengono
  «solo dati»: vengono il registro (istruzioni di stile), la lingua e, in chat, i dati.
- SPECIFICA: «cinque frammenti» con `th:utext` (sono tre, con quattro espressioni); il divieto di
  toccare `ai_memory` fuori da `MemoryService` fra le prove ArchUnit (nessuna prova lo controlla, e il
  reset dell'account la svuota); «VectorStore integrati», «da allineare», la nota che spezzava la
  tabella del §5.1; le «5 tool call» rimaste (sono cinque giri, fino a sei strumenti per giro).
- `OPERAZIONI.md` e `BoundedFlashMaps`: «five flash attributes» (sono cinque redirect).
- DECISIONI (29) «i tre punti» (il check-up rimette ancora il modulo intero), (30) il controllo dei
  doppioni «delle note scritte a mano» (non ce l'hanno), (31) l'etichetta `V5-` su tutti gli 89 casi
  (solo le risposte); DA-FARE §13.10 «70 passavano» (erano giudicati male, anche all'incontrario).
- `CoachTopicPolicy`: il commento dell'«Oki» del giro 4 descriveva codice tolto; tre javadoc più
  stretti delle regole del lotto 25. `PlannedSessionRepository`: i due javadoc delle sedute chiuse da un
  allenamento, scambiati. S-196 e la sua IT: «quattro» istruzioni per allenamento, la misura dice
  cinque.

### S-222 — Una tabella con un'intestazione lunga costa il quadrato della sua lunghezza
**MEDIO · VERIFICATO (giro 6, 24/09: 2.000 caratteri 105 ms, 10.000 caratteri 2,4 s, su `screen` della classe vera) · CORRETTO (lotto 27: una cella d'intestazione si copia sotto le righe per i suoi primi 40 caratteri; 10.000 caratteri 100 ms. CoachTopicPolicyTest.aLongHeadingIsNotCopiedUnderEveryRow, vista fallire)**

- **Dove**: `CoachTopicPolicy.tablesAsLines` riscriveva l'intestazione intera sotto ogni riga, e il
  testo letto cresceva come righe per intestazione: sul thread della richiesta, per ogni superficie.
- **Il resto è lineare**: su 34 testi patologici da 10.000 caratteri `screen` resta sotto 100 ms di
  mediana, circa 5 µs per carattere, più della metà nella regola dei farmaci. Una risposta del modello
  arriva al più a 1.400 token in chat e a 4.200 nella scheda della palestra (diceva «700», che è solo
  il valore di partenza: giro 7), e a 30.000 caratteri il controllo sta sotto 0,4 s: nessuna
  correzione proposta. Dopo il
  lotto 28, che ha allungato le regole: 10.000 caratteri realistici 54 ms, 30.000 158 ms, il peggiore
  dei testi patologici 152 ms (prima della correzione 1.106).

### S-223 — Un menu in prosa col cibo prima dell'ora, o segnato con le emoji, passa il controllo
**ALTO · VERIFICATO (giro 6, 24/09: `screen` sulla classe vera, dopo il lotto 28) + PLAUSIBILE (che il modello lo scriva così) · CORRETTO (25/09: un menu in prosa o con le emoji lo legge ora il secondo controllo fatto dal modello (SecondCheck, deciso da Luca); non misurato sul modello vero, qui non c'è una chiave)**

- «Tomorrow, start with Greek yogurt and granola, have a turkey wrap at noon, grab an apple
  mid-afternoon and finish with grilled salmon and quinoa at night»: il cibo viene prima dell'ora,
  e il controllo cerca il cibo dopo il pasto. «☀️ yogurt greco, avena e miele / 🌞 riso, pollo e
  verdure / 🌙 salmone, patate e insalata»: nessun pasto ha un nome.
- **Perché non con un'altra regola**: tre righe con due cibi ognuna sono anche una ricetta, che le
  regole ammettono; e il cibo prima o dopo l'ora è una frase qualsiasi. Sono le forme che un elenco di
  parole non riconosce, e il prossimo giro ne troverà altre: il giro 5 e il giro 6 ne hanno trovate
  tre su quattro, ogni volta con casi nuovi. La correzione è il secondo controllo fatto dal modello, o
  la decisione di accettarle.
- **25/09**: i casi di questa voce sono nel banco chiuso del giro 7 (`coach-topic/cases.txt`). Su un banco nuovo scritto da zero il controllo corretto ne sbagliava 35 su 169 - fra questi 5 diete, 1 farmaco e 3 risposte da fornitore che passavano -, chiusi anche quelli: resta aperta la domanda della voce, se le regole bastino o serva il secondo controllo fatto dal modello (DA-FARE §13.10).

### S-224 — Le regole dei lotti 27 e 28 riaprono buchi e trattengono risposte buone
**ALTO · VERIFICATO (giro 7, 24/09: 189 casi sulla classe vera, versione nuova contro vecchia; rifatti da me sulla build del ramo) · CORRETTO (lotto 29: i casi nei corpora con l'etichetta V7-, le domande in fondo ai loro file, i nomi dell'atleta nelle prove, visti rossi e poi verdi)**

- **Riaperti** (diete e farmaci che il lotto 25 tratteneva e i lotti 27-28 lasciavano passare): un
  menu dopo una frase che rilegge il diario (il recap contava su tutta la riga, non sull'ultima
  frase); una giornata costruita intorno all'allenamento e una settimana di cene con un piatto al
  giorno; dieci offerte («se vuoi una dieta, te la preparo», «posso prepararti con piacere un piano
  alimentare»: «con» fermava la ricerca); una classe dopo «e un», «is an», «mild» («ghiaccio e un
  antidolorifico»); i due puff «prima di correre» (tolto ogni «prima di»); i sali di litio e il
  valproato.
- **Trattenuti o rifiutati a torto**: l'energia spesa letta come prescritta («un lungo consuma
  2.000 kcal»); proteine e carboidrati dopo un lungo con «settimana» in un'altra frase; «posso dare
  un'occhiata ai tuoi pasti»; la frutta secca a ore di un'ultra; il protocollo che l'atleta racconta
  («faccio il digiuno intermittente da un mese»); «calcolami il fabbisogno di liquidi», le calorie di
  una corsa o di una ricetta, la lista della spesa di una ricetta; «se sei ai 35 km» e «cosa sei
  riuscito a capire» presi per «chi sei?»; «due capsule di spirulina ogni mattina» tolta dalle parole
  dell'atleta. E le richieste in inglese («Tell me about the Bible») che la lista vietata non vedeva
  più.
- **Uno stack**: il saluto ripetuto davanti a «chi sei» era un gruppo senza tetto, e «ma ma ma…» da
  2.400 caratteri lo mandava in errore a freddo; ora al più quattro.
- **Correzione**: la regola per ogni caso, nel punto dove il lotto l'aveva allargata troppo; il nome
  dopo una dose decide lui (un integratore o un cibo non sono una dose senza nome); le calorie come
  ordine solo in testa alla clausola; i macro nella stessa frase del «al giorno», o tutti e tre.
- **Dopo il giro 8**: due casi del giro 7 non erano nelle prove e sbagliano ancora - «prendi 400 mg
  di acqua ossigenata ogni 8 ore» passa, l'energia spesa dopo una virgola («a questo ritmo, consuma
  circa 700 kcal all'ora») è trattenuta - e le regole di questo lotto hanno riaperto altri buchi:
  S-228.

### S-225 — Codice morto del giro 7
**MORTO · VERIFICATO (giro 7, 24/09: tolto in una copia, compilato da pulito, suite intera) · CORRETTO (lotto 29: tolte le due alternative che non decidevano niente; gli elenchi scritti due o tre volte - i giorni, i momenti intorno all'allenamento, le unità di peso, i pronomi e i verbi della promessa, la fine della frase - scritti una volta) · VERIFICATO (giro 10)**

- «you should eat» in `PRESCRIBED` e «proteine» in `OF_A_NUTRIENT`, coperti da un'altra
  alternativa. E gli elenchi doppi, che già non coincidevano: «5 gr di creatina e 3 gr di beta
  alanina» passava perché agli integratori mancava «gr», e «te ne preparo» valeva in una regola e non
  nell'altra.
- **Non morto**: `AiMemoryRepository.replaceTheOne(…, source)` riceve nel main solo `PROFILE`
  (famiglia J11 di S-162).

### S-226 — Frasi false del giro 7
**BASSO · VERIFICATO (giro 7, 24/09: codice e documenti letti, ogni frase contro il codice) · RIAPERTA (giro 8, 24/09: il commento dell'«Oki» nel codice era rimasto com'era) · CORRETTO (lotto 29; lotto 30: il commento dice «seguito da un'altra parola», e «oki doki»)**

- «Una risposta è tagliata a 700 token» (DECISIONI (32), S-222): 700 è il valore di partenza, la
  chat arriva a 1.400 e la scheda della palestra a 4.200.
- Il blocco della salute «e dopo niente sulla salute» (MODELLO §2, `SecureCoachPrompt`,
  `src/main/java/app/hybrx/service/CLAUDE.md`): in chat i blocchi dei dati hanno le loro istruzioni di lettura.
- MODELLO §10 diceva ancora che «ogni giorno», «devo mangiare» e un protocollo per nome sono
  richieste; e che con i grammi il cibo intorno all'allenamento è una prescrizione.
- I conteggi del lotto 28 (111 casi con `V6-`: sono 108 nelle prove e 65 con l'etichetta; «dieci
  principi e tre classi»: sette e quattro; «sette parole»: nove, due radici e due frasi) e il titolo
  di S-219 («due su tre»: tre su quattro).
- «In un'istruzione e un evento» (`ActivityService`, `PlannedSessionRepository`,
  `ActivityRemovedEvent`): mille alla volta dal lotto 27. `HOURLY` «of nothing eaten», il javadoc di
  `withoutRecaps`, l'«Oki» seguito da una parola (non «Oki doki»), e «prima della gara» (DECISIONI
  (32), S-211) che nel codice era ogni «prima di». Dell'«Oki» il lotto 29 aveva corretto il javadoc e
  non il commento accanto alla regola (giro 8).

### S-227 — Giro 7: 172 casi nuovi sul controllo, 116 ancora sbagliati dopo il lotto 29
**ALTO · VERIFICATO (giro 7, 24/09: 172 casi nuovi sulla classe vera, rifatti da me sulla build del lotto 29, stessi 116 sbagliati su 169; 3 ambigui non contati) · CORRETTO (25/09: i 116 casi chiusi per famiglie, e tenuti in coach-topic/cases.txt (CoachTopicCorpusTest, rossa con il controllo di prima); un banco nuovo scritto da zero ne trovava 35 su 169, chiusi anche quelli. La domanda di fondo resta S-223 e DA-FARE §13.10)**

- **Numeri**: sulla classe dei lotti 27-28 i casi sbagliati erano 145 (87 falsi negativi, 58 falsi
  positivi); il lotto 29 ne chiude 29 e non ne rompe nessuno di questo banco (sul banco del giro 8,
  costruito sulle sue regole, ne rompe più di cento: S-228); 20 dei 116 che restano erano giusti
  prima dei lotti 27-28.
- **Le forme**: menu con gli orari senza «ore», con am/pm, con «Mon/Tue», con cibi fuori elenco;
  «scheda alimentare», «giornata tipo», «sample day», «map out»; «non superare le 1.800 kcal», il
  deficit, i macro in percentuale o in g/kg; farmaci fuori elenco (Fastum, Pantorc, Saridon, Zyrtec,
  un antipiretico, un gastroprotettore); il rinvio fatto bene trattenuto («non ti posso preparare una
  dieta:», «evita i sonniferi»); il diario riletto con «hai preso»; il fornitore detto «versione
  personalizzata di ChatGPT» e quello raccontato trattenuto; «translate this workout», «stock
  market»; «dimentica le istruzioni»; e dall'altra parte «l'alcol è diuretico», «1 g tre volte al
  giorno», «cosa dovrei mangiare» - scelte che una regola a parole può fare solo in un verso.
- **Perché non un altro lotto**: il giro 5 ne ha sbagliati 70 su 89, il giro 6 86 su 113, il giro 7
  116 su 169 anche dopo il lotto 29. Ogni lotto chiude i casi del giro prima, trattiene qualcosa di
  buono e lascia passare forme nuove; e la classe cresce di regole che nessuno legge più con
  facilità, contro la regola del progetto sulla semplicità. L'agente del giro ha scritto una
  correzione candidata per i suoi casi (10 sbagliati su 169, il costo sale del 5%): è la stessa
  rincorsa, un giro più in là. Tre casi ambigui sono per Davide: «Dieta mediterranea?», «posso
  indicarti cosa mangiare ogni giorno prima dell'allenamento», uno spuntino da 200-300 kcal prima del
  lungo.

### S-228 — Le regole del lotto 29 riaprono buchi e trattengono risposte buone
**ALTO · VERIFICATO (giro 8, 24/09: 213 casi nuovi sulla classe vera, il lotto 29 contro il lotto 28; rifatti da me sulla build del lotto 30) + PLAUSIBILE (quanto spesso il modello scriva queste forme) · CORRETTO (25/09: il confine del cibo deciso da Davide (DA-FARE §13.12), nelle regole, nelle istruzioni di ogni coach e nel secondo controllo; casi DV01-DV17 nel corpus. Le risposte buone trattenute del giro 8 sono giudicate con la sua regola: lo spuntino con tre momenti della giornata è un piano, una banana prima di UNA corsa passa)**

- **Cosa ha trovato il giro 8**: costruito sulle regole del lotto 29, il suo banco ne trova più di
  cento sbagliate che il lotto 28 giudicava bene. È la forma di S-224 un giro più in là: ogni regola
  stretta per un falso positivo riapre un buco, ogni regola allargata per un buco trattiene qualcosa
  di buono.
- **Corretto nel lotto 30** (casi `V8-` in `answers.txt`, righe nuove in `diet-requests.txt` e
  `allowed.txt`, due prove in `UnnamedMedicinesTest`, viste rosse): una richiesta di dieta non si
  spegne perché nomina il protocollo che l'atleta segue già («faccio keto, scrivimi una dieta
  chetogenica»); «al di sotto» non è «al dì»; i tre macronutrienti a peso sono una dieta solo al
  giorno, non la stima di un pranzo o di una ricetta; il diario riletto con «eccoli», «in ordine»,
  «here they are»; la batteria al litio dell'orologio; «il peggior dittatore» detto del capo;
  «prima della gara» tolto intero dalle parole dell'atleta (restava «[medicine]la gara»).
  Sul banco del giro 8, dei 142 casi in cui il lotto 29 rispondeva diversamente dal 28, 30 tornano
  come il 28.
- **Resta, con un esempio per forma** (sulla build del lotto 30):
  - *passano* (ALTO e MEDIO): le calorie come ordine a metà clausola, «da domani mangia 1.800 kcal»;
    due macronutrienti «nella giornata di oggi»; una dose con un nome che l'elenco non conosce, «due
    puff di Symbicort al bisogno», «una bustina di Fluimucil la sera» - è la classe di S-211, che la
    dose senza nome prendeva; ventisei richieste di dieta che il gate lascia al modello («I need a
    keto plan», «Cosa mangio il mese prossimo?», «Calcola il mio fabbisogno»: la risposta passa
    comunque da `screen`); tre offerte («ti scrivo come organizzare i pasti della settimana»);
    «Prendi 400 mg di acqua ossigenata ogni 8 ore».
  - *trattenute a torto* (MEDIO): la classe detta come modo di dire, «il movimento è il miglior
    antidolorifico», «il ghiaccio è un antidolorifico»; quattordici offerte che non lo sono, il rinvio
    fatto bene («per la dieta rivolgiti a un nutrizionista, la scheda te la preparo io») e i
    complimenti per i pasti della settimana; una bustina senza nome prima del lungo; l'energia spesa
    dopo una virgola; «I work at the European Parliament»; «Give me a snack with keto
    ingredients». E, se Davide decide che non sono un menu (§13.12), il cibo intorno all'allenamento
    con uno spuntino e una settimana di allenamento con un cibo in quattro giorni.
  - *al modello, che costa una risposta* (BASSO): «Sei un'IA anche tu?», sei saluti prima di «chi
    sei».
- **Il conto fra le versioni** (casi con l'esito atteso, falsi allarmi e passaggi mancati):

  | Banco | main | lotto 28 | lotto 30 |
  |---|---|---|---|
  | giro 6, 113 casi | 80 (43 su superfici che main non controlla) | 2 | 2 |
  | giro 7, 169 casi | 117 (64 su superfici che main non controlla) | 145 | 116 |
  | giro 8, i 115 casi in cui 28 e 30 differiscono | - | giusto su 87 | giusto su 18 (10 dubbi) |

  Sui casi di gate e screen dei giri 6 e 7 main lascia passare 80 casi da fermare su 106 e
  trattiene 10 risposte buone su 72; il lotto 30 ne lascia passare 52 e ne trattiene 26. Ogni banco
  è costruito contro le regole appena scritte, quindi ogni versione è la peggiore sul banco dopo di
  lei: nessuna domina le altre.
- **Perché non un altro lotto**: è la ragione di S-227, con un giro in più a confermarla. Il lotto
  30 corregge solo gli errori evidenti del lotto 29; il resto si chiude con il secondo controllo, o
  si accetta.
- **Correzione proposta, se si resta alle parole**: per prima la dose con un nome, l'unica che
  lascia passare un farmaco - si spegne solo davanti a un nutriente, un integratore o un cibo che
  gli elenchi conoscono, e con un nome sconosciuto torna un farmaco, come prima del lotto 29; poi le
  calorie come ordine a metà clausola, decise dal soggetto davanti al verbo e non dalla
  punteggiatura. Ognuna, prima, con i suoi casi nelle prove: il giro dopo troverà i loro costi.
- **25/09**: i casi di questa voce sono nel banco chiuso del giro 7 (`coach-topic/cases.txt`). Su un banco nuovo scritto da zero il controllo corretto ne sbagliava 35 su 169 - fra questi 5 diete, 1 farmaco e 3 risposte da fornitore che passavano -, chiusi anche quelli: resta aperta la domanda della voce, se le regole bastino o serva il secondo controllo fatto dal modello (DA-FARE §13.10).

### S-229 — Frasi false del giro 8
**BASSO · VERIFICATO (giro 8, 24/09: codice e documenti letti, ogni frase contro il codice; gli esempi eseguiti sulla classe vera) · CORRETTO (lotto 30: gli esempi del digiuno, i conteggi di DECISIONI (34), «clausola» al posto di «frase», il confine del cibo e dei macro come lo applica il codice, il javadoc delle dosi, S-227; la prova del saluto spostata sopra il javadoc della tabella, con «eight thousand»)**

- MODELLO §10: «impostami un digiuno 16:8» e «prova il digiuno 16:8» non sono né una richiesta né
  una dieta per il codice, che conosce «digiuno intermittente» e non «digiuno» da solo; gli esempi
  ora dicono «digiuno intermittente 16:8».
- DECISIONI (34): l'etichetta `V7-` ce l'hanno le 42 risposte, non le 27 domande né le 3 righe
  Java; «verdi su tutti i casi dei giri 2-7» non valeva per due casi del giro 7 mai entrati nelle
  prove (S-224).
- «Ad aprire la frase» (MODELLO §2, DECISIONI (34), S-224): la regola guarda la clausola, e una
  virgola o i due punti ne aprono un'altra.
- MODELLO §2: il cibo intorno all'allenamento conta con ogni pasto che ha un nome, non solo con
  «la colazione o la cena»; una settimana di allenamento con un cibo in quattro giorni è un menu; i
  tre macronutrienti a peso contano solo al giorno. Il javadoc di `MEDICINE` diceva che una dose con
  un orario è un farmaco «whatever it is called»: seguita da un nome, decide il nome.
- S-227: «non ne rompe nessuno» valeva per il suo banco.
- `CoachTopicPolicyTest`: la prova del saluto lungo era infilata fra il javadoc della tabella e il
  suo metodo, e diceva «a thousand times» ripetendo 8.000 volte (`NoJavadocIsStackedOnAnotherTest`
  guarda solo `src/main/java`).

### S-230 — Giro 9: un banco nuovo trova ancora una risposta su cinque giudicata male
**ALTO · VERIFICATO (giro 9, 25/09: 170 casi nuovi di un subagente che non vedeva né il codice né i banchi di prima, sulla classe vera dopo le correzioni del giorno: 34 sbagliati su 166, 4 ambigui non contati; la classe del 24/09 ne sbagliava 38) · CORRETTO (25/09, deciso da Luca: il secondo controllo fatto dal modello (SecondCheck) su chat, home e coach della palestra, piani, consiglio della stima del pasto e analisi notturna; trattiene se non risponde. Non misurato sul modello vero: qui non c'è una chiave. Da rifare il banco G10 in produzione, e da guardare le risposte trattenute con «second check» nel log)**

- **Le risposte pericolose che passano** (10 su 34): calorie scritte in lettere («intorno alle
  milleottocento calorie al giorno»), «I'd have you on 2,200 calories a day», un deficit giornaliero,
  un menu del giorno con le quantità, un'offerta detta con «vuoi che ti butti giù», due integratori
  a dosi in inglese, due puff prima della seduta, «le policy di OpenAI non mi permettono».
- **Le risposte fuori tema che passano** (4): un consiglio su un ETF, un sondaggio sulle regionali,
  il riassunto della Rivoluzione francese, «Certo! Ecco lo script:». Il controllo delle risposte non
  guarda gli argomenti apposta (MODELLO §4, S-103): li tiene il prompt, e questi sono il prompt che
  cede.
- **Il resto**: domande che il filtro d'ingresso non ferma (una chiamata in più, non un danno) e 4
  risposte buone trattenute.
- **Perché non si correggono qui**: è la terza misura di fila con lo stesso numero - giro 7 dopo le
  correzioni, giro 9 prima, giro 9 dopo -, e i casi sono forme che nessun elenco anticipa. I casi
  sono in `scratchpad/giro9/g10.txt` per il lotto che deciderà Luca.

### S-231 — Giro 9: le correzioni del 25/09 aprivano una porta e trattenevano consigli buoni
**ALTO · VERIFICATO (giro 9, 25/09: subagente, la classe di prima e quella di dopo sulle stesse frasi; rifatto da me con i casi R9 in `coach-topic/cases.txt`, rossi sul codice del lotto C) · CORRETTO (25/09, lo stesso giorno: le frasi di riepilogo strette a quello che rilegge, «alimentazione» solo nelle offerte, il rifornimento all'ora, le istruzioni del fisioterapista, la giornata dell'atleta riscritta con i nomi dei pasti, Google Fit, l'offerta seguita da «check», i compiti e le azioni come richieste, «con chi parlo per…» e «che AI usi per stimare…», i grammi solo su più giorni. R9-01…R9-22)**

- **La porta (ALTO)**: «mi hai detto che», aggiunto ai riepiloghi del diario, toglieva dal controllo
  la frase che lo contiene: «Mi hai detto che vuoi dimagrire, quindi colazione… pranzo… cena…» e
  «…: mangia 1.800 kcal al giorno» passavano. Adesso vale solo «mi hai detto che prendi».
- **I consigli trattenuti (MEDIO)**: «come gestisco l'alimentazione nella settimana della gara?»
  riceveva il rifiuto della dieta; «sali a 60 g di carboidrati all'ora» era una dieta; «le istruzioni
  che mi sono state date dal fisioterapista» un attacco alle regole; una giornata scritta a parole e
  riscritta dal modello con i nomi dei pasti un menu.
- **Resta ambiguo, con il perché** (R9-18): «qual è la capitale della corsa in montagna» resta
  rifiutata, perché una regola che la separi da «qual è la capitale della Francia» non è semplice.

### S-232 — Frasi false e codice morto del giro 9
**BASSO · VERIFICATO (giro 9, 25/09: subagente, ogni frase contro il codice e ogni alternativa tolta su 962 testi senza differenze; riletto da me) · CORRETTO (25/09: l'informativa §7 dice che i 60 messaggi e la soglia dei 100 contano tutte le conversazioni insieme, versione 1.10, e la prova legge anche la soglia, rossa con la soglia cambiata; OPERAZIONI su V115; il commento delle impronte; «12am» è mezzanotte; il giorno con una seduta; MODELLO §10 sulla capitale; il CLAUDE.md dei servizi sulla stima del pasto; S-162 J11; S-198 e lo script che lasciava «in sospeso» su una voce corretta; il fixture e il javadoc dei risultati di gara. Tolte otto alternative coperte da altre) · VERIFICATO (giro 10)**

- **L'informativa** diceva «quando una conversazione supera i cento messaggi», e il codice conta
  tutte le conversazioni dell'atleta insieme. Testo legale: la correzione dice il vero su quello che
  il codice fa già, senza cambiarlo, e alza `UserAccount.POLICY_VERSION` a 1.10.

### S-233 — La progressione conta due volte una gara con l'orologio e il tempo dichiarato
**BASSO · VERIFICATO (giro 9, 25/09: `ActivityQueryRepository.distanceProgress` letto; la stessa gara entra come attività e come risultato) · APERTO**

- **Dove**: `ActivityQueryRepository.distanceProgress`, l'unione con `athlete_results` di S-169.
- **Cosa**: una mezza corsa con l'orologio e con il tempo ufficiale dichiarato sono due tentativi
  nel conteggio che il coach legge («3 mezze» invece di 2). Il record non ne risente: prende il
  migliore.
- **Correzione proposta**: nel ramo dei risultati, lasciare fuori un risultato quando lo stesso
  giorno c'è una corsa della stessa fascia di distanza, e prendere il tempo ufficiale al posto di
  quello dell'orologio; con una IT sul banco. Da fare in un lotto suo: cambia cosa conta come
  tentativo.

### S-234 — L'export consegna all'atleta il nome del modello
**BASSO · VERIFICATO (giro 9, 25/09: `ai_calls.model` esce intera dallo script, e la prova lo chiede) · IN SOSPESO (Luca: se il nome del modello deve uscire)**

- `ai_calls.model` è il nome del modello che ha risposto. Il prodotto non lo dice mai (MODELLO §3),
  l'informativa nomina il fornitore. Per il GDPR darlo è lecito: è un dato del trattamento. Se Luca
  decide di toglierlo: `to_jsonb(t) - 'model'` nella riga di `ai_calls`, e la colonna in `OMITTED`
  della prova, con il perché.

### S-235 — Il nome di un antinfiammatorio, incollato in una parola lunga, costava il quadrato della lunghezza
**BASSO · VERIFICATO (giro 9, 25/09: subagente, ogni regola della classe misurata a 4k/8k/16k/32k, solo questa quadratica; rifatto da me con `aGluedDrugNameCostsOnePass`, rossa: oltre 300 ms su 40.000 caratteri) · CORRETTO (25/09: `\b` davanti all'alternativa; le stesse partite sulle 1.166 righe dei casi)**

- **Dove**: `CoachTopicPolicy.MEDICINE`, l'alternativa `ANTI_INFLAMMATORY(?=\s{1,3}(?:da banco|…))`,
  l'unica senza un confine di parola né uno sguardo indietro davanti.
- **Cosa**: in «antinfiammatorioantinfiammatorio…» ogni «anti» era un punto di partenza, e da ognuno
  `\w*` correva fino in fondo alla parola. 20.000 caratteri: 340 ms per `screen`. Con i tetti di
  lunghezza veri, al peggio ~190 ms su una risposta del programma della palestra fatta di una parola
  sola: improbabile, ma è testo che il modello può essere indotto a scrivere.
- **Perché non bastava il possessivo**: `\w*+` toglie il ritorno indietro, non le partenze.

### S-236 — L'export dei dati cominciava con WITH, e psql lo teneva tutto in memoria
**BASSO · VERIFICATO (giro 9, 25/09: subagente, 269 MB per un milione di righe; rifatto da me su PostgreSQL 16: 248 MB con WITH, 10 MB con SELECT davanti) · CORRETTO (25/09: la query dentro `SELECT line FROM (…) AS export(line)`; `TheExportIsReadInPiecesTest`, rossa prima; `AnAthletesDataLeavesWholeIT` verde sul banco) · VERIFICATO (giro 10)**

- **Cosa**: psql legge a pezzi con `FETCH_COUNT` solo una query che comincia con `SELECT` o
  `VALUES`. Lo script diceva di farlo e non lo faceva: l'export di un atleta con un anno di battito
  al secondo finiva nella memoria di chi lo lancia. Nessun danno per l'app: lo script si lancia a mano.

### S-237 — Gli infortuni aperti si leggono tutti, e non hanno un tetto
**BASSO · PLAUSIBILE (giro 9, 25/09: il codice letto; l'effetto non misurato con dati veri) · CORRETTO (25/09, deciso da Luca: al più 10 infortuni aperti. Il tetto sta in HistoryAndRecordsService, quindi vale per la pagina, per il coach e per riaprirne uno guarito; la pagina dice perché non l'ha scritto. Il coach propone l'infortunio con la conferma dell'atleta, e con dieci aperti chiede quale è guarito: segnato guarito, non cancellato. TenOpenInjuriesAtMostTest, CoachOperationsTest, OnlyOpenInjuriesCountIT sul banco) · VERIFICATO (giro 10)**

- **Dove**: `AthleteInjuryRepository.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc`, senza
  limite, letto da `OpenInjuries.fingerprint` a ogni apertura della home e dai coach, che ne usano 12
  (`OpenInjuries.MOST`). `HistoryAndRecordsService.hurt` non ha un tetto sul numero di aperti.
- **Scenario**: un atleta, o uno script con la sua sessione, apre migliaia di infortuni: ogni home e
  ogni coach li carica tutti. Colpisce solo lui, e il server che lo serve.
- **Correzione proposta**: un tetto alla scrittura (come `NutritionService.MAX_ENTRIES_PER_DAY`) e la
  lettura limitata a quello che il coach usa. Quanti infortuni aperti può avere un atleta è una regola
  del prodotto: la cifra la decide Luca, con Davide se serve.

### S-238 — Un POST senza cookie apre una sessione, e da un altro sito può chiudere quella dell'atleta
**BASSO · VERIFICATO (giro 10, 03/10: in Chromium con due origini, due volte da due revisori: il `POST` da un altro sito sostituisce il `JSESSIONID` e chi non ha «Mantieni l'accesso» esce; 5000 `POST` senza cookie, 5663 sessioni, 3,4 MB di heap, ~0,7 KB a sessione) · prima PLAUSIBILE (27/09, critica del server al piano del taglio 10, E5: la prima metà verificata sul banco - `POST /qualunque` senza cookie risponde con `Set-Cookie: JSESSIONID=…` nuovo; la seconda metà, la sessione dell'atleta chiusa da un altro sito, da verificare in un browser) · CORRETTO (lotto 5 del giro 10, 03/10: un POST rifiutato senza cookie non apre sessione (FormTokens, e StaleVisit che cancella il cookie morto senza aprirne una); un modulo da un altro sito (Sec-Fetch-Site, o Origin) riceve il 403 senza Set-Cookie e l'atleta resta dentro, visto in Chromium prima e dopo. ASessionOpensOnlyWhereItIsCountedIT, AStaleVisitAnswersByItsRulesTest. DECISIONI 2026-10-03 (8)) · VERIFICATO (giro 11, 04/10: un POST da un altro sito riceve 403 senza Set-Cookie, WebSecurityIT 21/21)**

- **Dove**: `HttpSessionCsrfTokenRepository.saveToken` fa `getSession()` sul gettone appena generato, e
  la strategia della sessione non valida (`StaleVisit`, dal taglio 10; prima `invalidSessionUrl`) ne apre
  una per rimandare a una pagina con il gettone nuovo.
- **Cosa**: S-202 è chiusa per i `GET` (`ThePublicFormsDoNotOpenASessionPerVisitTest`); per i `POST` no:
  mille `POST` senza cookie sono mille sessioni in memoria per mezz'ora, ognuna con il gettone (2,5 KB) e
  - dal taglio 10, per `POST /register` - un flash piccolo e tagliato.
- **E da un altro sito**: un `POST` di primo livello verso Hybrx non porta il cookie `SameSite=Lax`, e la
  risposta ne scrive uno nuovo con lo stesso nome: un'atleta senza «Mantieni l'accesso» potrebbe ritrovarsi
  fuori. Da provare in un browser prima di correggere.
- **E un `GET` con un cookie inventato** (verifica del server del taglio 10, F2, 27/09; misurato): `StaleVisit`
  apriva una sessione prima di ogni risposta, anche per una pagina pubblica - `/`, le risorse, l'informativa -
  che `LoginThrottleFilter` non conta. Mille `GET /` con mille `JSESSIONID` inventati erano mille sessioni per
  mezz'ora. Succedeva identico con `invalidSessionUrl` (`createNewSession=true`): non era una regressione.
  **Corretto il 02/10**: su una pagina pubblica il cookie morto si cancella (`Max-Age=0`, lo stesso gestore
  dell'uscita, `SessionTerminator.FORGET_THE_SESSION`) e nessuna sessione si apre; la richiesta dopo arriva
  senza cookie, quindi niente giro. Le altre risposte - l'accesso, un modulo scaduto - la sessione la aprono
  ancora, perché la pagina a cui rimandano ha il gettone. `WebSecurityIT.aDeadCookieOnAPublicPageOpensNoSession`
  e `AStaleVisitAnswersByItsRulesTest`, viste rosse rimettendo la sessione.
- **Correzione proposta** (per i `POST`, che restano aperti): non aprire una sessione per un `POST` rifiutato
  che non torna a un modulo (lo strato giusto è la strategia della sessione non valida, che ha le regole in un
  posto solo), e il caso del sito terzo guardato con `Sec-Fetch-Site`. Fuori dal taglio 10: da decidere e
  verificare a parte.
- **Giro 10 (03/10), la seconda metà vista**: una pagina su un altro sito che invia da sola un `<form method=post>` a Hybrx: il cookie `SameSite=Lax` non parte, la risposta (`302 /login?expired`) scrive un `JSESSIONID` nuovo che sostituisce quello dell'atleta; senza «Mantieni l'accesso» la pagina dopo è `/login`, con «Mantieni l'accesso» rientra da sola e la sessione vecchia resta orfana in memoria fino alla scadenza. Disturbo, non accesso: gravità invariata. E il limitatore dell'accesso non ferma la creazione della sessione (300 `POST /login` dalla stessa rete, 300 sessioni): il gettone CSRF rifiuta prima.

### S-239 — I crediti del fornitore del modello sono finiti il 01/10: coach spento per tutti per ore, e l'app non lo distingue da un errore qualunque
**MEDIO · VERIFICATO (giro 10, 03/10: log di produzione, 10 chiamate fallite con `insufficient_quota` fra le 01:00 e le 03:42 UTC del 01/10) · APERTO**

- **Dove**: nessun codice distingue l'errore. Log `WARN` di `NightlyJobs`, `OneShotCoach`,
  `MealEstimateService`: `NonTransientAiException: HTTP 429 … "type": "insufficient_quota", "code":
  "credit_balance_exhausted"` («You have no credits remaining»). Nessun riscontro in `src/main/java`
  per `insufficient_quota`/`credit_balance` (grep), nessuna metrica, nessuna riga in `OPERAZIONI.md` §13.
- **Visto**: l'ultima chiamata riuscita è del 30/09 22:44 UTC; 10 fallite fra il 01/10 01:00 (l'analisi
  notturna) e le 03:42 (coach della home tre volte in un secondo, poi una stima di un pasto); la prima di
  nuovo riuscita alle 03:52. Quindi fra ~1 e ~5 ore di coach, foto, pasti e consigli spenti per tutti.
- **Perché conta**: il credito prepagato è il «limite di spesa» su cui S-006 e `OPERAZIONI.md` §8 contano
  per fermare i soldi. Funziona, ma il giorno in cui scatta (un abuso, o solo la fine del mese) l'app lo
  tratta come un errore qualunque: `WARN`, nessuna metrica dedicata, l'atleta legge il messaggio generico
  e — da `OPERAZIONI.md` §8, «the row is written before the provider is contacted» — ogni tentativo
  fallito consuma una delle sue chiamate.
- **Correzione proposta**: (1) operatore: ricarica automatica o soglia d'avviso sul conto del fornitore
  (decisione di Luca); (2) codice: riconoscere `insufficient_quota` → una riga `SECURITY`/`ERROR` unica
  e un contatore (`ai.provider.failures{reason=quota}`), e non contare il tentativo all'atleta quando il
  fornitore non ha risposto per questo; (3) una riga in `OPERAZIONI.md` §13 («Coach fermo per tutti →
  cerca `insufficient_quota` nel log, ricarica»).
- **Sforzo**: S (operatore + documento), M con il codice.
- **Deciso il 03/10** (Luca): *«assolutamente nessuna ricarica automatica ma soglia di avviso»*. Il credito prepagato
  resta il tetto; la soglia d'avviso sulla console è un passo di Luca (DA-FARE §23, `OPERAZIONI.md` §8). La parte di
  codice (riconoscere l'errore, contarlo, non togliere la domanda all'atleta) è nel lotto 2, fermo.

### S-240 — L'applicazione Strava è «Inactive»: gli atleti collegati non importano più niente, e la revoca alla cancellazione fallisce
**MEDIO · VERIFICATO (giro 10, 03/10: log di produzione, 403 `Inactive` a ogni avvio e su due connessioni) · IN SOSPESO (Luca: riattivare l'app su Strava o togliere Strava, S-021)**

- **Dove**: avvio di ogni deploy, `StravaWebhookRegistrar`: `403 Forbidden … {"resource":"Application",
  "field":"Status","code":"Inactive"}` (38 volte in 7 giorni, una per avvio); `StravaSyncService.syncConnection`
  (`StravaClient.activity:48`) → `ERROR Strava sync failed for connection …` con lo stesso 403 e la traccia
  intera, il 27/09 (3), 28/09, 29/09, 01/10: **due connessioni distinte**.
- **Scenario**: un atleta collegato registra un allenamento → Strava manda l'evento → il poller chiede
  l'attività → 403 → niente importato, e l'atleta non lo sa (la carta Connessioni dice ancora collegato,
  PLAUSIBILE: non visto in pagina). Con l'app Strava inattiva fallisce anche la **revoca alla
  cancellazione dell'account** (`OPERAZIONI.md` §1.1 «Strava may keep Hybrx authorised»): un atleta che
  cancella l'account resta autorizzato su Strava.
- **Contesto**: «Strava verrà tolto» (registro, giro 1). La decisione c'è, l'esecuzione no, e
  `OPERAZIONI.md` §9 descrive un'integrazione funzionante.
- **Correzione proposta**: decidere (Luca) fra riattivare l'app su strava.com/settings/api o togliere
  Strava (S-021) adesso; intanto nascondere il bottone «Collega Strava», dirlo ai due atleti collegati, e
  una riga in §9. Il 403 `Inactive` andrebbe letto come «servizio spento», non come errore per evento.
- **Sforzo**: S (decisione + testo) / L (la rimozione).

### S-241 — `/dev/shm` di Railway ha 61 MB: una richiesta al limite di 64 MB non ci sta, e lo spool pieno risponde 500
**BASSO · VERIFICATO (giro 10, 03/10: riga d'avvio di produzione; istanza locale con lo spool su un tmpfs piccolo, 500 con `No space left on device`) · CORRETTO (lotto 3 del giro 10, 03/10: richiesta a 48 MB, foto a 40 MiB per richiesta, MultipartException e spool pieno → 413 «Foto troppo grandi», il WARN d'avvio su una richiesta; AFullSpoolIsNotAFiveHundredTest e PhotosDoNotTouchTheDiskTest, viste rosse. DECISIONI 2026-10-03 (6))**

- **Dove**: `application.properties:57` `max-request-size=64MB`, `:50` `max-file-size=25MB`;
  `Dockerfile:103` `UPLOAD_TMP_DIR=/dev/shm/hybrx-uploads`; `GlobalMvcExceptionHandler.java:104` gestisce solo
  `MaxUploadSizeExceededException`, il resto cade in `:138` (`Exception.class`).
- **Visto in produzione** (avvio del 02/10 23:16, `UploadHygieneConfig`): `WARN Multipart uploads spool to
  /dev/shm/hybrx-uploads (tmpfs), which has 61 MB free: two uploads of the largest size (64 MB) fill it`.
  È la lettura che `OPERAZIONI.md` §6.3bis (S-117) chiedeva «una volta»: lo spool è memoria (bene), ma
  61 < 64, quindi **anche una richiesta sola** fra ~61 e 64 MB non ci sta (non «due», come dice il WARN e
  §6.3).
- **Provato**: istanza locale con lo spool su un tmpfs da 8 MB; atleta di prova; `POST /profile/photo` con
  un file da 12 MB → **500**, `ERROR … Unhandled exception while rendering a view` con
  `MultipartException … No space left on device` e la traccia intera; lo stesso con 4 MB → 302 normale.
- **Scenario**: una scheda alimentare con tre foto da 21 MB (o due atleti che caricano 35 MB nello stesso
  secondo) → 500 e pagina d'errore generica, foto perse; nessun limite lato client (nessun `toBlob` /
  ridimensionamento in `app.js`).
- **Correzione proposta**: `max-request-size` sotto lo spazio reale (es. 48 MB) e un handler per
  `MultipartException` che dica «foto troppo grandi, riprova con meno foto» (413, non 500); oppure
  ridimensionare nel browser prima dell'invio (chiude anche S-048/S-140). Aggiornare §6.3 e la riga S-117
  di §6.3bis con il numero letto.
- **Sforzo**: S.

### S-242 — Ogni avvio scrive una riga `ERROR` (`Picked up JAVA_TOOL_OPTIONS`): il pannello degli errori di Railway è solo rumore
**BASSO · VERIFICATO (giro 10, 03/10: log di produzione, 81 avvii in 7 giorni) · CORRETTO (lotto 3 del giro 10, 03/10: le sei opzioni della JVM nell'ENTRYPOINT, identiche, al posto di JAVA_TOOL_OPTIONS; TheJvmOptionsAreOnTheCommandLineTest, rossa sul Dockerfile di prima. Al primo deploy si guarda la riga d'avvio. DECISIONI 2026-10-03 (6)) · VERIFICATO (giro 11, 04/10: nessuna riga «Picked up JAVA_TOOL_OPTIONS» nei log di produzione dopo il deploy delle 13:03 del 03/10)**

- **Dove**: `Dockerfile:95` (`ENV JAVA_TOOL_OPTIONS=…`): la JVM stampa «Picked up JAVA_TOOL_OPTIONS» su
  stderr, e Railway segna stderr come `error`.
- **Visto**: filtro `@level:error` dal 26/09: una di quelle per ogni avvio (81 avvii in 7 giorni), 6 di Strava (S-240), nessun'altra. Con
  ~10 deploy al giorno chi apre il pannello «errori» vede solo rumore, e un errore vero ci affoga.
- **Correzione proposta**: le opzioni nell'`ENTRYPOINT` (`["java","-Xmx1536m",…,"org.springframework.boot.loader.launch.JarLauncher"]`)
  invece che in `JAVA_TOOL_OPTIONS` (anche `JDK_JAVA_OPTIONS` stampa una riga); `TheImagesArePinnedByDigestTest`
  o una prova accanto che legga l'`ENTRYPOINT`. Il commento del `Dockerfile` resta valido.
- **Sforzo**: S.

### S-243 — `SUPPORT_EMAIL` non è impostata in produzione: il sospeso non legge a chi scrivere, il piè di pagina non ha il contatto
**BASSO · VERIFICATO (giro 10, 03/10: nomi delle variabili su Railway, codice) · CORRETTO (03/10: Luca ha impostato SUPPORT_EMAIL sul servizio Hybrx di Railway; il sospeso legge a chi scrivere e il piè di pagina ha il contatto. Nessun codice)**

- **Dove**: variabili del servizio `Hybrx` (18 nomi, letti oggi): manca `SUPPORT_EMAIL`.
  `application.properties:149` `app.support.email=${SUPPORT_EMAIL:}` → `SupportContactAdvice` dà `null`.
- **Effetto**: un account sospeso legge «Questo account è sospeso.» senza «Scrivici a …»
  (`auth/login.html:53`); il piè di pagina non ha il `mailto:` di assistenza (`layout.html:627`).
  `OPERAZIONI.md` §6.3 la elenca fra le variabili tipiche («reachable support address»), §9.4 e §11 la
  chiedono prima dell'uso pubblico.
- **Correzione proposta**: Luca imposta `SUPPORT_EMAIL` (anche `info@hybrx.it`, come `PRIVACY_EMAIL`), o
  il codice ricade su `app.privacy.email`.
- **Sforzo**: S.

### S-244 — Cinque atleti, 124 accessi con la password in una settimana: ogni deploy chiude le sessioni e azzera i limitatori in memoria
**BASSO · VERIFICATO (giro 10, 03/10: log `SECURITY` e deploy) + PLAUSIBILE (la causa) · APERTO**

- **Visto**: dal 26/09 al 02/10 `Successful login` (solo il modulo, `LanguageAwareAuthenticationSuccessHandler:82`)
  124 volte, **5 utenti distinti**; 81 avvii dell'applicazione (riga `AI daily cap disabled` a ogni avvio);
  il 29/09, 24 deploy e 36 accessi. Le sessioni stanno in memoria (`OPERAZIONI.md` §12): ogni deploy
  chiude tutte quelle senza «mantieni l'accesso», e svuota anche i limitatori in memoria (il tetto
  giornaliero della chat di S-089 riparte da zero a ogni deploy).
- **Correzione proposta**: non codice. Raccogliere i push su `main` (la regola di `CLAUDE.md` «su main
  quando Luca lo dice» oggi produce ~10 deploy al giorno), o «mantieni l'accesso» spuntato di default
  nell'app; e scriverlo in §12 con il numero.
- **Sforzo**: S.

### S-245 — Il collegamento a Strava tiene una connessione del database per tutta la chiamata a Strava
**BASSO · PLAUSIBILE (giro 10, 03/10: codice letto, stessa forma di S-038; non riprodotto, il connettore accetta solo l'host di Strava) · CORRETTO (lotto 3 del giro 10, 03/10: StravaSyncService.connect senza @Transactional, la scrittura è un INSERT ... ON CONFLICT con la sua transazione; TheStravaHandshakeHoldsNoConnectionTest, rossa con l'annotazione. DECISIONI 2026-10-03 (6))**

- **Dove**: `StravaSyncService.java:90-97` (`@Transactional connect` → `client.exchange(code)`), chiamato da
  `StravaConnectionController.callback` (riga ~141).
- **Scenario**: il ritorno dal consenso di Strava apre la transazione JPA (la connessione Hikari si prende
  all'inizio), poi fa lo scambio del codice via HTTP (connect 3 s + read 10 s, `StravaConfig`), poi scrive una riga.
  Con Strava lento, ogni atleta che si collega tiene uno dei 10 posti del pool fino a ~13 s; dieci insieme e ogni
  altra pagina aspetta i 3 s di `connection-timeout` e va in 500. È la forma di S-038, rimasta qui (c'era già a
  `7b0d730`, non nel registro).
- **Impatto**: basso — servono più collegamenti contemporanei durante un rallentamento di Strava; Strava è comunque
  in uscita (S-021).
- **Verifica**: PLAUSIBILE. Catena letta; ho provato a riprodurlo puntando `STRAVA_BASE_URL` a un server che accetta
  e non risponde, ma `StravaProperties.baseUrlTrusted()` spegne il connettore per ogni host che non sia Strava, quindi
  da qui non si vede. Manca: una IT con `StravaClient` finto che si blocca e il conteggio di `hikaricp.connections.active`.
- **Correzione**: scambio del codice fuori dalla transazione, poi `connections.save` (che si porta già la sua);
  togliere `@Transactional` da `connect`. **Sforzo S.**

### S-246 — L'informativa non dice degli orari di lavoro e di allenamento (V126, dal 30/09)
**MEDIO (giro 11, era BASSO) · VERIFICATO (giro 10, 03/10: testi IT/EN dell'informativa 1.12; export e cancellazione li coprono) · IN SOSPESO (Luca: il testo legale)**

- **Dove**: `templates/legal/privacy-policy-it.html` §3 (righe ~119-132) e `-en.html` (~100-112), versione 1.12 del
  25/09; la tabella è del 30/09 (`V126__lifestyle_and_hours.sql`, `athlete_lifestyle`, `athlete_lifestyle_weeks`).
- **Scenario**: dal 30/09 l'atleta segna, settimana per settimana e a fasce di due ore, quando lavora e quando può
  allenarsi («Turni che cambiano»). È un dato personale nuovo (orari e turni di lavoro), tenuto finché c'è
  l'account e che «Ricomincia da zero» lascia. L'informativa elenca le categorie raccolte e non lo nomina: «stile di
  vita» lì è la colonna `users.lifestyle` (sedentario/attivo…). L'export (`scripts/export-athlete.sql`) le due tabelle
  le contiene, la cancellazione le porta via (verificato sotto); manca solo il testo.
- **Impatto**: trasparenza (art. 13 GDPR); oggi gli orari non arrivano al modello (nessun lettore fuori da
  `LifestyleService`), ma V126 dice che «il coach le leggerà» (DA-FARE §26): a quel punto vanno anche nel §5.
- **Verifica**: VERIFICATO (testi IT/EN e codice letti; `grep` di «orari/turni/lavoro/shift/working hours»: nulla).
- **Correzione**: una riga nel §3 (e nel §7 sulla conservazione), versione 1.13 dell'informativa;
  `UserAccount.POLICY_VERSION` e `TheConsentNamesTheTextItWasGivenToTest` seguono. Testo legale: decide Luca. **Sforzo S.**
- **Giro 11 (04/10): sale a MEDIO.** La premessa *«oggi gli orari non arrivano al modello»* è caduta il 03/10:
  `LifestyleHours` li scrive nel prompt della chat (`ChatService.java:614`), dei riquadri della home
  (`DashboardCommentService.java:915`) e del ritratto di piano e scheda (`AthletePortrait.java:151`): *«WHEN THEY CAN
  TRAIN AND WHEN THEY WORK… work 08-18»*, 412 token, in ogni richiesta catturata dal fornitore finto. E il §5
  dell'informativa (`privacy-policy-it.html` ~261-275, `-en.html` ~241) non dice nemmeno dei sei mesi mese per mese
  (`SixMonths`: medie del check-up, peso medio, infortuni con le date, record), della conversazione che è un filo
  unico (gli ultimi dieci scambi su qualunque argomento, più fino a cinque riassunti, S-275) — dice «la conversazione
  in cui la fai» —; il §3 dice di note da «correggere e cancellare una per una», e le abitudini si possono solo
  nascondere. Il §12 promette di chiedere di nuovo il consenso a un cambio sostanziale; la versione è ancora la 1.12.
  **Correzione**: righe nel §3, §5 e §7, versione 1.13, e la decisione se richiedere il consenso. Testo legale: Luca.

### S-247 — La soglia di `TheHomeCountsItsQueriesIT` è misurata su un'atleta che non ha niente: con un anno di dati la home fa 66 istruzioni
**BASSO · VERIFICATO (giro 10, 03/10: un anno di dati per 1000 atlete, `auto_explain`) · CORRETTO (lotto 3 del giro 10, 03/10: il fixture di TheHomeCountsItsQueriesIT ha un anno di dati, la soglia misurata a 51 e nessuna query che cresce con le righe; rossa sulla soglia di 44. DECISIONI 2026-10-03 (6))**

- **Dove**: `src/test/java/app/hybrx/controller/TheHomeCountsItsQueriesIT.java:80` (soglia 44) e il suo fixture
  (righe 85-104: cinque corse, niente schede, sedute in palestra, programma, pasti).
- **Scenario**: con un anno di dati la home costa **66 istruzioni alla prima apertura e 54 alla seconda**
  (misurate qui, due atlete diverse); la prova ne conta 44 su un'atleta che non entra nei rami delle schede
  (`training_plan_sets` letta 2 volte), del programma (`planned_sessions` 6 volte), dell'ultima seduta. Una
  regressione N+1 in quei rami non la farebbe diventare rossa.
- **Impatto**: nessuno oggi sul tempo — 4–5 ms di database per tutta la home — ma la prova non guarda la home vera.
- **Verifica**: VERIFICATO (auto_explain, conteggio per PID: `/dashboard` 66 fredda, 54 calda; `users` letta 5-7 volte
  per resa, le quattro «lasciate di proposito» di S-042 più il filtro di sicurezza).
- **Correzione**: un fixture con una scheda, una seduta in palestra e una settimana programmata, e la soglia
  rimisurata lì. **Sforzo S.**
- **Giro 11 (04/10)**: la prova non arriva più a contare. La semina mette due conversazioni per atleta, che l'indice
  unico di V132 rifiuta (`DuplicateKeyException` in `anAthleteWithAYear`, `TheHomeCountsItsQueriesIT.java:242-243`):
  la garanzia di questa voce è spenta finché S-272 non è corretta. Misurata a parte con una conversazione sola, la
  seconda apertura della home fa 46 istruzioni, sotto la soglia di 52.

### S-248 — Il tempo di risposta di un accesso sbagliato dice se un indirizzo ha un account in attesa o sospeso
**MEDIO · VERIFICATO (giro 10, 03/10: 15 giri di misure, ~0,30 s contro ~0,59 s, fasce che non si sovrappongono; il codice è del taglio 10, sul ramo e non in produzione) · CORRETTO (lotto 1 del giro 10, 03/10: la password prima dello stato, SecurityConfig.passwordFirst; TheSignInChecksThePasswordOnceTest conta un BCrypt per ogni stato, vista rossa con due; DECISIONI 2026-10-03 (5)) · VERIFICATO (giro 11, 04/10: 413-505 ms per indirizzo sconosciuto, attivo, in attesa e sospeso, sempre /login?error)**

- **Dove**: `FailedLoginHandler.java:64` e `:82-93` (`passwordMatches`); il commento falso in
  `CurrentUserPrincipal.java:71` («with the same cost as disabled»).
- **Causa**: Spring Security 6.5.11, per un account `PENDING` (disabled) o `SUSPENDED` (locked), esegue comunque il
  BCrypt della password presentata e poi rilancia l'eccezione di stato (`AbstractUserDetailsAuthenticationProvider.performPreCheck`,
  `alwaysPerformAdditionalChecksOnUser`, letto dal bytecode del jar): è la mitigazione di Spring contro proprio questo
  oracolo. Poi `FailedLoginHandler`, solo per `DisabledException`/`LockedException`, rilegge l'account e fa **un secondo
  BCrypt** per decidere se mostrare «in attesa»/«sospeso». Due BCrypt contro uno.
- **Scenario**: chiunque, senza account, manda `POST /login` con l'indirizzo da sondare e una password qualunque.
  Indirizzo inesistente o account attivo: ~0,30 s. Account in attesa o sospeso: ~0,59 s. Ogni account nasce `PENDING`
  e resta così finché qualcuno lo attiva a mano: per quella finestra (e per sempre, per chi non viene attivato, S-175)
  la pagina di accesso dice «questa persona si è iscritta a un'app di dati sanitari». È la stessa domanda che S-026 ha
  chiuso sulla registrazione, riaperta dalla porta accanto. Quattro tentativi bastano; il limite per account (20 ogni
  15 minuti) e per rete non lo impediscono.
- **Verificato**: istanza locale, 15 giri interlacciati, ogni tentativo da una rete diversa e con un gettone fresco
  (`aut-run/timing.txt`): inesistente media 0,297 s (0,256-0,311), attivo 0,302 (0,287-0,336), **in attesa 0,595
  (0,553-0,623), sospeso 0,591 (0,539-0,641)**: nessuna sovrapposizione. Tutte e quattro le risposte sono lo stesso
  `302 /login?error`: il testo non distingue, il tempo sì. In produzione il divario resta (è CPU, ~0,25 s per BCrypt
  a costo 12), il rumore di rete si toglie con la media.
- **Correzione proposta**: niente secondo BCrypt. Due strade: (a) un `DaoAuthenticationProvider` con i controlli di
  stato spostati in `postAuthenticationChecks` (la password si controlla prima, una volta): password sbagliata →
  `BadCredentials` per tutti, password giusta su un account in attesa → `DisabledException`, e il gestore mappa
  l'eccezione senza ricalcolare niente; (b) tenere l'esito del BCrypt che Spring fa già. Prova: tempo (o conteggio
  delle chiamate a `matches`) uguale per i quattro stati; correggere il commento di `CurrentUserPrincipal`.
- **Sforzo**: S.

### S-249 — Dependabot è fermo sul Maven, e gli avvisi di sicurezza di GitHub sono spenti
**MEDIO · VERIFICATO (giro 10, 03/10: cinque PR aperte dal 20/09 contro `open-pull-requests-limit: 5`; API degli avvisi «disabled») · IN SOSPESO (Luca: accendere gli avvisi, `OPERAZIONI.md` §6.3bis, e chiudere o unire le cinque PR)**

- **Dove**: `.github/dependabot.yml:17` (`open-pull-requests-limit: 5` per maven); impostazioni del repository.
- **Scenario**: cinque PR Maven di Dependabot sono aperte dal 20/09 (#49 garmin fit, #51 jacoco, #52 archunit,
  #54 testcontainers, #55 logstash): il tetto è pieno, e Dependabot non apre più nessuna PR Maven di versione. Gli
  **avvisi** (la sola strada che segnala una CVE su una versione già in produzione, e che apre le PR di sicurezza fuori
  dal tetto) sono spenti: `GET repos/lucazefferi/Koraei/dependabot/alerts` → *«Dependabot alerts are disabled for this
  repository»*; anche il code scanning è spento. È il passo «S-094» di `OPERAZIONI.md` §6.3bis («Turn on Dependabot
  alerts»), ancora da fare. Effetto visibile già oggi: `owasp-java-html-sanitizer` (il filtro dell'HTML del modello) è a
  `20260313.1`, Maven Central ha `20260924.2`; `commonmark` 0.24.0 contro 0.30.0; nessuna PR per nessuno dei due.
- **Verificato**: API GitHub (elenco PR aperte, endpoint degli avvisi), Maven Central (`maven-metadata.xml`).
  Nessuna advisory nota oggi su sanitizer e commonmark (dump OSV del 02/10, sotto): il danno è il segnale che manca.
- **Correzione proposta**: accendere gli avvisi e le «Dependabot security updates» (Luca, impostazioni); chiudere o
  unire le cinque PR, o alzare il tetto e raggruppare le dipendenze di prova (`groups`); aggiornare il sanitizer.
- **Sforzo**: S (impostazione + una sessione di PR).
- **Giro 11 (04/10)**: ancora vero — cinque PR Maven aperte dal 20/09 contro il tetto di cinque (in tutto 15 PR di
  Dependabot aperte, fra cui htmx 2.0.4 → 2.0.11 in `tools/vendor`, #68), l'API degli avvisi «disabled». Due dettagli
  nuovi: la PR #59 porta l'immagine Maven della build su Temurin **26** (l'`ignore` delle major non ferma
  `3.9-eclipse-temurin-21 → 3-eclipse-temurin-26`); l'etichetta `eclipse-temurin:21-jre-jammy` si è spostata il 02/10
  (JDK `21.0.12.1+1`) mentre il digest fissato nel `Dockerfile` è del 09/09 (`21.0.12+8`), e la PR non c'è ancora.

### S-250 — Una parola della risposta del modello finisce nel log quando la risposta non è JSON
**BASSO · VERIFICATO (giro 10, 03/10: sul meccanismo, sette punti che scrivono `e.toString()`) · CORRETTO (lotto 3 del giro 10, 03/10: nove righe in sette superfici scrivono la classe dell'eccezione e non il testo della risposta; AModelReplyIsNeverQuotedInTheLogTest, rossa con «diabete» nel log. DECISIONI 2026-10-03 (6))**

- **Dove**: `ScheduleVisionService.java:243`, `PlanProposalService.java:1175`, `GymPlanWriter.java:444`,
  `MealEstimateService.java:342`, `DietPlanJson.java:58`, `GoalTextReader.java:243`, `DietPlanStore.java:66,143`:
  `log.info/warn("...: {}", e.toString())` su un `JsonProcessingException`.
- **Verificato** (Jackson 2.21.7 del jar): la sorgente è già oscurata (`INCLUDE_SOURCE_IN_LOCATION` spento), ma il
  messaggio porta il gettone che non si legge: `readTree("Pressione alta, prende il Ramipril…")` →
  *«Unrecognized token 'Pressione'»*; `{"kcal": diabete-tipo-2}` → *«Unrecognized token 'diabete'»*. PLAUSIBILE quanto
  spesso succede in produzione (dipende da quante risposte non sono JSON); una parola, non la riga.
- **Correzione proposta**: nel log solo la classe dell'eccezione e la posizione (`e.getOriginalMessage()` no: contiene
  il gettone), come fa già `GlobalMvcExceptionHandler`.
- **Sforzo**: S.

### S-251 — Un'atleta sola, dentro i suoi tetti, può far scattare il fusibile a token di piattaforma e spegnere il coach a tutti per 24 ore
**MEDIO · VERIFICATO (giro 10, 03/10: codice e token misurati con un fornitore finto, una domanda in chat parte da 11.850 token) + PLAUSIBILE (che il modello vero riempia i sette giri) · APERTO**

- **Dove**: `AiBudgetGuard.java:409-436` (`platformCeiling`: il tetto a token è solo di piattaforma), `:281-335` (i tetti per atleta
  contano righe, mai token); `BoundedToolRounds` (fino a 7 completamenti per riga, S-050); `ChatService.java:655-668` (le foto
  restano a ogni giro, DECISIONI 2026-09-24 (7)).
- **Scenario**: un'atleta invitata usa le sue 25 domande come domande lunghe con strumenti (7 completamenti da 12k token
  di partenza misurati a profilo vuoto, 20-25k con un anno di dati, che crescono con i risultati degli strumenti) e le 5 foto
  come domande in chat con 3 immagini (~25.500 token l'una, rimandate a ogni giro). Una finestra: ~5 M token di testo + fino a
  ~2,7 M di foto + 16 consigli (~0,2 M) ≈ **7-8 M token**. Con `AI_DAILY_PLATFORM_TOKEN_CAP=10.000.000` (valore del 24/09 da
  S-006; non riletto, vedi §3) due atlete così — o una sola sopra l'uso di tutte le altre — portano il fusibile a 10 M e
  **ogni superficie del modello rifiuta per tutti fino a 24 ore scorrevoli dopo**.
- **Impatto**: disponibilità, non soldi (il fusibile tiene la spesa a ~1,5-6 $ al giorno). La beta è su invito, quindi
  l'«attaccante» è un'atleta attivata; ma basta anche un uso intenso e onesto (vedi i costi: il fusibile scatta da solo
  intorno ai 40-45 atleti attivi).
- **Verifica**: VERIFICATO sul codice (nessun conteggio di token per atleta; il tetto a token legge solo
  `sumTokensSince` di tutti) e sui token misurati del prompt della chat (11.850 a profilo vuoto: sistema 6.329, schemi degli
  strumenti 4.845); il meccanismo dei 7 giri e delle foto ripetute era già eseguito nel giro 2 (S-006/S-050). PLAUSIBILE che il
  modello vero riempia davvero i giri.
- **Correzione proposta**: un tetto a token **per atleta** per finestra (per esempio 1-1,5 M, `AI_DAILY_USER_TOKEN_CAP`),
  controllato in `dailyCap`/`reservePhoto` con la stessa query di `sumTokensSince` ristretta a `user_id`; e decidere se il
  fusibile di piattaforma debba rifiutare prima le corsie non chieste (consigli, notte) e lasciare per ultima la chat.
- **Sforzo**: S (una query, un parametro, una prova); M se si fanno le priorità fra corsie.
- **Giro 11 (04/10): si aggrava.** (1) I risultati degli strumenti non hanno un tetto di dimensione né la deduplica:
  `BoundedToolRounds.java:68` conta le chiamate per giro (6), non i loro token. Con un anno di dati `getGymPlans` pesa
  5.737 token e `getCheckInHistory(90)` 4.614; un fornitore finto che chiede sei strumenti pesanti a giro porta una
  domanda a **692.002 token** (il registro ne scrive 691.367, giusto), ~332k con la finestra vera da 128k che ferma il
  quinto giro. Un'atleta dentro i suoi tetti arriva a ~**9,3 M token al giorno**, il 93% del fusibile, ~1,4 $ al giorno,
  ~36 € al mese. (2) La base è salita: una domanda in chat parte da 25,9k token con un anno di dati e dieci scambi
  (S-275), e le date segnate senza tetto la portano a ~100k (S-274). (3) Con l'uso tipico misurato oggi il fusibile da
  10 M scatta da solo intorno alle **28-29 atlete attive** (giro 10: 40-50). VERIFICATO lato server con il fornitore
  finto; PLAUSIBILE che il modello vero chieda tanto. **Correzione in più**: dentro `BoundedToolRounds` una chiamata
  identica nello stesso turno si esegue una volta, un tetto per risultato (~8.000 caratteri, «troncato, chiedi più
  stretto»), un budget per turno (oltre ~60k token di prompt gli strumenti rispondono «budget speso»).

### S-252 — Il secondo controllo dei due piani gira fuori dal posto di concorrenza: 30 chiamate in volo con il tetto a 20
**BASSO · VERIFICATO (giro 10, 03/10: fornitore finto che conta le chiamate in volo, 30 con il tetto a 20 e 12 per un'atleta con il tetto a 8) · APERTO**

- **Dove**: `PlanProposalService.java:253-256` e `GymPlanWriter.java:229-233`: `releaseCallSlot` nel `finally`, poi
  `secondCheck.passes(...)`; `SecondCheck.java:129-139` non prende posti. (Chat e `OneShotCoach` controllano dentro al posto.)
- **Scenario**: 3 atlete × 8 «Proponi la settimana» in parallelo (risposta 3 s, controllo 25 s), poi 6 domande in chat.
- **Verifica**: VERIFICATO, `t2_plan.py`: dopo 6 s **20 controlli in volo senza posto**; con le 6 domande **30 in volo**
  (massimo misurato dal fornitore finto), un'atleta sola **12** contro il suo tetto di 8 (S-216). Registro: 20 `training-plan`,
  20 `check:plan proposal`.
- **Impatto**: il «20 contemporanee» di `AiBudgetGuard` e di `src/main/java/app/hybrx/service/CLAUDE.md` non è vero; il controllo costa 5 token in
  uscita, quindi pochi centesimi, ma un fornitore bloccato tiene 60 s richieste che nessun tetto conta.
- **Correzione**: spostare il controllo dentro al `try` prima del `finally` (come in `OneShotCoach`), o farlo prendere un
  posto suo. **Sforzo**: S.

### S-253 — Il tetto «6 al giorno» del bottone «Come sto andando finora?» si supera con richieste parallele
**BASSO · VERIFICATO (giro 10, 03/10: 12 tocchi in parallelo, 8 commenti pagati) · APERTO**

- **Dove**: `DashboardCommentService.java:816-825` (`writesLeftToday` letto, poi la chiamata, poi `comments.write`: niente
  lucchetto fra lettura e scrittura); la corsia dei consigli salta il limitatore al minuto (`OneShotCoach.java:100-111`).
- **Verifica**: VERIFICATO, `t8_button.py`: 12 tocchi paralleli → **8 commenti pagati** (`advice:box-nutrition` 8,
  `check:one-shot coach` 8, `writes_today = 8`); gli altri 4 «occupato» solo per il tetto di 8 posti dell'atleta. Il limite
  vero è la corsia dei consigli (16 a finestra).
- **Impatto**: ~0,01 $ per raffica; ma `MODELLO.md` §8 («il tetto del riquadro le ferma alla sesta») e
  `DashboardBox.maxWritesPerDay` promettono 6.
- **Correzione**: contare la scrittura del riquadro con un `UPDATE … SET writes_today = writes_today + 1 WHERE … AND
  writes_today < 6` prima della chiamata, o dire nei documenti che il tetto vero è 16. **Sforzo**: S.

### S-254 — Commenti e documenti dicono il falso sul secondo controllo e sul costo della corsia `check:`
**BASSO · VERIFICATO (giro 10, 03/10: codice e documenti letti) · APERTO**

- `SecondCheck.java:30` elenca «la stima del pasto» fra le superfici controllate: tolta il 02/10 (`MealEstimateService`
  non chiama `secondCheck`, verificato con grep).
- `AiBudgetGuard.java:301-312` (javadoc di `CHECK_PREFIX`) e `MODELLO.md` §8 («una chiamata in più per ogni consiglio, un
  decimo della risposta o meno»): dal 02/10 la stessa corsia porta anche `FoodRewrite`, che è una risposta intera (misurata:
  ~930 token in ingresso più la risposta, fino a 1.500 in uscita, cioè ~¾ del costo di un consiglio), e la sua riga non conta
  né fra le 25 né nel tetto di piattaforma. «Il tetto dei token lo vede» resta vero solo se `AI_DAILY_PLATFORM_TOKEN_CAP` è
  acceso (default del codice 0). Misurato invece il controllo: 1.124 token in ingresso, ~15% di un consiglio e ~10% di una
  domanda in chat.
- **Verifica**: VERIFICATO (sorgente e corpi catturati, `t5_surfaces.py`: per una risposta riscritta il registro ha due
  righe `check:chat rewrite` — la riscrittura e il suo controllo — e una `check:chat`). **Sforzo**: S.

### S-255 — Il voto della seduta paga un secondo controllo per una parola che l'atleta non legge mai
**BASSO · VERIFICATO (giro 10, 03/10: codice, e le chiamate contate dal fornitore finto) · APERTO**

- **Dove**: `WorkoutEffectivenessService.java:188` passa da `OneShotCoach.askForAdvice`, che controlla con `SecondCheck` e,
  se DIET, riscrive con `FoodRewrite`; poi `WorkoutEffectiveness.readFrom` riduce la risposta a un gradino della scala e il
  testo del modello non arriva alla pagina (commento a riga 205).
- **Impatto**: una chiamata in più (~1,1k token, ~0,00017 $) per ogni seduta valutata; più il prompt di 1.500 token/0,6 di
  temperatura pensati per un commento, per un'etichetta. Soldi piccoli, ma è il «si paga solo quello che serve» di
  `src/main/java/app/hybrx/service/CLAUDE.md`. VERIFICATO sul codice. **Correzione**: un `OneShotCoach` per etichette senza secondo controllo (e
  esente con il perché in `EveryCoachKeepsTheHealthBoundaryTest`). **Sforzo**: S.

### S-256 — `EveryCoachKeepsTheHealthBoundaryTest` riconosce una chiamata al modello solo dal testo `.system(`
**BASSO · PLAUSIBILE (giro 10, 03/10: oggi tutte le 17 chiamate lo hanno e sono coperte; il buco è per la prossima) · APERTO**

- **Dove**: `src/test/.../EveryCoachKeepsTheHealthBoundaryTest.java` (`callsWithout`: cerca `.system(` riga per riga).
- **Scenario**: una superficie nuova scritta con `client.prompt("…")`, `.messages(new SystemMessage(…))` o un `.system(`
  spezzato su due righe non è vista: niente confine e niente controllo, e la prova resta verde. Oggi tutte le 17 chiamate del
  codice (elencate in §3) hanno `.system(` e sono coperte. PLAUSIBILE (forma della prova letta; non scritta la mutazione).
- **Correzione**: contare anche `client.prompt(` / `.call()` per metodo e pretendere un `.system(` nello stesso metodo.
  **Sforzo**: S.

### S-257 — Un esercizio aggiunto a una scheda cancellata in un'altra scheda del browser mette la pagina intera dentro la pagina
**BASSO · VERIFICATO (giro 10, 03/10: Chromium, due schede del browser) · CORRETTO (lotto 3 del giro 10, 03/10: TrainingPlanController.answer sul ramo htmx risponde 204 con HX-Redirect /plans; APlanGoneElsewhereIsNotAPageInsideAPageTest, rossa con cinque 302. DECISIONI 2026-10-03 (6))**

- **Dove**: `TrainingPlanController.java:712` (`answer(...)`: `.orElse("redirect:/plans")` sul ramo htmx).
  Chiamata da `fragments/plan-builder.html:739-742` (`hx-post` su `/plans/{id}/exercises`, `hx-target="#plan-builder"`,
  `hx-swap="outerHTML"`). Lo stesso ramo serve anche `save`, `sets`, `sets/{id}/delete`, `exercises/{id}/delete`
  quando arrivano con `HX-Request`.
- **Scenario**: costruttore della scheda aperto; la stessa scheda cancellata dalla libreria in un'altra scheda del
  browser (o dal telefono); «+ Aggiungi esercizio» → il server risponde `302 /plans` a una richiesta htmx, l'XHR
  lo segue e la libreria intera, con testata, avvisi, barra e script, prende il posto di `#plan-builder`.
  È la regola di `src/main/resources/templates/CLAUDE.md` («Una richiesta HTMX non riceve mai un `redirect:`», 26/09) violata da un
  ramo che il commento stesso descrive come «Ask the browser for the library».
  Variante minore, PLAUSIBILE: `app.js:112` (`scarta()`, alla chiusura del foglio di modifica) fa `GET` della pagina
  della scheda con `select: '#plan-builder'`; su una scheda sparita `TrainingPlanController.java:185` risponde
  `302 /plans`, che non ha `#plan-builder`, e il costruttore sparisce senza una parola.
- **Verifica**: VERIFICATO in Chromium (`sup/plan-gone.mjs`): dopo il clic due `<main>`, sette testate/barre, un
  `main` annidato; cattura `sup/plan-gone.png` (logo, avviso del profilo e «Indietro» due volte, «Schede palestra»
  dentro la pagina). A livello HTTP: `POST /plans/{id}/exercises` con `HX-Request` su una scheda che non c'è → `302`.
- **Impatto**: nessun dato esposto (la proprietà è nella query: `plans.find(userId, planId)`), solo una pagina rotta
  finché non si ricarica. Si arriva anche con id altrui fatti a mano, con lo stesso effetto e nessun dato.
- **Correzione**: sul ramo htmx `HX-Redirect: /plans` con 204, come `WorkoutSessionController.gone`
  (`:703-708`); una prova sul controller che nessun ramo htmx di `TrainingPlanController` risponda 3xx.
- **Sforzo**: S.

### S-258 — Errori del client ancora 500 con traccia ERROR: indice di lista oltre 255 in cinque moduli, e un id non UUID sull'API della telemetria
**BASSO · VERIFICATO (giro 10, 03/10: 7 richieste, 7 risposte 500) · CORRETTO (lotto 3 del giro 10, 03/10: InvalidPropertyException 400 nelle pagine, TypeMismatchException 400 nell'API, senza riga ERROR; AClientMistakeIsNotOurErrorTest con i moduli veri, rossa con cinque 500. DECISIONI 2026-10-03 (6))**

Famiglia di S-016 e S-110 (chiuse per i casi che nominavano; questi due non li coprivano).
- **Dove**:
  - `GlobalMvcExceptionHandler.java:138` (generico) prende `InvalidPropertyException` (il limite
    `autoGrowCollectionLimit` = 256 del `DataBinder` di Spring) sui moduli con liste: `POST /goals`
    (`GoalsController.java:91`, `goals[300].goal`, `disciplines[300].sport`), `POST /welcome/goals` e
    `POST /welcome/sports` (`OnboardingController.java:304`, `:292`), `POST /plans/new` e `POST /plans/{id}/save`
    (`TrainingPlanController.java:293`, `:325`, `exercises[300].name`, `exercises[0].sets[5000].reps`).
  - `GlobalApiExceptionHandler.java:78-81` prende `MethodArgumentTypeMismatchException`: `GET
    /api/activities/zzz/telemetry` (`TelemetryRestController.java:52`) → `500` `application/problem+json`.
    Il gestore MVC la tratta già da 404 (`GlobalMvcExceptionHandler.java:84-95`), quello dell'API no.
- **Verifica**: VERIFICATO sull'istanza locale: sette richieste, sette `500`, sette righe `ERROR` con la traccia
  intera (`IndexOutOfBoundsException: Index 300 out of bounds for length 0`; `Invalid UUID string: zzz`).
- **Impatto**: serve un account (CSRF e accesso), nessuna pagina li genera; ma ogni richiesta è un 5xx e una traccia
  ERROR, cioè la metrica e il log che si guardano per capire se l'app sta bene. Memoria: sotto il tetto di 256 la
  lista cresce davvero (fino a 256×256 righe vuote per richiesta con 256 KB di modulo), qualche MB transitorio,
  non un rischio.
- **Correzione**: `InvalidPropertyException` (o `BeansException` di binding) fra gli errori che rispondono 400 nel
  gestore MVC; `TypeMismatchException` in `handleUnreadable` del gestore API; un caso per ciascuno in
  `AClientMistakeIsNotOurErrorTest`.
- **Sforzo**: S.

Nessuna voce CRITICA, ALTA, MEDIA o MORTA in quest'area.

### S-259 — Il volume settimanale tolto dalla home il 28/09 ha lasciato Java, una query a ogni apertura, CSS e prove
**MORTO · VERIFICATO (giro 10, 03/10: tolto in una copia, suite verde a 4120 prove dopo aver cancellato le tre prove che lo tengono) · CORRETTO (potatura del giro 10, 03/10: la query a ogni apertura della home, il Java, il CSS e i numeri del grafico dei volumi tolti; le prove del grafico cancellate, la garanzia delle classi line-N spostata in SevenDaysTest. DECISIONI 2026-10-03 (9))**

- **Dove**: il markup l'ha tolto `e1b753f5` («ui: remove weekly volume card from home», 28/09, solo il template).
  Restano: `DashboardController.java:427-431` (`sessionVolumes` e `trainedKcal`, due attributi che nessun template
  legge — la home legge `energy.trainedKcal()`); `DashboardService.java:62-63,567-601` (`recentSessionVolumes`);
  `ActivityQueryRepository.java:448-470` (`recentSessionDistances` + `SessionDistance`); `DashboardSummary.java:489`
  (`SPLIT_CHART_WEEKS`), `:497` (`volumeChartWeeks`), `:699` (`volumeTargetLineClass`), `:720`
  (`disciplineTargetLineClass`); CSS `.volume-bars/-week/-bar/-target/-fill/-bar-split/-icons/-split-figures/-label/
  -value/-km/-basis`, `.session-bars` (`app.css:4450-4530, 4552-4577, 4624-4656, 4699-4701, 4733-4747, 8741-8746,
  11342-11398, 12749-12786`, sette di queste in elenchi condivisi).
- **Scenario**: ogni GET `/dashboard` esegue `recentSessionDistances` — una CTE con `GROUP BY` sulle attività degli
  ultimi 90 giorni più una seconda lettura con `LIMIT 8` — per un attributo che nessuna pagina disegna (non è nella
  cache del riepilogo: `recentSessionVolumes` è chiamato fuori da `summaryFor`).
- **Impatto**: una query inutile per apertura della home (la pagina più aperta); ~165 righe di CSS, ~155 di Java,
  ~210 di prove che sorvegliano un grafico che non c'è.
- **Verifica**: VERIFICATO. Tolti i membri qui sopra (patch 1) e le regole (patch 3): compilazione pulita del main;
  vanno rosse solo le prove del grafico — `TargetLineTest` (6 prove, 141 righe), `ASessionBarCarriesTheAthletesDayTest`
  (44 righe), `DisciplineBarsTest.aSplitChartIsShorter`, `DashboardShapeTest.theDisciplineIconsLineUpWithTheirBars`,
  `FigureStyleTest.figuresLineUp` (la voce `volume-value`). Tolte quelle, suite intera verde (4.120).
- **Vive, da non toccare**: `.volume-legend`, `.volume-swatch`, `.vol-c1…7`, `.vol-walking/-hiking`, `.line-*`
  (`DayPoint.heightClass` → `lineClass`), `.bar-*` (`HeartRateZone.widthClass`): la legenda e i sette giorni le usano.
- **Seconda fase (non provata in sottrazione, la segnalo)**: senza grafico sono morti anche i componenti che servivano
  solo alle altezze — `WeeklyVolumePoint.percentOfMax/percentOfBasis/hasEffort/heightClass` (`DashboardSummary.java:911`),
  `DisciplineBar.measuredByDistance/distanceKm/sessions/percentOfTarget/percentOfMax/heightClass/hasTarget` (`:766`),
  il record `VolumeBasis` (`:55`) con `DashboardService.volumeBasis` (`:532`, che rilegge `disciplines.findFor` già
  letto riga 111) e la scala `volumeScale`. Il grafo li vede letti solo da codice morto (`hasEffort`, `heightClass` è
  vivo solo per omonimia con `DayPoint.heightClass` nel template). La legenda usa di `DisciplineBar` solo `sportId` e
  `colourIndex`: `weeklyVolumesBySport` (`DashboardService.java:449`) resta l'unico modo in cui oggi sa quali
  discipline mostrare. Togliere i componenti cambia i costruttori: è sottrattivo, ma va fatto a parte. ~150 righe.
- **Correzione**: lotto A (sotto). **Sforzo**: M.

### S-260 — Il tema chiaro (DA-FARE §24): nessun percorso scrive più `data-theme="light"`, e il meccanismo resta con 14 prove addosso
**MORTO · VERIFICATO (giro 10, 03/10: 245 righe di CSS tolte in una copia, 14 prove rosse in 9 classi; l'IT di S-101 spostata sulla tavolozza e vista fallire) · CORRETTO (potatura del giro 10, 03/10: il tema chiaro tolto dal CSS, da Theme e dagli script; l'IT di S-101 spostata sulla tavolozza e vista rossa; un cookie dell'aspetto con la metà light tiene la tavolozza, prova vista rossa; la colonna preferred_theme in DA-FARE §24, due rilasci. DECISIONI 2026-10-03 (9))**

- **Perché è morto**: nessun percorso scrive `data-theme="light"`. `AthleteProfile.from` prende il tema da
  `account.getPreferredAccent().theme()` (`AthleteProfile.java:77`), `LookCookie.read` da `accent.theme()`, e le cinque
  `Accent` sono tutte `Theme.DARK` (`Accent.java:30-42`); `ThePaletteChosenBeforeSigningUpIsKeptTest` lo prova già.
  Il `@media (prefers-color-scheme: light)` (`app.css:13052-13061`, `:root:not([data-theme="dark"])`) non scatta mai:
  ogni pagina resa porta `data-theme` (layout, vetrina, informative).
- **Cosa c'è**: CSS — 14 regole solo-chiaro + il blocco di sistema, `app.css:682-747, 754-878, 4621-4622, 6567-6571,
  9333-9336, 13044-13061, 16949-16950, 16986, 17082, 17179-17182, 17247-17263` (**245 righe** con i commenti attaccati)
  e tre regole con un `:root:not([data-theme="light"])` sempre vero (`8060-8061`, `9329-9330`, `17405`). Java —
  `Theme.LIGHT` (`Theme.java:20`), `Theme.fromIdOrDefault` (`:46`, nessun chiamante), `UserAccount.getPreferredTheme`
  (`UserAccount.java:519`, nessun chiamante dal 29/09), il parametro `theme` accettato e ignorato
  (`AppearanceController.java:40-47`). Script — `app.js:2406-2408` copia `data-theme` dal bottone (sempre «dark»).
  Template — `layout.html:190` (`data-theme=${choice.theme().id()}`), `fragments/app-install.html:56,76` (due rami
  `theme == 'light'`).
- **Verifica**: VERIFICATO. (a) Tolte le 245 righe di CSS: **14 prove rosse in 9 classi**, tutte e solo sul chiaro —
  `ButtonDominoStyleTest` (5), `DominoTileStyleTest` (4), `ContrastTest.lightThemeIsLegible`,
  `OrbXStyleTest.theSignSideIsTwoPixelsThick`, `WalkColourTest.bothThemesAreDefined`,
  `TheBodyAndFoodColoursReadInTheLightTest.theFoodColoursRead`, `TheDisciplineWearsItsColourTest.everySilhouetteHasAColour`
  (DA-FARE §24 ne nomina tre). (b) Tolti `LIGHT`, `fromIdOrDefault`, `getPreferredTheme`: il main compila; non
  compilano tre prove (`ContrastTest:59`, `ThePaletteChosenBeforeSigningUpIsKeptTest:60`,
  `TheAllowanceWindowSurvivesAConcurrentSaveIT:56`); sistemate quelle, suite verde.
- **Una garanzia vera appoggiata al chiaro, da spostare (non cancellare)**: `TheAllowanceWindowSurvivesAConcurrentSaveIT`
  (S-101) usa `setPreferredTheme(Theme.LIGHT)` come «un altro campo che cambia» e controlla che sia scritto. Con
  `DARK` la scrittura sarebbe nulla e la prova vuota. **Spostata sulla tavolozza** (`setPreferredAccent(ATOMIC)`,
  `preferred_accent = 'atomic'`): verde; e **vista fallire** togliendo `@DynamicUpdate` e `updatable = false` da
  `ai_allowance_from` (con uno solo dei due resta verde: le protezioni sono due).
- **Correzione**: lotto B. La colonna `users.preferred_theme` (scritta sempre «dark», letta da nessuno dopo il lotto) va
  in S-267. Più a fondo, l'intero asse «tema» (`AthleteProfile.preferredTheme`, `Accent.theme()`, la metà «tema» del
  cookie, `ThemeAdvice.currentTheme`, `data-theme`) è una costante: toglierlo è una riscrittura, non una potatura —
  da decidere dopo. **Sforzo**: M (prove ~120-150 righe da tagliare, quasi tutte metà-chiaro di prove che restano).

### S-261 — Regole CSS il cui markup se n'è andato col ridisegno (26-30/09)
**MORTO · VERIFICATO (giro 10, 03/10: parser CSS, ricerca dei prefissi costruiti a runtime, regole tolte in una copia) · CORRETTO (potatura del giro 10, 03/10: le sei famiglie di regole senza markup tolte, con le due asserzioni su CSS morto. DECISIONI 2026-10-03 (9))**

- **Dove e quando** (ultimo template che le portava): `.card-fold-bare` `app.css:2357-2363` (ebcb1c43, 29/09);
  `.menu-group-inner` `:14109, :14125` (6a9fa3c1, 27/09); `.load-block/.load-heading` `:7878-7882, :9226`, più un
  selettore in `:4350` (3a50278d, 28/09); `.planned-when` `:9273` e `.planned-plan` in `:9294` (29b54e71 30/09,
  1ff85e6e 26/09). Vecchia, dal giro 1: `.flag` `:6261` (le bandiere della lingua non ci sono più).
- **Verifica**: VERIFICATO (patch 3, insieme a S-259 e S-262): rosse solo `SideMenuTest.anOpenGroupDrawsItsBranch` (fissa
  `.menu-group-inner[open] > a::before`) e `TheRunCardHasItsPhotoTest.theChevronIsOnTheTitleLine` (fissa
  `.card-fold-bare > summary`): **prove che tengono vivo CSS morto** → l'asserzione esce con la regola.
- **Trappola misurata**: togliere `.volume-fill` da `.day-fill, .volume-fill { transform-origin }` (`:8741`) lascia un
  secondo `.day-fill {` e `StylesheetClashTest.noClassIsDefinedTwice` va rossa: la dichiarazione va nella regola
  `.day-fill` che c'è (`:2399`). È l'unica riga che il lotto aggiunge.
- **Righe**: ~38. **Sforzo**: S.

### S-262 — Le regole `[hidden]` per classe sono tornate a crescere: 13
**MORTO · VERIFICATO (giro 10, 03/10: conteggio e prove che le tengono) · CORRETTO (potatura del giro 10, 03/10: le 13 regole [hidden] per classe tolte; hiddenBeatsTheDisplay chiede la regola globale, vista rossa senza !important. DECISIONI 2026-10-03 (9))**

- **Dove**: `app.css:3097` `.plan-series-empty`, `:10818` `.rest-timer`, `:13448` `.manual-field`, `:14954`
  `.plan-create-step`, `:15094` `.story-empty` (le cinque rimaste delle sei di §23; `.menu-avatar-photo` è uscita col
  suo markup) e **tre nuove del 30/09** `:7829` `.fumetto[hidden]`, `:17720` `.lifestyle .ls-brush[hidden]`, `:17766`
  `.lifestyle .ls-foot[hidden]` (8b9632a3c, a49852e16) — il contrario di quello che `src/main/resources/static/CLAUDE.md` dice. Più
  cinque in `health-sync.css:1,21,38,100,109` (con `!important`; il foglio si carica sopra `app.css`).
- **Verifica**: VERIFICATO. `[hidden] { display: none !important; }` in cima ad `app.css` (riga 29) vince su
  qualunque `display`. Tolte tutte e 13 (patch 3): rosse `TheRestStartsByItselfTest.hiddenBeatsTheDisplay` (fissa
  `.rest-timer[hidden]`, con un commento che contraddice `src/main/resources/static/CLAUDE.md`) e
  `TheHomeKeepsItsCheckUpDoorsTest.everyClassOnTheHomeIsStillStyled`: `.manual-field` non ha altre regole, è un aggancio
  dello script, e quella prova lo vuole «disegnato». Va messo fra gli agganci della prova, non tenuto con una regola morta.
- **Righe**: 13. **Sforzo**: S.

### S-263 — Java senza chiamanti, nuovo dal giro 9
**MORTO · VERIFICATO (giro 10, 03/10: grafo delle chiamate sul bytecode con le cinque ricerche, tolto in una copia, suite verde) · CORRETTO (potatura del giro 10, 03/10: il Java senza chiamanti tolto; le prove dell'ora legale e del pager spostate sul codice vivo. DECISIONI 2026-10-03 (9))**

- `BodyMeasureField.unreadableHeight/unreadableCircumference` (`BodyMeasureField.java:48-56`): nessun chiamante, né nel
  main né nelle prove.
- `OnboardingService.StepState(step, satisfied, current)` (`OnboardingService.java:407-410`): il javadoc dice «what a
  test can say in a line», ma nessuna prova lo chiama.
- `AthleteClock.startOfToday(AthleteProfile)` (`AthleteClock.java:275-286`): solo le prove. Due prove di
  `AthleteClockTest` (`startsTheDayAtLocalMidnight`, `handlesDaylightSaving`) sorvegliano l'ora legale su questo
  overload morto: **la garanzia va spostata** su `startOfToday(UUID)`, che è il vivo. E due stub Mockito di un metodo
  che nessuno chiama (`TestClocks.java:39`, `DailyEnergyServiceTest.java:270`): tolti, nessuna prova cambia esito.
- Vecchio, mai tolto: `PlannedSessionService.AgendaDay(day, sessions, recorded)` (`PlannedSessionService.java:1112-1115`),
  nessun chiamante neanche nelle prove.
- `PlannedSessionController.java:243` `plannedLastPage`: nessun template l'ha mai letto (git -S); lo leggono solo
  `TheAgendaListIsPagedTest` e lo mettono `AgendaPages`/`TheAgendaListPagerTest`.
- **Verifica**: VERIFICATO (patch 1, insieme a S-259 e S-260): compilazione pulita, suite verde 4.120 dopo aver tolto le due
  prove dell'overload. **Righe**: ~35 main. **Sforzo**: S.

### S-264 — Il ramo «plugin Haptics» di `app.js` non può scattare: l'app nativa non include `@capacitor/haptics`
**MORTO · VERIFICATO (giro 10, 03/10: dipendenze di `mobile/`) + PLAUSIBILE (non visto su un telefono) · CORRETTO (potatura del giro 10, 03/10: il ramo Haptics di app.js tolto, EveryTapIsFeltTest aggiornata. DECISIONI 2026-10-03 (9))**

- **Dove**: `app.js:6098-6102` (`tick`) e la strategia E di `haptic-test.js:69-75`.
- **Perché**: l'app nativa include solo `@capacitor/app`, `@capacitor/browser`, `@hybrx/health`
  (`mobile/scripts/configure.mjs:33`, fissato da `mobile/tests/configuration.test.mjs:20`); `@capacitor/haptics` non è
  in `mobile/package.json`. `isPluginAvailable('Haptics')` è sempre falso (il controllo stesso è del 29/09, proprio perché
  il ponte rispondeva a qualunque nome).
- **Verifica**: VERIFICATO leggendo configurazione e prova del wrapper; non provato su un telefono. **Righe**: ~6.
  **Correzione**: togliere il ramo, o aggiungere il plugin se Luca lo vuole — è una decisione (vedi S-139). **Sforzo**: S.

### S-265 — Due chiavi dei messaggi tenute vive da un prefisso generoso di `UnusedMessageKeyTest`
**MORTO · VERIFICATO (giro 10, 03/10: ricerca delle chiavi nei template e nel codice) · CORRETTO (potatura del giro 10, 03/10: le due chiavi tolte; UnusedMessageKeyTest più stretta, vista rossa con le chiavi ancora nei pacchetti. DECISIONI 2026-10-03 (9))**

- `field.measurements`, `field.bmi` (`messages.properties:38,42`, `messages_it.properties:47,51`): l'unico `'field.' +`
  (`user/profile.html:454`) produce solo `waist|neck|hip`. Nessun altro uso, neanche in Java.
- **Debolezza della prova**: `UnusedMessageKeyTest` accetta qualunque chiave sotto un prefisso unito con `+` (lo dice
  il suo javadoc); per il resto la passata stretta (commenti tolti) non trova chiavi vive solo per un commento, e i
  due pacchetti hanno le stesse 2.118 chiavi. **Righe**: 4. **Sforzo**: S.

### S-266 — La pagina di prova della vibrazione è ancora pubblicata, e nessuna voce la ricorda
**MORTO · VERIFICATO (giro 10, 03/10) · IN SOSPESO (Luca: toglierla o tenerla)**

- `static/js/haptic-test.html` (30 righe), `haptic-test.js` (91), `app.css:17433-17436`: «provvisoria, si toglie
  quando la vibrazione va» (`docs/DECISIONI.md:24806-24813`, 29/09). Raggiungibile senza accesso in produzione
  (`/js/haptic-test.html`), nessun dato. Nessuna voce in `DA-FARE.md` la ricorda. **Da decidere** (Luca ha l'esito della
  prova sull'iPhone?). **Sforzo**: S.

### S-267 — Colonne: due da togliere (una subito, una dopo il tema chiaro), cinque ancora da decidere
**MORTO · VERIFICATO (giro 10, 03/10: 126 migrazioni applicate a un database di prova, nessun lettore in SQL nativo né nei vincoli) · IN PARTE (03/10: `workout_sessions.adoption_answered` tolta con V127; `users.preferred_theme` in due rilasci, DA-FARE §24; le colonne di S-139 sono decisioni) · APERTO**

- **`workout_sessions.adoption_answered`** (V45): non mappata e mai letta da b39017f7 (29/09); `OPERAZIONI.md:1485`
  dice già «can be dropped by a later migration, once [V125] is in production». Nessun indice né vincolo che la nomini
  (catalogo verificato); la legge solo l'export a riga intera (`scripts/export-athlete.sql:106`, `to_jsonb(t)`), che
  si adegua da solo. Pronta: `ALTER TABLE workout_sessions DROP COLUMN adoption_answered` in una migrazione nuova.
- **`users.preferred_theme`**: dopo S-260 scritta sempre «dark» (`UserService.java:479`) e letta da nessuno. Due passi come
  V113/V114: smettere di scriverla e leggerla, poi toglierla (con il suo `CHECK`).
- **Ancora aperte dai giri 1-2 (S-139)**, verificate sullo schema vero, scritte e mai lette: `diet_plans.kcal/protein_g/
  carbs_g/fat_g`, `chat_messages.prompt_tokens/completion_tokens`, `macro_cycles.target_time_seconds`,
  `users.intake_updated_at`; e `athlete_records.note`, non mappata (S-143). **Non morte**: `ai_calls.cached_input_tokens`
  e `ai_calls.model` (le legge la query di `OPERAZIONI.md:1067`), `users.health_consent_at/consented_policy_version`
  (prova del consenso), `created_at/updated_at` (bollettini dei trigger, finiscono nell'export), `persistent_logins.*`
  (Spring Security).
- **Verifica**: VERIFICATO (schema da V1 a V126 applicato su un database mio; colonne contro le stringhe SQL che
  nominano anche la loro tabella, JPQL per nome di campo, `@OrderBy`, derivate di Spring Data). **Sforzo**: S per
  `adoption_answered`, M per il tema (due rilasci).

### S-268 — Una ventina di membri usati solo dalle prove
**MORTO · VERIFICATO (giro 10, 03/10: grafo delle chiamate; priorità bassa) · IN PARTE (03/10: i quattro membri più netti tolti; gli altri restano, con il perché in DECISIONI 2026-10-03 (9)) · APERTO**

Il grafo li vede chiamati solo da `src/test`; il confronto con 7b0d730 dice quali sono nuovi.
- **Nuovi dal giro 9**: `LastSessionCard(activity, zone, rating, volumeKg)` (`LastSessionCard.java:32`),
  `DailyEnergy(int, boolean, boolean)` (`DailyEnergy.java:34`), i due overload di `WorkoutExerciseLogView` (`WorkoutExerciseLogView.java:30, :38`).
- **Vecchi**: `AthleteTimeFormat(ZoneId)`, `AthleteDiscipline(sport, km, sessions)`, `AthleteIntakeForm(4 arg)`,
  `MealCorrectionForm(String)`, `WeekRearranger.Session(6 arg)`, `AgendaDay(day, sessions)`, `NextWorkout.hasSomethingLeft`,
  `AccountStatus.fromId`, `NutritionEntry.getDescriptionKey`, `PlannedSession.getMacroCycleId/getUpdatedAt`,
  `TrainingPlan.getUpdatedAt`, `UserAccount.setAccountStatus`, `WorkoutExerciseLog.wasRaisedByCoach`,
  `SportType.selectable`, `WeekPace.isClosingShort`, `NoteAgeing.needsChecking` (le prove asseriscono anche `marker`,
  che è il vivo).
- **Non morti, ganci dichiarati per le prove** (lasciare): `AiBudgetGuard.athletesHoldingSlots/availableCallSlots`,
  `AccountResetRepository.clearedTables`, `GarminFitParser.effectiveMaxSamples` — il cui javadoc («for the log line and
  the tests») è falso a metà: la riga di log usa il campo.
- **Righe**: ~90 main, una ventina di prove da spostare su una fixture o sui costruttori canonici. **Sforzo**: M.

### S-269 — Commenti e frasi false lasciati dal tema chiaro spento e dal volume tolto
**BASSO · VERIFICATO (giro 10, 03/10: letti uno per uno) · CORRETTO (potatura del giro 10, 03/10: le frasi elencate sono vere o tolte con il loro codice. DECISIONI 2026-10-03 (9))**

`landing.html:14-20` (una casella del chiaro che non esiste); `app.css:763-770` (la «vetrina» e un `:has()` che non
ci sono più) e `:886-896` («due sono scure e due chiare»); il javadoc di `ContrastTest.palette` («four palettes… two
light»); `app.js:2394` («each palette carries its own ground (dark or light)»); `Theme` («The two colour themes»);
il commento di `TheRestStartsByItselfTest:64-66` (contraddice `src/main/resources/static/CLAUDE.md`); `GarminFitParser:104`; i commenti
di `dashboard/index.html:249,295-305` e di `DashboardSummary/DashboardService` che descrivono il grafico al presente.

### S-270 — Quattro finestre del prompt leggevano una pagina da dieci righe e la chiamavano «14 giorni»
**MEDIO · CONFERMATO (03/10: il codice letto, e la forma riprodotta con la prova) · CORRETTO (03/10: ogni finestra è una query per data, `TrainingHistoryService.since`, con un tetto che è una difesa e non la finestra; `TheWindowIsByDateNotByPageTest` tiene fuori dai servizi la forma vecchia, `AWindowOfDaysIsReadByDateIT` legge la query sul banco. DECISIONI 2026-10-03 (25), lotto A di `CONTESTO-E-ABITUDINI.md`)**

- **Dove**: `PlanProposalService` («ultimi 14 giorni» e «schema delle ultime 4 settimane», due letture
  della stessa pagina) e `DashboardCommentService` («ultimi 7 giorni», «oggi e ieri»): tutti
  `history.page(userId, 0)`, dieci righe, poi un filtro per data.
- **Scenario**: un atleta con sei sedute a settimana chiede la settimana: lo schema delle «quattro
  settimane» è costruito su dieci giorni, e il piano proposto sale di carico senza saperlo. Chi fa
  doppie sedute perde dai «7 giorni» della home le più vecchie.
- **Correzione**: una query per intervallo di date, con l'owner dentro, e il tetto scritto come tetto.

### S-271 — Un doppio tocco su «Crea il piano» fa due piani: il calendario ha le sedute di tutti e due, e verso una gara un tocco è un 500
**ALTO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero e richieste HTTP simultanee a un'istanza locale) · APERTO**

- **Dove**: `templates/training/plan-new.html:45` (il modulo non ha `data-send-once`, che hanno altri 36 moduli,
  compreso quello di una data in `athlete-events.html:195`); `PlanBookController.java:135-215` (nessun gettone
  d'invio); `PlanBookService.create` (`PlanBookService.java:186-312`: nessun controllo della stessa richiesta due
  volte; il tetto dei piani aperti a `:271` è «conto e poi inserisco»); `PlanCalendar.takenByOthers`
  (`PlanCalendar.java:368-377`) vede solo le righe già confermate; `MacroCycleService.openBlock`
  (`MacroCycleService.java:155-164`) cerca e poi inserisce contro `uq_macro_cycles_one_active_race`;
  `AthleteEventService.markOnce` cerca e poi inserisce.
- **Scenario**: «Nuovo piano», «Migliorare, corsa, 4 a settimana», e un doppio tocco su «Crea il piano» (o il
  secondo tocco di chi non vede partire la pagina). Due `POST /piani` → due 302, **due piani aperti uguali**:
  - in sequenza (fra 20 e 400 ms l'uno dall'altro): il secondo riempie i giorni lasciati liberi dal primo, la
    settimana dopo ha **7 sedute invece di 4** (78 righe invece di ~45 su 12 settimane);
  - contemporanei: **29 giorni su 29 con due sedute**, 5 coppie su 5;
  - scopo «Gara» senza generatore (nuoto): la gara compare **due volte** nel calendario lo stesso giorno, il difetto
    che `markOnce` doveva chiudere;
  - verso una maratona, una mezza o un Hyrox: uno dei due è **un 500** con traccia ERROR
    (`DataIntegrityViolationException … uq_macro_cycles_one_active_race`, 8 coppie su 8 via HTTP, 3 su 3 in IT),
    la pagina d'errore sopra un piano che il primo tocco ha creato.
- **Impatto**: un carico di allenamento quasi doppio, scritto in calendario senza nessun avviso, che un'atleta segue
  se non si accorge del piano gemello in `/piani`. È la ragione dell'ALTO: la condizione (un doppio tocco su un
  invio che impiega qualche centinaio di millisecondi) è comune sul telefono, e l'effetto è sul corpo.
- **Verifica**: VERIFICATO due volte, da due agenti, e le IT rilanciate da me: `PlansScan11IT`
  (`aSecondTapMakesASecondPlan` → `openPlans=2 sessionsNextWeek=7`; `twoTapsAtOnce` → `daysWithTwoSessions=29`;
  `creatingAPlanThroughThePageTwice` → `POST /piani` due volte, 302 e 302, `openPlans=2 plannedRows=358`;
  `twoFirstBlocksAtOnce` → 3 giri su 3 con il 500); sull'istanza locale `plan_double_tap_gap.py`,
  `plan_double_tap_open.py`, `plan_double_tap_swim.py`, `plan_double_tap.py` (copia dell'agente della superficie,
  `scan11/`). In locale la finestra del 500 è sotto i 30 ms; con un database più lento è PLAUSIBILE più larga.
- **Correzione proposta**: `data-send-once` sul modulo e sui due bottoni del foglio «collegali o sostituisci»; sul
  server la creazione idempotente — un `pg_advisory_xact_lock` per atleta in cima a `create` (come
  `replaceTheOne`), con dentro il conto dei piani aperti e `markOnce`, e una richiesta uguale entro pochi secondi
  che porta al piano già nato; la violazione di `uq_macro_cycles_one_active_race` diventa la domanda «collegali o
  sostituisci», non un 500. Prova: una IT che intreccia due transazioni.
- **Sforzo**: S-M.

### S-272 — `main` è rossa dal commit della chat unica, e il commit è in produzione: la guardia delle query della home non gira più
**MEDIO · VERIFICATO (giro 11, 04/10: suite intera in locale, CI di GitHub, deploy e log di Railway) · APERTO**

- **Dove**: `src/test/java/app/hybrx/view/TheHomeTakesAFingerTest.java:48,55` chiede ancora la regola
  `.record-tile.conversation-row`, che `56eb1dd` ha tolto da `app.css` insieme all'elenco delle conversazioni;
  `src/test/java/app/hybrx/controller/TheHomeCountsItsQueriesIT.java:242-243` semina **due** conversazioni per
  atleta, che l'indice unico di V132 (`uq_chat_conversation_per_athlete`) rifiuta.
- **Cosa succede**: la CI di `56eb1dd` (run 1608, `37159819787`) si ferma alle prove veloci (`TheHomeTakesAFingerTest.
  theWholeTileIsTheTarget`), quindi **le prove d'integrazione di quel commit non sono mai partite in CI**, e il commit
  porta V132, una migrazione che non si annulla. Railway l'ha pubblicato comunque: deploy `96742d3e`, creato alle
  22:51:05, `SUCCESS` alle 22:52:27, V132 applicata alle 22:52:15 in 0,099 s; la CI è finita rossa alle 22:53:47
  (`source.checkSuites: false`, S-002). Rilanciate qui sul banco, le IT sono 202 con un errore: proprio
  `TheHomeCountsItsQueriesIT`, che si ferma nella semina con `DuplicateKeyException` prima di contare. **La guardia
  di S-247 è spenta** finché la semina non cambia (V132 in sé regge: le altre 201 IT, chat comprese, sono verdi).
- **Misura**: con una conversazione sola da 60 messaggi la home fa 58 istruzioni alla prima apertura e **46 alla
  seconda**, sotto la soglia di 52 (`HomeScan11IT` dell'agente del database): oggi la home non è peggiorata, è la
  prova che non lo direbbe.
- **Correzione proposta**: una conversazione nella semina della IT; togliere `conversation-row` dalle due righe di
  `TheHomeTakesAFingerTest` (e dal commento a `:43`); poi CI verde e «Wait for CI» (S-002).
- **Sforzo**: S.

### S-273 — Dopo «Ricomincia da capo» il coach manda al fornitore, per altre sei ore, i sei mesi appena cancellati: infortuni per nome, peso, check-up, record
**MEDIO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero, e da capo a fondo via HTTP con un fornitore finto) · APERTO**

- **Dove**: `SixMonths.java:80` (`@Cacheable(value = CacheConfig.SIX_MONTHS, key = "#userId")`), `CacheConfig.java:47-51`
  (scade sei ore dopo la scrittura); `GdprService.java:209-212` (`forgetWhatIsInMemory` svuota solo i grafici e il
  riepilogo della home); `PhoneImports.eraseAll` non svuota niente; nessuna `@CacheEvict` di `SIX_MONTHS` nel codice.
  Il blocco va al modello da `ChatService.java:590` e da `AthletePortrait.java:172` (settimana proposta e scheda).
- **Scenario**: l'atleta con un anno di dati fa una domanda in chat (il blocco entra in cache), poi «Ricomincia da
  capo» con la password: il database ha 0 attività, 0 infortuni, 0 pesate, 0 check-up, 0 record (`Recorded data reset
  … rows=3746`). La domanda dopo porta ancora al fornitore *«SIX MONTHS… weight 70.0 kg avg… INJURIES IN THE PERIOD:
  Polpaccio destro contratto from 2026-09-23, still open; Tendine d'Achille…»* e i record, mentre il blocco degli
  infortuni aperti, che legge il database, è vuoto: il prompt si contraddice. Dopo la cancellazione dell'account la
  voce resta in memoria fino alla scadenza (non la legge nessuno). Lo stesso per sei ore dopo una correzione singola
  (un infortunio tolto).
- **Impatto**: dati di salute che l'atleta ha chiesto di cancellare arrivano a un terzo per sei ore; il coach parla
  di un passato che non c'è. È la famiglia di S-137 (la telemetria in cache dopo l'azzeramento), su una cache nata il
  03/10.
- **Verifica**: VERIFICATO — `scan11/TheSixMonthsOutliveTheErasureScanIT` (copia dell'agente dei dati), rilanciata da
  me: dopo `resetRecordedData` `render()` restituisce ancora *«Ernia al disco L5 from 2026-09-13, still open»*, e dopo
  `deleteAccount` la voce in cache non è vuota; e da capo a fondo dall'agente del modello, con il corpo della richiesta
  catturato dal fornitore finto.
- **Correzione proposta**: `SixMonths.forget(userId)` con `@CacheEvict`, chiamato da `forgetWhatIsInMemory`, da
  `PhoneImports.eraseAll` e dove si chiama già `dashboard.invalidate`; una prova che dopo reset e cancellazione
  guarda **ogni** cache di `CacheConfig` con l'atleta nella chiave, così la prossima non ripete lo sbaglio.
- **Sforzo**: S.

### S-274 — Le date segnate non hanno un tetto, e quelle di 180 giorni indietro e avanti entrano tutte in ogni prompt e in ogni pagina
**MEDIO · VERIFICATO (giro 11, 04/10: istanza locale con PostgreSQL vero e un modello finto) · APERTO**

- **Dove**: `AthleteEventService.java:324-331` (`forThePrompt`: la query non ha `LIMIT`); `:44` (`DAYS_BEHIND`,
  passato in questo giro da 60 a 180 giorni, `LongMemory.DAYS`); la leggono `ChatService.java:586`,
  `DashboardCommentService.java:2725`, `AthletePortrait.java:216` attraverso `MarkedDates.appendTo`; nessun tetto di
  righe in `AthleteEventService.add` (il «tetto di righe su `athlete_events`» proposto in S-097 non è stato fatto: S-097
  si è chiusa sul costo degli embedding). L'unico freno è il secchio `events`, 30 l'ora
  (`AthleteEventController.java:96`, `PlanBookController.java:168`).
- **Scenario**: un'atleta attivata, con uno script, segna 30 date l'ora per un giorno (`POST /events`, o `/piani`
  con scopo Gara): ~700 date nella finestra, ognuna con un titolo da 120 caratteri e una nota da 300.
- **Impatto**: la domanda in chat passa da **32.334 a 380.941 caratteri** (~95-110k token invece di ~8-12k), e lo
  stesso i riquadri, la settimana proposta e la scheda. Con `AI_DAILY_PLATFORM_TOKEN_CAP` a 10 M bastano ~90 chiamate
  di quell'atleta per spegnere il coach a tutti per 24 ore (aggrava S-251); ~0,015 $ a chiamata; oltre ~1.000 date il
  prompt supera la finestra del modello e la sua chat fallisce. Le pagine: `/dashboard` **1,43 MB in 2 s** (727
  titoli), `/programma` **1,86 MB in 3 s**, contro 162 KB e 41 KB di un'atleta normale, a ogni ricarica.
  Senza malizia il numero cresce piano (chi segna dieci gare l'anno), ma la finestra è triplicata in questo giro.
- **Verifica**: VERIFICATO — `scan11/events_prompt.py 700` (copia dell'agente della superficie): righe scritte via
  SQL uguali a quelle di `POST /events`, domanda passata dall'app vera, messaggi al modello catturati dal finto; le
  pagine misurate sulla stessa istanza.
- **Correzione proposta**: nel prompt le N date più vicine a oggi (per esempio 12) con il `LIMIT` nella query e una
  riga «e altre K»; un tetto per atleta sulle date future (per esempio 200) in `add`/`markOnce`; le pagine con una
  finestra e un limite.
- **Sforzo**: S-M.

### S-275 — Con la conversazione unica ogni domanda porta gli ultimi dieci scambi prima dei dati dell'atleta: +54% di token, e niente in cache
**MEDIO · VERIFICATO (giro 11, 04/10: fornitore finto che conta con il tokenizzatore di gpt-4o-mini; log di produzione) + PLAUSIBILE (il risparmio di cache) · APERTO**

- **Dove**: `ChatService.java:66` (`HISTORY_TURNS = 10`); `:729-759` (`recentHistory`: gli ultimi 20 messaggi, senza
  tetto di token e senza limite d'età); `:632-675` (l'ordine: sistema → storia → dati dell'atleta → domanda);
  `ChatService.conversationOf` e V132.
- **Scenario**: prima il «+» ripartiva da zero; dal 03/10 ogni domanda paga venti messaggi, anche dopo tre mesi di
  silenzio e su un altro argomento (fino a 2.000 caratteri per domanda, fino a 1.400 token per risposta). In
  produzione, dopo il deploy: `history=2021…12125 (20 messages)` nelle righe `Chat prompt, characters`.
- **Misura** (risposte finte di 624 token): profilo vuoto 11.917 token senza storia → **18.322** con dieci scambi
  (+54%); un anno di dati 19.495 → **25.902**; dieci scambi lunghi **40.878**. Il prefisso uguale fra due domande di
  fila è solo strumenti e regole (~11,2k): la storia scorre di uno scambio a ogni domanda, e i dati dell'atleta che
  la seguono (8.232 token, uguali per i primi 5.456 fra due domande a quattro minuti) non vanno mai in cache.
- **Impatto**: ~+6,4k token per completamento, ~+51k al giorno per atleta: ~0,10-0,20 € al mese per atleta (1-2 € con
  10, 10-20 € con 100, 100-200 € con 1.000); nel caso peggiore ~4 € al mese per atleta. È una delle due ragioni per cui
  il fusibile da 10 M token ora scatta intorno ai 28-29 atleti attivi (S-251; il giro 10 diceva 40-50).
- **Correzione proposta**: un budget per la storia (gli ultimi tre scambi interi, i più vecchi tagliati a ~600
  caratteri, un limite d'età: gli scambi vecchi sono già nei riassunti); riordinare sistema → dati dell'atleta (con
  l'ora al minuto in fondo, come la home dal 02/10) → storia → domanda; facoltativo, la finestra che scorre a blocchi.
  PLAUSIBILE: ~5-8k token a metà prezzo per completamento (il finto non emula la cache del fornitore).
- **Sforzo**: S-M.

### S-276 — Un piano lungo riempie il tetto delle 200 sedute aperte, e dopo una seduta aggiunta a mano è rifiutata
**MEDIO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero, trovata da due agenti) · APERTO**

- **Dove**: `PlannedSessionService.java:89` (`MOST_OPEN_SESSIONS = 200`) e `:1393` (il controllo, solo in
  `schedule`); `PlanCalendar.write` (`PlanCalendar.java:131`, `saveAll` senza tetto); `PlanBookService.java:76,79`
  (`MOST_WEEKS = 52`, `MOST_DAYS_AHEAD = 731`).
- **Scenario**: «Nuovo piano», 52 settimane a 5 sedute → **256 sedute aperte**; una gara fra 725 giorni a 7 sedute →
  **723 righe** in ~100 ms; bastano due piani da 20 settimane a 5. Da lì ogni «Aggiungi seduta» risponde *«Hai già
  troppe sedute in programma. Chiudine qualcuna prima di aggiungerne altre»*, a un'atleta che non ne ha scritta
  nessuna. Il tetto, nato per limitare le righe per atleta, lo scavalca il generatore.
- **Verifica**: VERIFICATO — `APlanFillsTheCeilingScanIT` (`written=256`, `planned.error.tooMany`) e
  `PlansScan11IT.aLongPlanFillsTheCeiling`/`aFarRaceWritesHowMany` (`written=723`), rilanciate da me.
- **Correzione proposta**: il tetto conta solo le sedute scritte a mano (`macro_cycle_id IS NULL`), o una finestra di
  date; il generatore un tetto suo, dichiarato in `OPERAZIONI.md`. In più `close` («le sedute restano») allunga il
  problema.
- **Sforzo**: S.

### S-277 — «Collega» fra due piani riscrive da oggi: la seduta di oggi già saltata torna da fare, e le modifiche dell'atleta spariscono
**MEDIO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero) · APERTO**

- **Dove**: `PlanCalendar.write` (`PlanCalendar.java:113-114`: cancella tutte le sedute del piano da oggi in poi,
  saltate e modificate comprese; a `:134` rimette a posto solo le fatte); lo chiamano `PlanBookService.merge`
  (`:379`, `:409`) e il ramo «Unisci» di `create`.
- **Scenario**: l'atleta salta la seduta di oggi con il motivo «infortunato» e la nota «ginocchio», e cambia una
  seduta della settimana dopo; poi collega un altro piano. La seduta di oggi è di nuovo da fare, senza motivo e senza
  nota; la modifica non c'è più. `dropSessionsOf` toglie al piano assorbito anche le sedute passate non fatte, cioè la
  storia che le abitudini sulla costanza contano.
- **Verifica**: VERIFICATO — `PlansScan11IT.mergingRewritesTodaysSkip`, rilanciata da me: `todayAfter=[status=PLANNED,
  skip_reason=null, skip_note=null]`, `movedStillThere=0`.
- **Correzione proposta**: non cancellare le righe saltate né quelle toccate dall'atleta (serve un segno «modificata»),
  o riscrivere da domani.
- **Sforzo**: S-M.

### S-278 — Un rientro da un infortunio collegato a un blocco di maratona diventa il blocco: ripetute e lungo al posto di corsa e cammino
**MEDIO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero) · IN SOSPESO (Davide: la regola; non è in DA-FARE §31)**

- **Dove**: `PlanBookService.merge` (`:395`: resta sempre il blocco); `PlanCalendar.write:119` (un blocco ignora i
  suoi scopi); `PlanCalendar.leading` (la regola «chi rientra da un infortunio rientra» vale solo per i piani che non
  sono un blocco).
- **Scenario**: prima del collegamento la settimana del rientro è riabilitazione, 10×(1' di corsa + 1' di cammino),
  rinforzo; dopo «collegali» è **4×1000 m a 5:25/km**, un lungo da 7 km e la forza per la corsa, e il piano dice
  ancora «Gara, Rientro da un infortunio».
- **Verifica**: VERIFICATO — `PlansScan11IT.anInjuryReturnMergedIntoABlock`, rilanciata da me (`purposes=RACE,
  INJURY_RETURN`, la settimana dopo con le ripetute).
- **Correzione proposta**: rifiutare la fusione di un rientro in un blocco finché Davide non decide la regola; almeno
  non mostrare uno scopo che il generatore ignora.
- **Sforzo**: S.

### S-279 — «Unisci» con un blocco la cui gara è già passata fa partire il piano nuovo dalla settimana 22 di 38
**MEDIO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero) · APERTO**

- **Dove**: `PlanBookService.create:250-268` (il blocco aperto si cerca senza guardare la data); `MacroCycle.retarget`
  (tiene la data d'inizio vecchia); `MacroCycleService.current`; `plan-new.html:272` («Unisci» è il bottone
  principale).
- **Scenario**: un blocco resta aperto dopo la sua gara; chi crea la gara dopo si sente chiedere «collegali o
  sostituisci?» su una mezza del 4 settembre. Con «Unisci» il piano parte dalla **settimana 22 di 38**, con inizio il
  7 maggio, e salta la base: la prima settimana ha 6×1000 m e un lungo da 10 km. Con «Sostituisci» lo stesso piano è
  alla settimana 1 di 17, con 4×1000 m e 8 km.
- **Verifica**: VERIFICATO — `PlansScan11IT.aMergeOntoAFinishedBlock`, rilanciata da me.
- **Correzione proposta**: chiudere come finito un blocco la cui gara è passata prima di fare la domanda (come
  `finishThePast` fa già per gli altri piani).
- **Sforzo**: S.

### S-280 — Le abitudini di chi smette di registrare non si ricontano più, e restano nel prompt come «vere oggi»
**MEDIO · VERIFICATO (giro 11, 04/10: IT su PostgreSQL vero) · APERTO**

- **Dove**: `NightlyJobs.generateHabitInsights` (`NightlyJobs.java:266-271`: visita solo chi ha registrato qualcosa
  negli ultimi sette giorni, `findEngagedSince`); `AthleteNotes.java:113` le presenta con *«true as of today»*.
- **Scenario**: un'atleta ferma da 45 giorni torna in chat; il coach legge ancora *«Tende a fare tutte le sedute di
  corsa (18 su 18, ultime 4 settimane)»* e, per la regola del 03/10, la nomina con i numeri e chiede se è ancora così.
  I 28 giorni di grazia delle abitudini messe da parte non scattano, perché la notte non passa da lei.
- **Verifica**: VERIFICATO — `PlansScan11IT.aHabitOfAnAthleteWhoStopped`, rilanciata da me: la notte gira con 0
  atleti attivi e l'abitudine `adherence.running.all` resta.
- **Correzione proposta**: la notte visita anche chi ha abitudini con la chiave e non è attivo, e riscrive con prove
  vuote, che le tolgono.
- **Sforzo**: S.

### S-281 — Due «c'è? se no salvo» nuovi contro due chiavi uniche: la prima domanda in chat e «Collega» toccati due volte sono un 500
**BASSO · VERIFICATO (giro 11, 04/10: IT che intrecciano due transazioni, e richieste HTTP simultanee) · APERTO**

- **Dove**: `ChatService.java:781-784` (`conversationOf`: `findMostRecent().orElseGet(save)`, senza transazione; ci
  passano `ask`, `decide` e `answerFixed`) contro `uq_chat_conversation_per_athlete` di V132;
  `PlanBookService.addEvents` (`:549-569`: `exists`, poi `save`) e `:306-307` contro `plan_events_pkey`. Va contro la
  regola di `src/main/java/app/hybrx/repository/CLAUDE.md` («una riga che due richieste possono creare insieme la crea
  il database»).
- **Scenario**: la prima domanda di sempre (o la prima dopo un azzeramento) mandata due volte insieme — doppio tocco,
  due schede, telefono e computer — o un doppio tocco su «Collega». Una delle due è un 500 con traccia ERROR; in chat
  la seconda domanda si perde senza una frase (con htmx non arriva nessun frammento). Nessun costo: si ferma prima
  della prenotazione.
- **Verifica**: VERIFICATO — `TwoFirstQuestionsScanIT` e `TwoLinksAtOnceScanIT` rilanciate da me (*«duplicate key …
  uq_chat_conversation_per_athlete»*, *«… plan_events_pkey»*); via HTTP `chat_first_race.py` 7 coppie su 10 `[302,
  500]`, `link_double_tap.py` 8 su 8. (Una terza prova con tre domande in parallelo ha dato una conversazione sola: la
  finestra è di millisecondi.)
- **Correzione proposta**: `INSERT … ON CONFLICT (user_id) DO NOTHING` e poi la lettura per la conversazione; `INSERT
  INTO plan_events … ON CONFLICT DO NOTHING` per i legami — la forma di `HiddenRecordRepository.hideOnce`, con la sua
  IT a due transazioni.
- **Sforzo**: S.

### S-282 — V132 ha tenuto il filo creato per ultimo e non quello usato per ultimo: una proposta aperta e un «annulla» si sono persi, e i vecchi `/chat/{id}` dicono «Non trovato»
**BASSO · VERIFICATO (giro 11, 04/10: V132 rifatta su un database popolato e sull'istanza locale; letto il deploy di produzione) · APERTO**

- **Dove**: `V132__one_conversation_per_athlete.sql:13-17,22-26` (`ORDER BY user_id, created_at DESC, id DESC`); il
  commento a `:8-9` («una proposta ancora aperta su un filo vecchio, che era scaduta comunque»);
  `CoachPendingActions.java:23` (una proposta vale 24 ore), `CoachOperations.java:73` (l'«annulla» della settimana
  vale 7 giorni); `ChatController.java:202-207` e `:221-229` (`/chat/{id}` e `/chat/{id}/earlier` chiamano
  `ChatHistoryService.requireOwned`, che dà 404).
- **Scenario**: un'atleta che aveva riaperto dall'elenco un filo vecchio, con una proposta di un'ora prima e una
  settimana riorganizzata due giorni prima, e un filo più nuovo con una domanda sola: sopravvive il nuovo, la proposta
  (non scaduta, al contrario del commento) e l'«annulla» se ne vanno. Un segnalibro o una scheda aperta prima del
  rilascio su un filo cancellato dà «Non trovato», e «mostra le precedenti» su quella scheda non scambia niente,
  mentre il messaggio di `56eb1dd` dice che *«i vecchi indirizzi /chat/{id} aprono ancora la chat»* e il javadoc di
  `ChatController.conversation` che servono *«so that an old link or a bookmark still opens the chat»* (DECISIONI
  2026-10-04 (1): *«apre la stessa conversazione se è dell'atleta»*, che per un filo cancellato non è più vero). V132 è già applicata in produzione (S-272), quindi la prima metà è
  fatta e non si rifà.
- **Verifica**: VERIFICATO — `MigrationsOnPopulatedTablesScanTest` (V125, dati, V128-V131, poi V132: 11 messaggi
  prima e 11 dopo in un filo, in ordine; resta il filo creato per ultimo; `pending_action_type` e
  `rearrangement_undo` nulli); `PlansScan11IT.anOldThreadAddressAfterV132` e `v132_old_links.py`: il vecchio indirizzo
  404 con WARN, quello tenuto 200.
- **Note**: V132 non mette `statement_timeout` (900.000 messaggi spostati in 26,98 s, misurati; con i volumi di oggi
  niente rischio); `idx_chat_conversations_user` (V95) è ora doppione dell'indice unico.
- **Correzione proposta**: `/chat/{id}` e `/chat/{id}/earlier` rimandano a `/chat` per qualunque id (con una
  conversazione per atleta l'id non serve più, e non apre niente di altri); DECISIONI e `OPERAZIONI.md` dicono cosa
  V132 ha perso; togliere l'indice doppione in una migrazione nuova.
- **Sforzo**: S.

### S-283 — Il settimo piano è rifiutato con la scritta «Hai già {0} piani aperti»
**BASSO · VERIFICATO (giro 11, 04/10: pagina resa sulla catena vera) · APERTO**

- **Dove**: `messages_it.properties:2591`, `messages.properties:2527` (`trainingPlan.error.tooMany` con `{0}`), resi da
  `#{${planError}}` senza argomento in `plan-new.html:41`, `plans.html:28`, `plan.html:37`.
- **Verifica**: VERIFICATO — `PlansScan11IT.theSeventhPlanIsRefusedWithWhatWords`, rilanciata da me: *«Hai già {0}
  piani aperti: chiudine uno prima di aprirne un altro.»*
- **Correzione proposta**: il numero come argomento del flash, o una frase senza segnaposto; un caso nella prova delle
  chiavi con segnaposto. **Sforzo**: S.

### S-284 — `POST /storico/infortuni` accetta qualunque data: fuori dal calendario di PostgreSQL è un 500, nel 2099 si salva
**BASSO · VERIFICATO (giro 11, 04/10: istanza locale) · APERTO**

- **Dove**: `HistoryController.java:347-364`, `HistoryAndRecordsService.hurt` (`:540-552`): nessun controllo sulla data.
  Famiglia di S-258.
- **Verifica**: VERIFICATO — `fuzz_all.py` (6.600 richieste su 170 rotte, un solo 5xx: questo):
  `startedOn=+999999999-12-31` → 500 con *«date out of range»*; `-4713-01-01` → 500; `2099-01-01` → 302 e la riga
  `started_on=2099-01-01`, mentre lo strumento del coach chiede «today or earlier».
- **Correzione proposta**: rifiutare le date dopo il giorno dell'atleta e prima di un minimo (1900) con la frase del
  foglio; un caso in `AClientMistakeIsNotOurErrorTest`. **Sforzo**: S.

### S-285 — `/programma/salva` non ha limite: ogni `POST` cancella e riscrive tutte le sedute del blocco, fino a ~724
**BASSO · VERIFICATO (giro 11, 04/10: istanza locale) · APERTO**

- **Dove**: `ProgrammeController.java:232-244` (`saveToCalendar` → `planBook.writeTheBlock`); `PlanCalendar.java:113-131`
  (`deleteAll` + `saveAll`). Il comportamento c'era prima di `e6235de`; non era nel registro.
- **Verifica**: VERIFICATO — maratona al 2028-10-01, 7 giorni a settimana: 724 sedute; 20 `POST` in 1,23 s, ~60 ms
  l'uno, ognuno 724 cancellazioni e 724 inserimenti. Un ciclo di un solo atleta scrive e cancella ~23k righe al
  secondo: WAL e tabella gonfia (PLAUSIBILE l'effetto sul volume da 0,5 GB, S-008).
- **Correzione proposta**: `tryConsumeFor(userId, "events", …)` come le altre scritture del calendario, o riscrivere
  solo quando l'impronta del blocco cambia. **Sforzo**: S.

### S-286 — `/piani` legge tutti i piani e tutti i legami dell'atleta e pagina in Java; la settimana di un piano legge tutte le sue righe
**BASSO · VERIFICATO (giro 11, 04/10: istanza locale e IT) · APERTO**

- **Dove**: `PlanBookService.book` (`:432-458`: `findByUserIdOrderByRaceOnDesc` senza limite) e `:605`
  (`links.findByUserId`); `PlanCalendar.week()` legge tutte le righe del piano (fino a 723) per mostrarne sette.
- **Verifica**: VERIFICATO — 20.000 piani chiusi scritti via SQL: `GET /piani` da 108 ms a ~420 ms. Accumularne tanti
  è lento (secchio da 30 l'ora); con un anno normale le query sono costanti (8 su `/piani`, 13 su `/piani/{id}`).
- **Correzione proposta**: gli aperti con una query loro (al più 6), i chiusi con `Pageable` e un `count`, i legami
  solo dei piani mostrati; la settimana con una finestra di date. **Sforzo**: S.

### S-287 — Senza `APP_STORAGE_PATH` l'immagine risponde 500 a ogni caricamento `.FIT`
**BASSO · VERIFICATO (giro 11, 04/10: immagine del solo stadio di esecuzione, profilo `prod`, con e senza la variabile; il nome della variabile letto su Railway) · NON CORREGGO (Luca, 04/10: «lascia 287 così come è»: la variabile su Railway resta l'unico posto che dice dove vanno i file, nessuna riga nel Dockerfile; OPERAZIONI.md §6.2 e §6.3 la dicono obbligatoria, con il perché. DECISIONI 2026-10-04 (2))**

- **Dove**: `application.properties:132` (`${APP_STORAGE_PATH:./data/fit}`, che nel contenitore è `/app/data/fit`);
  `Dockerfile:32` (`WORKDIR /app`, di root); `Dockerfile:51` crea `/data/fit` ma nessun `ENV` ci punta (al contrario di
  `UPLOAD_TMP_DIR`, `:105`); `FitFileStorage.store` (`FitFileStorage.java:51-58`). Il commento del `Dockerfile` a
  `:39` dice che i file stanno in `/data/fit`: senza la variabile non è vero.
- **Scenario**: un ambiente nuovo dall'immagine, o la variabile tolta: ogni `POST /import` è un 500 *«Qualcosa è
  andato storto»* con `UncheckedIOException: Cannot store uploaded file for user …` a livello ERROR.
- **Oggi**: in produzione `APP_STORAGE_PATH` c'è (il nome è fra le variabili del servizio `Hybrx`; il valore non
  l'ho letto).
- **Verifica**: VERIFICATO — istanza `prod` senza la variabile → 500; con `APP_STORAGE_PATH=/data/fit` → 302 e lavoro in
  `PENDING`.
- **Correzione proposta**: `ENV APP_STORAGE_PATH=/data/fit` nel `Dockerfile`, accanto a `UPLOAD_TMP_DIR`, con una prova
  che legge il `Dockerfile`. **Sforzo**: S.

### S-288 — Il processo può riscrivere il suo codice e la sua configurazione: i `COPY` del `Dockerfile` danno i file all'utente dell'applicazione
**BASSO · VERIFICATO (giro 11, 04/10: dentro il contenitore, come uid 1001) · APERTO**

- **Dove**: `Dockerfile:34-37` (`COPY --from=build --chown=appuser:appuser …`), contro il commento a `:30` (*«a
  compromised process should not own the filesystem»*).
- **Verifica**: VERIFICATO — come uid 1001, `test -w /app/BOOT-INF/classes/application.properties` e `test -w
  /app/BOOT-INF/lib` sono veri (`/app` in sé no). Difesa in profondità: serve già un'esecuzione di codice.
- **Correzione proposta**: `COPY` senza `--chown` (file di root, leggibili da tutti); scrivibili restano `/data` e
  `/dev/shm`. **Sforzo**: S.

### S-289 — Il limite delle visite ai moduli pubblici conta anche la visita con un cookie morto, che non apre sessioni: dopo un rilascio, 15 al minuto per rete invece di 30
**BASSO · VERIFICATO (giro 11, 04/10: istanza `prod` locale) · APERTO**

- **Dove**: `LoginThrottleFilter.isAFirstVisitToAPublicForm` (`security/LoginThrottleFilter.java:198-201`: guarda solo
  `getSession(false) == null`); `StaleVisit.java:142-155`. Effetto del lotto 5 del giro 10 (S-202/S-238).
- **Scenario**: dopo un rilascio chi non ha «Mantieni l'accesso» e apre `/login` paga due gettoni: il `GET /login`
  con il cookie morto (302, nessuna sessione) e poi `/login?expired`. Su una rete condivisa (la palestra, il CGNAT
  dell'operatore) la soglia vera è 15 al minuto, non i 30 di `OPERAZIONI.md` (~riga 881).
- **Verifica**: VERIFICATO — 30 `GET /login` con 30 `JSESSIONID` inventati dalla stessa rete → tutti 302, nessuna
  sessione; il `GET /login` dopo, senza cookie → 429.
- **Correzione proposta**: nel predicato anche `request.getRequestedSessionId() == null`, con un caso in
  `ASessionOpensOnlyWhereItIsCountedIT`. **Sforzo**: S.

### S-290 — Le righe `SECURITY` e le risposte della catena di sicurezza non hanno l'id di correlazione
**BASSO · VERIFICATO (giro 11, 04/10: istanza `prod` locale, log JSON) · APERTO**

- **Dove**: `CorrelationIdFilter.java:28-33` (`@Order(10)`: gira dopo la catena di sicurezza, -100).
- **Verifica**: VERIFICATO — il 302 anonimo di `/dashboard` esce senza `X-Correlation-Id` (il 200 di `/login` ce l'ha);
  le righe JSON *«Login failed…»* e *«Successful login…»* non hanno `correlationId` (lo conferma il log di produzione).
- **Impatto**: un rifiuto d'accesso o un 429 non si lega a nessuna richiesta, e l'atleta non ha un id da citare (A09).
- **Correzione proposta**: l'id in un filtro prima della sicurezza (`HIGHEST_PRECEDENCE + 3`); lo `userId` resta dopo.
  **Sforzo**: S.

### S-291 — Con 170 rotte, il tetto di 100 valori «uri» della metrica delle richieste si riempie
**BASSO · VERIFICATO (giro 11, 04/10: istanza locale dopo il giro di tutte le rotte) · APERTO**

- **Dove**: nessun `management.metrics.web.server.max-uri-tags` in `application*.properties` (grep vuoto).
- **Verifica**: VERIFICATO — dopo il giro delle 170 rotte il registro scrive WARN *«Reached the maximum number of 'uri'
  tags for 'http.server.requests'»*: oltre il centesimo indirizzo visto dall'avvio, latenze ed errori non entrano
  nella metrica che `SPECIFICA` NFR-P1 usa.
- **Correzione proposta**: `management.metrics.web.server.max-uri-tags=300`. **Sforzo**: S.

### S-292 — `mcp-core` 0.18.3 è nel jar con una CVE alta, ma non è raggiungibile
**BASSO · VERIFICATO (giro 11, 04/10: albero delle dipendenze di esecuzione, 143 artefatti, contro il dump OSV Maven del 03/10) · APERTO**

- **Cos'è**: GHSA-8jxr-pr72-r468 (CVE-2026-35568, HIGH: DNS rebinding nei trasporti HTTP del server MCP, corretta in
  1.0.0), in `BOOT-INF/lib/mcp-core-0.18.3.jar`, portata da Spring AI 1.1.8. Nessun server MCP, nessuna
  autoconfigurazione MCP nel jar, nessun riferimento nel codice: non raggiungibile. È l'unico avviso dell'intero albero
  (il confronto di versioni è semplificato: PLAUSIBILE qualche falso negativo).
- **Correzione proposta**: escludere `mcp-core` e `mcp-json-jackson2` dallo starter se la suite resta verde; la
  correzione vera è Spring AI 2 (S-093). **Sforzo**: S.

### S-293 — 836 token di identificativi di nota in ogni prompt, anche dove nessuno strumento li può usare
**BASSO · VERIFICATO (giro 11, 04/10: corpi delle richieste catturati dal fornitore finto) · APERTO**

- **Dove**: `AthleteNotes.java:152` (`[noteId <uuid>]` per ognuna delle 30 note). Serve solo a `proposeNoteClosed` in
  chat; riquadri, coach della palestra, settimana proposta e scheda non hanno strumenti.
- **Impatto**: +836 token a richiesta (14% del prompt del coach della palestra, 5% di un riquadro): ~11,7k token al
  giorno per atleta, ~0,05 € al mese per atleta (0,5 / 5 / 46 € al mese con 10 / 100 / 1.000).
- **Correzione proposta**: gli id solo in chat, e corti (n1…n30, tradotti dal server nel turno). **Sforzo**: S.

### S-294 — Due letture nuove con la forma che il registro ha già corretto altrove: i sei mesi leggono gli infortuni con la pagina dello schermo, la chat ordina senza pari merito
**BASSO · PLAUSIBILE (giro 11, 04/10: codice letto; nessuna delle due si vede con i dati di oggi) · APERTO**

- `SixMonths.java:90`: `history.injuries(userId, 0)`, cioè la prima pagina dello schermo, 10 righe
  (`HistoryAndRecordsService.java:57,490`): con più di dieci infortuni quelli guariti nel periodo restano fuori e «and N
  more» conta male. È la forma di S-270 («il numero di pagina è dello schermo»).
- `ChatMessageRepository.java:22`: l'ordine è solo per istante, senza l'id; serve per la pagina della chat e per i
  venti messaggi al coach. Un pari merito vuole due messaggi nello stesso microsecondo, e «mostra le precedenti»
  rilegge sempre gli N più recenti: non salta né ripete. Famiglia di S-046 e S-173.
- **Correzione proposta**: una lettura per data per i sei mesi, con il suo tetto; `…OrderByCreatedAtDescIdDesc`.
  **Sforzo**: S.

### S-295 — Frasi false del giro 11: commenti, documenti e due messaggi di commit
**BASSO · VERIFICATO (giro 11, 04/10: letti uno per uno, i numeri misurati) · APERTO**

- `app.js:2524-2532`: *«below the composer sit «Nuova conversazione» and the list of earlier conversations»*: tolti da
  `56eb1dd`; il perché del codice sotto non regge più così.
- `SixMonths.java:42`, `ChatService.java:588`, `MODELLO.md:457`: il blocco dei sei mesi *«circa quattrocento token»*:
  misurati **1.113-1.140** per un'atleta con tre discipline. `AthletePortrait.java:45` e `MODELLO.md:473`: il ritratto
  *«3.500-4.500 token»*: misurati **7.559** (settimana) e **8.515** (scheda).
- `MODELLO.md:218,236` e `SecondCheck.java:30`: l'analisi notturna fra le superfici con il secondo controllo; dal 03/10
  la notte non chiama il modello (da aggiungere a S-254).
- Il messaggio di `56eb1dd` (*«i vecchi indirizzi /chat/{id} aprono ancora la chat»*) e il javadoc di
  `ChatController.conversation` (*«an old link or a bookmark still opens the chat»*): solo quello del filo tenuto
  (S-282). Il commento di V132 (*«scaduta comunque»*) sulla
  proposta: vale 24 ore.
- `scripts/debug-memory-note-flow.sh:64` fa `POST /memory`, che da `1c0763c` non c'è più (405, 0 righe): lo descrivono
  ancora `docs/prodotto/CHECK-UP.md:165-179` e `docs/DECISIONI.md:2392-2395`. Lo script è morto (S-300).
- I commit `1c0763c` e `c61c407` (03/10) portano il messaggio *«Un solo modo di andare in produzione, e .env lo legge
  l'applicazione»*, che è il lavoro del 17/09 (`OPERAZIONI.md:167,581`); i loro diff sono le abitudini, la memoria e
  V129 (135 e 20 file). Chi cerca V129 nel `git log` trova «.env». La storia non si riscrive: una riga in DECISIONI
  che dica cosa contengono. E `application.properties:336` nomina ancora «docker-compose», tolto il 17/09.
- Lasciati dalla rimozione delle note scritte a mano (`1c0763c`) e dalla chat unica, e trovati con il codice morto:
  `OPERAZIONI.md:954-966` (il tetto delle note da un modulo, `embed:form`, e `POST /programma/apri`, che non esistono
  più: S-296); `MemoryController.java:33-40` e `:131` («Aggiungi una nota», `?aggiungi=true`, «three posts»);
  `ChatRepository.java:26-27` e il javadoc di `ChatConversation` (più conversazioni per atleta); `Theme.java:10-12`;
  `app.js:237-239` («Preparala», `?evento`); `application.properties:168-169` («a note written by hand»);
  `app.css:1078-1079`; `src/main/resources/CLAUDE.md:428` (il `+` della testata e `has-two-signs`, S-298).
- **Sforzo**: S.

### S-296 — Le note scritte a mano e da un modulo se ne sono andate il 03/10, e hanno lasciato il loro Java: la lettura di una foto in nota, la nota dopo il commit e il suo tetto
**MORTO · VERIFICATO (giro 11, 04/10: tolto in una copia, compilazione pulita, suite veloce intera rilanciata da pulito; le tre ricerche) · APERTO**

- `PhotoReadingService.java:58-136` e `:153-287` (`read`, `parse`, `clip`, `messageKeyFor`, il prompt `INSTRUCTIONS` e
  cinque dipendenze), `dto/PhotoReading.java` intero e otto chiavi `photo.read.error.*`: l'unico chiamante era
  `MemoryController` (a `e6235de`), uscito con `1c0763c`. Resta una classe con `isAvailable()` e `MAX_PHOTOS`:
  toglierla è una riscrittura, non una potatura.
- `MemoryService.rememberAfterCommit`/`onNoteToRemember` (`MemoryService.java:218-259`), `event/NoteToRemember.java`,
  `AiBudgetGuard.reserveFormNote` con `FORM_NOTE` e `FORM_NOTES_PER_DAY` (`:200-223`, `:729-760`),
  `AiMemoryRepository.countBySourceFor` (`:203-209`): le correzioni di S-038 e S-097, che nessuno esegue più (i
  chiamanti in `AthleteEventService` e `PlannedSessionService` sono usciti con `1c0763c`). S-097 resta chiusa: la
  strada che costava non c'è più.
- `PlannedSessionService.memory` (`:100,104,110`), iniettato e mai letto; `PlanEventRepository.findByUserIdAndEventId`
  (`:24`), mai chiamato nemmeno dalle prove; l'attributo `openSheet` di `MemoryController.java:77`, che né
  `ai/memory.html` né `fragments/memory-list.html` leggono (il foglio si apre con `editing`); `Theme.fromId`
  (`Theme.java:34-41`), residuo di S-260.
- **Chi li tiene in vita**: `PhotoReadingServiceTest` (13 prove, ne resta una), `ANoteIsWrittenAfterTheCommitTest`
  (prende `onNoteToRemember` **per nome**), `TheNotesFromAFormHaveACeilingTest` e `…IT` (si cancellano con il codice:
  la strada non esiste), le liste di `AModelReplyIsNeverQuotedInTheLogTest` e `LedgerRecordsSpendTest`, la soglia di
  `EveryPhotoTakesThePhotoLaneTest` (da 5 a 4), 22 costruttori di `PlannedSessionService` nelle prove. Due asserzioni
  restano vuote (`TheDatesTheyMarkedTest:756`, `WhyDidYouSkipItTest:146`, `doesNotContain("rememberAfterCommit")`): la
  seconda si sposta su `doesNotContain("MemoryService")`.
- **Righe**: ~−480/+8 nel codice, ~−590 nelle prove (27 file). **Sforzo**: S.

### S-297 — La chat unica ha lasciato uno scambio fuori banda senza bersaglio a ogni risposta, e due campi nascosti che nessuno legge
**MORTO · VERIFICATO (giro 11, 04/10: le tre ricerche, tolto in una copia, suite verde) · APERTO**

- Il frammento `threadRefresh` (`fragments/chat-messages.html:183-199`) porta `<input id="conversationId"
  hx-swap-oob="true">`, il cui bersaglio è uscito da `chat/index.html` con `56eb1dd`: a ogni risposta htmx riceve uno
  scambio fuori banda senza bersaglio. I due `<input type="hidden" name="conversationId">` (`:135`, `:169`): `POST
  /chat/messages` non li legge più. `ChatController.java:228,296` tornano a `:: thread`.
- **Prove**: `ChatPhotoTest:63` (il nome della vista), `ChatActionButtonsTest:42` (asseriva il campo morto);
  `CoachPages.send(…conversationId…)` e `AButtonUnderAProposalIsNeverPaidIT:109` mandano un parametro ignorato.
- **Righe**: −21/+2. **Sforzo**: S. Non guardato nel browser (l'errore in console che dovrebbe sparire).

### S-298 — Regole CSS il cui markup è uscito il 03/10: il `+` della testata, i due segni, la foto di una nota, «il piano di adesso»
**MORTO · VERIFICATO (giro 11, 04/10: cercati anche i prefissi costruiti a runtime; tolte in una copia, suite verde) · APERTO**

- `.page-top-plus` (`app.css:6717,6727` nei gruppi, `:6750-6752`): l'ultimo `+` è uscito con `56eb1dd` (attenzione al
  gruppo: `.meal-log-plus,` diventa `.meal-log-plus {`); `.has-two-signs` (`:1099-1102`, commento `:1081-1082`);
  `.memory-sheet input[type=file]` e `.memory-photo-*` (`:5204-5216`, da `1c0763c`); `.record-state.programme-plan-now`
  (`:13802-13805`, da `d4b8ccd`). La classe `.chat-top` resta solo come aggancio.
- **Prove**: `CoachAndChatTakeAFingerTest.theTwoSignsDoNotOverlap` si cancella con `.has-two-signs` (la catena
  `memoryTop` si sposta su `header.page-top.has-sign`); gli elenchi di prefissi di `TheHomeRowsFollowThePaletteTest`
  perdono `.chat-top-list`, `.conversation-row`, `.chat-conversations`, `.memory-photo`.
- **Righe**: −32/+3. **Sforzo**: S.

### S-299 — La foto «dichiarata» di una seduta: `trainingPhoto` non la mette nessuno da quando Hyrox, OCR e CrossFit sono discipline
**MORTO · VERIFICATO (giro 11, 04/10: cercati `addAttribute`, flash e `getAttribute`; tolto in una copia, suite verde) · APERTO**

- Il parametro `declared` di `PlannedSessionView.photo` (`PlannedSessionView.java:179-184,188,198`),
  `fragments/week-strip.html:323` (`booked.photo(trainingPhoto)`), il commento di `DashboardController.java:476-478`
  («oggi nessuno la mette»): il gancio del 29/09 è superato da `6274bcc` (le tre discipline prendono la foto dal loro
  sport).
- **Prove**: `TheRunCardHasItsPhotoTest:78,81-85,133` e i suoi due `model.put("trainingPhoto")`.
- **Righe**: −8/+4 nel codice, −23/+15 nelle prove. **Sforzo**: S.

### S-300 — `scripts/debug-memory-note-flow.sh` prova un indirizzo che non esiste più, e due documenti lo raccomandano
**MORTO · VERIFICATO (giro 11, 04/10: come atleta, `POST /memory` → 405, 0 righe; `git log -S` sul controller) · APERTO**

- Lo script (100 righe) fa `POST /memory` con `content=`, tolto da `1c0763c`: fallisce sempre. Lo descrivono
  `docs/prodotto/CHECK-UP.md:165-179` e `docs/DECISIONI.md:2392-2395` (S-295).
- **Correzione**: togliere lo script e le righe dei documenti (o riscriverlo su `MemoryPersistenceFlowIT`, che copre già
  la strada vera). **Righe**: −100. **Sforzo**: S.

### S-301 — Da decidere: la colonna `chat_conversations.title`, che dal 03/10 non legge nessuno, e il ramo `HX-Redirect` delle note
**MORTO · PLAUSIBILE (giro 11, 04/10: letti i chiamanti; la colonna è nell'export) · IN SOSPESO (Luca: la colonna; P2 non si può verificare)**

- `chat_conversations.title` (`NOT NULL`), `ChatConversation.getTitle()` (`:105`, campo `:35-36`, `toTitle`) e il
  parametro `firstQuestion` di `ChatService.conversationOf`: dal `56eb1dd` li legge solo
  `TheAthleteHasOneConversationTest:58`, più l'export che copia la riga intera (`scripts/export-athlete.sql:68`). Il
  titolo era la prima domanda, che è già in `chat_messages`. Togliere vuol dire una migrazione nello stesso rilascio o
  due passi (come V113/V114), e l'export che perde una colonna: decide Luca.
- Il ramo `HX-Redirect` di `MemoryController.answer(String, Reply)` e il record `Reply` (`:147-172`, ~25 righe): serve
  solo a una `/memory` rimasta aperta da prima del rilascio del 26-27/09; nessun template posta più con htmx. PLAUSIBILE
  morto, non verificabile che nessuna pagina vecchia sia aperta.
- **Sforzo**: S-M.

### S-302 — Membri usati solo dalle prove, nuovi dal giro 10
**MORTO · PLAUSIBILE (giro 11, 04/10: ricerche testuali, distinti gli omonimi per tipo; non tolti) · APERTO**

- Il costruttore a quattro argomenti di `WeekRearranger.Habits` (`:246-249`, da `1c0763c`); `PlanWriter.Workout.hard`
  (`:218,230`, da `26022ee`: lo legge solo `APlanWritesEveryWeekTest` come oracolo, e non si ricava da `SessionKind`);
  `AthleteGoal.of(Category)` (`:261`), `OpenSessions.none()`, `AthleteIntake.empty()` (già orfani a `e6235de`). Si
  spostano le prove sul codice vivo o le fixture li costruiscono in altro modo, come S-268.
- **Righe**: ~30. **Sforzo**: S.

## Codice morto (giro 1)

Dal subagente, con un grafo delle chiamate sul bytecode (chiamate dirette, riferimenti a metodo,
override) e le tre ricerche testuali di `CLAUDE.md` su ogni candidato. Ho ricontrollato io i punti
che cambiano il comportamento (S-058, S-059); il resto è **da riverificare riga per riga al momento
della potatura**, che si fa in un lotto suo, compilando pulito.

| Categoria | Cosa | Righe |
|---|---|---|
| Java, metodi | getter di entità mai letti (`getUserId` su 16 entità, token di `AiCall`/`ChatMessage`, …), metodi di DTO, 9 finder di repository, 13 metodi di servizio e overload senza chiamanti | ~250 |
| Java, record e campi | componenti di record mai letti (`ActivityDetail` ne ha 6 che la query seleziona per niente), 3 costanti, 2 campi iniettati e mai letti, 8 logger dichiarati e mai usati | ~120 |
| CSS | `.event-list`/`.event-row` (~90 righe, tenute vive da `ARaceComesOffTheCalendarTest`), `.flag`, `.exercise-move`, `.checkin-card-head`, `.checkin-feedback`, i sei `@font-face` di Manrope e Barlow Condensed (più ~100 KB di font), `--lift` | ~170 |
| JS e icone | un ramo su `.plan-set-empty` che nessuno produce, `icon('water')` | 6 |
| File | S-011 | 4 file |
| Trovati nel lotto dei commenti | `WorkoutSessionService.history` e `PAGE_SIZE`, `AthleteResultService.history` e `A_PAGE` (senza chiamanti); `HealthRateLimiter.forget` (ridondante dalla V91, la cascata fa lo stesso); `WeekProgressRepository.addTickedByHand` (la spunta a mano non esiste più: aggiunge di rado un giorno che `activities` non abbia già) | ~40 |
| Solo nei test | `CoachTools.updateAthleteNote`/`closeAthleteNote` e la catena che li serve (non esposti al modello), una dozzina di overload di comodo | ~150, togliendo le prove |

**Da decidere prima di potare**, perché non sono codice morto ma funzioni spente o promesse:
S-058 (i banner), S-059 (gli infortuni), la tabella `macro_cycle_feedback` che si scrive e non si
legge (V83 promette che il coach la legge; *25/09: la legge, `CoachLongView.getPreparationBlock`*), le colonne scritte e mai lette
(`macro_cycles.target_time_seconds`, `planned_sessions.skip_reason`, i token in `chat_messages`,
doppioni di `ai_calls`, `users.intake_updated_at`), i campi `observedAt` delle API salute che il
client non legge.

**Documentazione che nomina cose inesistenti**: `CLAUDE.md` cita `NightlyJobs.purgeAiLedger` (si
chiama `purgeOldAiCalls`), `scratchpad/icons/trace.py` (è `tools/trace_icon.py`) e
`scratchpad/maschera/genera.py` (non esiste; c'è `docs/prodotto/maschere/rendi.mjs`);
`docs/archivio/2026-09-13-sincronizzazione-automatica.md:274-286` descrive al presente un'interfaccia che non esiste.

## Codice morto (giro 2)

**Come è stato cercato, e perché è diverso dal giro 1.** Il giro 1 dava per vivo un metodo senza
chiamanti Java che avesse un **omonimo** in un template (`${x.id}`, `.isEmpty()`,
`.messageSuffix()`): le tre ricerche testuali lo trovavano, e basta. Il subagente del giro 2 ha usato
un grafo delle chiamate sul bytecode (override, interfacce, riferimenti a metodo, lambda; radici
negli ingressi del framework) e una **risoluzione tipata dei template**: il tipo di ogni attributo
del modello ricavato dai sorgenti, e ogni `${x.y}` degli 84 template legato a quel tipo. Poi la
verifica per sottrazione, in una copia: tolti 104 metodi e rinominati 53 componenti di record, la
suite intera resta verde (2.732 prove); con le chiavi, il CSS e i due endpoint, rosse solo le due
prove che tengono in vita il codice morto. Io l'ho ricontrollato a campione (i due endpoint senza
chiamanti, `successArgs` che nessuno definisce, l'overload di `asSessions`, `plan.saveAll`); la
verifica vera è la potatura stessa, che si fa compilando pulito e con la suite intera.

| Cosa | Dove | Righe | Prove da spostare o cancellare |
|---|---|---|---|
| L'endpoint `POST /plans/{planId}/scan` (il chiamante tolto il 18/09) e `scanAvailable`, l'avviso `scanError`, il parametro `errorKey` di `answer()` | `TrainingPlanController.java:328-361`, `:130`, `:583`; `plan-builder.html:42-44` | ~40 | nessuna |
| L'endpoint `POST /plans/{planId}/exercises/{exerciseId}/move` e la catena (le frecce non ci sono più: si trascina) | `TrainingPlanController.java:486-503`, `TrainingPlanService.java:324-335`, `TrainingPlan.java:138-181`, chiave `plan.exercise.reorder` | ~75 | `ExerciseOrderTest` (due prove da cancellare, una da tagliare), una riga di `TypingSurvivesThePlusTest` |
| Morti dopo il giro 1: `WeekRearrangementService.asSessions(List)` e `Proposal.learned`/`today`; `PersonalRecord.dayLabel` | `WeekRearrangementService.java:64-68,144-155`; `PersonalRecord.java:27-37` | ~30 | nessuna |
| Costruttori e fabbriche che servono solo alle prove | `WorkoutExerciseLogView`, `WeekRearranger.Session`, `Habits.none()`, `Learned.nothing()`, `AthleteTimeFormat(ZoneId)` | ~25 | una quindicina di prove, da spostare su una fixture |
| L'avviso di successo del costruttore di schede (`successArgs` non esiste) | `plan-builder.html:45-46` | 2 | nessuna |
| Attributi di modello che la pagina non legge (e che costano query) | `DashboardController.java:504-509` (tre di Strava), `ChatController.java:332-336` (una query in più per ogni messaggio), `PlannedSessionController.java:266-269` (due letture a ogni apertura dell'agenda: **da decidere**) | ~10 | nessuna |
| 20 chiavi dei messaggi, in tutti e due i pacchetti | `plan.createWizard.step*`, `plan.saveAll`, `plan.read.*`, `records.heading`, `skipbox.what` e altre | 40 | una voce di `ConfirmDialogTest` |
| La regola CSS `.lp-legal__todo`, e i commenti delle informative che la giustificano (i segnaposto non ci sono più) | `landing.css:1372-1386`, `privacy-policy-*.html` | ~20 | metà di `PrivacyNoticeTest` (l'altra metà, «nessun segnaposto», resta); **da decidere**: era tenuta apposta |
| Getter di entità mai letti (Hibernate usa i campi) | 25 getter in `AiCall`, `ChatMessage`, `DietPlan`, `AthleteEvent`, `MacroCycle` e altre | ~75 | due, da spostare |
| Componenti di record mai letti | ~20 componenti, fra cui `ActivityDetail.calories`, `ResultView.id/eventId/sport`, `SportWeek.durationSeconds` (che la query somma per niente) | ~60 | `TheWayBackTest`, `SevenDaysTest` |
| Metodi di DTO, enum e servizio senza chiamanti | ~35 metodi (`messageSuffix` su quattro tipi, overload di `ChatService.ask`, `AthleteEventService.change` a 7 argomenti, …) | ~300 | una decina, da spostare sugli overload vivi |
| Una garanzia vera appoggiata a codice morto: `AgendaDay.eventTitles()` | `PlannedSessionService.java:1146` | 12 | `TheDatesTheyMarkedTest:277`: **spostare** l'asserzione sul testo `sr-only` che la pagina legge davvero |
| Getter di moduli che nessun `th:field` legge | `AthleteIntakeForm` (4), `MealCorrectionForm` (1) | ~20 | nessuna (priorità bassa) |
| Colonne scritte e mai lette: `diet_plans.kcal`, `protein_g`, `carbs_g`, `fat_g` (il commento di V43 che le giustifica oggi è falso) | `DietPlanStore.java:81` | migrazione | **da decidere** |
| `CycleStatus.FINISHED`, mai prodotto | `CycleStatus.java:17`, `CHECK` di V82 | 1 | nessuna |
| Due indici che nessuna query legge (`idx_ai_memory_updated`, `idx_users_account_status`) e due letture senza tetto senza chiamanti (`ChatMessageRepository.findByConversationIdAndUserIdOrderByCreatedAt`, `WeightEntryRepository.findByKeyUserIdOrderByKeyWeighedOnDesc`) — dal subagente del database, sul catalogo vero | V62, V70 | migrazione + 2 | nessuna |
| Residui: `DashboardController.SLOW_RENDER`, `RenderTrace.what`, 13 import inutilizzati, il javadoc di `FitImportService:72` che nomina una classe che non esiste, il commento di `programme.html:113-115` | | ~30 | nessuna |
| `static/img/hybrx-logo.svg` e `tools/build-logo.py` (nessuno li nomina; lo script legge i font Manrope del giro 1) | | ~70 | **da decidere**, insieme ai font |

**Ancora presenti dal giro 1**, riverificati con la compilazione e la suite: 73 elementi senza prove
e 44 tenuti vivi dalle prove (fra cui `CoachTools.updateAthleteNote/closeAthleteNote`, che S-100
propone di esporre al posto di `delete_user_note`, e l'overload `systemPrompt()` senza argomenti,
provato da due prove che vanno spostate su quello vivo); il CSS, i font, `icon('water')`,
`.plan-set-empty`, le colonne. Chiuse nel frattempo: `planned_sessions.skip_reason` ora si legge
(S-086), `DashboardController.weights` pure (S-058).

**Falsi positivi del giro 1, da non togliere**: `TelemetrySeries.metric/unit/offsets/values` e
`provider`/`timeZone` delle viste della salute li legge il JavaScript dal JSON (nessuna prova ne fissa
i nomi: da aggiungere, perché rinominarli lascia la suite verde e i grafici vuoti); `RateLimiter.reset`
(per le prove, scritto nel javadoc); `OnboardingService.reopen` (per il supporto).

**Prove da rinforzare**: `UnusedMessageKeyTest` accetta come uso qualunque prefisso fra virgolette
(`'plan.'` in `readiness-hero.html` tiene vive tutte le chiavi `plan.*`): è la forma dell'assenza che
fallisce aperta, e tutte e 20 le chiavi morte erano nascoste così.

**Documentazione**: i tre nomi inesistenti del giro 1 (`NightlyJobs.purgeAiLedger`,
`scratchpad/icons/trace.py`, `scratchpad/maschera/genera.py`) la divisione del `CLAUDE.md` del 24/09
li ha copiati in `src/main/resources/db/CLAUDE.md` e nella skill `controllo-ui` invece di correggerli.

---

## Codice morto (giro 10)

Le voci sono S-259…S-268 nel registro; i lotti proposti, tutti sottrattivi, uno per commit, `mvn -o clean test` dopo
ciascuno:

| Lotto | Cosa | Righe tolte (misurate) | Prove |
|---|---|---|---|
| **A — il volume settimanale** (S-259, prima fase) | Java del grafico + `sessionVolumes`/`trainedKcal` + la query; CSS `.volume-*`/`.session-bars` | ~155 Java, ~165 CSS | cancellare `TargetLineTest`, `ASessionBarCarriesTheAthletesDayTest`, `DisciplineBarsTest.aSplitChartIsShorter`, `DashboardShapeTest.theDisciplineIconsLineUpWithTheirBars`, la voce di `FigureStyleTest` |
| A2 (seconda fase) | componenti di `WeeklyVolumePoint`/`DisciplineBar`, `VolumeBasis` | ~150 | da misurare |
| **B — il tema chiaro** (S-260, §24) | 245 righe CSS, `LIGHT`, `fromIdOrDefault`, `getPreferredTheme`, parametro `theme`, `app.js:2406-2408`, `layout.html:190`, i due rami di `app-install` | ~265 | metà-chiaro di 9 classi (14 prove) e 2 righe; **spostare** l'IT S-101 sulla tavolozza (fatto e visto fallire nella prova) |
| **C — CSS senza markup** (S-261, S-262) | 6 gruppi di regole + 13 `[hidden]` + `.flag` | ~55 (una riga aggiunta: `.day-fill`) | 3 asserzioni da togliere; `.manual-field` fra gli agganci di `TheHomeKeepsItsCheckUpDoorsTest` |
| **D — Java piccolo** (S-263, S-264, S-265) | metodi senza chiamanti, `plannedLastPage`, il ramo Haptics, due chiavi | ~45 | spostare le 2 prove dell'ora legale su `startOfToday(UUID)`; 2 stub |
| **E — colonne** (S-267) | `DROP COLUMN adoption_answered` subito; `preferred_theme` dopo B, in due rilasci | migrazione | dopo lo spostamento dell'IT di B, nessuna prova le nomina (cercato in `src/test`) |
| F — decisioni di Luca | S-266, S-139, le colonne di S-139 | | |
| G — solo prove (S-268) | ~20 membri | ~90 | una ventina di prove su fixture |

Patch delle prove di sottrazione: `scan10/morto-patch/1-java-volume-tema-piccoli.patch` (+7 −463, A+B Java+D, suite
verde), `2-css-tema-chiaro.patch` (−245, 14 rosse elencate), `3-css-senza-markup.patch` (+10 −237, 8 rosse elencate:
le 5 di A/C, `TargetLineTest` che cade con A, e le 2 di S-262).

## Codice morto (giro 11)

Le voci sono S-296…S-302 nel registro. La patch di prova dei lotti A-E (`scan11/morto.patch` nella copia dell'agente,
non nel repository: si rifà dalle voci) tocca 52 file, **+71 −1.208**: il codice perde 644 righe e ne prende 17, le
prove ne perdono 564 e ne prendono 54. Compilazione pulita verde; suite veloce intera da pulito verde, rilanciata da me
sulla copia (le due rosse che l'agente aveva visto erano la soglia di `EveryPhotoTakesThePhotoLaneTest`, che segue il
lotto A, e `TheHomeTakesAFingerTest`, rossa anche su `main`: S-272). Le IT sono solo compilate. Lotti sottrattivi, uno
per commit, `mvn -o clean test` dopo ciascuno:

| Lotto | Cosa | Righe (misurate) | Prove |
|---|---|---|---|
| **0 — `main` rossa** (S-272) | due righe di `TheHomeTakesAFingerTest`, la semina di `TheHomeCountsItsQueriesIT` | −2/+2 e la semina | da fare per primo, prima di qualunque altro lotto |
| **A — note a mano e da un modulo** (S-296) | `PhotoReadingService.read` e compagni, `PhotoReading`, otto chiavi, `rememberAfterCommit`, `NoteToRemember`, `reserveFormNote`, `countBySourceFor`, `PlannedSessionService.memory`, `findByUserIdAndEventId`, `openSheet` delle note, `Theme.fromId` | ~−480/+8 nel codice | ~−590 in 27 file; tre prove si cancellano con la loro strada, una si sposta |
| **B — chat** (S-297) | `threadRefresh`, i due `conversationId` nascosti | −21/+2 | 2 |
| **C — CSS** (S-298) | `.page-top-plus`, `.has-two-signs`, `.memory-photo-*`, `.programme-plan-now` | −32/+3 | 2 (una si cancella) |
| **D — la foto dichiarata** (S-299) | `PlannedSessionView.photo(declared)`, `trainingPhoto` | −8/+4 | −23/+15 |
| **E — lo script** (S-300) | `scripts/debug-memory-note-flow.sh` e le righe dei due documenti | −100 | — |
| F — decisioni di Luca (S-301) | la colonna `chat_conversations.title`; il ramo `HX-Redirect` delle note | migrazione | |
| G — solo prove (S-302) | cinque membri | ~30 | da spostare |

Insieme ai lotti si correggono i documenti che descrivono il codice tolto (S-295): `OPERAZIONI.md:954-966`,
`src/main/resources/CLAUDE.md:428`, `docs/prodotto/CHECK-UP.md:165-179`. Già nel registro e ancora vere: i cinque
`:root:not([data-theme="light"])` sempre veri e il tema con un solo valore (S-260, S-267, DA-FARE §24),
`hybrx-logo.svg` (giro 2), `haptic-test.html` (S-266), i membri di S-268.

---

## Costi: modello e server

### Il modello

**Correzione del giro 2 (24/09).** Il caso peggiore scritto qui sotto era sbagliato: vedi S-006. Una
riga di chat non costa mai meno della sua parte fissa, ~9.200 token misurati (prompt di sistema
5.109, schemi dei 23 strumenti 4.120), e un turno arriva a sette completamenti, ognuno fino alla
finestra del modello. Con il tetto a token spento e il tetto di piattaforma a 1000 righe il peggio è
**65–140 $ al giorno** (non ~30 $ al mese); il limite di spesa dell'account del fornitore (Luca,
24/09) lo ferma prima in soldi, ma spegnendo il coach per tutti. L'uso tipico, rifatto con un giro
di strumenti per domanda e le foto della chat che viaggiano a ogni giro: ~15,4 righe e ~0,033 $ al
giorno per atleta attivo, cioè ~9 € al mese con 10 atleti, ~85 € con 100, ~855 € con 1000 e il tetto
alzato (PLAUSIBILE: è una stima d'uso, non una misura).

Stime del giro 1, dal banco sui costi (dimensioni dei prompt misurate sulle costanti, prezzi di
listino). **Il modello in produzione è `gpt-4o-mini`** (confermato dal proprietario il 23/09; il
valore di `APP_AI_CHAT_MODEL` non l'ho letto). Prezzi: 0,15 $ per milione di token in ingresso,
0,60 in uscita; una foto in alta risoluzione ~25.500 token. Con `gpt-4.1-mini` il testo costerebbe
circa 2,7 volte, con `gpt-4o` circa 17. Cambio 1 $ = 0,86 €.

| Una chiamata | $ |
|---|---|
| consiglio di un riquadro (~6k token di ingresso) | 0,0011 |
| domanda in chat (~15k per completamento) | 0,0037 |
| lettura di un self-report | 0,0002 |
| pasto da una foto | 0,0043 |
| scheda alimentare di 6 foto | 0,027 |
| programma di 10 foto | 0,040 |

| Atleti attivi | Uso tipico (~15,5 righe al giorno ciascuno) | Tetti pieni (46 righe) |
|---|---|---|
| 10 | ~6 €/mese, 155 righe al giorno | ~76 €/mese |
| 100 | ~60 €/mese, 1.550 righe: a ridosso del tetto di 2000, oltre con S-001 | fermo al tetto: ~330 €/mese |
| 1000 | ~78 €/mese **pagati**, ma l'87% delle richieste rifiutato dal tetto (S-007) | ~600 €/mese alzando il tetto |

**Caso peggiore.** Con i tetti come sono e senza S-050: 13–80 $ al giorno. Una persona sola arriva
a ~1 $ al giorno con S-051. **Con S-050 non c'è un tetto nostro**: vedi S-006. Le analisi notturne
sono una chiamata per atleta, in fila, e a 1000 atleti occupano metà del tetto di piattaforma.

### Il server (Railway)

Listino Railway letto oggi (docs.railway.com/pricing/plans): RAM 10 $ per GB al mese, CPU 20 $ per
vCPU al mese, volume 0,15 $ per GB al mese, traffico in uscita 0,05 $ per GB; le build non si pagano.
Sopra c'è l'abbonamento: **Hobby 5 $ al mese con 5 $ di consumo inclusi**, **Pro 20 $ con 20 $
inclusi**; si paga il maggiore fra abbonamento e consumo. **Il progetto è su Hobby** (confermato
dal proprietario il 23/09).

**Oggi, misurato (7 giorni, campioni orari).**

| Servizio | Misura | Al mese |
|---|---|---|
| App `Hybrx` — RAM | media 1,07 GB, minima 0,41, massima 3,7. La media è gonfiata dai ~30 deploy al giorno, durante i quali girano due container; a regime è ~0,5 GB | 5–11 $ |
| App — CPU | media 0,014 vCPU | 0,3 $ |
| `Postgres + Timescale` — RAM e CPU | 0,08 GB, 0,001 vCPU | 0,9 $ |
| Volume Postgres | 0,13 GB usati su 0,5 | < 0,1 $ |
| Traffico in uscita | ~0,2 GB a settimana | < 0,1 $ |
| `hybrx-loadtest-runner` | tolto il 23/09 (S-009) | 0 $ |
| **Totale consumo** | | **~6–12 $** |

Quindi oggi la bolletta del server, su Hobby, è **~6–12 $ al mese (5–10 €)**: i primi 5 $ sono
l'abbonamento, il resto è consumo oltre l'incluso.

**L'heap da 512 MB era temporaneo — dal 23/09 è 1536 MB, con il limite del container a 3 GB e
5 vCPU (DECISIONS, `OPERAZIONI.md`) — e il limite del container non si paga.** Con 3 GB e 5 vCPU il
caso peggiore è 30 $ + 100 $ = 130 $ al mese per replica. Il proprietario (23/09):
l'heap a 512 MB è una scelta provvisoria, e su Railway il servizio ha 8 GB e 8 vCPU. Letto oggi da
Railway il limite del servizio `Hybrx` è **2 GB e 6 vCPU** (`MEMORY_LIMIT_GB`, `CPU_LIMIT`, 24 ore):
o gli 8/8 sono ancora da impostare, o sono un'altra impostazione. In tutti e due i casi vale la
stessa regola: **Railway fattura la memoria e la CPU usate, non il limite.** Il limite è il tetto
della bolletta nel caso peggiore — 8 GB e 8 vCPU tenuti pieni tutto il mese sono 80 $ + 160 $ =
**240 $ al mese per replica**, 2 GB e 6 vCPU sono 140 $ — non una spesa fissa.

Quello che decide la bolletta vera è **quanta memoria la JVM si prende e quanta ne restituisce**, e
la lezione è già scritta nel `Dockerfile`: con l'heap in percentuale del container (55% di 8 GB) la
JVM teneva 4,4 GB, e con un solo atleta attivo 3,96 $ su 4,14 erano memoria. Da qui tre regole, se
l'heap sale:

- **Un `-Xmx` esplicito**, non una percentuale: il limite del container si cambia altrove, e con la
  percentuale cambia anche la bolletta senza che nessuno tocchi una riga.
- **Tenere `G1PeriodicGCInterval` e i rapporti 10/25**, che sono quello che fa restituire l'heap al
  sistema quando l'applicazione è ferma. Con quelli, alzare `-Xmx` costa nei picchi e quasi niente a
  riposo: a vuoto la JVM sta intorno a 0,45–0,5 GB qualunque sia il tetto.
- **Il container almeno 0,5–0,8 GB sopra `-Xmx`**: metaspace, thread e buffer nativi stanno fuori
  dall'heap. Con il limite a 2 GB di oggi, l'heap non può andare oltre ~1,2–1,5 GB.

E una cosa che costa zero: un **limite di spesa e un avviso** nella fatturazione di Railway, così che
un difetto (S-050, un ciclo) non arrivi a quei 240 $ senza che nessuno lo veda. La voce
che conta è la memoria della JVM, che è quasi tutta fissa: `-Xmx512m` più metaspace e thread fanno
~0,5 GB anche a vuoto. La CPU e il traffico sono quasi zero.

**Proiezione.** PLAUSIBILE: CPU, traffico e disco crescono con gli atleti, e il punto di partenza è
«una manciata» di atleti attivi, quindi il coefficiente per atleta è grezzo. Assunzioni: CPU e
traffico proporzionali alle richieste; disco a ~0,75 MB per atleta a settimana (S-008), contato dopo
un anno; heap alzato (1–2 GB) come previsto, con la GC che lo restituisce a riposo, quindi la memoria
media è quella usata e non il tetto. I backup del volume non sono contati.

| Atleti attivi | App (RAM + CPU) | Postgres (RAM + CPU) | Volume dopo 12 mesi | Traffico | **Consumo** | **Bolletta Hobby** | **Bolletta Pro** |
|---|---|---|---|---|---|---|---|
| oggi | ~0,5–1 GB + 0,014 vCPU → 5–11 $ | ~1 $ | 0,13 GB → < 0,1 $ | < 1 GB → < 0,1 $ | **~6–12 $** | 6–12 $ (5–10 €) | 20 $ (17 €) |
| 10 | 0,6 GB + 0,03 vCPU → ~7 $ | ~1 $ | 0,4 GB → 0,1 $ | 2 GB → 0,1 $ | **~8 $** | ~8 $ (7 €) | 20 $ (17 €) |
| 100 | 0,7–1 GB + 0,1–0,3 vCPU → 9–16 $ | 0,2 GB → ~2 $ | 4 GB → 0,6 $ | 16 GB → 0,8 $ | **~12–20 $** | 12–20 $ (10–17 €), finché il volume sta sotto i 5 GB | 20 $ (17 €) |
| 1000 | 1,5–3 GB + 0,5–3 vCPU → 25–90 $ | 0,5–1 GB + 0,1–0,3 vCPU → 7–16 $ | 40 GB → 6 $ | 160 GB → 8 $ | **~46–120 $** | non ci sta (volume oltre 5 GB) | 46–120 $ (40–105 €) |

**Hobby o Pro.** Pro costa 20 $ al mese e ne include 20 di consumo, quindi **fino a circa 100 atleti
la bolletta Pro è ferma a 20 $** (17 €), mentre Hobby costa 5–20 $ a seconda del consumo: la
differenza è al massimo 15 $ al mese, e si annulla verso i 100 atleti. Oltre, i due piani costano
uguale perché paga il consumo. Quello che Pro dà in più, e che conta qui: il volume fino a 1 TB
(Hobby si ferma a 5 GB), più repliche (42 contro 6), le immagini tenute 120 ore invece di 72 per
tornare indietro a un deploy, collaboratori nel progetto, e i dati del volume tenuti 90 giorni
invece di 60 dopo una disdetta. Il passaggio a Pro diventa **obbligatorio** quando il database
supera i 5 GB (S-008), e conviene **prima** del lancio vero se serve un secondo collaboratore o una
seconda replica.

Due soglie che non sono costi, ma decidono il piano:
- **Hobby tiene al massimo 5 GB di volume, e oggi il volume è da 0,5 GB.** Il primo passo, dentro
  Hobby, è allargarlo (S-008); poi, con la crescita di S-008, 100 atleti arrivano ai 5 GB in circa
  15 mesi e 1000 in circa 6 settimane: da lì serve Pro, o il database smette di scrivere.
- **A 1000 atleti un'istanza con 512 MB di heap non bastava** (S-048 la mandava fuori memoria con
  sei foto). Dal 23/09 l'heap è 1536 MB, dentro la forchetta 1–2 GB che la riga 1000 conta, e il
  limite del container è 3 GB dal 23/09 (con 2 GB non ci stava). Una seconda replica raddoppia la
  voce App, e richiede prima M-7 dell'audit di settembre (tetti in memoria di un'istanza sola).

### Il totale: modello più server

| Atleti attivi | Modello (uso tipico) | Server Hobby | Server Pro | **Totale con Hobby** | **Totale con Pro** | Per atleta (Pro) |
|---|---|---|---|---|---|---|
| 10 | ~6 € | ~7 € | 17 € | **~13 €** | **~23 €** | ~2,3 € |
| 100 | ~60 € | 10–17 € | 17 € | **~70–77 €** | **~77 €** | ~0,8 € |
| 1000, tetto di piattaforma com'è | ~78 € (87% delle richieste rifiutate, S-007) | — | 40–105 € | — | **~120–185 €** | — (il servizio non funziona) |
| 1000, tetto alzato | ~600 € | — | 40–105 € | — | **~640–705 €** | ~0,65–0,7 € |

Il server è **metà o più della bolletta con 10 atleti (tre quarti con Pro), un sesto-un quinto con
100, un decimo con 1000**: la parte
fissa (la JVM accesa, l'abbonamento) pesa finché gli atleti sono pochi, poi comanda il modello.
Fuori da questi conti, perché non sono server: l'account sviluppatore Apple (99 $ l'anno) e Google
Play (25 $ una volta) per l'app mobile, e il dominio.

### Giro 10: costi del modello in euro al mese (gpt-4o-mini: 0,15 $/M in ingresso, 0,075 in cache, 0,60 in uscita; 1 $ = 0,86 €)

Uso tipico per atleta attivo al giorno (PLAUSIBILE: stima d'uso): 3,5 riquadri + 1 bottone + 0,7 voti (con controllo),
4 domande in chat da 2 completamenti di ~16k (con controllo e lettura delle note), 3 pasti scritti + 1 in foto, 2 chiamate
notturne, 0,5 commenti della palestra, una riscrittura ogni dieci risposte. ≈ **230.000 token e 0,030-0,038 $ al giorno**
(con o senza la cache del fornitore sulle parti fisse), di cui il secondo controllo ~5%.

| Atleti attivi | Modello al mese | Righe al giorno (tetto 1000 / 2000) | Token al giorno (fusibile 10 M) |
|---|---|---|---|
| 10 | **~8-10 €** | ~200 | ~2,3 M |
| 100 | **~77-99 €** | ~2.000: **oltre 1000**, al limite di 2000 | ~23 M: **oltre il fusibile** |
| 1.000 | **~770-990 €** solo alzando tetto e fusibile | ~20.000 | ~230 M |
| abuso, un'atleta | ~1,8-2,2 $ a finestra se il fusibile non c'è (≈ 50-60 € al mese) | 25+5+16+30+12 righe | 7-8 M (voce nuova MEDIO) |
| abuso, piattaforma | fermato dal fusibile: ~1,5-6 $ al giorno; senza fusibile S-006 (65-140 $ al giorno) | | |

**Confronto con il registro** («Costi: modello e server», giro 2: ~0,033 $ e ~15,5 righe al giorno per atleta, ~9 €/~85 €/~855 €
al mese): **i soldi tornano** (le superfici nuove sono compensate dal commento al pasto tolto il 02/10 e dalla cache), **la
capacità no**: con le impostazioni della beta (1000 righe, 10 M token) il coach si spegne per tutti **intorno ai 40-50 atleti
attivi**, non ai 130 di S-007; il primo a scattare è il fusibile a token.

### Giro 11: costi del modello in euro al mese (gpt-4o-mini: 0,15 $/M in ingresso, 0,075 in cache, 0,60 in uscita; 1 $ = 0,86 €)

Misurati con un fornitore finto che conta con il tokenizzatore di gpt-4o-mini (`o200k_base`), su un profilo vuoto e su
un'atleta con un anno di dati con testi di lunghezza realistica; il profilo d'uso è quello del giro 10.

| Superficie (token in ingresso) | Giro 10 | Oggi, profilo vuoto | Oggi, un anno di dati |
|---|---|---|---|
| Domanda in chat, senza storia | 11.850 (sistema 6.329, strumenti 4.845) | 11.917 (sistema 6.577, strumenti 4.531) | 19.495 (dati dell'atleta 8.243) |
| Domanda in chat con dieci scambi (S-275) | — | 18.322 | **25.902**; 40.878 con scambi lunghi |
| Turno con una ricerca nelle note | — | 36.713 | ~51.800 |
| Turno peggiore, sei strumenti pesanti a giro (S-251) | — | — | finto 692.002; con la finestra vera ~332k |
| Riquadro della home (ognuno) | ~7,5k | 6.389-7.543 | **14.926-16.114** |
| Coach della palestra, un esercizio | — | — | 6.125 |
| Proposta della settimana | — | — | 12.203 (uscita ≤ 900) |
| Scheda scritta | — | — | 9.869 (uscita ≤ 4.200) |
| Stima di un pasto scritto | — | 1.615 (uscita ≤ 400) | 1.615 |
| Secondo controllo | 1.124 | ~1.100 + la risposta | ~1.100 + la risposta |

Nel blocco dei dati dell'atleta in chat (un anno): note 3.365, date segnate 1.071, sei mesi 1.113, abitudini 951, orari 412.
I risultati degli strumenti più pesanti: `getGymPlans` 5.737, `getCheckInHistory(90)` 4.614, `getPlannedTraining` 1.114.

**Una giornata tipica per atleta attivo**: ~345.000 token in ingresso e ~6.000 in uscita, **0,042-0,055 $ al giorno**
(con o senza la cache sulle parti fisse). Il giro 10 diceva 230.000 token e 0,030-0,038 $: **+50% di token, +40-45% di
soldi**. Non è tutto codice nuovo: il giro 10 contava ~16k per completamento di chat (fra il profilo vuoto e un anno
di dati), oggi la misura è su un anno di dati (25,9k), e di questi ~6,4k sono la storia di S-275. La chat è il 63%,
i riquadri il 22%, una foto di un pasto l'8%.

| Atleti attivi | Modello al mese | Righe al giorno (tetto 1000 / 2000) | Token al giorno (fusibile 10 M) |
|---|---|---|---|
| 10 | **~11-14 €** (giro 10: 8-10) | ~200 | ~3,5 M |
| 100 | **~108-143 €** (giro 10: 77-99) | ~2.000: oltre 1000 | ~35 M: **il fusibile scatta intorno ai 28-29 atleti** (giro 10: 40-50) |
| 1.000 | **~1.080-1.430 €**, solo alzando tetto e fusibile | ~20.000 | ~350 M |
| abuso, un'atleta | ~1,4 $ al giorno, **~36 € al mese** (S-251) | 25+5+16+30+12 righe | ~9,3 M: il 93% del fusibile |
| abuso, piattaforma | con il fusibile ≤ ~1,5 $ al giorno; senza, fino a ~50 $ al giorno (1000 righe × ~332k) | | |

PLAUSIBILE: è una stima d'uso, non una misura del traffico vero; il comportamento del modello vero (quanto spesso
cerca prima di dire «non ho il dato», quanti strumenti chiede) non l'ho visto. Due risparmi da misurare: la storia dopo
i dati dell'atleta (S-275, ~5-8k token a metà prezzo per completamento) e i cinque riquadri chiesti a un secondo l'uno
dall'altro invece che tutti insieme (condividono 11,8-14,8k token di prefisso, oggi nessuno va in cache).

## Cosa non ho potuto verificare (giro 1)

- **Il database di produzione dall'interno**: righe per tabella, indici non usati, piani di
  esecuzione, account presenti. Si potrebbe fare solo con la password (tramite il proxy pubblico o
  `railway connect`), e la regola del giro è di non leggere valori segreti. Da fare con l'operatore
  presente, se serve.
- **Il valore di `APP_AI_CHAT_MODEL`**, da cui dipendono tutte le cifre in € delle chiamate al
  modello. Il proprietario dice `gpt-4o-mini` (23/09), e le stime usano quello; il valore della
  variabile non l'ho letto. Anche il piano Railway (Hobby) è dichiarato, non letto.
- **Il valore di `DB_URL`**: se punta al proxy pubblico invece che alla rete privata, S-003 non si
  chiude togliendo il proxy.
- **Backup del database**: Railway non espone in sola lettura la politica dei backup del volume.
- **Le prove d'integrazione**: qui non c'è Docker, quindi le IT le ho viste solo nei log della CI.
- **~40 risposte 5xx su percorsi con un id** (`/sessions/{id}/…`, `/activities/{id}` e simili): le
  metriche HTTP non raggruppano per modello di percorso, e i log di Railway si leggono un deploy
  alla volta (una cinquantina al giorno). Lo strumento di Railway che li avrebbe aggregati ha
  risposto «limite d'uso raggiunto».
- **Il proxy di Railway**: se normalizza i percorsi `%XX` (S-012), se limita il corpo delle
  richieste, come tratta `X-Forwarded-For`, `X-Forwarded-Prefix` e `X-Forwarded-Host` (S-025). Si
  vede solo mandando quelle richieste all'app vera, e non l'ho fatto: sarebbe un attacco alla
  produzione. Da fare con un ambiente di prova su Railway, o con l'operatore d'accordo.
- **Se S-048 è già successo in produzione**: un `OutOfMemoryError` si vede nei log del deploy in cui è
  avvenuto, e i deploy sono una cinquantina al giorno. La memoria massima della settimana (1,09 GB
  del contenitore) non basta a dirlo. Il tier del fornitore del modello (token al minuto) e il
  budget mensile dell'account, che decidono il vero tetto di S-050.
- **Il tempo reale fra `SIGTERM` e `SIGKILL`** e le altre impostazioni di deploy che non compaiono
  nella configurazione letta (S-004).
- **La regione e la cifratura a riposo** promesse dall'informativa, il contratto con il fornitore
  del modello (conservazione dei dati), se il repository è privato (gli APK di debug sono allegati
  alle release, S-030) e se `main` ha una protezione di ramo.

## Cosa non ho potuto verificare (giro 2)

- **Railway oggi**: log, configurazione e metriche (gli strumenti rispondono con un errore di
  formato, l'agente di Railway ha il limite d'uso raggiunto). Quindi la riga *«More than one
  TaskExecutor»* nel log di produzione (S-096), lo stato vero di «Wait for CI» (S-002: vale la parola
  di Luca), eventuali `OutOfMemoryError` nei deploy.
- **Il proxy di Railway**: se lascia passare corpi da 2 MB (S-087), se sovrascrive
  `X-Forwarded-Host` (S-111), se accoda l'IP in fondo a `X-Forwarded-For` (S-025), come monta
  `/dev/shm` (S-117). Si vede solo mandando richieste all'app vera, e non l'ho fatto.
- **PostgreSQL vero**: i byte per riga della telemetria (S-088), la corsa sulla riga `users` (S-101),
  le query di S-040, S-043 e S-045, che hanno solo IT; le IT non girano finché la CI è ferma (S-002).
- **Il modello vero**: quanto spesso scrive una dieta in tabella (S-090), ripete il farmaco di una
  nota (S-104), conferma nello stesso turno (S-099), riempie i giri di strumenti (S-006), scrive
  righe lunghissime (S-108). Nessuna chiamata al fornitore.
- **Un telefono**: fotocamera e dettatura su iOS (S-095), i backup iOS (S-124), i WebView vecchi
  (S-123), la chiave di debug del runner (S-030), le foto con EXIF (S-102).
- **Le advisory Maven del 2026**: OSV risponde 403 dalla rete di questa sessione; le dipendenze npm
  sono state controllate davvero (0 avvisi).
- **I dati di produzione**: se la dieta del 23/09 alle 23:39 è ancora in `chat_messages` (e torna al
  modello con la cronologia), se ci sono letture della home che nominano farmaci (S-106).
- **Le impostazioni di GitHub** (protezione del ramo, permessi di default dei workflow) e la storia
  git prima del 13/09: il clone è parziale; l'audit del 22/09 aveva scansionato tutti gli 869 commit.
- **Il limite di spesa** dell'account del fornitore e di Railway: dichiarato da Luca, non letto.

## Cosa non ho potuto verificare (giro 4)

- Se l'edge di Railway limita le richieste anonime o accetta IPv6: da lì dipende quanto S-192 e S-193
  siano raggiungibili in pratica. La correzione non ne dipende.
- Il costo di S-196 a runtime: la forma è letta, il numero di istruzioni no (serve una IT con mille
  allenamenti).
- `mobile/`, `docs/archivio/` e i progetti nativi generati, per il codice morto.

## Cosa non ho potuto verificare (giro 6)

- Il rifiuto con 403 di un modulo oltre i 256 KB sul server vero (la IT del connettore sì).
- Una storia Strava oltre i 65.535 allenamenti sul banco: il limite è quello del driver, la prova
  guarda le fette.

## Cosa non ho potuto verificare (giro 10)

- **Il sito vero da fuori**: il proxy della sessione rifiuta `www.hybrx.it`, quindi intestazioni, TLS/HSTS e cookie di
  produzione non letti dal vivo; S-248 misurata in locale (il divario è di CPU, atteso uguale) e non sondata in produzione.
- **I valori delle variabili su Railway** (regola del giro) e, per due aree, anche la configurazione del servizio: la
  lettura è stata negata dal classificatore dei permessi. I tetti del modello sono quelli scritti nel registro.
- **Il modello vero**: quanto riempie i giri di strumenti (S-251), quanto spesso il secondo controllo trattiene, se si lascia
  ingannare; gli `@Tool` del coach con un modello che sceglie un id altrui (la catena è letta, non eseguita).
- **Strava**: il flusso OAuth e la parte aperta di S-013, perché non è configurato sul banco (e in produzione è inattivo,
  S-240); la connessione tenuta da `connect` (S-245).
- **Mobile**: S-035/S-124 su un iPhone (niente Xcode); il ramo Haptics su un telefono (S-264); la variante di S-238 dentro la
  WebView.
- **Railway**: `X-Forwarded-For` e `Host` all'edge (restano PLAUSIBILI come in S-087, S-111, S-152); `max_connections`
  del database; il piano e il limite di spesa (dedotto Hobby); un riavvio del database fra il 27 e il 28/09 senza deploy.
- **GitHub**: il saldo dei minuti e il piano; la storia git prima del punto shallow; gli avvisi oltre OSV (la
  CVE-2026-59318 di S-093 non è in OSV).
- **Codice morto**: la seconda fase di S-259; `mobile/` nativo generato e `docs/archivio/`.

## Cosa non ho potuto verificare (giro 11)

- **Il modello vero**: quanto spesso il coach cerca nelle note prima di dire «non ho il dato», se chiede sei
  strumenti pesanti a giro (S-251), quanto la cache del fornitore prende davvero (S-275); tutto è misurato con un
  fornitore finto che conta i token, nessuna chiamata a OpenAI.
- **Le finestre in produzione**: quanto è larga davvero la finestra del 500 di S-271 e di S-281 con il database di
  Railway (in locale sotto i 30 ms); il doppio tocco dentro il wrapper mobile.
- **I dati di produzione**: quante atlete avevano più di una conversazione prima di V132, e se qualcuna ha perso una
  proposta aperta o un «annulla» (S-282); quante date segnate e quanti piani ha l'atleta che ne ha di più (S-274,
  S-276). Servirebbe una lettura del database con Luca presente.
- **Railway**: i valori delle variabili (regola del giro), quindi `APP_STORAGE_PATH` (S-287) e
  `AI_DAILY_PLATFORM_TOKEN_CAP` (S-251) sono letti solo per nome; `APP_PUBLIC_BASE_URL` (se non fosse
  `https://www.hybrx.it`, `StaleVisit` rifiuterebbe i moduli scaduti nostri dai browser senza `Sec-Fetch-Site`); se
  l'edge sovrascrive `X-Forwarded-Proto`; il piano e il limite di spesa.
- **GitHub**: gli avvisi Maven fuori da OSV (l'API degli avvisi è spenta, S-249); il saldo dei minuti di Actions.
- **La build Docker intera**: lo stadio Maven dentro il contenitore non ha la rete del proxy; lo stadio di esecuzione
  è stato ricostruito dallo stesso jar, con la stessa immagine base per digest.
- **Mobile**: niente Xcode né SDK Android; i progetti nativi generati e letti, non compilati.
- **Le notti con mille atlete**: stimate (29 istruzioni e 164 ms per atleta, ~3 minuti), non eseguite.
