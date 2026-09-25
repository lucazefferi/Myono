# Le schermate del mock mobile

Ogni riga è una schermata di `schermi/`, con la pagina dell'applicazione che ridisegna e cosa cambia.
Le immagini sono in `img/`, con lo stesso nome e `-scuro.jpg` / `-chiaro.jpg`. Com'era la pagina prima
è nell'archivio del 25/09 ([`2026-09-25-pagine-prima-del-mock.md`](../../archivio/2026-09-25-pagine-prima-del-mock.md)).

Quando una pagina passa nel codice, la sua riga lo dice qui, con la data.

| Schermata | Pagina | Cosa cambia |
|---|---|---|
| `01-home` | `/dashboard` | Da quindici riquadri a sei: il timer se c'è un allenamento in corso, la condizione con una frase e il check-up, «Oggi» come elenco, la settimana a sette caselle, quattro numeri, il coach con il suo campo, l'ultima attività. L'invito a completare il profilo è uno e si chiude |
| `06-schede` | `/plans` | Titolo e `+`; le schede come righe, «in corso» come segno; «fattene preparare una» come riga; gli ultimi allenamenti sotto |
| `07-scheda-nuova` | `/plans/new` | Diventa un foglio che si apre dal `+` di Schede, a tre passi: il primo sceglie la strada con tre carte grandi (me la prepara il coach, la scrivo io, fotografa una scheda). «Fotografa» è l'importazione che oggi sta solo nell'elenco delle schede |
| `08-scheda` | `/plans/{id}` | Una riga per esercizio («3 × 8 · recupero 90″», a destra 60 kg) invece di una tabella per esercizio; modifica ed elimina nella penna e nel `⋯`; «Inizia l'allenamento» fermo sopra la barra |
| `09-storico` | `/sessions` | Senza il paragrafo in testa: Tutto / Corsa / Palestra, il `+` per un'attività a mano, l'allenamento aperto in cima con il suo timer, le righe raggruppate per settimana con il totale. Condividi ed elimina passano al dettaglio. **Nuovi**: il filtro e i totali della settimana |
| `10-allenamento-finito` | `/sessions/{id}` | Prima il riassunto in quattro riquadri (durata, serie, volume, carichi saliti), poi un esercizio per riga con cosa hai fatto e, se diverso, cosa diceva il piano; la tua nota; il commento del coach con il suo campo. Condividi tondo, modifica ed elimina nel `⋯`. **Nuovo**: il volume e il confronto con la volta prima |
| `11-allenamento-in-corso` | `/sessions/{id}` | La testata ferma con il timer grande e «3 / 15 serie»; l'esercizio aperto con le serie grandi da spuntare e il recupero **dentro** l'esercizio; gli altri come righe con il loro conto; nota, coach e durata in «La seduta». **Da decidere**: «Termina allenamento» fermo in basso va contro la richiesta di Davide di spostarlo in alto (commento in `fragments/workout-tracker.html`); il mock lo rende possibile togliendo il recupero dalla barra |
| `11b-allenamento-foglio-serie` | `/sessions/{id}` | Il foglio di una serie: ripetizioni e carico con − e + (di 2,5 kg), il recupero a pastiglie, la nota dell'esercizio. **Nuovo**: il recupero a valori fissi invece di un numero libero |
| `12-attivita-corsa` | `/activities/{id}` | Il numero grande (8,0 km) con durata, passo e battito sotto; «Tempo effettivo» come riga che apre il foglio; i grafici come una riga; condividi tondo, elimina nel `⋯`; «Vedi su Strava» resta |
| `12b-attivita-foglio-tempo` | `/activities/{id}` | Il foglio del tempo effettivo: tre caselle grandi (ore, minuti, secondi). **Nuovo**: la riga che dice subito come cambia il passo |
| `13-attivita-forza` | `/activities/{id}` | Stesso disegno per la forza: la durata grande, inizio, fine e battito. **Nuovo**: «Quella sera», il collegamento alla seduta di palestra dello stesso momento |
| `14-peso` | `/weight` | Il peso di oggi grande, due segni con le frecce (7 e 30 giorni), la barra verso l'obiettivo; il grafico pulito con la linea dell'obiettivo; le pesate come righe; «Registra il peso» fermo in fondo al posto del modulo; promemoria come interruttore |
| `14b-peso-foglio` | `/weight` | Il foglio «Pesati oggi»: un valore grande con − e + (un tocco è un etto), la regola della misura unica, Salva |
| `15-alimentazione` | `/diet` e il monitor della home | Una pagina sola per il cibo di oggi: anello delle calorie e tre barre dei macro, il commento del coach, i pasti come righe con il `+`. Il piano del nutrizionista è una carta con «Fotografa o carica il piano» e la frase che la dieta la scrive il nutrizionista, non Hybrx |
| `15b-alimentazione-foglio-pasto` | `/diet` | Il foglio «Aggiungi un pasto»: Scrivi / Fotografa, il testo, e i numeri facoltativi. **I numeri scritti a mano sono una funzione nuova**: oggi calorie e macro di un pasto li stima il coach; da decidere |
| `18-obiettivi` | `/goals` | Gli obiettivi come riquadri da toccare, più d'uno, raggruppati (gare a sé, corsa, palestra, peso); il dettaglio che un obiettivo chiede compare sotto solo quando è scelto; «Salva obiettivi» fermo in fondo. Gli obiettivi di peso prendono un'icona, che oggi di proposito non hanno |
| `22-coach` | `/coach` | Da sei riquadri in maiuscolo a due controlli a segmenti, con una riga sotto; si salva al tocco. Qui arriva anche «Uso di oggi», che oggi sta in cima al menu |
| `23-chat` | `/chat` | La conversazione a tutta pagina con le bolle vere, la proposta del coach con la conferma, tre domande suggerite e il campo fermo sopra la barra |
| `24-note-ai` | `/memory` | Una riga di spiegazione, le note attive come righe (cosa, da dove viene, quando) con il `⋯` per correggerle o dimenticarle, le note chiuse sotto, barrate |
| `26-importa` | `/import` | Un'area grande da toccare o su cui trascinare, la riga che dice che il file si cancella appena letto, gli ultimi caricamenti come righe con lo stato (in lettura, in coda, importata, duplicato, non riuscita). **Nuovo**: scegliere i file li carica, senza un secondo bottone |
| `27-profilo` | `/profile` | Da modulo lungo tre schermate a righe come le impostazioni del telefono, con il valore a destra: il corpo, come ti alleni, l'app, l'account. «Ricomincia da zero» in rosso, in fondo |
| `27b-profilo-foglio-corpo` | `/profile` | Il foglio che si apre toccando «Peso e altezza»: due valori con − e +, il sesso a pastiglie, Salva fermo in fondo |

*Le altre pagine sono in lavorazione in questo stesso giro.*
