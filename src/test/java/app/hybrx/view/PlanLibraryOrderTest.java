package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'ordine della libreria delle schede lo decide l'atleta.
 *
 * <p>Segnalato con la lista aperta: <i>"metti tasto per spostare le schede anche qua, mi urta avere
 * ordine sballato delle lettere"</i>. Erano ordinate per ultima modifica - che e' l'ordine in cui le
 * cose sono state toccate, non un ordine che qualcuno abbia scelto - quindi A-Forza, B-Metabolico e
 * C-Ipertrofia uscivano C, A, B. Le lettere stanno in quei nomi proprio perche' la sequenza vuole
 * dire qualcosa.
 *
 * <p>Una colonna e non un ordinamento per nome: l'alfabeto sistemerebbe queste tre e nient'altro -
 * una scheda chiamata "Gambe" viene dopo "Petto" per chi la usa e prima nell'alfabeto - e
 * rimetterebbe l'ordine fuori dalle mani dell'atleta, che e' da dove e' appena uscito.
 */
class PlanLibraryOrderTest {

    private static final Path LIST = Path.of("src/main/resources/templates/plan/list.html");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V68__training_plan_order.sql");
    private static final Path REPOSITORY =
            Path.of("src/main/java/app/hybrx/repository/TrainingPlanRepository.java");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingPlanService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * La posizione decide, l'ultima modifica fa da spareggio.
     *
     * <p>Che e' cio' che tiene una scheda appena creata - posizione zero, non ancora messa da
     * nessuna parte - in cima dove le schede nuove sono sempre state.
     */
    @Test
    @DisplayName("la libreria si legge per posizione, e poi per ultima modifica")
    void theLibraryIsReadInOrder() throws IOException {
        assertThat(read(REPOSITORY))
                .contains("findByUserIdOrderByPositionAscUpdatedAtDesc")
                .as("nessuna lettura resta sull'ordine vecchio")
                .doesNotContain("findByUserIdOrderByUpdatedAtDesc");
        assertThat(read(SERVICE)).doesNotContain("findByUserIdOrderByUpdatedAtDesc");
    }

    /**
     * E le posizioni partono da quello che la lista sta gia' mostrando.
     *
     * <p>Senza il riempimento, il giorno del rilascio ogni scheda varrebbe zero e la libreria si
     * riordinerebbe da sola sotto gli occhi di chi la apre - che e' lo stesso disturbo, una volta
     * sola e senza nemmeno un bottone da premere.
     */
    @Test
    @DisplayName("le posizioni partono dall'ordine che la lista mostrava")
    void positionsAreBackfilled() throws IOException {
        String migration = read(MIGRATION);

        assertThat(migration).contains("ADD COLUMN position SMALLINT NOT NULL DEFAULT 0");
        assertThat(migration)
                .as("numerate per atleta, nell'ordine in cui erano gia' disegnate")
                .contains("ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY updated_at DESC)");
        assertThat(migration).contains("CREATE INDEX idx_training_plans_user_position");
    }

    /**
     * Le stesse due frecce degli esercizi, un livello piu' in su, e la direzione come parametro.
     *
     * <p>"Su" e "giu'" sono cio' che il pollice preme; una posizione assoluta sarebbe un numero che
     * puo' arrivare sbagliato, e due pressioni ravvicinate si sovrascriverebbero invece di sommarsi.
     */
    @Test
    @DisplayName("ogni scheda porta le frecce, tranne dove punterebbero fuori dalla lista")
    void everyRowCanMove() throws IOException {
        String list = read(LIST);

        assertThat(list).contains("th:action=\"@{'/plans/' + ${plan.id()} + '/move'}\"");
        assertThat(list)
                .contains("<input type=\"hidden\" name=\"direction\" value=\"up\">")
                .contains("<input type=\"hidden\" name=\"direction\" value=\"down\">");
        assertThat(list)
                .as("la freccia che punta fuori dalla lista non viene disegnata")
                .contains("th:if=\"${!first}\"")
                .contains("th:if=\"${!last}\"");
        assertThat(list)
                .as("con una scheda sola non c'e' niente da riordinare, e con il filtro di uno sport nemmeno (V149); dal 12/10 le"
                        + " frecce solo in una carta con due schede o piu'")
                .contains("ordering=${plans.size() > 1}")
                .contains("${ordering and group.plans().size() > 1}")
                .contains("th:if=\"${movable}\"");

        assertThat(read(CONTROLLER)).contains("@PostMapping(\"/plans/{planId}/move\")");
    }

    /**
     * Il primo spostamento scrive le posizioni di tutta la libreria.
     *
     * <p>Perche' fino ad allora possono valere tutte zero - una scheda creata dopo V68 non e' mai
     * stata messa da nessuna parte - e scambiare due zeri e' uno spostamento che non sposta: si preme
     * la freccia e la pagina torna identica.
     */
    @Test
    @DisplayName("scambia due posizioni, dopo averle scritte tutte")
    void movingWritesTheWholeLibrary() throws IOException {
        String service = read(SERVICE);

        assertThat(service).contains("public void movePlan(UUID userId, UUID planId, boolean up)");
        assertThat(service)
                .as("numerate nell'ordine in cui erano gia' lette, prima dello scambio")
                .contains("library.get(at).setPosition((short) (at + 1));");
        assertThat(service.indexOf("library.get(at).setPosition((short) (at + 1));"))
                .isLessThan(service.indexOf("moving.setPosition(other.getPosition());"));
    }

    /**
     * La stessa presa della programmazione settimanale, chiesta per nome.
     *
     * <p><i>"La sezione schede deve avere icona per spostare le schede uguale a quella nella
     * programmazione settimanale."</i> Stesso disegno e stessa regola, non una seconda copia degli
     * stessi undici valori. La presa della settimana proposta e' andata il 09/10 (L7): la regola e'
     * rimasta della libreria sola, e una sola.
     */
    @Test
    @DisplayName("la presa e' la stessa dell'agenda, e trascina tutta la riga")
    void theGripIsTheOneFromTheWeek() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));
        String js = read(Path.of("src/main/resources/static/js/app.js"));

        // La coppia era con l'agenda, poi con la settimana proposta (andata il 09/10, L7). Quello che
        // questa prova tiene fermo non e' con CHI sta in coppia: e' che non ci sia una seconda copia degli
        // stessi undici valori.
        String rules = css.replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(rules.split("\\n\\.plan-grip \\{", -1).length - 1)
                .as("una regola sola per la presa").isEqualTo(1);
        assertThat(rules).contains(".plan-grip::before { content: \"\\28FF\"; }")
                .doesNotContain("proposal-grip");
        assertThat(read(LIST)).as("la presa e' la sagoma dello sport (mock A dell'08/10)")
                .contains("th:classappend=\"${sportFilter == null} ? 'plan-grip'\"");

        assertThat(js).contains("event.target.closest('.plan-grip')");
        assertThat(js)
                .as("sopra la meta' del vicino va prima, sotto va dopo: senza questo l'ultima riga"
                        + " non si raggiunge")
                .contains("var before = event.clientY < box.top + box.height / 2;");
    }

    /**
     * Il trascinamento non spedisce: rinumera i campi e scopre la barra del salva, come la settimana.
     *
     * <p>E le frecce vengono nascoste da app.js e non dal foglio di stile, per la stessa ragione
     * dello spostamento a mano sotto la settimana proposta: senza script non c'e' nemmeno il
     * trascinamento, e nasconderle nel CSS non lascerebbe niente.
     */
    @Test
    @DisplayName("un post solo porta tutta la libreria, e le frecce restano per chi non ha script")
    void oneSaveCarriesTheWholeLibrary() throws IOException {
        String js = read(Path.of("src/main/resources/static/js/app.js"));

        assertThat(read(LIST))
                .contains("th:name=\"'place-' + ${plan.id()}\"")
                .contains("~{fragments/save-bar :: floating('plan-order')}");
        assertThat(read(CONTROLLER)).contains("@PostMapping(\"/plans/order\")");
        assertThat(read(SERVICE)).contains("public void reorder(UUID userId, Map<UUID, Integer> places)");

        assertThat(js)
                .as("le frecce le nasconde lo script, non il foglio di stile")
                .contains("library.querySelectorAll('.plan-move').forEach(function (arrows) {");
    }

    /**
     * <b>La riga ha i suoi due gesti e basta</b>: toccarla apre la scheda, «Esegui» la esegue. Niente
     * «Modifica», niente elimina, niente anteprime degli esercizi (<i>"togli le anteprime degli
     * esercizi"</i>). Dal 26/09 è una riga di elenco ({@code li.record-tile}) invece di una carta
     * con il collegamento a velo: la pagina resa, il velo che non c'è e «Esegui» fuori dal
     * collegamento li prova {@code TheLibraryRowsTest}.
     */
    @Test
    @DisplayName("la riga ha il collegamento ed «Esegui» a parte, senza modifica, elimina o anteprime")
    void previewCardHasOnlyThePrimaryActions() throws IOException {
        String list = read(LIST);

        assertThat(list)
                .contains("class=\"record-list plan-cards\"")
                .contains("class=\"record-tile plan-row plan-card-row\"")
                .contains("class=\"plan-row-run\"")
                .contains("class=\"btn btn-primary plan-row-go\"")
                .contains("fragments/plan-blocks :: scheduleLine(${plan})")
                .doesNotContain("class=\"plan-card-delete\"");
        assertThat(read(Path.of("src/main/resources/templates/fragments/plan-blocks.html")))
                .as("di una scheda vuota la riga dice cosa fare, ed e' il perche' di «Esegui» spento: la riga piccola e'"
                        + " il frammento che la libreria e i piani di schede scrivono uguale")
                .contains("#{plan.card.emptyHint}");
        assertThat(list.replaceAll("(?s)<!--.*?-->", ""))
                .as("i primi tre nomi degli esercizi non ci sono piu': su una riga larga quanto un"
                        + " telefono uscivano tutti troncati")
                .doesNotContain("plan-card-preview");
    }

    @Test
    @DisplayName("il riordino trascinando resta disponibile nella nuova card")
    void redesignedCardKeepsDragReordering() throws IOException {
        String list = read(LIST);
        String js = read(Path.of("src/main/resources/static/js/app.js"));

        assertThat(list)
                .contains("th:classappend=\"${sportFilter == null} ? 'plan-grip'\"")
                .contains("class=\"plan-place-field\" form=\"plan-order\"");
        assertThat(js)
                .contains("event.target.closest('.plan-grip')")
                .contains("grip.closest('.plan-card-row')")
                .contains("renumber();");
    }

    /**
     * <b>Le frecce di chi non ha lo script stanno dove sta la presa che sostituiscono</b>: a
     * sinistra, e con loro la presa non si disegna. La riga non si impila piu' (il blocco a 520
     * punti se n'e' andato con la carta, 26/09), quindi le frecce non hanno una riga da cui
     * staccarsi: la garanzia di prima - una freccia accanto alla scheda che sposta - resta.
     */
    @Test
    @DisplayName("senza script le frecce prendono il posto della presa, accanto al nome")
    void theArrowsStayWithTheirSchedule() throws IOException {
        String css = read(Path.of("src/main/resources/static/css/app.css"));

        assertThat(css)
                .contains(".plan-row > .plan-move { order: -1;")
                .contains(".plan-row:has(> .plan-move:not([hidden])) > .plan-grip { display: none; }");
    }
}
