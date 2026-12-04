package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.controller.CatalogSheetController;
import app.myono.dto.PlanExerciseView;
import app.myono.model.Role;
import app.myono.repository.RecentTrainingRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.CatalogSheet;
import app.myono.service.ExerciseCatalog;

/**
 * <b>Il catalogo con i filtri</b> (25/11, Luca sulla proposta: «Filtri adesso», e per il «+» che apre il catalogo «5
 * ok»). Il foglio reso dal suo controller, come lo manda il server: ogni esercizio con le sue voci per lo script, i più
 * usati dall'atleta in cima, le voci di ogni filtro nell'ordine del mock, le miniature che arrivano quando si vedono; e
 * la scheda, con i due lati del collegamento - il «+» e i cursori che lo aprono, il modulo e il campo che ricevono la
 * scelta - e il servizio che aggiunge gli esercizi scelti.
 */
class TheCatalogSheetTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    private static String sheet(String mode, Locale locale) {
        RecentTrainingRepository recent = mock(RecentTrainingRepository.class);
        when(recent.mostUsed(eq(ATHLETE), any())).thenReturn(List.of(BENCH, "uno_che_non_c_e"));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Ada", Role.USER));
        CatalogSheetController controller = new CatalogSheetController(new CatalogSheet(CATALOG, recent, new app.myono.service.GymCandidates(CATALOG)), currentUser);
        ExtendedModelMap model = new ExtendedModelMap();
        String view = controller.sheet(mode, model);
        return TemplatePages.view(view, new HashMap<>(model), locale);
    }

    @Test
    @DisplayName("ogni esercizio non ritirato è una riga con le sue voci, e i più usati dall'atleta sono in cima")
    void everyExerciseIsARowWithItsEntries() {
        String page = sheet("tanti", Locale.ITALIAN);
        long rows = CATALOG.all().stream().filter(exercise -> !exercise.retired()).count();
        assertThat(page.split("class=\"plan-create-choice-card catalog-row\"", -1)).hasSize((int) rows + 1);
        String first = TemplatePages.element(page, "class=\"plan-create-choice-card catalog-row\"");
        assertThat(first).as("la panca, la più fatta, prima di tutti")
                .contains("value=\"" + BENCH + "\"")
                .contains("data-zones=\"CHEST\"").contains("data-tool=\"BARBELL\"").contains("data-kind=\"COMPOUND\"")
                .contains("data-keys=\"panca piana con bilanciere|")
                .contains("<span>Bilanciere</span><span>Petto</span>")
                .contains("type=\"checkbox\"").contains("loading=\"lazy\"");
        String ring = TemplatePages.element(page, "value=\"ring-row\"");
        assertThat(TemplatePages.element(page, "data-tool=\"RINGS\"")).isNotEmpty();
        assertThat(ring).isNotEmpty();
    }

    @Test
    @DisplayName("le voci dei filtri sono quelle del mock, in quell'ordine, chiuse finché non si tocca la pastiglia")
    void theEntriesAreTheMocks() {
        String page = sheet("tanti", Locale.ITALIAN);
        String tools = TemplatePages.element(page, "data-catalog-panel=\"tool\"");
        assertThat(tools).contains("hidden");
        assertThat(names(tools)).containsExactly("Corpo libero", "Bilanciere", "Manubri", "Kettlebell", "Cavi",
                "Macchine", "Anelli", "Elastici", "Slitta", "Corda", "Sandbag", "Palla medica", "Fitball", "Altro");
        assertThat(names(TemplatePages.element(page, "data-catalog-panel=\"zone\""))).containsExactly("Petto",
                "Schiena", "Spalle", "Braccia", "Gambe", "Glutei", "Addome");
        assertThat(names(TemplatePages.element(page, "data-catalog-panel=\"kind\""))).containsExactly("Multiarticolari",
                "Isolamento", "Esplosivi", "Core", "Cardio", "Trasporti");
        assertThat(page).as("niente Disciplina: aspetta la revisione di Davide").doesNotContain("data-catalog-filter=\"sport\"")
                .contains("data-count-many=\"%N% esercizi · i più usati prima\"")
                .contains("data-many=\"Aggiungi %N% esercizi\"")
                .contains("data-catalog-chip-template");
    }

    @Test
    @DisplayName("per un nome solo i pallini e «Scegli»; in inglese le parole inglesi")
    void oneNameIsARadio() {
        String one = sheet("uno", Locale.ITALIAN);
        assertThat(TemplatePages.element(one, "class=\"plan-create-choice-card catalog-row\"")).contains("type=\"radio\"");
        assertThat(one).contains(">Scegli</button>").doesNotContain("data-many=");
        String english = sheet("tanti", Locale.ENGLISH);
        assertThat(english).contains(">Machines<").contains(">Isolation<").contains("Search by name, in Italian too");
    }

    @Test
    @DisplayName("dopo un'aggiunta dal catalogo la pagina va alla prima carta nuova: i due script si parlano")
    void theNewCardsAreShown() throws Exception {
        // Revisione della PR #210: il click del «+» si ferma in catalogo.js, e il segno di app.js non partiva più. Un legame
        // fra due file si prova sui due lati: chi segna, e chi lo definisce e conta le carte nuove.
        String catalog = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/catalogo.js"));
        String app = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"));
        assertThat(catalog).contains("window.myonoSegnaNuoveCarte(modulo, scelte.length)");
        assertThat(app).contains("window.myonoSegnaNuoveCarte = function (modulo, quante)")
                .contains("carte[Math.max(0, carte.length - quante)]");
    }

    private static List<String> names(String panel) {
        return java.util.regex.Pattern.compile("class=\"catalog-entry-name\">([^<]+)<").matcher(panel).results()
                .map(match -> match.group(1)).toList();
    }

    /**
     * Dal 04/12 (DA-FARE §120) la scheda salvata è la bozza della creazione: il «+» manda le scelte alle carte
     * (data-catalog-cards), come in creazione, e i cursori accanto al nome al campo accanto (data-catalog-for vuoto).
     */
    @Test
    @DisplayName("la scheda: il «+» e i cursori aprono il foglio, e quello che riceve la scelta è nella pagina")
    void theScheduleOpensItAndReceivesTheChoice() {
        PlanExerciseView bench = new PlanExerciseView(UUID.randomUUID(), "Panca piana con bilanciere", null,
                List.of(GymPages.serie(1, "8", "80", 90)), BENCH);
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.scheda("Spinta", bench), null));
        String draft = TemplatePages.element(page, "id=\"palestra\"").replaceAll("(?s)<template.*?</template>", "");
        int at = draft.indexOf("data-plan-create-add-exercise");
        assertThat(at).isPositive();
        String add = draft.substring(draft.lastIndexOf("<button", at), draft.indexOf(">", at));
        assertThat(add).contains("data-catalog-cards").contains("data-catalog-open=\"/esercizi/scegli?modo=tanti\"");
        String browse = TemplatePages.element(draft, "class=\"orb-x catalog-browse\"");
        assertThat(browse).contains("data-catalog-open=\"/esercizi/scegli?modo=uno\"").contains("data-catalog-for=\"\"")
                .contains("aria-label=\"Sfoglia il catalogo con i filtri\"");
        assertThat(TemplatePages.element(draft, "class=\"catalog-browse-row\"")).as("il campo accanto, che riceve la scelta")
                .contains("data-catalog-field").contains("data-catalog-id");
    }
}
