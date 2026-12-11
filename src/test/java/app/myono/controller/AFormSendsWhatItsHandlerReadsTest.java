package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Un handler legge di un modulo solo quello che il modulo gli manda.
 *
 * <p>Un parametro che la pagina non manda arriva nullo, e un handler che lo scrive comunque cancella
 * quello che c'era. Tre volte nello stesso giro, tutte silenziose e tutte viste sull'applicazione
 * vera:
 * <ul>
 *   <li>la nota di un record: la casella ha lasciato la pagina il 22/09, e ogni correzione con la
 *       penna la riscriveva vuota (scan S-143);</li>
 *   <li>la nota della seduta: «Termina» è un modulo accanto a quello della nota, e il server la
 *       leggeva lo stesso - ogni seduta finita la perdeva (S-146);</li>
 *   <li>l'ora e la durata di una gara: il modulo di modifica non le aveva, e correggere il titolo le
 *       azzerava (S-147).</li>
 * </ul>
 *
 * <p>Una prova per tutti i moduli sarebbe rumorosa: molti mandano apposta una parte dei campi a un
 * handler che tratta l'assenza come «lascia stare». Qui ci sono le coppie in cui l'assenza
 * cancellava; una nuova si aggiunge quando se ne trova una.
 *
 * <p><b>E il verso opposto.</b> Dal 25/09 al 03/10 il foglio «Fissa una gara o un evento» mandava lo
 * stesso modulo a due indirizzi, e i passi del programma ne leggevano una parte sola; dal 03/10 il
 * foglio va solo a {@code POST /events} e le domande del programma stanno in «Nuovo piano»
 * ({@code POST /piani}). Qui si guarda anche che ogni campo che parte lo legga chi lo riceve: un campo
 * che nessuno legge e' una domanda la cui risposta si butta.
 */
class AFormSendsWhatItsHandlerReadsTest {

    /** Un attributo {@code name}, non la coda di {@code data-name} o di {@code th:name}. */
    private static final Pattern FIELD = Pattern.compile("(?<![\\w:-])name=\"([^\"]+)\"");

    /**
     * Una casella di durata, che il frammento {@code fragments/time-box} scrive con il nome dato come
     * primo argomento: nel sorgente della pagina il suo {@code name=} non c'e'.
     */
    private static final Pattern DURATION_BOX = Pattern.compile("time-box :: (?:box|textBox|formBox)\\('([^']+)'");

    /**
     * Un modulo e il metodo a cui manda.
     *
     * @param formTag un pezzo del tag {@code <form>} che lo distingue nel file, o null per tutti i
     *     moduli del file (la pagina dei record ne ha due per gli stessi due handler)
     */
    record Pair(String template, String formTag, Class<?> controller, String handler) {
        @Override
        public String toString() {
            return controller.getSimpleName() + "." + handler + " <- " + template;
        }
    }

    static List<Pair> pairs() {
        return List.of(
                new Pair("history/records.html", null, HistoryController.class, "declare"),
                new Pair("history/records.html", null, HistoryController.class, "rewrite"),
                new Pair("fragments/workout-tracker.html", "class=\"session-actions-finish\"",
                        WorkoutSessionController.class, "finish"),
                // 14/11: il foglio «Fine allenamento» manda a «Termina» la scelta e il nome della scheda.
                new Pair("fragments/workout-tracker.html", "class=\"checkin-dialog session-keep-sheet\"",
                        WorkoutSessionController.class, "finish"),
                new Pair("fragments/athlete-events.html", "th:action=\"@{'/events/' + ${event.id()}}\"",
                        AthleteEventController.class, "edit"),
                new Pair("fragments/athlete-events.html", "id=\"event-sheet-form\"",
                        AthleteEventController.class, "add"),
                // 24/10: la correzione su «Gare, eventi e obiettivi» e' il foglio dal basso, con i campi del foglio d'aggiunta.
                new Pair("fragments/athlete-events.html", "th:id=\"${formId}\"",
                        AthleteEventController.class, "edit"),
                new Pair("training/plan-new.html", "id=\"plan-form\"", PlanBookController.class, "save"),
                new Pair("training/plan.html", "th:action=\"@{'/piani/' + ${plan.id()} + '/collega'}\"",
                        PlanBookController.class, "link"),
                // Taglio 3, dopo le verifiche del 26/09: il foglio «Nuova seduta», sull'agenda dal 09/10. «Modifica» di
                // una seduta e i fogli delle caselle (06/10) si guardano resi: theSessionFormsSendTheWholeSession.
                new Pair("training/planned.html", "id=\"new-session-form\"",
                        PlannedSessionController.class, "add"),
                // Taglio 4a (26/09): il modulo della foto ha cambiato pagina - dalla piega della
                // libreria al pannello #foto di /plans/new - e deve mandare ancora «photo».
                new Pair("plan/new.html", "@{/plans/import/blocks} : @{/plans/import}\"",
                        TrainingPlanController.class, "importPlan"),
                // 09/10: lo stesso pannello manda la foto di una scheda a blocchi, con lo sport.
                new Pair("plan/new.html", "@{/plans/import/blocks} : @{/plans/import}\"",
                        TrainingPlanController.class, "importBlocks"),
                // Taglio 5 (26/09): il foglio manuale manda da dove parte (back), e il tempo
                // effettivo le tre caselle di testo del frammento (formBox).
                new Pair("fragments/manual-activity.html", "class=\"manual-entry-form",
                        ManualActivityController.class, "record"),
                new Pair("activity/detail.html", "+ '/time'}\"",
                        ActivityController.class, "setEffectiveTime"),
                // Taglio 7 (26/09): i due toni in un modulo solo - con due moduli un invio con un tono
                // solo rimetteva l'altro a «Bilanciato». Il foglio della nota nuova e la sua foto non ci
                // sono piu' dal 03/10 (DECISIONI 2026-10-03 (31)); resta la correzione di una nota.
                new Pair("ai/coach.html", "id=\"coach-tone-form\"", CoachToneController.class, "save"),
                new Pair("ai/memory.html", "th:action=\"@{'/memory/' + ${editing.id()}}\"",
                        MemoryController.class, "edit"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pairs")
    @DisplayName("ogni parametro che l'handler legge è un campo del suo modulo")
    void everyParameterIsAField(Pair pair) throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates", pair.template()),
                StandardCharsets.UTF_8);
        String form = pair.formTag() == null ? template : formAround(template, pair.formTag());
        Set<String> sent = Stream.concat(FIELD.matcher(form).results(),
                        DURATION_BOX.matcher(form).results())
                .map(found -> found.group(1))
                .collect(Collectors.toCollection(java.util.HashSet::new));

        // Le tessere della disciplina (08/12) sono un frammento di un altro file, fragments/sport-tiles: il modulo che le
        // include manda «sport», le radio di quel frammento.
        if (form.contains("fragments/sport-tiles :: tiles(")) {
            sent.add("sport");
        }
        // Le schede della palestra (08/12) arrivano dentro al modulo del foglio dopo, dal frammento «cards» dello stesso file
        // (GET /activities/manual/schede, dentro data-manual-cards): i loro campi sono del modulo.
        if (pair.controller() == ManualActivityController.class) {
            String cards = template.substring(template.indexOf("th:fragment=\"cards\""));
            FIELD.matcher(cards).results().map(found -> found.group(1)).forEach(sent::add);
        }
        Set<String> read = new java.util.HashSet<>(readBy(pair.controller(), pair.handler()));
        // I campi del risultato li legge la correzione di una data solo con «withResult» (26/10, un salva solo nel
        // foglio di una gara gia' fatta): un modulo che non lo manda - la piega della correzione nello storico - non li
        // manda nemmeno, e la sua assenza vuol dire «il risultato non si tocca».
        if (!sent.contains("withResult")) {
            read.removeAll(RESULT_IN_THE_EDIT);
        }
        // Il ritorno alla configurazione (31/10) lo manda solo il passo della scheda, nell'indirizzo del suo modulo: la
        // sua assenza vuol dire «resta nella creazione della scheda», non cancella niente.
        if (pair.handler().equals("importPlan")) {
            read.removeAll(Set.of("ritorno", "giorni"));
        }
        // La scelta e il nome del foglio «Fine allenamento» (14/11) li manda solo il foglio: «Termina» non li ha, e la loro
        // assenza vuol dire «chiedi», non cancella niente.
        if (pair.handler().equals("finish") && !sent.contains("keep")) {
            read.removeAll(Set.of("keep", "name"));
        }
        // «Nuovo piano» a passi (30/11): lo sport si sceglie con le tessere (altra), e il server fa della prima la disciplina.
        // «disciplina» la legge ancora per una pagina aperta prima del rilascio, che la manda: la sua assenza non toglie niente.
        if (pair.handler().equals("save") && pair.controller() == PlanBookController.class) {
            read.remove("disciplina");
        }
        assertThat(read)
                .as("%s: ogni parametro che legge è un campo del modulo", pair)
                .isSubsetOf(sent);
    }

    /** I parametri del risultato che {@code AthleteEventController.edit} legge, con il segno che li chiede. */
    private static final Set<String> RESULT_IN_THE_EDIT = Set.of("withResult", "hours", "minutes", "seconds",
            "distanceKm", "heartRate", "elevation", "resultNote", "run");

    /**
     * Il verso opposto: ogni campo che il foglio delle date e il modulo «Nuovo piano» mandano lo legge
     * chi li riceve, e le domande del programma - per quale gara, i giorni, il passo, la settimana piu'
     * alta - partono dal modulo del piano e non piu' dal foglio della data.
     */
    @Test
    @DisplayName("ogni campo del foglio delle date e di «Nuovo piano» lo legge l'indirizzo a cui va")
    void everyFieldOfTheEventSheetIsRead() throws IOException {
        String sheet = formAround(Files.readString(
                Path.of("src/main/resources/templates/fragments/athlete-events.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", ""), "id=\"event-sheet-form\"");
        assertThat(sentIn(sheet))
                .as("il foglio della data lo legge /events")
                .isNotEmpty()
                .isSubsetOf(readBy(AthleteEventController.class, "add"))
                .doesNotContain("goal", "daysPerWeek", "paceMin");

        String plan = formAround(Files.readString(
                Path.of("src/main/resources/templates/training/plan-new.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", ""), "id=\"plan-form\"");
        assertThat(sentIn(plan))
                .as("le domande del programma le legge «Nuovo piano»")
                .as("i giorni in cui non puoi allenarti tornano nel modulo il 03/11 (dal 01/11 non c'erano, F2b)")
                .contains("scopo", "goal", "daysPerWeek", "giorni", "paceMin", "paceSec", "baselineKm", "paceFiveMin",
                        "paceFiveSec")
                .isSubsetOf(readWithTheMap(readBy(PlanBookController.class, "save"), "paceFiveMin", "paceFiveSec",
                        // La scheda chiesta per il piano (30/11) la legge GymBriefForm.from dalla stessa mappa, e le volte di
                        // uno sport il controllo del mix, «volte_» più lo sport.
                        "gymFocus", "gymMinutes", "gymSplit", "gymPlace", "gymPreferences",
                        // La scelta sui giorni con altri allenamenti, riportata da «No, cambio qualcosa» (01/12).
                        "accanto",
                        "volte_OTHER",
                        // Le tre domande di Davide, nei fogli della carta (30/11): le legge la stessa mappa.
                        "intent", "limitations", "dietConditions", "noDietConditions"));
    }

    /**
     * Il foglio «Nuova seduta» ha dentro al modulo le pastiglie dei giorni, che NON partono con lui
     * ({@code form=} verso un modulo che non c'è): il giorno è uno solo, il campo data. Una pastiglia
     * rimessa nel modulo per sbaglio, o chiamata {@code day}, manderebbe due giorni che Spring unisce
     * con una virgola, e la seduta verrebbe rifiutata con «giorno non valido» (verifica del server,
     * 26/09). Il verso opposto: ogni campo che parte lo legge {@code add}, e {@code day} parte una
     * volta sola.
     */
    @Test
    @DisplayName("il foglio «Nuova seduta» manda un giorno solo, e solo campi che add legge")
    void theNewSessionSheetSendsOneDay() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/training/planned.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        String form = formAround(template, "id=\"new-session-form\"");
        List<String> leaving = Pattern.compile("<(?:input|select|textarea)\\b[^>]*>").matcher(form).results()
                .map(java.util.regex.MatchResult::group)
                .filter(tag -> !Pattern.compile("(?<![\\w:-])form=\"").matcher(tag).find())
                .flatMap(tag -> FIELD.matcher(tag).results().map(found -> found.group(1)))
                .toList();
        Set<String> added = DURATION_BOX.matcher(form).results().map(found -> found.group(1))
                .collect(Collectors.toSet());

        assertThat(Stream.concat(leaving.stream(), added.stream()).collect(Collectors.toSet()))
                .isSubsetOf(readBy(PlannedSessionController.class, "add"));
        assertThat(leaving.stream().filter("day"::equals).count()).as("un giorno solo").isEqualTo(1);
        assertThat(form).as("le pastiglie ci sono, fuori dall'invio")
                .containsPattern("name=\"dayPick\" form=\"new-session-picks\"");
    }

    /**
     * «Modifica» di una seduta rimanda la seduta intera, e un campo che mancasse la cancellerebbe (taglio 3, verifiche
     * del 26/09). Dal 06/10 a mandarla sono i fogli «Quando», «Allenamento» e «Nota» delle caselle - del pannello di
     * una seduta della settimana e del foglio di una fuori - fatti di frammenti, quindi si leggono sulla
     * pagina resa, come li manda il browser: un campo con {@code form=} verso un altro modulo (le pastiglie dei giorni)
     * non parte, un campo spento nemmeno. Ognuno manda ogni parametro di {@code edit}, una volta, e niente che
     * {@code edit} non legga - tranne {@code back}, che mandano solo i fogli aperti sulla home (06/10,
     * {@code TheDayCardIsTheSessionPanelTest}): sull'agenda il ritorno e' l'agenda.
     */
    @Test
    @DisplayName("ogni modulo che corregge una seduta la manda intera, una volta, e solo campi che edit legge")
    void theSessionFormsSendTheWholeSession() {
        java.util.UUID gambe = java.util.UUID.randomUUID();
        app.myono.dto.PlannedSessionView week = new app.myono.dto.PlannedSessionView(java.util.UUID.randomUUID(),
                app.myono.model.SportType.STRENGTH, app.myono.view.AgendaPages.OGGI.plusDays(1), null, null, null,
                gambe, "Gambe", null, app.myono.model.PlannedStatus.PLANNED, null, null);
        app.myono.dto.PlannedSessionView far = app.myono.view.AgendaPages.corsa(app.myono.view.AgendaPages.OGGI.plusDays(20));
        String page = app.myono.view.AgendaPages.planned(model -> {
            model.put("agendaWeek", app.myono.view.AgendaPages.settimana(week));
            app.myono.view.AgendaPages.fuori(model, far);
            model.put("plans", List.of(new app.myono.dto.TrainingPlanView(gambe, "Gambe", null, List.of(), 0)));
        });
        Set<String> read = readBy(PlannedSessionController.class, "edit");
        assertThat(read).as("il ritorno alla home").contains("back");
        Set<String> onTheAgenda = read.stream().filter(name -> !name.equals("back")).collect(Collectors.toSet());
        Pattern edit = Pattern.compile("<form\\b[^>]*action=\"/planned/[0-9a-f-]{36}\"[^>]*>");
        Matcher form = edit.matcher(page);
        int forms = 0;
        while (form.find()) {
            String markup = app.myono.view.TemplatePages.whole(page, form.start());
            List<String> sent = Pattern.compile("<(?:input|select|textarea)\\b[^>]*>").matcher(markup).results()
                    .map(java.util.regex.MatchResult::group)
                    .filter(tag -> !Pattern.compile("(?<![\\w:-])form=\"").matcher(tag).find())
                    .filter(tag -> !tag.contains(" disabled"))
                    .filter(tag -> !tag.matches("(?s)<input[^>]*type=\"(?:radio|checkbox)\".*") || tag.contains(" checked"))
                    .flatMap(tag -> FIELD.matcher(tag).results().map(found -> found.group(1)))
                    .filter(name -> !name.equals("_csrf"))
                    .toList();
            String where = markup.substring(0, markup.indexOf('>') + 1);
            assertThat(onTheAgenda).as("%s: ogni parametro di edit e' un campo", where).isSubsetOf(Set.copyOf(sent));
            assertThat(sent).as("%s: e ogni campo lo legge edit", where).allMatch(onTheAgenda::contains);
            assertThat(sent).as("%s: una volta sola", where).doesNotHaveDuplicates();
            forms++;
        }
        assertThat(forms).as("i tre fogli della seduta della settimana, e i tre di quella fuori").isEqualTo(6);
    }

    private static Set<String> sentIn(String markup) {
        // Un campo con form= appartiene al modulo che nomina, non a quello in cui sta scritto: il «No / Sì» dei fogli delle tre
        // domande di «Nuovo piano» nomina un modulo che non c'è, apposta, e non parte (30/11).
        // Solo quelli il cui modulo non è nella pagina: un campo che nomina con form= un modulo vero parte con lui, e la prova
        // deve vederlo (revisione del 30/11: toglierli tutti la indeboliva).
        String page = markup;
        markup = Pattern.compile("<input\\b[^>]*(?<![\\w:-])form=\"([^\"]*)\"[^>]*>").matcher(markup)
                .replaceAll(found -> page.contains("id=\"" + found.group(1) + "\"") ? java.util.regex.Matcher.quoteReplacement(found.group())
                        : "");
        return Stream.concat(FIELD.matcher(markup).results(), DURATION_BOX.matcher(markup).results())
                .map(found -> found.group(1))
                .collect(Collectors.toSet());
    }

    /** Dal {@code <form} che contiene il pezzo al primo {@code </form>}: i moduli non si annidano. */
    /**
     * Il modulo con quel pezzo di tag, e dentro i campi del frammento comune che include: dal 24/10 il tipo, il giorno,
     * il nome e «Altri dettagli» dei due fogli delle date stanno in {@code athlete-events :: eventFields}, e senza
     * seguirlo questa prova non vedeva piu' nessun campo del foglio d'aggiunta.
     */
    private static String formAround(String template, String formTag) {
        int at = template.indexOf(formTag);
        assertThat(at).as("il modulo con %s", formTag).isNotNegative();
        int start = template.lastIndexOf("<form", at);
        int end = template.indexOf("</form>", at);
        String form = template.substring(start, end);
        int fields = template.indexOf("th:fragment=\"eventFields(");
        if (form.contains(":: eventFields(") && fields >= 0) {
            form += template.substring(fields, template.indexOf("\n</th:block>", fields));
        }
        // Dal 26/10 il foglio che corregge una data porta anche com'e' andata (resultInTheSheet), con i campi del risultato
        // (resultFields) e la nota con il nome che le da' (la nota della data si chiama gia' «note»).
        int result = template.indexOf("th:fragment=\"resultInTheSheet(");
        if (form.contains(":: resultInTheSheet(") && result >= 0) {
            String inTheSheet = template.substring(result, template.indexOf("\n</details>", result));
            form += inTheSheet;
            int resultFields = template.indexOf("th:fragment=\"resultFields(");
            form += template.substring(resultFields, template.indexOf("\n</th:block>\n</th:block>\n</th:block>", resultFields));
            Matcher note = Pattern.compile(":: resultFields\\([^)]*'([^']+)'\\)").matcher(inTheSheet);
            if (note.find()) {
                form += " name=\"" + note.group(1) + "\"";
            }
        }
        return form;
    }

    /** I nomi dei {@code @RequestParam}: quelli dati per esteso, o il nome del parametro. */
    private static Set<String> readBy(Class<?> controller, String handler) {
        Method method = Arrays.stream(controller.getDeclaredMethods())
                .filter(one -> one.getName().equals(handler))
                .findFirst()
                .orElseThrow();
        // Una mappa di tutti i parametri (`@RequestParam Map`) non è un campo: legge per nome quelli che il modulo scrive con
        // un nome fatto da un valore, come le volte di ogni disciplina di «Più discipline insieme» (31/10, «volte_RUNNING»).
        return Arrays.stream(method.getParameters())
                .filter(parameter -> parameter.isAnnotationPresent(RequestParam.class))
                .filter(parameter -> !java.util.Map.class.isAssignableFrom(parameter.getType()))
                .map(AFormSendsWhatItsHandlerReadsTest::nameOf)
                .collect(Collectors.toSet());
    }

    /**
     * I campi che un handler legge dalla mappa di tutti i parametri per nome (26/11, il passo sui 5 km di «Nuovo piano»,
     * letto con {@code all.get("paceFiveMin")}): sono letti anche se non sono un parametro, e si scrivono qui per nome.
     */
    private static Set<String> readWithTheMap(Set<String> params, String... fromTheMap) {
        Set<String> read = new java.util.HashSet<>(params);
        read.addAll(Arrays.asList(fromTheMap));
        return read;
    }

    private static String nameOf(Parameter parameter) {
        RequestParam declared = parameter.getAnnotation(RequestParam.class);
        return !declared.value().isEmpty() ? declared.value()
                : !declared.name().isEmpty() ? declared.name()
                : parameter.getName();
    }

    /**
     * Nessun nome parte due volte da un modulo delle tre pagine dello storico, resi davvero e letti come li
     * manda il browser (le scelte solo spuntate). Il «+» dei record aveva due campi {@code value}, il carico e
     * la distanza: lo script svuotava quello nascosto ma il browser lo mandava lo stesso, e Spring univa i due
     * valori con la virgola - un nuoto da 1500 m si salvava 0,15 m, una panca da 62,5 si perdeva (taglio 8,
     * critica al piano E1).
     */
    @Test
    @DisplayName("nessun nome parte due volte da un modulo dello storico")
    void noNameIsSentTwiceOnTheHistoryPages() {
        app.myono.view.HistoryPages.Storico storico = new app.myono.view.HistoryPages.Storico();
        storico.race("Mezza di Verona", 35);
        storico.injury("Ginocchio", 13, null);
        storico.lifted("Panca piana", "62.5", 10);
        storico.written(app.myono.model.RecordArea.SWIM, "1500 in vasca", "1500");
        storico.written(app.myono.model.RecordArea.HYROX, "Hyrox Milano", "4360");
        int forms = 0;
        for (String page : List.of("/storico/gare", "/storico/infortuni", "/storico/record")) {
            for (app.myono.view.HistoryPages.Form form : app.myono.view.HistoryPages.Form.all(
                    storico.render(storico.get(page)))) {
                java.util.Map<String, Long> times = form.names().stream()
                        .collect(Collectors.groupingBy(name -> name, Collectors.counting()));
                assertThat(times.values()).as("%s, %s: ogni nome una volta, %s", page, form.action(), times)
                        .allMatch(n -> n == 1);
                forms++;
            }
        }
        assertThat(forms).as("i moduli delle tre pagine").isGreaterThanOrEqualTo(10);
    }

    @Test
    @DisplayName("la guardia conta i campi, non gli attributi che finiscono in name")
    void theGuardCountsFieldsOnly() {
        Matcher found = FIELD.matcher(
                "<input type=\"hidden\" name=\"area\"><div data-name=\"note\"><input name=\"value\">");
        assertThat(found.results().map(one -> one.group(1)).toList())
                .containsExactly("area", "value");
        assertThat(DURATION_BOX.matcher(
                "<span th:replace=\"~{fragments/time-box :: box('hours', null, #{unit.hours}, null, #{x}, 24)}\">")
                .results().map(one -> one.group(1)).toList())
                .containsExactly("hours");
    }
}
