# Deck Myono

`myono-deck.html` è la sorgente: 22 slide su cosa fa l'applicazione, per chi, con quali numeri e
con quali limiti. Le prime venti sono il pitch; le ultime due sono il kit messaggi, cioè le frasi, il
tono di voce e la traccia da dare a un modello per far generare annunci e post.

`myono-deck.pdf` è la stessa cosa in PDF, una slide per pagina, per chi la riceve via email o la
proietta senza browser. È **scuro e in 16:9**, non A4 bianco: nessuno stampa un deck per un
investitore — lo si guarda su un telefono o si proietta, e su tutti e due un fondo bianco è un
altro prodotto rispetto a quello che si sta presentando.

## Gli screenshot sono l'applicazione vera

Le quattro schermate della slide 05 e i telefoni delle slide 06 e 07 non sono disegni: sono
l'applicazione in funzione con un atleta dimostrativo, fotografata a 390×844.

Sono incorporati nell'HTML come data: URI e non come file accanto, perché il deck viaggia — in
allegato a un'email, aperto da una cartella scaricata, stampato in PDF, pubblicato come pagina
singola. In tutti quei casi un `<img src="img/home.png">` è un rettangolo rotto.

Per rifarli servono l'applicazione in esecuzione e uno script Playwright; poi:

    python3 tools/embed-shots.py <cartella-degli-screenshot>

Lo script cerca ogni `<img data-shot="nome">` del deck, ridimensiona `nome.png` e ne riscrive il
`src`. È ripetibile: rilanciarlo aggiorna le immagini e lascia stare il resto del file.

## Quello che resta da riempire

Segnato in giallo dentro il deck:

- **slide 13** — le fonti da citare in calce ai numeri di mercato (ISTAT, rapporti delle app di fitness, federazioni);
- **slide 19** — patti parasociali, vesting e milestone, da chiudere prima della beta pubblica;
- **slide 20** — l'importo del round;
- **slide 01 e 20** — data, versione e contatti.

Un numero inventato è la prima cosa che un investitore verifica, ed è quella che fa perdere il
resto della conversazione. Meglio una casella gialla.

## Come rifare il PDF dopo una modifica

Il PDF non si aggiorna da solo: è una copia. Dal browser: "Stampa → Salva come PDF" con "grafica di
sfondo" attiva e i margini a zero — il foglio di stile dichiara già `@page { size: 1280px 720px }`,
quindi le pagine escono della forma giusta senza impostare niente.

Ogni slide deve stare dentro una pagina: `@media print` le dà `height: 720px` con
`overflow: hidden`, quindi una slide che sfora **non** spezza la pagina, si taglia — e un taglio
non si vede finché qualcuno non legge quella slide in riunione. Dopo aver aggiunto testo, va
rimisurato che il contenuto di ogni slide stia sotto i 652 pixel.
