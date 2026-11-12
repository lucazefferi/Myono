package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * <b>La carta del giorno sulla home e' il pannello della seduta</b> (06/10).
 *
 * <p>Luca, con la piega della palestra di oggi aperta: <i>«voglio vedere che scheda ho oggi al massimo un collegamenti per
 * andare alle altre schede e un bottone per raggiungere lo storico»</i>; sui mock, <i>«Fai un mix del 3 e due usa bento box
 * del tre e esegui del due»</i>, <i>«Non mi piace molto le pillole sposta salta elimina usa bento box come per quando stai
 * visualizzando una seduta»</i>, <i>«Salta ed Elimina devono essere come quando sei in visualizzazione nel calendario»</i>, e
 * <i>«Perfetto procedi»</i>.
 *
 * <p>Quindi: la scheda sotto il titolo, fuori dalla piega; «Inizia l'attività» come ultima casella (dal 06/11; era «Esegui scheda» per primo, solo oggi); le sei caselle dell'agenda,
 * che aprono i loro fogli qui (resi una volta per seduta: la stessa seduta ha due carte, in alto e sotto la settimana);
 * Salta ed Elimina come nel calendario; le due tessere «Le altre schede» e «Storico». Niente piu' Sposta, «Modifica», i
 * numeri a tessere e l'elenco delle schede. La home vera, resa con il controller vero ({@link HomePages}).
 */
class TheDayCardIsTheSessionPanelTest {

    private final HomePages pages = new HomePages();
    private final LocalDate today = BodyPages.NOW.today();
    private final UUID legs = UUID.randomUUID();
    private final PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, today, null,
            null, (short) 75, legs, "Gambe", null, PlannedStatus.PLANNED, null, null, null, null);
    /** Domani, con la stessa scheda: «Inizia» c'e', e chiede prima di portarla a oggi (06/11). */
    private final PlannedSessionView gymTomorrow = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
            today.plusDays(1), null, null, null, legs, "Gambe", null, PlannedStatus.PLANNED, null, null, null, null);

    private static TrainingPlanView plan(UUID id, String name, int exercises) {
        return new TrainingPlanView(id, name, null,
                java.util.stream.IntStream.range(0, exercises)
                        .mapToObj(i -> new app.myono.dto.PlanExerciseView(
                                UUID.randomUUID(), "Esercizio " + i, null, List.of(), null))
                        .map(view -> (app.myono.dto.PlanExerciseView) view)
                        .toList(),
                exercises);
    }

    private String home(Map<String, Object> flash, String... params) throws Exception {
        when(pages.planned.next(any())).thenReturn(List.of(gym, gymTomorrow));
        when(pages.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(gym, gymTomorrow));
        when(pages.planned.gymToday(any())).thenReturn(Optional.of(gym));
        when(pages.plans.all(any())).thenReturn(List.of(plan(legs, "Gambe", 6), plan(UUID.randomUUID(), "Trazione", 5)));
        return pages.render(flash, params);
    }

    private static int count(String text, String what) {
        return text.split(java.util.regex.Pattern.quote(what), -1).length - 1;
    }

    @Test
    @DisplayName("la scheda sotto il titolo, le caselle con «Inizia» per ultima, Salta ed Elimina; niente Sposta e Modifica")
    void theCardOfTodayIsThePanel() throws Exception {
        String main = home(Map.of());
        String card = TemplatePages.element(TemplatePages.element(main, "class=\"week-today\""), "data-photo=\"gym\"");

        String head = card.substring(0, card.indexOf("<details"));
        assertThat(TemplatePages.element(head, "class=\"next-planned-schedule\""))
                .as("la scheda si legge a carta chiusa, e porta alla scheda")
                .contains("href=\"/plans/" + legs + "\"").contains(">Gambe<").contains("6 esercizi");

        String fold = TemplatePages.element(card, "class=\"agenda-sheet next-planned-sheet\"");
        // «Inizia l'attività» e' l'ultima casella dal 06/11 (Davide, cerchiando il posto accanto alle caselle): prima era il
        // modulo della libreria in cima alla piega, solo oggi.
        String start = TemplatePages.element(fold, "class=\"agenda-cell-start\"");
        assertThat(start).as("«Inizia», l'ultima casella, verso la seduta").contains("action=\"/planned/" + gym.id() + "/inizia\"")
                .contains("name=\"da\" value=\"home\"").as("oggi non chiede niente").doesNotContain("data-confirm");
        assertThat(fold.indexOf("agenda-cell-start")).isGreaterThan(fold.lastIndexOf("agenda-cell-value"));
        assertThat(fold).as("il modulo della libreria non sta piu' nella piega").doesNotContain("/execute\"");
        assertThat(fold).contains("href=\"/dashboard?seduta=" + gym.id() + "&amp;foglio=quando#quando-" + gym.id() + "\"")
                .contains("data-sheet-open=\"allenamento-" + gym.id() + "\"")
                .contains("data-sheet-open=\"nota-" + gym.id() + "\"");
        String controls = TemplatePages.element(fold, "class=\"agenda-panel-controls\"");
        assertThat(controls).as("Salta chiede prima, come Elimina (06/10)")
                .contains("data-confirm=\"Saltare questa seduta? Resta in calendario come saltata, e la puoi rimettere.\"")
                .contains("data-confirm-yes=\"Sì, saltala\"").contains("data-confirm-no=\"No, tienila\"");
        assertThat(controls).contains(">Salta<").contains("class=\"btn btn-danger\"")
                .as("Salta ed Elimina tornano alla home").contains("name=\"back\" value=\"dashboard\"");
        assertThat(fold).as("Sposta e «Modifica» sono le caselle").doesNotContain(">Sposta<")
                .doesNotContain("next-planned-edit").doesNotContain("agenda-sheet-facts");

        assertThat(count(main, "action=\"/planned/" + gym.id() + "/inizia\""))
                .as("due carte di oggi (in alto e sotto la settimana)").isEqualTo(2);
        assertThat(main).as("la seduta di domani si inizia anche lei, e passa a oggi chiedendolo prima")
                .contains("action=\"/planned/" + gymTomorrow.id() + "/inizia\"")
                .containsPattern("data-confirm=\"Questa seduta è di [a-zì]+: iniziandola adesso passa a oggi.\"");
    }

    /**
     * Il conto degli esercizi e' quello della scheda letta, o niente: una scheda che la home non ha fra le sue (sparita
     * fra la lettura delle sedute e quella delle schede) ha il nome e nessun numero inventato. Era la garanzia del
     * riquadro «Scheda prevista oggi» (TodaysPlanIsNamedOnceTest, tolta con lui il 06/10).
     */
    @Test
    @DisplayName("la scheda sotto il titolo dice il conto che sa, e nessuno che non sa")
    void theCountIsKnownOrAbsent() throws Exception {
        String main = home(Map.of());
        when(pages.plans.all(any())).thenReturn(List.of(plan(UUID.randomUUID(), "Trazione", 5)));
        String unknown = pages.render(Map.of());

        assertThat(TemplatePages.element(main, "class=\"next-planned-schedule\"")).contains("6 esercizi");
        assertThat(TemplatePages.element(unknown, "class=\"next-planned-schedule\""))
                .contains(">Gambe<").doesNotContain("esercizi");
    }

    @Test
    @DisplayName("i fogli delle caselle una volta per seduta, con tutte le schede, e tornano alla home")
    void theSheetsAreOncePerSession() throws Exception {
        String main = home(Map.of());

        for (PlannedSessionView session : List.of(gym, gymTomorrow)) {
            for (String sheet : List.of("quando", "allenamento", "nota")) {
                assertThat(count(main, "id=\"" + sheet + "-" + session.id() + "\""))
                        .as("%s di %s: uno solo, anche se la seduta ha due carte", sheet, session.plannedOn())
                        .isEqualTo(1);
            }
        }
        String workout = TemplatePages.element(main, "id=\"allenamento-" + gym.id() + "\"");
        assertThat(workout).as("tutte le schede, o salvare cambierebbe quella della seduta")
                .contains(">Trazione<").containsPattern("value=\"" + legs + "\"[^>]*\\sselected");
        for (String sheet : List.of("quando", "allenamento", "nota")) {
            assertThat(TemplatePages.element(main, "id=\"" + sheet + "-" + gym.id() + "\""))
                    .as("%s torna alla home: il modulo lo dice", sheet).contains("name=\"back\" value=\"dashboard\"");
        }
        assertThat(TemplatePages.element(main, "id=\"quando-" + gym.id() + "\""))
                .as("la X torna alla settimana della home").contains("href=\"/dashboard#sezione-programma\"");
    }

    @Test
    @DisplayName("dentro la palestra di oggi due tessere, «Le altre schede» e «Storico», e non l'elenco")
    void theGymOfTodayHasTwoTiles() throws Exception {
        String top = TemplatePages.element(home(Map.of()), "class=\"week-today\"");

        String tiles = TemplatePages.element(top, "class=\"next-commands plan-doors\"");
        assertThat(tiles).contains("href=\"/allenamento\"").contains(">Le altre schede<")
                .contains("href=\"/sessions\"").contains(">Storico<");
        assertThat(top).doesNotContain("plan-today").doesNotContain("plan-list").doesNotContain("Schede palestra");
    }

    @Test
    @DisplayName("senza script l'indirizzo apre il foglio di una casella, e un rifiuto ci torna con la frase")
    void theAddressOpensASheet() throws Exception {
        String main = home(Map.of("sessionError", "planned.error.duration"),
                "seduta", gym.id().toString(), "foglio", "allenamento");

        String workout = TemplatePages.element(main, "id=\"allenamento-" + gym.id() + "\"");
        assertThat(workout).contains("open=\"open\"").contains("data-sheet-autoopen")
                .contains("I minuti devono stare fra 5 e 600.");
        assertThat(TemplatePages.element(main, "id=\"quando-" + gym.id() + "\"")).doesNotContain("open=\"open\"");

        for (String[] wrong : List.of(new String[] {"seduta", "non-un-id", "foglio", "quando"},
                new String[] {"seduta", gym.id().toString(), "foglio", "altro"})) {
            assertThat(home(Map.of(), wrong)).as("%s: nessun foglio", String.join("=", wrong))
                    .doesNotContainPattern("<dialog[^>]*id=\"(quando|allenamento|nota)-[^\"]*\"[^>]*open=\"open\"");
        }
    }

    /**
     * <b>Una corsa di oggi con una scheda di corsa ha «Esegui scheda», e basta</b> (09/10): il tracker delle schede a
     * blocchi (V154) la apre come quella della palestra, e il «Fatta» che la chiudeva a mano se n'e' andato - Luca: «Solo
     * "Esegui"». La chiude il tracker, o l'orologio. E l'indirizzo che apriva il foglio gia' scritto non lo scrive piu'.
     */
    @Test
    @DisplayName("la corsa di oggi con una scheda a blocchi ha «Esegui scheda», non «Fatta»")
    void aRunOfTodayIsRun() throws Exception {
        UUID intervals = UUID.randomUUID();
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, today, null,
                new java.math.BigDecimal("10.4"), (short) 55, intervals, "Ripetute", null, PlannedStatus.PLANNED,
                null, null, null, null);
        when(pages.planned.next(any())).thenReturn(List.of(run));
        when(pages.planned.plannedBetween(any(), any(), any())).thenReturn(List.of(run));
        when(pages.planned.gymToday(any())).thenReturn(Optional.empty());
        TrainingPlanView scheda = new TrainingPlanView(intervals, "Ripetute", null, List.of(), 0, SportType.RUNNING,
                List.of());
        when(pages.plans.all(any())).thenReturn(List.of(scheda));
        when(pages.plans.find(any(), any())).thenReturn(Optional.of(scheda));

        String card = TemplatePages.element(pages.render(Map.of()), "class=\"week-today\"");
        assertThat(card).contains("/planned/" + run.id() + "/inizia").doesNotContain("fatta=").doesNotContain(">Fatta<");

        String opened = pages.render(Map.of(), "inserisci", "true", "fatta", run.id().toString());
        assertThat(TemplatePages.element(opened, "id=\"manual-sheet\""))
                .as("il foglio si apre vuoto, come ogni «Registra un allenamento»")
                .doesNotContainPattern("value=\"RUNNING\"\\s+selected");
    }
}
