# Il business plan (30/11)

Chiesto da Luca il 30/11: un documento da leggere sul telefono e uno orizzontale come un PowerPoint, con piani, limiti, USP,
value proposition, il fossato e il piano a 5 anni B2C e B2B, *«non barare, non gonfiare i numeri»*.

| File | Cos'è |
|---|---|
| `modello.py` | le ipotesi e i conti; scrive `modello.json` |
| `genera.py` | scrive `telefono.html` e `slide.html` da `modello.json` e dalle immagini in `img/` |
| `telefono.html` | la versione verticale, una pagina sola con le immagini dentro: si apre e si manda così |
| `slide.html`, `slide.pdf` | le 15 slide 16:9; il PDF si rifà con Playwright (`page.pdf`, 1280×720) |
| `img/` | le schermate dell'app (dal carosello del lancio del 09/11) e i mock del desktop del trainer (ramo `mock-b2b`) |

Si cambia un numero in `modello.py`, poi `python3 modello.py && python3 genera.py`, e si rifà il PDF.

**Da confermare**: i costi fissi (server, commercialista, legale, assicurazione, strumenti) sono stime, perché i costi
definiti in un'altra sessione non sono arrivati; il costo del modello viene dalla misura del 21/11 su 7 utenti. La
dashboard del trainer è un mock, ed è scritto sulla slide.
