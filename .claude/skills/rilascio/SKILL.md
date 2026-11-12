---
name: rilascio
description: Portare un cambiamento di Hybrx dal codice alla produzione - suite verde da pulito, documenti nello stesso commit, commit su un ramo, rebase e merge su main, CI verde su GitHub, deploy SUCCESS su Railway. Da usare per ogni commit che va pubblicato.
---

# Il rilascio

1. **La suite, da pulito**: `mvn -o -q clean test`. Verde, o non si committa. L'hook prima del commit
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
   riga `Versione: grande`** prima delle attribuzioni, nel commit in cima al push: il numero accanto al logo sale la cifra in
   mezzo (v1.8.9 → v1.9.0; tre cifre dal 07/11, V215). `Versione: maggiore` sale la prima (→ v2.0.0), e solo quando Luca lo
   dice. Tutto il resto è piccolo e sale l'ultima cifra (→ v1.8.10) - una correzione, una rifinitura, un'opzione in più a
   una scelta, un bottone spostato, una regola sistemata, un documento - e **nel dubbio è piccolo**. Luca, 05/11: *«I piccoli
   update e modifiche incrementano numero dopo . Non possiamo creare 4 versione principali al giorno. Il numero principale
   cresce solo quando si fanno grossi update su logiche o si aggiungono funzionalità nuove»*: quel giorno la riga l'avevano
   avuta anche «Quando approvo io» e il riquadro di «Nuovo piano». Conta solo il commit in cima: è l'unico che Railway
   costruisce.
3b. **La revisione prima del push** (Luca, 08/11: *«Prima di fare push fai sempre una code review della parte implementata,
   cerca bug, falle e problemi generali, se ci sono dubbi dimmelo»*). Su tutto il diff che si spinge, non solo sull'ultimo
   commit, con occhi avversari: i bug (un caso che il codice non prevede, un nullo, due righe dello stesso tipo nello stesso
   giorno, una pagina aperta prima del rilascio), le falle (chi possiede la riga, quello che arriva dal browser, testo
   dell'atleta che arriva al modello o in una pagina, CSRF, tetti), i problemi generali (costi del modello, query per riga,
   documenti e javadoc che non dicono più il vero). Quello che è un difetto si corregge prima del push; **quello che è un
   dubbio si dice a Luca nella risposta, prima di spingere**, una riga per dubbio, e si aspetta. Il 08/11 «Altro sport» è
   andato su `main` senza questo passo.
4. **Il ramo, il rebase e il merge** (Luca, 08/10: *«ogni nuovo sviluppo deve essere fatto su un branch nuovo, prima di
   fare merge fare rebase partendo da main, risolvere conflitti in locale e poi merge in main»*).
   - **Uno sviluppo nuovo nasce su un ramo nuovo da `main` aggiornato**: `git fetch origin main` e
     `git checkout -b <ramo> origin/main`. Una richiesta semplice, o legata alle modifiche del ramo in corso, resta su
     quel ramo.
   - **Il lavoro va sul ramo**: `git push -u origin <ramo>`. Su `main` solo quando Luca lo dice.
   - **Prima del merge, il rebase**: `git fetch origin main` e `git rebase origin/main`. I conflitti si risolvono in
     locale, e dopo il rebase la suite si rilancia da pulito (passo 1): un rebase senza conflitti può comunque rompere.
     Il ramo riscritto si ripubblica con `git push --force-with-lease`, e solo su un ramo nostro.
   - **Il merge**: `git checkout main`, `git merge --ff-only origin/main` e `git merge --ff-only <ramo>`, poi
     `git push origin main`. Dopo il rebase il merge è un avanzamento: se `--ff-only` rifiuta, `main` è andato avanti
     intanto, e si rifà il rebase.
   - Se la rete cade, si riprova con attese crescenti (2, 4, 8, 16 secondi).
5. **La CI**: il workflow `CI` di GitHub Actions sul commit, con le prove unitarie e quelle
   d'integrazione su PostgreSQL vero. Un push nuovo annulla la CI di quello prima (`concurrency`):
   conta l'ultimo commit. Rossa vuol dire correggere subito: un `main` rosso non aspetta.
6. **Il deploy**: Railway **non aspetta la CI** - «Wait for CI» è spento, e Luca il 05/10 ha deciso di tenerlo
   così (`OPERAZIONI.md`, S-002) - quindi un deploy `SUCCESS` non dice niente della CI: si guardano tutte e due. Il
   05/10 un commit è andato in produzione con la CI rossa (una prova d'integrazione, non il codice), e la risposta
   aveva detto «deploy riuscito, quindi CI verde». Railway costruisce il `Dockerfile`, avvia, aspetta che `/actuator/health/readiness` risponda (fino a 300 secondi; `/healthz` fino al 12/11) e gli
   passa il traffico; il vecchio chiude le richieste in corso in 45 secondi. Si controlla, in sola
   lettura, che l'ultimo deploy del servizio `Myono` (progetto `Myono`; `Hybrx` fino al 12/11) sia `SUCCESS`. Un commit di soli documenti fa
   partire lo stesso CI e deploy.
   **Non si aspetta la CI per rispondere** (Luca, 02/11: *«Deploy senza aspettare ci»*): deploy `SUCCESS`, e si dice che è in
   produzione e che la CI sta girando. La CI si guarda al giro dopo - o alla risposta dopo - e rossa resta da correggere subito,
   come al passo 5; la frase giusta è «deploy riuscito, CI ancora in corso», mai «CI verde» prima di averla vista.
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
   dai log di Railway del deploy `SUCCESS`, e non si calcola a mente (un push con più commit sale una volta sola).
