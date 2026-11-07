# Il telefono disegnato della landing, messo da parte

Il 07/11 il mock della landing nuova ha messo al posto del telefono disegnato dell'apertura un iPhone con la home vera,
e più sotto una sezione «Dentro l'app» con le schermate che scorrono. Luca: *«tieni l'animazione disegnata che avevamo
già del telefono, tienila da parte per poterla riutilizzare se servisse»*.

- [`telefono.html`](telefono.html): il disegno e la sua animazione, da soli. Si apre con un doppio clic da una copia del
  repository (i due font li prende da `src/main/resources/static/fonts/`). Dentro c'è il blocco `lp-phone` di
  `src/main/resources/templates/landing.html` e la sezione «il telefono disegnato» di
  `src/main/resources/static/css/landing.css` (le regole `lp-phone__*` e i keyframes `lp-anello`, `lp-rullo`,
  `lp-compare`, `lp-giorno`, `lp-carta`, `lp-scrive`, `lp-luce`, `lp-galleggia`), copiati come sono, con le variabili
  della tavolozza rosa scritte per esteso.

**Oggi è ancora nella landing.** La landing in produzione non è cambiata: il mock nuovo non è nel codice. Questo file
serve per quando lo sarà, cioè quando `landing.html` e `landing.css` perderanno il disegno: da qui lo si rimette uguale.
Se nel frattempo il disegno nella landing cambia, questa copia resta quella del 07/11.
