# Bozza: Myono per i personal trainer (B2B)

> **Stato: bozza da affinare (26/11).** Non è deciso niente oltre a quello segnato **Deciso da Luca**; il resto è una proposta di
> Claude da discutere. Non c'è codice: questo file è il punto da cui ripartire, in ogni sessione. Quando una parte diventa una
> decisione, il perché va in `docs/DECISIONI.md`; quando diventa lavoro approvato, in `docs/lavoro/DA-FARE.md`.
> Le regole degli store, i prezzi di mercato e le norme citate sono da verificare nella forma di oggi, con un legale.

## 0. Da dove nasce

Luca, 26/11: *«sto prendendo dei personal trainer, testeranno l'app e dobbiamo fare in modo che il personal trainer abbia una
dashboard unica da cui può vedere tutti i suoi atleti registrati all'app. Ovviamente ogni atleta deve dare il consenso per mostrare
i propri dati a noi e anche al suo personal trainer, e può scegliere quali dati mostrare»*; e il trainer *«deve poter creare,
sempre con l'aiuto nostro [...] i piani di allenamento in base alle indicazioni che dà il personal trainer, che ha ricevuto a sua
volta dall'atleta [...] approvarli o modificarli, e anche può creare schede a mano, creare schede con Myono, con l'IA, e poi
modificarle o approvarle e mandarle ai singoli atleti suoi»*.

Le domande aperte quel giorno: come strutturarlo; i limiti di spesa dell'AI e quanto farlo pagare perché sia sostenibile; l'app
gratis sugli store con l'abbonamento sul web o a contratto, per non pagare le commissioni degli store; e se si possono registrare
utenti dai 16 anni.

## 1. I ruoli e il collegamento

- **Il ruolo «Trainer»**: lo stesso account Myono, con in più la **dashboard sul web** (pensata per il computer, usabile dal
  telefono). Un trainer può allenarsi con l'app come atleta. Più avanti, se serve, uno **«Studio»**: più trainer sotto un contratto.
- **Il collegamento lo chiede il trainer e lo conferma l'atleta.** Il trainer manda un invito (link o codice); l'atleta lo accetta
  dall'app e sceglie cosa condividere. Finché non accetta, il trainer non vede niente - nemmeno che l'account esiste. L'atleta
  chiude il collegamento quando vuole, e da quel momento il trainer non vede più niente.
- **Un atleta, un trainer alla volta** (proposta: due trainer che scrivono piani sullo stesso calendario si contraddicono).

## 2. Cosa vede il trainer, e il consenso

**Deciso da Luca (26/11)**: il trainer vede i valori **graficati come in app**, e **lo storico di tutto come lo vede l'atleta oggi**,
dentro alle categorie che l'atleta ha aperto. Le chat con il coach non si vedono mai nel testo, ma il trainer vede le osservazioni che
il coach ne ricava; le analisi solo se l'atleta lo sceglie; i referti mai.

| Categoria | Per default | L'atleta può aprirla al trainer? |
|---|---|---|
| Allenamenti, schede, piani, calendario | aperta | sì |
| Check-up e condizione | aperta | sì |
| Dolori e infortuni (senza i referti collegati) | aperta | sì |
| Peso e misure | chiusa | sì |
| Alimentazione (pasti, obiettivi, piano alimentare) | chiusa | sì |
| Dati del telefono (passi, sonno, battito, attive) | chiusa | sì |
| Foto del corpo | chiusa | sì |
| Osservazioni del coach (le note) | **aperta** | sì, e le toglie anche una per una |
| Analisi (i valori e i loro grafici) | **chiusa** | **sì, con un consenso suo** |
| **Testo delle chat con il coach** | **chiusa** | **no, mai** |
| **Referti** | **chiusa** | **no, mai**: se vuole, li manda lui al trainer per conto suo |

I default delle prime sette righe sono una proposta; le ultime quattro sono di Luca.

- **Il consenso è per categoria, si toglie in ogni momento, e resta scritto**: ogni sì e ogni no con la data, la versione del testo e
  la categoria, come i consensi della salute di oggi. Sono dati sanitari (art. 9 GDPR): un consenso esplicito, separato da quello per
  usare Myono.
- **L'atleta vede quello che vede il trainer**: una pagina «Cosa vede il mio trainer», con le stesse viste in sola lettura.
- **Delle analisi arrivano i valori, non il file**: la foto o il PDF caricato non si tengono (si leggono e si buttano), quindi al
  trainer arrivano i valori con il loro andamento, come nell'app.

### 2.1 Le tre strade da cui un dato chiuso esce lo stesso, e come si chiudono

1. **Le osservazioni possono ripetere quello che è chiuso.** Il coach scrive le note da tutto quello che sa: una può parlare di un
   referto («lesione al menisco vista nella risonanza»), di un'analisi, di un farmaco (le note che l'atleta rilegge tengono i nomi
   dei farmaci, di proposito). Quindi **ogni nota sa da dove viene**: una nata da un referto non si mostra mai al trainer, una nata da
   un'analisi solo con le analisi aperte, una nata da una categoria chiusa (il peso, il cibo) solo con quella aperta; e al trainer non
   arriva il nome di un farmaco. Le note di oggi, senza l'origine, si rileggono una volta e si etichettano, o restano chiuse.
2. **Le bozze che Myono scrive per il trainer.** Il modello che scrive un piano legge il ritratto dell'atleta: con i referti dentro, la
   bozza li cita («evito gli affondi per la lesione al menisco»). Per una bozza chiesta dal trainer **il modello riceve solo le
   categorie aperte al trainer**. Il prezzo: un piano scritto senza i referti può essere meno prudente. Il coach AI dell'atleta
   continua a usarli per lui, e al trainer può arrivare una riga neutra scritta da Java - «l'atleta ha un infortunio aperto al
   ginocchio», se dolori e infortuni sono aperti - senza dire da dove viene.
3. **La pagina dell'infortunio ha i referti collegati**: nella vista del trainer l'infortunio c'è, i referti no, e nemmeno il loro
   numero («2 referti» dice qualcosa).

## 3. La dashboard del trainer

- **L'elenco degli atleti**, una riga ciascuno: la condizione, l'aderenza della settimana (sedute fatte su previste), l'ultimo
  allenamento, e gli avvisi - un dolore nuovo, giorni senza allenarsi, un carico che sale troppo in fretta, un check-up in calo.
  Tutto calcolato da Java, già oggi: costa zero AI.
- **La pagina del singolo atleta**: le stesse viste e gli stessi grafici dell'app, con tutto lo storico, in sola lettura, solo per le
  categorie aperte.
- **Un riassunto settimanale per atleta**, scritto dal modello su dati preparati da Java: l'unica parte della dashboard che costa.

## 4. I piani e le schede: la bozza del trainer

1. Il trainer scrive le indicazioni - obiettivo, giorni, vincoli, quello che gli ha detto l'atleta - con le domande di «Nuovo piano».
2. Myono genera il piano o la scheda con il motore che c'è: Java imposta (`PlanWriter`, `GymSkeleton`), il modello sceglie.
3. Il risultato è una **bozza**, che l'atleta non vede. Il trainer la modifica con l'editor e il catalogo con i filtri, e la approva.
4. **Mandata**, l'atleta la riceve (con una notifica, quando ci saranno, DA-FARE §101) e la trova nel calendario e nelle schede.

- **La libreria del trainer**: schede fatte a mano, con il catalogo o con Myono, salvate e mandate a più atleti in un colpo; ognuno
  riceve la sua copia, con i suoi carichi dell'ultima volta.
- **Chi comanda sul piano** (da decidere): oggi il coach AI riorganizza la settimana dell'atleta. Proposta: il piano del trainer
  prevale; le proposte del coach AI che lo cambiano vanno al trainer da approvare, oppure all'atleta con «avvisa il trainer», con
  un'impostazione per atleta.
- **Ogni versione resta**: si vede cosa ha cambiato chi, e quando.

## 5. I costi dell'AI e i tetti

- **I tetti di oggi**: il Pro ha 1,00 € al mese di spesa AI per atleta, che DA-FARE §107 porta a 2,50 €. È il tetto, non la spesa:
  la media vera si misura (`MonthlySpend`).
- **Due voci separate**:
  - **l'atleta di un trainer** ha le funzioni del Pro con un tetto suo, più basso (proposta: 1,50 € al mese): chi ha un trainer parla
    meno con il coach AI;
  - **il trainer ha una cassa sua** per le bozze e i riassunti, in proporzione ai posti che paga (proposta: 0,20-0,30 € al mese per
    atleta, messi in comune). Così venti bozze per un atleta non consumano le domande di quell'atleta.
- **Ordine di grandezza**: una bozza di piano o di scheda costa pochi centesimi, il riassunto settimanale circa un centesimo per
  atleta; la dashboard la fa Java.
- **Nel codice**: una corsia nuova in `AiBudgetGuard` con il tetto mensile in euro del trainer, sullo stesso registro di tutte le
  chiamate, così il tetto della piattaforma vale anche per i trainer; il tetto nuovo in `docs/prodotto/LIMITI.md`.

## 6. Il prezzo

Riferimento, da verificare: i prodotti per trainer (Trainerize, TrueCoach, Everfit e simili) vanno da 10-20 $ al mese per pochi
clienti a 100-250 $ per molti, quasi sempre a scaglioni sul numero di atleti.

| Piano | Atleti | Prezzo al mese, IVA esclusa | Costo AI massimo (1,50 € + 0,30 € ad atleta) |
|---|---|---|---|
| Starter | fino a 5 | 29 € | 9 € |
| Pro | fino a 15 | 59 € | 27 € |
| Studio | fino a 40 | 129 € | 72 € |
| Oltre | ogni atleta in più | 3-4 € | 1,80 € |

- Il costo AI della tabella è il caso peggiore (ogni atleta al tetto); la media vera sarà una frazione, da misurare. Si aggiungono i
  server (pochi centesimi ad atleta) e Stripe (circa 1,5% + 0,25 € a pagamento in Europa).
- **Fatturato come B2B**, a chi ha partita IVA.
- **La prova con i trainer**: gratis per due o tre mesi, in cambio dei riscontri, misurando la spesa vera per atleta e quante bozze fa
  un trainer. Il prezzo definitivo si fissa su quei numeri.
- **Una strada in più**: il trainer include Myono nel prezzo che fa pagare ai suoi atleti - per l'atleta è gratis, il trainer paga
  noi. È anche la più semplice con gli store (§7).

## 7. App gratis sugli store, pagamento sul web o a contratto

- **Il principio**: l'app sugli store è gratuita e dentro non si vende niente; l'abbonamento si paga sul web (Stripe) o con un
  contratto.
- **Il trainer** paga sul web o a contratto, e la sua dashboard è sul web: con gli store non c'entra.
- **L'atleta di un trainer** apre l'app, entra, e trova le funzioni attive perché le paga qualcun altro, fuori dall'app. Molte app
  funzionano così (si entra con un account pagato altrove), con dei vincoli da verificare oggi:
  - fuori dagli Stati Uniti e dall'UE l'app non mostra prezzi né rimandi a un acquisto esterno;
  - negli Stati Uniti, dopo la causa Epic contro Apple (2025), i collegamenti a un acquisto sul web sono permessi;
  - nell'UE, con il DMA, i collegamenti sono permessi con le condizioni e le commissioni di Apple;
  - Google ha regole parallele (Play Billing per i contenuti digitali, i programmi per le offerte esterne nello Spazio economico
    europeo e negli Stati Uniti).
- **L'atleta che vuole il Pro da solo** è il caso a rischio: si compra solo sul web, l'app non ne parla, e resta usabile con il piano
  gratuito. Il rischio concreto è una revisione respinta (regole 3.1.1 e 3.1.3 di Apple, nella versione di oggi).
- Oggi i pagamenti in Myono non sono attivi («Payments and subscriptions are placeholders»): c'è il tempo di deciderlo bene.

## 8. Gli utenti dai 16 anni

- **Si può fare, ed è la soglia prudente in Europa**: l'art. 8 GDPR lascia a ogni Paese l'età del consenso ai servizi online fra 13 e
  16 anni; l'Italia l'ha fissata a 14 (art. 2-quinquies del Codice privacy). Sedici copre il Paese più severo.
- **I pagamenti**: un minorenne non firma un abbonamento. A 16-17 anni il Pro lo paga un genitore, arriva dal trainer, o non c'è.
- **L'informativa** in una versione breve, scritta per loro (considerando 38 e 58 GDPR).
- **Impostazioni più strette per default**: niente marketing, foto del corpo spente, niente condiviso con il trainer finché l'atleta
  non lo sceglie.
- **Il coach AI**: le decisioni automatiche non dovrebbero riguardare i minori (considerando 71). Le nostre sono proposte che
  l'atleta accetta, ma sotto i 18 anni niente obiettivi di peso e prudenza in più su peso e alimentazione.
- **La valutazione d'impatto** (DPIA): con dati sanitari di minori serve, o si aggiorna quella che c'è.
- **L'età**: alla registrazione la data di nascita (oggi si chiede l'età); sotto i 16 la registrazione si ferma con una frase
  gentile. Le valutazioni d'età degli store da allineare; alcuni Stati americani hanno leggi nuove sulla verifica dell'età negli
  store, da guardare se si apre lì.
- **Il trainer con un atleta minorenne**: il consenso alla condivisione lo dà l'atleta (in Italia sopra i 14 anni può); per prudenza
  il genitore informato, con una conferma per email. Da decidere con il legale.

## 9. Quello che cambia nel codice, e la regola che non si rompe

La regola di oggi è **«ogni atleta vede solo i suoi dati»**, con la proprietà dentro ogni query (`findByIdAndUserId`). Il trainer è la
prima eccezione, e va scritta come tale:

- **un cancello solo** (una classe, per esempio `TrainerAccess`) che controlla **dentro la query** il collegamento attivo e la
  categoria aperta; nessuna pagina del trainer legge un repository senza passare da lì;
- **le chiavi della cache** nominano chi guarda, non solo l'atleta (`CacheKeyTenantTest` da estendere);
- **le prove** che vanno rosse se una pagina del trainer legge senza il cancello, se una categoria chiusa arriva in una vista, o se un
  collegamento chiuso lascia passare qualcosa;
- i ruoli e le funzioni dei piani passano da `AthletePlans` e `PlanFeatures`; la corsia della spesa da `AiBudgetGuard`; il prompt
  della bozza da `AthletePortrait`, con le sole categorie aperte.

## 10. Le valutazioni chieste il 26/11

Luca ha chiesto tre valutazioni indipendenti di questa bozza: un esperto legale di applicazioni per il fitness e la salute, un
esperto di product design, un esperto di sicurezza informatica. I loro consigli si riportano qui sotto quando arrivano, come
proposte da discutere, non come decisioni.
