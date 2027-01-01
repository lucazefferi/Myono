# Regole: CSS e JavaScript

Si carica quando Claude Code lavora in `src/main/resources/static/`, insieme a `src/main/resources/CLAUDE.md` (l'interfaccia). Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

**An element that is not rendered measures zero.** `scrollHeight`, `offsetHeight` and
`getBoundingClientRect()` all return 0 inside a closed `<details>`, a closed `<dialog>` or anything
`display: none` — so a script that sizes a field on its content writes `height: 0px` and leaves it a
slit with half a letter showing. It then stays that way, because the one moment it measured was page
load. Measure only what is drawn (`if (!field.getClientRects().length) return;`), measure again when
it opens — and note that `toggle` **does not bubble**, so listening on `document` needs the capture
phase — and give the element a floor in the stylesheet for the case where the script never ran at
all.

**Una misura presa prima che arrivi il carattere e' la misura di un altro carattere.** I nostri caratteri sono file in
`/fonts`, e al primo giro dello script la pagina puo' essere ancora nel carattere di riserva: le scatole che misurano
il loro testo (`is-long`, 05/10) lo trovavano piu' stretto del Jost, si dicevano giuste, e «30-45″» restava tagliato
finche' non ci si scriveva - il ResizeObserver non scatta, la scatola non cambia misura. Chi misura del testo rimisura
su `document.fonts.ready` e su `loadingdone` (`ALongTextFitsItsBoxTest`).

**Due gesti su un dito solo: il browser sceglie, e sceglie male.** Una superficie su cui si
trascina qualcosa non puo' stare dentro - o accanto, sulla stessa pagina - a qualcosa che si sfoglia
trascinando. Chi prende un bersaglio da trentasei pixel lo prende di sbieco, e i due pixel fuori
decidono quale dei due comandi parte. Costato tre giri sull'agenda, riportato ogni volta come *"le
icone proprio non si muovono"*: prima con `overflow-x: hidden` sulla pista (che toglie il gesto ma
rende l'elemento un contenitore di scorrimento sull'*altro* asse - *"ora il mese scorre male e anche
in verticale"*), poi con `touch-action: pan-y` (che risale addosso alla seduta, perche' il valore che
vale per un dito e' l'**intersezione** lungo la catena degli antenati fino al primo contenitore che
scorre, e il trascinamento muore con un `pointercancel`). Nessuna delle due tiene: la pista va tolta.
La cosa da misurare non e' il gesto, e' la catena - dall'elemento che si trascina in su, `touch-action`
e `overflow` di ogni antenato, e **nessuno di loro deve essere un contenitore che scorre**.

**Un ascolto che aspetta un evento che puo' non arrivare si disarma da solo.** Il cerchio di una
seduta e' un `<label>`, e dopo un trascinamento il click che segue il rilascio aprirebbe il pannello:
`swallowNextClick` lo mangiava con un ascolto `once`. Col mouse quel click arriva; **col dito no**, e
l'ascolto restava armato fino al primo tocco vero - «Salva», «Annulla», un altro cerchio, la freccia -
e se lo prendeva: otto casi su otto, misurati col dito (CDP `Input.dispatchTouchEvent`), mai visti col
mouse. Si disarma al `pointerdown` dopo, che e' un tocco nuovo, e dopo un tempo breve (26/09,
`TheTapAfterADragArrivesTest`). Un gesto si verifica col dito vero: Playwright col mouse non lo vede.

**Un contenitore che scorre nasce sul primo figlio, e a rimetterlo al posto giusto e' uno script che
misura.** Tre pannelli in ordine - scorso, questo, prossimo - vuol dire che la pagina si apre sul
mese *scorso* finche' quello script non interviene; e lui misura, quindi sbaglia ogni volta che
arriva prima dei caratteri web o che la carta e' dentro a una piega chiusa, dove tutto misura zero.
Non si vede come un guasto, si vede come dati sbagliati: *"oggi ho corso, perche' l'icona e'
cancellata?"* sotto l'etichetta SETTIMANA SCORSA. **Quello che deve essere giusto all'apertura lo
scrive il server**, non un centraggio fatto dopo.

**A rule written for the only case that exists breaks the day a second one appears.** The
autosave helper hid *every* submit button in a `data-autosave` form that had no `formaction` — fine
while the note was the only such form, and the moment the tracker's exercise form became one it
would have hidden the four set ticks and the add button with it: a workout screen with nothing to
press. Hide what is *marked* (`data-autosave-fallback`), not what happens to fit the shape of the
one case you can see.

**`hx-validate` si legge sull'elemento che parte, non sul modulo.** Un campo che si salva da solo e non
lo porta manda il modulo intero senza controllarlo: uscendo dalle ripetizioni del tracker partiva il
«1025» scritto nel carico accanto, e il server lo scriveva NULL sopra al 62,5 (26/09). Ogni campo con
`hx-trigger` di un modulo che si valida lo porta. E quando la validazione ferma, htmx manda
`htmx:validation:failed` **una volta per ogni campo sbagliato** e `htmx:validation:halted` **una volta**,
sul campo che parte, con l'elenco: chi deve dire tutte le frasi ascolta il secondo
(`myonoShowEveryInvalid`), perché la frase di casa svuota il modulo a ogni chiamata.

**L'uscita da un campo e il tocco sul bottone accanto partono insieme.** Il dito sulla spunta toglie il
fuoco al campo: `blur` e `click` sono due richieste nello stesso millisecondo, e il server non sa quale e'
piu' nuova. La spunta persa del 26/09 (7 su 30 col dito): la regola che la chiude sta nel server
(`src/main/java/CLAUDE.md`, `@DynamicUpdate`), perche' deve reggere anche senza script e con due schede. Chi
aggiunge un salvataggio all'uscita da un campo accanto a un bottone dello stesso modulo lo prova col dito,
senza uscire dal campo prima del tocco.

**Una pulizia dopo una richiesta tocca solo quello che la richiesta ha portato via.** La chat svuotava la
casella alla partenza e di nuovo all'arrivo della risposta: il secondo svuotamento toglieva solo quello che
l'atleta aveva scritto nell'attesa, e dieci secondi di modello sono proprio il momento in cui si scrive la
domanda dopo (26/09, taglio 7, D3). E un rifiuto è una risposta riuscita: «solo se riuscita» non proteggeva
niente. Si toglie una volta, quando la cosa parte, si tiene da parte, e si rimette se il server dice che non
l'ha tenuta - in un posto vuoto, mai sopra a quello scritto dopo (`rimettiLaDomanda` in `app.js`).

**Uno `stopPropagation` in cattura non ferma gli altri ascolti dello stesso nodo.** La validazione ferma
l'invio sul documento, in cattura; il recupero del tracker ascoltava lo stesso invio sullo stesso
documento e partiva sopra a una spunta rifiutata (26/09). Chi reagisce a un invio chiede
`window.myonoRefuses(form, submitter)`, la domanda di casa, e non se lo ricalcola.

**`hidden` perdeva contro qualunque `display` scritto in un foglio di stile.** L'attributo vale
`display: none` dal foglio dell'user agent, quindi una classe con `display: flex` lo vinceva e
l'elemento era sullo schermo dal primo istante, fermo su un contenuto che non voleva dire niente. Per
questo in cima ad `app.css` c'è `[hidden] { display: none !important; }`: **`hidden` vince sempre**, e
**nessuna regola `[hidden]` per classe serve** (qui c'era scritto di aggiungerla). Il 26/09 sono uscite
quella del foglio del pasto (`.meal-photo-clear[hidden]`) e il commento accanto al timer del recupero che
diceva il contrario; il 26/09 anche `.chat-jump[hidden]` e `.checkin-doms-areas[hidden]` (taglio 7), e il 03/10
le ultime tredici, in `app.css` e in `health-sync.css` (giro 10 dello scan, S-262). Quella in cima non si tocca: senza, tornano visibili i bottoni che uno script ha nascosto.

**A rule that loses only loses the declarations the winner repeats.** Two rules of the same
specificity on the same element: the later one wins, but only for the properties it actually names -
everything else the earlier one set stays on. `.agenda-month-cell .ico` pinned the marked-date star
with `position: absolute; left: 3px; top: 3px`, and it also matched every discipline icon in the
cell; the later `.agenda-month-sport .ico` redeclared **only the size**, so every discipline kept the
star's corner coordinates and sat nailed to the top-left instead of centred. It does not read as a CSS
mistake - it reads as "the icons are small and squashed", which is how it was reported. When a rule is
meant for one element, say so in the selector (`> * > .ico`, a direct child) rather than trusting a
later rule to undo it, and when a later rule must undo one, have it **restate the properties it is
taking back** - `position: static` costs a line and says what it is for.

**A bare class does not beat the global field rule.** The text inputs are styled as
`input[type="text"], … input[type="number"] { … }` — a class *and* an element, which outranks a
single class. So `.session-box { padding: 0 6px; font-size: 19px }` lost silently to the global
`18px` padding and `16px` size, and "62,5" came out as "62." in a box that looked fine in the diff.
Write `input.session-box` (and `.plan-box input`, element plus class), and check the
*computed* value rather than the rule you wrote. **The same trap has a button side**: `button[class]`
gives every classed button the metal face, and it weighs exactly as much as `button.my-thing` — at a
tie the later rule wins, and that one is a thousand lines further down. (The bare `button` rule takes away the browser's own
border since 28/12: who wants a line draws it, `NoButtonKeepsTheBrowsersBorderTest`.) A control meant to look like
a row of text needs an ancestor in the selector, not a longer class name. Same day, same trap twice more: `.card h3` (also a
class and an element) kept the exercise titles at 17px against a `.session-exercise-name` asking for
20, and `input[type="datetime-local"]` was missing from that global list entirely, so the one field
in the application drawn by the operating system was the date one.

**`1fr` does not shrink below its content.** The implicit minimum of `1fr` is `min-content`, so one
long word in one grid cell keeps every column as wide as that word and the grid overflows its card —
seven days drawn, five visible. `minmax(0, 1fr)`. The same applies to a flex item's `min-width: auto`.

And the overflow it produces is **invisible**, which is what makes it survive: `body { overflow-x:
clip }` cuts what sticks out instead of letting the page scroll to it, so the figure simply is not
there and the card looks tidy. The nutrition counter's own grid had `auto auto`, which on a 360-wide
phone put "KCAL" past the right edge; nothing on the page said so.

**`label { margin: 16px 0 8px }` reaches a `<label>` that is not a form field.** The agenda's
discipline circle is a label — it opens its panel with `for` — and inherited twenty-four pixels of
air, making every column a third taller. Nothing looks broken; it looks "a bit spaced out". Any
element borrowed from the form vocabulary for a non-form job has to zero the global rule. The general
form of this and of the `var()`-in-a-custom-property trap is the same: **the failures that survive
longest are the ones that render.**

**An inline `<svg>` reserves the descender space under it.** It sits on the baseline, and the line
box keeps room below for the descenders of letters that are not there — so a 15px icon lives in a
~20px box, and a flex parent centres *the box*. The icon reads 2.5px high inside its circle, which
gets reported as "not quite centred" and invites a `translateY` that centres nothing and breaks the
next size change. `display: block` on the svg removes the line box. Two rounds of nudging were spent
on this before it was measured; the nudge was still there, making it worse, when the real cause was
found.

**An inset `box-shadow` stops at the padding box.** It paints inside the border, so a ring drawn that
way on an element with a 1.5px transparent border comes out 3px narrower than a sibling of the same
width — reported as "make it the same diameter", not as "move the ring". A `background` with
`border-box` reaches the outer edge and still occupies nothing. And use one layer, not a lit border
plus an inset shadow: two rings of the same colour side by side leave the antialiasing seam between
them, which reads as a double circle.

**The confirmation dialogue is one for the whole application.** `data-confirm` on the pressed button
fills it; `data-confirm-yes` / `data-confirm-no` rename its two answers for one action. Anything that
renames them has to put them back, and the way it does is that the same branch assigns and restores —
`(button.dataset.confirmYes) || yesByDefault`, with the defaults read once at load. Miss that and the
next confirmation, somewhere else entirely, asks about deleting an account and offers "No, tienilo".
Renders, so nothing goes red. `DeleteAPlanAsksFirstTest` guards the restore. **`data-confirm-go="true"`** makes the «sì»
filled in the accent instead of red, for a confirmation that removes nothing («Inizia oggi», 06/11); the same branch puts the red
back at every opening. **And it does not open on a form
the validation stops**: it asks `window.myonoRefuses` first. With the password empty it asked «Sei sicuro…? Non si
può annullare» above «Compila questo campo.», and a «sì» sent nothing (taglio 9, `ConfirmDialogTest`).

**`html { scroll-behavior: smooth }` turns every programmatic `scrollTo` into an animation.** A page
putting itself back where it was does not scroll there - it is *already* there at the first frame, or
the fix is the defect with a nicer curve. Measured while it happened: `scrollTo(0, 900)`, and at 200ms
the page was at 299, half way. An animation in flight reads exactly like a wrong position, so the
symptom points at the arithmetic rather than at the one word missing. Pass `behavior: 'instant'`
whenever a scroll is a starting point rather than a movement. And restoring a position is not one
call: until the web fonts and images have landed the document is shorter than it will be, and a
target below its current height is silently clamped - so re-apply on `load` and on `fonts.ready`, and
stop at the reader's first gesture, because a page that keeps correcting itself under a finger is
worse than the defect. **And an error wins over the old position**: a refused form comes back with its sentence
marked `data-arrive-here`, and the restore stands down and brings that into view instead - the pixel
of before left «Modifica»'s error 600 points above the screen (26/09).

**iOS Safari ignores `user-scalable=no`.** It zooms when a field's `font-size` is under 16px. That
is the cause; the meta tag is not.

**Dentro a un `<fieldset>` `position: sticky` non tiene** (04/12, «Avanti» di «Crea un nuovo allenamento», misurato in Chromium: restava al
suo posto). Un comando che deve restare fermo in fondo a un passo fatto di un fieldset ha il fieldset in `display: contents` mentre
lo script mostra i passi (`.plan-create-wizard.is-stepped`), o sta fuori dal fieldset.

**Un `MutationObserver` che reagisce a un cambio che lui stesso provoca gira per sempre, e la pagina si ferma** (04/12, la bozza
della palestra): «Salva modifiche» guardava l'elenco delle carte per i comandi senza un campo, e a ogni cambio mandava un `input`;
l'`input` riscrive il sommario della carta, che è un cambio dell'elenco. Al primo carico scritto la pagina non rispondeva più. Un
osservatore guarda solo quello che conta (le righe aggiunte o tolte, `isRow` in `app.js`), mai «qualunque cosa cambi».

**Una cosa fissa sotto la barra in alto conta la barra di stato del telefono** (10/12, gli avvisi tagliati in cima nell'app): la barra
prende `--safe-top` dentro di sé, quindi `top: calc(var(--safe-top) + var(--bar-h) + …)`, mai il solo `--bar-h`. Nel browser vale zero,
e il difetto si vede solo nell'app: si prova dando a `--safe-top` un valore (`BottomBarAndSavedTest.theToastClearsTheStatusBar`).

**Safari taglia quello che è `position: fixed` dentro a una scatola che scorre** (31/12, la X degli «Avvisi» coperta su iPhone): Chromium
lo disegna su tutto lo schermo, WebKit lo ferma al bordo dello scorrimento, qualunque sia lo `z-index`. Un foglio a schermo intero sta fuori
dal carosello della Home, o il carosello smette di scorrere finché è aperto. Si vede solo sul motore di Safari (skill `controllo-ui`).

**`<details>` does not space its children with `gap`.** The content lives in an anonymous
`::details-content` box, so `gap` only separates summary from content. Use margins on the children.

**Un `<video>` che WebKit non vede non parte** (05/12, la cartolina dall'iPhone restava vuota): grande un punto o trasparente,
`play()` si ferma e i fotogrammi non arrivano, in silenzio. Chromium lo fa partire lo stesso, quindi un banco in Chromium è verde.
Un video da cui si dipinge una tela sta sotto, coperto e grande quanto lei (`.story-video`), mai nascosto. **E col risparmio energetico parte solo
dentro a un tocco** (05/12, sfondo fermo e «Non riuscito, riprova»): un `play()` dopo un evento - la scelta del file, un `seeked` -
è rifiutato. Lo si sveglia al tocco, in cattura (`wakeTheVideo`), e non lo si ferma per farlo ripartire dopo. Il banco lo rifà
con un `play()` che parte solo dentro al clic: il criterio di Chromium sul tocco dura secondi e non lo vede.

**Ogni tendina ha la sua freccia, e la disegna il fondo** (05/12, Luca: *«su qualsiasi tendina dell'applicazione»*): un
`<select>` non ha `::after`, quindi la «V» sono due `linear-gradient` nella regola `select` di `app.css`. Una regola che
ridisegna il fondo di una tendina con la scorciatoia `background:` la cancella senza un errore: si scrive `background-color`
(`TheProposalWaitsOnItsOwnScreenTest`), e una tendina stretta sposta la freccia con `background-position`.

**The CSP is strict and fails silently.** `default-src 'self'; img-src 'self' data:; media-src 'self' blob:` — no inline
scripts or styles, no external images, no CDN. A blocked resource does not error visibly; it simply
never appears. Un'immagine scelta dall'atleta si legge come `data:`, un video come `blob:` (05/12, lo sfondo della cartolina):
un `blob:` per un'immagine non si vede. **L'eccezione è una, scritta** (21/11): la registrazione e l'accesso caricano lo script e il riquadro di Cloudflare
Turnstile (l'accesso solo oltre i dieci tentativi della rete in un quarto d'ora, `SignInCheck`), e la CSP si apre a
`https://challenges.cloudflare.com` solo lì (`PageContentSecurity`). Un'altra pagina che ne avesse bisogno si
aggiunge a quel matcher, con la sua prova (`TheCheckOpensOnlyItsPagesTest`), non con una CSP sua.

**No `transform` on the fixed bottom bar.** It is correct CSS and it also hands the element to the
compositor, which mobile browsers reposition a frame late during a scroll — the bar visibly lags.
`BottomBarAndSavedTest` guards it, and it stopped a redesign that skewed the bar itself. Decoration
that needs a transform goes on `.bottom-bar::before`, which is not fixed.

**Deleting one selector from a grouped rule leaves its neighbour without a block.**
It happened to `.plan-edit-field, .plan-set-field { ... }` (the plan's edit sheet, gone since 05/10):
remove the second and the declarations go with it, so `.plan-edit-field,` stays dangling and swallows
the *next* rule, which then belongs to both. The braces stay balanced, nothing errors, no test goes
red, and the page renders: the name field simply loses its padding and the text sits outside the
pill. When a class leaves a shared selector list, check
what the list is attached to — and give what remains its own block.

**Un `var()` di un gettone che non esiste non e' un errore: e' `inherit`.** Senza ripiego, la
dichiarazione diventa «non valida al momento del calcolo», e su una proprieta' ereditata vuol dire
il colore del genitore. La data in cima alla home era `var(--muted)`, un nome mai dichiarato: usciva
bianca come il saluto, mentre il commento accanto la diceva grigia (26/09). Si rende, quindi non va
rosso niente: `EveryVarHasItsTokenTest` confronta ogni `var(--x)` con le dichiarazioni, e i
gettoni del secondo colore da leggere su fondo chiaro sono `--accent-2-text`, come `--accent-text`
per il primo.

**A `var()` inside a custom property resolves where the property is *declared*, not where it is
used.** `--metal-face` and the `--lift-edge*` ramps read `--solid`. Declared on `:root`, they read
`:root`'s `--solid` and keep it after inheriting — so every per-element `--solid:` in the sheet (the
card, `.tile`, the week column, a day with a race) did nothing for months. Nothing breaks: the face
paints, the side paints, they are simply always the page's colour, and the fallback is a colour that
suits everywhere. It surfaced only on an accent fill, and only under measurement — by eye the tile was
just "a bit dull". Composites that read `--solid` are declared on `*` so each element recomputes them;
`--solid` itself stays on `:root`, because that one really does inherit. `SolidIsPerElementTest` guards
it. The general rule: **a variable that is read by another variable is read once, at the top.**

**L'anello di Galassia è anche quello di Bento, aperto in basso** (15/12): la tela («L'anello di Galassia» in `app.js`) in Bento
disegna l'arco da 131,7° per 276,6° (`START`, `SWEEP`) con una pista spenta sotto, e la tela non è quadrata: l'altezza è quella
dell'anello (`offsetHeight`). Un altro anello acceso passa da lì, non da una tela sua.

**Un `backdrop-filter` e' un livello che il compositore rilegge e sfoca a ogni fotogramma di
scorrimento, e il raggio non conta.** La home ne aveva una trentina - `blur(1.5px)` sulle tessere,
invisibile - piu' le due barre: disegno GPU per fotogramma 2,8 ms, senza 0,4, e su Android «lagga,
pochi fps» (29/09, `docs/DECISIONI.md`). Il fondo quasi pieno fa il lavoro da solo, e
`NothingBlursWhatIsBehindItTest` tiene la proprieta' fuori dai fogli. **L'eccezione e' una, scritta** (02/12, Luca: *«Sfocatura
vera»*, poi *«effetto distorsione Liquid Glass»*): la barra in basso, con la lente `#vetro-liquido` dove si disegna (Chromium) e
la sfocatura altrove, misurate a circa 1,3 ms per fotogramma contro 0,5-0,85 senza (DECISIONI 2026-12-02 (6)). In Vetro, dove
la barra è due capsule, al suo posto ci sono i due `.bar-glass` accanto alla barra, con la lente `#vetro-capsula` (28/12). Un'altra
superficie non la prende. **Quello che sta dietro a un menu aperto in Vetro si sfoca da se'** (22/12): un `filter: blur` su `main`,
testata e piede solo con la casella spuntata, quando niente scorre; mai un `backdrop-filter` sul velo. **E un `view-transition-name` e' una radice dello sfondo**: un discendente dell'elemento che lo porta
(la barra, i suoi `::before`) vede dietro di se' solo l'elemento, e il suo `backdrop-filter` non sfoca niente, senza un errore -
la sfocatura sul `::before` della barra e' stata approvata guardando catture in cui non c'era. Il filtro va sull'elemento con il
nome, e si prova con un valore esagerato prima di dire che si vede. **E un SVG che anima il
tratteggio si ridipinge tutto, filtri compresi**: l'arco dell'anello con i suoi `drop-shadow` erano
due sfocature per fotogramma per due secondi e mezzo. Dal 28/10 l'alone non c'e' piu' (`NoGlowTest`), e
l'arco che si disegna non ha filtri (`TheRingRunsFromAccentToDetailTest`); in Galassia (13/11) la luce dell'anello e' una tela disegnata
una volta, di cui si animano solo opacita' e scala. **E la misura giusta**: `Paint` sul thread
principale non vede la GPU; una sfocatura di sfondo si vede solo con le categorie `cc,viz,gpu` e il
tempo di `Display::DrawAndSwap` per fotogramma. La prima traccia diceva «nessuna differenza».

**Un'immagine in `/img` che cambia, cambia nome.** CSS e JavaScript portano l'impronta del contenuto nell'indirizzo
(`spring.web.resources.chain.strategy.content.paths=/css/**,/js/**,/vendor/**`), le immagini no, e tutte si tengono in cache un anno
(`cachecontrol.max-age=365d`). Il 30/09 l'onda della carta del saluto è stata ridisegnata con i colori accesi, è andata in produzione, e
sul telefono di Luca restava quella vecchia: stesso nome, il telefono non l'ha richiesta. Quindi un file ridisegnato prende un nome
nuovo (`saluto-onda-pink-accesa.svg`, tolto il 15/12 con la carta del saluto) e il foglio di stile punta al nuovo; il vecchio si toglie. **E vale anche per un'immagine scritta da uno strumento** (13/12): `tools/muscle-shapes.py` aveva
riscritto le figure della mappa dei muscoli con i nomi delle sagome bianche di prima, e sul telefono i muscoli nuovi stavano sulla
sagoma vecchia (Luca: *«La silhouette del piatto è diversa»*); ora sono `*-piatta.png`, e `TheMuscleMapIsLucasDrawingTest` tiene
fuori i nomi vecchi.

**Una pagina preparata in sottofondo non deve fare niente che solo il guardarla fa** (06/11): lo script chiede le altre due pagine
della barra a telefono fermo, e la chat chiesta così segnava visti i messaggi del coach, e il pallino del fumetto si spegneva pochi
secondi dopo l'apertura della Home. La preparazione manda `X-Myono-Ahead`, e il server non fa lì quello che vale solo per chi
guarda; quando la pagina preparata si mostra, lo script lo dice (`/chat/vista`) e butta le altre pagine pronte.

**Ogni pagina intera arriva con la transizione fra documenti** (08/11): `@view-transition { navigation: auto; }` in cima ad
`app.css`, con le due barre che hanno un nome e restano ferme; fra due pagine il telefono mostrava il nero (`NoPageGoesBlackTest`).
Un elemento nuovo con `view-transition-name` deve essere unico nella pagina: due con lo stesso nome e il browser salta la
transizione, senza un errore. Non toglie un ricaricamento: per quello c'è lo scambio qui sotto (DA-FARE §86).

**Home, Calendario e Chat cambiano senza ricaricare la pagina (01/10), quindi un modulo di `app.js` non vede il caricamento una volta
sola.** La pagina nuova sostituisce il `<main>` e basta. Un modulo che prepara il contenuto (cerca un elemento all'avvio, ci appende
un ascolto sul documento, accende un intervallo) si registra in `myonoPagina` - `quando(inizia)`, ascolti con `pagina.ascolta`,
intervalli con `pagina.ogni` - e si chiama da solo al caricamento; o cerca gli elementi quando gli servono, o si riaggancia a
`htmx:afterSwap`, che arriva anche sul `<main>` nuovo. Altrimenti resta legato alla pagina di prima: la barra «Salva» del calendario
avrebbe acceso `has-save-float` sulla chat al primo tasto premuto. **E uno script nuovo dentro a una delle tre pagine** va in `SCRIPT_NOTI` e deve sapersi
caricare una volta sola (`story.js`; `health-sync.js` dal 10/12, perché il suo tag sta nel `<main>` e se ne va con lui, e la Home che
torna o si ridisegna lo carica di nuovo: la seconda copia passa la mano alla prima e si ferma), e se si aggancia a un elemento della pagina rifarsi su quello nuovo (`health-sync.js`,
`window.myonoHealthSync`, che lo scambio richiama), o la sua pagina si carica intera (`TheBarPagesArriveWithoutReloadingTest`).
Fino al 04/11 la Home dell'app si caricava intera così, e ogni tocco della barra era una pagina nera (DECISIONI 2026-11-04 (28)).
**Dal 09/11 le tre arrivano così da ogni pagina con la barra**, non solo fra loro (Alimentazione→Home era una pagina intera), e
**i moduli partono dopo il primo disegno** (`dopoIlDisegno`): un modulo non può contare di girare prima che la pagina nuova si veda,
e non deve far vedere niente di sbagliato nel fotogramma prima di lui. La pagina pronta è già letta a telefono fermo, e finché si
tocca lo schermo resta fresca (`rinfresca`). Misurato con il dito, telefono simulato: Home→Calendario da 517 a 187 ms al primo
fotogramma (DECISIONI 2026-11-09 (12)).
**E una pagina di un altro rilascio non si scambia** (03/12, `releaseOf`): se `app.css` o `app.js` della pagina nuova hanno
un'altra impronta, si carica intera - un'app aperta durante un deploy vestiva il contenuto nuovo con lo stile e lo script
vecchi. Dal 23/12 conta anche `data-style`: la Home ha una pagina per stile. **Lo stesso per la seduta** (29/12): ogni risposta a htmx dice i
suoi due file (`X-Page-Files`), e se non sono quelli della pagina (`myonoPageFiles`) la seduta si ricarica invece di prendere la carta, mai
sopra qualcosa che andrebbe perso; un pezzo nuovo della seduta che tiene in pagina qualcosa di non salvato si aggiunge a
`somethingToLose` (DECISIONI 2026-12-29 (14)). **Una pagina pronta risponde al suo indirizzo intero**
(`chiaveDi`), non al percorso: `/dashboard` pronta apriva «Oggi» anche per `?tab=feed`. Un parametro nuovo della Home che dice solo dove
aprirla va in `DOVE_SI_APRE`, uno che cambia quello che il server disegna no. **E gli avvisi che lo scambio cambia sono quelli sopra al
`<main>`** (`avvisiDelGuscio`): la Home ha i suoi dentro (DECISIONI 2026-12-23 (2)). **E quello che le richieste leggono dalla testata viaggia con la pagina nuova**: il gettone dei moduli (`meta[name="_csrf"]`) lo
scambio lo copia, perché la pagina nuova può arrivare con un'altra sessione. Il 06/10, dopo un rilascio, la testata mandava il
gettone della sessione di prima e ogni messaggio della chat era un 403 (DECISIONI 2026-10-06 (8)). Una riga nuova nella testata
che uno script legge a ogni richiesta va copiata anche lei. Lo stesso per la barra in basso, che resta: il pallino sul fumetto di Myono e il nome del
collegamento lo scambio li prende dalla pagina nuova (`[data-bar-chat]`, 05/11), o aperta la chat il pallino restava acceso. **E un comando che deve lasciare la pagina dov'è** (05/11, la X di una data sulla
Home: *«non deve ricaricare a vista e non deve spostarsi la vista»*) porta `data-stay` sul suo modulo: sulle tre pagine parte in
sottofondo e il contenuto rimandato si scambia fermo, con la vista dov'era (`restaQui`). Solo se il server rimanda alla stessa
pagina; altrimenti torna la pagina intera.

**Uno scambio `outerHTML` di una carta sotto agli occhi fa saltare la pagina, e la colpa non è di nessuno script** (09/11): il
browser ancora la vista (`overflow-anchor`) a una cosa dentro la carta che se ne va, e ne sceglie un'altra più sotto - «Conferma»
su un pasto tolto mandava giù la Home di 1010 punti, senza una sola chiamata a `scrollTo`. E una piega aperta arriva chiusa,
perché il server non sa che lo era. La carta dell'alimentazione apre le sue pieghe nel testo della risposta e spegne l'aggancio
durante lo scambio (app.js, in coda al modulo di «Pasto»): una carta nuova che si scambia intera sotto agli occhi fa lo stesso.
La seduta di palestra, che si scambia a ogni spunta, l'ha spento sempre (`#workout-tracker`, 29/12). **E un `<details open>` che
arriva con uno scambio manda `toggle` come se qualcuno l'avesse aperto**: chi ascolta l'apertura ricorda quale era già aperto (dal
28/12 al 29/12 ogni spunta portava la pagina in cima all'esercizio).

**Una spunta si accende al tocco, e chi ne ha bisogno ascolta `set-ticked`** (29/12, `ticks.test.mjs`): `half`, `done` o `undone`, detto
una volta sola, dopo la validazione. Il recupero parte su `done`. Non un ascolto dell'invio: un tocco mentre la carta viaggia aspetta e
riparte da solo, e un invio rifatto da uno script non dice a htmx quale bottone è (il nome lo mette `htmx:configRequest`).

**Un'ancora che deve vincere sulla posizione di prima porta `data-anchor-wins`** (02/11). Il modulo che rimette la pagina
dov'era (app.js, «la pagina si ricorda dov'era») lo fa a ogni caricamento dello stesso percorso, ancora o no: e' voluto per i
rimandi dell'agenda, che portano un'ancora e vogliono il pixel di prima. «Pasto» della barra delle azioni, toccato dalla home,
tornava al punto di prima invece che ad «Alimentazione». Un indirizzo che e' una destinazione segna il suo elemento, e lo
script ce lo tiene fino al primo tocco (`TheMealArrivesAndWaitsInTheOpenTest`). **E una pagina fatta di schermate in fila
sullo stesso percorso porta `data-starts-at-top`** (07/11): le card del test sono tutte `/il-test`, e la card nuova si apriva
all'altezza della vecchia, sul bottone in fondo; con il segno il modulo non rimette niente (`TheTesterMessageTest`). **E un'ancora toglie il fuoco** (07/11): a
caricamento finito Chromium porta il fuoco all'elemento dell'ancora e, se non lo prende, lo toglie a chi l'aveva - la casella del
pasto data all'arrivo lo perdeva un millisecondo prima di «load». Un fuoco su una pagina con l'ancora si ridà dopo «load». E su
iPhone la tastiera si apre solo per un fuoco dato dentro al tocco: chi la vuole aperta su un'altra pagina la apre nel tocco, su
una casella di passaggio (`.keyboard-bridge`, DECISIONI 2026-11-07 (19)).

**Un `:has()` che non è l'ultimo pezzo del selettore costa caro, su una pagina che si anima.** `.box-comment:has(.advice-more[open])
.ai-feedback` faceva ricalcolare al browser lo stile di ~870 elementi della Home a ogni fotogramma delle animazioni d'arrivo, 25 ms
l'uno su un telefono simulato (01/10, «il cambio di pagina è troppo lento», `docs/DECISIONI.md` 2026-10-01 (6)). Uno stato che
governa i discendenti di un contenitore lo mette lo script sul contenitore, come classe (`is-advice-open`); il `:has()` resta per un
elemento che cambia aspetto lui solo (`.programme-pill:has(input:checked)`). Il controllo si fa con la traccia del browser:
`UpdateLayoutTree` a ogni fotogramma con centinaia di elementi è il segno.

**Le spaziature sono sulla scala degli 8, con il 4 per le cose fitte** (Luca, 29/10, dal mock B). Un margine, un'imbottitura
o un `gap` nuovo in pixel e' 4, 8, 16, 24, 32…: `SpacingIsOnTheScaleTest` rifiuta il resto. Fuori restano i negativi, che
compensano un bersaglio allargato a 44, e le misure ricavate da un conto, elencate nella prova con il perche': una nuova si
scrive li', o non passa (DECISIONI 2026-10-29 (2)).

**Il movimento ha un vocabolario solo: tre durate e due curve, in `:root`** (Luca, 02/10, dai mock «Myono in
movimento»: un sistema per tutta l'app, carattere energico). `--motion-tap` 120 ms per il tocco, `--motion-in`
240 ms per un elemento che entra, `--motion-big` 420 ms per una pagina o una festa; `--ease-snap` per quello che
arriva (scatta e rimbalza un poco), `--ease-exit` per quello che se ne va (secco). Un'animazione nuova li usa
invece di scrivere i suoi millisecondi, si spegne con «riduci movimento», anima solo `transform` e `opacity`, e
si misura su Android prima di andare su `main` (la home che scattava, `docs/DECISIONI.md` 2026-09-29 (7)). Non
si anima mai un testo mentre lo si legge, e della barra in basso solo due cose: la campana, e **la barra che si stringe
scorrendo** (Luca, 02/11), l'unica eccezione al «solo `transform` e `opacity`» - larghezza, altezza e margini, perché un
`transform` sulla barra fissa la fa arrancare (2026-11-02 (16)). E il quadrante dell'energia cambia `color` a scatti, due volte in una salita (30/12). **La seconda eccezione è l'onda delle barre di avanzamento** (02/12): si scopre con un `clip-path` sul suo
`::before`, e la pista che la segue sposta `left` e `width` sull'`::after`: strisce alte dieci punti, due secondi e mezzo al primo
ingresso, perché uno `scaleX` sulla scatola stirava le gobbe; le lineette della barra delle calorie (24/12) si scoprono allo stesso
modo (`ticks-fill`). **La terza è l'anello di Bento** (15/12): la tela si scopre lungo l'arco con un angolo in una maschera conica, una volta (DECISIONI 2026-12-15 (10)). Il primo uso: la seduta
trascinata nell'agenda, il cerchio a 1,6 volte (`TheMotionHasOneVocabularyTest`). Il secondo, le transizioni:
fra Home, Calendario e Chat la pagina entra dal lato dell'icona (`data-arrive-from`, 2026-10-02 (9)), **già piena e mai da
opacità zero** (05/11: il fondo scuro fra le due pagine sembrava un ricaricamento), **in `--motion-in` e non più `--motion-big`**
(09/11: con la pagina al primo fotogramma, lo scatto da 420 ms la faceva sembrare ancora in arrivo), e un foglio sale dal fondo. **E un'animazione
fatta in JavaScript conta il tempo un fotogramma alla volta, con un tetto** (`FOTOGRAMMA_MAX`): un blocco del cambio di pagina la
ferma per un attimo invece di farla saltare avanti. **Su una cosa attaccata a un bordo il rimbalzo si scrive in punti nei passi, non con `--ease-snap`**:
in percentuale la curva va oltre di un decimo della corsa, e un foglio alto 580 si staccava di 58 punti dal fondo.
Dal 02/10 ci sono tutti e quattro i gruppi (2026-10-02 (13), (14), (15)). **Una figura che si anima quando la si
guarda usa `data-when-seen`**, e se deve succedere una volta sola porta anche `data-seen-once` con una chiave: lo stato
senza `is-visible` e' quello finito. **Una festa e' un segno, non un'animazione scritta nella pagina**
(`fragments/fest :: mark`): una chiave per evento e un limite di freschezza, e app.js la fa una volta. **Le feste sono in
CSS, non in Lottie** (03/10): una libreria da 60 KB e un file per festa da far disegnare, contro poche regole che prendono
da sole i colori della tavolozza. Una festa nuova si scrive con gli stessi pezzi, **e con la sua icona** nel segno
(03/10): lo script la copia nel disco, perché le sagome stanno nei template e lui non le sa disegnare.

**Una foto parte piccola da sola, e un modulo HTMX che manda foto si segna** (05/10). Ogni `<input type="file">` con un
nome e `accept` di immagini e' ridisegnato da `app.js` a 2048 punti prima dell'invio, senza scrivere niente: un campo
nuovo e' coperto. Un modulo HTMX che manda foto porta `data-photo-watch`, le due frasi (`data-photo-sending`,
`data-photo-lost`) e un posto `data-photo-lost-here` dentro di se', o torna a dire «Sto stimando…» su una foto che non
parte (`ThePhotoLeavesSmallTest`). Dal 06/10 ogni modulo con foto e' cosi', anche quelli che finiscono su un'altra
pagina: il server risponde `HtmxRedirect.answer` (§35). Il lato e' quello di `ImageShrink.MODEL_EDGE_PX`: chi cambia uno cambia l'altro.
**Dieci foto in una richiesta sola si fermano al 28%** (14/10): dal «+» di un allenamento il modulo porta anche
`data-photo-one-by-one`, e `app.js` manda una foto per richiesta (`batch`, `part`, `of`) che il server tiene fino
all'ultima (`PhotoBatches`), con le frasi `data-photo-sending-many` e `data-photo-lost-many` (`%N%`, `%OF%`). Un
modulo che manda piu' foto si segna cosi', e il suo handler legge i tre numeri (`ChatController.screenshotOnto`).
**E la lettura dopo l'invio si stima a tempo** (01/11): un modulo con `data-read-seconds` (i secondi a foto) mostra «Leggo… 37%»
fino a 95, con una foto e con piu' foto, da una funzione sola (`letturaATempo`). Una percentuale che non misura niente, e lo dice
solo il commento: chi la usa per una lettura che ha un avanzamento vero la sostituisce.

**Un campo che sceglie un esercizio dal catalogo porta `data-catalog-field`, e accanto, nello stesso contenitore, un
campo nascosto `data-catalog-id`** (04/10). Il menu a tendina di `app.js` ascolta sul documento e non chiede altro;
`data-catalog-suggest` porta la frase di «Intendevi…?». Chi rinumera i nomi dei campi (`reindex`, `renumber`)
rinumera anche l'id, o la scelta finisce sulla riga accanto; il server decide comunque (`CatalogLink`). Lo tiene
`ANameFieldOffersTheCatalogueTest`.

**Un comando che apre il catalogo con i filtri porta `data-catalog-open` con l'indirizzo del foglio** (25/11, `catalogo.js`): il
foglio arriva in `#trend-slot`, e la scelta va a chi l'ha aperto - un `form[data-catalog-adds]` (gli id come `catalogId`, un nome
scritto come `name`, e il modulo parte), il campo di `data-catalog-for` (vuoto: il campo accanto) o le carte della creazione
(`data-catalog-cards`). Una pagina nuova che lo usa ha il suo `#trend-slot` fuori da ogni bersaglio di scambio, e senza script il
comando fa quello di prima. Le regole del filtro sono funzioni pure, provate in `mobile/tests/catalogo.test.mjs`.

**Le schede della home sono un carosello che scorre il browser** (14/12 notte, DECISIONI 2026-12-14 (9); Davide: *«Quello
della settimana va bene fallo identico»*): una pista con lo scroll-snap (`.home-track`, una `.home-slide` per cartiglio), come
`.week-track`, e nessuno script che segue il dito - quello del 14/12 sera, che spostava le carte con un `transform`, sull'iPhone
non scorreva. `home-tabs.js` segue solo quale pagina è in vista (`scroll`, `scrollend` o un attimo di quiete), tiene la pista
alta quanto lei, scorre la pista al tocco su un cartiglio; sulla home `indietro.js` non prende il bordo. Un gesto di lato dentro
una carta (un carosello, un grafico) tiene il suo con `overscroll-behavior-x: contain` o `touch-action: pan-y`, non con uno
script. Si registra in `myonoPagina`, perché la home arriva senza ricaricare. Le regole sono funzioni pure, provate in
`mobile/tests/home-tabs.test.mjs`. **E una scatola che scorre non ha mai `pointer-events: none`** (14/12 notte, *«lo scorrimento in app non va
proprio»*): Chromium la scorre lo stesso dal figlio che prende il dito, WebKit no. Quello che sta sotto e deve prendere un tocco lo
trova lo script dalla posizione del dito (`tabUnder`). **E niente `filter` su una cosa alta quanto una scheda che scorre** (15/12,
*«Lo scorrimento di feed e attività recenti è pessimo»*): il `drop-shadow` sulla cornice di ogni scheda faceva fotogrammi da 83 ms;
il filtro sta sulla striscia del cartiglio, il resto è bordo e ombra (`TheHomeScrollsLikeTheWeekTest`). **E una figura animata in
una scheda accanto aspetta di entrare** (*«le animazioni partono solo per il fascicolo visionato»*): il modulo delle figure guarda
anche se è a lato dello schermo (`beside` in `app.js`); una figura nuova con `data-when-seen` o `data-countup` è coperta da sé. **E ogni
arrivo su una scheda la rianima** (15/12, DECISIONI 2026-12-15 (2)): `home-tabs.js` manda `home-part-change` a scheda ferma, la
scheda che esce torna al primo fotogramma (`is-held`, i numeri a zero) e quella che arriva anima da capo; uno script nuovo che
anima in una scheda ascolta quell'evento, non lo scorrimento. **E una pista con lo scroll-snap non cambia misura mentre scorre**
(*«Continua a scattare i fascicoli 2 e 4»*): WebKit la rimette di colpo sulla pagina più vicina; l'altezza si prende a scheda
ferma. Una classe messa a ogni fotogramma si scrive solo se cambia (`sliding`): riscritta uguale fa ricalcolare lo stile.

**Un'animazione infinita non sta su una forma dentro un disegno** (15/12, *«Android lo scorrimento è ancora pessimo»*, *«Anche su
iPhone»*): un `path` o un `circle` animati si ricalcolano, si impaginano e si ridipingono a ogni fotogramma sul thread
principale, e le stelline della Home facevano scattare le schede. Un disegno che si muove è un `<svg>` suo e si anima intero, con
`transform` e `opacity` (le stelline: `span.ico-ai`, tre `<svg>`). `NoDrawingAnimatesInsideTest`.

**Un numero che cresce cambia il valore del suo nodo di testo, non lo sostituisce** (15/12, *«sono ancora scattose le
animazioni»*): `textContent` a ogni fotogramma toglie e rimette un nodo, e con un `:has()` sulla radice il browser ricalcola lo
stile di tutta la pagina - 24 fotogrammi lunghi entrando in «Alimentazione». Un'animazione nuova che scrive un testo passa da
`setText` in `app.js` (`mobile/tests/set-text.test.mjs`).

**Nessuna barra di scorrimento, in nessuna scatola** (14/12, Davide: *«deve sparire ovunque»*): la regola è una, in cima ad
`app.css`; una scatola nuova che scorre non ne scrive una sua.

**Il tocco su una piega passa da `pieghe.js`** (10/12): un ascolto solo sul documento, che fa clic sul comando della piega
quando il dito cade sulla sua faccia. Uno script nuovo non scrive un suo «tocca la testata e apri»: segna la faccia con
`data-fold-face`. Le regole sono funzioni pure, provate in `mobile/tests/pieghe.test.mjs`.

**Su iPhone un tocco toglie il fuoco al campo prima del click.** WebKit manda il `mousedown` anche dopo un `pointerdown`
fermato, Chromium no: un elenco che si chiude all'uscita dal campo si chiudeva sotto al dito, e il nome scelto restava
quello scritto a metà (12/10, il menu del catalogo). Chi chiude qualcosa su `focusout` guarda se il dito è lì sopra e
aspetta il click; e il banco rifà l'ordine di WebKit, perché il dito vero di Chromium sceglie anche sul codice rotto
(DECISIONI 2026-10-12 (5)).

**`scale` e `translate` si compongono sopra a `transform`, attorno al `transform-origin`** (01/11, la cartolina): su un elemento
che porta la posizione nel `transform` con l'origine al suo posto di partenza, una `scale` ingrandisce anche la strada fatta, e
l'elemento scappa dal dito e salta quando la si toglie. Una misura che deve seguire la posizione va nello stesso `transform`.

**Una voce di una tendina si toglie, non si nasconde** (01/11): Safari su iPhone ignora `hidden` (e `display: none`) su un
`<option>` e la mostra nella sua lista nativa; Chromium no, quindi nel banco sembra giusto. Lo script la toglie e la tiene da
parte sull'elemento, per rimetterla (`app.js`, i campi della disciplina; `AnOptionIsTakenOutNotHiddenTest`).

**Due `function` con lo stesso nome nello stesso modulo: vince la seconda, anche dove si voleva la prima.** La pillola del
recupero aveva `orologio` per scrivere «1:27» e `orologio` per leggere «1:30»: contava «87» e a zero scriveva «NaN VAI»
(12/10). `NoScriptDeclaresAFunctionTwiceTest` lo rifiuta.

**Il GPS di un'attivita' dal vivo passa da `gpsSource` (run.js), mai da `watchPosition` scritto nella pagina** (lotto 5,
15/10). **E i suoi metri nel tempo passano da `addToTrail` del nucleo, e vanno nel corpo del salvataggio** (26/12): le
ripetute non lo facevano, e un allenamento a blocchi registrato col GPS non aveva il grafico del passo. Una pagina nuova dal vivo
con il GPS tiene il passo nella copia e lo manda (`trailSeconds`, `trailMeters`). Prima di START e' il GPS della pagina, che fa chiedere il permesso; da START, nell'app, e' il telefono, che tiene
i punti anche a schermo bloccato e li da' alla pagina quando torna. Una pagina nuova con il GPS (l'Hyrox dal vivo, il
CrossFit con la corsa) usa la stessa sorgente e tiene `phoneSeq` nella copia, o a schermo spento torna a contare il buco
in linea retta; e `onFix(position, quiet)` disegna solo all'ultimo punto di una consegna (`run-background.test.mjs`). **E rispetta il GPS spento** da «I tuoi consensi» (23/10): la pagina porta `data-gps-off`, la sorgente non chiede
niente e `gps.off` dice di scrivere `noGps.off` invece di «questo browser non la condivide».

**«Indietro» porta alla pagina di prima, e il collegamento e' solo la riserva** (26/10, `indietro.js`): la pila delle
pagine della scheda in `sessionStorage`. Una pagina nuova con «Indietro» usa `fragments/back-link :: back(padre)` e non
scrive un suo `history.back()`; un foglio che si apre da un parametro porta `data-sheet-autoopen-drop`, o tornando si
riapre. Fino al 26/10 il collegamento al padre era tutto, e la pagina di un esame tornava all'elenco e non alla voce. Un
collegamento che scorre fra pagine sorelle (l'esame prima e quello dopo) porta `data-back-replaces`: sostituisce la pagina,
nella pila e nella storia, e «Indietro» torna al padre comune. **Un collegamento che deve portare a un indirizzo preciso, anche dalla pila, porta `data-back-exact`** (16/12, `fragments/back-link :: backExact`): al tocco la sua destinazione prende il posto della pagina sotto nella pila (`tornaA`), e la navigazione prosegue. La proposta di un piano tornava alla prima domanda invece che a «Che giorni puoi?». **E un indirizzo riscritto con `replaceState` lo dice alla pila** (16/12, `window.myonoBackRename(prima)`): il cartiglio della Home riscrive l'indirizzo, e la pila teneva `/dashboard?pasto`, così «Indietro» da un allenamento tornava al foglio del pasto. Il cartiglio toglie anche le parole dei fogli dall'indirizzo (`home-tabs.js`, `addressOf`).

**Sopra ogni tastiera c'è il suo tasto, «Fatto»** (03/12 per i numeri, dal 05/12 ovunque: `[data-keyboard-done]` nel guscio, il
modulo in `app.js`): un campo nuovo in cui si scrive è coperto da sé se è uno di `TYPED` (testi, aree di testo, numeri; non date e
ore, che hanno la rotella del sistema). Ha lo stile della tastiera del telefono (`is-ios`, `is-android`, il tema del telefono): **la
forma e il colore di un suo tasto** (06/12: la pastiglia azzurra del 05/12 non lo era), con la parola, non dei bottoni della casa; c'è solo con la tastiera a schermo (la vista visibile più bassa di quella
piena); **sta appena sopra la tastiera, a destra, ovunque** (05/12, Luca: *«Sopra la tastiera OVUNQUE»*; per qualche ora
era nell'angolo in alto dello schermo, e non andava): la cima della tastiera la dice la vista visibile, e lo script scrive la
posizione in `--keyboard-done-top` a ogni suo passo; **in un foglio aperto
lo script lo sposta nel foglio** (`placeFor`): nel guscio restava sotto al `<dialog>`. Il clic che segue il suo tocco si mangia, o cadeva sulla barra in basso; e rimette la
vista dov'era al tocco della casella. Nella seduta la casella toccata si ferma sotto la testata ferma.

**Mentre si scrive in fondo a una carta, è la carta che prende l'altezza che i tasti lasciano** (29/12, `meal-box.js`, il pasto sulla Home):
`<html data-writing-meal>` ferma la pagina in cima, `--writing` è l'altezza, e quello che non ci sta se ne va un passo alla volta (0-3).
La prima stesura alzava la casella con `position: fixed`: un antenato con `clip-path` (il fascicolo) la taglia, la pagina le scorreva sotto e
restava il buco al suo posto (*«Sei incompetente»*, con due video). Lo spazio si misura dal fondo della pagina, che vale per la tastiera che la
copre (il browser) e per quella che la accorcia (le app).

**Un `<svg>` posizionato con `inset` ha anche `width` e `height` scritte** (29/12): con `auto` Chromium lo stende nella scatola, Safari prende
la misura dal disegno, e gli anelli dei macro stavano 10 punti fuori dalla loro scala su ogni iPhone. Qui si vede solo con WebKit
(skill `controllo-ui`).

**Un'attesa che si chiede da sola passa da `.plan-create-poll`** (29/12, `keep-asking.js`): la risposta porta la domanda dopo, e una sola persa
(rete, app dietro un'altra) fermava la pagina per sempre. Dopo 10 secondi, o al ritorno nell'app, la domanda si rifà.

**Un campo si mette a fuoco solo quando è `visible`**: le sezioni della Home che arriva senza ricaricare
sono nascoste per un istante, e il fuoco dato lì si perde. **Un testo che cresce porta `data-grows`** (`"send"`: Invio manda), con il tetto in
`max-height`; l'aria sopra e sotto è bordo trasparente, non imbottitura, o la riga scorsa via si vede ancora a metà.

**Un numero che cresce porta `data-countup`, e se ha il separatore delle migliaia o e' un'ora lo dice** (23/10):
`data-countup="thousands"` («2.134», rimette il separatore che trova) o `data-countup="hm"` («5h 24m»). Senza la forma
dichiarata un numero con le migliaia resta fermo: lo script non indovina la lingua che il server sa.

**Lo schermo acceso passa da `window.myonoSchermoAcceso(acceso, quandoNonSiPuo)`** (app.js, 23/10): nell'app `keepScreenOn`
del pezzo nativo, nel browser il Wake Lock. La usano la corsa dal vivo (`run.js`) e il microfono mentre ascolta; una pagina
nuova che non deve spegnersi la chiama, e la lascia quando ha finito (`TheMicTakesYouToTheChatTest`).

**Una dettatura si chiude da ogni uscita, non solo dal suo microfono** (02/11): finché il riconoscimento è aperto il telefono
tiene il microfono, e su iPhone la musica delle altre app resta ferma - *«il microfono rimane attivato [...] non posso riattivarla
dal tasto rapido delle cuffiette»*. Ogni modulo che detta ha una chiusura sola con `abort` (`smetti` per la chat, `chiudi` per la
casella del pasto), e la chiamano il modulo della sua casella mandato (`submit` in cattura, prima di htmx), la pagina nascosta e
la pagina che cambia. **Il secondo tocco e il microfono dimenticato** (cinque secondi senza un risultato nuovo,
`window.myonoSilenzio`, `SILENZIO_MS`; non col dito giù) passano invece da `ferma`, con `stop`: le ultime parole arrivano nella
casella, il microfono si libera, e **non parte niente** - aspetta la freccia. **Il dito sul microfono è una regola sola per i due**
(`window.myonoDito`, 02/11, (37): *«il microfono deve funzionare esattamente come funziona in questa chat»*): toccato ascolta e
continua da solo, tenuto più di `TIENI_MS` ascolta finché è giù e alzato manda, spostato via lascia perdere; il click dopo il dito si
mangia. E un secondo giro **aggiunge** a quello che c'è nella casella, non lo scrive sopra. Un campo nuovo che si detta passa da lì,
e il suo microfono ha `touch-action: none`, o un dito che si muove di un pelo annulla la dettatura tenuta. **E un ascolto
comincia solo dentro a un tocco, nella pagina dove sta il dito**: nessuna pagina accende il microfono da sola quando
arriva - la chat ricaricata con `?detta=1` lo faceva,
e su iPhone il tocco fuori dalla Home *«annulla totalmente la cattura e la trascrizione audio»* (Luca, 02/11). La chat
arriva senza ricaricare da ogni pagina con il guscio (`myonoVersoLaChat`), così la sessione aperta dal tocco resta viva
(`EveryWayOutLetsGoOfTheMicTest`, DECISIONI 2026-11-02 (30), (33) e (37)).

**La chat vocale è l'eccezione scritta a due di quelle regole, e solo dentro di sé** (25/11, in prova; DECISIONI 2026-11-25):
lì la domanda **parte da sola** dopo una pausa, senza la freccia, e il microfono **si riapre da solo** dopo ogni risposta,
senza un tocco. Valgono solo in una chat vocale aperta con un tocco sul suo bottone, e finiscono con lei; fuori, la dettatura
è quella di sopra. Sta nello stesso modulo del microfono della chat (il riconoscimento è uno) e passa da `ascolta` e
`smetti`: un terzo modo di aprire il microfono non si scrive. Tre cose che chi la tocca deve tenere: **mentre il coach parla
il microfono è chiuso** (`abort` prima di mandare, e si riapre `VOICE_REOPEN_MS` dopo l'ultima parola), o il telefono
risponde a se stesso e ogni risposta è una domanda pagata; **ogni uscita chiude voce e microfono insieme** (`closeVoiceChat`:
«Termina», la pagina nascosta, la pagina che cambia, un errore), perché la pagina cambia senza ricaricare e la sintesi
continuerebbe a leggere sulla Home; **quello che si legge e cosa si fa dopo lo dice il server** (`data-spoken`,
`data-voice-next` sul filo), mai il testo di un fumetto. Dove il telefono rifiuta di riaprire il microfono senza un tocco la
barra dice «Tocca per parlare»: non si insiste con un altro `start`. E in un'espressione regolare di `app.js` niente
asterisco davanti alla barra: `ScriptSource` toglie i commenti, e lo leggerebbe come la fine di uno.

**I nomi nel codice sono in inglese: funzioni, costanti, variabili, file** (Luca, 25/11, viste le funzioni della chat
vocale - `apriVocale`, `chiudiVocale`: *«le funzioni devono essere in inglese, il repo è in inglese»*, e *«i doc possono
rimanere in italiano, il codice in inglese»*). In `app.js` molti nomi di prima sono in italiano (`smetti`, `ascolta`,
`misura`): **non si imitano**. Uno script nuovo o una funzione nuova nasce con i nomi in inglese anche accanto a quelli; i
nomi vecchi restano finché non si decide di rinominarli, e non si rinominano di passaggio (le prove li cercano per nome).
La chat vocale e il suo ponte sono stati rinominati lo stesso giorno (DECISIONI 2026-11-25 (4)).

**I caroselli sono di `carousel.js`** (13/12): lo scorrimento è del browser (scroll-snap), lo script tiene testata, frecce e pallini
sulla pagina in vista, con le parole che la pagina porta, imposta ogni `[data-carousel]` una volta (anche quando arriva con HTMX) e
manda `carousel-change` quando la pagina cambia.

**La mappa dei muscoli ha uno script suo, `muscle-map.js`** (13/12): nella vista grande un tocco su un muscolo lo borda e
scrive sotto nome, quota e chili, presi dagli attributi che il server ha messo sul tracciato. Non scrive una parola sua.

**La sagoma del recupero ha due disegni nello stesso riquadro** (24/12, al posto del corpo in 3D del 23/12): il piatto (2D) e
l'anatomico (HD). L'interruttore `[data-recovery-turn]` mette o toglie `data-view="anatomy"` sulla `.recovery`, che mostra
l'`svg.is-anatomy` di ogni vista e nasconde l'altro, e lo dice all'account (`POST /appearance/figure`): la pagina dopo nasce già
così dal server (`recoveryAnatomy`). **Le immagini del disegno anatomico stanno in `data-href`** finché il disegno in vista è il
piatto, e `app.js` le passa a `href` al primo tocco: scritte subito in `href` le chiederebbe ogni Home, mezzo megabyte per un disegno
che non tutti aprono (`TheVetroHomeTest`). **Chi cambia quello che la Home mostra senza ricaricarla butta le pagine preparate**
(`figure-changed`, come `style-changed`), o tornando indietro si rivede quella di prima. Il colore
sta sotto le fibre, che gli fanno da maschera e gli stanno sopra moltiplicate, come nella vista grande della mappa. Un segno nuovo
della sagoma si scrive una volta nel frammento: i due disegni escono dallo stesso giro.

**Chi chiede una cosa alla volta usa `steps.js`, e «Indietro» è di `indietro.js`** (28/12, dai tester: *«premendo indietro si viene
rimandati all'inizio»*). Ogni modulo a passi aveva la sua risposta, o nessuna. Adesso: un passo è una voce della storia del browser,
quindi freccia, gesto e tasto del telefono tornano tutti al passo prima; le risposte si tengono a ogni cambio (`data-steps-keep`, in
sessionStorage, per indirizzo, un giorno al massimo) e tornano comunque si arrivi alla pagina, tranne dove il modulo lo ha riscritto
il server; finito il giro si buttano (`data-steps-ends`). Un modulo a passi nuovo prende i segni e non scrive una pila sua. La
freccia di quelle pagine è `a[data-back]`. Un modulo con `data-steps-version` ha anche
`autocomplete="off"`, o tornando con il tasto del telefono il browser rimette le spunte di prima. **Chi porta indietro da uno script passa da `goBackTo`** (`indietro.js`): un
`location.assign` aggiunge una voce, e il tasto di Android dopo la freccia riportava avanti. **«Qual è lo sport principale?» ha `plan-main.js`**: disegna la settimana con le
divisioni già scritte nella pagina dal server (`data-weeks`), mai rifatte nello script. **«Quale scheda, che giorno?» ha `plan-cards.js`** (29/12): un foglio solo per tutti i giorni, e il campo
nascosto di ogni riga (`data-steps-kept`) è la risposta; figura e parole della riga si copiano dalla scheda scelta, mai scritte dallo script.

**Le domande della palestra hanno uno script loro, `gym-brief.js`** (30/11): la durata a slider e la carta delle tre domande con
i suoi tre fogli, per la creazione di una scheda, che include `goal`, `session` e `wishes` (fino al 28/12 anche per «Nuovo piano»).
Una pagina nuova con quelle domande include il frammento e carica lo script; non ricopia le funzioni.

**Chi ascolta o legge ad alta voce non chiede al browser: prende quello che il modulo del microfono ha in mano** (25/11,
DECISIONI 2026-11-25 (3)). Nell'app Android la WebView non ha il riconoscimento della voce, e lo fa il pezzo nativo:
`native-voice.js`, caricato **prima** di `app.js`, lo veste con le stesse due cose del browser (`myonoNativeVoice`: `Recognition`,
`synthesis`, `Utterance`), e il modulo del microfono sceglie una volta, in cima (`nativeVoice`). Un `window.SpeechRecognition` o un
`window.speechSynthesis` scritti altrove nel modulo funzionano nel browser e nell'app Android no, senza un errore. Il ponte
c'è solo dove il pezzo nativo ha tutti i suoi metodi: un'app installata prima resta com'era. Si prova in
`mobile/tests/native-voice.test.mjs`, con un pezzo nativo finto: è l'unico script della pagina, con `run.js` e `indietro.js`, che
gira davvero in una prova.

**Un 429 o un 503 a una richiesta htmx lo dice un modulo solo di `app.js`** («I rifiuti che si vedono», 15/11): il tracker
e ogni `form[data-autosave]` riprovano da soli tre volte e poi «Riprova», il riquadro del coach (`.box-comment`) dice
«occupato», un modulo mandato tiene il testo e mette la frase nel suo posto dei rifiuti o subito dopo di sé. Un modulo nuovo
è coperto da sé; un gestore suo di `htmx:responseError` per quei due stati sarebbe una seconda frase sopra la prima. Le frasi
stanno nella testata (`meta name="myono-busy-*"`), mai scritte nello script (`TheBusyRefusalsAreSaidTest`). **Una
ripartenza rilegge il modulo dalla pagina** e porta da sé solo il bottone premuto: con la fotografia del rifiuto un campo
salvato nel frattempo tornava al valore di prima. E vale solo per i rifiuti dati prima di scrivere: chi aggiunge un 429 o
un 503 dopo una scrittura lo sa. Il banco è `docs/lavoro/mock-mobile/rifiuti/banco.mjs`.

**Un'attesa che chiede al server non si ridisegna** (05/12, `plan-create :: draftPoll`): a rifarsi è un poller piccolo, che prende
il posto di sé stesso, e quello che cambia arriva fuori banda (`hx-swap-oob`, la barra di `proposal-wait :: progress`). La
schermata intera tornava ogni due secondi e le sue animazioni ripartivano da capo: le frasi da tre secondi dicevano sempre la
prima (*«Dice solo "leggo il tuo profilo"»*). Una barra che cresce fra due risposte ha l'id anche sulla scatola che si riempie,
così htmx rimette la classe di prima e la larghezza scivola; e non parte da `fill-0`: senza una tacca accesa sembra ferma.

**Un passo che cambia non sposta la pagina** (05/12, Luca con un video: *«devono rimanere ferme, costanti le visualizzazioni
delle schede, non deve spostarle a caso»*): il passo nuovo compare dove c'era il vecchio, senza `scrollIntoView` e senza fuoco
(che apre la tastiera). Uno script di passi che toglie `hidden` lo dice prima con `window.myonoStepChanging(form)`, o il modulo
qui sotto lo fa scorrere fino in fondo; e se la cima del modulo è sopra lo schermo chiama `window.myonoKeepTheStepInView(form)`,
che la porta sotto la barra. Era il salto doppio a ogni «Avanti» della creazione guidata (DECISIONI 2026-12-05 (14)).

**Quello che si apre si fa vedere fino in fondo, e lo fa un modulo solo di `app.js`** (19/10, DECISIONI 2026-10-19 (2)): un
`<details>` aperto o un elemento che perde `hidden` dopo un tocco, solo se il fondo esce da sotto, nella pagina o nel corpo di
un foglio. Chi scopre qualcosa con `hidden` è coperto; **con una classe no**, e non va inseguito con uno `scrollIntoView` suo.
Un ascolto che chiude le altre pieghe quando una si apre passa da `window.myonoTieniFermo(aperta, chiudi)`, o il sommario
toccato scappa sotto al dito; e la carta intorno conta solo se ci sta tutta, perché una carta che contiene un modulo intero
mandava la pagina alla sua cima.
**Un esercizio della seduta no: si apre sempre in cima, sotto la carta «In esecuzione»** (28/12, `window.myonoExerciseOnTop`,
`AnExerciseOpensAtTheTopTest`), anche tornando verso l'alto. Una cosa nuova che sta ferma sullo schermo entra in `limiti`, o
quello che si apre ci finisce sotto.

**In Vetro la barra in basso e' il carosello della Home** (22/12): le parti (`.bar-part[data-home-part]`) hanno tutte l'indirizzo della
Home, quindi la pagina non le conta come icone sue. La cella accesa la tiene `home-tabs.js` (`light`), il tocco in Home fa scorrere il
binario e lo prende prima di `app.js` (in cattura), e le parti non si preparano in anticipo. La barra ha nel markup le celle dei due
stili: chi le misura o le conta guarda solo quelle disegnate (`getClientRects().length`).

**Il clic che segue un gesto puo' arrivare quasi un secondo dopo il dito** (22/12): su un telefono lento 800-970 ms, misurati con il
processore rallentato otto volte. Chi lo scarta lo aspetta due secondi, disarmandosi al tocco dopo: con 600 ms il «+» apriva e
richiudeva il suo menu. Vale per il gesto sul «+» e per i microfoni (`myonoDito`).

**Il retino di punti e' uno** (22/12, `fragments/dot-field`, nel cerchio della condizione e nel «+»): una maschera di punti ferma, e
sotto una luce sola, un'immagine di 24 pixel per lato disegnata da `dot-field.js` e allargata dal browser. Mai punti animati uno a uno, ne'
un `mask` che si muove: si ridipingerebbe a ogni fotogramma. E mai una forma con un bordo che si sposta li' sotto: fino al 23/12 le luci
erano tre `div`, e una banda inclinata lasciava una riga dritta e dei tagli (Luca; `TheLightUnderTheDotsTest`).

**Un'immagine disegnata da un'altra pagina esce da `window.myonoImmagine`** (`story.js`, 27/12, «Il tuo 2026»): la pagina
passa la funzione che la disegna, e la strada resta una - il comando del telefono, il foglio del browser, il salvataggio sul
computer (`TheYearPictureGoesThroughOneRoadTest`). **E quell'immagine è la storia che si guarda, misurata e ridipinta** (`measured`, `draw`):
una cosa nuova in una storia ci entra da sé se è testo, un filo sopra (`border-top`), un'immagine o un `<svg>`; quello che è solo per
lo schermo porta `data-yr-out`. **La foto dell'atleta dietro a una storia non parte mai dal telefono** (28/12): si legge con `FileReader`, il campo non ha nome, e una
foto chiara la scurisce `toneOf`. **La persona davanti all'anno la ritaglia `person-cutout.js`**, un worker con la sua rete (`person-network.bin`):
gli indirizzi glieli dà la pagina (`data-yr-cutout`, `data-yr-network`), perché portano l'impronta; niente WebAssembly, che la CSP rifiuta. **E con la sua
foto un dito la sposta**, quindi lì una storia non si cambia scorrendo ma toccando i lati. **E sopra ogni cifra di una riga (`.yr-line`) c'è una sola icona.** E una pagina dove il dito di lato vuol dire qualcosa si aggiunge alla riga di
`indietro.js` che lascia il bordo alla Home e a `[data-yr]`, o su iPhone lo stesso dito fa anche «indietro».

**La carta Racing della cartolina scurisce la foto, non ha una scatola** (22/12, `racingShade` in `story.js`): la stessa funzione
disegna il livello sotto al testo (`[data-story-shade]`, quattro pixel stirati) e l'immagine salvata. Chi cambia lo scuro cambia lei,
o l'anteprima e il file non si somigliano piu'. E una scelta nuova della carta entra in `firmaDelVideo`, o si salva il video di prima.
**Senza foto il fondo della cartolina sta sotto lo scuro** (26/12, `groundUnderTheShade`): dipinto sulla cartolina copriva il
livello dello scuro, che non si vedeva affatto.

**I commenti dei fogli di stile non arrivano al browser** (25/12): li toglie `StyleSheetsConfig` quando serve il file, quindi
nel sorgente si commenta come prima. Quelli degli script invece viaggiano.

**Il sito mostra l'app vera, e in due modi** (27/12, `landing.html`): la carta dell'apertura è fatta con i frammenti della Home di
Vetro e cambia con loro, quindi chi tocca `vetro-hero.html` o `.vetro-hero` guarda anche `/`; i pezzi della giornata sono ritagli delle
schermate (`static/img/landing/app-*.webp`), e quando quel pezzo dell'app cambia si rifanno con `node tools/landing-pieces.mjs` (Vetro,
rosa, largo 402, 3x, niente dietro, su un atleta di prova) e poi `python3 tools/landing-pictures.py pieces`, che mette il colore della
pagina sotto il vetro: senza, davanti all'atleta non si leggono. Gli atleti vengono dal carosello (`… athletes`). **Un pezzo dell'app non
sta mai da solo**: prima l'ora, cosa succede e cosa fa Myono (Luca, 27/12: *«deve essere una landing non una mostra di screen»*;
`LandingPageTest.theWayInIsAlongTheStory`). Un'immagine che la pagina non usa più esce dalla cartella
(`LandingPageTest.thePicturesAreTheOnesOfThePage`). Quello che la carta risponde non si scrive nella pagina né nello script: lo conta
`LandingTryout` con le regole dell'app.

**La vetrina e le pagine legali non passano da `layout.html`** (31/12): `viewport-fit=cover` e lo spazio dell'ora (`--safe-top`) lì vanno
scritti a parte, e una `<label>` che non è di un modulo azzera i margini di `label` di `app.css` (16 e 8).
