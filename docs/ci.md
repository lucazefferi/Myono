# Come funziona la CI di Myono

La guida di Fedelix, copiata il 13/11/2026 e adattata (Luca: *«copia la logica ci di fedelix [...] ovviamente per il
momento vale solo per main»*; `docs/DECISIONI.md` 2026-11-13 (3) e (21)). Se questa guida e i file dicono cose diverse,
valgono i file: `.github/workflows/ci.yml`, `.github/workflows/vulnerabilities.yml`, `pom.xml`. Le regole di lavoro
(chi unisce, quando) stanno in `OPERAZIONI.md` §6.4b e nella skill `rilascio`.

## In breve

- **Cos'è.** Un insieme di controlli automatici che GitHub esegue sui suoi server ogni volta che c'è una pull request
  verso `main`. Nessuna persona e nessuna intelligenza artificiale è coinvolta: girano solo programmi.
- **Dove è scritta.** In `.github/workflows/ci.yml`, e il giro notturno in `.github/workflows/vulnerabilities.yml`.
- **Cosa produce.** Quattro pallini sulla PR, verdi o rossi. **La protezione di `main` oggi non è attiva** (su un
  repository privato chiede GitHub Pro): il pallino rosso si vede ma non blocca, quindi prima di ogni merge si controlla
  a mano che il ramo sia aggiornato a `main` e che la CI sia verde sul suo ultimo commit.
- **Differenze da Fedelix**: c'è solo `main` (Fedelix ha anche `develop`, l'ambiente di test); le prove girano su
  TimescaleDB con pgvector e non su PostgreSQL nudo; `mvn` e non `./mvnw`; c'è un quarto lavoro, le prove dell'app
  mobile; un push nuovo sulla stessa PR annulla la corsa di prima.

## Quando parte

| Situazione | La CI parte? |
| --- | --- |
| Si apre una PR da un ramo B verso `main` | sì |
| La PR cambia solo documenti (`docs/**` e i file `.md`) | solo Gitleaks, dal 22/11: il lavoro «Cosa cambia» salta gli altri, le prove dei documenti girano nell'hook del commit (DECISIONI 2026-11-22 (5)) |
| Nuovo push su B mentre la PR è aperta | sì, ogni volta, e annulla la corsa di prima (`concurrency`) |
| La PR viene riaperta | sì |
| Push su un ramo senza PR | no |
| Merge su `main` | no: il codice è già passato dalla CI nella PR |
| Ogni notte alle 2:17 UTC, o a mano | solo il giro notturno delle librerie (sotto) |

GitHub controlla il codice **come sarà dopo il merge**: prepara una versione di B già unita a `main` e la CI gira su
quella.

## Cosa fa, passo per passo

GitHub accende quattro macchine Ubuntu 24.04 pulite, una per lavoro. I lavori vanno **in parallelo** e ognuno dà il suo
pallino, e ognuno ha un tempo massimo (`timeout-minutes`): se un passo si blocca, GitHub lo ferma e il pallino è rosso.
Tutte le macchine hanno solo il permesso di **leggere** il repository (`permissions: contents: read`).

### 1. «Test, SpotBugs, immagine e Trivy»

1. **Scarica il codice** e **installa Java 21 Temurin**, con le librerie Maven della corsa di prima della stessa PR (una
   PR nuova parte a freddo).
2. **`mvn -B -C verify`**, lo stesso comando che si lancia sul computer:
   - compila l'app ed esegue tutte le prove, anche quelle d'integrazione su una **TimescaleDB vera** avviata da
     Testcontainers dentro Docker, con le migrazioni di Flyway;
   - **SpotBugs con Find Security Bugs** legge il codice compilato e cerca bug noti: valori `null`, risorse non chiuse,
     numeri casuali prevedibili, SQL costruito con stringhe, rimandi e cookie. **Blocca dal 13/11** per ogni problema con
     confidenza almeno media (`docs/DECISIONI.md` 2026-11-13 (20));
   - **CycloneDX** mette dentro il jar l'elenco di tutte le librerie (la SBOM).

   Se una prova fallisce o SpotBugs trova qualcosa, il lavoro si ferma qui ed è rosso, e i rapporti delle prove restano
   scaricabili per una settimana.
3. **`docker build`**: costruisce l'immagine dal `Dockerfile`, come la costruirà Railway.
4. **Trivy (rapporto)**: fa l'inventario dell'immagine (pacchetti di Ubuntu, Java, librerie nel jar) e scrive nel log
   **tutte** le CVE alte e critiche. **Non blocca mai** (`--exit-code 0`).
5. **Trivy (blocco)**: riparte dallo stesso elenco e lo filtra tre volte:

   | Filtro | Cosa scarta |
   | --- | --- |
   | `--severity HIGH,CRITICAL` | le CVE basse e medie |
   | `--ignore-unfixed` | le CVE senza correzione disponibile: non c'è niente da aggiornare |
   | `--ignorefile .trivyignore.yaml` | le CVE elencate nel file, finché la loro scadenza non è passata |

   Se resta anche una sola CVE, il lavoro è **rosso**. Due cose in più rispetto a Fedelix: i due passi dividono il
   database di Trivy (circa 1,1 GB scaricato una volta), e Trivy salta l'SBOM dentro il jar, che gli farebbe contare ogni
   libreria due volte.

### 2. «Dependency-Check»

Come in Fedelix dal 13/11: gira solo quando serve.

1. Scarica il codice e decide se serve: solo se la PR cambia le librerie, cioè il `pom.xml` o, in più di Fedelix, htmx e
   Chart.js copiati in `static/vendor` (con il loro elenco in `tools/vendor`), che Dependency-Check legge anche loro.
   Altrimenti il lavoro resta verde e il log dice «controllo saltato».
2. Installa Java 21 e riprende la copia del database delle vulnerabilità NVD salvata dal giro notturno. Le PR non la
   salvano mai.
3. **`mvn -B -C org.owasp:dependency-check-maven:check`** controlla ogni libreria del `pom.xml`, con la copia della
   notte e senza scaricare niente (un guasto di NVD non blocca la PR); se una copia non c'è, o se la PR cambia la versione
   di Dependency-Check stesso (la copia della notte è fatta con quella di prima), aggiorna il database. È **rosso** se una
   libreria ha una CVE con punteggio **7 o più** (`failBuildOnCVSS`).

   GitHub butta la copia dopo sette giorni in cui nessuno l'ha letta né salvata; ma ogni PR la legge, quindi una copia
   che la notte non rinnova più resta, e le PR controllano con dati vecchi senza avvisare. Per questo un giro notturno
   rosso si guarda subito (`OPERAZIONI.md` §6.4b).

**Il giro notturno** (`.github/workflows/vulnerabilities.yml`, alle 2:17 UTC, e a mano da Actions → «Vulnerabilità» →
«Run workflow»): aggiorna una volta il database NVD e lo salva subito, poi controlla `main`. È rosso se trova una
vulnerabilità con punteggio 7 o più in una libreria già in produzione, anche senza nessuna PR aperta. Gira su `main`, il
ramo principale: per questo la sua copia la vedono tutte le PR. Parte da solo solo da quando il file è su `main`.

Il database NVD arriva dai **file statici per anno** di NVD (`nvdDatafeedUrl` nel `pom.xml`: `nvdcve-2.0-{anno}.json.gz`
con i loro file `.meta`), non dal servizio a pagine, che è lento e risponde spesso 503: come in Fedelix dal 14/11 (Luca:
*«importa dei file statici [...] ricopia lo stesso comportamento»*). La prima volta scarica tutti gli anni in pochi minuti;
poi solo il file delle ultime modifiche, o gli anni cambiati se la copia ha più di 7 giorni. La copia resta nella cache
come prima. Il limite del giro notturno è 60 minuti. La chiave `NVD_API_KEY` resta configurata, ma con i file non serve.

Usa solo il database NVD: il servizio OSS Index di Sonatype ora chiede un account, e senza credenziali Dependency-Check
lo spegne da solo. A Sonatype non arriva niente.

### 3. «Gitleaks (tutta la storia)»

1. Scarica il codice con **tutta la storia** di Git (`fetch-depth: 0`).
2. **gitleaks** legge ogni commit, dal primo all'ultimo, e cerca segreti: chiavi, password, token, certificati. È
   **rosso** se ne trova uno, esclusi i falsi allarmi elencati in `.gitleaksignore`. Nel log ogni avviso dice file, commit, riga e regola (`--verbose`, dal 02/12: prima diceva solo quanti erano), e i valori trovati sono
   nascosti (`--redact`).

### 4. «Prove dell'app mobile» (solo in Myono)

Le prove del contenitore dell'app (scan S-120): `npm test` in `mobile/`, dopo aver generato il progetto Android. Pochi
secondi, e su ogni PR, qualunque cosa tocchi: `health-sync.js` lo serve la produzione.

## Esempio: Trivy trova una CVE

1. Si apre una PR verso `main` e parte la CI.
2. «Trivy (rapporto)» mostra una CVE alta, con la versione che la corregge.
3. «Trivy (blocco)»: la CVE è alta e ha una correzione, quindi resta dopo i filtri. Il lavoro è **rosso** e la PR non si
   unisce.
4. Si legge il log e si decide, con Luca.

**Strada A, un'eccezione con una scadenza**, solo con l'ok di Luca:

```yaml
vulnerabilities:
  - id: CVE-AAAA-NNNNN
    statement: "Il motivo per cui oggi non tocca l'app. Ok di Luca del GG/MM/AAAA."
    expired_at: AAAA-MM-GG
```

La CI riparte al push: il rapporto mostra ancora la CVE, il blocco la scarta. Quando Dependabot porta la versione
corretta la riga si cancella; dopo la scadenza, se la CVE c'è ancora, il blocco torna rosso.

**Strada B, nessuna eccezione**: il lavoro resta rosso finché arriva la versione corretta, e fino ad allora **ogni** PR
è rossa per quella CVE.

L'eccezione vale solo per quel numero di CVE: qualsiasi altra CVE alta con correzione blocca comunque.

## Dove è scritto cosa

| Cosa | File |
| --- | --- |
| Quando parte, permessi, i quattro lavori e i loro passi | `.github/workflows/ci.yml` |
| Il giro notturno delle librerie | `.github/workflows/vulnerabilities.yml` |
| SpotBugs, Find Security Bugs, CycloneDX, e la soglia di Dependency-Check | `pom.xml` |
| Come si costruisce l'immagine, e cosa non ci entra | `Dockerfile`, `.dockerignore` |
| Eccezioni di SpotBugs (una per campo o metodo, con il motivo) | `spotbugs-exclude.xml` |
| Eccezioni di Trivy (motivo, scadenza) | `.trivyignore.yaml` |
| Falsi allarmi di gitleaks | `.gitleaksignore` |
| Aggiornamenti settimanali | `.github/dependabot.yml` |

## Versioni bloccate

Ogni pezzo esterno è fissato a una versione esatta, così nessuno può cambiarlo senza che si veda: le Action di GitHub
per SHA del commit (con la versione nel commento), le immagini Docker per digest `@sha256:…`, i plugin Maven con la
versione nel `pom.xml`. Le immagini di Trivy e gitleaks stanno nei comandi `docker run` e **Dependabot non le vede**: si
aggiornano a mano (`OPERAZIONI.md` §6.4b).

## Dependabot

Non fa parte della CI: è un servizio di GitHub configurato in `.github/dependabot.yml`. Ogni settimana guarda Maven,
Docker, le Action, le librerie JavaScript dell'app mobile e del sito, e Gradle del plugin della salute, e apre **una PR
per ecosistema** verso `main` (le versioni sono raggruppate, Luca 13/11: *«Sì, raggruppale»*). La PR fa partire la CI
come ogni altra, e **non si unisce mai da sola**.

## Segreti

| Segreto | Dove va | A cosa serve |
| --- | --- | --- |
| `NVD_API_KEY` | Settings → Secrets and variables → **Actions** e anche → **Dependabot** | Dependency-Check. Dal 14/11 il database NVD arriva dai file per anno, e la chiave non serve più: resta configurata. Le PR di Dependabot vedono solo i segreti «Dependabot» |

Dentro i workflow un segreto compare solo per nome (`secrets.NVD_API_KEY`), mai il valore.

## Rapporto con Railway

- Railway non usa la CI per costruire l'app: prende il `Dockerfile` e costruisce l'immagine da solo.
- Railway pubblica `main` in produzione a ogni merge, senza aspettare la CI (`OPERAZIONI.md` §6.4b).
- Il giorno che c'è GitHub Pro, la protezione di `main` in Settings → Branches: «Require status checks to pass before
  merging» con i quattro controlli obbligatori, e «Require branches to be up to date before merging».

## Costi

- La CI gira su GitHub Actions: il consumo si vede in Settings → Billing and plans. Il 13/11 le corse non partivano per
  un pagamento non riuscito («recent account payments have failed»).
- Una corsa di una PR usa quattro macchine in parallelo; Dependency-Check, quando non cambiano le librerie, si chiude in
  pochi secondi. Il giro notturno aggiunge pochi minuti al giorno.

## Quando un pallino è rosso

1. Nella PR si apre «Checks», poi il lavoro rosso, poi il passo rosso: il log dice cosa è fallito.
2. Si corregge sul ramo della PR e si fa push: la CI riparte da sola.
3. Un'eccezione (Trivy, gitleaks, SpotBugs) si aggiunge solo con il motivo scritto e l'ok di Luca. Non si disattiva mai
   un controllo per far diventare verde la CI.
