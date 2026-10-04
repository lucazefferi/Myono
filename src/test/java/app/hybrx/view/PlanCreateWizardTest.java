package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlanCreateWizardTest {

    private static final Path LIST = Path.of("src/main/resources/templates/plan/list.html");
    private static final Path WIZARD = Path.of("src/main/resources/templates/plan/new.html");
    /* I due passi che possono arrivare gia' compilati vivono in un frammento: la pagina li include
       vuoti, una proposta di Hybrx li rimpiazza pieni. Vedi PlanFromHybrxTest. */
    private static final Path STEPS =
            Path.of("src/main/resources/templates/fragments/plan-create.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path MESSAGES =
            Path.of("src/main/resources/messages_it.properties");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingPlanService.java");

    /**
     * Il markup senza i suoi commenti.
     *
     * <p>Una verifica di assenza inciampa sul commento che SPIEGA l'assenza: e' la trappola scritta
     * in CLAUDE.md, e qui il commento sopra i campi nomina proprio i segnaposto per dire perche'
     * non ci sono.
     */
    private static String withoutMarkupComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("crea una nuova scheda apre il wizard")
    void libraryStartsTheWizard() throws IOException {
        assertThat(read(LIST))
                .contains("class=\"plan-new plan-new-link\"")
                .contains("th:href=\"@{/plans/new}\"");
    }

    /**
     * <b>Due passi: come la vuoi fare, e la scheda.</b> Erano tre, e quello di mezzo chiedeva una
     * riga di testo — <i>"step due e tre li unirei insieme, inutile avere una schermata intera solo
     * per il titolo"</i>. Il nome adesso è il primo campo della schermata degli esercizi, dove si
     * vede mentre li si scrive invece che su una schermata già lasciata.
     *
     * <p>Dal 04/10 la strada di Hybrx ha in mezzo i due passi del builder (i giorni, l'obiettivo), che
     * hanno un nome e non un numero: la scheda scritta a mano li salta, e resta di due.
     */
    @Test
    @DisplayName("la scheda scritta a mano ha due passi: la scelta, e la scheda con dentro il nome")
    void theWizardHasTwoSteps() throws IOException {
        assertThat(read(WIZARD))
                .contains("data-plan-create-step=\"1\"")
                .doesNotContain("data-plan-create-step=\"2\"");
        assertThat(read(STEPS))
                .contains("data-plan-create-step=\"2\"")
                .as("il passo del solo nome non c'e' piu'")
                .doesNotContain("data-plan-create-step=\"3\"");

        // Il nome e gli esercizi nella stessa schermata: il campo sta dentro al passo che li fa,
        // e non in uno suo. Ristretto al passo perche' "name" da solo si trova ovunque.
        String passo = read(STEPS);
        passo = passo.substring(passo.indexOf("data-plan-create-step=\"2\""));
        assertThat(passo)
                .contains("name=\"name\"")
                .contains("data-plan-create-exercise-list");
    }

    /**
     * <b>Sotto ogni esercizio, prima di confermare, c'è scritto che il carico può aspettare.</b>
     * <i>"Reminder sotto ogni esercizio prima di confermare scheda: «puoi inserire il carico ora
     * oppure la prima volta che la esegui»."</i>
     *
     * <p>La scatola dei chili è vuota e non dice perché: su una proposta di Hybrx è vuota di
     * proposito — nessuno sa quanto solleva questo atleta — e su una scheda scritta a mano è vuota
     * perché il carico della prima volta spesso si scopre sotto il bilanciere. In tutti e due i
     * casi si legge come una cosa lasciata a metà.
     *
     * <p><b>Anche nello stampo</b>, che è la parte che si dimentica: un esercizio aggiunto a mano
     * nasce da lì, e senza la riga sarebbe l'unico della scheda a non averla — una differenza che
     * non si vede finché non si preme «aggiungi esercizio».
     */
    @Test
    @DisplayName("ogni esercizio dice che il carico si puo' mettere anche dopo")
    void everyExerciseSaysTheLoadCanWait() throws IOException {
        String html = read(STEPS);

        // Due volte: la carta viva e lo stampo che lo script clona.
        assertThat(withoutMarkupComments(html).split("plan-create-load-later", -1).length - 1)
                .as("la carta dell'esercizio e lo stampo, tutti e due")
                .isEqualTo(2);

        String stampo = html.substring(html.indexOf("<template data-plan-create-exercise-template>"));
        assertThat(withoutMarkupComments(stampo))
                .as("un esercizio aggiunto a mano ha la stessa riga")
                .contains("plan-create-load-later");

        assertThat(read(MESSAGES))
                .as("e la frase dice le due strade, non una sola")
                .contains("plan.createWizard.loadLater=Il carico puoi metterlo ora, "
                        + "oppure la prima volta che esegui la scheda.");
    }

    @Test
    @DisplayName("la progress bar riusa quella di aggiungi esercizio")
    void progressUsesTheExistingAddExerciseComponent() throws IOException {
        String html = read(WIZARD);
        String css = read(CSS);

        assertThat(html)
                .contains("class=\"plan-add-progress plan-create-progress\"")
                .contains("class=\"plan-add-progress-dot\"");
        // Un valore per tappa, e le tappe sono DUE: la barra dice "a che punto sono", quindi il
        // numero di valori e quello dei passi sono la stessa cosa e non due cose da tenere in pari
        // a mano. Era tre, e unendo il nome agli esercizi sono diventate due.
        assertThat(css)
                .contains(".plan-create-progress.plan-add-progress")
                .contains("--plan-add-progress: 50%;")
                .contains("--plan-add-progress: 100%;")
                .as("la terza tappa non c'e' piu'")
                .doesNotContain("--plan-add-progress: 66%;")
                .doesNotContain(".plan-create-progress::before");

        // La strada di Hybrx ne ha quattro (04/10), con la stessa barra: un quarto per tappa, e il nome
        // di ogni tappa, come nelle altre - Luca: «la progress bar deve essere coerente con la progress bar
        // presente già nell'app». Il mock nascondeva i nomi delle tappe non in corso.
        String plain = css.replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(plain)
                .contains("--plan-add-progress: 25%;")
                .contains("--plan-add-progress: 75%;");
        java.util.regex.Matcher rule = java.util.regex.Pattern.compile("([^{}]*plan-add-progress-label[^{}]*)\\{([^{}]*)\\}")
                .matcher(plain);
        while (rule.find()) {
            assertThat(rule.group(2)).as("nessuna regola nasconde il nome di una tappa: " + rule.group(1).strip())
                    .doesNotContainPattern("display:\\s*none");
        }
        assertThat(html).contains("th:text=\"#{plan.brief.stepDays}\"").contains("th:text=\"#{plan.brief.stepGoal}\"");
    }

    @Test
    @DisplayName("ogni esercizio e' una card espandibile con nome e numero serie nel sommario")
    void exercisesAreFoldableCards() throws IOException {
        String html = read(STEPS);
        String script = read(JS);

        assertThat(html)
                .contains("<details class=\"plan-create-exercise-card\"")
                .contains("<summary class=\"plan-create-exercise-summary\">")
                .contains("data-plan-create-summary-name")
                .contains("data-plan-create-summary-sets");
        assertThat(script)
                .contains("exercise.addEventListener('toggle'")
                .contains("other.open = false")
                .contains("updateSummary(form, exercise)");
    }

    @Test
    @DisplayName("nome note kg e recupero restano nello stesso esercizio")
    void exerciseCardContainsWholeConfiguration() throws IOException {
        String html = read(STEPS);

        // I nomi li compone il ciclo, perche' gli esercizi possono essere quelli che Hybrx propone
        // e non piu' uno solo. Che poi escano davvero come exercises[0].sets[0].reps lo verifica
        // PlanFromHybrxTest, rendendo: una stringa concatenata storta si vede solo disegnandola.
        assertThat(html)
                .contains("'exercises[' + ${exRow.index} + '].name'")
                .contains("'exercises[' + ${exRow.index} + '].notes'")
                .as("il prefisso di una serie lo compone la riga, i tre campi lo completano")
                .contains("'exercises[' + ${exRow.index} + '].sets['")
                .contains("+ ${setRow.index} + '].'")
                .contains("${prefix} + 'reps'")
                .contains("${prefix} + 'weightKg'")
                .contains("${prefix} + 'restSeconds'")
                .contains("data-plan-create-add-set")
                .contains("data-plan-create-add-exercise");
    }

    @Test
    @DisplayName("le serie non hanno una colonna numero")
    void setRowsHaveNoNumberColumn() throws IOException {
        String html = read(STEPS);
        String script = read(JS);
        String css = read(CSS);

        assertThat(html).doesNotContain("plan-create-set-number");
        assertThat(script).doesNotContain("data-plan-create-set-number");
        assertThat(css).doesNotContain(".plan-create-set-number");
    }

    @Test
    @DisplayName("la X delle serie e' la stessa X del menu laterale")
    void removeSetUsesTheSharedPlainX() throws IOException {
        String html = read(STEPS);

        assertThat(html)
                .contains("class=\"orb-x plan-create-remove-set\"")
                .contains("icon('remove')");
    }

    @Test
    @DisplayName("rimuovi esercizio usa lo stile elimina dell'ultima sessione senza icona cestino")
    void removeExerciseUsesDashboardDeleteStyleWithoutTrashIcon() throws IOException {
        String html = read(STEPS);
        String css = read(CSS);

        assertThat(html)
                .contains("class=\"badge-delete plan-create-remove-exercise\"")
                .doesNotContain("icon('trash')")
                .doesNotContain("icon(\"trash\")");
        assertThat(css)
                .contains("button.plan-create-remove-exercise.badge-delete")
                .contains("width: 100%;");
    }

    /**
     * I tre valori stanno su una riga sola, e ognuno dice il proprio nome.
     *
     * <p>Il suffisso stava <b>dentro</b> alla pastiglia, e per questo tre campi in fila non ci
     * stavano: su una colonna da 390 restavano ottantotto pixel a pastiglia e quaranta se li
     * prendeva l'etichetta, quindi le ripetizioni si prendevano una riga tutta loro e carico e
     * recupero stavano sotto. Poi l'etichetta è passata sopra al campo, e adesso è una didascalia
     * <b>sotto</b> al valore, dentro a una scatola: <i>"in visualizza e crea esercizi le input
     * devono avere questa forma"</i>, cioè quella della seduta.
     *
     * <p>La prova guarda la <b>proprietà</b> e non i nomi vecchi: tre scatole che si dividono la
     * riga in parti uguali, ognuna con il proprio nome scritto, e quel nome mai affidato a un
     * segnaposto — che è la cosa che verrebbe rimessa per prima da chi non sa perché se n'è andata,
     * e che sparisce appena il campo ha un valore. Qui il valore arriva scritto dalla proposta di
     * Hybrx, quindi sparirebbe subito.
     */
    @Test
    @DisplayName("tre scatole in fila, ognuna col suo nome sotto e non nel segnaposto")
    void theThreeSetFieldsSitInOneRowEachNamed() throws IOException {
        String html = read(STEPS);
        String css = read(CSS);

        assertThat(html)
                .as("le scatole della seduta, non una copia con un altro nome")
                .contains("class=\"set-field\"")
                .contains("<span class=\"set-field-name\" th:text=\"#{plan.field.restShort}\"");

        // Il nome del campo non e' un segnaposto: su una proposta i campi arrivano pieni.
        assertThat(withoutMarkupComments(html))
                .doesNotContain("placeholder=#{plan.field.reps}")
                .doesNotContain("placeholder=#{plan.field.weight}")
                .doesNotContain("placeholder=#{plan.field.rest}");

        // La fila e' una flex, e le tre parti uguali le fa .set-field con flex: 1 1 0.
        int regola = css.indexOf(".plan-create-set-fields {");
        assertThat(regola).isGreaterThan(0);
        assertThat(css.substring(regola, css.indexOf('}', regola)))
                .as("una fila, non una griglia di colonne di misure diverse")
                .contains("display: flex");
        int scatola = css.indexOf(".set-field {");
        assertThat(css.substring(scatola, css.indexOf('}', scatola)))
                .as("flex: 1 1 0 con min-width: 0 e' quello che le rende uguali")
                .contains("flex: 1 1 0")
                .contains("min-width: 0");

        // I commenti si tolgono: quello sopra la regola SPIEGA che il suffisso stava dentro, quindi
        // lo nomina. E' la trappola scritta in CLAUDE.md, e morde sulle verifiche di assenza.
        assertThat(css.replaceAll("(?s)/\\*.*?\\*/", ""))
                .as("il suffisso dentro la pastiglia non c'e' piu'")
                .doesNotContain("plan-create-set-unit");
    }

    /**
     * <b>La terza strada, la foto, la mostra lo script quando la si sceglie</b> (taglio 4a, 26/09).
     * Il pannello {@code #foto} sta FUORI dal modulo della creazione - un {@code <form>} dentro a un
     * {@code <form>} il browser lo butta - quindi {@code showTheWay} lo cerca nel documento e non nel
     * modulo: cercato in {@code form} non lo troverebbe mai, e la foto resterebbe sempre visibile o
     * sempre nascosta. Con la foto scelta si nascondono «Avanti», le domande di Hybrx e la barra dei
     * passi, che parlerebbe di un passo 2 che non arriva.
     */
    @Test
    @DisplayName("lo script mostra il pannello della foto, cercandolo nel documento")
    void theScriptShowsThePhotoWay() throws IOException {
        assertThat(knowsThePhoto(showTheWay(read(JS)))).isTrue();
    }

    @Test
    @DisplayName("la guardia non passa sullo script di prima, che conosceva due strade")
    void theGuardSeesTheTwoWayScript() {
        String before = String.join("\n",
                "function showTheWay(form) {",
                "    var hybrx = form.querySelector('[data-plan-create-hybrx]');",
                "    var ownNav = form.querySelector('[data-plan-create-own-nav]');",
                "    var wantsHybrx = chosenWay(form) === 'hybrx';",
                "    if (hybrx) hybrx.hidden = !wantsHybrx;",
                "    if (ownNav) ownNav.hidden = wantsHybrx;",
                "  }");
        assertThat(knowsThePhoto(before)).isFalse();
        String inTheForm = before.replace("var wantsHybrx",
                "var photo = form.querySelector('[data-plan-create-photo]'); if (photo) photo.hidden = chosenWay(form) !== 'photo';\n    var wantsHybrx");
        assertThat(knowsThePhoto(inTheForm)).as("cercato nel modulo non lo trova").isFalse();

        String now = String.join("\n",
                "function showTheWay(form) {",
                "    var progress = form.querySelector('[data-plan-create-progress]');",
                "    var photo = document.querySelector('[data-plan-create-photo]');",
                "    var way = chosenWay(form);",
                "    if (progress) progress.hidden = way === 'photo';",
                "    if (photo) photo.hidden = way !== 'photo';",
                "  }");
        assertThat(knowsThePhoto(now)).isTrue();
        assertThat(knowsThePhoto(now.replace("    if (photo) photo.hidden = way !== 'photo';\n", "")))
                .as("senza la riga della foto, con quella della barra dei passi").isFalse();
        assertThat(knowsThePhoto(now.replace("photo.hidden = way !== 'photo'", "photo.hidden = way === 'photo'")))
                .as("con la riga rovesciata").isFalse();
    }

    private static boolean knowsThePhoto(String function) {
        String code = function.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        // La variabile del pannello, e nessun'altra: «progress.hidden = way === 'photo'» (la barra dei
        // passi) soddisfaceva la forma larga di prima, e la riga della foto si poteva togliere o
        // rovesciare restando verde (verifica delle prove del taglio 4a, 26/09, V32).
        return code.matches("(?s).*\\bvar photo\\s*=\\s*document\\.querySelector\\('\\[data-plan-create-photo\\]'\\).*")
                && code.matches("(?s).*\\bphoto\\.hidden\\s*=\\s*way\\s*!==\\s*'photo'.*")
                && !code.contains("form.querySelector('[data-plan-create-photo]')");
    }

    /** Il corpo di showTheWay, dalla sua riga alla graffa che la chiude. */
    private static String showTheWay(String js) {
        int start = js.indexOf("function showTheWay(form) {");
        assertThat(start).isPositive();
        int depth = 0;
        for (int i = js.indexOf('{', start); i < js.length(); i++) {
            if (js.charAt(i) == '{') {
                depth++;
            } else if (js.charAt(i) == '}' && --depth == 0) {
                return js.substring(start, i + 1);
            }
        }
        return js.substring(start);
    }

    @Test
    @DisplayName("il backend riceve il form annidato dell'editor")
    void finalSubmitUsesNestedPlanForm() throws IOException {
        String controller = read(CONTROLLER);
        String service = read(SERVICE);

        assertThat(controller)
                .contains("@ModelAttribute PlanSaveForm form")
                .contains("plans.createStarted(userId, form)");
        assertThat(service)
                .as("le ripetizioni si salvano: sono la meta' utile di una proposta di Hybrx")
                .contains("clean(set.getReps(), null, TextLimits.SET_REPS)")
                .contains("SetFields.weightKg(set.getWeightKg())")
                .contains("SetFields.restSeconds(set.getRestSeconds())")
                .contains("clean(row.getNotes(), null, TextLimits.EXERCISE_NOTES)");
    }
}
