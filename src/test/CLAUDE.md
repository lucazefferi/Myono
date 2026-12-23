# Regole: le prove

Si carica quando Claude Code lavora in `src/test/`. Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

**A property that is observable at runtime is verified at runtime.** A test that reads the source
for it passes on the sentence that describes the behaviour, not on the behaviour — and it is green
on the day the behaviour is missing. The remember-me cookie's `SameSite` was declared in a javadoc,
never set, and the test named *"the cookie is HttpOnly, Secure and SameSite=Lax"* looked for three
strings, none of which was `SameSite`; the same shape twice more in one audit. The fix is always a
form this project already has somewhere else: `CookieFlagsTest` writes the cookie into a fake
response and reads the attribute back, `TheClientIpCannotBeForgedTest` builds the real filter chain
and sends forged headers through it, `EveryToolFailsClosedWithoutAnAthleteTest` calls each tool by
reflection. A source scan is for facts about the source — a constant's value, a call that must not
appear — and for nothing else. **And a test written for a fix is not finished until it has been seen
to fail:** take the fix out, watch it go red, put it back. A test that has never failed is a hope.

**A naive text scan trips over comments.** Tests that grep the source for a string will match the
comment explaining why that string must not appear. Strip comments, or assert on the exact call.
Seven separate tests learned this the hard way — and `"/css/**"` contains a block-comment opener, so
strip the right kind. The fourth was `MessageKeyTest`, on a Thymeleaf comment that had to contain
`#{...}` twice in order to explain why nesting one inside another does not work; the fifth was a
test asserting a method does *not* call `answer()`, on the comment that says why it must not.
Notice the pattern: it bites hardest on the assertions that check a thing is **absent**, because the
comment explaining the absence is the one place the word has to appear. The tenth was a test slicing
a CSS rule at the first `}`, on the comment inside it that quotes `label { margin: ... }`.

Two more variants, both on absence checks and both found with the suite red: a `doesNotContain` over
the **whole stylesheet** (the X "must not rotate", and `rotate(90deg)` is the accordion triangle four
rules away — it also would not have caught `rotate(45deg)` on an X), and a `doesNotContain` that
reached inside a **`<template>`** (the stencil a script clones carries the blank-row class by
definition, and a `<template>` does not render). The rule is always the same: **narrow the text you
search to the thing you are talking about** — the rules that name the class, the page minus its
stencils. And an attribute compared whole (`class="plan-exercise-remove"`) breaks the day the element
gains a second class; match the name inside the attribute, with word boundaries. The day after those
six, a seventh: `doesNotContain("redirect:/programma")` over a whole controller, to say that marking
a date must not send you to the plan form — red as soon as *deleting* a race from the plan page got
its own redirect back. Scope it to the method you mean.

**Una prova puo' tenere in vita cio' che dovrebbe seppellire.** `AFieldLooksLikeAFieldTest` chiedeva
che tre campi si vedessero come campi, e il primo era una regola per un elemento che non esisteva
piu': la regola stava li' perche' il test la chiedeva. Codice morto con una prova addosso sopravvive
a qualunque pulizia, perche' la pulizia guarda il rosso e il rosso non arriva. Il rovescio e' peggio
e va cercato insieme: **una garanzia vera appoggiata a markup morto**. La regola delle chiavi contate
- *"1 giorni fa" non e' italiano* - era sorvegliata su un elenco che non si rendeva piu'. Quando si
toglie qualcosa, per ogni prova che diventa rossa si decide **sposta o cancella**, e la risposta e'
quasi sempre sposta.

**A bare `contains` finds a name inside a longer name.** `UnusedMessageKeyTest` kept `nav.plan` alive
for a commit after it left every screen, because the landing page says `landing.nav.plans`. Same
family as above and in its worst shape: a check that guards an **absence** fails open — nothing goes
red, dead copy just stays in the bundle. A word boundary on both sides fixed it and immediately
turned up four more dead keys hiding behind longer ones. Any identifier searched for in text needs
one.

**Una guardia fatta di un pattern prova anche il pattern.** `UnescapedOutputTest` diceva di vedere
`data-th-utext`, e cercava `data-th:utext`, che nessuno scrive: la grafia vera passava, e la
correzione dell'audit che l'aveva allargata aveva lo stesso errore. E vedeva solo `[(${x})]`, non
`[(*{bio})]` né `[(#{chiave})]`. Rosso non diventava niente, perché nessun template usava quelle
forme: è la guardia su un'assenza, che fallisce aperta. Quindi accanto alla scansione una prova che
dà al pattern ogni forma che promette di vedere, e una che deve lasciare passare
(`theGuardSeesEverySpelling`, e il suo gemello per `lock_timeout`). Due guardie sulla stessa lista,
poi, sono due liste che si allontanano: `UnescapedHtmlTest` aveva lo stesso pattern sbagliato, ed è
stata fusa nell'altra (S-128).

**Una misura o un colore di un elemento si chiede alla cascata, non a una regola.** Una prova che cerca
«una regola con `min-height: 44px`» resta verde quando una regola scritta dopo, con un altro selettore, la
batte: il 26/09 il «+» dello storico a 37 punti, condividi e la X a 34 per 30 e il margine tolto dal
collegamento passavano tutti e tre. `Cascade` (in `src/test/.../view`) calcola chi vince per un elemento
vero - il tag, le classi, gli antenati, con e senza script - per importanza, specificità e posizione, anche
dentro a un `@media`, e **fallisce su un selettore che nomina l'elemento e che non sa valutare** (un
fratello, `:has()`), invece di saltarlo. `TheHistoryTakesAFingerTest` e `ShareIsAlwaysColouredTest` la usano. Uno stile si dice sulla radice con il suo
valore, `html[data-style=galassia]` (13/11): senza il valore nella catena la regola di Galassia non vince, e la prova legge Bento
senza dirlo (si ferma solo se la regola nomina anche una classe dell'elemento). Non sa leggere una lista dentro `:not(.a, .b)` né un
percorso dentro `:is(...)` (22/12): lì si guarda il testo della regola.
**E la catena e' quella vera**: con `section.card` al posto di `section.card.weight-trend` una regola scritta
dopo con l'antenato vero rimetteva l'accento nudo sulla linea del peso, e la prova restava verde (26/09).

**Un legame fra due file si prova sui due lati.** Il controller dice `HX-Retarget: #fix-…-error`, il template
scrive `id="fix-…-error"`; il foglio dice `hx-target="#nutrition"`, e il contenitore si chiama così (sulla home era `#nutrition-door` fino al 27/09). Le
prove guardavano un lato solo: rinominare l'id nel template spegneva il rifiuto senza una parola, e un
`hx-target` verso un contenitore che sulla pagina non c'è registrava il pasto, lo pagava, e non cambiava niente
(26/09, `TheFoodAnswersLandWhereTheyAreAskedTest`: ogni `hx-target` della pagina resa ha il suo elemento, ogni
`HX-Retarget` nomina un id del foglio che l'ha mandato).

**A test that reads the real clock beside a fixed fixture is a time bomb.** One had a workout dated
12 September and asked the prompt for "the seven days ending today": green until the 18th, red on the
19th, on a Saturday, over a commit that never touched it. The rule the code follows — *one reference
moment, read once and passed down* — is a rule for tests too: a fake date and a real clock are two
times in the same room. **Two instants from the real clock are two days for a couple of hours a night**: «adesso» e «due ore
fa» cadevano su giorni diversi fra mezzanotte e le 2 di Roma, e la foto non trovava la corsa dello stesso giorno -
`main` rosso alle 00:08 del 12/10, ora di Roma, su un commit che non la toccava (`AWorkoutFromAPhotoGivesWayToTheWatchIT`). Quando
una prova confronta giorni, si fissa l'ora: ieri alle 20, non «adesso».
**E il `current_date` del database è in UTC**: una riga datata «oggi» con lui, e l'app che chiede l'oggi dell'atleta (il suo
fuso, o Roma), sono due giorni fra mezzanotte e l'una di Roma (le due con l'ora legale). `AFreeGymBecomesItsScheduleIT` era
rossa così alle 00:21 del 22/11. Il giorno di una riga che l'app confronta con «oggi» si chiede ad `AthleteClock.today`.

**A test that pins a moving constant breaks itself.** `assertThat(source).contains("ADVICE_GENERATION
= \"g12\"")` passes once and then fails on the next bump, over a change it has nothing to do with —
and the cheapest way to make it green again is to delete the assertion, which is how a rule written
once quietly disappears. Assert the *property* (at least g12, and rising), not the value. Two more of
these came in with one merge: "nineteen destinations in the drawer", which failed on a destination
*added* — the opposite of what it guards, so it is a floor now — and "only one control takes the wide
glow", which failed on two new controls that are accent-filled exactly like the first. The rule there
was never "one": it is that **the glow belongs to the fill**, and that is what the test asserts now.

**Una IT si esegue anche qui, e si vede fallire.** Il container ha un PostgreSQL 16: con pgvector
dai pacchetti e le migrazioni senza TimescaleDB le `*IT` girano tutte, tranne le tre prove di
`SchemaMigrationIT` che cercano TimescaleDB (la ricetta è in `docs/DECISIONI.md`, 2026-09-24 (14)). Il 24/09 la prima corsa ha trovato una IT rotta da un giorno e
mai vista, perché la CI era ferma; e togliendo le correzioni, due IT verdi restavano verdi. Una IT
scritta e non eseguita non prova niente, e una eseguita solo sul codice giusto prova la metà.

**Una IT che cancella gli utenti aspetta che la coda degli import sia vuota.** Nella corsa delle IT i contesti di
Spring delle classi di prima restano vivi nella stessa JVM, e ognuno ha il suo poller dei `.FIT` ogni cinque secondi:
un lavoro lasciato `PENDING` da una prova lo importa uno di loro, in sottofondo, mentre la prova dopo fa
`DELETE FROM users`. Due volte un deadlock: `AnImportDoesNotOutliveTheResetIT` il 27/09 (il lavoro della prova si
segna `RUNNING`, e nessun poller lo prende) e `ImportPipelineIT` il 05/10 sulla CI di `main` (prima di cancellare si
aspetta che nel database non ci sia niente `PENDING` o `RUNNING`). Si aspetta lo stato nel database, non un poller.

**Una IT con una configurazione sua è un contesto di Spring in più, e un contesto costa connessioni.** La cache delle prove
tiene vivo ogni contesto diverso (un `@DynamicPropertySource`, un `@MockitoBean`, delle `properties` sue), e ognuno ha il suo
pool sullo stesso PostgreSQL. Con il pool di produzione, che apre subito le sue 10 connessioni e le tiene, il 09/11 una IT
nuova ha portato le IT oltre il tetto del container della CI: «too many clients already», e la classe dopo non partiva
(`AFormHasASizeIT`, su un commit di soli documenti). `application-test.properties` tiene il pool piccolo (una connessione, e le
altre chiuse dopo 10 secondi ferme): chi lo rialza lo fa sapendo di questo, e una IT che può stare nel contesto comune ci sta.

**Il `csrf()` di spring-security-test cambia la catena vera, e per sempre.** Alla prima richiesta che lo usa
sostituisce il deposito dei gettoni del `CsrfFilter` con il suo, costruito su quello *di Spring* - che li tiene in
sessione - e il contesto in cache se lo tiene per tutte le classi che lo condividono. Il giro 10 (S-238) l'ha visto:
con il deposito nostro (`FormTokens`) le prove sulle sessioni erano verdi da sole e rosse dentro `WebSecurityIT`,
secondo l'ordine; e dal 14/11, con il gettone in un cookie, in un contesto così nessuna pagina scrive `__Host-XSRF`. Una
prova che guarda il deposito dei gettoni - chi apre una sessione, quale cookie si scrive - sta in una classe con un
contesto suo (una proprietà che la distingue) e senza `csrf()`: `ASessionOpensOnlyWhereItIsCountedIT`, che dal 14/11
gira sul Tomcat vero e prende il gettone dalla pagina, come un browser.

**Una prova che cammina sul disco trova anche le copie degli agenti.** Claude Code fa lavorare i suoi
agenti in copie intere del repository sotto `.claude/worktrees/`, che git ignora ma `Files.walk` no.
Il 24/09 `TheDocsHaveAnIndexTest` e `TheRootRulesStayShortTest` sono diventate rosse con otto agenti
aperti, ognuno con i suoi `CLAUDE.md` e i suoi documenti; l'hook prima del commit le ha fermate. Una
prova che legge il disco esclude `.claude/worktrees/`, come esclude `target/` e `node_modules/`.

**Una prova che legge un documento normalizza i fine riga.** Su un checkout Windows `core.autocrlf=true`
scrive i file con CRLF, e `startsWith("---\n")` o il confronto con un blocco atteso diventano rossi senza
che niente sia sbagliato: il 03/10 `TheRootRulesStayShortTest` e `TheScanMemoIsCurrentTest` fermavano l'hook
del commit per questo, e l'hook stesso cadeva prima, perché il `java` in PATH era l'11 (ora cerca il 21 da
solo). Chi legge un file e lo confronta con un testo fa `.replace("\r\n", "\n")` prima. Le altre
prove rosse solo su Windows - le viste, la locale - sono il rumore di quel checkout, non un difetto: si
confrontano con la stessa suite lanciata a `HEAD`.
