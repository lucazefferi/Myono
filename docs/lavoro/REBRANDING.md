# Rebranding: da «Hybrx» a «myono» — il piano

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
di lasciarli: da oggi vale la sua colonna «Stato», e resta com'è solo il *bundle id* `app.hybrx.mobile`, perché cambiarlo
vuol dire un'app nuova e certificati nuovi (DECISIONI 2026-11-12 (1)). Fatti il 12/11: il pacchetto Java (`app.myono`,
`MyonoApplication`, `pom.xml`) e la notifica Android della corsa, che diceva ancora «Hybrx · Corsa in corso». Il dominio
`www.myono.it` è già agganciato al servizio su Railway accanto a `www.hybrx.it` (letto da Railway il 12/11); dal 12/11 il
server li accetta tutti e due e la build nuova dell'app apre `www.myono.it`. **Provato da Luca il 12/11, con la v1.12.7 in
produzione: su `www.myono.it` si accede.** Resta la build dell'app dal workflow `mobile`.
Quello che segue è il piano com'era scritto il 04/11, e serve per i passi che mancano. Il perché del cambio: Hybrx ha problemi di SEO e tanti progetti simili (Luca, 03/11), e assomiglia al marchio HYROX
(`COMUNICAZIONE.md`, «Da decidere: il nome»). I conteggi della §3 sono del 04/11: chi riprende il lavoro li rifà con `git grep -i hybrx`.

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

## 3. Dove compare «Hybrx»

Il 04/11 il repository nomina Hybrx in circa 12.500 righe fuori da `docs/` e 786 righe in 46 documenti. Quasi tutte sono il nome del
pacchetto Java `app.hybrx`, che l'atleta non vede mai. Quello che conta si divide in tre.

### 3.1 Quello che l'atleta vede: si cambia

**Nelle frasi il nome si scrive «Myono», con la maiuscola** (Luca, 09/11: *«Myono m maiuscola nelle scritte di testo»*); il logo
resta il disegno minuscolo.

| Dove | Cosa | Note |
|---|---|---|
| `messages.properties`, `messages_it.properties` | circa 155 righe per lingua | il coach si chiama «Hybrx»: «Chiedi a Hybrx», «Hybrx sta scrivendo…», «Hybrx ti suggerisce…». Va deciso se il coach prende il nome nuovo o diventa «il coach» |
| 52 template in `templates/` | titoli delle pagine, `aria-label`, landing, onboarding, `fragments/brand.html` (il marchio della barra) | la landing nuova è unita al rebranding dal 09/11 (DECISIONI 2026-11-08 (9)): usa i pezzi dell'app, `brand :: mark`, la favicon rosa `favicon-myono-pink-32.png`, `icon-myono-192.png`, il passo «Installa Myono» del frammento comune e `footer.copyright`; i suoi doppioni (il logo, le due favicon, `brand :: myono`, `install.appName`, `landing.footer.copyright`) sono usciti |
| Informative e termini | `templates/legal/privacy-policy-it.html` e `-en`, `terms-it.html` e `-en` | il nome del servizio compare nel testo. Chi cambia il testo alza `UserAccount.POLICY_VERSION` (oggi 1.25). Chi ha già accettato non deve riaccettare: la versione si registra, non si richiede di nuovo. Ma un avviso agli iscritti va mandato (§4 passo 6). I segnaposto del titolare restano |
| I prompt del modello | `CoachPrompt`, `DashboardCommentService`, `GymCoachPrompt`, `MorningCheck`, `SecureCoachPrompt` | dicono *«You are Hybrx»*. `SecureCoachPrompt` decide chi dice di essere il modello quando gli si chiede. I blocchi hanno un'impronta e delle prove (`src/main/java/app/myono/service/CLAUDE.md`) |
| Il marchio grafico | `static/img/`: `hybrx-logo.svg`, `hybrx-mark-*.png`, `hybrx-story-*.png`, `icon-anello-192/512/maskable-512.png`, `favicon-anello-32.png`, `apple-touch-icon-anello.png`; `static/favicon.ico`; `static/manifest.json` (`name`, `short_name`) | le storie da condividere hanno in fondo `hybrx.it` (`story.foot.brand`, `story.js`) |
| L'app iOS e Android | `mobile/capacitor.config.json` e `mobile/scripts/configure.mjs` (`appName`, la pagina offline); `mobile/scripts/prepare.mjs` (i testi dei permessi, in italiano e in inglese: Salute, fotocamera, microfono, dettatura, posizione); `mobile/assets/` (`AppIcon-1024.png`, `android-icons/`), costruite da `tools/build-icons.py` | i testi dei permessi li legge chi revisiona l'app su Apple: il nome deve essere quello dell'app |
| Il dominio e gli indirizzi | `hybrx.it` in `application-prod.properties` (`app.public-base-url`), in `capacitor.config.json` (`server.url` e l'`origin` del plugin della salute), in `.github/workflows/ci.yml` e `mobile.yml` (`HYBRX_APP_URL`); `info@hybrx.it` in `SupportContactAdvice` e `application.properties` (`PRIVACY_EMAIL`) | §4 passo 3: il server risponde su tutti e due i domini finché le app vecchie esistono |
| Le prove | le prove che controllano un testo con il nome | cambiano con il testo, nello stesso commit |

### 3.2 Quello che non si vede: dal 12/11 si rinomina, tranne il bundle id

> **[12/11]** Il titolo era «consiglio di lasciarlo». Luca ha deciso di rinominare tutto quello che non chiede un'app nuova
> su TestFlight. La colonna di destra dice perché ogni nome era stato lasciato, cioè cosa costa cambiarlo: resta vera, ed è
> il motivo per cui tre di questi nomi si cambiano accettando anche il vecchio. Tre cose la build già installata le porta
> scritte dentro, e il server deve continuare a riconoscerle finché esistono build vecchie: l'indirizzo `www.hybrx.it`, il
> marcatore `HybrxApp/1`, il nome del plugin `HybrxHealth`.
>
> | Nome | Stato al 12/11 |
> |---|---|
> | pacchetto Java, `HybrxApplication`, `pom.xml` | **fatto**: `app.myono`, `MyonoApplication`, `app.myono:myono` |
> | l'indirizzo `www.hybrx.it` nel server, nell'app e nelle storie | **fatto**: il server accetta `www.myono.it` e `www.hybrx.it`, la build nuova apre `www.myono.it`; il vecchio resta finché ci sono build di prima |
> | nomi di classi, metodi, chiavi dei testi, funzioni JavaScript con «hybrx» | **fatto**: circa 530 nomi; quello che il browser tiene salvato si legge anche con il nome di prima |
> | la colonna `hybrx_wrote` | **resta** nel database (il campo Java è `myonoWrote`): rinominarla sono tre rilasci, per un nome che non vede nessuno |
> | gli id `hybrx_*` del catalogo esercizi (35) | **fatto** (Luca, 12/11): sono `own_…`, con il nome di prima; quelli vecchi restano nel file e nel database, ritirati; la migrazione V225 sposta le righe degli atleti (DECISIONI 2026-11-12 (2)). Nessuna riga è rimasta sull'id di prima: lo dicono i due avvii dopo la migrazione (era `DA-FARE.md` §90, chiusa il 12/11) |
> | cookie `hybrx-remember` e `hybrx_look`, chiave `hybrxSeen` | **fatto**: `myono-remember`, `myono_look`, `myonoSeen`; i due cookie di prima si leggono ancora e si sostituiscono al primo passaggio |
> | marcatore `HybrxApp/1`, plugin `HybrxHealth` | **fatto**: la build nuova dice `MyonoApp/1` e `MyonoHealth`; server e pagine accettano anche i nomi di prima finché ci sono build vecchie |
> | *namespace* `app.hybrx.health`, `@hybrx/health` | **fatto**: `app.myono.health`, `@myono/health`; arriva sui telefoni con la build nuova. Non compilato qui: lo compila il workflow `mobile` |
> | variabili e segreti `HYBRX_*` dei workflow | **restano** fino al cambio del bundle id (Luca, 12/11): GitHub non rinomina un segreto, va ricreato (`DA-FARE.md` §89) |
> | progetto e servizio Railway «Hybrx» | **fatto** da Luca il 12/11: tutti e due «Myono». Gli indirizzi interni (`koraei`, `timescaledb`) non sono cambiati |
> | nome del database dentro Postgres | **resta** (Luca, 12/11: *«Nome del db è ok»*): non si rinomina |
> | l'indirizzo `info@hybrx.it` | **fatto** il 12/11: `info@myono.it`, la casella creata da Luca; informativa 1.28 e termini 1.3 (DECISIONI 2026-11-12 (7)). La casella vecchia non si legge più da nessuna parte dell'app (DECISIONI 2026-11-12 (8)); la sua chiusura su Aruba non è più un passo da seguire (Luca, 13/11: *«dimentica»*) |
> | l'account Instagram `@hybrx` dei tester | **fatto** il 12/11: `@myono_app`, l'account creato da Luca; è il valore di `TESTER_INSTAGRAM` quando la variabile non c'è (DECISIONI 2026-11-12 (8)) |
> | *bundle id* e `applicationId` `app.hybrx.mobile` | **resta** |

| Cosa | Perché lasciarlo |
|---|---|
| il pacchetto Java `app.hybrx`, `HybrxApplication`, i nomi delle classi (circa 1.900 file fra codice e prove) | non lo vede nessuno. Rinominarlo è un lavoro meccanico, ma tocca tutti i file e va in conflitto con ogni ramo aperto: se mai, si fa quando non c'è altro lavoro in corso |
| il cookie `hybrx-remember` | rinominarlo fa uscire tutti dal «ricordami» |
| la chiave del browser `hybrxSeen` | rinominarla fa perdere a tutti quello che il browser ricorda |
| il marcatore `HybrxApp/1` nello *user agent* | il server riconosce l'app da lì (`NativeAppAdvice`). Se si cambia, il server deve accettare il vecchio e il nuovo finché tutte le app installate non sono aggiornate |
| il *bundle id* e l'`applicationId` `app.hybrx.mobile` | si vedono solo in App Store Connect. Cambiarli vuol dire un'app nuova: TestFlight da rifare, tester da reinvitare, permessi di Salute richiesti di nuovo |
| il plugin `HybrxHealth` / `@hybrx/health`, il *namespace* `app.hybrx.health` | interni all'app |
| le variabili `HYBRX_*` nei workflow e i segreti GitHub `HYBRX_KEYSTORE_*` | interni alla CI: rinominarli vuol dire rifare i segreti |
| il nome del database (`hybrx` in `.env.example`), il servizio Railway «Hybrx», il repository `Koraei`, i nomi degli artefatti | non li vede nessuno fuori dal team |

### 3.3 I documenti

46 documenti nominano Hybrx. Si aggiornano quelli che descrivono il presente:
- `README.md`, cioè cos'è il prodotto;
- `OPERAZIONI.md`: il dominio, le variabili, i passi a mano;
- i file di `docs/prodotto/` dove nominano l'app o le sue schermate;
- il `CLAUDE.md` in radice (*«Working on Hybrx»*) e le skill: **fatto il 14/11**, in tutti i `CLAUDE.md` e in tutte le skill; resta il vecchio nome solo dove §3.2 lo tiene.

Non si riscrive la storia. In `DECISIONI.md` si aggiunge una voce datata «Da Hybrx a myono» e le voci vecchie restano. In
`SPECIFICA.md` si lascia la nota `> **[vN]**`. In `SCAN-PRODUZIONE.md` non si tocca niente.

---

## 4. L'ordine

1. **Il nome** (Luca): i controlli della §2, poi la decisione. Si decide anche se il coach nell'app prende il nome nuovo.
2. **Dominio, casella e marchio** (Luca): si compra il dominio, si apre una casella (`info@` del dominio nuovo) e si deposita il
   marchio.
3. **Il codice, in un rilascio solo** (io), su un ramo. Il merge si fa quando Luca lo dice. Dentro ci sono:
   - tutto quello della §3.1: testi, pagine, informative (la bozza la rilegge Luca), prompt, marchio grafico, manifest;
   - le icone in tutte le misure della §1, e l'app con il nome nuovo, i permessi, le icone e il dominio nuovo;
   - le prove e i documenti della §3.3.

   Il server risponde su tutti e due i domini. **Le app già installate caricano `hybrx.it`** (`server.url`) e il plugin della
   salute controlla quell'origine. Per questo `hybrx.it` deve continuare a servire l'app così com'è, senza reindirizzare, finché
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
7. **Dopo qualche settimana**, quando le app vecchie non ci sono più, `hybrx.it` reindirizza al dominio nuovo. Il dominio vecchio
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
