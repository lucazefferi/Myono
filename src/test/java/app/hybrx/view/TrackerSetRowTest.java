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
                .contains("border-radius: 50%");
        assertThat(cssRule(css, ".plan-tick[aria-pressed=\"true\"] {"))
                .as("e accesa quando la serie e' fatta")
                .contains("background: var(--accent)");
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
        assertThat(count(html, "class=\"session-grid-h\"")).as("una riga di testa sola").isEqualTo(5);
        assertThat(count(html, "class=\"set-field\""))
                .as("le tre scatole con la didascalia restano a chi sta staccato dalla tabella:"
                        + " la riga che aggiunge una serie")
                .isEqualTo(3);
        assertThat(html)
                .as("nessun campo affida il proprio nome a un segnaposto: sparisce appena il campo"
                        + " ha un valore, e qui il valore c'e' sempre")
                .doesNotContain("placeholder=#{plan.field.reps}")
                .doesNotContain("placeholder=#{plan.field.weight}")
                .doesNotContain("placeholder=#{plan.field.restShort}");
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
                .as("un carico previsto, uno gia' segnato, o un esercizio senza piano da cui dedurre")
                .contains("addedDuringSession")
                .contains("set.plannedWeightKg() != null || set.weightKg() != null");
        String add = html.substring(html.indexOf("class=\"session-set-add\""));
        assertThat(add.substring(0, add.indexOf("</div>\n\n")))
                .as("la via di ritorno: qui il campo del carico c'e' sempre")
                .contains("name=\"newWeightKg\"");
    }

    /**
     * <b>Un salvataggio solo.</b> La riga che aggiunge una serie sta dentro al modulo
     * dell'esercizio, quindi qualunque cosa si prema — la spunta o il salva — manda le correzioni e
     * la serie nuova insieme.
     *
     * <p>Chiesto così: <i>"non avrebbe più senso che invece che salva l'esercizio salva le nuove
     * serie? e le già inserite?"</i>. E il modulo separato aveva anche un difetto: premere
     * «Aggiungi» rimandava indietro la carta ridisegnata dal database, quindi i numeri scritti nelle
     * righe di sopra e non ancora salvati sparivano — lo stesso difetto che sulla scheda era già
     * stato chiuso da {@code keepWhatWasTyped}.
     */
    @Test
    @DisplayName("la serie nuova viaggia con il salvataggio dell'esercizio, non per conto suo")
    void theNewSetTravelsWithTheSave() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String controller = Files.readString(
                Path.of("src/main/java/app/hybrx/controller/WorkoutSessionController.java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        int form = html.indexOf("class=\"session-exercise-form\"");
        int addRow = html.indexOf("class=\"session-set-add\"");
        int save = html.indexOf("class=\"session-exercise-save\"");
        assertThat(addRow).as("la riga sta dentro al modulo dell'esercizio").isGreaterThan(form);
        assertThat(save).as("e il salva viene dopo di lei").isGreaterThan(addRow);
        assertThat(html.substring(form, save))
                .as("un modulo solo: nessun secondo <form> fra la tabella e il salva")
                .doesNotContain("<form");

        assertThat(controller)
                .as("il salvataggio prende anche i tre campi della serie nuova")
                .contains("name = \"newReps\"")
                .contains("name = \"newWeightKg\"")
                .contains("name = \"newRestSeconds\"")
                .as("e la aggiunge solo se c'e' scritto qualcosa")
                .contains("if (hasSomething(newReps, newWeightKg, newRestSeconds))")
                .as("niente piu' endpoint suo: era la strada che buttava via quello che c'era scritto")
                .doesNotContain("/exercises/{exerciseId}/sets\")");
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
