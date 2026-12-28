# Regole: l'interfaccia

Si carica quando Claude Code lavora in `src/main/resources/` (template, fogli di stile, script, messaggi, migrazioni); le regole di Thymeleaf e di CSS e JavaScript sono nelle due cartelle sotto. Le regole che valgono ovunque sono nel
`CLAUDE.md` in radice, che ha anche la mappa di tutti gli altri.

**Un mock approvato si segue com'e' disegnato** (Luca, 09/10, con il mock delle schede accanto alla pagina fatta: *«Il
mock che mi hai fatto e' diverso perche'? devi seguire questo allegato»*). La prima versione delle schede per ogni sport
aveva preso dal mock i contenuti e non il disegno: il comando in cima invece che in fondo, niente sagoma sulle righe,
«Esegui» solo sulla palestra, lo sport in una pagina a parte. Quindi: l'ordine, le etichette, i comandi e dove stanno
sono quelli del mock; quello che non si puo' fare uguale - una regola della casa, una decisione presa, una riga che a
360 non ci sta - si dice **prima** di mostrare le catture, una voce per scostamento, e le catture si mettono accanto al
mock.
**E un mock si mostra in tutti e due gli stili, Bento e Vetro** (Luca, 14/11, quando il secondo era Galassia: *«Devo sempre mostrare i mock stile
galassia e stile Bento»*): le catture a coppie, lo stesso pezzo nei due stili. Quello che regge in uno può non reggere
nell'altro, e l'atleta sceglie (skill `controllo-ui`).
**E prima di mostrarlo passa il controllo della skill `anti-slop`** (Luca, 24/12, con la mappa «Anti AI-slop design»): i dieci
segni dell'aspetto «fatto dall'IA», già confrontati con le regole di questo file.

**La carta dell'allenamento in corso sulla Home e' in grassetto, ed e' una per due** (Luca, 15/11: *«Grassetta un po' il
tutto perché si deve vedere bene, io stesso prima non lo vedevo»*): la palestra in corso (`running-workout :: one`) e la
registrazione dal vivo non salvata (`live-draft :: home`) hanno le stesse classi e si leggono uguali - occhiello con lo
stato e il nome, il tempo grande, «Torna all'allenamento» -, tutti e tre nel secondo peso di Jost, 500. Il grassetto qui e'
il 500: un 600 o un 700 non ha il suo file (`TwoWeightsPerFontTest`) e il browser lo fingerebbe. Le regole stanno sotto
`.running-workout`, mai sulle classi nude `.session-counter*`, che sono anche della testata del tracker
(`TheRunningCardIsBoldTest`, DECISIONI 2026-11-15 (6)).

**La corsa dal vivo e' a schermo intero, con tre colori fissi** (10/10, mock di Luca con gli adattamenti):
`fullScreen` nel modello toglie dal guscio la barra in alto, il cassetto, gli avvisi, la barra in basso e il pie' di pagina
(il pie' resta nel markup, `is-bare`); si esce con la X della pagina. **La sua scelta («Scegli la scheda») non lo e' piu' dal
24/10**: ha la barra in alto con il logo e il menu, «Indietro» in alto a sinistra e non la X, e niente pie' di pagina (`footerHidden`, che mette `fills-the-screen` sul
corpo: la pagina e' alta quanto lo schermo e INIZIA e' appiccicato in fondo, sopra la barra in basso). Verde per partire e riprendere, arancione per la
pausa, rosso per fermare e buttare, in ogni tavolozza (`static/css/live.css`): e' l'eccezione scritta all'accento - un
semaforo che cambia col tema non e' un semaforo - e la materia resta quella dei bottoni di casa, cambia solo `--solid`.
Dal 12/10 le due cifre sotto l'anello hanno un colore fisso anche loro (Luca): il passo arancione, la distanza azzurra
(`--live-sky`, solo li').
La pagina della corsa scrive solo testo (`th:text`, e `textContent` nello script) e si apre con un caricamento intero.
**E le linee dei grafici del telefono** (chiesto il 23/10: *«Calorie linea grafici arancione, passi verde, sonno blu»*; dal
09/12 battito a riposo rosso e HRV viola):
`--phone-line` per numero, con un tono più scuro nel tema chiaro, solo sulla linea e sui pallini della pagina
dell'andamento. È la stessa eccezione: non si rimette l'accento (`EachPhoneFigureHasItsLineColourTest`).
**Una pagina che prende la carta `.phone-trend` per un grafico suo dà il suo `--phone-line`** (`.lab-trend`, `.cost-trend`): senza,
la linea non ha colore e non si vede (i «Costi», 12/12).
**E i tipi dei blocchi di una scheda** (26/10, Luca: *«riscaldamento azzurro, lavoro arancione, recupero bianco,
defaticamento verde»*): `[data-block-kind]` dà il tono al bordo, al fondo leggero e al nome del blocco, uguale in ogni
tavolozza; lo script lo cambia quando cambia la tendina del tipo. Dal 04/12 la leggenda sopra l'elenco dei blocchi (`.plan-blocks-legend`) li
nomina, dagli stessi colori: un colore nuovo per un tipo cambia anche lei, da sé.
**E i tre bottoni di «com'è adesso?»** in chat (16/11, Luca: *«con colori»*, e non li ha contestati viste le catture): passato `--condition-ready`, migliorato
`--condition-good`, peggiorato `--condition-ease-off`, i gettoni del puntino della condizione, in Bento come `--solid` e in
Galassia come `--vetro` (DECISIONI 2026-11-16 (4)).
**E il colore di dettaglio pieno** (05/11, Luca: *«Colore dettaglio per ora solo lì»*): i tre quadrati con il «+» delle righe
di comando della Home e, dal 22/11, quello con il caricamento di «Carica screen o file .FIT del tuo allenamento» (fino al 28/11 «Carica foto, screen o file .FIT») (Luca: *«in color dettaglio»*), il pallino sul fumetto della barra (messaggi del coach non visti) e, dal 06/12, la sfumatura sulla foto delle carte di «Oggi» (dal dettaglio all'accento; fino al 06/12 i giorni passati di «Questa settimana», che non c'è più) sono `--accent-2`, e un segno sopra al
dettaglio pieno è `--on-accent-2`, scuro su tutti e cinque. La bandierina di «Fissa una gara» resta nell'accento, e gli altri
comandi pure (`TheCommandSquaresWearTheDetailTest`, `TheCoachSaysWhatIsNewTest`).
**E l'angolo delle carte sotto la settimana** (fino al 06/12 sotto «In programma»; 02/11, Luca: *«l'angolo resta e diventa un triangolo pieno del colore»*):
grigio chiaro la seduta, rosso la gara, arancione il risultato da scrivere, azzurro il check-up, giallo il test (03/11), dai gettoni `--corner-*` di `:root`
che nessuna tavolozza cambia, dentro al bordo con un punto della carta in mezzo (`TheCardsUnderTheWeekTest`). **Dal 06/12 le carte stanno dentro «Piano
di allenamento»**, fra «Riorganizza la settimana» e le date segnate (`week-strip :: upNext`, `div.plan-next`; dal 03/11 al
06/12 erano la carta «In programma», con una testata e la riga del server): restano carte, e `.card .card` le spoglierebbe -
la faccia, il bordo e l'ombra tornano nella regola di `.week-plans .week-plan`. **Una carta nuova fra queste** prende il suo
gettone, la faccia di quella regola e la sua condizione nel `th:if` di `upNext`: il contenitore c'è solo se dentro c'è una
carta. **Con il check-up da fare sotto di lui c'è una cosa sola**, poi tornano due (`ComingUp.Order.behindTheCheckUp`, Luca
06/12). Quello che deve esserci anche senza carte (la festa di una seduta fatta, `week-strip :: todayFest`) sta fuori. **Dal 03/11 (mock C) le carte in cima dicono solo il giorno**, senza
«In programma» e senza la data (`dayCards(plan, lead)`), e sotto la seduta in cima c'e' il giorno dopo, senza scritte sopra («Seduta successiva» tolta il 07/11)
(`DayPlan.after`): le sedute stanno sempre sopra i risultati e la gara. **Fra tutte le carte lo stesso passo, 12
punti dal 06/12 (16 fino ad allora)** (Luca, 16/11, con «Domani · Corsa» attaccata a «Mercoledì · Palestra»): i due giorni sono due `.week-plan-day` in
`.week-today`, e le carte lì dentro non hanno il margine di ogni carta, quindi il passo lo dà il contenitore - una colonna con
il passo delle carte. Un contenitore nuovo fra le carte di un giorno e quelle di un altro fa lo stesso
(`TheComingUpCardsKeepTheirStepTest`). **Dal 09/11 la disciplina e' grande** (mock B, per i
video girati in mano): il nome della seduta con la sua sagoma davanti e il tipo nella riga sotto; test e gara dicono «Test
corsa», «Gara Hyrox» (`test.card.name.*`, `race.card.name.*`), con il loro nome sotto; **e il titolo di ogni carta ha la
stessa misura**, 28 punti (*«stesse dimensioni del font per il titolo di tutte le card»*). Una carta nuova sotto la settimana
entra nella regola di quella misura. Solo fra quelle carte (`TheDisciplineIsBigTest`, alla cascata). **Dal 07/11 un test è una seduta della stessa fila**
(`ComingUp.order`): in cima la cosa più vicina, sotto quella dopo, test o sedute, e nient'altro - Luca: *«i
test devono valere come un allenamento normale»*.

**E la condizione si scrive «CONDIZIONE: OTTIMA»** (23/12, Luca: *«sarà scritta CONDIZIONE: e le fasce con colore corrispondente»*): una
riga sola per i due stili (`readiness-hero :: conditionLine`), la parola nel colore della fascia, dai gettoni `--condition-*` di `:root`,
fissi in ogni tavolozza; la fascia la scrive il server (`is-ready`, `is-good`…). Una fascia nuova prende un gettone suo e una parola
sola di nove lettere al massimo (`TheConditionWordHasItsColourTest`).

**Ogni grafico ha i suoi periodi, le medie, la fascia e il dito** (Davide, 22/11, sul peso e sul check-up tutti a punte: *«quando ci
sono molte variabili [il grafico] non deve essere tutto punte»*, e *«per qualsiasi grafico in app (anche quelli creati da screen o
importati)»*, poi *«prendi una regola anche per grafici futuri»*). Un grafico nuovo, e ogni grafico che si ritocca:
- **I periodi sono pulsanti** (`.phone-ranges`, il più corto a sinistra), e **un periodo con troppi valori per un punto a testa
  disegna le medie**: nei periodi corti la media degli ultimi 7 giorni, nei lunghi un punto per settimana o per mese. **Attorno
  alla media una fascia**: dal valore più basso al più alto per una misura continua (il peso), «dove cadono di solito» (media ±
  scarto) per i voti interi (il check-up), che col più basso e il più alto vanno a gradini. **Nei periodi corti restano i punti
  delle rilevazioni vere**, piccoli, dietro alla linea.
- **Un punto sta al suo giorno**, non accanto al precedente: con le pesate una accanto all'altra cinque giorni vuoti erano uno.
  **L'asse si adatta ai valori del periodo**, e la linea resta una curva che non inventa (`SmoothPath`).
  **Ogni linea è una curva** (Luca, 02/12: *«I grafici devono sempre mantenere andamento tangenziale, tranne deficit che va bene
  come è ora»*): `SmoothPath`, anche le serie spente; l'eccezione scritta è il grafico «Deficit e surplus», a segmenti. **Più
  serie con la stessa unità o due unità sullo stesso grafico** (lo storico alimentazione, 02/12): due scale sulle stesse righe,
  la seconda a destra, e una serie si sceglie con un bottone che la accende e spegne le altre, grigie e tratteggiate.
- **Il dito**: appoggiato sul grafico mostra **sopra** il grafico la data e il valore del punto più vicino, con una riga verticale e
  il punto acceso; **tenuto premuto e spostato in orizzontale aggiorna il valore**, in verticale la pagina scorre (`touch-action:
  pan-y`). Un valore a schermo alla volta, e **resta dopo aver alzato il dito** finché non si tocca altrove (Davide); con la
  tastiera le frecce scorrono i punti. Dove c'è una media, il fumetto dice anche di cosa (la media dei 7 giorni, la settimana
  con il più basso e il più alto). Vale anche per i grafici dell'allenamento (Chart.js), da un `.FIT` o da uno screen.
- **Due serie su un grafico hanno la legenda sopra, a pallini**: il pallino ha il colore, la parola resta del testo
  (`.chart-legend`, `is-detail` per la seconda). Una serie misurata da un dispositivo è nel colore di dettaglio.
- **Il modulo è uno** (22/11): `[data-chart-touch]` attorno all'SVG, che ha `tabindex="0"`, e dentro il fumetto
  (`.chart-bubble`), la riga e il punto acceso (`.chart-guide`, `.chart-hit`, `.chart-hit-2`) e l'elenco nascosto dei punti
  (`.chart-points > li` con `data-x`, `data-y`, `data-y2` e le parole del fumetto scritte dal server nella lingua della pagina);
  lo script è «Il dito sui grafici» in `app.js`, e non scrive una parola sua. La fascia e i puntini sono `.chart-band` e
  `.chart-reading` (`app.css`). L'ultimo periodo si chiama «Tutto», «All» in inglese. **Fatti tutti** (22/11): il peso
  (`WeightChart`) e il check-up (`DailyCheckInTrendView`) con i periodi e le medie; Salute, alimentazione, esami, carichi, schede a
  blocchi con il dito, e il fumetto da `fragments/chart-touch :: bubble`; l'allenamento (Chart.js) con il dito di lato e il valore
  sopra al punto (DECISIONI 2026-11-22 (9)). Un grafico nuovo nasce con tutto questo.

**Una barra di avanzamento è un'onda fin dove è carica** (01/12, Luca: *«le barre falle così»*, *«7 e 7»*): la scatola che si
riempie è `.macro-fill` o `.ai-left-fill` con la classe `fill-N`, e dice il suo colore in `--bar`, mai in `background`; l'onda e
la pista le disegna la regola «LE BARRE A ONDA» in `app.css` (`TheBarsAreWavesTest`). Una barra nuova usa quelle scatole, non
una sua. Piena è dritta. Gli anelli no. **La barra delle calorie effettive no: dal 24/12 è a lineette** (Luca: *«una serie di
lineette verticali inclinate»*), una maschera sulla stessa scatola (`--ticks`, `TheCalorieBarIsTicksTest`); è l'unica, e una barra nuova
resta un'onda. **Nel box del cibo «deficit» e «surplus» sono del quadrante** (28/12, `CalorieDial`: mangiato contro bruciato, solo con un
dispositivo che somma la giornata): la distanza dall'obiettivo, accanto a lui, si dice «Ne restano». **E all'ingresso l'onda si scopre, ferma, fino al suo punto** (02/12, Luca: *«deve essere
come una barra unica già curvata che si riempie gradualmente»*): `wave-fill` sul `::before`, mai uno `scaleX` sulla scatola, che stira le
gobbe; e la pista (`wave-rail` sull'`::after`) parte dalla punta, con la fine ferma (`TheBarsAreWavesTest`).

**Una foto sfumata in una carta e' piena dal 60% della larghezza della carta** (Luca, 03/11: *«tutte le immagini sfumate nelle
card dell'applicazione devono avere le sfumature che ricadono nello stesso punto orizzontalmente e, dove possibile, anche
verticalmente»*): le carte delle sedute, del check-up, della gara (e fino al 06/12 della testata «In programma») con `.week-plan[data-photo]::before`;
le due foto nell'angolo delle carte grandi (il calendario del piano, lo stacco di «Attivita' recenti») con una regola sola,
`--angolo-foto` per la foto (`TheWeekIsABentoTest.theCornerPhotosFadeAlike`). Una foto nuova in una carta prende una delle due, non
una sfumatura sua. **L'eccezione sono le tessere delle discipline** (04/12): la foto è piena, su tutta la tessera. **Ed è una tessera sola, uguale
ovunque si sceglie una disciplina** (Luca, 04/12: *«uguali ovunque, solo con nome disciplina»*, *«con un po' di margine per
differenziare le tessere»*): quella di «Nuovo piano» (`.plan-tile`, con la foto per `data-sport`), in due colonne a 16 punti, alta 112,
solo il nome; «Crea nuova scheda» la usa come collegamento, e l'ingresso la ricopia nella sua sezione con le stesse foto
(`TheDisciplinesAreTilesTest.everyTileWearsItsPhoto`). Una scelta di disciplina nuova prende `.plan-tile`, non una tessera sua. **Dal 08/12 dove la disciplina è un radio da mandare le tessere sono un frammento solo, `fragments/sport-tiles :: tiles`** (Luca: *«ovunque dove si sceglie una disciplina»*): «Registra un allenamento», «Nuova seduta», il foglio «Allenamento» di una seduta e la disciplina di una gara; una tendina della disciplina non c'è più (`TheDisciplinesAreTilesTest.everyDisciplineChoiceIsTheTiles`). Una scelta nuova include il frammento, con `th:with` per l'elenco (DECISIONI 2026-12-08 (3)).

**Dal 19/12 la carta è piatta, sul fondo blu notte di C1** (Luca, con il video di un'altra app: *«i colori degli sfondi non
sono pesanti come i nostri attuali»*, poi *«C1»*): pagina `#0f1d38`, carta `#17294b`, casella dentro una carta `#1b2e52`, filo
azzurrino (`--line`), solo per la tavolozza rosa; le altre tengono i loro fondi. I gettoni restano e una superficie nuova li
prende come prima (`--metal-face`, `--plain-face`, `--lift-edge`, `--edge-lit`, `--shadow-card`, `--shadow-tile`), ma valgono
il colore pieno e un'ombra trasparente: niente luce del metallo, spazzolatura, velo dell'accento nell'angolo, fianco, filo di
luce né ombra (`TheBackgroundIsLightTest`, `DominoTileStyleTest`; DECISIONI 2026-12-19 (9)). Il testo rosa resta il magenta
pieno (20/12, Luca: *«Imposta magenta uguale a prima ovunque»*): 4,5 a 1 sulla pagina e almeno 3 su carte e caselle, l'eccezione
scritta in `ContrastTest`. Quello che segue sul metallo, il fianco e la luce
è la storia di com'erano fino al 19/12.

**Ogni riquadro e' una tessera di domino, e dal 27/09 una tessera di mosaico: metallo piatto, non
bombato.** Faccia di metallo, due pixel di spessore sul fianco destro e basso, un filo di luce sul
bordo alto e su quello sinistro e un'ombra in basso a destra: `--metal-face`, `--lift-edge`,
`--edge-lit`, `--shadow-card` (o `--shadow-tile`, l'ombra corta di una casella dentro una carta), in
quest'ordine. Non e' decorazione di una schermata, e' *la* superficie dell'applicazione — chiesto
cosi': *"le card devono essere tutte cosi', mettilo come regola"*, e precisato da Luca il 27/09: *«I
box non interagibili devono avere effetto metallico, superficie piatta stile tessera mosaico, bordo
spessore 4px e ombreggiatura e illuminazione coerente»*, e lo stesso giorno gli spessori: *«Bottoni
principali 4px spessore, schede ecc 2px»*. **Piatta vuol dire non convessa, non senza metallo**: per
qualche ora la faccia e' stata la sola spazzolatura, e Luca l'ha vista in produzione - *«le schede
contenenti informazioni prima avevano effetto metallico ora sono piatte, adeguare sennò i bottoni ora
risultano fuori luogo rispetto al resto delle grafiche»*. Quindi `--metal-face` ha la luce di un
metallo piano: una fascia chiara dall'angolo in alto a sinistra (78 pixel, a 168 gradi), lo
spegnimento dall'angolo in basso a destra sullo stesso asse (64 pixel, 17% di nero; in chiaro 4,5%), e
sotto `--plain-face`, la spazzolatura e il colore. In pixel e non in percentuale: un riflesso ha una
lunghezza sua (13/09). Una lineare, non la radiale dei bottoni: la lastra riflette, il cuscino si
volta. La carta, le caselle dei numeri (`.metric`) e quelle di un foglio (`.tile`) hanno tutte lo
stesso fianco, da due (erano quattro, e le caselle tre). Un riquadro nuovo si scrive `class="card"` e
ha finito; una classe nuova che disegna una scatola per conto suo e' una superficie che il resto
dell'applicazione non ha.

**Una barra di avanzamento è nel colore dell'accento, mai a gradiente** (10/12, Davide, sulla barra delle serie: *«devono sempre
essere color accento mai gradiente, fa schifo»*).
**Ogni elemento interagibile batte al tocco, sempre: regola obbligatoria** (10/12, Davide, sulle pastiglie del box
dell'alimentazione che aprivano lo storico senza muoversi: *«tutti gli elementi interagibili in app devono averlo sempre,
nuova regola obbligatoria»*). Un bottone, un collegamento, una piega, un'etichetta di un campo battono da soli (`TAPPABLE` in
`app.js`); **un elemento qualsiasi che risponde al tocco con uno script** (un `div`, un `li`, una casella) porta
`data-tappable`, o un attributo già in `TAPPABLE` come `data-opens-history`: senza, al tocco sta fermo, ed è un difetto
(`EveryTapIsFeltTest`).
**Ogni comando che si preme risponde al tocco con un piccolo battito, e mai un riquadro** (Luca, 29/09, al posto di una
rotazione): **toccata un'icona si stringe lei sola, del 25%** (`is-tapped-icon`, `tap-beat`; anche un comando tutto icona; era il
20% fino al 10/12, Davide: *«aumenta di un 5% l'animazione così si vede meglio»*); **una
scritta - il comando - del 15%** (`is-tapped`, `tap-beat-soft`; era il 10%), sulla proprieta' `scale`, mai `transform`: il chevron delle pieghe ha
gia' il suo. La carta o la tessera che contiene il comando sta ferma. **Tranne la casella che e' essa stessa il comando**
(23/10, le quattro della home cerchiate e le medie dell'andamento): un collegamento steso sopra (`a.tile-open`) fa battere
la casella che lo porta, del 10%. Le carte di «Oggi» (06/12, il carosello sotto passi e sonno, `DayPlan.slides`) battono come le altre carte; «Questa settimana», che non batteva (*«Questa settimana togli effetto battito»*), non c'è più. **Dal 04/11 batte ogni cosa che si tocca, collegamenti compresi, e una riga di elenco batte intera** (Luca: *«deve farlo
qualsiasi elemento interagibile dell'app»*; batteva il collegamento dentro alla riga, con la penna, e la cornice restava
ferma): `a[href]` in `TAPPABLE`, la `.record-tile` al posto del suo `.record-open`, e oltre 200 per 120 il battito della
carta, del 9% (`is-tapped-card`; era il 4% fino al 10/12). Le voci del menu laterale e il suo pannello non si muovono mai
(`NEVER_MOVES`), e dal 04/11 nemmeno le icone della barra in basso (Luca: *«le icone devono rimanere immobili col tocco normale»*), che salgono solo col dito tenuto. Le classi le mette `app.js` al `pointerdown`. Dove il telefono lo sa fare c'e' una vibrazione: **nell'app, su iPhone e su Android,
il comando `haptic` del plugin di casa con lo stile `tap`** (02/11: il tick dell'interruttore in WKWebView non vibra, e gli 8 ms di
`navigator.vibrate` su molti Android non muovono il motore - *«ora non va»*); nel browser `navigator.vibrate` su Android e su iOS il tick di un
`<input switch>`; non il plugin di Capacitor, che l'app nativa non porta. Il tic fuori da un tocco su un comando e' `window.myonoTic()`. **Una vibrazione
che dice qualcosa passa da `window.myonoVibra(volte)`** (lotto 1b, 10/10: una a PAUSA, due a RIPRENDI, tre al bersaglio della corsa, e dal 02/11 una
alla fine del recupero), che sa quale strada ha il telefono - nell'app il comando `haptic` -, e il bottone che vibra da se' porta
`data-haptic-own`, o il tic di casa si somma al suo. Un ascolto solo sul
documento, mai un gancio per bottone: gli elementi che arrivano con uno scambio HTMX ce l'hanno gia'. Con «riduci movimento»
niente. Un comando nuovo e' coperto se e' un `button`, un `.btn`, un `summary`, uno dei segni o una riga che apre
(`a.record-open`). `EveryTapIsFeltTest`.
**Il fianco dei bottoni e' da due pixel dal 28/09**, come quello dei riquadri (`--button-edge`, in tutti e due i temi): li
distinguono la faccia bombata e il taglio, non lo spessore; le frasi «quattro pixel» qui sopra sono la storia, non la regola.

**Le cose piu' corte della luce hanno `--plain-face`, la faccia senza luce**: le pastiglie di scelta
(`.programme-pill`, `.programme-goal`, `.programme-chip`), i passi «‹ Precedente / Successiva ›» e le
colonne della settimana (home e `/planned`). Su una pastiglia da 34 o 44 punti o una colonna larga 40 la
fascia di luce e lo spegnimento coprono tutta la faccia e cadono sulla scritta: la cifra della settimana
accesa scendeva da 4,9 a 4,1 a 1 (rosa) e da 11,7 a 3,2 (mono, chiaro), il «DOM» di oggi da 4,2 a 3,6.
Le pastiglie di scelta hanno il fianco da due dei riquadri, con il filo e l'ombra corta (*«pastiglie con
bordo 2px»*, Luca, 27/09); i passi restano senza (*«presente e successiva piatti»*). Il pannello del
giorno sotto la settimana (`.next-planned`) era metallo velato (27/09) ed e' **una `.card` come le schede
palestra dal 29/09** (*«identica a schede palestra»*, `docs/DECISIONI.md` 2026-09-29 (2)): nessuna velatura sua,
e con la foto della disciplina resta scura anche nel tema chiaro.

Tre cose la fanno funzionare, e ognuna saltata la spegne senza rompere niente:

- **La faccia e' piu' chiara del piano su cui poggia.** Senza, il fianco scuro cade fra due cose
  dello stesso colore e il rilievo resta nel foglio di stile invece che nel disegno — era cosi' per
  mesi, con `--solid: var(--surface-2)` su un fondo `--bg` che a occhio e' lo stesso scuro.
- **Una tessera sopra a un'altra prende un gradino di chiaro** (`.card .card`), altrimenti quella
  dentro sparisce in quella fuori: e' il caso di ogni esercizio dentro alla scheda.
- **Il fianco parte sotto al punto piu' scuro della faccia.** L'angolo in basso a destra di un
  riquadro e' spento all'83% e il primo gradino e' all'80% (poi 60; in chiaro la faccia arriva al 95,5
  e il fianco e' 93 e 82): un fianco piu' chiaro di li' e' un filo di luce fra la tessera e il suo
  spessore, e uno a un soffio dalla faccia si legge come la faccia che continua. Per un bottone il punto piu' scuro e' la faccetta
  in ombra del taglio (intorno al 70%), e il fianco parte al 64 (poi 53, 45, 38; in chiaro 83, 79, 75,
  72).

**I bottoni cliccabili, dal 02/11, sono il loro colore pieno con un bordino netto e lo spessore** (Luca: *«Togli l'effetto
bombato da tutti i bottoni»*, poi *«Bottoni togli anche effetto metallico, sì tutti i bottoni presenti in app e fagli un bordino
netto come le schede Aggiungi attività, fissa una gara o un evento»*): `--button-face` e' `--solid` e basta, `--button-bevel` e'
una riga da un pixel nel colore della cornice (`--frame`) con il filo di luce delle tessere, `--button-edge` lo spessore. Quello
che segue fino ai «due pixel» e' la regola del 27/09, con la bombatura, il metallo e il taglio che non ci sono piu'. Parole di Luca: *«Nuova regola: tutti i bottoni cliccabili devono avere effetto metallico,
superficie lievemente bombata, tridimensionalita' e bordo tagliato con spessore di 6px con
ombreggiatura e illuminazione coerente»*, e poche ore dopo *«Bottoni principali 4px spessore, schede ecc
2px»*, *«Tutti i bottoni cliccabili»*. Sostituisce la tessera da quattro del 25/09, che era la stessa
dei riquadri: un bottone e un riquadro con la stessa faccia e lo stesso spessore non dicono quale si
preme - e con quattro contro due la distanza resta. Tutti, pieni nell'accento compresi:
`--button-face` (dal 02/11 il colore pieno; fino ad allora una radiale col colmo di luce al 40% e al 22%, che si spegne verso
i bordi, sulla spazzolatura),
`--button-bevel` (il taglio: una faccetta chiara da due pixel in alto a sinistra e una scura in basso a
destra), `--button-edge` (quattro gradini dal `--solid` del bottone), `--shadow-button`, e nessun
movimento alla pressione. La regola sta una volta sola, in `button[class], .btn,
a.running-workout, details.plan-create-exercise-card, label.meal-photo, .mic-fab` in fondo al foglio
(la macchina fotografica del pasto e' un `<label>`: e' nella lista, non una copia), e
`ButtonDominoStyleTest` la chiede alla cascata nei due temi; una regola del componente che ridisegna
faccia o ombre e' una seconda copia (quella di «Vedi dettagli attivita'» e' stata tolta).

- **Quello che si preme e' un bottone, anche se ha la forma di una carta**: l'allenamento in corso e
  la carta dell'esercizio nel costruttore delle schede avevano un fianco da tre tutto loro - *«Anche
  allenamento e carta esercizio 4px»* (Luca, 27/09). L'allenamento in corso tiene la velatura
  dell'accento come `--solid` (rimasto aperto, il metallo di tutti); la carta dell'esercizio **aperta**
  tiene fianco e taglio ma ha la faccia piatta dei riquadri (*«carta esercizio aperta con faccia
  piatta»*, Luca, 27/09), perche' sotto c'e' un modulo e una bombatura in percentuale su cinquecento
  punti e' una vignetta sotto ai campi.
- **Non prendono la materia dei bottoni, di proposito,** le voci di menu come «Trend carichi», le
  pastiglie di scelta e i passi dei programmi («‹ Precedente», «Successiva ›»), e le righe di elenco
  (`.record-tile`, collegamenti ma righe, con un filo e non una faccia): sono scelte e righe, e un
  cuscino di metallo li farebbe leggere come il comando della pagina. Le pastiglie hanno il fianco da
  due dei riquadri, i passi niente (sopra).
- **I quattro pixel sono un'ombra, non occupano posto**: non spostano niente, e dove un bottone sta a
  meno di quattro punti da una cosa sotto o a destra il fianco ci cade sopra. «Chiedi una settimana a
  Myono» toccava «Programma una seduta» (27/09; tutte e due andate dalla loro pagina il 09/10); la spunta del tracker
  e' alta 52 perche' 52 piu' 4 fanno i 56 delle scatole accanto. Un bottone nuovo in una fila stretta si
  misura nel browser: niente di disegnato nei quattro punti sotto e a destra, e nessun antenato con
  `overflow` che li taglia (27/09: 24 pagine a 360 e 390, nei due temi).
- **Una luce sola, in alto a sinistra**: il filo di luce dei riquadri prende il bordo alto e quello
  sinistro, il taglio dei bottoni ha la faccetta chiara dallo stesso lato, e ogni ombra portata
  (`--shadow-card`, `--shadow-tile`, `--shadow-button`) cade in basso a destra, lunga quanto la cosa
  e' alta.

**Una proposta che cambia la settimana si risponde con due verbi, «Applica» e «Lascia com'è»** (`week.apply`, `week.keep`;
F5, 31/10): il mattino e «Riorganizza»; **in chat dal 08/12 ogni proposta dice «Confermo» e «Annulla»** (Luca: *«I bottoni
sempre uguale e diventano "confermo" "annulla" per quelle che richiedono conferma e solo "annulla" per quelle automatiche»*), e
una cosa fatta ha il solo «Annulla», pieno nell'accento e largo quanto un bottone della coppia (`.undo-choice`), sotto la carta
al passato; annullata, la carta è spenta (`.proposal-undone`) con l'ora (`.undo-done`). Erano quattro modi di dire sì («Approva», «Va
bene così», «Applica», «Sì»); resta fuori «Conferma la settimana» di «Sistema la settimana», il sì del rituale (F4). Dal
01/11 anche l'anteprima sotto gli orari (F5b: era «Va bene così / Tieni il piano com'era»; la pagina se n'è andata il 13/11). E **una proposta che sposta sedute si disegna con le due file e le
frecce** di `fragments/adapted-week :: rows`, ovunque compaia (F6): in chat dai passi salvati (`AdaptedWeekService.ofSteps`).
In home le proposte stanno nella carta «Myono propone» della sezione «Oggi»; una proposta nuova è una riga lì, non un avviso
suo.
**E una novità che va scelta per forza è un pop-up che non si chiude** (09/12, la lettura del battito): `confirm-dialog` con
`data-sheet-autoopen` e `data-sheet-locked` (Escape fermato in `app.js`, e se Chrome lo chiude lo stesso si riapre), senza X, con un comando solo verso la pagina dove si
sceglie, che la chiude quando si apre (un «Fatto» in fondo non si vedeva, 09/12). **Quando la scelta è un sì o un no, si risponde
lì** (25/12, il consenso alle analisi): i due bottoni nel pop-up, un modulo solo. **E la Home ne apre uno alla volta**, da
`UserAccount.homeAsk()`: un pop-up nuovo che si apre da solo entra lì, in fila, non con un `th:if` suo accanto agli altri. Una
novità che si può rimandare resta una carta sotto «Oggi», come i referti.
**E le notifiche fra atleti stanno nella fiamma in alto a destra** (14/12, Luca: *«icona fiamma […] che racchiude le
notifiche»*): un tipo nuovo (un commento, un invito) è una riga di «Notifiche» (`NoticeRepository`, `notices/index`) e un numero
nel fumetto, non un segno rosso suo su un'icona della barra; e se suona sul telefono passa da `SocialPush` con un `PushTap` suo.
La fiamma accesa (dal 15/12 notte solo il contorno, senza pallino; il fumetto resta finché non lo si tocca) e il fumetto sono rossi fissi (`#ff3040`) in ogni tavolozza, come il flame dato sotto gli allenamenti (dal 16/12 il flame è grigio finché non lo dai tu, e sui tuoi finché nessuno lo dà: il rosso dice che c'è):
l'eccezione scritta all'accento per un segno di notifica (DECISIONI 2026-12-14 (2)).
**E la home è fatta di schede, una sezione per cartiglio** (14/12, Luca: *«Cartiglio degli ultimi allenamenti deve aprire
questo qua, non quello che hai fatto te»*): ogni sezione porta `data-panel` con la sua scheda (dal 14/12 notte dentro una `.home-slide` della pista), e un cartiglio
mostra la sezione com'è, titolo compreso (tranne «Oggi», dal 14/12: il titolo lo dice il cartiglio), mai una versione ridotta. Una sezione nuova della home sceglie la sua scheda con
`data-panel`, o non si vede in nessuna; un foglio che il server apre dall'indirizzo dice la sua scheda in
`DashboardController.homeTab`, o arriva aperto dentro una scheda nascosta. Il ritaglio di ogni carta sotto il suo
cartiglio è un `clip-path` scritto in percentuali e punti (i punti stanno nella regola, per ognuno dei cinque cartigli), e la
foto della carta non si sposta né si ingrandisce: sale solo il fondo (DECISIONI 2026-12-14 (5)). **Dal 14/12 sera le schede
sono un carosello**, tutte nella pagina: una sezione nuova si disegna con la home, mai al primo tocco (DECISIONI 2026-12-14 (6)); **e dal 14/12 notte lo scorre il browser** (Davide: *«Quello della settimana va bene fallo identico»*): una sezione nuova è una `.home-slide` della pista, con la sua `.home-tab-frame`, nell'ordine dei cartigli (DECISIONI 2026-12-14 (9)); **e dal 15/12 con la sua icona sul cartiglio** (`.home-slide-ico` e `fragments/home-tab-icon`, accesa solo a scheda ferma; DECISIONI 2026-12-15 (1)).
**E gli avvisi della home stanno sotto «Oggi»** (06/12, Luca: *«Confermo avvisi sotto alla scheda con condizione»*), **e dal
14/12 dentro la sua carta**, in `.today-notices` (*«I messaggi sempre sulla scheda di oggi»*: sotto la carta li vedeva ogni
scheda del carosello); **e dal 27/12 subito sotto la condizione e i numeri del giorno, sopra «Chiedi a Myono»** (*«Avviso della
carta subito sotto scheda home, sopra a chiedi a myono. Tutti gli avvisi d'ora in poi andranno lì»*), in un file loro,
`fragments/home-notices`, che chiama `readiness-hero :: hero`: un avviso nuovo della home va lì dentro, né in cima né in fondo
(in fondo, in `.today-notes`, restano la nota nuova e la riga della salute, che non avvisano di niente); **e dal 15/12 «Non hai fatto questo allenamento» (`skip-box :: skipBox`) è l'ultimo**, sotto gli avvisi con il bordo magenta (*«I messaggi con bordo magenta sono più importanti»*): un avviso nuovo col bordo magenta va sopra di lui; quelli del guscio la pagina li chiama con `layout :: setupBanners(true)`
(`TheNoticesSitUnderTodayTest`). **E dal 23/12 si aprono sopra la Home finché non sono risolti** (Luca: *«che siano fastidiosi
finché non vengono risolti così siamo certi che utente li legga, mettici una X per chiuderlo ma se non soddisfatto il giorno dopo
torna»*): le stesse carte, nel loro posto, dentro `.notices-pop`; quando qualcosa chiede e oggi non c'è stata la X il server mette
`is-pop`, e il foglio di stile le disegna sopra tutto. Un avviso nuovo che chiede qualcosa all'atleta va dentro `.notices-pop`
**e** in `HomeNotices.asks`, o resta una carta che nessuno apre; la X è un modulo, senza script (`TheNoticesOpenOverTheHomeTest`).
**In chat una proposta che tocca sedute o date è una carta, come la vetrina** (16/11, Luca: *«deve mostrare sempre così
graficamente pulito [...] le sedute che sposta e che modifica [...] E sempre con un rimando link alla sezione apposita»*):
`fragments/proposal-card`, nel fumetto del coach al posto del primo paragrafo del riepilogo - il titolo breve, una riga per
seduta (sagoma, nome, giorno in maiuscoletto con la nota, a destra il valore di prima barrato **in fila** con quello nuovo,
o la parola), la settimana con le linee quando si sposta qualcosa, la prosa che resta, «Confermi?», i bottoni («Confermo» e
«Annulla», dall'08/12 anche sotto una settimana) e il collegamento. La riga con i due valori dice il giorno corto
(«lun · ritmo facile»).
Le righe le scrive `ProposalCards` dai passi salvati, mai il modello; un tipo di proposta nuovo che tocca sedute ha la sua
carta lì. Uno spostamento sta nella riga piccola con la freccia («giovedì → venerdì»): la riga ci deve stare a 360, e si
misura (`DECISIONI.md` 2026-11-16 (3)). **La carta sostituisce il paragrafo solo se dice tutto quello che si conferma**
(revisione del 16/11): una seduta sparita, un test che non c'è più, un campo cambiato che la riga non sa dire, e
`ProposalCard.complete` è falso - la carta va sotto al paragrafo, che resta intero. Un tipo nuovo che cambia un campo nuovo lo
disegna, o lo segna. Le due file con le linee stanno dentro alla carta della proposta, `adapt-card proposal-week` **senza**
`card` (con `card` avevano metallo e ombra accanto alle righe a filo): le tinte delle linee e lo stato dello script stanno su
`.adapt-card`, non su `.card.adapt-card` - fino al 16/11 lì, e una settimana senza `card` non aveva linee.

**Il raggio di un bottone è 12 punti dal 19/12** (16 dal 12/11, quello delle tessere: Luca, *«tutti i bottoni in app devono avere stesso raggio di
curvatura negli spigoli delle schede»*; poi il mock 3a, meno tondi), **e la sua parola è 16 al peso 500** (14 sui piccoli; Luca, 19/12: *«le scritte in
bianco così piccole dentro tutti i bottoni si leggono male»*, `AButtonSaysItsWordClearlyTest`): `--r-button`, sui bottoni con una parola (`.btn` e famiglia) e su quelli d'invio. Erano
pastiglie. Un bottone nuovo con una parola lo prende da `.btn`, o scrive `var(--r-button)`, mai `999px`. Restano tondi i segni a sola
icona e le pastiglie di scelta, che non sono comandi.

**Due stili, Bento e Vetro, nel pannello della tavolozza** (13/11, `docs/DECISIONI.md` 2026-11-13 (1); un tondo solo con i colori dal 10/12, per fare posto a «Sincronizza»): `<html data-style>`, dal profilo.
**Vetro ha preso il posto di Galassia il 22/12, e il suo valore resta `galassia`** (DECISIONI 2026-12-22 (2)): le regole qui sotto che
dicono Galassia valgono per lui. Le sue stanno nel blocco «VETRO» in fondo ad `app.css` e nominano solo `:root[data-style="galassia"]`, così
Bento non si muove; quello che solo lui disegna porta `only-vetro`. **Il vetro è uno**: `--glass` per una carta sulla pagina
(`--glass-lit` per la prima di una parte, con le due luci), `--glass-tile` per quello che sta su una carta, `--glass-pill` per un comando,
`--glass-rim` per il bordo. Una superficie nuova prende uno di questi, mai il blu della tavolozza: le sezioni ce l'avevano, e
Luca: *«Le altre sezioni hanno colore sfondo diversi dalla home»*. **La barra in basso porta le parti della Home** (`.bar-part`), e la
Home ha una pagina in alto sua (`fragments/vetro-hero`, con la sagoma del recupero). **L'avviso sulla scheda di oggi lì è un allarme
accanto all'anello** (23/12, `.vetro-alarm`, `data-sheet-open="avviso-oggi"`; Luca: *«Gli avvisi devono essere più evidenti»*): apre
un foglio con la frase intera e «Va bene», e la carta `#gambe-pesanti` si disegna solo in Bento. Un avviso nuovo sulla seduta di oggi
passa da quel foglio, non da una carta in fondo alla Home (`TheHeavyLegsNoticeIsOnTheHomeTest`). Un pezzo che esiste nei due stili si scrive con
`'galassia' == style`, e si guarda in tutti e due (`VetroTest`, `TheVetroHomeTest`).
Galassia è un blocco solo in fondo ad `app.css`, sotto `:root[data-style="galassia"]`, ed è l'unico posto dove un alone c'è
(`NoGlowTest` guarda tutto il resto, la landing compresa dal 27/12). L'alone arancione degli anelli dei macro oltre
l'obiettivo (01/12) è uscito il 24/12 con ogni alone degli anelli (Luca: *«Togli alone neon ai cerchi macro»*): oltre l'obiettivo
parlano i numeri arancioni. Un alone è fermo, mai su qualcosa che si ridisegna a ogni fotogramma.
**In Vetro una tessera dentro una carta è vetro scuro** (`--glass-tile`, 24/12, Luca: *«falle di vetro scuro anziché chiaro»*), e una
carta, una pastiglia, un bottone e una tessera del menu sono vetro chiaro: una tessera nuova legge quel vetro e non ne scrive uno
suo (`TheTilesAreDarkGlassTest`). **Il box scuro con il bordo che sfuma** (`--dark-box`, `--dark-box-lit`) è di dove
parla Myono: «Myono dice», il box del pasto e il riepilogo del coach di una seduta finita (28/12), una regola sola per i tre
(`TheFoodBoxOfVetroTest`, `TheCoachsSummaryIsTheDarkCardTest`). L'anello acceso è una tela disegnata
una volta da `app.js` («L'anello di Galassia»). Una superficie nuova che in Galassia deve accendersi aggiunge le sue regole in quel
blocco, non un alone suo altrove.
**Dal 15/12 Bento è il Galassia dei mock** (Luca: *«galassia rimane uguale a ora, bento diventa il galassia di questo
mockup»*): ogni regola di Galassia nomina anche `:root[data-style="bento"]`, e una regola nuova di Galassia che deve valere in
Bento nomina tutti e due. Sopra c'è il blocco «THE NEW BENTO» in fondo ad `app.css` (cartigli staccati, anello aperto, numeri in
due colonne con le linee dei sette giorni). Quello che solo Bento disegna porta `only-bento`, nascosto altrove da una regola
sola: lo stile si cambia senza ricaricare, quindi il markup c'è per tutti e due (`TheNewBentoTest`, DECISIONI 2026-12-15 (7)). **Dal 15/12 sera la Home di Bento è corta** (*«troppo lunga»*): la condizione accanto alle sue parole, Passi, Sonno e HRV (dal 15/12 notte Battito) in
fila sopra «Bruciate oggi» (con `order`, il markup resta quello di Galassia), dal 20/12 le calorie come una linea arancione
sui giorni chiusi, oggi escluso (`.burn-line`, `HomeLines.burn`), e la pastiglia di oggi larga in fondo (DECISIONI 2026-12-15 (11)). **Dal 15/12 notte la carta della condizione porta «Oggi»** e, sotto, il check-up fatto o da fare (`.readiness-today`, `only-bento`;
le parole della condizione sono `display: contents`, celle della sua griglia); **dal 17/12 finché il check-up è da fare «Oggi» è lui**, con «+N» per le sedute di oggi (`DayPlan.sessionsToday`), **e dal 20/12 è un avviso** su tutte e due le righe della colonna (`.checkup-alert`: il battito in un cerchio, «Check-up da fare», perché, «+N»; bordo e velo dell'accento), senza la porta sotto e senza la frase con il bottone sotto le tessere (Luca: *«rendilo un po' più simile a un avviso»*); **e dal 24/12 «Myono dice» senza un commento dice come iniziare la giornata** (`box-comment :: invite`, `dashboard.comment.startTheDay`; Luca: *«Myono dice vuoto non va bene»*), mai un riquadro vuoto, e fatto torna il carosello: le due carte a 16 punti dal bordo, l'anello e la
sua parola con la stessa aria sopra, in mezzo e sotto, misurata sullo schermo; i pallini dicono il carosello. **E Passi, Sonno e
Battito disegnano dati veri**: le sette colonne dei passi, i gradini della notte e le dodici colonne del battito vengono dal server
(`PhoneShapes`, `fragments/phone-shapes`), uguali in grande nelle loro pagine; un grafico nuovo di una tessera fa lo stesso, mai un
disegno di prova (DECISIONI 2026-12-15 (15)). **Ogni tessera ha la stessa aria sopra e sotto, 9 punti dall'inchiostro al bordo** (*«stessi bordi sopra e sotto»*), misurata sullo schermo e non letta dalle regole: un'etichetta o un arco aperto tengono spazio vuoto loro (DECISIONI 2026-12-15 (14)).
**In Home l'alone del Feed sta solo sotto «Myono dice»** (15/12, Luca: *«Effetto neon solo a card condizione e box
myono dice»*; dal 20/12 la condizione e «Bruciate oggi» non hanno più scatola, né fondo né bordo né foto né alone: *«Rimuovi box di
sfondo non solo alone neon»*, `TheHomeTilesGlowLikeTheFeedTest`): il gettone `--neon-under`; un'altra tessera della Home non lo prende. **L'anello delle calorie non ha
alone** (*«Elimina effetto neon, mantieni gradiente»*), e
«Myono dice» porta le tre stelline nell'angolo (DECISIONI 2026-12-15 (5)).
**In Galassia i pieni sono vetro** (14/11), **e in Bento** (15/12): un pieno nuovo entra nella lista del «vetro dei pieni» e dice il suo colore con
`--vetro`, non si ridisegna da sé; lo spento resta fuori (`:not(:disabled)`). **Dal 16/12 il vetro è lucido e liscio** (Luca: *«lucido
ma liscio non bombato»*, *«riflesso netto»*): tinta piatta, riflesso netto sulla metà alta, niente bagliori radiali. **Dal 19/12 il colore è pieno e saturo** (Luca: *«sembra solo uva»*, poi il mock 3a): una sfumatura del colore schiarito in alto
a sinistra e scurito nel nero, mai nel blu della pagina, che lo spegneva, sotto un riflesso leggero. `GalassiaTest.theFillsAreGlass` li chiede alla cascata. **Dal 20/12 la scritta su un pieno è nell'altro colore della tavolozza** (Luca: *«scritta in color dettaglio e viceversa»*), scurito su un pieno chiaro e schiarito su uno scuro: `--on-vetro`, da `--on-accent-fill` e `--on-detail-fill`; una tavolozza nuova dice i suoi due (DECISIONI 2026-12-20 (3)).

**La nota della diagnosi è una classe sola, `.coach-note`** (01/12, Luca: *«in font più piccolo, grigio e corsivo»*): sotto
ogni testo scritto dal coach (dal 01/12 sera; la mattina solo dove il secondo controllo vedeva una diagnosi), in chat, nei
riquadri «Myono dice», sotto la lettura di un referto e il riepilogo di una seduta; mai sotto una frase del server. 12 punti,
corsivo, `--mut`; il testo lo scrive il server da `CoachTopicPolicy.diagnosisNote`, mai un pacchetto dei messaggi e mai il
template. Una superficie nuova che mostra una risposta del coach la mostra con questa classe, non con uno stile suo; **in un
riquadro piegato non c'è, e si vede in fondo aprendolo** (Luca, 03/12: *«lì rimane anteprima del messaggio completo, aprendolo
in fondo appare il messaggio grigio. Ovunque»*; `TheDiagnosisNoteIsUnderTheAnswerTest`). E piegato, un riquadro mostra tre righe della lettura
(06/12; otto dal 02/12: *«anteprima di massimo 2/3 righe poi scritta leggi tutto»*).

**Spento non sembra premibile** (06/10): `.btn:disabled`, una regola sola dopo i pieni nell'accento - faccia grigia e
piatta, niente taglio, fianco né bagliore, testo spento. «Avanti» dell'ingresso, spento mentre la foto parte, restava
pieno nell'accento perché l'aspetto da spento l'aveva solo il salva dei fogli. Un bottone che si spegne non ha bisogno
di una regola sua (`ADisabledButtonDoesNotLookPressableTest`). **Tranne su una superficie piena nell'accento**: la faccia scura,
sul rosa della piega «Registra un pasto», diventava un blocco viola illeggibile (13/11); lì lo spento è il velo del campo,
con l'inchiostro della superficie.

**Ogni icona che si preme poggia su una tessera da due pixel** (dal 27/09; bombata fino al 02/11, poi piatta come i bottoni). Luca, cerchiando
condividi, grafici e X sulla carta dell'ultima sessione: *«Queste tre icone includile in riquadri e
rendili bombati con spessore ma da 2px anziche' 4 (tutte le icone cliccabili devono avere spessore 2px
e bombatura, ombre luci e bordi)»*. Fino ad allora i segni (`+`, `×`, condividi, la penna) erano solo il
glifo. Adesso `.orb-x` e `.page-top-sign` hanno sotto al glifo una tessera: `--button-face`,
`--button-bevel`, `--sign-edge` (due gradini, la curva dei bottoni a meta' dei passi) e `--shadow-tile`.
**La tessera e' il `::before`, non l'elemento**: il bersaglio resta 44 per 44 (34 per 30 nelle righe di
prima) e non disegna niente, la tessera e' **da 27 per tutti, con il segno da 17** (24/10, Luca: *«I bottoni tutti da 27
px»*, *«un valore che vada bene per tutti»*; era 32, e 22 e 28 su qualche riga) e centrata, con l'aria dove cadono fianco e
ombra - cosi' nessuna riga cambia misura («Altro allenamento» resta intero a 360, 127,7 punti su 130).
Il glifo tiene il suo colore. Un segno con un bersaglio allargato da un `padding` sposta la tessera con
un `right` sul `::before` (condividi nello storico senza la X). `OrbXStyleTest` chiede la tessera alla
cascata, e che sia 27 con il segno da 17 ovunque, la penna di «Modifica» compresa. **Anche i − e +** del peso target di «Obiettivi»
(24/10 sera, *«più piccola 27 px come i bottoni x»*): sono `.orb-x.goal-step`, con il segno nell'accento come condividi
(`TheGoalsPageTest.theStepsAreTwentySeven`). Un comando nuovo a sola icona e' un `.orb-x`, non un `.btn` piccolo. *Restano fuori, confermato da Luca*: il «?» delle testate (`.page-top-explain > summary`,
disegna gia' un suo cerchio) e le frecce delle settimane - *«? e frecce senza tessera»* (27/09).

`DominoTileStyleTest`, `ButtonDominoStyleTest` e `OrbXStyleTest` tengono i numeri — due gradini fino a
`2px 2px` per i riquadri e le pastiglie, quattro fino a `4px 4px` per i bottoni, due per i segni, la
luce in pixel della faccia dei riquadri e il colore pieno dei bottoni con il loro bordino (dal 02/11), la faccia senza luce delle
cose corte, in tutti e due i temi, e che bottone e riquadro non abbiano lo stesso spessore — ma i
numeri giusti li decide solo il rendering: **questa e' una regola che si verifica guardandola**, in tema
scuro e in tema chiaro e nei sette accenti, perche' su fondo bianco una rampa che regge sul nero diventa
un buco.

**Una tessera DENTRO a una carta non ha una faccia sua: ha un filo.** Il gradino di chiaro vale per
*una* tessera sopra a un'altra. Trenta di fila dentro alla stessa carta non sono un rilievo, sono una
carta schiarita con dentro dei nomi — *"lo sfondo delle card non deve essere chiaro"*. Una riga di
elenco quindi e' `1px solid var(--line-soft)` e raggio 12 (`.record-tile`), che era la riga di una
scheda palestra, il disegno da cui questa famiglia viene; dal 26/09 le schede della libreria sono di
nuovo righe di questa famiglia.

**Una riga di elenco e' fatta sempre allo stesso modo, e tutte le righe sono alte uguale.**
Nome su UNA riga tagliato con i puntini, sotto una riga piccola in condensato maiuscolo (la data, o
cosa dice quella riga di se'), a destra il valore, in fondo la X. **Niente dentro a una tessera va a
capo**: basta una riga su tre che ne occupa due e l'elenco si legge a scalini. Tagliare un nome si
puo' *perche' il foglio c'e'* — toccando, il nome intero e' il titolo; senza il foglio si torna a
mandare a capo.

- **Tutto quello che sta a destra del nome ha una larghezza fissa o un minimo**, o il numero di
  QUELLA riga esce dalla colonna di tutte le altre. E' tornato da quattro porte diverse, e ogni volta
  si misura invece di guardarlo: i bordi destri devono stampare lo stesso numero su ogni riga.
- Il nome cede con `flex: 1 1 0` e `min-width: 0`. Con la base `auto` la misura di partenza e' la
  larghezza del CONTENUTO, e un nome lungo manda a capo tutto il resto.
- **Il nome ha tutto lo spazio che la riga puo' dare, e si conta.** Una tessera dentro a una carta paga due
  rientri per lato, quello della carta e quello del collegamento: sui pasti di `/diet` erano 110 punti al nome a
  360, «Pane e mar…». Le carte di `/diet` tengono le tessere a 6 punti (il raggio della carta meno quello della
  tessera), e il collegamento non tiene margine davanti alla X: 138 (26/09, `TheFoodPageTakesAFingerTest`, il
  conto dalla cascata).
- **Il bersaglio e' la tessera intera**, non un'icona da venti pixel: il margine interno sta sul
  collegamento e non sulla tessera, o i dodici punti sopra e sotto non prendono il dito (misurato il
  26/09 con `elementFromPoint`: collegamento alto 41 su una riga di 67). La X sta FUORI dal bottone
  che apre: un bottone dentro a un bottone non e' markup valido, e un `<form>` dentro a un elemento
  interattivo e' la trappola gia' pagata con "rimuovi esercizio" che salvava l'esercizio. **La X e
  ogni comando piccolo prendono 44 punti** (di layout: dal 29/09 il dito della X che cancella o chiude ne prende 38, `clip-path: inset(3px)`,
  per evitare tocchi indesiderati - Luca, «la X ovunque»), anche dove il disegno e' piu' piccolo: un margine
  negativo o uno pseudo-elemento trasparente allargano il bersaglio senza cambiare il disegno (i comandi della testata dal
  24/12: 36 punti di disegno, 44 per 44 sotto il dito, `TheTopCommandsAreSmallTest`). **Lo
  pseudo-elemento si misura dal bordo interno**: il filo da 1 di un bottone secondario gliene toglie uno
  per lato, e «Togli per oggi» o «+30s» prendevano 42 accanto a un pieno da 44 (26/09, misurato col dito:
  `.btn-sm::after`, `.rest-timer .btn::after`).
  **Ma non lo pseudo-elemento di un'etichetta**: `elementFromPoint` lo da' all'etichetta, ma il tocco vero di
  Chromium manda il click al contenitore, e la casella non si spunta (i consensi della registrazione, 03/10, col dito
  via CDP; sullo pseudo-elemento di un bottone il click arriva al bottone). L'etichetta allarga se stessa: e' la riga,
  e la casella le sta sopra (`.auth .checkbox-row`).
- Nella colonna di destra ci va quello che la riga ha: un numero dove c'e', lo stato dove non c'e'
  un numero (`.record-state`), e **dove non c'e' ancora niente si scrive che non c'e'** — una colonna
  vuota accanto a una colonna di numeri non si legge come "manca", si legge come un difetto di
  allineamento.
- **A sinistra, quando la riga ne ha uno, un segno da 40 punti** (`.record-ico`): l'icona di quello
  che e', o la casella del giorno (`.record-ico-day`, giorno e mese, e l'anno sotto quando non e'
  quest'anno). **Una misura per elenco**, o i nomi non si incolonnano; da 40 anche il disco del numero
  di un blocco e del riepilogo di una seduta (`.session-exercise-n`). **Un esercizio di palestra ha la miniatura da 56**
  (26/10, `fragments/exercise-photo :: thumb`), con il manubrio dove le foto non ci sono, nella seduta, nelle carte della
  scheda, nella creazione guidata e in «Sostituisci», e il numero e' «Esercizio 1» sopra al nome: la stessa nelle tre, o le carte non si
  incolonnano. **Dal 24/11 ogni esercizio del catalogo ha la sua immagine, sempre** (*«Ogni esercizio deve avere un immagine
  correlata SEMPRE»*): il disegno di RepDB, o la foto dove il disegno non c'è, e il manubrio solo per un nome scritto a mano. Un
  esercizio nuovo nel catalogo nasce con il suo disegno (`EveryCatalogPhotoIsThereTest`), e il percorso lo dà il catalogo
  (`CatalogExercise.picture`), mai scritto nel template. Le righe
  di «Riordina» sono quelle della libreria, senza disco. Nasce con la home del mock 01
  (26/09); dal taglio 5 lo portano anche lo storico allenamenti e gli import (era un segno da 22 dentro al
  nome). **Una sagoma generica prende l'accento del testo nella regola della riga** (`.agenda-list`,
  `.history-tile`, `.job-row`, `.record-tile.body-row` `.record-ico .ico`): per conto suo `.ico-training` e' il
  secondo accento, e con volt nel chiaro e' bianco su bianco - «Che atleta sei» era una casella vuota perche' la
  regola non copriva le righe dell'account (verifiche del taglio 9, `TheAccountIconsReadInTheLightTest`). La riga
  rossa riporta la sua sagoma al colore del pericolo.
- **La riga piccola si misura a 360 punti, e se non ci sta si accorcia il contenuto**, non si lascia
  che i puntini mangino la parte che conta: quanto manca a una gara sta in un pezzo che non cede, il
  tipo in uno che c'e' intero o non c'e' (`.event-row-bits`, una riga alta una riga con il resto a
  capo, dove non si vede), e **il separatore lo scrive il foglio di stile sul pezzo che separa**,
  cosi' se ne va con lui invece di pendere («FRA 38 GIORNI ·»). Un comando della riga («Modifica»)
  o il suo risultato stanno in coda alla riga piccola, allineati a destra, e non in una colonna
  accanto alla X: li' si prendevano il nome («Hyrox Mila…» a 360 punti, 26/09).
- **L'agenda e' allineata dal 26/09** (`.record-tile.agenda-row`): gli allenamenti registrati, le
  righe dei collegamenti (le sedute fuori settimana fino al 11/12: ora sono «Le prossime settimane», sotto). Una riga che apre un pannello nella pagina e non
  un'altra pagina e' un `<label>` per il radio del pannello: le etichette sono maiuscole e spaziate
  per la regola dei moduli, e la riga lo annulla. E una riga che porta altrove non ha la freccia a
  destra quando il nome non ci starebbe: misurato a 360, «Chiedi una settimana a Myono» (la riga tolta il
  09/10) chiedeva 220 punti e ne aveva 186.
- **«Le prossime settimane» sono tessere per settimana dal 11/12** (`training/planned.html` `#fuori`, `OutsideWeek`; Luca, dal mock
  dopo il piano di Bevel, *«font più piccoli»*): la testata è una piega con quando («Prossima settimana»), quante sedute, le date,
  una barra con un segmento per seduta acceso quando è fatta e i totali di tempo e km; sotto una riga per giorno, la sagoma in un
  cerchio tratteggiato (pieno con la spunta quando è fatta, rosso con la bandiera per una gara), il giorno e l'ora in piccolo, il
  nome, durata e km, «›». I giorni vuoti di una settimana che viene sono «Riposo», fino alla fine della finestra; una settimana
  passata mostra solo quello che è rimasto indietro, con lo stato in coda alla riga piccola. **La riga non ha la X**: «Elimina»
  sta nel foglio che apre. Le classi sono `coming-*`: `week-day` e `week-card` erano già della settimana in alto.
- **Le righe di «Riordina» in una scheda sono allineate dal 26/09** (`.record-tile.plan-row`, nate con la libreria delle
  schede, tolta il 24/10): la presa a sinistra e
  prima nel markup (nessun `order`: `.plan-grip` non ne ha piu'), il collegamento con il nome e la riga
  piccola. Il margine del collegamento e' di due punti dal lato della presa, e un nome lungo si
  taglia con i puntini. **La presa e'
  l'eccezione scritta ai 44 punti**: larga 32 e alta quanto la riga (65), cioe' un bersaglio piu'
  grande di un 44 per 44, e a 44 di larghezza toglierebbe dodici punti al nome a 360. Senza script
  le due frecce prendono il suo posto, 44 per 44, con sei punti sopra e sotto, e la riga con due
  frecce e' alta 106: la sola riga di altezza diversa, e solo senza script (26/09).
- **Lo storico allenamenti e' allineato dal 26/09** (`.record-tile.history-tile`, taglio 5): **due comandi,
  condividi e la X, in una colonna sorella del collegamento**, e non in coda alla riga piccola ne' stesi sopra al
  collegamento: la cifra resta del collegamento, e un velo e' un impilamento. **Ogni punto della riga risponde**:
  i comandi sono alti quanto la riga, e **il posto di un comando che manca lo prende un altro** - condividi
  dove manca la X, il collegamento dove manca condividi (una seduta aperta, e senza script, dove condividi non
  si disegna) - con la cifra nello stesso punto su ogni riga. Una colonna larga 88 con un quadrato vuoto era
  un posto morto (misurato col dito, 26/09); una colonna che si stringe dove un comando manca da' 44 punti al
  nome e manda la cifra di quella riga fuori colonna (provato: le cifre a zig-zag; Luca, 26/09: *«Cifre
  allineate»*). La riga dice cosa ha (`.history-no-share`, `.history-no-x`), e `TheHistoryTakesAFingerTest` fa il conto dalla cascata per i
  quattro tipi di riga, con e senza script. Il nome cede con i puntini (aprendo, e' il titolo della pagina);
  **la riga piccola e' in pezzi che non cedono**: il giorno e l'ora (a 360 i puntini si mangiavano i minuti),
  e **su una riga con un record la corona con «Record» al posto dell'ora**, poi il giorno se ci sta - dopo il
  giorno e l'ora «RECORD 10K» a 360 e 390 non ci stava mai, e il record non si vedeva su nessun telefono. La
  distanza la dice la cifra; la frase intera sta sotto il titolo della pagina dell'attivita'. Gli import
  (`.job-row`) sono l'eccezione dichiarata al «niente va a capo»: non c'e' un foglio che mostri il nome del
  file intero.
- **Le note e le conversazioni sono allineate dal 26/09** (`.record-tile.memory-row`,
  `.record-tile.conversation-row`, taglio 7). Le conversazioni seguono la regola: il titolo con i puntini, il
  giorno a destra. **Le note fanno due eccezioni, scritte**: la nota **va a capo, senza puntini** (T7-D9: e' il
  contenuto, non un nome, sulla pagina della trasparenza dovuta all'atleta); e **la riga piccola va a capo**
  (`.memory-row-sub`, `flex-wrap: wrap`) invece di accorciare il contenuto (verifica delle regole del taglio 7, M8,
  27/09). **Dal 04/10 la riga non e' un collegamento** (Luca, con un riassunto che passava sotto la penna: *«il
  testo del riassunto non deve toccare le icone cancella e modo a destra, e il testo deve essere espandibile»*): la
  penna e' il collegamento al foglio, penna e X stanno nell'angolo in alto a destra, e **il testo gira attorno a
  loro** con un segnaposto che galleggia (stretto per due righe, largo sotto - una colonna per tutta l'altezza dava
  156 punti a ogni riga a 360); una nota oltre `MemoryEntry.FOLDS_AFTER` caratteri **si piega a quattro righe** e si
  apre toccandola (`<details>`: dentro a un `<a>` non sarebbe markup valido). La piega taglia con `overflow: clip`:
  `hidden` apre un contesto di formattazione, e il testo starebbe tutto accanto al segnaposto. E il margine che
  lasciava il posto alla penna (54 punti) non c'era: lo batteva la regola di gruppo delle righe, scritta dopo con lo
  stesso peso - si chiede alla cascata (`TheNoteTextGoesRoundTheIconsTest`).
- **Lo storico di gare, infortuni e record e' allineato dal 27/09** (taglio 8). **La gara e' la riga delle
  date** (`.record-tile.event-row.race-row`, la stessa di home e `/programma`) con una differenza scritta:
  **il tipo viene per primo, sempre**, e il punto passa su «quanto e' passato» (`.race-row`), perche' e' il
  pezzo che cede; in coda il tempo o «Com'e' andata?». **L'infortunio e il record sono righe come quelle
  dei pasti** (`.injury-row`, `.pr-row`): il margine sul collegamento e non sulla tessera, la X larga 44 e
  **alta quanto la riga**, la cifra (i giorni, il valore) a destra nello stesso punto su ogni riga. Le carte
  di gare e infortuni hanno sei punti di margine (`.card.history-rows`): a 360 con dodici le date di un
  infortunio finivano nei puntini. L'infortunio dice le date e lo stato nella riga piccola, l'anno una volta
  sola, e mai «risolto» su un aperto. **Dal 26/10 dolori e infortuni sono una lista sola** (Luca, mock A): la riga piccola
  ha in testa l'etichetta di cos'e' (`injury-tag`: Dolore, Infortunio, Infortunio guarito) e la data, «da 13 SET» o «→ 17
  LUG», e la parola dello stato non c'e' piu': con l'etichetta a 360 non ci stava, e la dice gia' la data o la cifra. `TheStoricoTakesAFingerTest` fa i conti dalla cascata, con e senza script.
  **Un foglio scritto dentro alla sua riga prende le regole della riga**: `.record-tile .orb-x` (34 per 30) teneva
  a 34 la X della testa del foglio di un infortunio e di un record, che senza script è l'unico modo di chiuderlo -
  la X della testa vuole una regola sua (verifiche del taglio 8, 27/09).
- **L'account è allineato dal 27/09** (`.record-tile.body-row` in `.card.profile-rows`, taglio 9): il profilo,
  `/connections` e `/privacy` sono righe di impostazioni - il nome, la riga piccola quando serve, il valore o la
  freccia a destra - in carte che tengono le tessere a sei punti, e **tutte alte uguale** (il collegamento ha il
  minimo della riga con la riga piccola: 68 con e senza). Un valore lungo sta nel foglio, non a destra: «187
  STIMATA» toglieva al nome «Frequenza massima» i suoi punti a 360, e ora il numero sta a destra e «stimata
  dall'età» nella riga piccola. La riga che fa una cosa che non si annulla è `.is-danger`, in fondo, e apre un
  foglio con la conferma; «Esci» è un modulo con il bottone a forma di riga (`.record-open-form`).
- **La carta «Ultima sessione» è allineata dal 27/09** (`.record-tile.last-session-row`, mock A). **Dal 13/12 la terza casella di una palestra fatta qui sono le due sagome della mappa dei muscoli**, solo colori, che aprono la mappa grande (`.metric-muscles`; le mappe della carta si leggono in una volta, `MuscleWork.ofSessions`), e il volume (si scrive così dal 22/12, mai «tonnellaggio») resta dove la mappa non c'è. **E la terza casella di un allenamento che non è palestra, con il battito, è la sua linea** (13/12, `.metric-heart`, una lettura per la carta, `TelemetryQueryRepository.heartSlicesOf`), che apre i grafici, e «Valuta questo allenamento» passa a destra. **Dal 13/12 sera la riga piccola è una sola, giorno · fonte · ora** (a 360 cede l'ora), **e dal 16/12 la carta è l'elenco delle ultime quindici attività, cinque per pagina** (`LastSessionsService.SHOWN`, `RecentActivity.pagesOf`, `[data-recent-pager]` in `app.js`; Luca: *«paginato a 5 [...] 3 pagine in tutto»*): ogni attività è un `details.recent-fold` con la faccia piccola (`last-session :: miniFace`, `.last-session-mini`: sagoma, nome, giorno · ora · fonte, l'anteprima a destra) e dentro le caselle del suo tipo e «Apri l'allenamento ›»; la prima porta sotto «Myono dice» e il caricamento, le altre no; sotto le pagine «Storico» e «Record»; fra due righe 16 punti (DECISIONI 2026-12-16 (14)). **Dal 22/12 l'anteprima a destra c'è sempre** (Luca: *«Attività recenti deve sempre mostrare battito o silouette»*): i muscoli degli esercizi, se no il battito, se no quello che lo sport allena (`LastSessionCard.rowMuscles` e `rowHeart`, `MuscleWork.worked`), anche per le gare; una riga nuova passa da `last-session :: miniPreview`. Il CrossFit fatto in app ha la mappa anche lui (`LastSessionCard.liftsMuscles`). **Dal 11/12 ogni allenamento
  è una tessera sola** (`.last-session-block`: faccia, bordo e ombra di una carta, l'eccezione scritta a «una tessera dentro una
  carta ha un filo», Luca: *«rendi più evidente che è una scheda unica»*), la riga ne è la testa con un filo sotto e dice il giorno
  e l'ora, senza occhiello sopra la carta; «Avvia o registra un allenamento» sta nella riga del titolo della sezione, dal 11/12 sera
  il solo quadrato col «+» (la frase resta per il lettore di schermo), perché sulla foto la frase la copriva. La riga dello
  storico in cima a ogni allenamento, con i comandi **in una colonna sorella**, alti quanto la riga. Qui non c'è una
  cifra da incolonnare, quindi la colonna è larga quanto quello che ha (senza script condividi non c'è, e il nome
  prende il posto). **Dal 24/10 i comandi sono condividi, i grafici (dritti alla pagina) e la X**, alla stessa distanza
  fra loro (mock A di Luca); il caricamento di una foto o di un `.FIT` è **«Carica screen o file .FIT del tuo allenamento»** (fino al 28/11 «Carica foto, screen o file .FIT») a tutta
  larghezza sotto alle caselle (`.workout-load`; tratteggiato fino al 22/11, poi la tessera di «Avvia o registra un allenamento»), e dallo stesso giorno anche in fondo alla pagina dell'allenamento: un
  frammento solo con il suo foglio (`fragments/last-session :: workoutLoad`, `addDataSheet`), che dice da dove si parte. Dal 13/10 al 24/10 erano condividi, i grafici e i grafici con un
  piccolo «+», con la X sopra all'ultimo, nell'angolo della carta: *«troppo attaccata al bordo destro»*. La X equidistante
  è di Luca dal 13/10 (*«il bottone elimina è troppo staccato dagli altri»*): la guardia è la conferma, non i dieci punti
  di `--destructive-gap`. Colonne da 36 alte almeno 65 (più di un 44 per 44, come la presa della libreria), con la tessera
  da 27 di ogni bottone a icona dal 24/10 (era 22, *«i bottoni sono ancora troppo grossi»* sulle 26; poi *«leggermente
  più grandi»*): la colonna stretta è l'eccezione scritta ai 44 di larghezza, e vale solo qui. La X tiene il ritaglio di
  ogni X. **I comandi a 360 costano al nome**: gli restano 196 punti sulla home («Altro allenamento» nel corpo 15 ne
  chiede 119,7). Chi aggiunge un comando o una disciplina dal nome più lungo rifà il
  conto (`TheLastSessionTakesAFingerTest`).
- **Due pezzi che vanno a capo senza lasciare il punto appeso** (nata il 27/09 per la riga-piega del giorno prima, che dal 13/12 non c'è più): la riga
  sta 1,2em a sinistra della sua colonna, ogni pezzo ha 1,2em di margine, il punto lo scrive `::before` in quel
  margine, e la colonna taglia (`overflow: hidden`). Sulla stessa riga il punto sta fra i due pezzi; a capo resta
  fuori dalla colonna. Dove una riga deve restare alta una riga, invece, i pezzi vanno dove non si vede
  (`.event-row-bits`).
- **L'ingresso è allineato dal 27/09** (taglio 10): accesso e registrazione sotto `.auth`, la configurazione sotto
  `.onboarding`, e **tutto il disegno nuovo lì sotto**: le tessere delle discipline, le pastiglie e le righe hanno le
  classi di `/goals` e del profilo, e una regola senza il contenitore davanti le ridisegnerebbe anche lì
  (`TheEntranceTakesAFingerTest` guarda la riga di `/goals` e l'ambito della sezione). Un bottone a forma di riga
  figlio diretto della tessera deve perdere la faccia metallica **anche alla pressione**: `button[class]:active` pesa
  (0,2,1) e batte `.record-tile > .record-open`, e senza una regola con `:active` la riga diventa una tessera metallica
  sotto il dito. La regola c'era per la riga della prima settimana nell'ultima schermata, ed e' andata con lei il 09/10
  (L7): un bottone-riga nuovo la rimette (`.onboarding .record-tile > button.record-open` e il suo `:active`). E **una classe che sembra giusta può non
  avere nessuna regola**: `<p class="field-label">` non ne ha (l'etichetta della casa è `label`), e «Il tuo colore»
  si leggeva come testo; si cerca la regola prima di usare il nome.
- **Le righe strette dei blocchi** (`[data-plan-create-block-list].is-glance`, 04/12): l'eccezione scritta alla misura
  delle righe e ai 44 punti - una riga da 28 per blocco, perché una scheda si legga in una schermata (Luca: *«vedere tutto in
  una singola schermata di cell»*, poi *«questa stessa visualizzazione per tutte le schede in app»*). È l'editor dei blocchi
  (`plan-blocks :: blocksEditor`), nella creazione e nella scheda salvata: un tocco apre quel blocco e chiude quello aperto. **E
  dal 04/12 gli esercizi della palestra** (*«E scheda palestra a righe strette»*): nella creazione con le stesse regole
  (`[data-plan-create-exercise-list].is-glance`), sulla scheda salvata con una piega per carta (`[data-plan-read-fold]`, lo stato
  aperto in `is-open` sul `<li>`). **Tranne la scheda di palestra salvata in lettura** (21/12, Luca: *«troppo compressa
  verticalmente ingrandisci icone font e dai più aria al tutto»*): lì le righe sono da 64 punti con la miniatura da 40
  (`.plan-gym-draft`), anche in «Modifica» (21/12, un tester: *«dovrebbe rimanere tutto come la visualizzazione»*), e le
  strette restano nella creazione. Non è un elenco da usare altrove, e un elenco nuovo non la prende come modello; **l'eccezione scritta è la proposta di più schede** (06/12, Luca: *«come nella singola con disegni degli esercizi e blocchi espandibili»*), che prende le righe della scheda salvata in sola lettura, con le scatole fatte di testo (`.gym-card-box`) e senza `data-plan-create-exercise-list` (DECISIONI 2026-12-06 (2)). **E le righe
  si trascinano** (04/12), **solo nella creazione** (09/12, Luca: *«Le schede spostabili devono essere solo nella sezione di
  creazione e modifica schede»*: sulla scheda salvata si riordina con «Riordina», e chi include l'editor lì passa
  `rowsStill=true`, che toglie la presa e mette `data-rows-still` sull'elenco; dal 21/12 la scheda di palestra in «Modifica»
  e i blocchi di ogni scheda salvata hanno la presa e le righe da 64, e «Riordina» resta solo senza script, DECISIONI 2026-12-21 (14)): la presa (`data-row-grip`) sta nel sommario, posizionata a sinistra; uno spostamento manda
  `plan-rows-moved` all'elenco, e chi ne conosce i campi li rinumera lì. Un elenco nuovo di righe da scrivere che si
  trascinano entra in `LISTS` del modulo di `app.js`, non in un gesto suo (`TheRowsAreDraggedTest`).
- **Le sedute di un piano** (`.record-tile.plan-session-row`, pagina del piano, 03/10) sono righe senza comandi: la
  sagoma della disciplina, il titolo, la riga piccola con il giorno, e **la spiegazione intera sotto**, che va a capo
  come una nota - e' il contenuto che l'atleta viene a leggere, e in quella pagina nessun foglio la mostra altrove. Si
  spostano e si saltano dal calendario. **Una seduta con una scheda e' la scheda** (03/11, `.has-card`): la riga intera
  e' un collegamento a `/plans/{id}` con il «›», il margine sul collegamento e non sulla tessera - Luca, sulle schede di
  Myono che si leggevano come testo: *«vere e proprie schede con l'editor, eseguibili»*.
- **«Inizia l'attività» è l'ultima casella di ogni seduta da fare** (06/11, Davide), sulla Home e nel calendario: un modulo
  verso `/planned/{id}/inizia`, mai un bottone suo in un'altra carta. Una seduta di un altro giorno passa a oggi e il bottone
  lo chiede prima (`data-confirm-go`); dove si va lo decide `PlannedSessionController.start`, una regola sola.
- La riga di una data segnata (`week-strip :: eventRow`, home e `/programma`) **non ha piu' il velo**
  (un collegamento esteso con `::after` e la X sopra con uno `z-index`): e' una riga come le altre, il
  collegamento e' la riga e la X sua sorella. Un velo e' un impilamento da tenere in ordine, e uno
  sbagliato e' un campo che non prende il dito.

**Quello che si modifica si apre dal basso, e il foglio e' uno solo in tutta l'applicazione.**
`<dialog>` nativo aperto con `showModal()` e le classi del check-up — `checkin-dialog`,
`checkin-form`, `checkin-dialog-head`, `checkin-save-row`, `checkin-submit`, `checkin-save-mark` —
**per classi e non per somiglianza**: una copia si aggiorna solo dove qualcuno si ricorda che esiste.
La trappola del fuoco, l'Escape, lo sfondo inerte e l'animazione dal basso li fa il browser o li
porta la classe; quello che scriveresti tu sarebbe un terzo di quel comportamento con due bug.

- **Testata ferma in cima** (occhiello, titolo, la X che chiude), **corpo che scorre**, **salva fermo
  in fondo a tutta larghezza**. Il comando sta sotto a cio' che modifica, sempre.
- **Il contenuto lo scrive il server.** Il foglio e' markup reso insieme alla pagina, non qualcosa
  che un secondo giro di rete riempie: si apre gia' giusto, e non esiste l'istante in cui e' vuoto.
  Si passa a iniettarlo (`hx-get` in un contenitore solo, come `#story-slot`) quando il foglio
  diventa pesante — una tela, un grafico, una foto — o quando l'elenco e' illimitato. Trenta fogli di
  campi costano 334 byte compressi l'uno: non e' quello il motivo per cambiare strada.
- **Aprire e chiudere e' un gancio generico** (`[data-sheet-open]` con l'id, `[data-sheet-close]`),
  delegato sul documento: agganciare trenta bottoni uno per uno vuol dire riagganciarli a ogni
  scambio HTMX. **In un elenco l'id del foglio porta la riga** (`piano-<id>`): se la pagina ha gia' un foglio con quel nome il
  tocco apre lui e non segue il collegamento, e in «Utenti» ogni riga riapriva quello della prima persona toccata (28/12,
  `EachRowOpensItsOwnSheetTest`).
- **Due moduli in un foglio sono fratelli, mai annidati**, e il salva in fondo manda il suo per
  attributo (`form="..."`), perche' la barra sta sotto al corpo che scorre.
- **Un foglio che il server manda aperto dice come si chiude senza script, e cosa togliere
  dall'indirizzo** - dal 26/09 su `/planned` (le abitudini; dal 09/10 «Nuova seduta», `?nuova`, che stava su «Programma una settimana»; dal 06/10 anche i tre fogli delle caselle di una seduta,
  `?seduta=ID&foglio=quando|allenamento|nota`, la cui X torna a `?seduta=ID`; e sulla home `/dashboard?seduta=ID&foglio=...`,
  la cui X torna alla settimana della home; e dall'08/10 la scelta dopo «Aggiungi attività», `/dashboard?aggiungi`, e `?inserisci`, il foglio «Registra un allenamento» sulla home),
  `/sessions` (`?inserisci`, «Registra un allenamento», era «Inserisci attività manualmente»: il comando e' un collegamento, e dall'08/10 lo e' anche sulla home:
  il frammento lo decide da `manualBack`, che la home ora dice come lo storico) e
  `/plans/{id}` (dal 05/10 `?sostituisci=id`, il foglio «Sostituisci», che con lo script arriva invece in
  `#trend-slot` come il trend; il foglio della scheda con `?modifica` non c'e' piu': la scheda si modifica
  dove si legge); `/sessions/{id}?fine` (dal 14/11 il foglio «Fine allenamento», dove porta «Termina» di una seduta che puo'
  diventare una scheda: anche con lo script, perche' il suo contenuto lo decide il server con la seduta di adesso); i
  fogli di `/weight` (`?pesa`, `?promemoria`), di `/diet` (`?pasto`, `?correggi=id`, `?obiettivi`,
  `?settimana`, `?scheda`) e il foglio del pasto sulla home (`/dashboard?pasto`) dal taglio 6 - dal 27/09 `?pasto` sulla home apre la piega del pasto nel monitor, non un foglio (dal 07/12 la casella è sempre aperta, e `?pasto` ci porta soltanto); e dal 27/09, con il monitor intero sulla home, anche `/dashboard?obiettivi`, `?settimana`, `?correggi=id`; il foglio
  del check-up (`/check-up?compila`: sulla home la X resta il bottone) e i due fogli delle note
  (`/memory?aggiungi`, `/memory?nota=id`) dal taglio 7; i fogli dello storico di gare, infortuni e record
  (`?risultato=id`, `?infortunio=id`, `?aperta=area&riga=n`, `?aggiungi`) dal taglio 8 - le righe e i «+» sono
  collegamenti, e senza script le tre pagine erano in sola lettura; i fogli di `/programma` (`?aggiungi`,
  `?evento`) non ci sono ancora arrivati, e sono in DA-FARE §23; e i fogli dell'account dal taglio 9 (27/09): gli
  otto del profilo (`?nome`, `?corpo`, `?eta`, `?fc`, `?circonferenze`, `?tipo`, `?attivita`, `?lingua`, uno per
  `ProfileSheet`) più `?foto`, `?password`, `?ricomincia`; `/connections?dati` e `?elimina-dati`; `/privacy?elimina`. Senza script la X-bottone non chiude niente
  (`checkin.css` la nasconde), quindi dove un foglio arriva aperto da un parametro la X e' un
  collegamento (`<a class="orb-x" data-sheet-close>`) alla pagina senza quel parametro; e il foglio
  porta `data-sheet-autoopen-drop="parametro"`, che `app.js` toglie dall'indirizzo quando lo apre,
  cosi' ricaricando non si riapre. Un foglio aperto per volta: il server ne sceglie uno (`openSheet`,
  e con un pannello aperto nessuno) e ogni `<dialog>` lo confronta con il proprio id. **E arriva sotto la
  barra in alto**: l'indirizzo porta all'ancora del foglio, e senza lo scarto (`dialog[id]` nel gruppo di
  `section[id]`, 90 punti) l'occhiello, il titolo e la X - l'unico modo di chiuderlo - stavano dietro la barra
  appiccicata, 16 casi su 16 col dito (26/09, `ASheetOpenedByTheServerStartsBelowTheBarTest`). **L'eccezione e'
  «Riorganizza la settimana»**, e dal 07/11 e' l'opposta: **a schermo intero**, con il fondo della pagina dietro e la settimana
  con le sagome dentro al foglio, sopra ai giorni (Luca: *«deve aprirsi tutta e coprire tutto lo schermo»*). Dal 30/10 stava
  sotto la carta della settimana, senza velo (*«Deve vedersi in chiaro la settimana»*); l'indirizzo porta ancora a `#settimana`.
- **Un invio respinto torna com'era scritto, e la frase si vede.** Nel foglio o nel pannello che l'ha
  fatto, con i valori scritti (in flash) e sul passo del campo sbagliato; la frase porta
  `data-arrive-here`, e `app.js` la porta in vista invece di rimettere la pagina al pixel di prima.
  Tornava sul passo 1 con la disciplina rimessa a «Corsa», o 600 punti sopra lo schermo (26/09).
  **Vale anche per quello che si scrive e basta**: la domanda della chat rifiutata al tetto spariva, e la nota
  rifiutata tornava con la casella vuota (taglio 7): la chat la rimette nella casella con lo script
  (`data-question-kept`) e dal flash senza (`chatDraft`), le note con `memoryDraft`. E **il riempitore di una
  pagina non scrive a null un valore che il flash ha già messo** (`putListOnModel`, come `NutritionCardModel`).
  **E un rifiuto non scrive niente**: il foglio della scheda leggeva «5000 kg» come «niente carico» e
  lo scriveva sopra al 62,5 della serie, sotto «Scheda salvata». Dal 26/09 il server rifiuta il salva
  intero e torna con i valori del modulo (`TrainingPlanService.refusalOf`, `TypedSheet`): dal 05/10 il modulo
  e' una carta, e con lo script il rifiuto e' la frase sola, nella carta, con i campi lasciati come sono. **E
  il tracker** (stesso giorno): «1025» nel carico diventava NULL uscendo dalle ripetizioni; la regola
  del numero è una, in `SetFields` (`unreadableWeight`, `unreadableRest`, `anyUnreadable`), e con lo
  script il rifiuto è un 422 senza corpo, che non scambia niente. **E il risultato di una gara e i record**
  (taglio 8, 27/09): «illeggibile vuol dire non l'ha detto» cancellava il valore salvato (una frequenza «300»
  diventava NULL, «5.0» nelle ore faceva di 1:47 0:47:00); la forma sta in `RaceResultForm` e `RecordForm`.
  **E un rifiuto torna nel foglio che l'ha mandato, e in nessun altro**: dove una pagina rende lo stesso
  modulo più volte (dieci gare, trenta record), i valori scritti e la frase sono legati alla loro riga per
  id o per nome, **mai per posizione** - senza la chiave i numeri scritti per una gara si precompilavano in
  tutte, e salvando l'altra si scrivevano lì; per posizione, una riga nuova fra la resa e l'invio li sposta
  sull'esercizio accanto (`RaceResultForm.Refused`, `RecordForm.Refused`).
- **Due campi dello stesso modulo non hanno mai lo stesso nome**, anche quando lo script ne nasconde uno: un
  campo nascosto parte lo stesso, e Spring unisce i valori ripetuti con la virgola. Il «+» dei record aveva il
  carico e la distanza tutti e due `value`, e un nuoto da 1500 m si salvava 0,15 m (taglio 8, in produzione;
  `AFormSendsWhatItsHandlerReadsTest` rende le pagine dello storico e guarda ogni modulo). Le eccezioni sono le
  scelte (radio, caselle), che partono solo spuntate.
- **Un rifiuto di una carta scambiata si legge nella carta**, accanto a quello che si è appena toccato
  (le serie): la risposta HTMX è la carta sola, e una frase in cima alla pagina non arriva - «Chiedi al coach»
  rifiutato, sotto l'esercizio fino al 02/11, non si vedeva affatto. `data-arrive-here` conta al caricamento
  di una pagina intera con lo script, e nel tracker dopo uno scambio che mette un tracker nuovo («già
  chiuso» restava 616 punti sopra lo schermo); senza script porta in vista l'ancora del redirect, che punta
  alla frase (`WorkoutSessionController`, 26/09).
- **E un rifiuto di un foglio, con lo script, non scambia il foglio** (taglio 6, i fogli del cibo): la
  risposta è la frase sola, ritargata nel posto della frase dentro al foglio (`HX-Retarget: #pasto-error`,
  `HX-Reswap: innerHTML`), così il testo scritto e la foto scelta restano dove sono; `app.js` rimette il
  salva a riposo e porta la frase in vista. Scambiare il foglio intero con uno reso dal server butta la foto
  (un file non torna indietro) e chiude il modale. Senza script il redirect torna alla pagina di partenza
  (anche la home) con il foglio aperto e le parole scritte (`NutritionController.Answer`).
- **Una piega che apre righe della stessa lista non ha il binario** («e altri N» dei pasti, 26/09): il
  binario delle pieghe sposta il contenuto di 16 punti, e le righe dentro escono dalla colonna di quelle
  sopra (35 contro 51 a 360). Una misura per elenco (`TheFoodPageTakesAFingerTest`).
- **Un carico si scrive con la virgola**: il campo è di testo, con `inputmode="decimal"` e la forma del
  server come `pattern` (`SetFields.WEIGHT_PATTERN`). In un `type="number"` Chromium in italiano perde la
  virgola scritta con la tastiera, e «62,5» è 625, valido (26/09). **E il valore si scrive come si
  legge**: nella scatola del tracker «62,5» e non «62.5», sotto il «62,5» del piano (lo stesso numero
  scritto in due modi uno sopra l'altro); il server legge l'una e l'altra, quindi salvare senza toccare
  non cambia niente (`TheLoadInTheBoxSavesAsItWasTest`). La virgola nella scatola l'ha scelta Claude nel
  ridisegno, e Luca l'ha confermata il 26/09 (*«virgola ok»*). Dal 05/10 la scrive anche la scheda, nelle sue
  scatole (`PlanSetView.weightForInput`), e la creazione guidata (`ScannedSet.weightForInput`); gli altri campi
  decimali non ci sono ancora arrivati (DA-FARE §23). **Il recupero come il carico**: di testo,
  con `SetFields.REST_PATTERN`, secondi interi (in un numerico «1,5» era 15, e «60.0» passava il browser e
  non il server). **E il tempo effettivo** (taglio 5): tre caselle di testo con la forma di
  `EffectiveTimeForm` (`time-box :: formBox`); in un numerico «5.0» passava il browser, e il server, che
  leggeva interi, rispondeva con la pagina non trovata. **E il peso del corpo e i km** (taglio 6): la pesata
  e il peso target con `BodyWeightField`, i km degli obiettivi con `DisciplineChoice.KM_PATTERN`. Il server
  guarda **la forma prima del numero**, perché il convertitore dei decimali registrato per ogni modulo legge
  anche «٦٢», «6.25e1» e «+62», che il campo ferma. E **un campo dentro una piega chiusa non porta
  `pattern`** (i km, dentro «Cosa alleni?»): il browser lo rifiuterebbe senza poterlo mostrare
  (`src/main/resources/templates/CLAUDE.md`); lo rifiuta il server, che riapre la piega con il testo scritto. **E
  nemmeno `min`, `max`, `step` o `type="number"`, e vale per tutto quello che si chiude o si nasconde** (taglio 10,
  27/09): il peso target dentro l'area chiusa della configurazione, e sedute, anni e km in una riga che il foglio di
  stile nasconde - un campo numerico ha sempre uno step, e «2,5» anni in una riga nascosta fermavano «Avanti» senza
  una parola. Di testo con `inputmode`, solo `maxlength`; il server rifiuta con la frase, e solo le righe che
  salva (una disciplina non spuntata non rifiuta niente). **E la configurazione guidata** prende la virgola dal
  taglio 10 (D6): peso, altezza e circonferenze con la lettura del profilo (`ProfileController.readFields`), peso
  target e km con la forma di `/goals`.

**Un foglio a passi e' un foglio solo, completo nel markup.** Oggi e' «Nuova seduta» (`training/planned.html`, due
`fieldset.event-step`, `data-event-steps-all`); «Fissa una gara o un evento» (`fragments/athlete-events :: eventSheet`)
lo e' stato dal 25/09 al 03/10, con i passi del programma e un secondo indirizzo, e dal 03/10 e' un passo solo verso
`/events` - le domande del programma stanno in «Nuovo piano» (`training/plan-new.html`), una pagina e non un foglio,
perche' cambiano con gli scopi scelti.

- **Senza script funziona**: i passi si vedono tutti, una piega con dentro campi limitati nasce
  aperta, e il foglio che il server manda aperto (`open`, con `data-sheet-autoopen`) e' un pannello
  nel flusso sotto al comando (`checkin.css`, `scripting: none`). Con lo script lo stesso foglio non
  si disegna finche' `app.js` non lo riapre modale: niente sfarfallio.
- **Lo script mostra un passo e sceglie i comandi**; la validazione e' sul clic, un passo alla
  volta, con `myonoShowInvalid` (la frase sotto al campo, mai `reportValidity`), e `formNoValidate`
  sui bottoni che inviano lo mette lui: nel markup toglierebbe la validazione proprio a chi non ha lo
  script.
- **Il server decide i passi**: quanti ce ne sono (`data-event-steps-all`) e su quale si riapre dopo un
  rifiuto (`data-event-step-open`). Nessun elenco di valori scritto nello script: nemmeno i giorni della
  settimana, il cui nome intero viaggia sulla casella (`data-day-name`, da `WeekdayChoice`).
- **Due testi sono l'eccezione a «il contenuto lo scrive il server»**: l'occhiello («Passo 1 di 2») e il
  titolo del passo. Li compone lo script dal passo, con le frasi e i segnaposto che il server lascia sul
  markup (`%N%`, `%OF%`; non `__N__`: fra due trattini bassi Thymeleaf vede una sua espressione e la
  valuta). `OneSheetMarksADateTest` tiene legate le due meta'.
- **In fondo, due comandi per riga**: «Indietro» stretto quanto la sua parola, l'altro prende il
  resto (`.event-sheet-foot`). E' l'eccezione al salva a tutta larghezza: una parola lunga a
  360 punti non sta in mezza riga.
- **«Riorganizza la settimana» è a due passi dal 06/12** (`training/planned.html`, `div.replan-step`), e qui **il passo lo
  decide il server**: con la proposta è il 2, perché la proposta arriva da una lettura del server («Vedi proposta», «Nuova
  proposta»). Il passo 1 resta nel markup con `is-away`, nascosto solo sotto `@media (scripting: enabled)`: la freccia lo
  riporta senza una richiesta (`data-replan-back`, `app.js`), e senza script si vedono tutti e due.
- **«Nuovo piano» è a passi dal 30/11, e dal 12/12 una domanda per passo** (`training/plan-new.html`, `static/js/plan-new.js`;
  Luca: *«OGNI STEP DEVE AVERE UN SOLO BLOCCO»*): ventiquattro `fieldset.plan-step` (dal 16/12, con i km della settimana più carica in un passo loro) numerati in un modulo solo, e ci sono solo quelli
  che le scelte chiedono (`stepsOf`: niente passo dentro una parte `[hidden]`). **Un passo con una scelta sola va avanti al
  tocco** (`data-plan-step-auto`, anche toccando la scelta già accesa); **ogni passo è una voce della storia del browser**:
  la freccia, «Indietro», il gesto del telefono (che tocca `a.back-link`, `indietro.js`) e quello del browser tornano al
  passo prima, mai all'inizio, e dal passo 1 si esce; **le risposte stanno in sessionStorage** e tornano su una pagina
  ricaricata o tornata indietro, mai quando il server ha già rimesso il modulo (un rifiuto, il ritorno dalla proposta, che
  apre l'ultimo passo, con la freccia e con «No, cambio qualcosa»). **Dal 16/12 la proposta torna lì anche con la pila**: i suoi due collegamenti portano `data-back-exact` (sotto, `static/CLAUDE.md`), o la pila tornava a `/piani/nuovo` nudo, sul passo 1. **E «Visiona proposta del piano» accende l'attesa delle schede** (`proposal-wait :: screen` con `planWait`, `is-on` da `plan-new.js`): l'invio è una pagina intera, e senza l'attesa lo schermo restava fermo per tutto il calcolo. La corsa è un passo suo, aperto, non una piega. **Una tessera spuntata dice «Quante volte a settimana?» al posto del nome**, e il selettore delle volte entra con un battito (12/12): il nome resta, nascosto alla vista, per il lettore di schermo. Un passo
  nuovo prende un numero, e se un rifiuto lo riapre entra nella tabella (`TheNewPlanStepsTest` legge i numeri dalla pagina).
  Un modulo solo, e **il passo lontano lo nasconde una classe** (`is-away`, con `inert`), **mai `[hidden]`**: le parti nascoste da
  una scelta spengono i loro campi, e un passo che si spegnesse uguale non manderebbe le sue risposte. Il riepilogo
  dell'ultimo passo è la terza eccezione a «il contenuto lo scrive il server»: lo compone lo script dalle parole delle scelte
  che la pagina ha già, con le frasi lasciate dal server (`data-weeks`, `data-until`, `data-gym-*`). Il passo su cui torna un
  rifiuto lo dice il server (`data-plan-step-open`, da `PlanBookController.stepOf`, una tabella: una chiave nuova di rifiuto ci
  entra, `TheNewPlanStepsTest`). E il primo bottone d'invio è «Visiona proposta del piano», prima di «Indietro» e «Avanti»
  nel markup: l'ordine a schermo lo fa il foglio di stile (`order`).
  **La frase di una scelta che manca sta fuori dal gruppo** (Luca, 30/11, sulle catture del telefono: *«deve comparire sotto ai
  nomi»*, *«deve stare in alto»*): sopra un elenco lungo, sotto la domanda (gli scopi, le tessere: `data-invalid-above`), sotto
  una fila sola (i giorni: `data-invalid-below`). Senza il segno `app.js` la scrive dopo la casella, che è nascosta dentro alla
  riga: fra due righe degli scopi, sopra la foto della prima tessera, in colonna in una cella dei giorni. Un gruppo nuovo con
  `data-plan-need` porta uno dei due (`ThePlansPagesRenderTest`).
- **La proposta di un piano dice ogni giorno** (12/12, Luca: *«Elenco sotto e Toccando icone appare fumetto [...] Leggenda
  sopra»*; `training/plan-proposal.html`): la legenda sopra il mese la calcola `PlanProposals.Proposal.legend` dalle caselle
  dei giorni del piano, quindi una sagoma o un segno nuovo nel mese ci entra da sé; il fumetto di un giorno è una carta scritta
  dal server, nascosta, una per giorno con le sue sedute (`rowsOn`), e `static/js/plan-proposal.js` la mostra e la nasconde,
  una a schermo; sotto, le settimane con le classi di «Le prossime settimane» (`coming-*`). **Nelle caselle
  del mese uno sport scritto a mano è la sua iniziale** (`MonthCell.glyphOf`), bianca come le altre sagome
  (`TheProposalSaysWhatEachDayIsTest`). **Dal 16/12 le schede del piano sono nella proposta** (Luca: *«Le schede devono essere
  mostrate così! Anche quelle di altri sport come la corsa e Hyrox»*): le righe della scheda salvata, `plan-create :: gymCardRows`
  per la palestra e `plan-blocks :: blockSummary` per i blocchi, mai un disegno loro. **Dal 23/12 sono la prima cosa della pagina**
  (*«Troppo carica e disordinata [...] le cose principali sono le schede»*): una riga ognuna, la prima aperta; una cosa nuova nella
  proposta va sotto le schede, chiusa o in una riga, mai una spiegazione. **Dal 12/12 sera mesi e settimane sono un carosello ciascuno** (Luca: *«un solo blocco
  per ognuno, scorribile come carosello»*): `.plan-carousel` con `data-carousel`, una pagina per mese o settimana, il nome fra le
  frecce e i pallini; le parole della testata le porta ogni pagina (`data-title`, `data-count`), lo script le copia. Ogni seduta di
  una settimana è una riga che si apre (`.plan-week-fold`; fino al 23/12 una tessera con tutte le sue parole).
- **Una pagina che nasconde parti secondo una scelta** («Nuovo piano», `[data-plan-for]`) **spegne** i campi
  delle parti che nasconde (`disabled`): un campo spento non ferma l'invio e non parte. Cosi' le date possono
  essere il calendario del telefono (`type="date"`, chiesto da Luca il 03/10), che scritto a meta' in una parte
  nascosta fermerebbe l'invio senza una parola. I numeri restano di testo con `inputmode` e un limite di
  `TextLimits`, e il server rifiuta con la frase.

**Il salva dice che sta salvando, e poi la spunta.** `Salvataggio…` al posto della parola e
`.checkin-save-mark` che si scopre: `is-saving` sul bottone, in **cattura** e **senza fermare
l'invio** — un bottone disabilitato prima che il modulo parta e' il modo classico di non spedire
niente. Dove i bottoni sono due si guarda `event.submitter`: far dire "Salvataggio…" a quello che non
e' stato premuto e' peggio che non dire niente. (`ARecordOpensInASheetTest`,
`ThePlanIsReadUntilYouEditItTest`.)

**Una scheda a blocchi salvata è una bozza fino a «Salva modifiche»** (04/12, Luca: *«un bottone "salva modifiche" che appare
solo quando si modifica qualcosa, salvando deve chiedere se crearne una nuova con le modifiche o applicare le modifiche a
quella»*). Niente parte da solo: i comandi di un blocco (serie, blocchi, Duplica, Elimina) li fa lo script, la barra
`save-bar :: floating` compare al primo cambio, e il suo bottone apre il foglio della scelta, i cui due bottoni mandano il
modulo con `saveAs` (`this`, `new`). **In quel modulo nessun bottone porta `name="command"`**: lo script lo fermerebbe e
aprirebbe la scelta, cioè un «+ serie» che chiede dove salvare (lo era la X di una serie il 04/12; `theBlocksAreOneForm`).
Un comando nuovo di un blocco è di `type="button"`, nello script, come nella creazione. **Dal 04/12 anche la palestra**: la sua
scheda salvata è l'editor della creazione (`plan-create :: exerciseEditor`, con gli id delle voci e delle serie da
`TrainingPlanView.gymDraft()`), salvato intero su `POST /plans/{id}/gym`. **Quello che l'editor usa sta nell'editor**: gli stampi
`<template>` di una carta e di una serie erano nel passo della creazione, e sulla scheda salvata «+ Aggiungi serie» non trovava
niente da clonare, senza un errore (`PlanAddExerciseTest.theSavedPlanAddsLikeTheWizard`). E il foglio della scelta si chiude se la
validazione ferma l'invio, o resta sopra alla frase.

**I segni sono tre e non hanno niente dietro: `+`, `×`, la penna.** Puliti, nel colore dell'accento,
**mai un bollo pieno** — accanto a una parola un cerchio pieno pesa piu' della parola. Il «+» pieno di «Le tue schede» in «Scegli la scheda» (06/12) non c'e' piu' dal 27/12: al suo posto il bottone «Crea una nuova scheda» (mock B). Venti pixel e
non quindici: sotto, sono segni che si indovinano. Le sagome delle discipline prendono l'accento
ovunque, **tranne nel calendario mensile, dove sono bianche** (e gialle quelle di un test, che è la sua seduta: 11/12, `is-test`; **e una data segnata è la sagoma della sua disciplina con il
suo segno**, la T, la bandiera o la stella, uno per casella in alto a destra, mai una stella da sola - Luca, 11/12, *«mai»*: `MonthCell.glyphs`, `sign`) (06/11, Luca: «icone nel calendario tutte bianche»;
fino ad allora una tinta per disciplina): la regola ha due classi, `.sport-ink.agenda-month-sport`, perche' con una
sola vince l'accento scritto dopo (`TheDisciplineWearsItsColourTest`, sulla cascata).

**Il «?» della testata ha due forme, e una sola si usa d'ora in poi.** Gli import (taglio 5) mettono il titolo
dentro al `summary` con il «?» accanto; dal taglio 7 il check-up, il coach e le note lo mettono nell'angolo in
alto a destra (`.page-top-explain`, con `.page-top-sign`/`.page-top-signs` per il `+` e `has-two-signs` quando
sono due, **sempre insieme a `has-sign`**: è lei che fa della testata il riferimento dei segni, e senza i segni si mettono rispetto alla pagina, 24 punti oltre il bordo - il cestino della voce delle analisi, 26/10, `TheSignsSitInTheirHeaderTest`), fuori dal titolo, che resta un `<h1>` e non un bottone. **I segni di una cosa che la pagina mostra - la X e la penna di un
piano - stanno invece dopo il suo nome** (05/11, `.page-title-row` con `.page-title-signs`, la X nel colore di dettaglio).
**Una pagina nuova usa l'angolo**: il titolo
dentro a un `summary` e' un titolo che si apre, e la spiegazione spingeva giu' la pagina. Gli import passano
all'angolo quando la loro testata si ritocca (verifica delle regole del taglio 7, B6, 27/09; il `+` e il «?»
misurati in `CoachAndChatTakeAFingerTest`).

**Ogni comando che usa il modello ha le tre stelline, e brillano** (12/12, Luca: *«ogni comando che consuma AI deve avere
stelline»*, *«Stelline devono essere sempre 3»*, *«Stelline animate ovunque come in home»*): l'icona `ai` (tre stelline, `ico-ai`,
che brillano da sé) davanti alla parola in un `.ai-mark`, o nell'angolo di un comando a sola icona (`.ai-mark-corner`: la freccia
della chat, del check-up e del pasto). Una strada nuova che chiama il modello entra in `EveryModelCommandHasItsStarsTest.ROADS`, e
il suo comando prende le stelline.

**Le pastiglie di scelta sono una griglia a colonne uguali** (12/12, Luca: *«pastiglie brutte e disordinate senza allineamento»*,
*«Pill A per tutto»*): `.programme-kinds` e `.plan-filter` mettono le pastiglie in colonne da almeno 128 punti, alte 48, con la
parola com'è scritta e il raggio dei bottoni; la scelta ha il bordo nell'accento e un fondo leggero. Restano loro la lista in
colonna di un foglio del profilo, le cinque tessere delle date e le righe dei giorni e delle settimane. Un gruppo nuovo di scelte
usa uno di quei due contenitori, non una fila sua. **L'eccezione scritta sono le schede della cartolina** (26/12, il mock approvato):
righe da 40 con tre o quattro scelte (`.story-panel`), perché l'anteprima resti in vista sopra di loro (DECISIONI 2026-12-26 (12)).

**Una nota grigia ha una regola sola** (11/12, Luca: *«tutti i messaggi grigi di spiegazione in app sono spaziati male e messi
a caso, dai una regola gradevole»*): un paragrafo `p.muted` direttamente sotto una carta, una sezione, un modulo o un foglio è
13 punti con interlinea 1,5, in `--mut`, e sta a 8 punti da quello che spiega (`:where(* + p.muted)`), mai attaccato; sotto una
tessera incorniciata 16, con la sua classe (`.last-session-garmin`). Una cifra grigia dentro a un componente («di 2600 kcal») non
è una nota e tiene la sua misura. Una nota nuova si scrive `p.muted` e ha finito (`TheGreyNotesHaveOneRuleTest`). **Ma non sotto il titolo di una pagina, e non per dire che una
lista è vuota** (19/12, Luca: *«Il testo grigio sciolto è presente un po' ovunque in app, no!»*): nella testata va solo un dato
della pagina, `p.page-top-meta` (una data, un'email, un conteggio), e la spiegazione va nel «?» (`NoLooseGreyUnderAPageTitleTest`);
una lista o un grafico senza niente sono `p.empty-note`, una casella con il testo chiaro (DECISIONI 2026-12-19 (7)).

**Un numero per l'atleta dice cosa misura, con le sue parole** (26/12, sulla proposta del test: *«che cazzo vuol dire è venuto più
lento? Un test serve a capire il livello [...] "il test vale" che cazzo vuol dire?»*): mai il gergo dei conti («il test vale», «chilometro
secco», «passo di riferimento»), mai un confronto senza dire con cosa. Si scrive cosa il numero vuol dire per lui («oggi corri 1 km al
massimo in circa 4:35») e da dove viene quello che si confronta («il piano ha calcolato i ritmi su 1 km in 4:13»).

**Una spiegazione sta solo dove serve davvero** (Davide, 10/12, sulla frase sotto la scala dei muscoli: *«smettila di fare over
explaining ovunque, non trattiamo l'utente come un idiota per favore, le spiegazioni solo dove davvero servono»*): una carta dice
il dato, non come leggerlo. Niente frase sotto un grafico o una scala che ripete quello che il disegno mostra, niente «qui
puoi…» accanto a un comando che si capisce. **E mai una frase che spiega da dove viene un numero o su cosa è contato** (Luca, 28/12, su «Su 3 ore con
il battito registrato, palestra esclusa»: *«Basta con queste spiegazioni, non metterle mai»*): se il numero ha bisogno di una scusa si cambia il
numero, o non lo si mostra (`TheYearRecapRendersTest.noNumberExplainsItself`). Il perché e le regole stanno nei documenti; all'atleta serve, al più, il «?».

**Ogni piega si apre toccandola tutta, non solo la V** (Luca, 10/12: *«in qualsiasi pastiglia espandibile e richiudibile deve
bastare toccarla per aprirla [...] in tutte»*): lo fa `static/js/pieghe.js` per ogni `<details>`, margine compreso. Una piega
nuova la cui V sta in un contenitore (una carta attorno, una barra con un bottone) mette `data-fold-face` sul contenitore, con
il selettore del comando, e `data-fold-body` se il comando non è un `<summary>`; un comando dentro alla faccia resta suo
(`TheWholeCardOpensTest`, DECISIONI 2026-12-10 (3)).

**Ogni «?» apre un fumetto, e uno solo** (Luca, 30/09: *«tutti i ? devono seguire nuova regola [...] un solo fumetto a schermo
alla volta»*). Una «?» si scrive come sempre, `<details class="explain">` con la spiegazione in `.explain-body` (o `<p>` nella
testata): e' app.js («Le «?» sono fumetti») a non aprire la piega e a mettere il testo in un fumetto figlio di `<body>`, largo
quanto la carta che porta la «?» (fuori da una carta, la riga che la porta; mai meno di 260 punti: con la «?» come
riferimento era una striscia di 22, 26/10). Quindi: **niente spiegazione fatta di HTML** (passa come testo), niente regole che allarghino o
spostino qualcosa quando una `.explain` e' `[open]` (con lo script non lo e' mai), e **niente fumetto dentro alla carta**: provato,
le carte lo tagliavano e le tessere accanto gli passavano sopra. Senza script resta la piega nel flusso. **E il fumetto dice a cosa serve il riquadro, in una frase, non come funziona** (04/11,
Luca: *«non dobbiamo spiegare all'utente le logiche ma solo a cosa gli serve l'app»*): le soglie, le formule e le eccezioni
stanno nei documenti, non nel «?». Quelli della home sono riscritti; gli altri sono in DA-FARE §72. **Dentro a un
foglio aperto il fumetto va nel foglio** (03/10): un `<dialog>` modale sta nello strato in cima, e un figlio di `<body>` gli
finiva sotto, invisibile - i «?» di «Vuoi collegarlo?».

**La barra in basso non si muove mai.** Quando si apre la tastiera la tastiera la COPRE e la barra
resta attaccata al fondo — su iOS vuol dire scendere dello stesso scarto di cui il browser l'ha
alzata, col segno meno, perche' gli elementi fissi li sposta da solo. E **nessun `transform` sulla
barra**: e' CSS corretto e la consegna al compositore, che i browser mobili riposizionano un fotogramma
tardi durante lo scorrimento — la barra si vede arrancare. La decorazione che ha bisogno di un
transform va su `.bottom-bar::before`, che non e' fissa. (`BottomBarTest`, `BottomBarAndSavedTest`.)
E il filo con la campana sotto la pagina accesa (01/10) si muove cambiando l'attributo `d` del suo tracciato SVG, mai con un
transform. **Dal 04/11 le due barre sono di vetro nero** (`--glass-face`, `--glass-edge`, `--glass-shadow` in `:root`), e il
filo colorato corre solo sul bordo basso, con il suo bagliore e senza alone sulle icone: una superficie nuova in basso prende
quei gettoni, non un nero suo, e non sfoca. **Dal 02/12 la barra in basso ha la sua faccia** (`--bar-glass-*` sul suo
`::before`: lo stesso nero, un riflesso in alto, il bordo più acceso) **ed è vetro liquido**: una lente che piega quello che
scorre sotto dove il browser la disegna, la sfocatura altrove - l'eccezione scritta alla regola del 29/09, solo sulla barra
stessa (`NothingBlursWhatIsBehindItTest`, DECISIONI 2026-12-02 (6)); la barra delle azioni no. In Vetro il vetro è dietro a ognuna
delle due capsule, con le loro misure: chi le cambia cambia anche `.bar-glass` (DECISIONI 2026-12-28 (9)). **Scorrendo in giu' la barra si stringe** (`is-small`, 02/11), **e il dito che la tocca la riapre intera** (05/11): cambiano larghezza, altezza e margini, il fondo resta
fermo, e la campana segue dal suo `ResizeObserver` (`TheBarShrinksWhenScrollingTest`).
**E la seconda barra, delle azioni (02/11), segue le stesse regole**: fissa, centrata con i margini automatici e non con un
transform. Un box scuro senza bordo (il fondo e il raggio della barra in basso), e sopra le tre tessere con il filo della barra in
basso (il suo gradiente, steso sulle tre). **Dal 14/12 sopra ogni tessera un box quadrato dice a cosa serve** (Luca: *«sopra
alle icone c'è un box della stessa dimensione che spiega a cosa servono quei comandi»*): una griglia di tre colonne da 88, box e
tessera nella stessa colonna, sedici punti fra le colonne; il box ha il filo delle tessere, `aria-hidden` e niente dito. Le
tessere restano figlie dirette della barra (il gesto le cerca così), e una tessera nuova porta il suo box. **E si
apre anche tenendo premuto il «+»** (02/11): la pagina non scorre (`touch-action: none` sul «+»), il dito sceglie una tessera
(`elementFromPoint`, ingrandita a 1,25 dal 14/12 - era 1,5 - con un tic; le tre dritte, in fila, su un box scuro senza bordo) e rilasciando la tocca; il microfono si tiene premuto per parlare,
e ascolta solo dopo mezzo secondo di dito fermo (`MICROFONO_MS`: passandoci sopra partiva; un secondo fino al 06/11); finché il dito è giù la barra non si chiude da
sola, o una dettatura annullata la chiudeva sotto al dito. Il click che la
`<label>` riceve dopo il gesto si mangia una volta, e l'ascolto si disarma da solo (`TheHoldOnThePlusTest`). **Dal 04/11 il gesto è
di tutta la barra in basso**: il dito parte da qualunque icona e la barra lo cattura; l'icona sotto il dito si ingrandisce (il segno a
1,5) e alzato la si tocca, fuori dalla barra niente; passando sul «+» si aprono le tre, uscendo dal «+» di lato si richiudono, salendo
si scelgono. Un'icona nuova nella barra è una `.bar-icon` figlia della barra, e il gesto la prende da sé. **E la campana segue il dito**
(04/11): il gesto la muove con `myonoOnda.dito` e la rilascia con `myonoOnda.lascia`, e sull'icona scelta si allarga
(`ALLARGATA`, 1,5); l'icona scelta sale sopra il dito (`--icona-alzata`) e la campana la segue fuori dalla barra; sul «+», e
salendo verso le tessere, sta centrata sotto il «+» (`myonoOnda.sotto`, 05/11: *«la barra deve sempre centrarsi bene su icona +»*),
e il centro si rimisura a ogni fotogramma, perché la barra ridotta si allarga sotto il dito. **E con le tessere aperte resta sotto il «+»** anche a dito alzato e aperte con un tocco (06/11, Davide): il
bersaglio di riposo è il «+» finché la casella è spuntata, e il modulo della barra cambia la casella solo con `metti`, che lo
dice alla campana (`myonoOnda.barra`) - una casella cambiata dallo script non manda `change`. **E fuori dalla barra fa l'elastico**
(04/11): partito da un'icona e con le tessere chiuse, il gesto chiama `myonoOnda.tira` e la cima ruota verso il dito con la base
ferma (`tracciato(cx, h, k, a)`, `ELASTICO_MAX`, una molla); tornando sulla barra e alzando il dito torna dritta. **Un'icona sale
solo col dito tenuto** (`TOCCO_MS`, 04/11) o spostato su un'altra icona; **e da alzata la campana torna giù a gelatina**
(`gelatina`, `GELATINA_MS`). Si apre con una casella
come il cassetto, e la casella e' fissa: una `<label>` da' il fuoco alla sua casella, e una casella assoluta in fondo al
documento faceva scorrere la pagina fino in fondo (`TheActionsBarTest`).

**Un elenco si sfoglia, e dieci righe sono una pagina.** Gare, record, infortuni e allenamenti
usano lo stesso numero (`HistoryAndRecordsService.A_PAGE`) e lo stesso pager
(`fragments/pager :: pager`), perche' un pager che conta dieci di qua e trenta di la' e' un pager da
imparare due volte. **Un'eccezione sola**: «Utenti» degli admin ha venti righe (`AdminUsers.A_PAGE`, Luca 28/11; dal 22/11 al 28/11 cinquanta,
quando la riga era una riga sola), con lo stesso pager e una ricerca. **E «Le prossime settimane» si sfoglia a settimane**, cinque per
pagina (`PlannedSessionController.WEEKS_A_PAGE`, dal 11/12): una settimana non si spezza fra due pagine. Tre cose, e ognuna e' costata:

- **Un tetto senza pager e' peggio della paginazione.** Gli infortuni si leggevano `PageRequest.of(0,
  50)` e basta: il cinquantunesimo non esisteva per nessuno, e niente lo diceva. Un tetto che
  protegge la pagina va sempre con il comando che lo supera.
- **Chi dice che un elenco e' limitato lo deve MISURARE.** La regola sopra dice di iniettare i fogli
  quando l'elenco e' illimitato, e i record sono rimasti in linea perche' avevo dichiarato che erano
  "decine": tre query senza `LIMIT` - i massimali per nome di esercizio, i record scritti a mano, i
  nascosti - e i nomi degli esercizi sono testo libero. Un tetto dichiarato a parole e' un tetto che
  non c'e'.
- **Il numero di pagina e' dello schermo, non del modello.** Quello che finisce nel prompt ha i suoi
  metodi e le sue finestre - `forThePrompt` decide da se' quanti giorni guardare, `openInjuries`
  legge tutti gli infortuni aperti e `OpenInjuries` li scrive per ogni coach - e non sa che esista
  una pagina. Un coach che ignora il decimo
  infortunio "perche' sta sulla seconda pagina" sbaglia per una ragione che nel suo mondo non
  esiste. `TheHistoriesArePagedTest` tiene tutte e tre.

**E una query della home non risponde alla domanda di uno storico.** `forTheDashboard` legge una
finestra di sessanta giorni indietro perche' dice *cosa arriva*; usata per *cosa hai fatto* nascondeva
ogni gara piu' vecchia di due mesi, e non lo diceva. Due domande diverse sono due query diverse,
anche quando la prima sembra bastare.

**Una schermata vuota dice cosa fare, e lo rende raggiungibile.** Non si ferma sull'assenza: o
nomina l'azione, o dice come lo spazio si riempie. E se l'azione non e' su quello schermo, e' un
collegamento — nominarla e basta lascia in piedi il vicolo cieco. Le due peggiori erano le due che
incontra per prime chi si e' appena registrato: `plan.empty=Nessuna scheda.`, una frase che finisce e
non porta da nessuna parte, e una dashboard vuota che nominava UNA delle tre vie d'ingresso (i file
.FIT, cioe' quella che richiede un orologio) senza portarla a portata di dito. Quelle scritte bene —
`history.empty`, `memory.empty`, `trend.empty` — le vede solo chi si allena qui da mesi.
`AnEmptyStateSaysWhatToDoTest` legge tutte e due i pacchetti e tiene il pavimento; l'elenco degli
imperativi che conosce si allunga di una riga quando ne serve uno nuovo, ed e' il prezzo di un
controllo che non ha opinioni.

**Un selettore di più file non lascia sceglierne più di quelli che il server prende** (25/11, Luca: *«ogni selettore di foto
non deve permettere di selezionare più delle foto possibili»*). Ogni `<input type="file" multiple>` porta `data-files-most`,
dalla costante con cui il server rifiuta (`th:with="filesMost=${T(app.myono.controller.PhotoIntake).PAPER.photos()}"` sul
campo, mai un numero a mano e mai `T(...)` dentro `th:attr`), e `data-files-most-said` con la frase (`%N%`, `%CHOSEN%`); app.js
(«Al più N file») svuota la scelta oltre il numero e mette la frase nel posto dei rifiuti del modulo. È la metà che evita il
viaggio: il server rifiuta comunque, senza aprire niente (`src/main/java/CLAUDE.md`). `EveryFileChooserHasItsMostTest` rifiuta
un selettore senza.

**Un campo di testo ha un limite, uno solo, in `TextLimits`.** La pagina lo legge con
`th:maxlength="${T(app.myono.dto.TextLimits).X}"` e il server applica la stessa costante: *«tutti i
controlli devono essere speculari sia be che fe»*. Un numero scritto a mano nel template è un numero
che il server non conosce, e dove il server non ne aveva nessuno la colonna `VARCHAR` diventava un
500. Il server taglia il testo libero e rifiuta un numero troppo lungo, che tagliato sarebbe un altro
numero; **la scheda rifiuta anche il testo troppo lungo**, perche' li' il salvataggio di una carta riscrive
tutta la carta e un rifiuto torna com'era scritto (26/09, `TrainingPlanService.refusalOf`).
`EveryTextFieldIsBoundOnBothSidesTest` rifiuta il campo senza limite e la costante che un lato non usa.

**One state cannot answer two questions.** In the drawer the accent means exactly one thing — a
top-level entry — and the current page took the accent whatever its level, so a sub-entry lit up read
as a top-level one: the tree said one thing and the colour another. Reported as *"Attività
programmate è sotto Allenamenti, perché è rossa? Non è coerente"*. Where you are is said by the
background and the lit dot on the branch; what level you are at is said by the text colour, and by
nothing else. Before borrowing an existing visual signal for a second meaning,
check what it already means everywhere else it appears.

**A key that counts needs `choice`, not `{0}`.** "Restano 1 sedute" reached production; so nearly did
"fra 1 giorni" on the home and "Corsa 1 sedute" in a coach summary. Any message whose argument is a
count reaches 1 on somebody's screen, and the agreement belongs in the bundle
(`{0,choice,1#1 seduta|1<{0} sedute}`) because English splits elsewhere. `WeekVerdictWordingTest`
renders them for real — a malformed choice format throws at render time and looks fine in a diff.
When the sentence it guards is deleted, **move the test to another counted key** rather than deleting
it with the keys.

**Un allenamento salvato si chiama come il suo sport, e il nome e' una frase intera.** «Scheda» e' solo la palestra; il
CrossFit ha il WOD, Hyrox e OCR il circuito, il resto l'attivita' (Luca, 12/10: le ripetute dicevano «Esegui scheda»
come un foglio di palestra). Il nome lo da' `SportType.planNoun()`, e una pagina che nomina un allenamento di uno sport
qualsiasi usa `#{${'plan.noun.<frase>.' + sport.planNoun()}}`, non «scheda» e non un `{0}` con il nome dentro: il genere
cambia l'articolo e i pronomi («Nuovo WOD», «Lo scrivo io»). Dove lo sport non c'e' ancora si dice «allenamento».
**L'eccezione scritta e' «Scegli la scheda»** (`/allenamento`, 23/10): li' ogni allenamento salvato e' una scheda, di ogni
sport («Nuova scheda di corsa») - Luca: *«il dominio comunque deve essere il concetto di scheda»*. Vale per quella pagina
sola: alla domanda se estenderla a tutta l'app, il 24/10, *«Solo in questa pagina»* (`docs/DECISIONI.md` 2026-10-23 (15)).
