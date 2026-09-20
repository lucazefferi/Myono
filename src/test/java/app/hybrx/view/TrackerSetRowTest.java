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
        assertThat(html)
                .as("e nessuna scatola con la didascalia sotto: i valori si scrivono tutti nella"
                        + " tabella, anche quelli di una serie aggiunta")
                .doesNotContain("class=\"set-field\"");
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
                .as("un carico previsto, uno gia' segnato, un esercizio senza piano da cui dedurre")
                .contains("addedDuringSession")
                .contains("set.plannedWeightKg() != null")
                .contains("set.weightKg() != null")
                .as("o una riga aggiunta col '+', che e' la via di ritorno: nessun piano, quindi"
                        + " puo' portare un carico anche dove la scheda non ne chiedeva")
                .contains("set.isUnplanned()");
    }

    /**
     * <b>Un modulo solo, e un salvataggio che parte da sé.</b>
     *
     * <p>Chiesto in tre passaggi, lo stesso giorno: <i>"non avrebbe più senso che invece che salva
     * l'esercizio salva le nuove serie? e le già inserite?"</i>, poi <i>"non mi piace, se cambio il
     * valore si deve aggiornare automaticamente"</i>, poi <i>"anche salva nota, non serve il
     * bottone"</i>.
     *
     * <p>Quindi: i campi delle serie si salvano da soli quando si esce dal campo, il bottone del
     * salvataggio resta nel markup solo come ripiego senza script, e la riga che aggiunge una serie
     * sta <b>dentro</b> al modulo dell'esercizio — aveva un modulo suo, e premerne il bottone
     * rimandava indietro la carta ridisegnata dal database, buttando via i numeri scritti e non
     * ancora salvati (lo stesso difetto che sulla scheda era già chiuso da
     * {@code keepWhatWasTyped}).
     *
     * <p>L'aggiunta però resta <b>esplicita</b>: da quando ogni campo lasciato è una richiesta, senza
     * {@code addSet} scrivere le ripetizioni della serie nuova e spostarsi sul carico farebbe nascere
     * una serie a metà.
     */
    @Test
    @DisplayName("la serie nuova viaggia con il salvataggio dell'esercizio, non per conto suo")
    void theNewSetTravelsWithTheSave() throws IOException {
        String html = stripComments(Files.readString(TRACKER, StandardCharsets.UTF_8));
        String controller = Files.readString(
                Path.of("src/main/java/app/hybrx/controller/WorkoutSessionController.java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        int form = html.indexOf("class=\"session-exercise-form\"");
        int addRow = html.indexOf("class=\"plan-set-more session-set-add\"");
        int save = html.indexOf("class=\"session-exercise-save\"");
        assertThat(addRow).as("la riga sta dentro al modulo dell'esercizio").isGreaterThan(form);
        assertThat(save).as("e il salva viene dopo di lei").isGreaterThan(addRow);
        assertThat(html.substring(form, save))
                .as("un modulo solo: nessun secondo <form> fra la tabella e il salva")
                .doesNotContain("<form");
        assertThat(html.substring(addRow, save))
                .as("il '+' e' un submit di QUESTO modulo, quindi porta con se' quello che e' stato"
                        + " scritto e non ancora salvato")
                .contains("type=\"submit\" name=\"addSet\"");

        assertThat(controller)
                .as("il salvataggio aggiunge la riga solo quando qualcuno l'ha chiesta")
                .contains("if (addSet != null)")
                .contains("sessions.addSet(userId, sessionId, exerciseId);")
                .as("niente piu' endpoint suo: era la strada che buttava via quello che c'era scritto")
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
        String grid = html.substring(html.indexOf("<div class=\"session-grid\""),
                html.indexOf("class=\"plan-set-more session-set-add\""));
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
                .as("quello dell'esercizio e quello della nota")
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
