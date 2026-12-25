# Studio dei concorrenti e delle loro recensioni

Fatto il 25/12/2026, chiesto da Luca: *«Fai te lo studio dei concorrenti e delle recensioni ora»*, dopo un carosello che
consigliava di leggere le recensioni a una stella dei vincenti prima di costruire.

È una **fotografia di dicembre 2026**, non un registro vivo. Le cose da fare che ne escono vanno in `DA-FARE.md` solo quando
Luca le decide.

## Come è fatto, e quanto fidarsi

- **Fonti**: recensioni pubbliche (Trustpilot, App Store, Google Play), analisi di recensioni (Glotier, che ne legge 250-500
  per app), i forum degli utenti (la comunità Whoop) e articoli di settore. Le fonti sono in fondo.
- **Cautele**:
  - una recensione negativa la scrive chi è arrabbiato, quindi conta il **tema che torna** su più app e fonti, non il singolo caso;
  - diversi confronti sono scritti da app concorrenti, e lo segno dove pesa;
  - non ho letto le recensioni una per una: ho letto le sintesi e le analisi.
- **Le app guardate**, scelte perché fanno un pezzo di quello che fa Myono:

| App | Cosa fa | Perché la guardiamo |
|---|---|---|
| Runna | piani di corsa con un coach automatico | i piani di corsa e le gare |
| Whoop | anello/fascia, recupero, coach AI | la condizione e il coach AI |
| Bevel | app di salute «tutto in uno» con coach AI | il concorrente più vicino per idea |
| Fitbod | schede di palestra generate | le schede di palestra |
| Hevy | diario della palestra, social | la palestra e il lato social |
| Strava | registro degli allenamenti, social, classifiche | il social e le classifiche che vogliamo fare |
| Garmin Connect+ | l'abbonamento con l'AI di Garmin | l'AI a pagamento sopra i dati dell'orologio |
| MyFitnessPal | calorie e pasti, con la foto | l'alimentazione |
| Roxfit | app di Hyrox | Hyrox |
| HYBRD, HYBR, Pelaris e simili | piani ibridi corsa e palestra | i concorrenti nuovi sul nostro punto forte |

## Le cinque lamentele che tornano

### 1. L'abbonamento: disdetta difficile, rinnovi a sorpresa, il «gratis» che non lo è

È la prima lamentela quasi ovunque:
- **Strava**: «problemi di abbonamento» nel 25% delle recensioni negative (Glotier, 108 su 246), rinnovi automatici,
  disdetta che non riesce, funzioni gratuite spostate a pagamento.
- **Fitbod**: «prova gratuita ingannevole» nel 25% delle negative (188 su 500).
- **Runna**: disdette impossibili, carta addebitata dopo la prova.
- **Whoop**: «difficilissimo disdire», 350 dollari l'anno.
- **Bevel**: chi riprende l'abbonamento lo paga di più, e c'è la pubblicità «gratis» seguita dal paywall.
- **MyFitnessPal**: le foto dei pasti spostate a pagamento a maggio 2026, con una class action per il «gratis» ingannevole.
- **Garmin**: l'abbonamento sopra orologi da mille euro, e la paura che altre funzioni passino a pagamento.

**Cosa ci dice.** La fiducia si perde sul pagamento, non sull'allenamento. Se Myono fa un prezzo chiaro, disdetta in un tocco,
niente funzioni tolte al Gratuito dopo e un promemoria prima del rinnovo, ha un vantaggio vero da dire. Oggi i pagamenti di
Myono sono ancora segnaposto.

### 2. Il supporto: nessuno risponde, o risponde un bot

- Runna: il supporto non risponde, l'abbonamento non viene riconosciuto.
- Whoop: risponde solo l'AI, anche per i problemi di soldi.
- Strava: puoi solo aprire un ticket e aspettare.
- Bevel: email senza risposta.
- **Il contrario si fa notare**: su Roxfit un recensore scrive che il suo caso l'ha preso in mano il fondatore.

**Cosa ci dice.** Una persona che risponde, almeno sui soldi e sui dati, è un motivo per restare. Myono ha «Assistenza» nel
piè di pagina: va detto chi risponde e in quanto tempo.

### 3. Il coach AI che inventa, contraddice i dati o dice l'ovvio

- **Whoop** (articoli e forum, novembre 2026):
  - il coach dimentica allenamenti, inventa dettagli (ha ammesso di essersi inventato il dislivello di una camminata) e dà
    consigli che contraddicono i dati registrati;
  - suppone una malattia che non c'è;
  - analizza gli allenamenti senza che glielo si chieda, e gli utenti vogliono «il controllo completo».
- **Garmin Connect+**: i riassunti AI «dicono l'ovvio» («hai fatto 7.000 passi») e a volte si contraddicono («ben riposato»
  dopo una notte pessima).
- **Bevel**: il punteggio di recupero è opaco, non dice quale dato l'ha abbassato.
- **Fitbod**: schede che non seguono le regole dell'allenamento; l'app «non sa quello che so io».
- **Runna**: piani di base troppo aggressivi per chi comincia, e consigli sull'alimentazione «troppo generici».

**Cosa ci dice.** È il terreno su cui Myono è più avanti, ed è anche il rischio più grande. Le nostre regole vanno già contro
questi difetti:
- i numeri li calcola Java e il modello non ne ricava;
- il coach apre l'allenamento prima di commentarlo;
- ogni risposta passa dai controlli del server;
- il commento in testa si riscrive nei suoi momenti, non a ogni dato.

Restano due punti deboli:
- **una risposta sbagliata del coach vale per noi come per Whoop**: se il coach inventa una cosa una volta, è la recensione
  che leggeranno tutti;
- **la condizione dice il numero e la parola, non il perché** (il «?» dice a cosa serve, non quale dato l'ha abbassata). Una
  riga «oggi pesa: sonno corto, gambe di ieri» risponde alla lamentela di Bevel.

### 4. Allenamenti persi e orologi che non si collegano

- Strava: allenamenti finiti che non si salvano o spariscono.
- Runna: l'app dell'Apple Watch si chiude salvando, una sessione di forza su Garmin non si salva.
- Hevy: l'Apple Watch che non si collega.
- Roxfit: registra ogni allenamento come corsa in Salute, non va con il Galaxy Watch, il telefono scalda.
- Bevel: sincronizzazione scarsa e batteria che si scarica.

**Cosa ci dice.** È il difetto che fa disinstallare. Myono legge da Salute, da Health Connect e dai `.FIT`, unisce i doppioni
e mette le fonti in ordine. Ma abbiamo già avuto il caso Suunto (Luca Gori, dicembre): allenamenti che non arrivavano, e senza
i registri non si sapeva perché. Serve una pagina che dica cosa è arrivato, da dove e quando, e cosa no («l'ultimo
allenamento dal telefono è di ieri alle 18»). Così l'atleta sa cosa controllare senza scriverci.

### 5. Piani rigidi

- Runna:
  - cambiare la data della gara è difficile;
  - mettere in pausa il piano per una malattia o un infortunio non si può;
  - non si possono creare ripetute proprie;
  - un aggiornamento cambia la seduta scelta.
- Fitbod: si finisce a scrivere ogni esercizio a mano.

**Cosa ci dice.** Myono qui è forte:
- «Riorganizza la settimana»;
- i dolori e gli infortuni che alleggeriscono le sedute e le rimettono quando passano;
- le sedute spostate a mano che restano dove le metti;
- il piano che si mette in pausa e riprende dalla chat;
- le schede che si scrivono e si modificano.

Da verificare che si trovi **senza la chat**: chi non scrive al coach deve poter mettere in pausa il piano o spostare la gara
da un comando visibile.

## Il nostro punto forte, e chi ci arriva

**Corsa, palestra e Hyrox in un piano solo, con il carico che si incastra**, più l'alimentazione e il check-up nella stessa
app. Le lamentele lo confermano:
- **Roxfit** vale poco se non prepari una gara Hyrox, e non gestisce il carico fra corsa e forza (lo dicono anche i suoi
  concorrenti, quindi con cautela);
- **Hevy** obbliga a una seconda app per i pasti;
- **Runna** fa la corsa e poco altro.

**Ma nel 2026 sono nate app che promettono proprio questo**: HYBRD (piani che si adattano alla fatica e mandano gli
allenamenti all'orologio), HYBR (un check-up del mattino e niente gambe pesanti dopo una corsa dura), Pelaris (meno volume di
forza dopo una settimana di corsa dura), Hypla, Athleo, Capacity. Le pagine sono loro, quindi sono promesse, non prove.
Il vantaggio di Myono non sta nell'idea, che ormai hanno in tanti: sta in come la fa (le regole di Davide, i dolori,
l'italiano, l'alimentazione) e in come lo dice.

**Una cosa che loro hanno e noi non faremo**: HYBRD manda l'allenamento direttamente all'orologio Garmin. Per noi non si fa:
Garmin non dà accesso (la regola del 30/11).

## Cosa farei, in ordine

1. **Pagamenti veri con una promessa scritta**:
   - prezzo chiaro e disdetta in un tocco dall'app;
   - promemoria tre giorni prima del rinnovo;
   - niente funzioni tolte al Gratuito dopo l'iscrizione.

   È la lamentela numero uno di tutti, e per noi una frase da mettere in pagina.
2. **«Perché oggi la condizione è così»**: sotto l'anello le due o tre cose che hanno pesato di più, calcolate da Java.
3. **Lo stato della sincronizzazione**: una riga o una pagina che dica l'ultimo allenamento arrivato e da quale fonte, e
   cosa fare se manca.
4. **Assistenza con una persona**: chi risponde e in quanto tempo, scritto dove si chiede aiuto.
5. **Pausa del piano e cambio della gara da un comando visibile**, non solo dalla chat (da verificare cosa c'è già).
6. **Le classifiche e i resoconti (§127 e §132)**: sono le leve sociali e di costanza che Strava e Bevel usano. I pericoli da
   evitare sono quelli di Strava: trucchi nelle classifiche e funzioni spostate a pagamento.

## Le risposte del 25/12

Davide, sui sei punti qui sopra:

| Punto | Risposta | Cosa vuol dire |
|---|---|---|
| 1. Pagamenti | *«pagamenti dopo la beta solo se metriche sono positive»* | non durante la beta; dopo, solo con numeri buoni (DA-FARE §97) |
| 2. Il perché della condizione | *«c'è già toccando numero condizione»* | c'è: toccando il numero della condizione si vede. La lamentela 3 qui sopra lo dava per mancante: era un errore dello studio |
| 3. Lo stato della sincronizzazione | *«anche»* | c'è anche questo (la riga «Salute collegata» e «refresha le app» quando i dati non sono arrivati) |
| 4. Assistenza | *«rispondiamo io o Luca»* | risponde una persona, Davide o Luca |
| 5. Pausa e gara da un comando | *«c'è in parte va migliorato»* | in lista: DA-FARE §133 |
| 6. Classifiche e resoconti | *«in programma»* | DA-FARE §127 e §132 |

## Fonti

- Runna: [Trustpilot](https://www.trustpilot.com/review/runna.com), [Trustpilot AU](https://au.trustpilot.com/review/runna.com?page=2), [Google Play](https://play.google.com/store/apps/details?id=com.runbuddy.prod&hl=en_GB), [snaptroid](https://snaptroid.co.uk/runna-app-review/), [justuseapp](https://justuseapp.com/en/app/1594204443/runna-running-training-plans/reviews)
- Whoop: [Gadgets & Wearables, 22/11/2026](https://gadgetsandwearables.com/2026/11/22/whoop-ai-coach-getting-worse/), [comunità Whoop, coach peggiorato](https://www.community.whoop.com/t/whoop-coach-ai-is-getting-worse/16360), [comunità Whoop, AI invadente](https://www.community.whoop.com/t/some-feedback-after-9-months-increased-ai-intrusion/13756), [Gear Patrol](https://www.gearpatrol.com/fitness/whoop-ai-reddit-user-feedback-pros-cons/), [Trustpilot](https://www.trustpilot.com/review/whoop.com?page=5)
- Bevel: [Trustpilot](https://www.trustpilot.com/review/bevel.health), [App Store](https://apps.apple.com/us/app/bevel-ai-health-coach/id6456176249?see-all=reviews), [Health App Insider](https://www.healthappinsider.com/en/reviews/bevel-review), [unstar](https://unstar.app/app/6456176249/is-it-legit?country=en-US&platform=ios)
- Fitbod: [Glotier, 500 recensioni](https://glotier.com/apps/fitbod-workout-gym-planner), [Trustpilot](https://ie.trustpilot.com/review/www.fitbod.me), [PissedConsumer](https://fitbod.pissedconsumer.com/review.html), [TechRadar](https://www.techradar.com/health-fitness/fitbod-app-review)
- Hevy: [App Store](https://apps.apple.com/us/app/hevy-workout-tracker-gym-log/id1458862350?see-all=reviews&platform=watch), [Dr. Muscle](https://dr-muscle.com/hevy-workout-app-review/), [GhostFit](https://ghostfit.ai/blog/app-comparisons/hevy-app-review-2026-honest-pros-cons-what-reddit-says), [Software Advice](https://www.softwareadvice.com/personal-trainer/hevy-coach-profile/reviews/)
- Strava: [Glotier, 246 recensioni](https://glotier.com/apps/strava-run-bike-walk), [Trustpilot](https://www.trustpilot.com/review/strava.com), [PissedConsumer](https://strava.pissedconsumer.com/review.html), [unstar, allenamenti persi](https://unstar.app/blog/strava-not-recording-activity-not-saved-gps-reviews-2026), [Wikipedia](https://en.wikipedia.org/wiki/Strava)
- Garmin Connect+: [Android Police](https://www.androidpolice.com/garmin-jumped-ai-subscription-bandwagon-users-are-rightly-angry/), [Garmin Rumors](https://garminrumors.com/a-lot-of-garmin-connect-backlash-but-is-it-overblown/), [T3](https://www.t3.com/active/fitness-trackers/garmin-the-last-bastion-of-no-subscriptions-has-fallen), [GSMGoTech](https://www.gsmgotech.com/2026/02/garmins-connect-plus-subscription.html)
- MyFitnessPal: [Solin, 450 recensioni](https://www.solin.stream/guides/myfitnesspal-reviews), [class action](https://consumertechwire.com/news/myfitnesspal-class-action-may-2026-paywall-changes/), [RD Recommended](https://rdrecommended.com/articles/myfitnesspal-after-may-2026-paywall-clinical-reassessment/)
- Hyrox e ibridi: [Roxfit App Store](https://apps.apple.com/us/app/roxfit/id6476465403), [Roxfit Google Play](https://play.google.com/store/apps/details?id=app.roxfit.app&hl=en_IE), [Medium](https://medium.com/the-hybrid-athlete/roxfit-app-best-overall-training-app-or-just-for-hyrox-242f2cc9d9bc), [FORMD](https://tryformd.com/blog/how-to-choose-hyrox-training-app), [AthleteOS](https://myathleteos.com/blog/best-app-for-hyrox-athletes/), [HYBRD](https://insider.fitt.co/press-release/hybrd-launches-adaptive-training-plans-for-hybrid-athletes/), [HYBR](https://www.gethybr.com/), [Pelaris](https://pelaris.io/strength/hybrid-athlete/), [Hypla](https://hypla.fit/), [Athleo](https://www.athleo.app/), [Athlete Space](https://athletespace.ai/best-hybrid-training-app/)
