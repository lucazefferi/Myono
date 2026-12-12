package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le righe nuove della home si colorano con i gettoni, e con quelli che reggono le sette tavolozze.
 *
 * <p><b>Il difetto da cui nasce.</b> «Modifica» sulla riga di una gara era in {@code --accent-2}:
 * con la tavolozza volt quel colore è quasi bianco, e nel tema chiaro non si scurisce — una parola
 * bianca su una carta bianca, visto il 26/09 e presente anche su {@code main}. Lo stesso per «+ altre
 * N» ({@code .week-more-events > summary}). Luca, 26/09: <i>«ovviamente mantieni anche gli altri temi
 * colorati»</i>: ogni colore della grafica nuova è un gettone che segue la tavolozza e il tema, e per
 * il testo e i segni è {@code --accent-text}, che nel chiaro si scurisce.
 *
 * <p><b>E i segni delle date sulla striscia, nell'agenda e nel mese</b> (decisione 14 del piano,
 * verifiche del 26/09): il pallino, la sagoma della gara, la stella del mese erano in
 * {@code --accent-2} nudo, bianco su bianco con volt nel tema chiaro. Restano nel secondo colore del
 * marchio - una data segnata è un'altra famiglia di cose rispetto a un allenamento - ma nel suo
 * gemello da leggere, {@code --accent-2-text}, che nel chiaro si scurisce come {@code --accent-text}.
 *
 * <p>È una proprietà del foglio di stile, quindi si legge il foglio: ogni regola il cui selettore
 * nomina una classe che <b>comincia</b> con uno dei nomi qui sotto, e nient'altro (la trappola dei
 * controlli di assenza scritta in {@code src/test/CLAUDE.md}: si restringe il testo alla cosa di cui
 * si parla). Il prefisso e non il nome esatto: la prima stesura cercava {@code .event-row} con un
 * confine dopo, e «Modifica» stava proprio in {@code .event-row-edit} - rimesso in {@code --accent-2},
 * restava verde. E qualunque dichiarazione, non solo {@code color:}: {@code --ico-tint:
 * var(--accent-2)} letto da {@code color: var(--ico-tint)} passava. Non vede un colore che arriva da
 * una regola generica: quello lo trova il controllo a occhio, con volt nel tema chiaro.
 */
class TheHomeRowsFollowThePaletteTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CHECKIN = Path.of("src/main/resources/static/css/checkin.css");

    /**
     * I prefissi delle classi delle righe e dei segni nuovi della home (taglio 2), della tendina che
     * le raccoglie, e dei segni delle date sulla striscia, nell'agenda e nel mese. E dal taglio 3
     * quelli dell'agenda ridisegnata: le righe, il pannello della seduta, il foglio «Nuova seduta» e
     * la pastiglia «Questa settimana», che aveva l'inchiostro scritto a mano ({@code #12000a}): con
     * mono nel chiaro l'accento è nero, e la parola era nero su nero. Non il prefisso intero
     * {@code .agenda-}: prenderebbe l'ombra del giorno e della seduta trascinata, che il taglio non
     * tocca.
     */
    private static final List<String> NEW_ON_THE_HOME = List.of(
            ".event-row", ".record-ico", ".record-state", ".home-today", ".week-dates",
            ".week-more-events", ".checkin-door", ".checkin-state", ".readiness-text",
            ".week-day-event", ".week-event", ".agenda-day-mark", ".agenda-day-event",
            ".agenda-event", ".agenda-month-event", ".agenda-month-cell",
            ".agenda-week-name", ".agenda-week-now", ".agenda-list", ".agenda-row", ".agenda-sheet",
            ".agenda-state", ".agenda-new", ".agenda-panel", ".agenda-links",
            // Dopo le verifiche del 26/09: le frasi del foglio delle abitudini, la schermata vuota,
            // il corpo del pannello - nuove del taglio e fuori elenco. Dal 06/10 le caselle del pannello al posto
            // della frase sopra la tendina.
            ".agenda-habits", ".agenda-empty", ".agenda-cell", ".agenda-manage-body",
            // «Le prossime settimane» (11/12), where the rows outside the week were (.agenda-row-end, gone with them).
            ".coming-week", ".coming-day",
            // Il taglio 4a (le schede, 26/09): la riga della libreria e la sua riga di Myono, le
            // tre carte e il pannello della foto di /plans/new, l'occhiello della testata. (Il disco del
            // numero della scheda e' dal 05/10 quello del tracker, .session-exercise-n, qui sotto.)
            ".plan-row", ".plan-create-choice", ".plan-create-photo",
            ".page-top",
            // Il taglio 4b (il tracker, 26/09): la testata con l'occhiello, i numeri e la barra, il
            // disco dell'esercizio, la riga del riepilogo. Che i segni del tracker non siano in
            // --accent nudo lo tiene TheTrackerTakesAFingerTest; per i prefissi del taglio 5 lo tiene
            // questa classe (cutFiveReadsInEveryPalette).
            ".session-top", ".session-exercise-n", ".recap-head", ".recap-body",
            // E le tre rimaste fuori (verifica delle prove, 26/09): l'elenco e il nome del
            // riepilogo, la frase del rifiuto sotto la griglia.
            ".recap-list", ".recap-name", ".session-refusal",
            // Il taglio 5 (storico, attivita', importazione, 26/09): la riga dello storico e i suoi
            // comandi, il «+» sotto la testata, la frase di una pagina oltre la fine, l'area da
            // toccare di /import, la riga dei file cancellati, le righe degli import e il loro stato.
            ".history-tile", ".history-tools", ".history-commands", ".history-page-empty",
            ".import-drop", ".import-kept", ".job-row", ".job-line", ".job-state", ".job-error",
            // E quelle rimaste fuori (verifica delle prove, 26/09): la schermata vuota e la riga piccola
            // dello storico, il pager, «Elimina attività», il modulo di /import; dopo le verifiche, gli
            // esiti di un caricamento e il record sotto il titolo di un'attivita'.
            ".history-empty", ".history-sub", ".history-pager", ".activity-delete", ".import-form",
            ".upload-outcome", ".upload-reason", ".activity-record",
            // Il taglio 7 (check-up e coach, 26/09): i cerchi della carta di oggi, le righe
            // dell'andamento, i toni del coach, la chat e le sue conversazioni, le note e i loro fogli.
            ".checkin-today", ".checkin-snapshot", ".checkin-slot", ".checkin-history", ".checkin-trend",
            ".coach-tone", ".tone-what", ".chat-top", ".chat-conversations", ".conversation-row",
            ".bubble-not-sent", ".memory-row", ".memory-sheet");

    /**
     * I prefissi del taglio 5 che non hanno un riempimento: su di loro {@code --accent} nudo è sempre
     * un testo o un segno, e con volt nel chiaro è giallo chiaro su bianco (critica del server al
     * piano, E10: l'icona condividi, D3, era proprio questo). La guardia di sopra vede il secondo
     * accento e i colori a mano, non il primo.
     */
    private static final List<String> CUT_FIVE = List.of(".history-tile", ".history-tools",
            ".history-commands", ".history-page-empty", ".import-drop", ".import-kept", ".job-row",
            ".job-line", ".job-state", ".job-error", ".history-empty", ".history-sub", ".history-pager",
            ".activity-delete", ".import-form", ".upload-outcome", ".upload-reason", ".activity-record");

    /**
     * I prefissi del taglio 7 che non hanno un riempimento, come quelli del taglio 5: il «+» e il «?»
     * della testata, «Conversazioni», i cerchi e le righe del check-up, le righe dei toni, le note.
     * La freccia della chat e il salto no: sono pieni nell'accento, e il loro segno è {@code --on-accent}.
     */
    private static final List<String> CUT_SEVEN = List.of(".page-top-sign", ".page-top-plus", ".chat-top-list",
            ".checkin-today", ".checkin-snapshot", ".checkin-slot", ".checkin-history", ".checkin-trend",
            ".coach-tone", ".tone-what", ".conversation-row", ".chat-conversations", ".bubble-not-sent",
            ".memory-row", ".memory-sheet", ".bubble-link");

    /**
     * Il primo accento nudo, in qualunque dichiarazione e in ogni grafia: con gli spazi dentro alle
     * parentesi, e con un ripiego ({@code var(--accent, currentColor)}), che il browser legge come
     * l'accento pieno. La prima stesura vedeva solo {@code var(--accent)} (verifica delle prove, V9).
     * Il suo gemello da leggere no.
     */
    private static final Pattern BARE_ACCENT = Pattern.compile("(?<![-\\w])var\\(\\s*--accent\\s*[,)]");

    @Test
    @DisplayName("le righe e l'area del taglio 5 non hanno --accent nudo: il segno e' --accent-text")
    void cutFiveReadsInEveryPalette() throws IOException {
        List<String> rules = new ArrayList<>();
        for (String rule : rulesNaming(read(CSS))) {
            if (CUT_FIVE.stream().anyMatch(prefix -> rule.substring(0, rule.indexOf('{')).contains(prefix))) {
                rules.add(rule);
            }
        }
        assertThat(rules).as("le regole del taglio ci sono").isNotEmpty();
        for (String rule : rules) {
            assertThat(BARE_ACCENT.matcher(rule).find())
                    .as("un segno che con volt nel chiaro sparisce: " + rule).isFalse();
        }
        for (String seen : List.of(".job-state-running { color: var(--accent); }",
                ".history-tile svg.ico { color: var(--accent, currentColor) }",
                ".history-empty a { color: var( --accent ) }", ".x { border: 1px solid var(--accent,#fff) }")) {
            assertThat(BARE_ACCENT.matcher(seen).find()).as("e la guardia lo vede: " + seen).isTrue();
        }
        for (String passes : List.of(".job-state-running { color: var(--accent-text); }",
                ".x { color: var(--accent-2-text) }", ".x { background: var(--accent-soft) }")) {
            assertThat(BARE_ACCENT.matcher(passes).find()).as("e lascia passare il gemello: " + passes).isFalse();
        }
    }

    /**
     * <b>Il taglio 7 si legge in ogni tavolozza</b> (26/09): nessun segno in {@code --accent} nudo, e il
     * livello di mezzo del check-up scritto nell'accento da leggere - con volt nel chiaro il «3» scelto era
     * {@code #d7ff2e} su bianco (critica della pagina, E8), e il suo bordo e il suo fondo restano l'accento.
     */
    @Test
    @DisplayName("il taglio 7 non ha --accent nudo sui segni, e il «3» scelto del check-up si legge")
    void cutSevenReadsInEveryPalette() throws IOException {
        List<String> rules = new ArrayList<>();
        for (String sheet : List.of(read(CSS), read(CHECKIN))) {
            Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(sheet);
            while (rule.find()) {
                String selector = rule.group(1);
                if (CUT_SEVEN.stream().anyMatch(prefix -> Pattern.compile(Pattern.quote(prefix) + "[-\\w]*").matcher(selector).find())) {
                    rules.add(selector.strip() + " {" + rule.group(2) + "}");
                }
            }
        }
        assertThat(rules).as("le regole del taglio ci sono").hasSizeGreaterThan(20);
        for (String rule : rules) {
            assertThat(BARE_ACCENT.matcher(rule).find()).as("un segno che con volt nel chiaro sparisce: " + rule).isFalse();
        }

        assertThat(facesBeatingTheMiddle(read(CHECKIN))).as("regole che battono il «3» scelto").isEmpty();
    }

    /**
     * Il «3» scelto: ogni regola che colora il volto di una scelta fatta - con {@code input:checked +} o con
     * {@code :has(input:checked)} - e che lo batterebbe, per specificità o, a pari, per posizione. La cascata non
     * valuta un fratello né {@code :has()}, quindi si confrontano le regole; la specificità di {@code :has()} è
     * quella del suo argomento, come nel browser. Fino al 27/09 si guardavano solo le regole con la stringa
     * {@code :checked + .checkin-choice-face}: una con {@code :has()} passava senza essere vista (verifica delle
     * prove, V21).
     */
    static List<String> facesBeatingTheMiddle(String sheet) {
        String middle = ".checkin-scale .checkin-choice:nth-child(3) input:checked + .checkin-choice-face";
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(sheet.replaceAll("(?s)/\\*.*?\\*/", ""));
        List<String[]> faces = new ArrayList<>();
        int middleAt = -1;
        while (rule.find()) {
            String color = Cascade.declared(rule.group(2), "color");
            for (String selector : rule.group(1).split(",")) {
                String one = selector.strip().replaceAll("\\s+", " ");
                if (color == null || !one.matches(".*\\.checkin-choice-face$") || !one.contains(":checked")) {
                    continue;
                }
                if (one.equals(middle)) {
                    middleAt = faces.size();
                    assertThat(color).as("il livello di mezzo nell'accento da leggere").isEqualTo("var(--accent-text)");
                }
                faces.add(new String[] {one, color});
            }
        }
        assertThat(middleAt).as("la regola del livello di mezzo c'è").isNotNegative();
        int weight = Cascade.specificity(middle);
        List<String> beating = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            int other = Cascade.specificity(faces.get(i)[0]);
            if (i != middleAt && (other > weight || other == weight && i > middleAt)) {
                beating.add(faces.get(i)[0] + " { color: " + faces.get(i)[1] + " }");
            }
        }
        return beating;
    }

    @Test
    @DisplayName("la guardia del «3» vede una regola con :has() che lo batte, e lascia passare quella che perde")
    void theMiddleGuardSeesHas() throws IOException {
        String sheet = read(CHECKIN);
        // V21 com'era nella verifica: con :has() e una classe in meno pesa (0,4,1) e perde - nel browser il «3»
        // resta nell'accento da leggere (misurato il 27/09) - quindi la guardia la lascia passare.
        assertThat(facesBeatingTheMiddle(sheet
                + "\n.checkin-scale .checkin-choice:has(input:checked) .checkin-choice-face { color: var(--checkin-level); }"))
                .isEmpty();
        // Con un antenato in più pesa quanto lei e viene dopo: nel browser il «3» torna volt su bianco.
        assertThat(facesBeatingTheMiddle(sheet + "\n.checkin-dialog .checkin-scale .checkin-choice:has(input:checked)"
                + " .checkin-choice-face { color: var(--checkin-level); }")).hasSize(1);
        assertThat(facesBeatingTheMiddle(sheet + "\n.checkin-dialog .checkin-choice:nth-child(3) input:checked"
                + " + .checkin-choice-face { color: var(--accent); }")).hasSize(1);
    }

    /**
     * <b>Il foglio del check-up si legge in ogni tavolozza</b> (verifica delle prove del taglio 7, V18, 27/09): la
     * scansione del taglio lasciava fuori il foglio - {@code .checkin-dialog}, {@code .checkin-choice},
     * {@code .checkin-area-chip}, {@code .checkin-progress}, {@code .checkin-metric} - e un {@code --accent} nudo come
     * colore del testo della zona scelta dei DOMS passava. Qui il colore del testo, del riempimento e del tratto di
     * ogni regola che nomina il foglio: il bordo e il fondo restano l'accento, come deciso (E8).
     */
    @Test
    @DisplayName("il foglio del check-up: nessun testo in --accent nudo, in tutte e due i fogli di stile")
    void theCheckUpSheetReadsInEveryPalette() throws IOException {
        List<String> rules = sheetRules(read(CSS) + "\n" + read(CHECKIN));
        assertThat(rules).as("le regole del foglio ci sono").hasSizeGreaterThan(20);
        for (String rule : rules) {
            assertThat(bareInk(rule)).as("un testo che con volt nel chiaro sparisce: " + rule).isNull();
        }
        assertThat(bareInk(sheetRules(".checkin-area-chip input:checked + span { border-color: var(--accent);"
                + " color: var(--accent); }").get(0))).as("e la guardia lo vede").isEqualTo("color");
        assertThat(bareInk(sheetRules(".checkin-area-chip input:checked + span { border-color: var(--accent);"
                + " color: var(--accent-text); }").get(0))).as("e lascia passare il bordo").isNull();
    }

    private static final List<String> THE_SHEET = List.of(".checkin-dialog", ".checkin-choice", ".checkin-area-chip",
            ".checkin-progress", ".checkin-metric", ".checkin-scale", ".checkin-doms");

    private static List<String> sheetRules(String css) {
        List<String> rules = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css.replaceAll("(?s)/\\*.*?\\*/", ""));
        while (rule.find()) {
            String selector = rule.group(1);
            if (THE_SHEET.stream().anyMatch(prefix -> Pattern.compile(Pattern.quote(prefix) + "(?![-\\w])").matcher(selector).find())) {
                rules.add(selector.strip() + " {" + rule.group(2) + "}");
            }
        }
        return rules;
    }

    /** La prima proprietà di inchiostro (testo, riempimento, tratto) in {@code --accent} nudo, o null. */
    private static String bareInk(String rule) {
        String body = rule.substring(rule.indexOf('{') + 1, rule.lastIndexOf('}'));
        for (String property : List.of("color", "fill", "stroke", "-webkit-text-fill-color")) {
            String value = Cascade.declared(body, property);
            if (value != null && BARE_ACCENT.matcher(value).find()) {
                return property;
            }
        }
        return null;
    }

    /**
     * <b>La sagoma generica di una riga «Altro» dello storico è nell'accento da leggere</b> (verifica
     * delle prove, V13): per conto suo {@code .ico-training} prende il secondo accento, che con volt nel
     * chiaro è bianco su bianco, e la regola della riga lo copre. Tolto lo storico da quella regola, niente
     * andava rosso. Qui chi vince, per la sagoma vera dentro alla riga vera.
     */
    @Test
    @DisplayName("la sagoma generica di una riga dello storico e degli import vince con l'accento da leggere")
    void theGenericShapeOfAHistoryRowReads() throws IOException {
        Cascade css = Cascade.app();
        for (String[] row : new String[][] {{"li.record-tile.history-tile", "a.record-open", "span.record-ico.sport-ink"},
                {"li.record-tile.job-row", "a.record-open", "span.record-ico"}}) {
            List<Cascade.El> shape = Cascade.chain("html", "body", "main.app-shell", "ul.record-list", row[0],
                    row[1], row[2], "svg.ico.ico-training");
            Cascade.Winner colour = css.winner(shape, "color", Cascade.Context.PHONE);
            assertThat(colour.value()).as("%s: vince «%s»", row[0], colour.selector()).isEqualTo("var(--ico-tint)");
            Cascade.Winner tint = css.inherited(shape, "--ico-tint", Cascade.Context.PHONE);
            assertThat(tint.value()).as("%s: la tinta la da' «%s»", row[0], tint.selector()).isEqualTo("var(--accent-text)");
        }
    }

    /**
     * Un colore scritto a mano, in ogni grafia che un foglio di stile accetta: esadecimale,
     * {@code rgb()}, {@code hsl()} e i nomi. La prima stesura vedeva solo i primi due, e {@code color:
     * black} sulla pastiglia «Questa settimana» ridava il nero su nero con mono (verifica delle prove,
     * 26/09). Solo i valori di una dichiarazione, dopo i due punti: {@code .agenda-state-done} ha
     * «done» nel nome, non nel colore.
     */
    private static final Pattern BY_HAND = Pattern.compile(
            ":[^;{}]*(?:#[0-9a-fA-F]{3,8}\\b|\\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch)\\(|"
                    + "(?<![-\\w])(?:black|white|gr[ae]y|silver|red|green|blue|yellow|orange|pink|purple|"
                    + "cyan|magenta|teal|navy|maroon|olive|lime|aqua|fuchsia)(?![-\\w]))");

    /** Il secondo accento nudo, in qualunque dichiarazione; il suo gemello da leggere no. */
    private static final Pattern BARE_SECOND_ACCENT = Pattern.compile("(?<![-\\w])var\\(--accent-2\\)");

    @Test
    @DisplayName("nessun testo o segno delle righe nuove in --accent-2, e nessun colore scritto a mano")
    void theRowsUseTokensThatFollowThePalette() throws IOException {
        List<String> rules = new ArrayList<>();
        rules.addAll(rulesNaming(read(CSS)));
        rules.addAll(rulesNaming(read(CHECKIN)));
        assertThat(rules).as("le regole delle righe nuove ci sono").isNotEmpty();

        for (String rule : rules) {
            assertThat(BARE_SECOND_ACCENT.matcher(rule).find())
                    .as("un colore che con volt nel chiaro sparisce: " + rule)
                    .isFalse();
            assertThat(BY_HAND.matcher(withoutDataUris(body(rule))).find())
                    .as("un colore scritto a mano non segue ne' la tavolozza ne' il tema: " + rule)
                    .isFalse();
        }
    }

    /**
     * <b>La guardia prova anche se stessa</b> ({@code src/test/CLAUDE.md}): le grafie che promette
     * di vedere, e quelle che deve lasciar passare.
     */
    @Test
    @DisplayName("la guardia vede ogni grafia del secondo accento nudo, e lascia passare il suo gemello")
    void theGuardSeesEverySpelling() {
        String sheet = String.join("\n",
                ".event-row-edit { color: var(--accent-2); }",
                ".record-ico { --ico-tint: var(--accent-2); color: var(--ico-tint); }",
                ".record-ico-day { fill: var(--accent-2); }",
                ".week-event { background: var(--accent-2); }",
                ".week-day-event { border-color: color-mix(in srgb, var(--accent-2) 55%, transparent); }",
                ".agenda-month-cell > * > .ico { stroke:var(--accent-2) }",
                ".agenda-list .record-ico .ico { --ico-tint: var(--accent-2); }",
                ".event-row-kind { color: var(--accent-2-text); }",
                ".unrelated-event-row { color: var(--accent-2); }");
        List<String> rules = rulesNaming(sheet);
        assertThat(rules).as("le prime otto nominano un prefisso, l'ultima no").hasSize(8);
        for (String rule : rules.subList(0, 7)) {
            assertThat(BARE_SECOND_ACCENT.matcher(rule).find()).as(rule).isTrue();
        }
        assertThat(BARE_SECOND_ACCENT.matcher(rules.get(7)).find())
                .as("il gemello da leggere passa")
                .isFalse();
    }

    /** La guardia dei colori a mano vede ogni grafia, e lascia passare i gettoni. */
    @Test
    @DisplayName("la guardia vede un colore a mano in ogni grafia")
    void theGuardSeesEveryColourByHand() {
        for (String value : List.of("color: #12000a;", "color: black;", "background: white;",
                "color: hsl(0 0% 0%);", "border-color: rgba(0,0,0,.5);", "fill: grey;",
                "color: oklch(0.5 0.1 200);")) {
            assertThat(BY_HAND.matcher(value).find()).as(value).isTrue();
        }
        for (String value : List.of("color: var(--on-accent);", "color: var(--accent-text);",
                "background: color-mix(in srgb, var(--accent) 14%, var(--field));",
                "border-color: var(--line-soft);", "color: currentColor;", "background: transparent;")) {
            assertThat(BY_HAND.matcher(value).find()).as(value).isFalse();
        }
    }

    /**
     * <b>Il trascinamento segue la tavolozza</b> (verifica nel browser, 26/09): il giorno sotto il
     * dito e la seduta presa avevano {@code --tiffany} scritto nel foglio, e con pink il giorno di
     * oggi era rosa e quello d'arrivo azzurro. Non un gettone della tavolozza: il colore di un marchio.
     */
    @Test
    @DisplayName("il giorno d'arrivo e la seduta presa sono nell'accento, qualunque tavolozza")
    void theDragFollowsThePalette() throws IOException {
        String css = read(CSS);
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        List<String> drag = new ArrayList<>();
        while (rule.find()) {
            if (rule.group(1).contains(".agenda-day.is-target") || rule.group(1).contains(".agenda-item.is-dragging")
                    || rule.group(1).contains(".plan-row.is-target") || rule.group(1).contains(".plan-row.is-dragging")) {
                drag.add(rule.group(1).strip() + " {" + rule.group(2) + "}");
            }
        }
        assertThat(drag).as("le regole del trascinamento ci sono, dell'agenda e della libreria delle schede")
                .anyMatch(one -> one.contains(".agenda-"))
                .anyMatch(one -> one.contains(".plan-row.is-target"));
        for (String one : drag) {
            assertThat(one).as(one).doesNotContain("var(--tiffany").contains("var(--accent");
        }
    }

    /**
     * <b>Il pallino della carta scelta si vede anche con volt nel chiaro</b> (critica della pagina,
     * B4). {@code accent-color} disegna il radio scelto: con {@code --accent}, che per volt nel tema
     * chiaro resta {@code #d7ff2e}, era un giallo chiaro su bianco. {@code --accent-text} nel chiaro
     * si scurisce, come per ogni segno da leggere.
     */
    @Test
    @DisplayName("il radio delle carte di /plans/new è nell'accento da leggere")
    void theChoiceRadioIsReadable() throws IOException {
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(read(CSS));
        List<String> radios = new ArrayList<>();
        while (rule.find()) {
            if (rule.group(2).contains("accent-color") && rule.group(1).contains(".plan-create-choice")) {
                radios.add(rule.group(2));
            }
        }
        assertThat(radios).isNotEmpty().allMatch(body -> body.contains("accent-color: var(--accent-text)"));
    }

    /** Il corpo di una regola, cioè le dichiarazioni: il selettore non ha colori. */
    private static String body(String rule) {
        return rule.substring(rule.indexOf('{'));
    }

    /** Il foglio senza commenti: un commento che cita il difetto non e' il difetto. */
    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Ogni regola (selettore e corpo) il cui selettore nomina una classe con uno dei prefissi. */
    private static List<String> rulesNaming(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            String selector = rule.group(1);
            for (String name : NEW_ON_THE_HOME) {
                if (Pattern.compile(Pattern.quote(name) + "[-\\w]*").matcher(selector).find()) {
                    found.add(selector.strip() + " {" + rule.group(2) + "}");
                    break;
                }
            }
        }
        return found;
    }

    /**
     * Un'immagine in linea (un segno usato come maschera) porta colori suoi, {@code stroke='black'}: in una
     * maschera conta il solo canale alfa, il colore non e' mai quello che si vede - lo da' {@code currentColor}, che
     * segue tavolozza e tema. Non e' un colore scritto a mano, e la guardia non deve leggerlo come tale.
     */
    private static String withoutDataUris(String declarations) {
        return declarations.replaceAll("url\\((\"|')data:[^)]*\\1\\)", "url()");
    }
}
