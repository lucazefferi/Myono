# Deck Koræi

`koraei-pitch.html` è la sorgente: 16 slide su cosa fa l'applicazione e perché,
per gli investitori e come base per far generare annunci e post (la slide 15 è
il kit messaggi, con le frasi, il tono di voce e la traccia da dare al modello).

`koraei-pitch.pdf` è la stessa cosa stampata, una slide per pagina, per chi la
riceve via email o la proietta senza browser.

## Tre cose sono volutamente vuote

Sono segnate in giallo dentro il deck e vanno riempite prima di una riunione:

- **slide 13** — i numeri di mercato, con indicate le fonti da citare;
- **slide 12** — i prezzi dei tre piani;
- **slide 16** — l'importo del round e i contatti.

Un numero di mercato inventato è la prima cosa che un investitore verifica, ed è
quella che fa perdere il resto della conversazione. Meglio una casella vuota.

## Come rifare il PDF dopo una modifica

Il PDF non si aggiorna da solo: è una copia. Dopo aver toccato l'HTML, si
ristampa aprendo il file nel browser e usando "Stampa → Salva come PDF", con
orientamento **orizzontale** e "grafica di sfondo" attiva — il foglio di stile ha
già una sezione `@media print` che manda una slide per pagina.
