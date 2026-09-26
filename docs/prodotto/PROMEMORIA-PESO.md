# Promemoria settimanale del peso

## Contratto funzionale

Nella pagina `/weight` l'atleta può selezionare qualsiasi combinazione di giorni da lunedì a
domenica. Nessun giorno selezionato disattiva il promemoria.

La Home mostra il collegamento rapido alla pesata soltanto quando:

1. il giorno corrente nel fuso dell'atleta è selezionato;
2. la riga `weight_entries` di quel giorno non esiste, oppure il suo `updated_at` non appartiene al
   giorno locale corrente.

Dopo la creazione o correzione della pesata, il collegamento scompare. Non viene memorizzato uno
stato “dismissed”: il prossimo giorno selezionato fa ricomparire automaticamente il promemoria.

## Persistenza e sicurezza

- `users.weight_reminder_days_mask` usa sette bit stabili, da lunedì a domenica; il vincolo SQL
  accetta soltanto valori tra 0 e 127.
- `weight_entries.updated_at` identifica l'ultima creazione o correzione della pesata. Una modifica
  generica del profilo non può quindi chiudere il promemoria.
- Identità e data non arrivano dal form: il controller usa l'utente autenticato e `AthleteClock`.
- Le checkbox inviano enum non tradotti (`MONDAY`, `FRIDAY`); le etichette IT/EN sono solo testo UI.
- `V63` estende lo schema senza modificare le migrazioni Flyway già applicate.

## UX

Dal 26/09/2026 (taglio 6 del ridisegno, la schermata 14 del mock) la configurazione è **una riga di
«Impostazioni»** in fondo a `/weight`: «Promemoria», «Un avviso in Home», e a destra i giorni scelti detti in
corto («Spento», «Lun», «Lun, Gio», «5 giorni», «Ogni giorno»: `weight.reminder.summary`; il mock diceva «Il lunedì»). Toccando la
riga si apre il suo foglio dal basso, con i sette giorni come chip da almeno 44 px e «Salva promemoria» in
fondo; senza script la riga è un collegamento a `/weight?promemoria=true` e il server manda il foglio
aperto. Dopo il salvataggio si torna a `/weight#impostazioni` con l'avviso verde, e la riga dice la scelta.
Prima era la prima carta della pagina, una piega che restava aperta dopo il salvataggio.

In Home il promemoria è il primo banner e porta a `/weight?pesa=true`, che apre il foglio «Pesati oggi»
(prima `/weight#weight-entry`, un campo in una carta); non può essere chiuso manualmente perché la sua unica
condizione di completamento è la pesata odierna.
