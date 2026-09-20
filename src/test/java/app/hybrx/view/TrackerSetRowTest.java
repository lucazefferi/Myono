package app.hybrx.view;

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
    private static final Path SET = Path.of("src/main/java/app/hybrx/dto/WorkoutSetLogView.java");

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
        String grid = html.substring(html.indexOf("<div class=\"session-grid\""),
                html.indexOf("</div>", html.indexOf("plan-tick")));

        for (String planned : new String[] {
                "${set.plannedReps()}", "${set.plannedWeightForDisplay()}",
                "${set.plannedRestSeconds()}" }) {
            assertThat(grid).as("il piano di QUESTA serie, colonna per colonna").contains(planned);
        }
        for (String actual : new String[] {
                "${set.reps()}", "${set.weightForInput()}", "${set.restSeconds()}" }) {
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
     * premere come un trattino grigio. Quarantaquattro pixel, che è la misura di un bersaglio per un
     * pollice.
     */
    @Test
    @DisplayName("la spunta e' l'ultima della riga, ed e' un cerchio da 44 che si accende")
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
                .as("un bersaglio da 44, non un bottone nudo")
                .contains("width: 44px")
                .contains("height: 44px")
                .as("e una casella, non un cerchio: un cerchio vuoto non dice cosa fa premerlo")
                .doesNotContain("border-radius: 50%")
                .contains("border-radius: var(--r-sm)");
        assertThat(cssRule(css, ".plan-tick[aria-pressed=\"true\"] {"))
                .as("e accesa quando la serie e' fatta")
                .contains("background: var(--accent)");
        assertThat(html.substring(html.indexOf("class=\"plan-tick\""),
                        html.indexOf("</button>", html.indexOf("class=\"plan-tick\""))))
                .as("il segno c'e' anche da vuota, spento: dice dove si spunta prima di provarci")
                .contains("&#10003;")
                .doesNotContain("set.completed()} ? '");
        assertThat(cssRule(css, ".plan-tick > span {"))
                .as("spento vuol dire quasi trasparente, non assente")
                .contains("opacity");
        for (String colonne : new String[] {
                cssRule(css, ".session-grid-kg {"), cssRule(css, ".session-grid-plain {") }) {
            assertThat(colonne.trim())
                    .as("l'ultima colonna della griglia e' quella della spunta")
                    .endsWith("44px;");
        }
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
        assertThat(count(html, "class=\"session-grid-h\""))
                .as("una riga di testa per tabella, e le tabelle sono due: l'allenamento aperto e"
                        + " il riepilogo della seduta finita, che adesso si disegnano uguali")
                .isEqualTo(10);
        // Le uniche scatole con la didascalia sotto sono quelle del modulo che aggiunge un
        // esercizio: sta staccato dalle tabelle e le loro colonne non le eredita, quindi senza
        // didascalia sarebbero tre campi vuoti e nudi. Nelle tabelle il nome sta in testa.
        int primaScatola = html.indexOf("class=\"set-field\"");
        int frammentoDelModulo = html.indexOf("th:fragment=\"addedSetFields\"");
        assertThat(frammentoDelModulo).as("il frammento dei campi del modulo").isGreaterThan(0);
        assertThat(primaScatola)
                .as("nessuna scatola con didascalia fuori da quel frammento")
                .isGreaterThan(frammentoDelModulo);
        assertThat(html)
                .as("nessun campo affida il proprio nome a un segnaposto: sparisce appena il campo"
                        + " ha un valore, e qui il valore c'e' sempre")
                .doesNotContain("placeholder=#{plan.field.reps}")
                .doesNotContain("placeholder=#{plan.field.weight}")
                .doesNotContain("placeholder=#{plan.field.restShort}");
    }

    /**
     * <b>La seduta finita si legge nella stessa tabella.</b>
     *
     * <p><i>"Rendi coerente lo storico con la nuova visione che si ha quando si clicca esegui
     * scheda."</i> Erano due righe per serie — «1 PIANO 8» e sotto «NON FATTO» — cioè il disegno che
     * questa schermata aveva prima, rimasto lì mentre quella viva diventava una tabella. Le due si
     * guardano una dopo l'altra: si finisce la seduta e si legge il riepilogo.
     *
     * <p>Il <b>trattino</b> dove la serie non è stata fatta, e non il numero che c'è nel database:
     * le colonne del fatto vengono seminate dal piano quando l'allenamento comincia, quindi una
     * serie che nessuno ha toccato rileggerebbe come una copia perfetta di quello che era previsto.
     * Una seduta con sei serie su trentuno sembrava, riga per riga, fatta alla lettera — e ha
     * ingannato anche il coach, che è la versione di questo difetto arrivata segnalata.
     */
    @Test
    @DisplayName("il riepilogo di una seduta finita e' la stessa tabella, in lettura")
    void theFinishedWorkoutReadsAsTheSameTable() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));

        int read = html.indexOf("session-grid-read");
        assertThat(read).as("la tabella del riepilogo").isGreaterThan(0);
        String tabella = html.substring(read, html.indexOf("</div>", html.indexOf("plan-tick-static")));

        assertThat(tabella)
                .as("le stesse colonne e le stesse scatole della schermata viva")
                .contains("session-grid-kg")
                .contains("session-grid-plain")
                .contains("class=\"session-box\"")
                .as("ma in lettura: nessun campo da scrivere")
                .doesNotContain("<input")
                .as("e la spunta e' quella spenta, che qui non si preme")
                .contains("plan-tick plan-tick-static");
        assertThat(tabella)
                .as("il trattino dove la serie non e' stata fatta, e non il numero seminato dal piano")
                .contains("${set.completed()} ? (${set.reps()} ?: '—') : '—'")
                .contains("${set.completed()} ? (${set.weightForInput()} ?: '—') : '—'")
                .contains("${set.completed()} ? (${set.restSeconds()} ?: '—') : '—'");
        assertThat(html)
                .as("e le due righe per serie di prima non ci sono piu'")
                .doesNotContain("session-set-actual")
                .doesNotContain("class=\"set-skipped\"");
    }

    /**
     * Le colonne dei valori si dividono la riga in parti uguali e possono stringersi:
     * {@code minmax(0, 1fr)} e non {@code 1fr}, il cui minimo implicito è {@code min-content} — un
     * carico a tre cifre terrebbe la colonna larga quanto lui su tutte le righe.
     */
    @Test
    @DisplayName("le colonne dei valori sono uguali, e possono stringersi")
    void theColumnsShareTheRowEvenly() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        assertThat(cssRule(css, ".session-grid-kg {")).contains("repeat(3, minmax(0, 1fr))");
        assertThat(cssRule(css, ".session-grid-plain {")).contains("repeat(2, minmax(0, 1fr))");
        assertThat(cssRule(css, ".set-field {"))
                .as("e nella riga che aggiunge una serie lo fa il flex, come ha sempre fatto")
                .contains("flex: 1 1 0")
                .contains("min-width: 0");
    }

    /**
     * <b>La colonna dei chili c'è solo dove un carico c'è</b>, e la via di ritorno è il modulo che
     * aggiunge una serie, che i tre campi li offre sempre: segnato un carico anche su una sola
     * serie — la trazione con la cintura — la colonna ricompare per tutto l'esercizio.
     */
    @Test
    @DisplayName("niente colonna dei chili dove la scheda non chiede un carico, ma si torna indietro")
    void theWeightColumnIsThereWhenThereIsAWeight() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String dto = Files.readString(
                Path.of("src/main/java/app/hybrx/dto/WorkoutExerciseLogView.java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(html)
                .as("la colonna e la sua intestazione stanno insieme")
                .contains("th:if=\"${exercise.usesWeight()}\"");
        assertThat(dto)
                .as("un carico previsto, uno gia' segnato, un esercizio senza piano da cui dedurre")
                .contains("addedDuringSession")
                .contains("set.plannedWeightKg() != null")
                .contains("set.weightKg() != null")
                .as("o una riga aggiunta col '+', che e' la via di ritorno: nessun piano, quindi"
                        + " puo' portare un carico anche dove la scheda non ne chiedeva")
                .contains("set.isUnplanned()");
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
     */
    @Test
    @DisplayName("niente serie da aggiungere; la nota dell'esercizio c'e', con il suo endpoint")
    void nothingIsAddedWhileTraining() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String controller = Files.readString(
                Path.of("src/main/java/app/hybrx/controller/WorkoutSessionController.java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        int card = html.indexOf("th:fragment=\"exerciseCard\"");
        assertThat(card).isGreaterThan(0);
        String carta = html.substring(card);
        assertThat(carta)
                .as("nessun comando che aggiunge una serie")
                .doesNotContain("name=\"addSet\"")
                .doesNotContain("plan-set-more");
        assertThat(carta)
                .as("il campo della nota, che si salva uscendo come tutto il resto")
                .contains("name=\"note\"")
                .contains("session-exercise-note")
                .contains("data-autosave")
                .as("la nota gia' scritta si continua a leggere a seduta finita, e con la sua"
                        + " etichetta sopra: nuda sotto alla tabella non si capiva cosa fosse")
                .contains("session-note-done")
                .contains("session-note-title")
                .contains("session-note-text");

        assertThat(controller)
                .as("l'endpoint della nota c'e', quello della serie no")
                .contains("/exercises/{exerciseId}/note\")")
                .doesNotContain("/exercises/{exerciseId}/sets\")")
                .doesNotContain("addSet");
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
        String grid = html.substring(html.indexOf("<div class=\"session-grid\""),
                html.indexOf("class=\"session-exercise-save\""));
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
     * <b>Un esercizio aggiunto in palestra si scrive come nello step 3 della creazione guidata</b>:
     * nome, le sue serie, e la scelta di tenerlo.
     *
     * <p><i>"Quando aggiungo un nuovo esercizio in scheda già in corso non mi permette di aggiungere
     * le serie."</i> Era il nome e basta: l'esercizio nasceva con zero serie e sulla carta non
     * c'era più modo di aggiungerne, da quando la schermata dell'allenamento ha smesso di offrirlo —
     * una carta su cui non si può segnare niente.
     *
     * <p>La scelta è una casella, e <b>non spuntata è la risposta «solo per oggi»</b>: un browser non
     * manda una casella non spuntata, quindi l'assenza è il valore predefinito, ed è quello
     * conservativo — la domanda di fine allenamento lo offrirà comunque.
     */
    @Test
    @DisplayName("aggiungere un esercizio chiede nome, serie e cosa farne")
    void addingAnExerciseAsksForItsSets() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        int form = html.indexOf("class=\"session-add-form\"");
        assertThat(form).as("il modulo che aggiunge un esercizio").isGreaterThan(0);
        String modulo = html.substring(form, html.indexOf("</form>", form));

        assertThat(modulo)
                .as("il nome")
                .contains("name=\"name\"")
                .as("le serie, con le classi della creazione guidata e non con copie")
                .contains("class=\"plan-create-set-row\"")
                .contains("fragments/workout-tracker :: addedSetFields")
                .as("e lo stampo che lo script clona per una riga in piu'")
                .contains("data-session-add-set-template")
                // Assenza, e ristretta al modulo: piu' in la' nella pagina le caselle ci sono
                // davvero, sono quelle di fine allenamento, ed e' esattamente il punto.
                .as("e NESSUNA casella \"tienilo anche nella scheda\": quella domanda la fa il"
                        + " cartello di fine allenamento, e farla due volte non serve a niente -"
                        + " \"alla fine ti chiederemo quali di questi tenere nella scheda, che"
                        + " senso ha avere la checkbox se tanto lo scelgo dopo?\"")
                .doesNotContain("type=\"checkbox\"");

        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(cssRule(css, ".session-add-form {"))
                .as("un passo solo per tutto il modulo: i margini che i pezzi si portano da casa"
                        + " sommati al passo sono quello che lo faceva sembrare una box a caso")
                .contains("display: grid")
                .contains("gap:");


        // FUORI dal frammento della carta, e per un giro ci e' stato dentro: un th:fragment rende
        // tutto quello che ha dentro, quindi questi campi comparivano sotto a OGNI esercizio -
        // "1 serie" e tre scatole vuote, ripetuti sei volte su una seduta da sei.
        int card = html.indexOf("th:fragment=\"exerciseCard\"");
        int campiDelModulo = html.indexOf("th:fragment=\"addedSetFields\"");
        assertThat(campiDelModulo)
                .as("i campi del modulo stanno dopo la fine della carta, non dentro")
                .isGreaterThan(html.indexOf("</th:block>", html.indexOf("oobCounter", card)));

        String campi = html.substring(campiDelModulo);
        assertThat(campi.substring(0, campi.indexOf("</th:block>")))
                .as("tre nomi piatti: non c'e' niente da rinumerare quando una riga va o viene")
                .contains("name=\"setReps\"")
                .contains("name=\"setWeightKg\"")
                .contains("name=\"setRestSeconds\"");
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
    @DisplayName("nella lista si apre solo il primo, e una carta che torna da sola resta aperta")
    void onlyTheFirstCardStartsOpen() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));

        assertThat(html)
                .as("il primo della lista, deciso dove la lista si scrive")
                .contains("th:with=\"cardOpen=${ex.first}\"")
                .as("e la carta e' aperta a meno che non si dica di no")
                .contains("th:attr=\"open=${cardOpen == false} ? null : 'open'\"");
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
}
