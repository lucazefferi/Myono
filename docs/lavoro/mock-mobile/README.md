# Il mock mobile di tutta l'applicazione

Una **proposta**, disegnata il 25/09/2026 e **non ancora implementata**: niente di quello che c'è in
questa cartella è codice dell'applicazione. Chiesta così: *«scansiona tutte le pagine
dell'applicazione e fammi un mock completo che segue la linea attuale dell'applicazione ma che prende
spunto anche dalla proposta C; lo scopo è renderla più user friendly, gradevole all'occhio, meno
esperienza gestionale e più esperienza mobile»*.

- **Le schermate** sono in [`img/`](img/), una per tema (`-scuro.jpg`, `-chiaro.jpg`), a 390 punti e
  densità 2. Si rigenerano con `node docs/lavoro/mock-mobile/rendi.mjs` (sotto, «Come si rigenera»).
- **Com'era prima** è fotografato in
  [`docs/archivio/2026-09-25-pagine-prima-del-mock.md`](../../archivio/2026-09-25-pagine-prima-del-mock.md),
  pagina per pagina, dall'applicazione vera avviata con un'atleta di prova. Il codice di quel giorno
  è il commit `fececa7` di `main`.
- **La decisione** di partire da qui è in [`DA-FARE.md`](../DA-FARE.md) §23.

## Da dove viene

Dalla pagina «Gare, eventi e obiettivi», per cui erano state proposte tre strade. La **C** è piaciuta
(*«il mock C mi piace molto»*): la pagina mostra solo quello che c'è - le gare, i piani - e un
bottone; il modulo si apre nel **foglio dal basso** che l'applicazione ha già (quello del check-up),
**a passi**, con «Avanti» fermo in fondo. Questo mock porta la stessa idea su tutte le pagine.
Le tre proposte di quel primo giro sono in [`gare-tre-proposte/`](gare-tre-proposte/): oggi accanto
ad A, B e C, la C con il foglio aperto, e tutte e tre in tema chiaro.

La carta «Condizione fisica» della home ha un suo mock, in [`condizione/`](condizione/) (28/09): l'anello
nella metà sinistra, accanto le schede dei numeri con una foto in bianco e nero appena visibile, la
pista dietro la carta, e la fila di passi e sonno quando ci sono. Le immagini in chiaro e in scuro, le
pagine che le rendono, le foto lavorate e `ritaglia.py` che le ricava dagli originali: è la versione a
cui tornare se l'implementazione cambia strada.

La sezione «Oggi» della home ha tre proposte di stile, in [`home-tre-proposte/`](home-tre-proposte/) (10/10,
**non decise**). Chieste così, con la cattura della home accanto: *«fammi 3 mock per migliorare questa interfaccia a
livello di stile / come vengono mostrati i dati, i dati mostrati devono rimanere gli stessi»*. Gli stessi numeri della
cattura, nessuno in più e nessuno in meno; la carta del saluto resta com'è (Luca, 29/09: *«card del nome identica a
questa»*). **A, «Ordine»**: gli stessi posti di oggi, un numero solo nell'accento, le quattro tessere con lo stesso
schema, la condizione a tutta larghezza. **B, «Righe»**: la condizione come un numero grande con la sua barra, gli altri
numeri come righe di elenco con le cifre incolonnate, il coach come in chat; è la sola che toglie l'anello delle calorie,
che il 29/09 Luca aveva chiesto di tenere. **C, «Cruscotto»**: un quadrante grande con la foto della pista, il
check-up come bottone pieno, la settimana in due anelli; la più lunga. Ogni pagina ha in testa cosa cambia e perché, e
l'immagine accanto (scuro, tavolozza «atomic» come la cattura); sono state guardate anche a 360 punti.

## Cosa si tiene, perché funziona già

- **La materia**: la tessera di domino, l'accento scelto dall'atleta, i due temi, il carattere Jost.
  Il mock usa il foglio di stile vero (`app.css`), e ci aggiunge solo `kit.css`.
- **La barra in basso** con il microfono in mezzo: è già un'esperienza da telefono.
- **Il cerchio della condizione** in home, e il **timer dell'allenamento in corso**.
- **Le righe di elenco** dello storico allenamenti (icona, nome, data, valore): sono il modello di
  tutti gli elenchi nuovi, che diventano righe dentro **una** tessera.
- **Il foglio dal basso** del check-up: diventa il posto di *tutti* i moduli.
- **Le pastiglie** per scegliere fra pochi valori, e la **settimana a sette caselle** con le icone.
- **Il calendario del mese** in Agenda, e le **dodici settimane** del programma in fila.

## Cosa si cambia, e com'era

| Com'è oggi | Nel mock |
|---|---|
| Ogni pagina si apre con un paragrafo di istruzioni in una carta («Tutto quello che hai fatto, in ordine di data: le sedute di palestra…») | Titolo grande e **una riga**. La spiegazione, dove serve, dietro a un `?` |
| «Il tuo profilo è incompleto» in cima a **ogni** pagina, spesso con un secondo avviso sotto | **Un** invito, in home, che si chiude |
| La home è lunga circa **4.800 punti**, quindici riquadri uno sotto l'altro | Circa **1.800**: oggi, la settimana, quattro numeri, il coach, l'ultima attività |
| I moduli stanno dentro le pagine: il profilo è un modulo lungo tre schermate con un Salva in fondo | Le pagine **mostrano**; si **modifica** in un foglio dal basso, una cosa per foglio |
| Comandi in maiuscolo a tutta riga: «INSERISCI ATTIVITÀ MANUALMENTE», «AGGIUNGI UNA GARA, EVENTO O OBIETTIVO», «MODIFICA, ELIMINA O SPOSTA ATTIVITÀ» | Un `+` tondo accanto al titolo; sulla riga, un tocco apre il foglio con le azioni |
| «Elimina» è un bottone rosso grande in fondo alle pagine di dettaglio | Sta nel `⋯` o in fondo al foglio di modifica, con la conferma di sempre. *Dal 26/09 (taglio 5) lo storico, la pagina di un'attività e `/import` sono le schermate 09, 12, 13 e 26: la testata con una riga, «Inserisci attività manualmente» in minuscolo sotto il titolo, «Elimina attività» quieto in fondo con la conferma (il `⋯` non entra); DECISIONI 2026-09-26 (9).* |
| La scheda è una tabella per esercizio, con le serie numerate 0, 1, 2 e i carichi «60.00» | Una riga per esercizio: «3 × 8 · recupero 90″», e a destra **60 kg**. **Da decidere**: va contro «ogni serie deve essere esplicita anche se sono uguali» (fragments/plan-builder.html). *Dal 26/09 (taglio 4a) la scheda numera le serie 1, 2, 3 e scrive «60» e «62,5»; resta una riga per serie, come chiede la frase.* |
| Sincronizzazioni mostra tabelle di dati grezzi (data, sorgente, passi, fuso orario) | Due riquadri con il numero e la tendenza; il dato grezzo, se serve, dietro a un tocco |
| Il menu laterale: undici voci maiuscole con sottomenu che si aprono | Il menu diventa una pagina di riquadri a icone, raggruppati |
| Il tono del coach: sei riquadri con frasi intere in maiuscolo | Due controlli a segmenti, con una riga sotto che dice cosa cambia |

## Le regole del disegno

Sono dieci, ed ogni schermata del mock le segue. Se il mock diventa codice, diventano le regole di
`src/main/resources/CLAUDE.md`.

1. **Una pagina mostra, un foglio modifica.** Nessun modulo vive dentro una pagina: si apre dal basso
   (il `<dialog>` del check-up, per classi). Più di quattro domande → il foglio va **a passi**, con la
   barra di avanzamento e «Avanti» fermo in fondo.
2. **Titolo grande, una riga sotto.** Mai un paragrafo di istruzioni in testa: chi apre la pagina per
   la decima volta non lo legge, e chi la apre la prima volta ha bisogno di un esempio, non di un
   regolamento.
3. **Gli elenchi sono righe dentro una tessera sola**: icona o data a sinistra, nome su una riga, una
   riga piccola sotto, il valore a destra, la freccia. Le righe sono alte uguali.
4. **Un'azione principale per schermo**, piena, sempre nello stesso posto: sopra la barra, dove arriva
   il pollice. Le altre azioni sono segni tondi (`+`, penna, `⋯`) accanto al titolo.
5. **Le azioni che distruggono non stanno in vista**: nel `⋯` o in fondo al foglio, in rosso, con la
   conferma.
6. **Numeri grandi, parole piccole.** Mai «60.00», mai una tabella dove bastano una riga e un numero.
7. **Il maiuscolo solo per le etichette corte** (SONNO, DA FARE), mai per frasi o per comandi lunghi.
8. **Un avviso alla volta, e solo dove si agisce.** Non si ripete in cima a ogni pagina.
9. **Si sfoglia di lato quello che è una serie** (le settimane, i riquadri dei numeri); si scorre in giù
   quello che è un elenco.
10. **Una schermata vuota ha un'icona, una frase e un bottone** che porta dove si riempie.

Un'eccezione dichiarata, e una regola che viene dall'app. **La carta «Lap» è una tabella**, come quella
di Garmin (commit 4f933b0): è l'unico posto dove la regola 6 non vale, perché i lap si leggono in
colonna; e senza lap la carta non c'è, invece di una schermata vuota. **Il grafico del passo** segue
l'app (a7f25c2, 84b647a): asse rovesciato, mezzo minuto sotto il più veloce e sopra il più lento, le
soste come buchi nella linea, il valore di un punto solo toccandolo.

## Le schermate

L'elenco completo, con cosa cambia in ognuna, è [`SCHERMATE.md`](SCHERMATE.md). Come si porta nel codice, e in che ordine, è [`PIANO.md`](PIANO.md).

## Cosa il mock non decide

- **Il menu come pagina o come foglio.** Il mock lo disegna come pagina di riquadri; tenerlo come
  cassetto laterale, con gli stessi gruppi, è una scelta di Luca.
- **Le funzioni che il mock aggiunge.** In qualche pagina il disegno porta una cosa che oggi non c'è:
  il filtro e i totali della settimana nello storico, il volume di una seduta, i numeri di un pasto
  scritti a mano, la data di guarigione già quando si aggiunge un infortunio, il recupero a valori
  fissi. [`SCHERMATE.md`](SCHERMATE.md) le segna con **Nuovo**: ognuna si decide per conto suo, e
  nessuna viene insieme al ridisegno senza che qualcuno l'abbia chiesta.
- **«Termina allenamento» in basso.** Davide l'aveva fatto spostare in alto, perché in basso si
  sommava alla pastiglia del recupero e alla barra; il mock mette il recupero dentro l'esercizio e
  riporta «Termina» sopra la barra. Va deciso con lui.
- **La vetrina pubblica** (`/`) non è ridisegnata: è una pagina di presentazione, non l'applicazione.
  Le pagine legali restano testo.
- **Quanto costa.** Il mock non tocca il server: i dati sono gli stessi di oggi. Ma portarlo nel codice
  vuol dire rifare quasi tutti i template e buona parte di `app.css`, e va fatto **una pagina alla
  volta**, ognuna con la sua prova e il suo controllo a occhio.

## Il kit, e gli stili di una pagina sola

`kit.css` ha le forme che servono a più pagine. Dove una schermata aveva bisogno di qualcosa di suo,
ha un blocco `<style>` in testa con le classi che cominciano dal suo numero (`.mm-s11-…` è il
tracker). Alcune di queste si ripetono fra pagine diverse e andrebbero nel kit prima di diventare
codice: i riquadri da scegliere con la spunta (obiettivi, discipline, menu), la testata e la barra dei
passi dell'onboarding, il numero grande con tre valori sotto (le attività), la casella con un'icona in
coda (date e ore), il segno con la freccia (le variazioni di peso).

## Come si rigenera

```
node docs/lavoro/mock-mobile/rendi.mjs          # tutte
node docs/lavoro/mock-mobile/rendi.mjs 01 08    # solo quelle che cominciano così
node docs/lavoro/mock-mobile/rendi.mjs --cartella home-tre-proposte --accento atomic   # una proposta a parte
node docs/lavoro/mock-mobile/rendi.mjs --cartella home-tre-proposte --larghezza 360    # al telefono più piccolo
```

Ogni file in `schermi/` è il corpo di una pagina: `{{top}}` diventa la testata dell'applicazione,
`{{bar}}` la barra in basso, `{{i:nome}}` un'icona di `icone.svg` (le icone di
`fragments/icons.html`, più qualcuna nuova per il mock). Lo script mette il resto: i fogli di stile
veri, il tema, l'accento tiffany. Usa il Chromium e il Playwright già installati (skill
`controllo-ui`). Con `--cartella` le pagine sono quelle della cartella, le immagini vanno accanto e il tema è solo
lo scuro (il chiaro è uscito dal codice il 03/10); `--accento` sceglie la tavolozza, `--larghezza` aggiunge al nome la
larghezza («-360»).
