package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La riga di una serie, durante l'allenamento: quanto c'è da fare, quanto è stato fatto, e dov'è la
 * spunta.
 *
 * <p>Tre richieste, e tutte e tre si perdono in un riordino innocente del markup: <i>"la spunta
 * spostala a destra"</i>, <i>"crea dei box più evidenti per carichi, rep e rest"</i> e <i>"è
 * importante sapere quante ripetizioni sono da fare e quante ne ho fatte realmente"</i>.
 *
 * <p>La seconda è la meno ovvia. I tre campi avevano il nome solo nel segnaposto, che sparisce
 * appena il campo ha un valore — e qui il campo ha <b>sempre</b> un valore, perché le cifre arrivano
 * già scritte dalla scheda. Il nome quindi non c'era mai quando serviva. Adesso i nomi stanno in
 * testa alle colonne, una volta sola invece che sotto ognuna delle dodici scatole di un esercizio da
 * quattro serie; il segnaposto resta vietato, perché rimetterlo sembrerebbe una semplificazione e
 * riporterebbe esattamente quel difetto, per giunta invisibile a chi guarda il template con i campi
 * vuoti.
 */
class TrackerSetRowTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path SET = Path.of("src/main/java/app/myono/dto/WorkoutSetLogView.java");

    /**
     * <b>Tutti e due i numeri, in ogni scatola.</b> Sopra, piccolo, quello che la scheda chiede;
     * sotto, grande, quello che è stato fatto.
     *
     * <p>Erano due righe sopra alle scatole — «PIANO 8» e «FATTO» — e la seconda era la didascalia
     * delle scatole, non uno stato, mentre accanto c'era una spunta che lo stato lo dichiarava
     * davvero: tre cose che ne dicevano due. Il segnaposto non poteva farlo al posto loro, perché i
     * campi arrivano pieni.
     *
     * <p>E il piano sta su <b>ogni serie</b>, non riassunto in cima: <i>"4x8 non è vero perché
     * potrei avere 4 serie con ripetizioni diverse"</i>. Una piramide 12-10-8 non si riassume in un
     * numero, e un riassunto sbagliato è peggio di nessun riassunto.
     */
    @Test
    @DisplayName("ogni scatola porta il numero del piano e quello fatto, e il piano e' per serie")
    void bothNumbersAreInTheBox() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String grid = html.substring(html.indexOf("<div class=\"session-grid session-grid-kg\""),
                html.indexOf("</div>", html.indexOf("plan-tick")));

        // Il carico del piano come testo, con la virgola della lingua (#locale): un carico si scrive
        // in un modo solo dal 26/09 (EveryLoadIsWrittenOneWayTest). E dal ridisegno del tracker anche
        // quello nel campo, che e' di testo: «62,5» sotto il «62,5» del piano, non «62.5»
        // (TheLoadInTheBoxSavesAsItWasTest lo rende e lo salva).
        for (String planned : new String[] {
                "${set.plannedReps()}", "${set.plannedWeightForDisplay(#locale)}",
                "${set.plannedRestLabel()}" }) {
            assertThat(grid).as("il piano di QUESTA serie, colonna per colonna").contains(planned);
        }
        for (String actual : new String[] {
                "${set.reps()}", "${set.weightForInput(#locale)}", "${set.restSeconds()}" }) {
            assertThat(grid).as("e quello che e' stato fatto, nel campo").contains(actual);
        }
        assertThat(count(grid, "class=\"session-plan\""))
                .as("un numero del piano per colonna, dentro la scatola")
                .isEqualTo(3);
        assertThat(grid)
                .as("il piano e' letto per serie e non sommato in una riga sola in cima")
                .doesNotContain("describePlanned");
    }

    /**
     * Il numero del piano si accende <b>solo sopra al valore cambiato</b>, e per saperlo servono tre
     * domande e non una: {@code isDeviated()} dice che qualcosa in questa serie è andato
     * diversamente — serve al coach — e con quella sola una ripetizione in meno accendeva anche il
     * carico e il recupero, che erano quelli previsti.
     */
    @Test
    @DisplayName("si accende il piano della colonna cambiata, non tutta la riga")
    void onlyTheChangedColumnLightsUp() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String java = Files.readString(SET, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        for (String each : new String[] {
                "set.repsDiffer()", "set.weightDiffers()", "set.restDiffers()" }) {
            assertThat(html).as("una differenza per colonna").contains(each);
        }
        assertThat(java)
                .as("il carico si confronta con compareTo: 60 e 60,00 sono lo stesso carico")
                .contains("!equalWeight(weightKg, plannedWeightKg)")
                .as("e dove il piano non dice niente non c'e' niente da accendere")
                .contains("plannedReps != null")
                .contains("plannedWeightKg != null")
                .contains("plannedRestSeconds != null");
        assertThat(cssRule(Files.readString(CSS, StandardCharsets.UTF_8),
                ".session-cell.is-changed .session-plan {"))
                .as("acceso vuol dire in accento")
                .contains("var(--accent-text)");
    }

    /**
     * La spunta sta in fondo alla riga, ed è l'ultima cosa anche nel markup: {@code order} sposta
     * quello che si vede e lascia dov'era quello che si raggiunge col tasto di tabulazione, quindi
     * la riga si leggerebbe in un ordine e si percorrerebbe in un altro.
     *
     * <p>Ed è un comando che si vede: per mesi {@code .plan-tick} non ha avuto <b>nessuna</b> regola
     * di stile — sul tema chiaro quella premuta usciva come un quadratino di sistema e quella da
     * premere come un trattino grigio. Larga quarantaquattro pixel, la misura di un bersaglio per un
     * pollice, e dal ridisegno del 26/09 alta come le scatole accanto: la faccia 52 e il fianco del
     * bottone 4 fanno i 56 della scatola ({@code TheTrackerTakesAFingerTest} tiene le misure; il 27/09
     * per qualche ora sono stati 50 più 6).
     */
    @Test
    @DisplayName("la spunta e' l'ultima della riga, ed e' una casella larga 44 che si accende")
    void theTickIsTheLastThingInTheRow() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        int grid = html.indexOf("<div class=\"session-grid\"");
        int lastCell = html.lastIndexOf("class=\"session-cell\"", html.indexOf("plan-tick", grid));
        assertThat(lastCell).as("le celle dei valori").isGreaterThan(grid);
        assertThat(html.indexOf("plan-tick", grid))
                .as("la spunta viene dopo, cosi' si legge e si tabula nello stesso ordine")
                .isGreaterThan(lastCell);

        String tick = cssRule(css, ".plan-tick {");
        assertThat(tick)
                .as("un bersaglio largo 44 e alto come le scatole, non un bottone nudo")
                .contains("width: 44px")
                .contains("height: 52px")
                .as("e una casella, non un cerchio: un cerchio vuoto non dice cosa fa premerlo")
                .doesNotContain("border-radius: 50%")
                .contains("border-radius: var(--r-sm)");
        assertThat(cssRule(css, ".plan-tick[aria-pressed=\"true\"] {"))
                .as("e accesa quando la serie e' fatta: la tessera piena, nel colore di dettaglio dal 19/10")
                .contains("--solid: var(--accent-2)");

        // Il segno spento si deve VEDERE. "Schiarisci un po' le checkbox non attive, che servono a
        // spuntare esercizio fatto", con le due spente cerchiate: erano al 30%, cioe' un segno che a
        // braccio teso, in palestra, si indovinava.
        //
        // La PROPRIETA' e non il numero - una prova che fissa 0.55 va rossa al prossimo ritocco, su
        // una modifica che non la riguarda, e il modo piu' rapido di farla tornare verde e'
        // cancellarla. Quello che deve restare vero e' che si veda (mezzo passo sopra il niente) e
        // che resti spenta (sotto al pieno), o "quali ho fatto" diventa una domanda.
        java.util.regex.Matcher quanto = java.util.regex.Pattern
                .compile("opacity:\\s*([0-9.]+)")
                .matcher(cssRule(css, ".plan-tick > span {"));
        assertThat(quanto.find()).as("il segno spento ha un'opacita' dichiarata").isTrue();
        double spento = Double.parseDouble(quanto.group(1));
        assertThat(spento)
                .as("si vede: sotto a mezzo e' un segno da indovinare")
                .isGreaterThanOrEqualTo(0.5)
                .as("ma non e' accesa: a pieno direbbe che la serie e' fatta")
                .isLessThan(0.9);
        // The tag may carry the row's state (21/12, the mock B); what must not depend on it is the sign inside.
        String tickTag = html.substring(html.indexOf("class=\"plan-tick\""),
                html.indexOf("</button>", html.indexOf("class=\"plan-tick\"")));
        assertThat(tickTag.substring(tickTag.indexOf('>')))
                .as("il segno c'e' anche da vuota, spento: dice dove si spunta prima di provarci")
                .contains("&#10003;")
                .doesNotContain("set.completed()} ? '");
        assertThat(cssRule(css, ".plan-tick > span {"))
                .as("spento vuol dire quasi trasparente, non assente")
                .contains("opacity");
        assertThat(cssRule(css, ".session-grid-kg {").trim())
                .as("l'ultima colonna della griglia e' quella della spunta")
                .endsWith("44px;");
        assertThat(cssRule(css, ".session-grid {"))
                .as("niente riordini: scollegherebbero lettura e tabulazione")
                .doesNotContain("order:")
                .doesNotContain("dense");
    }

    /**
     * I nomi delle colonne sono <b>scritti</b>, e stanno in testa una volta sola.
     *
     * <p>Il segnaposto resta vietato: con un campo pieno non si vede, e qui il campo è pieno sempre.
     * La riga che aggiunge una serie invece la didascalia sotto ce l'ha ancora, perché sta staccata
     * dalla tabella e non ne eredita le colonne.
     */
    @Test
    @DisplayName("i nomi delle colonne sono scritti una volta in testa, mai in un segnaposto")
    void theColumnsAreNamedOnce() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));

        for (String name : new String[] {
                "#{plan.field.repsShort}", "#{plan.field.weight}", "#{plan.field.restShort}" }) {
            assertThat(html).as("il nome della colonna, scritto").contains(name);
        }
        assertThat(count(html, "class=\"session-grid-h\"") - singleLimbOnly(html))
                .as("una riga di testa, e la tabella e' una: a seduta finita le serie si leggono in"
                        + " «Cosa hai fatto», e la carta non si disegna (la tabella in lettura se n'e'"
                        + " andata il 26/09 con il ramo che la rendeva)")
                .isEqualTo(5);
        // Nelle tabelle il nome della colonna sta in testa, una volta sola: nessuna scatola si
        // porta la didascalia sotto. Ce n'erano - quelle del modulo che aggiungeva un esercizio -
        // e sono sparite con il modulo, da quando il comando crea la carta e basta.
        assertThat(html)
                .as("nessuna scatola con la didascalia sotto, in tutta la schermata")
                .doesNotContain("class=\"set-field\"");
        assertThat(html)
                .as("nessun campo affida il proprio nome a un segnaposto: sparisce appena il campo"
                        + " ha un valore, e qui il valore c'e' sempre")
                .doesNotContain("placeholder=#{plan.field.reps}")
                .doesNotContain("placeholder=#{plan.field.weight}")
                .doesNotContain("placeholder=#{plan.field.restShort}");
    }

    // «La seduta finita si legge nella stessa tabella» e' uscita il 26/09 con la tabella in lettura:
    // la carta di una seduta finita non si disegna (una spunta su una seduta chiusa risponde con il
    // riepilogo e «gia' chiuso»). La sua garanzia - una serie non fatta non si legge come fatta, con
    // il numero seminato dal piano - sta in AFinishedWorkoutIsItsRecapTest.aSetNotDoneIsNotInTheRecap.

    /**
     * Le colonne dei valori si dividono la riga in parti uguali e possono stringersi:
     * {@code minmax(0, 1fr)} e non {@code 1fr}, il cui minimo implicito è {@code min-content} — un
     * carico a tre cifre terrebbe la colonna larga quanto lui su tutte le righe.
     */
    @Test
    @DisplayName("le colonne dei valori sono uguali, e possono stringersi")
    void theColumnsShareTheRowEvenly() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        assertThat(cssRule(css, ".session-grid-kg {"))
                .as("tre colonne uguali, e sempre tre")
                .contains("repeat(3, minmax(0, 1fr))");
        // La riga di una serie della creazione guidata e' la stessa griglia dal 05/10: la sua scatola a
        // parte, .set-field, con le tre parti uguali fatte dal flex, se n'e' andata con lei.
        assertThat(css).doesNotContain(".set-field {");
    }

    /**
     * <b>Le tre colonne ci sono sempre</b>, anche dove la scheda non chiede un carico.
     *
     * <p><i>"Se creo una scheda senza inserire kg, quando la seguo non posso inserire i carichi:
     * sbaglio, devo vedere semplicemente la input vuota, e questo vale per tutti i campi, anche
     * nello storico."</i>
     *
     * <p>La colonna dei chili compariva solo dove un carico c'era già — previsto, segnato, o su una
     * riga senza piano — e su una scheda scritta senza chili non ce n'era nessuno: in palestra non
     * c'era modo di scriverli, si doveva uscire, modificare la scheda e rientrare. Il ragionamento
     * di prima (una colonna vuota su un esercizio a corpo libero è un terzo di riga sprecato) non
     * era sbagliato: era subordinato a un altro, cioè che un campo si possa riempire.
     *
     * <p>E le stesse tre nello storico, perché è la stessa tabella letta due volte.
     */
    @Test
    @DisplayName("le tre colonne ci sono sempre, in esecuzione e nel riepilogo")
    void everyColumnIsAlwaysThere() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));

        assertThat(html)
                .as("nessuna colonna che si nasconde da sola")
                .doesNotContain("usesWeight")
                .as("ne' la griglia a due colonne che le stava dietro")
                .doesNotContain("session-grid-plain");
        assertThat(count(html, "class=\"session-grid-h\"") - singleLimbOnly(html))
                .as("cinque intestazioni - numero, rip, kg, sec, spunta - sulla tabella dell'allenamento"
                        + " aperto, l'unica: a seduta finita le serie fatte sono in «Cosa hai fatto»")
                .isEqualTo(5);
        // Un lato alla volta (10/12, «Gamba singola» / «Braccio singolo»): Sx e Dx prendono il posto di Sec e della spunta,
        // quindi sono cinque anche lì - due che escono solo con il lato singolo, due che escono solo senza.
        assertThat(singleLimbOnly(html)).as("Sx e Dx, solo per un lato alla volta").isEqualTo(2);
        assertThat(count(html, "class=\"session-grid-h\" th:unless=\"${exercise.singleLimb()}\""))
                .as("Sec e la spunta, solo senza").isEqualTo(2);
        assertThat(Files.readString(CSS, StandardCharsets.UTF_8))
                .as("e il foglio di stile non ha piu' la griglia stretta")
                .doesNotContain(".session-grid-plain");
    }

    /**
     * <b>Mentre ci si allena non si aggiungono serie — la nota dell'esercizio invece c'è.</b>
     *
     * <p><i>"Togli la possibilità di aggiungere una serie mentre la scheda è in esecuzione e la
     * nota."</i> La riga per aggiungerne una c'era, e ha avuto due forme — tre campi con un bottone
     * «Aggiungi», poi il «+» della scheda che apriva una riga vuota. La seduta esegue quello che la
     * scheda dice, e una serie in più è una modifica alla scheda, che si fa sulla scheda: una riga
     * aggiunta qui non ha nemmeno un piano, quindi comparirebbe fra le altre come una a cui manca
     * metà di quello che le altre hanno.
     *
     * <p><b>La nota è tornata</b>, e per una ragione che si è vista solo guardando cosa era rimasto
     * sotto: la colonna non era stata cancellata, perché quello che c'era scritto si legge ancora
     * nello storico e lo leggono due prompt del coach. <i>"Se adibisce la colonna per le note
     * esercizio ci deve essere anche il campo a front-end."</i> Una colonna che si legge e non si
     * scrive è metà di una funzione.
     *
     * <p>Quello che resta possibile è <b>correggere</b>: è tutto il mestiere di questa schermata.
     *
     * <p><b>Le serie sono tornate il 29/09</b>, su tutti gli esercizi (<i>«non c'è la possibilità di
     * inserire nuove serie»</i>, poi <i>«aggiungi serie anche sugli esercizi già in scheda»</i>), con
     * la risposta alle due ragioni di allora: la serie nuova dice con il trattino che non ha un piano,
     * e resta di questa seduta a meno che l'atleta non la tenga («Memorizza per prossime sedute»,
     * {@code KeepItForNextTimeTest}). E' un invio del modulo dell'esercizio, non il «+» della scheda.
     */
    @Test
    @DisplayName("una serie si aggiunge dal modulo dell'esercizio, non dal «+» della scheda; la nota c'e'")
    void nothingIsAddedWhileTraining() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String controller = Files.readString(
                Path.of("src/main/java/app/myono/controller/WorkoutSessionController.java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        int card = html.indexOf("th:fragment=\"exerciseCard\"");
        assertThat(card).isGreaterThan(0);
        String carta = html.substring(card);
        assertThat(carta)
                .as("nessun «+» della scheda che apre una riga")
                .doesNotContain("plan-set-more");
        int addSet = carta.indexOf("name=\"addSet\"");
        assertThat(addSet).as("«+ Aggiungi serie» c'e'").isPositive();
        assertThat(carta.substring(carta.lastIndexOf("<button", addSet), addSet))
                .as("un bottone di invio del modulo dell'esercizio").contains("type=\"submit\"");
        assertThat(carta)
                .as("il campo della nota, che si salva uscendo come tutto il resto")
                .contains("name=\"note\"")
                .contains("session-exercise-note")
                .contains("data-autosave");
        assertThat(carta)
                .as("la nota gia' scritta si continua a leggere a seduta finita, o a esercizio concluso: nella carta,"
                        + " come testo (dal 21/10 il riepilogo sono le carte chiuse)")
                .contains("class=\"recap-note muted\" th:if=\"${locked and exercise.note() != null}\"");

        assertThat(controller)
                .as("l'endpoint della nota c'e'; una serie si aggiunge dal salvataggio dell'esercizio,"
                        + " non da un indirizzo suo")
                .contains("/exercises/{exerciseId}/note\")")
                .doesNotContain("/exercises/{exerciseId}/sets\")");
    }

    /**
     * <b>Il valore si salva da solo quando si esce dal campo</b>, e il bottone sparisce.
     *
     * <p><i>"Non mi piace, se cambio il valore si deve aggiornare automaticamente."</i> Il modulo
     * porta {@code data-autosave} come quello della nota, e ogni campo ha il suo {@code hx-post} su
     * {@code blur changed}.
     *
     * <p>Tre dettagli che sembrano opzionali e non lo sono. {@code hx-swap="none"}: rimpiazzare la
     * carta mentre l'atleta passa da un campo all'altro gli porta via sotto le dita quello in cui è
     * appena entrato. {@code hx-include="closest form"}: il server riscrive i tre valori di una
     * serie insieme, quindi mandarne uno solo azzererebbe gli altri due — htmx il modulo lo
     * includerebbe anche da sé, ma da una regola implicita che se cambia svuota dei campi in
     * silenzio. E il bottone si nasconde da JavaScript e mai dal foglio di stile — senza script non
     * c'è nemmeno il gestore del blur, e una schermata di campi senza un modo di salvarli è un
     * allenamento buttato via.
     *
     * <p>Verificato guidando il browser: cambiando le ripetizioni della quarta serie e passando al
     * campo accanto parte <b>una</b> richiesta con tutti e quindici i campi dell'esercizio, senza
     * {@code toggle} e senza {@code addSet} — nessuna serie girata, nessuna serie creata — e la
     * carta non viene ridisegnata, quindi il fuoco resta dov'è andato.
     */
    @Test
    @DisplayName("ogni campo si salva uscendo, senza ridisegnare la carta e senza perdere i vicini")
    void everyFieldSavesItselfOnTheWayOut() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(html)
                .as("il modulo dell'esercizio si salva da solo, come quello della nota")
                .contains("class=\"session-exercise-form\" data-autosave");
        // Fino a «+ Aggiungi serie»: sotto c'e' la casella «Memorizza», che si salva anche lei ma e'
        // un'altra cosa (AnAddedExerciseGetsMoreSetsTest).
        String grid = html.substring(html.indexOf("<div class=\"session-grid session-grid-kg\""),
                html.indexOf("class=\"session-add-set\""));
        assertThat(count(grid, "hx-trigger=\"blur changed\""))
                .as("uno per campo: ripetizioni, carico, recupero")
                .isEqualTo(3);
        assertThat(count(grid, "hx-swap=\"none\""))
                .as("nessuno dei tre ridisegna la carta sotto le dita di chi scrive")
                .isEqualTo(3);
        assertThat(count(grid, "hx-include=\"closest form\""))
                .as("e ognuno porta con se' tutto il modulo: il server riscrive i tre valori di una"
                        + " serie insieme, quindi mandarne uno solo azzererebbe gli altri due -"
                        + " scritto e non lasciato al comportamento implicito di htmx")
                .isEqualTo(3);

        assertThat(js)
                .as("si nasconde solo cio' che e' marcato: nel modulo ci sono anche le spunte")
                .contains("form[data-autosave] button[data-autosave-fallback]")
                .contains("button.hidden = true;");
        assertThat(html)
                .as("il ripiego senza script: il bottone resta nel markup")
                .contains("type=\"submit\" data-autosave-fallback");
        assertThat(count(html, "data-autosave-fallback"))
                .as("due: il salva delle serie e quello della nota dell'esercizio - \"non mi piace"
                        + " il bottone salva nota\", quindi li' la conferma sta a destra"
                        + " dell'etichetta e il bottone lo nasconde lo script. Il salva della nota"
                        + " della SEDUTA resta invece visibile - \"rimetti il tasto per salvare la"
                        + " nota\" - perche' quella si scrive, si rilegge e si corregge stando"
                        + " dentro al campo")
                .isEqualTo(2);
    }

    /**
     * Il numero del piano si accende mentre si scrive, perché con {@code hx-swap="none"} il server
     * non ridisegna niente: il confronto lo rifà il browser, sul valore contro il numero sopra.
     *
     * <p>Come numeri quando lo sono tutti e due — «60» e «60.0» sono lo stesso carico — e come testo
     * altrimenti, perché le ripetizioni possono essere «8-10» o «cedimento».
     */
    @Test
    @DisplayName("il piano si accende mentre si scrive, e 60 non e' diverso da 60.0")
    void theGhostLightsUpWhileTyping() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        int start = js.indexOf("function uguali(");
        assertThat(start).as("il confronto del browser").isGreaterThan(0);

        assertThat(js.substring(start, js.indexOf("\n  }", start)))
                .as("numeri quando lo sono tutti e due")
                .contains("parseFloat")
                .as("e testo quando no: \"8-10\" e \"cedimento\" sono ripetizioni valide")
                .contains("scritto.trim() === piano.trim()");
        assertThat(js).contains("cella.classList.toggle('is-changed'");
    }

    /**
     * <b>Aggiungere un esercizio è lo stesso comando del costruttore di schede.</b>
     *
     * <p><i>"La funzionalità aggiungi un esercizio deve funzionare come aggiungi un esercizio
     * quando stai creando la scheda, identico."</i> Qui c'era un modulo da compilare prima — nome,
     * una riga di serie che si moltiplicava col «+», un invio — mentre là lo stesso comando crea la
     * carta e basta: «Nuovo esercizio» con dentro una serie vuota, aperta, da correggere dove si
     * corregge tutto il resto.
     *
     * <p>Due posti in cui si scrive un esercizio, diversi fra loro, erano due cose da imparare per
     * fare la stessa cosa — e quella del costruttore la si impara comunque.
     *
     * <p>Stesse classi e non una copia che gli assomiglia: se il bottone del costruttore cambia
     * disegno, questo cambia con lui.
     */
    @Test
    @DisplayName("aggiungere un esercizio e' il bottone del costruttore, senza moduli da compilare")
    void addingAnExerciseIsTheBuildersCommand() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        int comando = html.indexOf("class=\"plan-add-new\"");
        assertThat(comando).as("il comando che aggiunge un esercizio").isGreaterThan(0);
        String modulo = html.substring(comando, html.indexOf("</form>", comando));

        assertThat(modulo)
                .as("lo stesso disegno del costruttore, per classe e non per copia")
                .contains("class=\"plan-new plan-add-open\"")
                .contains("class=\"plan-new-plus\"")
                .as("e dice allo script dove sono finite le carte, per andare a vedere la nuova")
                .contains("data-add-exercise-cards=\"#workout-tracker .session-exercise\"")
                .as("niente da compilare prima: nessun nome, nessuna serie, nessun invio")
                .doesNotContain("name=\"name\"")
                .doesNotContain("name=\"setReps\"")
                .doesNotContain("<template");

        assertThat(html)
                .as("e nel resto della schermata non resta niente di quel modulo")
                .doesNotContain("addedSetFields")
                .doesNotContain("data-session-add");
    }

    /**
     * Solo il primo esercizio è aperto: <i>"quando clicco esegui scheda solo il primo esercizio deve
     * essere espanso, gli altri devono essere tutti chiusi"</i>.
     *
     * <p>Il confronto è con {@code false} e non con {@code true}, e non è un vezzo: la risposta a una
     * spunta rimanda indietro <b>quella sola carta</b>, senza nessuna {@code cardOpen} nel modello, e
     * lì assente deve voler dire «aperta com'era» — con {@code == true} ogni spunta richiuderebbe la
     * carta su cui si sta lavorando.
     */
    @Test
    @DisplayName("nella lista si apre solo il primo da fare, e una carta che torna da sola resta aperta")
    void onlyTheFirstCardStartsOpen() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));

        assertThat(html)
                .as("il primo non concluso della lista (dal 21/10), piu' quella appena creata, deciso dove la lista"
                        + " si scrive - e quale sia la nuova lo dice il server, non lo script")
                .contains("<th:block th:unless=\"${workout.usesBlocks() or workout.isFinished()}\">\n"
                        + "    <th:block th:with=\"toDo=${workout.firstExerciseToDo()}\">")
                .contains("cardOpen=${exercise == toDo or (openExerciseId != null"
                        + " and openExerciseId == exercise.id())}")
                .as("e la carta e' aperta a meno che non si dica di no, o che non si scriva piu'")
                .contains("open=${cardOpen == false or locked} ? null : 'open'");
    }

    /** Il corpo di una regola, dalla graffa aperta alla chiusa. */
    private static String cssRule(String css, String selector) {
        int start = css.indexOf("\n" + selector);
        assertThat(start).as("la regola %s esiste", selector).isGreaterThan(-1);
        return css.substring(start, css.indexOf('}', start));
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    /** Thymeleaf commenta con {@code <!--/* ... *&#47;-->}; un commento normale è {@code <!-- -->}. */
    private static String stripComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }

    /** Le intestazioni che escono solo per un esercizio fatto un lato alla volta (Sx e Dx, dal 10/12). */
    private static int singleLimbOnly(String html) {
        return count(html, "class=\"session-grid-h\" th:if=\"${exercise.singleLimb()}\"");
    }
}
