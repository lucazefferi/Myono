# Deck Koræi

`koraei-pitch.html` è la sorgente: 20 slide su cosa fa l'applicazione, per chi, con quali numeri e
con quali limiti. Le prime diciannove sono il pitch; la ventesima è il kit messaggi, cioè le frasi,
il tono di voce e la traccia da dare a un modello per far generare annunci e post.

`koraei-pitch.pdf` è la stessa cosa stampata, una slide per pagina, per chi la riceve via email o
la proietta senza browser.

## Gli screenshot sono l'applicazione vera

Le quattro schermate della slide 05 e i telefoni delle slide 06 e 08 non sono disegni: sono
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

- **slide 13** — le fonti da citare in calce ai numeri di mercato (ISTAT, Strava, federazioni);
- **slide 18** — patti parasociali, vesting e milestone, da chiudere prima della beta pubblica;
- **slide 19** — l'importo del round;
- **slide 01 e 19** — data, versione e contatti.

Un numero inventato è la prima cosa che un investitore verifica, ed è quella che fa perdere il
resto della conversazione. Meglio una casella gialla.

## Come rifare il PDF dopo una modifica

Il PDF non si aggiorna da solo: è una copia. Dopo aver toccato l'HTML si ristampa aprendo il file
nel browser e usando "Stampa → Salva come PDF", con orientamento **orizzontale** e "grafica di
sfondo" attiva — il foglio di stile ha già una sezione `@media print` che manda una slide per
pagina.
