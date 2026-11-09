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

**Dall'08/11 è l'unica copia.** La landing nuova è nel codice sul ramo `rebranding-myono`, comune con il rebranding dell'app (DECISIONI 2026-11-08 (9)), e
`landing.html` e `landing.css` lì non hanno più il disegno; su `main`, e quindi in produzione, il disegno resta finché il ramo
non viene unito, insieme al nome nuovo. Per rimetterlo, si riparte da qui: la copia è quella del 07/11.
