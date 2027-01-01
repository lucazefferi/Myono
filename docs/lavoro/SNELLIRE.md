# Myono snello — il progetto

Chiesto il 28/12: *«dobbiamo snellire al massimo tutta la fruizione e l'esperienza in app. Progetta un intervento drastico di
semplificazione e snellimento di tutti i processi, anche se si perde di profondità. Abbiamo capito che alla gente non serve la
profondità, o almeno serve un target piccolissimo che non sta rispondendo bene. Il target dei casual o comunque di chi non è
fissato coi dati la reputa troppo complessa»*.

**A che punto è**: il lotto 1 è in scrittura sul ramo `entrare-e-avere-un-piano`; gli altri aspettano che i tester lo provino. I
percorsi nuovi si toccano nella prova «Myono snello, da provare»
(<https://claude.ai/artifact/6iZmr8ZuhH3bHa4GXhcjjj>, privata), in Vetro e in Bento, dal primo accesso alla fine di un allenamento: è il
disegno da seguire.

## 1. Quanto è complessa oggi

Misurato il 28/12 sull'app in locale, a 402 punti, con un atleta che ha tutto; per il dopo, sulla prova. I comandi sono quelli
dentro la pagina, senza le barre.

| | Oggi | Dopo |
|---|---|---|
| Schermate prima del primo piano (corsa e palestra) | 8 di ingresso e 17 di «Nuovo piano» | 2 e 2 |
| Tocchi dall'apertura al piano fatto | non misurati | 15 |
| Comandi in «Oggi» | 36, 21 nella prima schermata | 8 |
| Comandi in «Piano» | 35, 30 nella prima schermata | 2 |
| Comandi in «Alimentazione» | 24, 19 nella prima schermata | 3 |
| Menu | 12 voci e 31 sottovoci | 6 righe |
| Barra in basso (Vetro) | 6 voci senza nome e il «+» | 5 voci con il nome e il «+»: il Feed resta |
| Check-up | 5 scale, il testo e i dolori | 1 tocco |
| Consensi del telefono | 6 scelte | 1 |

I tester lo dicono con altre parole: le schede e poi il piano chiedono due volte le stesse cose; la domanda sui chilometri a
settimana non sanno rispondere, e *«si deve capire subito che le domande che non sai le puoi saltare»*; le scritte sono piccole e
troppe; i consensi arrivano in mezzo. Quello che piace è la sincronizzazione del telefono: la parte che non chiede niente.

## 2. Le regole

1. **Una domanda alla volta, tre al massimo per percorso.** Il resto lo decide Myono e lo dice in una riga, con «Cambia».
2. **Quello che si può sapere non si chiede**: il sonno viene dal telefono, il passo dalle corse, i minuti dal livello.
3. **Un bottone pieno per schermata.** Il resto è un collegamento o sta sotto «···».
4. **Si corregge scrivendo o parlando**, non con venti opzioni: le letture ci sono già (il riquadro di «Nuovo piano» e
   «Riorganizza la settimana»).
5. **I numeri stanno a un tocco dalla cosa a cui si riferiscono**, non in una pagina loro.
6. **Un'app sola per tutti, senza «modalità esperto»**: due versioni sono il doppio da mantenere, e l'interruttore non lo trova
   nessuno.
7. **Non si cancella nessun dato.** Se ne va la strada, non lo storico.
8. **Ogni lotto toglie più righe di quante ne aggiunge.** Una pagina sostituita esce dal codice nello stesso lotto.

## 3. Percorso per percorso

| Percorso | Oggi | Dopo |
|---|---|---|
| **Ingresso** | 8 schermate in produzione, 4 sul ramo | «Chi sei?» (sesso, peso, altezza; nome e nascita solo se mancano) e «Cosa ti piace fare?» (sei tessere, e una domanda sola per il livello: «Sto iniziando», «Mi alleno già», «Da anni») |
| **Prima Home** | tutte le parti, vuote | una carta sola, «Partiamo da qui · Crea il mio piano», con il resto spento e un fumetto: è la guida obbligatoria |
| **Consensi del telefono** | sei scelte, una per lettura | «Collega il telefono», con «Scegli» per chi vuole decidere una lettura alla volta |
| **Nuovo piano** | da 10 a 18 passi | Dal 01/01 sei schermate, una domanda ciascuna: motivo, sport, sport principale e sedute, anni, schede, risultato (`docs/DECISIONI.md`, 2027-01-01 (4)). Fino ad allora: «Perché ti alleni?», «Cosa vuoi allenare?» (aggiunta il 29/12: un piano può essere per una parte degli sport di chi lo fa) e «Che giorni puoi?» e «Chi divide la settimana?» (29/12: «Fai tu, Myono» è un tocco, chi vuole la scrive o mette le sue schede); una gara ha due schermate in più, «Che gara è?» e «Quando e dove?» (29/12). Poi «Ecco la tua settimana», «Cambia qualcosa: scrivilo o dillo», «Va bene, si parte» |
| **Scheda di palestra** | circa 7 passi con Myono | un campo da scrivere o dettare e i minuti; la foto e «La scrivo io» sotto. *Senza mock, da disegnare* |
| **Oggi** | condizione, sagoma, quattro tessere, chat, avvisi, osservazioni | l'allenamento con «Inizia», «Come ti senti?», le calorie che restano, «Myono dice» con «Chiedi a Myono» |
| **Check-up** | 5 scale, il testo, i dolori | «Bene», «Così così», «Male». Con «Male» si tocca il punto sul corpo e si sceglie fra tre parole. Dopo la risposta compaiono l'anello e la sagoma |
| **Allenamento** | righe, RIR e CED, tre comandi sotto il nome, variante, braccio singolo | la stessa lista verticale, con le righe e «Serie fatta»; il resto sotto «···». Il riposo resta sopra la pagina |
| **Fine** | riepilogo e valutazione | «Com'è andata?» (facile, giusta, dura) e una riga per la prossima volta |
| **Cibo** | anelli, barra, tessere, schede e storico | un numero, «Oggi ti restano», e il campo del pasto con la foto, la voce o il testo. Proteine, carboidrati e grassi si aprono sotto |
| **Spostare o saltare** | «Riorganizza», le regole della settimana, i fogli della seduta | «Non oggi?»: domani, un altro giorno, saltala |
| **Menu** | 12 voci e 31 sottovoci | «Tu»: i tuoi allenamenti, corpo, telefono e orologio, aspetto, profilo e dati. Il Feed resta nella barra |

## 4. Cosa si perde

Si perde davvero, e chi usa l'app per i dati se ne accorge:

- **La scelta fine del piano**: minuti per seduta, divisione, settimana più carica, luogo, schede già fatte. Le decide Myono; si
  cambiano scrivendo nella settimana proposta.
- **Le cinque scale del check-up**, con i loro grafici che da quel giorno non crescono più. Lo storico resta.
- **Il mese e le spiegazioni nella proposta del piano**: si vede la settimana, e le altre stanno in «Le prossime settimane».
- **Gli anelli dei macro sempre in vista.**
- **RIR, CED, varianti e trend in primo piano** durante la seduta: restano, sotto «···».
- **«Organizza» con le regole della settimana**: una regola si scrive nella settimana proposta («la domenica mai palestra»), dove
  il piano la legge già. Quelle salvate continuano a valere.

**Decisioni di prima che questo cambia**: le parti della Home (14 e 22/12), la chat in testata (24/12),
gli anelli dei macro (24/12), i tre comandi sotto il nome dell'esercizio (23/12), RIR e CED sulla scheda (21/12).

**Restano com'erano**: i due stili e le cinque tavolozze, la lista verticale degli esercizi, il riposo sopra la pagina, l'anello e la
sagoma del recupero, le regole che scrivono i piani e la rilettura del coach.

## 5. In che ordine

1. **Entrare e avere un piano**: ingresso in due schermate, consenso unico, guida sulla prima Home, piano in tre domande, «Indietro»
   che torna al passo prima. È dove si perde la gente.
2. **«Oggi» e il check-up a un tocco.**
3. **Allenamento, fine e cibo.**
4. **«Tu» al posto del menu**, e le pagine che non servono più escono dal codice.

Ogni lotto va su `main` da solo, e i tester lo provano prima del successivo. **Ha funzionato se** un account nuovo arriva al piano in
meno di tre minuti: il 27/12 uno ce ne ha messi circa venticinque.

## 6. Deciso, e da decidere

**Deciso il 28/12**: un'app sola per tutti, senza modalità esperto; il Feed resta nella barra; i punti proposti per «Come ti senti?»
(«Bene» 0, «Così così» −10, «Male» −10 più tre per grado di dolore) non vanno, e la regola si rifà con Davide prima del lotto 2.

| Domanda | Proposta | Chi |
|---|---|---|
| Quanto pesa la risposta a «Come ti senti?» sulla condizione | da rifare | Davide |
| Cosa fa alla settimana un dolore toccato sul corpo | le regole che ci sono già, con il grado della parola scelta. La prova è più severa: con «fa male» ferma due giorni le gambe, con «mi blocca» tutta la settimana | Davide |
| Minuti e settimane che decide Myono | 45 minuti per chi inizia e 60 per gli altri, dodici settimane senza una gara | Davide |
