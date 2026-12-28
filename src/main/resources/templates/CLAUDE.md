# Regole: Thymeleaf e HTMX

Si carica quando Claude Code lavora in `src/main/resources/templates/`, insieme a `src/main/resources/CLAUDE.md` (l'interfaccia). Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

**Thymeleaf attribute precedence.** `th:insert`/`th:replace` = 100, `th:each` = 200, `th:if` = 300.
On the *same tag* the inclusion runs first and the condition never decides anything — the fragment
renders unconditionally and nothing errors. Wrap the condition on a `<th:block>` around the tag.
This has bitten five times; `FragmentPrecedenceTest` guards it.

**One invalid control anywhere refuses the whole form — and a hidden one refuses it silently.**
Constraint validation is per *form*, not per visible field: a single `required`, `step`, `min` or
`pattern` that fails stops the submit, and when the offender is inside a closed `<details>` or a
closed `<dialog>` the browser cannot even focus it to say so. It writes *"An invalid form control
with name='…' is not focusable"* to the console and does nothing else. No request, no message, the
button does not even change word. Reported as *"il bottone aggiorna la scheda non funziona"*, and it
was one rest of 20 seconds against a `step="15"`, four exercises down, behind a fold. Where a
field lives inside a fold, it carries no constraint the browser can fail (the plan card's note, in
«Come si esegue»), or the submitter carries `formnovalidate` (the commands of a plan card) and the
server does the validating, which it does anyway: `PlanSaveForm` takes every number as a `String`,
and a value that is unreadable or out of bounds refuses the whole save - nothing written, the card
handed back as it was typed with the sentence (`TrainingPlanService.refusalOf`, `TypedSheet`). Until 26/09 "unreadable" meant "empty", and the save wrote that empty over the load the
set had: «5000 kg» turned 62,5 into nothing, under «Scheda salvata».
**Con lo script la piega si apre da sola** (25/10): la validazione di casa (`app.js`, «Form validation shown in the page»)
apre le pieghe chiuse attorno a ogni campo sbagliato prima di scriverne la frase, in ogni modulo che valida lei. La regola
qui sopra resta per chi non ha lo script, e per i moduli che il browser valida da sé.
**E un `type="date"` è un vincolo anche senza vincoli**: scritto a metà è `badInput`, e dentro una piega chiusa
ferma «Avanti» come un `required` (la nascita nella piega del nome della configurazione, visto in Chromium il 03/10,
con lo script e senza). Una data in una piega è di testo, «14/05/1994», e la legge il server
(`ProfileController.readDate`); in una parte che lo script nasconde *e spegne* (`disabled`, «Nuovo piano») può
essere `type="date"`, perché un campo spento non ferma l'invio.

**Invio preme il primo bottone d'invio del modulo, e il primo può essere quello sbagliato.** L'invio implicito - il
tasto Invio, o «Vai» della tastiera del telefono in un campo - usa il bottone predefinito, cioè il primo bottone
d'invio **del modulo** in ordine di documento, compresi quelli fuori dal `<form>` che lo nominano con `form=`. Negli
obiettivi della configurazione il primo era «Analizza» (`formaction` verso la lettura del coach): Invio nel peso target
pagava una lettura del modello che nessuno aveva chiesto (taglio 10, D8). Un modulo con un comando secondario prima di
«Avanti» ha come primo bottone un «Avanti» fuori dalla vista e dalla tastiera (`.sr-only`, `tabindex="-1"`,
`aria-hidden`); la prova calcola il proprietario di ogni bottone (`EnterOnTheGoalsIsContinueTest`).

**Un campo password si scrive `type="password"` nel tag, letterale.** È il tipo scritto che fa scegliere a Thymeleaf il
processore che rimanda il campo vuoto dopo un rifiuto; un `th:type`, o un campo di testo con la maschera di un mock,
passa da quello dei campi di testo e rimanda la password nella pagina (`ThePasswordNeverComesBackTest`, taglio 10).

**Una richiesta HTMX non riceve mai un `redirect:`.** L'XHR lo segue, e la pagina dove arriva - la
libreria delle schede intera, con i suoi script - finisce nel bersaglio: dentro alla carta di un
esercizio, su una seduta eliminata da un'altra scheda (26/09). Si risponde `HX-Redirect` (con un 204,
come `OnboardingGate`). **Vale anche per una strada che nessun template chiama più con htmx**: una pagina aperta
prima del rilascio la chiama ancora, e le note del taglio 7 le mettevano la pagina intera nell'elenco (27/09). E
**il flash va salvato a mano** (`HtmxRedirect.answer`, un posto solo dal 06/10): Spring lo salva solo per una vista `redirect:`. E **un
`HX-Redirect` verso la stessa pagina con un'altra ancora non carica niente**: htmx fa `location.href`, il browser scorre, e
l'attesa accesa resta lì per sempre (08/11, la scheda letta da una foto: `?sport=STRENGTH` → `?sport=STRENGTH#plan-create-steps`).
`HtmxRedirect.answer` aggiunge `HX-Refresh` quando lo vede da `HX-Current-URL`; un invio fatto a mano da uno script manda
`HX-Current-URL` anche lui (`unaAllaVolta`). E **una risposta più grande del bersaglio si ritarga**: il tracker intero a una
richiesta che puntava a una carta va dentro alla carta - due tracker, due contatori - se non porta
`HX-Retarget` e `HX-Reswap`, che vincono anche su `hx-swap="none"`; o il modulo punta al contenitore
giusto, come «Rimuovi esercizio», che raddoppiava la pagina (`WorkoutSessionController.onTheTracker`).

**A `<form>` inside a `<form>` is dropped, and the parser closes the outer one early.** Nested
forms are invalid HTML: the browser throws the inner one away and its contents stay behind, attached
to whatever is left — so a "remove" button written inside the exercise form became a submit of *that*
form, i.e. pressing "rimuovi esercizio" would have saved the exercise. Worse, everything after it
ended up outside the form, which is how it was found: the script that hides the save buttons could
only hide one of the two, because in that card the button no longer had a form around it. Any
control with its own action goes beside the form, never inside it.

**`th:fragment` renders that element and nothing else.** An out-of-band sibling written next to it
in the file — the classic `hx-swap-oob` companion — is simply not in the response, and nothing says
so: the swap works, the companion never arrives. The tracker's sets counter sat under the card
fragment for months and never updated; ticking a set left "0 / 20 serie" in the header until the
next full page load. Put both inside a `<th:block th:fragment="...">` so the response carries the
element *and* its out-of-band passengers. **E se il passeggero è lo stesso markup della pagina, `oob` è
un parametro del frammento, mai una variabile del modello** (`setsCounter(oob)`: i numeri e la barra
delle serie, 26/09): htmx estrae gli elementi fuori banda anche annidati, quindi una risposta con il
tracker intero che portasse il segnale nel modello farebbe viaggiare fuori banda anche la testata, e il
contatore sparirebbe dalla pagina. La testata passa `false`, la carta `true` (`TheTrackerHeadTest`).

**Quello che deve sopravvivere a uno scambio HTMX vive FUORI dal bersaglio.** Spuntare una serie
fa rimpiazzare la carta di quell'esercizio; un timer del recupero scritto dentro a quella carta si
azzererebbe da solo alla serie dopo, cioe' esattamente quando serve. Non si vede come un guasto - si
vede come un timer che "ogni tanto riparte". La pagina della seduta ha due contenitori apposta fuori
da ogni bersaglio (`#trend-slot`, la pillola del recupero), e `TheRestStartsByItselfTest` rifiuta il
marcatore dentro al frammento scambiato. La domanda da farsi prima di scrivere un elemento con uno
stato suo e' sempre la stessa: **chi lo rimpiazza, e quando?** E quando deve stare in mezzo al bersaglio -
la carta del coach su `/diet`, fra le cifre e i pasti, tutti e due scambiati - lo scambio la tiene con
`hx-preserve` sul suo id finché ha qualcosa in volo: la richiesta del parere del mattino si perdeva al primo
pasto registrato, o la risposta pagata arrivava su un elemento che non c'era più (26/09, `nutritionCoachKept`; tolto il 01/12 con
il parere del mattino, che non c'è più: la regola resta per la prossima carta che aspetta in mezzo a un bersaglio).
L'attributo lo porta la risposta, non la pagina: htmx tiene l'elemento vecchio quando quello NUOVO lo chiede.

**Never nest `#{...}` inside the arguments of another `#{...}`.** It is not a valid expression, and
the failure is the worst shape available: Thymeleaf stops rendering **mid-page**, the response
arrives truncated **with status 200**, and the script tag at the foot of the layout never arrives —
so HTMX does not start and nothing else on the page updates either. It looks like four unrelated
bugs. Resolve the inner message into a variable with `th:with` first. `WhyDidYouSkipItTest` renders
the fragment rather than reading it, which is what catches this: a missing key is not the failure
mode, an invalid expression is, and only rendering finds it.

**A parameterised `th:fragment` declared inside the `<main>` that the page hands to the layout is a
truncated page.** `th:replace="~{layout :: page(~{::title}, ~{::main})}"` *selects `<main>` and
renders it*, and a `th:fragment` inside that selection is not skipped: it is processed where it
stands, with its parameters **unbound**. `${cell.sessions()}` on a null `cell` is `EL1011E`, and from
there Thymeleaf **stops mid-page** - response truncated **with status 200**, the layout's closing
`<script>` never arrives, so `app.js` never runs and nothing on the page works: a drag that does not
drag, a button that reloads instead of being intercepted, HTMX that never starts. Three unrelated
defects, one cause, and **above the break the page looks fine** - which is why it survived six
rounds of looking at the drag. A fragment *without* parameters is fine there and is used on purpose
(the HTMX swap target on `training/programme.html`): it is the parenthesis that decides, not the
fragment. Put a parameterised one **after `</main>`** - it still resolves by name.
`TheWholePageRendersTest` renders `<main>` whole, because **rendering a fragment does not prove the
page renders**, and also refuses the shape across every template.

**`T(...)` is forbidden inside a fragment's arguments.** Thymeleaf 3.1 evaluates the parameters of
`~{f :: g(...)}` in restricted mode: static class access and object creation throw *"Instantiation of
new objects and access to static classes or parameters is forbidden in this context"*. And since that
happens mid-render, the page stops there. Compute the value one level up, with `th:with` on a
`<th:block>` around the `th:replace`, and pass the variable (`your-take` does this with `takeMost`).
`th:maxlength="${T(...)}"` on an ordinary tag is fine; **inside `th:attr` or a `th:data-*` it is
not** - both are evaluated in the same restricted mode, and the page stops there (26/09, `data-set-most` on the plan's
edit sheet). Read the constant with `th:with` on the tag and write the variable. **E in quel modo ristretto nemmeno un nome che
contiene `param`**: è la parola dei parametri della richiesta, e Thymeleaf rifiuta l'espressione anche quando è il
metodo di un oggetto nostro (`choice.param()` in un `th:attr`). La pagina dell'andamento del telefono si fermava a metà
(23/10): il metodo si chiama `code()`.

**A fragment returned as a view name cannot take positional parameters.** `th:replace="~{f ::
steps(${draft})}"` inside a page is fine; `return "f :: steps(${draft})"` from a controller is not —
Thymeleaf's view resolver rejects it with *"parameters in a view specification must be named
(non-synthetic)"*, which means the response is a **500**. And a 500 to an HTMX request is the
quietest failure this application has: HTMX does not swap on a non-2xx, so the page stays exactly as
it was. The spinner runs, it stops, nothing moves, no error appears anywhere. Reported as *"parte
l'animazione ma poi rimango sulla stessa pagina"*. Every other fragment a controller returns here is
parameterless with the data in the model — do that.

The second half of it is a lesson about tests. `PlanFromMyonoTest` renders that very fragment and
was green the whole time, because it hands the parameter over by hand. **Rendering a fragment does
not prove a controller can return it**: the piece that broke was the view *name*, and only resolving
it finds that. `TheProposalReachesThePageTest` goes through `ThymeleafViewResolver`, and also
asserts that no controller anywhere returns a view name with a `(` in it.

**`${a and b}` con un valore assente non è falso: è un errore, e la pagina si ferma.** SpEL non converte `null` in un
booleano, quindi `th:if="${chrome and nativeApp}"` andava bene dove il modello ha tutti e due e fermava ottantadue pagine
di prova che non mettono `nativeApp` (23/10, il cerchio del tira per aggiornare). Un `th:if` da solo regge il nullo
(`${chrome}`); dentro a un `and` o un `or` si scrive `== true`, come fa già la barra in basso.

**`${mappa[variabile]}` legge la chiave «variabile», non il suo valore.** In SpEL un nome nudo fra parentesi quadre
su una mappa è una parola: dentro un `th:each="measure : ..."`, `profileTyped[measure]` cercava la chiave
`"measure"`, trovava null, e il campo delle circonferenze usciva sempre vuoto - e `#{${profileErrors[measure]}}`
con una chiave nulla fermava la pagina a metà (taglio 9, 27/09, trovato da `AProfileSheetComesBackAsTypedTest`).
Con una chiave che viene da una variabile si scrive `mappa.get(variabile)`; `mappa['letterale']` va bene.

**Un frammento che due pagine includono sa su quale sta, e non scrive sopra al modello dell'altra.** Il monitor
del cibo è su `/diet` e, dal 27/09, sulla home: i suoi collegamenti, le X dei fogli e i moduli senza script
tornavano tutti a `/diet`, e il riempitore di `/diet` metteva `boxComments` con il solo riquadro del cibo - sulla
home avrebbe cancellato il parere degli altri riquadri. La pagina viaggia nel modello (`foodPage`, messo dal
riempitore, e `back` su ogni modulo), e la home ha il suo riempitore (`NutritionCardModel.putOnTheHome`), che non
tocca quello che la home mette per tutti. `TheHomeHoldsTheMonitorTest` confronta i due contenitori resi.

**I doppi trattini bassi sono la pre-elaborazione di Thymeleaf, anche dentro una stringa.** Il modulo della scheda
nuova lasciava allo script la frase delle serie con il segnaposto `'__COUNT__'`: Thymeleaf lo ha pre-elaborato,
l'attributo usciva «COUNT serie», lo script cercava `__COUNT__` e non lo trovava, e sotto ogni esercizio della
proposta di Myono si leggeva «COUNT serie» (05/10). Un segnaposto per uno script si scrive senza trattini doppi
(`{count}`), e si prova sulla pagina resa contro quello che lo script sostituisce (`TheSetCountSaysTheNumberTest`).

**Lo stile si chiede al contrario, `'galassia' == style`** (22/12): `NoTemplateCarriesInlineCodeTest` legge `style ==` dentro a un
attributo come uno stile in linea. E `style` manca nelle prove che costruiscono un controller a mano: con il valore scritto prima, il
confronto con un nullo è falso invece di fermare la pagina.

**Un argomento in più a un frammento rompe chi lo chiama, e git non lo vede.** `muscle-map :: mini` ne ha preso un secondo su un ramo
mentre un altro ne scriveva una chiamata con uno: due rami verdi, nessun conflitto, e in produzione «Nuovo piano» si fermava a metà per
chi aveva schede di palestra (28/12). `EveryFragmentGetsItsArgumentsTest` conta gli argomenti di ogni inclusione; e la prova di una
pagina le dà tutti i pezzi che ha una pagina vera, la sagoma compresa.
