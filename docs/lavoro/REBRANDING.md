# Rebranding: il cambio di nome in «myono» — il piano

Scritto il 04/11/2026 su richiesta di Luca: *«Metti versione C dell'app e favicon nel documento e versione 7 del logo come versioni
per il rebranding, non spingere niente su codice ma mettile in modo che altre sessioni possano vederle. Voglio anche sapere il
processo di rebranding cosa comporterà, dove dovremo intervenire, dove dovremo modificare il nome»*.

**Stato al 09/11: avviato** (Luca: *«Adesso parte il rebranding, Miono è il nuovo nome dell'app e deve essere il nuovo logo
dappertutto»*). Fatto, su `main` dal 09/11 (DECISIONI 2026-11-09 (3)): il nome che si legge, «Myono» con la maiuscola (§3.1:
messaggi, template, prompt, manifest, nome e permessi dell'app mobile, informative 1.27 e termini 1.2), il marchio in barra
nei colori della tavolozza, le icone del sito e dell'app, una favicon per tavolozza, la cartolina, l'accordo dei tester alla
versione 2 da rifirmare. Restano: i nomi interni (§3.2, voluti), il dominio e le email (§4, li sistemano Luca e Davide), la
vetrina (rosa e ciano fissi: la landing nuova, unita al rebranding il 09/11, DECISIONI 2026-11-08 (9)), una «myono» a pennello per la cartolina (poi), una nuova build dell'app
nativa.

**Stato al 12/11: si rinominano anche i nomi interni** (Luca: *«voglio cambiare tutto quello che non intacca la build su
testflight»*, e *«una build la possiamo anche fare basta che non devo rifare i certificati per ora»*). La §3.2 consigliava
di lasciarli: da oggi vale la sua colonna «Stato», e resta com'è solo il *bundle id* `app.‹nome-di-prima›.mobile`, perché cambiarlo
vuol dire un'app nuova e certificati nuovi (DECISIONI 2026-11-12 (1)). Fatti il 12/11: il pacchetto Java (`app.myono`,
`MyonoApplication`, `pom.xml`) e la notifica Android della corsa, che diceva ancora il nome di prima («… · Corsa in corso»). Il dominio
`www.myono.it` è già agganciato al servizio su Railway accanto a `www.‹nome-di-prima›.it` (letto da Railway il 12/11); dal 12/11 il
server li accetta tutti e due e la build nuova dell'app apre `www.myono.it`. **Provato da Luca il 12/11, con la v1.12.7 in
produzione: su `www.myono.it` si accede.** Resta la build dell'app dal workflow `mobile`.

**Stato al 14/11: il nome di prima esce da tutto, tranne quello che serve alla build installata** (Luca: *«[il nome di prima] nella
code base, nei documenti, non deve più apparire, deve essere solo myOno»*). Fatti il 14/11: il codice, i `CLAUDE.md`, le
skill e i documenti, anche la storia, il registro dello scan, l'archivio e le citazioni; la colonna di «l'ha scritta
Myono», `myono_wrote`, aperta da V229 in due rilasci (V230 ha tolto quella di prima, lo stesso giorno); i 35 id ritirati del catalogo
esercizi, cancellati da V228 (DECISIONI 2026-11-14 (2)). Resta solo quello che la build 55, già installata sui telefoni,
porta scritto dentro o usa, finché Luca non fa la build nuova con il *bundle id* nuovo (`DA-FARE.md` §89 ha l'elenco):
il dominio `www.‹nome-di-prima›.it` che il server accetta, il marcatore `‹NomeDiPrima›App/1`, il plugin `‹NomeDiPrima›Health`, i due cookie di
prima `‹nome-di-prima›-remember` e `‹nome-di-prima›_look`, il progetto `mobile/` con il *bundle id* `app.‹nome-di-prima›.mobile` (e, sulla build 55,
il *namespace* del plugin `app.‹nome-di-prima›.health`/`@‹nome-di-prima›/health`), e i segreti GitHub `‹NOME_DI_PRIMA›_*` dei workflow. Le migrazioni
già applicate, da V82 a V225, tengono il nome di prima nel loro testo, come storia (Luca, 14/11: *«lo storico può anche
rimanere»*); le conversazioni e le note scritte dagli atleti e dal coach sono dati loro e non si riscrivono (Luca: *«No,
sono dati loro»*). La prova `TheOldNameIsGoneTest` cerca il nome di prima in tutto il repository, con queste eccezioni.

Quello che segue è il piano com'era scritto il 04/11, e serve per i passi che mancano. Il perché del cambio: il nome di prima ha problemi di SEO e tanti progetti simili (Luca, 03/11), e assomiglia al marchio HYROX
(`COMUNICAZIONE.md`, «Da decidere: il nome»). I conteggi della §3 sono del 04/11: chi riprende il lavoro li rifà con la prova `TheOldNameIsGoneTest`, che lo cerca in tutto il repository.

---

## 1. Le versioni scelte (04/11)

| Cosa | File | Com'è |
|---|---|---|
| **Il logo** (la parola), dal 07/11 | [`logo-myono/ufficiale/myono-rosa.svg`](logo-myono/ufficiale/myono-rosa.svg), e `myono-rosa-4000.png` da condividere; le altre tavolozze accanto (`myono-atomic`, `-chrome`, `-neon`) | la 1b: gli angoli retti in alto a sinistra della «m» e in alto a destra dell'ultima «o». Nei due colori della tavolozza dell'app: «m» e «y» nell'accento, la sfumatura dal bordo della prima «o» a metà della «n», poi il colore di dettaglio ([`logo-myono/README.md`](logo-myono/README.md)). Prende il posto della versione 7 del 04/11 |
| **L'icona dell'app**, dal 07/11 | [`logo-myono/ufficiale/icona-rosa.svg`](logo-myono/ufficiale/icona-rosa.svg) (e `icona-rosa-1024.png`); le altre tavolozze accanto (`icona-atomic`, `-chrome`, `-neon`) | la versione C del 04/11 (l'ultima «o» sulla tessera scura, l'alone, i bordi chiari, l'ombra netta sotto) con la sfumatura in diagonale della sua tavolozza, dall'accento al dettaglio, pieno nel dettaglio da 0,65 |
| **La favicon**, dal 07/11 | [`logo-myono/ufficiale/favicon-rosa-32.svg`](logo-myono/ufficiale/favicon-rosa-32.svg), `-16`, `-48`, `-64` (`.svg` e `.png`), e le altre tavolozze | la stessa «o» sulla tessera, una per misura, disegnata sulla griglia dei pixel, piatta, con la sfumatura della tavolozza e un alone leggerissimo nel colore a metà |

Per vederle: `logo-myono/icona/tavola-grande.jpg`, `tavola-misure.jpg` (60, 40, 29 e 20 punti su iPhone),
`tavola-home-scura.jpg`, `tavola-home-chiara.jpg`, e `anteprima.jpg` (con la favicon nella scheda del browser);
`logo-myono/angoli/confronto.jpg` per la parola.

**Cosa mancava, prima di metterle nell'app** (fatto il 09/11, tranne la versione bianca: `tools/render-myono.mjs` e
`tools/build-icons.py`):
- l'icona nei formati degli store: il quadrato pieno da 1024 senza angoli (li taglia il telefono), le icone adattive di Android
  (primo piano e sfondo separati), quelle della webapp (192, 512, *maskable*) e l'`apple-touch-icon` da 180;
- la favicon in `favicon.ico` (16, 32 e 48 in un file solo);
- il logo nelle altre sei palette con la regola della 7, e una versione bianca piena per le foto e i video.

---

## 2. Prima di cominciare: il nome deve essere libero

Sono i controlli di `COMUNICAZIONE.md` («Da decidere: il nome»), e vanno fatti prima di spendere lavoro sul codice:
- **i domini**: `myono.com`, `.it`, `.app`;
- **il marchio**: una ricerca su EUIPO e UIBM nelle classi del software (9) e dei servizi di allenamento (41, 44), e poi il deposito
  (le misure contro la copia sono in `DA-FARE.md` §69);
- **gli store**: il nome libero su App Store Connect (due app non possono avere lo stesso nome) e su Google Play;
- **i social**: `@myono` su Instagram e TikTok. *(12/11: su Instagram l'account è `@myono_app`, creato da Luca.)*

---

## 3. Dove compariva il nome di prima

Il 04/11 il repository nominava il nome di prima in circa 12.500 righe fuori da `docs/` e 786 righe in 46 documenti. Quasi tutte erano il
nome del pacchetto Java, che l'atleta non vede mai. Quello che conta si divide in tre.

### 3.1 Quello che l'atleta vede: si cambia

**Nelle frasi il nome si scrive «Myono», con la maiuscola** (Luca, 09/11: *«Myono m maiuscola nelle scritte di testo»*); il logo
resta il disegno minuscolo.

| Dove | Cosa | Note |
|---|---|---|
| `messages.properties`, `messages_it.properties` | circa 155 righe per lingua | il coach ha il nome dell'app: «Chiedi a …», «… sta scrivendo…», «… ti suggerisce…». Va deciso se il coach prende il nome nuovo o diventa «il coach» |
| 52 template in `templates/` | titoli delle pagine, `aria-label`, landing, onboarding, `fragments/brand.html` (il marchio della barra) | la landing nuova è unita al rebranding dal 09/11 (DECISIONI 2026-11-08 (9)): usa i pezzi dell'app, `brand :: mark`, la favicon rosa `favicon-myono-pink-32.png`, `icon-myono-192.png`, il passo «Installa Myono» del frammento comune e `footer.copyright`; i suoi doppioni (il logo, le due favicon, `brand :: myono`, `install.appName`, `landing.footer.copyright`) sono usciti |
| Informative e termini | `templates/legal/privacy-policy-it.html` e `-en`, `terms-it.html` e `-en` | il nome del servizio compare nel testo. Chi cambia il testo alza `UserAccount.POLICY_VERSION` (oggi 1.25). Chi ha già accettato non deve riaccettare: la versione si registra, non si richiede di nuovo. Ma un avviso agli iscritti va mandato (§4 passo 6). I segnaposto del titolare restano |
| I prompt del modello | `CoachPrompt`, `DashboardCommentService`, `GymCoachPrompt`, `MorningCheck`, `SecureCoachPrompt` | dicono *«You are …»* con il nome dell'app. `SecureCoachPrompt` decide chi dice di essere il modello quando gli si chiede. I blocchi hanno un'impronta e delle prove (`src/main/java/app/myono/service/CLAUDE.md`) |
| Il marchio grafico | `static/img/`: il logo, il marchio e le storie con il nome di prima (`…-logo.svg`, `…-mark-*.png`, `…-story-*.png`), `icon-anello-192/512/maskable-512.png`, `favicon-anello-32.png`, `apple-touch-icon-anello.png`; `static/favicon.ico`; `static/manifest.json` (`name`, `short_name`) | le storie da condividere hanno in fondo il dominio di prima (`story.foot.brand`, `story.js`) |
| L'app iOS e Android | `mobile/capacitor.config.json` e `mobile/scripts/configure.mjs` (`appName`, la pagina offline); `mobile/scripts/prepare.mjs` (i testi dei permessi, in italiano e in inglese: Salute, fotocamera, microfono, dettatura, posizione); `mobile/assets/` (`AppIcon-1024.png`, `android-icons/`), costruite da `tools/build-icons.py` | i testi dei permessi li legge chi revisiona l'app su Apple: il nome deve essere quello dell'app |
| Il dominio e gli indirizzi | il dominio di prima in `application-prod.properties` (`app.public-base-url`), in `capacitor.config.json` (`server.url` e l'`origin` del plugin della salute), in `.github/workflows/ci.yml` e `mobile.yml` (`‹NOME_DI_PRIMA›_APP_URL`); la casella di prima in `SupportContactAdvice` e `application.properties` (`PRIVACY_EMAIL`) | §4 passo 3: il server risponde su tutti e due i domini finché le app vecchie esistono |
| Le prove | le prove che controllano un testo con il nome | cambiano con il testo, nello stesso commit |

### 3.2 Quello che non si vede: dal 12/11 si rinomina, tranne quello che serve alla build installata

> **[12/11]** Il titolo era «consiglio di lasciarlo». Luca ha deciso di rinominare tutto quello che non chiede un'app nuova
> su TestFlight. La colonna di destra dice perché ogni nome era stato lasciato, cioè cosa costa cambiarlo: resta vera, ed è
> il motivo per cui tre di questi nomi si cambiano accettando anche il vecchio. Tre cose la build già installata le porta
> scritte dentro, e il server deve continuare a riconoscerle finché esistono build vecchie: l'indirizzo `www.‹nome-di-prima›.it`, il
> marcatore `‹NomeDiPrima›App/1`, il nome del plugin `‹NomeDiPrima›Health`.
>
> **Dal 22/11, sul ramo `mobile-myono`, il server non riconosce più niente di questo**: la build 55 si ferma all'unione
> (Luca: *«di perdere l'app vecchia non mi frega»*; DECISIONI 2026-11-22 (14)). Le righe qui sotto dicono com'era.
>
> **[14/11]** Luca: *«[il nome di prima] nella code base, nei documenti, non deve più apparire, deve essere solo myOno»*. La tabella
> dice lo stato al 14/11: tutto rinominato, tranne quello che la build 55 già installata usa ancora, che va via con la
> build nuova e il *bundle id* nuovo, quando Luca la fa (l'elenco, riga per riga, è in `DA-FARE.md` §89).
>
> | Nome | Stato al 14/11 |
> |---|---|
> | pacchetto Java, la classe dell'applicazione, `pom.xml` | **fatto** (12/11): `app.myono`, `MyonoApplication`, `app.myono:myono` |
> | l'indirizzo `www.‹nome-di-prima›.it` nel server, nell'app e nelle storie | **fatto**: il server accetta `www.myono.it` e `www.‹nome-di-prima›.it`, la build nuova apre `www.myono.it`. **Il vecchio resta** in `app.public-base-url` e sul servizio di Railway finché c'è la build 55 (`DA-FARE.md` §89) |
> | nomi di classi, metodi, chiavi dei testi, funzioni JavaScript con il nome di prima | **fatto**: circa 530 nomi; quello che il browser tiene salvato si legge anche con il nome di prima |
> | la colonna di «l'ha scritta Myono» (`training_plans`, `macro_cycle_cards`) | **fatto** il 14/11 (Luca: *«né colonne, né tabelle»*): V229 apre `myono_wrote`, e un trigger la tiene in pari con quella di prima finché l'istanza di prima serve le pagine; il secondo rilascio, V230, ha tolto il trigger e la colonna di prima lo stesso giorno (DECISIONI 2026-11-14 (2)) |
> | gli id di prima del catalogo esercizi (35) | **fatto** (Luca, 12/11): sono `own_…`, con il nome di prima; la migrazione V225 sposta le righe degli atleti (DECISIONI 2026-11-12 (2)). Nessuna riga è rimasta sull'id di prima: lo dicono i due avvii dopo la migrazione (era `DA-FARE.md` §90, chiusa il 12/11). **Il 14/11 V228 cancella i 35 ritirati** dal file e dal database (Luca: *«Sì, cancellali»*, DECISIONI 2026-11-14 (2)) |
> | i cookie del «ricordami» e del tema, una chiave del browser | **fatto**: `myono-remember`, `myono_look`, `myonoSeen`. **I due cookie di prima, `‹nome-di-prima›-remember` e `‹nome-di-prima›_look`, si leggono ancora** e si sostituiscono al primo passaggio, finché c'è la build 55 (`DA-FARE.md` §89) |
> | marcatore `‹NomeDiPrima›App/1`, plugin `‹NomeDiPrima›Health` | **fatto**: la build nuova dice `MyonoApp/1` e `MyonoHealth`. **Server e pagine accettano ancora i nomi di prima** finché c'è la build 55 (`DA-FARE.md` §89) |
> | *namespace* del plugin della salute | **fatto** nel progetto `mobile/`: `app.myono.health`, `@myono/health`; arriva sui telefoni con la build nuova. La build 55 ha ancora `app.‹nome-di-prima›.health`/`@‹nome-di-prima›/health`. Non compilato qui: lo compila il workflow `mobile` |
> | variabili e segreti `‹NOME_DI_PRIMA›_*` dei workflow | **sul ramo `mobile-myono`** (22/11): i workflow leggono `MYONO_*`; i segreti si ricreano con il nome nuovo, GitHub non ne rinomina uno (`DA-FARE.md` §89) |
> | progetto e servizio Railway | **fatto** da Luca il 12/11: tutti e due «Myono». Gli indirizzi interni (`koraei`, `timescaledb`) non sono cambiati |
> | nome del database dentro Postgres | **resta** (Luca, 12/11: *«Nome del db è ok»*): non si rinomina |
> | la casella di prima | **fatto** il 12/11: `info@myono.it`, la casella creata da Luca; informativa 1.28 e termini 1.3 (DECISIONI 2026-11-12 (7)). La casella vecchia non si legge più da nessuna parte dell'app (DECISIONI 2026-11-12 (8)); la sua chiusura su Aruba non è più un passo da seguire (Luca, 13/11: *«dimentica»*) |
> | l'account Instagram di prima dei tester | **fatto** il 12/11: `@myono_app`, l'account creato da Luca; è il valore di `TESTER_INSTAGRAM` quando la variabile non c'è (DECISIONI 2026-11-12 (8)) |
> | i documenti, i `CLAUDE.md` e le skill | **fatto** il 14/11, anche la storia, il registro dello scan, l'archivio e le citazioni; i deck e i file con il nome di prima nel nome hanno un nome nuovo |
> | le migrazioni già applicate, da V82 a V225 | **restano** com'erano, come storia (Luca, 14/11: *«lo storico può anche rimanere»*): Flyway controlla l'impronta di una migrazione applicata, e una riscritta non fa partire l'applicazione |
> | le conversazioni e le note scritte dagli atleti e dal coach | **restano**: sono dati loro (Luca: *«No, sono dati loro»*) |
> | *bundle id* e `applicationId` `app.‹nome-di-prima›.mobile`, con il progetto `mobile/` | **sul ramo `mobile-myono`** (22/11): `app.myono.mobile`; arriva sui telefoni con l'app nuova, dopo i passi di Luca su Apple e Google (`DA-FARE.md` §89) |

| Cosa | Perché lasciarlo |
|---|---|
| il pacchetto Java, la classe dell'applicazione, i nomi delle classi (circa 1.900 file fra codice e prove) | non lo vede nessuno. Rinominarlo è un lavoro meccanico, ma tocca tutti i file e va in conflitto con ogni ramo aperto: se mai, si fa quando non c'è altro lavoro in corso |
| il cookie `‹nome-di-prima›-remember` | rinominarlo fa uscire tutti dal «ricordami» |
| una chiave del browser (oggi `myonoSeen`) | rinominarla fa perdere a tutti quello che il browser ricorda |
| il marcatore `‹NomeDiPrima›App/1` nello *user agent* | il server riconosce l'app da lì (`NativeAppAdvice`). Se si cambia, il server deve accettare il vecchio e il nuovo finché tutte le app installate non sono aggiornate |
| il *bundle id* e l'`applicationId` `app.‹nome-di-prima›.mobile` | si vedono solo in App Store Connect. Cambiarli vuol dire un'app nuova: TestFlight da rifare, tester da reinvitare, permessi di Salute richiesti di nuovo |
| il plugin `‹NomeDiPrima›Health` / `@‹nome-di-prima›/health`, il *namespace* `app.‹nome-di-prima›.health` | interni all'app |
| le variabili `‹NOME_DI_PRIMA›_*` nei workflow e i segreti GitHub `‹NOME_DI_PRIMA›_KEYSTORE_*` | interni alla CI: rinominarli vuol dire rifare i segreti |
| il nome del database in `.env.example`, il servizio Railway, il repository `Koraei`, i nomi degli artefatti | non li vede nessuno fuori dal team |

### 3.3 I documenti

Il 04/11, 46 documenti nominavano il nome di prima. Si aggiornano quelli che descrivono il presente:
- `README.md`, cioè cos'è il prodotto;
- `OPERAZIONI.md`: il dominio, le variabili, i passi a mano;
- i file di `docs/prodotto/` dove nominano l'app o le sue schermate;
- il `CLAUDE.md` in radice (che si apriva con il nome di prima) e le skill: **fatto il 14/11**, in tutti i `CLAUDE.md` e in tutte le skill; resta il vecchio nome solo dove §3.2 lo tiene.

Il piano del 04/11 diceva di non riscrivere la storia: in `DECISIONI.md` una voce datata sul cambio di nome e le voci
vecchie com'erano, in `SPECIFICA.md` la nota `> **[vN]**`, in `SCAN-PRODUZIONE.md` niente. **Dal 14/11 non vale più**
(Luca: *«[il nome di prima] nella code base, nei documenti, non deve più apparire, deve essere solo myOno»*): il nome di prima esce
anche dalla storia, dal registro dello scan, dall'archivio e dalle citazioni. Le note `> **[vN]**` restano, con il testo
riscritto e i numeri com'erano.

---

## 4. L'ordine

1. **Il nome** (Luca): i controlli della §2, poi la decisione. Si decide anche se il coach nell'app prende il nome nuovo.
2. **Dominio, casella e marchio** (Luca): si compra il dominio, si apre una casella (`info@` del dominio nuovo) e si deposita il
   marchio.
3. **Il codice, in un rilascio solo** (io), su un ramo. Il merge si fa quando Luca lo dice. Dentro ci sono:
   - tutto quello della §3.1: testi, pagine, informative (la bozza la rilegge Luca), prompt, marchio grafico, manifest;
   - le icone in tutte le misure della §1, e l'app con il nome nuovo, i permessi, le icone e il dominio nuovo;
   - le prove e i documenti della §3.3.

   Il server risponde su tutti e due i domini. **Le app già installate caricano il dominio di prima** (`server.url`, `www.‹nome-di-prima›.it`) e il plugin della
   salute controlla quell'origine. Per questo il dominio di prima deve continuare a servire l'app così com'è, senza reindirizzare, finché
   tutti non hanno la build nuova.
4. **Railway**: si aggiunge il dominio personalizzato nuovo e si cambiano le variabili dell'indirizzo della privacy e del mittente
   delle email (le variabili le decide Luca: le cambio io con il suo via libera, o le cambia lui). Il dominio nuovo va abilitato
   anche dal fornitore delle email (SPF e DKIM), altrimenti le email finiscono nello spam. Poi il deploy.
5. **L'app** (Luca, con me):
   - una build nuova su TestFlight: il workflow `mobile.yml` con la casella «testflight», che lancio io se Luca lo autorizza;
   - in App Store Connect: il nome, il sottotitolo, gli indirizzi della privacy e del supporto, le catture. Lì l'icona arriva
     con la build;
   - Google Play, quando ci sarà.
6. **L'avviso** agli iscritti e ai tester: il testo lo scrivo io, l'invio lo fa Luca. Dice che il nome cambia, che non cambia
   niente dei dati e che l'app si aggiorna da TestFlight.
7. **Dopo qualche settimana**, quando le app vecchie non ci sono più, il dominio di prima reindirizza a quello nuovo. Il dominio vecchio
   resta registrato almeno un anno, perché i link condivisi e le email vecchie continuino ad arrivare.

---

## 5. Chi fa cosa

**Luca, a mano:**
- la decisione sul nome e i controlli della §2;
- il deposito del marchio;
- l'acquisto del dominio, il DNS e la casella email;
- in Railway: il dominio personalizzato e le variabili. Le cambia lui, o mi dà il via libera;
- in App Store Connect: il nome, i testi, gli indirizzi, le catture, e l'eventuale revisione Apple;
- l'invio dell'avviso agli iscritti e ai tester;
- i profili social.

**Io:**
- tutto quello che sta nel repository: testi, pagine, prompt, informative in bozza, marchio grafico, manifest, app, prove e
  documenti, in un rilascio solo come al passo 3;
- le icone e la favicon in tutti i formati degli store e del sito, partendo dai file della §1;
- i controlli: la suite intera, le catture delle pagine con il nome nuovo, l'app nel simulatore del banco;
- con il via libera di Luca: le variabili su Railway, il deploy, il workflow di TestFlight;
- le bozze dell'avviso, dei testi per App Store Connect e del post che annuncia il nome.
