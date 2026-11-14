# Sincronizzazione automatica senza aggregatore a pagamento

> **Archivio — fotografia del 13/09/2026, non aggiornata, e superata.** Consigliava di partire da
> Strava, che dal 23/09 è deciso di togliere. Lo stato vero è in `docs/lavoro/DA-FARE.md` §15 (togliere
> Strava) e in `docs/prodotto/APP-MOBILE.md` (la salute letta dal telefono).

Myono non ha bisogno di un servizio come Terra per iniziare. La strada più
semplice è integrare **un provider alla volta**, partendo da Strava, e mantenere
il parser `.FIT` come sorgente più completa e come fallback. Questa nota descrive
un'architettura realizzabile senza costi per chiamata; non promette però che ogni
vendor accetti automaticamente una nuova applicazione o mantenga invariati
limiti e condizioni.

> **Stato attuale:** la prima vertical slice è implementata: OAuth, import degli
> ultimi 30 giorni, webhook per le nuove attività, refresh dei token,
> «Sincronizza ora» e disconnessione.
>
> Le due metà si attivano separatamente. **Collegamento + «Sincronizza ora»**
> richiedono `STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET` e
> `STRAVA_TOKEN_ENCRYPTION_KEY`. **L'import automatico** richiede in più
> `STRAVA_WEBHOOK_VERIFY_TOKEN` e `APP_PUBLIC_BASE_URL`, e la subscription si
> può registrare solo quando l'applicazione è già online: legare le due metà a un
> unico flag avrebbe reso la prima dipendente dalla seconda. Senza credenziali la
> card dice «non configurato» e resta l'upload `.FIT`.
>
> L'id della subscription non è una variabile d'ambiente: l'applicazione lo
> scopre all'avvio e lo scrive nella tabella `strava_subscription`, così sopravvive
> ai riavvii. La riconciliazione con Strava avviene **una volta per avvio**, senza
> polling, e il valore memorizzato cambia solo alla prima registrazione o quando
> l'indirizzo pubblico cambia e obbliga a crearne una nuova.
>
> **Disconnessione:** revoca il token su Strava, cancella le attività importate da
> Strava, i loro eventi webhook e la connessione. È distruttiva e la card lo dice
> prima, con conferma esplicita. Lo richiede l'API Agreement: cancellare tutti i
> dati dell'utente quando revoca l'accesso all'applicazione. I `.FIT` caricati a
> mano non vengono toccati.
>
> **Eventi gestiti:** `activity/create` importa, `activity/update` sostituisce,
> `activity/delete` cancella la nostra copia, `athlete/update` con
> `authorized=false` fa esattamente quello che fa il pulsante Disconnetti.
> Cancellazioni e revoche vengono applicate subito e in locale, non accodate:
> accodarle significherebbe poterle perdere quando la coda è piena, e una
> cancellazione persa non la recupera nessuna sincronizzazione successiva.
>
> **Resta scoperto un punto:** le Brand Guidelines richiedono il **logo** Strava,
> non solo il testo. Il credito «Powered by Strava» e i link all'account e alla
> singola attività ci sono, ma l'immagine ufficiale va scaricata dal brand kit di
> Strava e messa in `static/img/`. Finché non c'è, l'attribuzione è parziale.
>
> Riconciliazione giornaliera resta un'evoluzione successiva; l'upload `.FIT`
> continua a essere disponibile e
> resta la sorgente più fedele — Strava non restituisce il file originale né i
> campioni secondo per secondo, quindi un'attività importata da Strava ha il
> riepilogo e il carico ma non il grafico.

## Scelta consigliata

1. **Strava come prima integrazione.** OAuth evita di chiedere o conservare la
   password dell'atleta. I webhook notificano una nuova attività; una richiesta
   esplicita dell'utente può avviare la riconciliazione delle attività recenti.
   È la soluzione con il miglior rapporto fra copertura e lavoro iniziale.
2. **Upload `.FIT` sempre disponibile.** I dati restituiti da un provider possono
   essere meno ricchi del file originale (per esempio dinamiche di corsa o alcuni
   campioni). Il file continua quindi a essere il percorso per lo storico e per
   la massima fedeltà.
3. **Garmin ufficiale in seguito.** Si integra soltanto attraverso il programma
   developer e i permessi ufficiali. Automazioni che effettuano login al posto
   dell'utente sono fragili, espongono credenziali e possono violare i termini
   del servizio: non sono una base adatta a un prodotto.
4. **Health Connect richiede un'app Android.** Un server non può leggere da solo
   il database locale del telefono. Un piccolo companion Android può in futuro
   leggere, con consenso, e inviare a Myono un formato normalizzato.

“Gratis” qui significa niente aggregatore e niente costo per singola sync. Restano
hosting, manutenzione, revisione delle applicazioni e limiti API del provider.
Prima di pubblicare occorre ricontrollare documentazione, condizioni e quote
aggiornate di ciascun provider.

## Risposte brevi: account, identificazione e costi

### L'atleta deve avere Strava?

**Sì, per usare il connettore Strava.** Ogni atleta crea o possiede un account
Strava e, da Myono, preme «Connetti Strava». L'OAuth di Strava gli mostra i
permessi richiesti; dopo il consenso Myono riceve l'id numerico dell'atleta e i
token relativi a quella sola autorizzazione. Non serve invece Strava per
continuare a caricare manualmente un file `.FIT`.

Un account Myono non va mai abbinato a Strava per nome o email. Nel callback
OAuth autenticato si salva la relazione:

```text
utente Myono 42 <-> provider=strava, provider_user_id=12345678
```

La relazione deve essere unica per `(provider, provider_user_id)`: lo stesso
account Strava non può essere collegato per errore a due utenti Myono.

### Come si sa per chi importare?

Il webhook Strava **manda l'id dell'atleta**, nel campo `owner_id`; non manda
l'id interno di Myono e non deve farlo. Per esempio, in forma abbreviata:

```json
{
  "object_type": "activity",
  "object_id": 987654321,
  "aspect_type": "create",
  "owner_id": 12345678,
  "subscription_id": 456,
  "event_time": 1710000000
}
```

Il worker cerca `provider_connections` con `provider = 'strava'` e
`provider_user_id = owner_id`, quindi ottiene sia l'utente Myono destinatario
sia il token con cui leggere `object_id`. Se la connessione non esiste o è stata
revocata, l'evento non viene importato e non si prova a indovinare l'utente.

Questo funziona solo perché l'associazione è stata registrata durante OAuth,
prima dell'arrivo del webhook. `owner_id` è un identificatore Strava usato come
chiave di lookup, **non** un `user_id` Myono accettato dal chiamante.

### Strava si paga?

Per questa architettura non è previsto un prezzo per chiamata API né è
necessario che l'atleta acquisti un abbonamento Strava: l'integrazione usa il
programma API di Strava. «Gratis» non significa però accesso illimitato o
garantito: l'applicazione va registrata, è soggetta a rate limit, capacità di
atleti, termini del provider ed eventuale revisione prima di poter crescere.
Myono sostiene comunque hosting, storage, worker e manutenzione. Quote, termini
e disponibilità possono cambiare, quindi vanno verificati sulla documentazione
ufficiale prima del rilascio, senza promettere nel prodotto che il servizio sarà
gratis per sempre.

Riferimenti da ricontrollare durante l'implementazione:
[OAuth](https://developers.strava.com/docs/authentication/),
[webhook ed esempio di payload](https://developers.strava.com/docs/webhooks/) e
[rate limit](https://developers.strava.com/docs/rate-limits/).

### La sincronizzazione importa un file FIT?

**No.** Il connettore recupera dall'API Strava l'attività e i dati che Strava
rende disponibili, poi li converte nel modello interno di Myono. Non scarica il
file `.FIT` originale e non deve fingere che la risposta Strava abbia la stessa
completezza: alcuni campioni o metriche del dispositivo potrebbero mancare.

Upload FIT e sync Strava sono quindi due ingressi distinti che convergono nello
stesso servizio di importazione:

```text
upload manuale .FIT -> parser FIT ---------\
                                            -> ActivityService -> attività
API Strava ----------> mapper Strava ------/
```

La deduplica per utente, sorgente e id esterno evita i duplicati all'interno
della sorgente Strava. Per riconoscere con certezza che un upload FIT e
un'attività Strava rappresentino lo stesso allenamento serve invece una regola
di correlazione separata; finché non è implementata, l'interfaccia non deve
promettere una deduplica perfetta fra le due sorgenti.

### Ogni quanto ci chiama Strava?

Il webhook non è un polling periodico: Strava chiama Myono quando si verifica un
evento relativo a un atleta collegato, per esempio creazione, modifica o
cancellazione di un'attività. Quindi possono arrivare zero chiamate per giorni
oppure più chiamate ravvicinate; non esiste un intervallo fisso configurabile da
Myono. La consegna può essere duplicata, ritardata o ritentata, perciò il webhook
non sostituisce la riconciliazione.

Configurazione attuale e prossimo passo:

| meccanismo | frequenza | scopo |
|---|---:|---|
| webhook | a ogni evento inviato da Strava | aggiornamento quasi in tempo reale |
| riconciliazione automatica | non ancora implementata; prevista una volta al giorno con jitter | recuperare eventi persi |
| «Sincronizza ora» | su richiesta, massimo 4 volte al giorno e con cooldown di 15 minuti | dare controllo all'utente |

Il job giornaliero va distribuito nel tempo (`jitter`) e non avviato per tutti
gli utenti alla stessa ora, altrimenti consuma la quota API in un picco unico.

### Quante volte può premere «Sincronizza ora»?

La proposta iniziale è **al massimo quattro nuove sync al giorno per connessione
Strava**, distanziate da almeno **15 minuti**. L'utente può premere anche più
spesso, ma durante il cooldown, dopo il limite giornaliero o mentre esiste un job
attivo il server non effettua nuove chiamate a Strava: restituisce lo stato del
job esistente oppure l'istante del prossimo tentativo consentito. Quattro è una
policy prudenziale di Myono, non un limite imposto all'account dell'atleta da
Strava, e va resa configurabile. Se l'applicazione si avvicina alla propria quota
API condivisa, Myono deve sospendere anche tentativi altrimenti consentiti e
mostrare quando sarà possibile riprovare.

Il limite deve essere applicato lato server usando l'utente autenticato e la
connessione salvata, non un `userId` inviato dal browser. Webhook e
riconciliazione automatica non consumano il cooldown manuale, ma condividono il
budget API complessivo e la stessa deduplica.

## Flusso push: «il provider chiama noi»

```text
provider -> POST /webhooks/strava -> valida schema/subscription
         -> salva evento grezzo (deduplica) -> risponde subito 2xx
         -> worker recupera i dettagli -> normalizza -> ActivityService
```

L'endpoint webhook deve fare pochissimo prima di rispondere. Recupero remoto,
parsing e scrittura della telemetria avvengono in background: un provider può
ritentare e può consegnare due volte lo stesso evento. Il payload Strava non ha
un `event_id`; si può deduplicare la consegna con una chiave o hash stabile di
`(subscription_id, owner_id, object_type, object_id, aspect_type, event_time)`.
La chiave già esistente `(user_id, source, external_id)` resta la protezione
definitiva contro due copie della stessa attività.

Strava non invia l'email nel webhook. Il suo `owner_id` viene trattato come
`provider_user_id` e risolto soltanto tramite la connessione OAuth
precedentemente autorizzata. La verifica iniziale della subscription usa il
verify token; per gli eventi ricevuti si controllano subscription e forma del
payload e si recuperano i dati autorevoli dall'API, senza assumere una firma del
payload che Strava non documenta.

L'endpoint deve quindi restare pubblico: non è possibile garantire che sia stato
chiamato *solo* da Strava. `subscription_id` è un controllo di routing, non un
segreto né un'autenticazione. La vertical slice limita globalmente le richieste,
ignora gli `owner_id` senza una connessione OAuth, deduplica gli eventi e, dopo
il fetch autenticato, verifica che il proprietario dell'attività coincida con
l'atleta collegato prima di importare. Queste difese rendono innocuo un payload
inventato, pur senza attribuire al webhook una prova crittografica inesistente.

## Flusso pull: pulsante «Sincronizza ora»

```text
browser -> POST /connections/strava/sync
        -> crea un sync job e risponde (non attende Strava)
worker  -> elenca da last_cursor con una piccola sovrapposizione temporale
        -> accoda ogni attività non vista -> aggiorna cursor e last_synced_at
```

Il pulsante non deve chiamare direttamente l'API esterna nel thread HTTP. Va
applicato un cooldown per connessione (inizialmente 15 minuti) e un massimo
giornaliero (inizialmente quattro); due click
ravvicinati devono restituire lo stesso job attivo. La sovrapposizione della
finestra e la deduplica rendono innocui cursori imprecisi, webhook persi e retry.
La futura riconciliazione schedulata giornaliera userà lo stesso identico comando.

## Modello dati minimo

`provider_connections`

| campo | scopo |
|---|---|
| `id`, `user_id`, `provider` | proprietà della connessione |
| `provider_user_id` | associazione webhook sicura, unica per provider |
| `access_token_ciphertext`, `refresh_token_ciphertext` | token cifrati, mai in log |
| `token_expires_at` | refresh prima della chiamata |
| `sync_cursor`, `last_synced_at` | riconciliazione incrementale |
| `status`, `last_error` | stato leggibile dalla UI |

`provider_events`

| campo | scopo |
|---|---|
| `provider`, `dedup_key` | chiave/hash stabile di idempotenza della consegna |
| `provider_user_id`, `external_activity_id` | routing e deduplica attività |
| `event_type`, `received_at` | tipo e momento di ricezione |

La vertical slice conserva soltanto la chiave e i riferimenti minimi, non il
payload grezzo. Stato, tentativi e retry durevole potranno essere aggiunti con la
riconciliazione schedulata; oggi il lavoro viene consegnato all'executor
esistente e un deploy può interrompere un evento in corso.

I token vanno cifrati con AES-GCM usando una chiave esterna al database; OAuth
`state` va generato casualmente, legato alla sessione e consumato una volta sola.
Il segreto webhook, i token e l'intero payload non devono apparire nei log.

## Confine del codice

Per non legare il dominio a Strava, il connettore espone un contratto piccolo:

```java
interface ActivityProvider {
    ProviderToken exchangeCode(String code);
    ProviderToken refresh(ProviderToken token);
    List<ProviderActivity> activitiesSince(ProviderToken token, Instant since);
    ProviderActivity activity(ProviderToken token, String externalId);
}
```

`ProviderActivity` viene trasformata in `NewActivity` e passa da
`ActivityService`, come oggi fa l'importatore FIT. Controller e worker non
scrivono direttamente nelle tabelle delle attività. Il client HTTP deve avere
timeout brevi e retry soltanto per errori transitori, rispettando `Retry-After`.

## Piano incrementale

### 1. Vertical slice Strava

- migrazioni per connessioni, eventi e sync job;
- connect/callback/disconnect OAuth;
- webhook verificato, idempotente e con risposta immediata;
- worker di normalizzazione e import;
- «Sincronizza ora», stato e ultimo aggiornamento nella pagina import;
- test di isolamento fra utenti, callback `state`, duplicati e refresh token.

### 2. Riconciliazione e operatività

- sync giornaliera con jitter e backoff;
- metriche su eventi ricevuti, lag, errori e quota residua;
- cancellazione connessione che revoca il token e rimuove i segreti;
- retention breve dei payload webhook e inclusione nell'export GDPR.

### 3. Seconda sorgente

Aggiungere Garmin ufficiale o un companion Health Connect soltanto dopo aver
misurato quali metriche Strava non fornisce. Il contratto resta uguale; cambiano
OAuth/webhook e il mapper verso `ProviderActivity`.

## Cosa non fare

- non conservare username/password Garmin né simulare il login del browser;
- non accettare un `userId` dal webhook o dal comando di sync;
- non fare fetch di URL ricevuti nel payload (rischio SSRF);
- non considerare i webhook esattamente-once;
- non cancellare subito l'import FIT: è sia fallback sia sorgente più fedele;
- non costruire subito un aggregatore universale: il costo di mantenimento si
  sposta dal fornitore al team e annulla rapidamente il vantaggio economico.
