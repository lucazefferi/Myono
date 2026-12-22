---
name: rilascio
description: Portare un cambiamento di Myono dal codice alla produzione - suite verde da pulito, documenti nello stesso commit, commit su un ramo, pull request verso main con la revisione del codice e l'ok di Luca, deploy SUCCESS su Railway. Da usare per ogni commit che va pubblicato.
---

# Il rilascio

0. **I punti di salvataggio, mentre si lavora** (Luca, 22/12: *«D'ora in poi committa periodicamente sul branch così non
   rischiamo più di perdere ore di lavoro»*). Il 22/12 la macchina della sessione è stata sostituita a lavoro in corso e una
   giornata è sparita: tre rami erano solo in locale, due con i loro commit, perché si spingeva solo all'ordine di Luca.
   **Un commit in locale non salva niente: salva il push.** Quindi a ogni pezzo che compila - e comunque prima di una suite
   intera o di un lavoro lungo - `git commit` e subito `git push -u origin <ramo>`: sul ramo del lavoro, mai su `main`, senza
   PR (un ramo spinto non fa partire né la CI né il deploy). Il salvataggio passa l'hook del commit (compilazione e prove
   veloci), non la suite intera, e il suo messaggio comincia con «Salvataggio:». I documenti non li tocca, o li tocca per
   intero: non dice mai il falso. **Non è un rilascio**: la suite da pulito, i documenti, la revisione (3b) e la PR restano
   quelli dei passi sotto, e partono quando Luca dice «spingi tutto». Prima della PR i salvataggi si raccolgono nel commit
   del loro lotto, su un ramo nuovo da `main` (`git merge --squash <ramo>`; con più lotti,
   `git restore --source=<ultimo salvataggio del lotto> -SW -- .` e un commit per lotto): `main` prende i commit del ramo
   uno per uno (passo 4), e un «Salvataggio:» lì non ci deve arrivare.
1. **La suite, da pulito**: `mvn -o -q clean verify`, con Docker acceso. Verde, o non si committa: `verify` lancia anche
   le prove d'integrazione e SpotBugs, che dal 13/11 blocca (con `clean test` il 14/11 `main` è finito rosso per quattro
   segnalazioni che nessuno aveva visto, DECISIONI 2026-11-13 (20)). L'hook prima del commit
   lancia solo le prove veloci: la suite intera è questo passo.
   **E verde vuol dire anche che le IT sono girate**: senza Docker si saltano da sole e la suite esce verde lo
   stesso. Il 25/10 il demone era morto con il riavvio della sessione, la suite dopo il rebase è uscita verde senza IT,
   e un'IT rossa è arrivata su `main` (`1b81aa7`, il conto dei consensi). Prima di `clean verify`, `docker info`; dopo,
   il conto delle IT in `target/failsafe-reports` (nessuna `Skipped` che non lo era già).
2. **I documenti nello stesso commit**, con la tabella «dove va cosa» del `CLAUDE.md` in radice. Se
   una voce dello scan cambia stato, skill `scan-voce`.
3. **Il commit**: un lotto per commit. Messaggio in italiano: la prima riga dice cosa cambia, il resto
   il perché e come è stato provato. In fondo le righe di attribuzione che l'ambiente indica. Niente
   dati personali, segreti o nomi di modelli. **Solo una funzionalità nuova vera, o un cambio grosso delle logiche, porta la
   riga `Versione: grande`** prima delle attribuzioni, nell'ultimo commit del ramo, quello che il merge porta in cima a `main`: il numero accanto al logo sale la cifra in
   mezzo (v1.8.9 → v1.9.0; tre cifre dal 07/11, V215). `Versione: maggiore` sale la prima (→ v2.0.0), e solo quando Luca lo
   dice. Tutto il resto è piccolo e sale l'ultima cifra (→ v1.8.10) - una correzione, una rifinitura, un'opzione in più a
   una scelta, un bottone spostato, una regola sistemata, un documento - e **nel dubbio è piccolo**. Luca, 05/11: *«I piccoli
   update e modifiche incrementano numero dopo . Non possiamo creare 4 versione principali al giorno. Il numero principale
   cresce solo quando si fanno grossi update su logiche o si aggiungono funzionalità nuove»*: quel giorno la riga l'avevano
   avuta anche «Quando approvo io» e il riquadro di «Nuovo piano». Conta solo il commit in cima a `main`: è l'unico che Railway
   costruisce, e per questo la PR si unisce con «Rebase and merge» (passo 4).
3b. **La revisione prima del push** (Luca, 08/11: *«Prima di fare push fai sempre una code review della parte implementata,
   cerca bug, falle e problemi generali, se ci sono dubbi dimmelo»*). Su tutto il diff che si spinge, non solo sull'ultimo
   commit, con occhi avversari: i bug (un caso che il codice non prevede, un nullo, due righe dello stesso tipo nello stesso
   giorno, una pagina aperta prima del rilascio), le falle (chi possiede la riga, quello che arriva dal browser, testo
   dell'atleta che arriva al modello o in una pagina, CSRF, tetti), i problemi generali (costi del modello, query per riga,
   documenti e javadoc che non dicono più il vero). Quello che è un difetto si corregge prima del push; **quello che è un
   dubbio si dice a Luca nella risposta, prima di spingere**, una riga per dubbio, e si aspetta. Il 08/11 «Altro sport» è
   andato su `main` senza questo passo.
4. **Il ramo, la pull request e il merge** (Luca, 08/10: *«ogni nuovo sviluppo deve essere fatto su un branch nuovo, prima di
   fare merge fare rebase partendo da main»*; e 12/11, sulla CI di Fedelix: *«la CI parte quando c'è una PR verso main e solo
   se è verde si mergia, altrimenti no o si chiede il permesso»*).
   - **Uno sviluppo nuovo nasce su un ramo nuovo da `main` aggiornato**: `git fetch origin main` e
     `git checkout -b <ramo> origin/main`. Una richiesta semplice, o legata alle modifiche del ramo in corso, resta su
     quel ramo.
   - **Il lavoro va sul ramo**: `git push -u origin <ramo>`. **Nessun push diretto su `main`, mai**: nemmeno per un
     documento, nemmeno per una riga.
   - **Il ramo è aggiornato a `main`**: `git fetch origin main` e `git rebase origin/main`. I conflitti si risolvono in
     locale, e dopo il rebase la suite si rilancia da pulito (passo 1): un rebase senza conflitti può comunque rompere.
     Il ramo riscritto si ripubblica con `git push --force-with-lease`, e solo su un ramo nostro.
   - **La pull request verso `main`** si apre quando Luca la chiede o dà il via al rilascio: dice cosa cambia per chi usa
     l'app, i documenti toccati e come è stato provato.
   - **La revisione del codice della PR la fa Claude**, con il passo 3b su tutto il diff (Davide, 10/12: *«fai te la revisione
     del codice ma d'ora in poi non sta obbligatoria sempre, solo quando dico io»*). **Un agente indipendente** che rilegge il
     diff si chiama solo quando Davide o Luca lo chiedono; fino al 10/12 era per ogni PR di codice.
   - **Il merge, solo con l'ok di Luca**: prima gli si mostra un riepilogo - cosa cambia, esito della revisione, esito
     della CI sull'ultimo commit - e si unisce dopo il suo «ok», con la PR e con **«Rebase and merge»**: i commit del
     ramo arrivano su `main` com'erano, in fila, e in cima resta l'ultimo con il suo messaggio. Un commit di merge
     metterebbe in cima «Merge pull request #N», e la riga `Versione:` del passo 3 non la leggerebbe nessuno.
   - **Una PR di Dependabot** segue le stesse quattro condizioni di ogni altra.
   - Se la rete cade, si riprova con attese crescenti (2, 4, 8, 16 secondi).
5. **La CI non ferma l'unione, dal 27/11** (Davide: *«D'ora in poi ignora sempre la CI»*, dopo il 26/11 di Luca, *«Unisci
   senza ci»*, e la #223, *«Ignora la ci»*). Si unisce con la suite intera verde in locale (passo 1: le IT e SpotBugs
   compresi), la revisione del codice e l'ok; nella risposta si dice com'era la CI - verde, rossa (e cosa), o non partita -
   perché chi legge sappia cosa non è stato controllato qui (l'immagine con Trivy, Dependency-Check, Gitleaks). Quello che
   segue resta come funziona la CI quando gira.
   **La CI**: il workflow `CI` parte **solo sulle pull request verso `main`**, e a ogni push sul ramo della PR; non parte sul
   merge, perché prova già il ramo unito a `main`; e dal 22/11 su una PR di **soli documenti** (`docs/**` e i file `.md`)
   gira solo Gitleaks (il lavoro «Cosa cambia» salta gli altri; Luca: *«saltare la CI di soli documenti va bene»*): le
   prove dei documenti le ha già fatte l'hook del commit, e si unisce con l'ok di Luca. Dal 13/11 quattro controlli, i tre di Fedelix e il nostro: `Test,
   SpotBugs, immagine e Trivy` (le prove su TimescaleDB vera, poi l'immagine dal `Dockerfile` e Trivy),
   `Dependency-Check`, `Gitleaks (tutta la storia)` e `Prove dell'app mobile`. SpotBugs blocca dal 13/11, a zero segnalazioni. Un'eccezione nuova in
   `.trivyignore.yaml`, `.gitleaksignore` o `spotbugs-exclude.xml` si scrive con il motivo e solo con l'ok di Luca.
   Un push nuovo annulla la corsa di prima (`concurrency`): conta l'ultimo commit.
   - **Verde sull'ultimo commit, e ramo aggiornato a `main`**: si può chiedere l'ok.
   - **Rossa**: non si unisce. Si legge il passo rosso, si corregge sul ramo, la CI riparte da sola. Non si spegne mai una
     prova o un controllo per farla diventare verde. Unirla lo stesso lo può decidere solo Luca, sapendo cos'è rosso.
   - **Non partita perché la PR è in conflitto con `main`**: GitHub non riesce a preparare il ramo unito. Il rimedio è il
     rebase, non un permesso.
   - **Non partita perché i minuti di Actions sono finiti** (24/09 e 11/11: i lavori muoiono in pochi secondi senza log):
     non è verde. Si dice a Luca, con l'esito di `mvn clean verify` lanciato qui con Docker acceso e il conto delle IT
     girate, e quali controlli qui non girano: l'immagine e Trivy (a mano, se Docker e Trivy ci sono, come il 13/11),
     Dependency-Check (il database NVD non si raggiunge), Gitleaks (fermato dai permessi dell'ambiente). Si unisce solo
     se lo dice lui.
   - **La deroga dei lotti di SpotBugs è scaduta** (Luca, 13/11: *«Unisci da solo i lotti»*): valeva per le PR dei lotti,
     e i lotti sono finiti il 13/11. Per ogni PR il riepilogo e l'ok di Luca restano (`OPERAZIONI.md` §6.4b).
   - La protezione del branch su GitHub, che fermerebbe da sola un merge rosso, chiede GitHub Pro e oggi non c'è: questa
     regola è l'unica cosa che lo ferma (`OPERAZIONI.md`, «La CI e il merge su main»).
6. **Il deploy**: Railway pubblica `main` a ogni merge e **non aspetta la CI** - «Wait for CI» è spento, come in Fedelix
   (`OPERAZIONI.md`, S-002): la CI è già passata nella PR. Railway costruisce il `Dockerfile`, avvia, aspetta che
   `/actuator/health/readiness` risponda (fino a 300 secondi; `/healthz` fino al 12/11) e gli passa il traffico; il
   vecchio chiude le richieste in corso in 40 secondi. Si controlla, in sola lettura, che l'ultimo deploy del servizio
   `Myono` (progetto `Myono`) sia `SUCCESS`. Anche un merge di soli documenti fa partire un deploy.
7. **Tutte le build: webapp, iOS e Android** (Luca, 02/11: *«Le modifiche che facciamo qua devono andare su tutte le build,
   iOS Android e webapp TASSATIVAMENTE»*). Le app iOS e Android caricano il sito dal server (`server.url` in
   `mobile/scripts/configure.mjs`): il deploy su Railway arriva a tutte e tre, senza una build nuova delle app. Una modifica in
   `mobile/` (il contenitore nativo: permessi, plugin, icone) arriva sui telefoni solo con il workflow `mobile` lanciato da `main`
   (`docs/prodotto/APP-MOBILE.md`), e nella risposta si dice che serve. Un'interfaccia si guarda alla larghezza del telefono più
   piccolo (360) e a quella di un iPhone di oggi (402, l'iPhone 17), con `nativeApp` dove la pagina cambia nell'app (skill
   `controllo-ui`).
8. **Dirlo** nella risposta: cosa è in produzione da adesso, cosa l'utente può provare, sul sito e nelle app, e **il numero
   della versione** che gli corrisponde (Luca, 07/11: *«Alla fine di ogni push devi dirmi che numero di versione
   corrisponde»*). Lo scrive `ReleaseNumber` nei log del deploy all'avvio, `Release v1.8.10 running`: si legge in sola lettura
   dai log di Railway del deploy `SUCCESS`, e non si calcola a mente (un merge con più commit sale una volta sola). **Dove i log non si
   leggono** (una sessione nel cloud, che Railway non raggiunge) si dice il numero atteso, detto come atteso: dalla versione
   che l'utente vede accanto al logo, una sola cifra in più per ogni commit che arriva su `main` e va in deploy, la seconda con
   `Versione: grande` nel messaggio, l'ultima altrimenti (Davide, 27/11: *«scrivimi sempre che numero devi vedere in app dopo
   ogni push»*). Un push su un ramo non cambia il numero, e lo si dice; la regola è anche nel `CLAUDE.md` in radice.
