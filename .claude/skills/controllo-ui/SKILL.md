---
name: controllo-ui
description: Come si verifica un cambiamento dell'interfaccia di Myono guardandolo davvero - Chromium headless alla larghezza del telefono più piccolo, le tavolozze dove il colore conta, un dito vero via CDP. Da usare ogni volta che si tocca un template, il CSS o il JavaScript, prima di dire che è fatto.
---

# Controllare un'interfaccia

Un'interfaccia non è finita finché non la si è vista renderizzata, in tutti e due i temi: le
trappole che sopravvivono più a lungo sono quelle che si rendono senza errori
(`src/main/resources/CLAUDE.md` e le due cartelle sotto).

1. **Gli strumenti ci sono già**, non si installa niente: Chromium in
   `/opt/pw-browsers/chromium-1194/chrome-linux/chrome` (e il link `/opt/pw-browsers/chromium`),
   Playwright in `/opt/node22/lib/node_modules/playwright`.
2. **Il pezzo, nella sua scatola**: la larghezza della carta sul telefono più piccolo, non la pagina
   intera (sotto, «Does it fit»).
3. **Il tema è uno, le tavolozze cinque**: dal 29/09 le tavolozze sono tutte scure (DECISIONI 2026-09-29 (8) e
   (12)) e il 03/10 il tema chiaro è uscito dal codice (DECISIONI 2026-10-03 (9)). Dove conta il colore si fa uno
   scatto per tavolozza (`data-accent` su `<html>`): un accento che regge sul rosa può sparire sul verde neon.
   **E gli stili sono due, Bento e Vetro** (`data-style` su `<html>`, `bento` o `galassia`: il nome di prima di Vetro; si sceglie con
   `POST /appearance` e `style`, e la Home va ricaricata perché in Vetro ha un'altra pagina in alto):
   **ogni mock e ogni cattura da mostrare si fa in tutti e due** (Luca, 14/11: *«Devo sempre mostrare i mock stile
   galassia e stile Bento»*). Lo stesso pezzo cambia materia fra i due, e un
   comando che si legge sul vetro può essere scuro su scuro sul rosa pieno di Bento (il bottone del pasto passato, 14/11).
4. **Il tempo di disporre la pagina** (`--virtual-time-budget`) e **una finestra più alta del
   necessario**, poi si ritaglia (sotto, «--window-size»).
5. **Un gesto si prova con un dito vero**, `Input.dispatchTouchEvent` via CDP, e il banco si prova
   prima sulla versione rotta (sotto, «a bench»).
6. **Anche sul motore di Safari**, per misure, posizioni e disegni (29/12: gli anelli dei macro storti su ogni iPhone, dritti in
   Chromium): `apt-get install webkit2gtk-driver xvfb`, poi `WebKitWebDriver` con
   `/usr/lib/x86_64-linux-gnu/webkit2gtk-4.1/MiniBrowser --automation`; non ha rotte, quindi foglio e script del ramo passano da un proxy.
7. **Si guarda lo scatto**, aprendo l'immagine: un test che legge il sorgente non ha visto niente.
7. **Un mock, prima di mandarlo, passa anche la skill `anti-slop`**: qui si dice come si guarda, lì cosa si cerca.

**"Does it fit" is answered inside a box of the right width, not on a page of the right width.**
Rendering the whole screen to judge one card puts every other rule in the sheet between you and the
answer: a stripped-down copy of the page overflowed its viewport in the harness for reasons that had
nothing to do with the change, and two rounds went into chasing that instead of the thing under
test. Put the piece in a `div` as wide as the real card is on the smallest phone — 390 minus the
shell's 32 minus the card's 36 is **322**, and 292 at 360 — outline it, and render it on a canvas
wider than that so nothing can be cut. Then "1900 / 2000 KCAL wraps" is a fact you can see rather
than one you argue about. And give headless Chromium `--virtual-time-budget`: without it the
screenshot can be taken before the page has finished laying out, which looks exactly like a layout
bug.

**Never hand-write SVG path data from a reference picture.** Two attempts produced a dumbbell that
rendered as a bow tie and a shoe that rendered as a blob — and the diff looked entirely reasonable
both times, which is the same trap as a test that reads the source instead of running it. Chromium is
installed here (`/opt/pw-browsers/chromium-1194/chrome-linux/chrome --headless --screenshot`), so
render the thing and look at it. When a reference image exists, trace it rather than eyeballing it:
`tools/trace_icon.py` walks the ink pixels' boundary, simplifies with Ramer–Douglas–Peucker and
emits a path in a 0..24 box. The general rule: **if the output is something you look at, verify it by
looking at it.**

**And `--window-size` is the window, not the page.** Headless Chromium still subtracts the height of
the browser's own chrome, so `--window-size=1080,1920` paints **1833** rows and leaves the last 87
transparent. On a mask whose dark veil runs to the bottom edge that cut reads as a bright line
across the foot of the picture — and it was reported as one: *"elimina questa riga dalla maschera"*,
circled in red. There was no line to remove; the bottom was missing. Render taller than you need and
crop - or, better, take the pixels from the canvas instead of photographing the window, which is
what `docs/prodotto/maschere/rendi.mjs` does with `toDataURL`: a canvas has no browser chrome to
subtract. The fault is invisible in the HTML, invisible in the CSS, and looks exactly like a
decoration somebody added on purpose.

**And a bench that cannot reproduce the fault is not a confirmation.** `PointerEvent`s built by hand
and delivered with `dispatchEvent` **do not go through the browser's gesture engine**, so
`touch-action` is never consulted: such a bench can never see a stolen gesture, and it reported green
on the very build that was dead on the phone. A real finger is
`Input.dispatchTouchEvent` over CDP (Playwright is installed: `/opt/node22/lib/node_modules/playwright`).
Before trusting any harness, **run it against the broken version first** - if it does not go red
there, it is measuring something else.
