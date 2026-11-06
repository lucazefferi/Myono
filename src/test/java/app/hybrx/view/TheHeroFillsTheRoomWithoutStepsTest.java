package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.dto.DailyEnergy;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.HealthSleepView;
import app.hybrx.dto.HealthStepsView;
import app.hybrx.model.SportType;

/**
 * Senza passi e sonno importati le tessere si ingrandiscono e riempiono la fila che si libera (Luca, 29/09: <i>«come sempre, se non ci
 * sono passi e sonno importati ingrandisci le card e riempi le zone liberate»</i>). La condizione e' quella che accende
 * {@code tiles-with-pair}, scritta dal server come {@code readiness-roomy}: un {@code :not()} nel foglio sarebbe una regola in
 * piu' che decide da sola, e la cascata delle prove non lo sa valutare.
 */
class TheHeroFillsTheRoomWithoutStepsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 29);

    private static String hero(boolean steps, boolean sleep) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        var gym = new DashboardSummary.DisciplineProgress(SportType.STRENGTH,
                DashboardSummary.DisciplineProgress.Unit.SESSIONS, 1, 3);
        model.put("summary", new DashboardSummary(0, 1.0, List.of(),
                List.of(Mockito.mock(ActivitySummary.class)), List.of(),
                new DashboardSummary.PlannedWeek(List.of(gym)), app.hybrx.dto.ConditionToday.none()));
        model.put("energy", new DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        if (steps) {
            model.put("todaySteps", new HealthStepsView("HEALTH_CONNECT", TODAY, "Europe/Rome", 8432));
        }
        if (sleep) {
            model.put("lastNight", new HealthSleepView("HEALTH_CONNECT", TODAY, "Europe/Rome", 425));
        }
        return TemplatePages.view("fragments/readiness-hero :: hero", model);
    }

    @Test
    @DisplayName("senza passi e senza sonno la fila e' larga; con uno dei due, no")
    void theServerSaysWhenThereIsRoom() {
        assertThat(hero(false, false)).containsPattern("class=\"condition-numbers[^\"]*\\breadiness-roomy\\b");
        assertThat(hero(true, false)).doesNotContain("readiness-roomy");
        assertThat(hero(false, true)).doesNotContain("readiness-roomy");
        assertThat(hero(true, true)).doesNotContain("readiness-roomy");
    }

    /**
     * <b>Larga e con la fila non stanno mai insieme</b> (06/11, Luca, sulla home di un beta tester: <i>«Anello è tagliato e
     * quei box non dovrebbero esserci se non sincronizzato con salute»</i>). Le caselle vuote di passi e sonno (25/10)
     * abbassavano le due grandi, e la tessera restava larga perché passi e sonno non c'erano: l'anello da 104 punti in una
     * tessera bassa. Ora una condizione sola decide le due cose, e la fila vuota c'è solo dopo una sincronizzazione.
     */
    @Test
    @DisplayName("mai sincronizzato: larga e senza fila; sincronizzato senza numeri di oggi: la fila vuota e non larga")
    void roomyAndThePairNeverTogether() {
        var neverRead = new app.hybrx.repository.HealthConsentRepository.State(
                java.util.Set.of("steps", "sleep"), java.util.Map.of());
        var readOnce = new app.hybrx.repository.HealthConsentRepository.State(
                java.util.Set.of("steps", "sleep"), java.util.Map.of("steps", java.time.Instant.parse("2026-09-28T07:00:00Z")));
        for (var state : List.of(app.hybrx.repository.HealthConsentRepository.State.NONE, neverRead, readOnce)) {
            String page = heroWithHealth(state);
            boolean roomy = page.contains("readiness-roomy");
            boolean pair = page.contains("tiles-with-pair");
            assertThat(roomy).as("larga o con la fila, una delle due: " + state).isNotEqualTo(pair);
            assertThat(pair).as("la fila solo dopo una lettura: " + state).isEqualTo(state == readOnce);
        }
    }

    private static String heroWithHealth(app.hybrx.repository.HealthConsentRepository.State state) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        model.put("summary", new DashboardSummary(0, 1.0, List.of(),
                List.of(Mockito.mock(ActivitySummary.class)), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none()));
        model.put("energy", new DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("healthEnabled", true);
        model.put("healthConsent", state);
        model.put("phoneReadsOff", "");
        return TemplatePages.view("fragments/readiness-hero :: hero", model);
    }

    @Test
    @DisplayName("il foglio ingrandisce le cifre e l'anello delle calorie, e lascia stare le etichette e l'anello grande")
    void theSheetGrowsTheFiguresNotTheLabels() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).as("l'anello e' grande uguale con e senza passi e sonno (30/09)").doesNotContain(".readiness-roomy .gauge-hero")
                .contains(".condition-numbers.readiness-roomy .tile-value b { font-size: 26px; }")
                .contains(".condition-numbers.readiness-roomy .kcal-row { min-height: 72px; }")
                .as("«Bruciate in allenamento» a 10,5 usciva dalla tessera").doesNotContain(".condition-numbers.readiness-roomy .tile-label");
    }

    /**
     * Le due tessere grandi dei numeri hanno il loro «?» (Luca, 29/09: <i>«aggiungi dei piccoli "?" alla card che spiegano il contenuto,
     * come era gia' prima»</i>): erano sul titolo «I tuoi numeri», che nel bento non c'e' piu'. Passi e sonno non lo hanno: nella
     * schedina da 72 punti non ci sta accanto all'icona e alla parola, e l'icona - «bruciate e passi devono avere l'icona» - vince.
     */
    @Test
    @DisplayName("«Questa settimana» e «Bruciate in allenamento» hanno il loro «?»; passi e sonno hanno l'icona")
    void theBigTilesHaveTheirQuestionMark() {
        String both = hero(true, true);
        assertThat(both.split("class=\"explain tile-explain\"", -1).length - 1).as("una piega di spiegazione per tessera grande").isEqualTo(2);
        // Dal 04/11 il «?» dice a cosa serve la tessera, in una frase (Luca: «non dobbiamo spiegare all'utente le logiche»).
        assertThat(both).contains("explain-mark").contains("allenamenti in programma questa settimana")
                .contains("Le calorie bruciate negli allenamenti di oggi.");
        assertThat(both).as("passi e sonno: l'icona, e nessuna piega").doesNotContain("I passi di oggi, dal telefono")
                .containsPattern("tile tile-small[^>]*>\\s*<span class=\"tile-label\">\\s*<svg");
    }
}
