---
name: scan
description: Lo scan di produzione di Myono, da zero e a giri - sicurezza (OWASP e oltre), soldi, dati, memoria, configurazione, query, wrapper mobile, codice morto - con il registro in docs/lavoro/SCAN-PRODUZIONE.md. Da usare quando Luca chiede un nuovo giro dello scan. Anche quando una voce del registro cambia stato (corretta, non corretta per decisione, in sospeso): la sezione «Quando una voce cambia stato» e lo script segna.py rigenerano il memo in DA-FARE §16.
---

# Lo scan di produzione

Il testo qui sotto è il prompt di Luca del 23/09, con i nomi dei file di oggi e tre note in fondo.

**`scan` e `security-audit` hanno due ruoli** (Luca, 06/12). `scan` è il giro periodico completo: sicurezza, soldi, dati,
memoria, query, wrapper mobile, codice morto, con il registro e il memo. `security-audit` è l'analisi di sicurezza
profonda, quando serve. Dentro un giro di `scan`, **la parte sicurezza si fa con la procedura di `security-audit`**
(ricognizione, caccia, verifica): i suoi finding entrano nel registro `SCAN-PRODUZIONE.md` come le altre voci, così la
stessa cosa non si cerca due volte con due metodi.

Scan di produzione di Myono, DA ZERO e ITERATIVO. Obiettivo: trovare tutto ciò che rende l'app
non pronta per la produzione o che può costarci caro — sicurezza (OWASP Top 10 e oltre), soldi,
dati, memoria, configurazione, query, wrapper mobile — e togliere il codice morto.

DA ZERO
- Non leggere i due audit di sicurezza in `docs/archivio/` né `docs/lavoro/SCAN-PRODUZIONE.md` prima
  di aver finito il primo giro: si parte dal codice, dalla configurazione e dal comportamento, non da
  cosa qualcuno ha già detto. Leggili solo alla fine del giro 1, per confronto: cosa era stato chiuso
  e si è riaperto, cosa manca a loro, cosa manca a te.
- I `CLAUDE.md` sì, da subito: sono le regole di lavoro, non un audit.

ITERATIVO
- Si lavora a giri. Ogni giro: scan → verifica → rapporto → (con la mia approvazione) correzione
  di un lotto → nuovo giro, che riverifica le correzioni fatte, cerca regressioni e scava più a
  fondo dove il giro prima ha trovato qualcosa.
- Ci si ferma quando un giro completo non trova nessun finding nuovo di gravità CRITICO, ALTO o
  MEDIO e nessun codice morto. Lo dici tu, con l'elenco di cosa hai controllato in quel giro.
- Un registro unico dei finding, `docs/lavoro/SCAN-PRODUZIONE.md`, con id stabili (S-001, S-002…) e
  per ognuno uno stato: APERTO / CORRETTO (commit) / VERIFICATO (giro n) / NON CORREGGO (motivo, mia
  decisione). Si aggiorna a ogni giro, non si riscrive da capo.

REGOLE DI VERIFICA
- Ogni finding è VERIFICATO — eseguito: test, Playwright/Chromium, un main di prova, un calcolo,
  una richiesta reale — oppure marcato PLAUSIBILE con il perché. Niente falsi positivi.
- Una query provata solo contro un mock non è provata (vedi il bug NUMERIC→Double). Qui non c'è
  Docker: dove serve PostgreSQL vero scrivi un *IT, che girerà in CI, e segnalalo.
- Railway: solo lettura, solo NOMI di variabili e configurazione, mai un valore segreto in chat.
- Nessuna modifica al codice senza la mia approvazione del lotto. Ogni correzione: una prova vista
  fallire prima, documentazione aggiornata nello stesso commit, un commit per lotto.
- Puoi usare subagenti in parallelo sulle aree indipendenti; ogni loro risultato lo riverifichi tu
  prima di scriverlo nel registro.

AREE DA COPRIRE A OGNI GIRO (la profondità cresce di giro in giro)
1. Superficie: ogni controller e rotta — metodo, autenticazione, CSRF, controllo di proprietà,
   validazione dell'input. Rotte pubbliche, endpoint Health, /profile/photo,
   upload .FIT e foto, actuator.
2. OWASP Top 10:
   A01 accessi e IDOR, provati tra due utenti reali; chiavi di cache con l'atleta; @Tool del coach;
       frammenti HTMX; id presi dal form.
   A02 hash password, remember-me, cookie verificati a runtime, TLS/HSTS.
   A03 SQL nativo e JdbcTemplate, th:utext e sanitizer, markdown, log e header injection, nomi file,
       prompt injection verso il modello.
   A04 abuso delle logiche: limiti AI aggirati con più account, pagamenti segnaposto, enumerazione
       account, registrazioni di massa.
   A05 configurazione di prod, CSP, CORS, pagine d'errore, actuator, Dockerfile, flag di debug.
   A06 dipendenze Maven e npm, versioni di htmx e Capacitor, CVE note.
   A07 login throttle, password policy, session fixation, logout, sessioni concorrenti.
   A08 GitHub Actions pinnate, parsing FIT, deserializzazione.
   A09 niente dati personali, sanitari o token nei log; errori e metriche davvero visibili.
   A10 SSRF, open redirect, ogni URL che arriva dall'utente.
3. Rate limit e abuso: i limiti AI sotto concorrenza reale e a mezzanotte nel fuso dell'atleta;
   chiavi per IP dietro il proxy Railway; mappe in memoria che crescono senza limite ruotando IP o
   chiavi; limiti su upload, disco, registrazione.
4. Wrapper Capacitor (mobile/): capacitor.config.json (server.url remoto, allowNavigation),
   plugin nativo health (controllo dell'origine, permessi, bridge JS), AndroidManifest (backup,
   componenti esportati, deep link), iOS Info.plist e ATS, segreti e firma nei workflow.
5. Memoria e risorse: cache limitate e con scadenza, code e thread limitati, pool di connessioni
   contro i limiti di Postgres e Railway, timeout di tutti i client esterni, heap contro il limite
   del container, transazioni aperte durante chiamate esterne.
6. Database: tipi dei RowMapper contro lo schema reale, N+1, letture senza LIMIT, indici (EXPLAIN
   sulle pagine più usate con un anno di dati), lavori notturni a fette, migrazioni su tabelle
   popolate.
7. Costi: euro al mese con 10, 100 e 1.000 atleti, più il caso peggiore di abuso — OpenAI (chat,
   visione, embedding, ritentativi), Railway (CPU, RAM, egress, cache HTTP), disco, backup, log.
8. Dati sanitari e GDPR: consensi, cancellazione completa (righe, file, foto, ledger),
   export, conservazione, cosa arriva a OpenAI.
9. Produzione: health check, shutdown ordinato, migrazioni all'avvio, rollback, backup provati,
   `OPERAZIONI.md` allineato al vero.
10. Igiene del repository: file spazzatura tracciati, segreti nella storia git, .gitignore e
    .dockerignore.
11. Codice morto, in tutto il progetto: classi, metodi e campi Java; endpoint che nessuna pagina
    chiama; template e frammenti mai inclusi; regole CSS; funzioni in app.js; chiavi dei messaggi;
    icone; colonne e tabelle che nessuno legge né scrive; dipendenze Maven e npm inutilizzate;
    file nel repository che non servono. Con le regole dei `CLAUDE.md`:
    - un metodo Java è morto solo dopo TRE ricerche: la chiamata nome(, l'accesso da Thymeleaf
      (${x.nome} per getNome()) e il riferimento ::nome;
    - una classe CSS è viva anche se il nome si costruisce a runtime ("day-" + state.name()): prima
      di toglierla si cerca anche il prefisso;
    - una prova che tiene in vita codice morto si SPOSTA sul codice vivo che garantisce la stessa
      cosa, o si cancella con lui, e lo dici; e una garanzia vera appoggiata a markup morto va
      spostata, non persa;
    - una colonna del database si toglie solo con una migrazione nuova, mai toccando una già
      applicata, e solo dopo aver cercato chi la legge anche in SQL nativo e nei vincoli;
    - la potatura è SOTTRATTIVA: se il diff aggiunge righe, sta riscrivendo qualcosa. Dopo ogni
      rimozione si compila da pulito (mvn -o clean test), non in modo incrementale.
    Il codice morto va nel registro come gli altri finding (tipo MORTO), e si toglie in lotti
    suoi, separati dalle correzioni di sicurezza.

CONSEGNA A OGNI GIRO
- `docs/lavoro/SCAN-PRODUZIONE.md` aggiornato: per ogni finding file:riga, scenario concreto, impatto
  (anche in euro), come è stato verificato, correzione proposta, sforzo, stato. In fondo "cosa non
  ho potuto verificare in questo giro".
- In chat: cosa è cambiato rispetto al giro prima, i nuovi finding per gravità, i primi 10 per
  impatto/sforzo, e la domanda su quale lotto correggere.

Parti e leggi anche le metriche e le info che puoi ricavare su railway db e non per fare analisi più approfondite

## Note aggiunte il 24/09

- **Il registro continua**: le voci nuove prendono i numeri dopo l'ultima (il 24/09 l'ultima è
  S-086, quindi la prossima è S-087; si guarda comunque l'ultimo id nel registro), e una voce già
  chiusa che si riapre torna aperta con la data e il perché, non con un id nuovo. Il confronto con i due audit d'archivio non è ancora stato fatto: è
  il primo passo del giro 2.
- **La CI esegue le prove d'integrazione** su TimescaleDB vera: un `*IT` è provato quando la CI della sua pull request è
  verde. Railway invece non la aspetta («Wait for CI» spento, deciso da Luca il 05/10, `OPERAZIONI.md`): un deploy
  riuscito non dice che la CI lo sia.
- **Railway resta in sola lettura** anche se nel giro 1 Luca ha autorizzato modifiche puntuali
  (health check, tetto delle chiamate): ogni modifica su Railway è una sua decisione, caso per caso.

## Quando una voce cambia stato

Fino al 06/12 era la skill `scan-voce`, unita qui (Luca: le skill sono troppe, una procedura dello scan sta con lo scan).

1. **Lo stato giusto.** `CORRETTO (nota)` quando la correzione è nel commit, con la prova vista
   fallire; `NON CORREGGO (perché)` quando Luca ha deciso di non farla - anche questa è chiusa;
   `IN SOSPESO (per chi)` quando aspetta qualcuno, ed è aperta. Tutto il resto è aperto.
2. **Lo script**, dalla radice del repository:
   `python3 .claude/skills/scan/segna.py S-009 "nota"` segna la voce `CORRETTO (nota)` tenendo
   gravità e verifica, e togliendo APERTO, IN SOSPESO e IN PARTE; una nota che comincia con `=` sostituisce la riga di stato intera, e si scrive senza gli asterischi del grassetto (li mette lo script). Senza
   argomenti rigenera solo il memo. Rigenera sempre le due righe fra i marcatori `scan-memo` in
   `docs/lavoro/DA-FARE.md`.
3. **Nello stesso commit**: la riga della voce in `OPERAZIONI.md` §6.3bis se è nella tabella prima
   del lancio, e una sezione in `docs/DECISIONI.md` se c'è stata una decisione.
4. **`TheScanMemoIsCurrentTest` verde**: se il memo non conta come il registro, stampa le due righe
   giuste.
