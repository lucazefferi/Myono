package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.dto.ActivitySummary;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DailyEnergy;
import app.myono.dto.DashboardSummary;
import app.myono.dto.HealthSleepView;
import app.myono.dto.HealthStepsView;
import app.myono.dto.PhoneBehind;

/**
 * Quello che di oggi non è ancora arrivato dal telefono si dice, e la notte di ieri non passa per quella di stanotte (26/10,
 * Luca: «Io ora devo aprire Garmin Connect [...] sennò rimane bloccato all'ultimo sonno registrato»; e «all'orario di
 * aggiornamento dei valori in app deve tornare a zero il sonno e mostrare "refresha le app" nel relativo box»). Resa, la
 * carta «Oggi» intera.
 */
class TheHomeSaysWhatHasNotArrivedTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 27);

    private static String hero(HealthStepsView steps, HealthSleepView night, DailyEnergy energy) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        model.put("summary", new DashboardSummary(0, 1.0, List.of(), List.of(Mockito.mock(ActivitySummary.class)), List.of(),
                DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
        model.put("energy", energy);
        model.put("checkInForm", new DailyCheckInForm());
        model.put("healthEnabled", true);
        model.put("healthConsent", new app.myono.repository.HealthConsentRepository.State(
                java.util.Set.of("steps", "sleep", "energy"), Map.of()));
        model.put("phoneReadsOff", "");
        if (steps != null) {
            model.put("todaySteps", steps);
        }
        if (night != null) {
            model.put("lastNight", night);
        }
        model.put("phoneBehind", PhoneBehind.of(steps, night, energy, "", TODAY));
        return TemplatePages.view("fragments/readiness-hero :: hero", model);
    }

    private static HealthStepsView steps(int count) {
        return new HealthStepsView("HEALTHKIT", TODAY, "Europe/Rome", count);
    }

    private static HealthSleepView night(LocalDate woke) {
        return new HealthSleepView("HEALTHKIT", woke, "Europe/Rome", 310);
    }

    @Test
    @DisplayName("la notte di ieri: la casella del sonno torna a zero, dice di aggiornare le app, e la riga lo spiega")
    void yesterdaysNightIsNotShownAsLastNights() {
        String page = hero(steps(4200), night(TODAY.minusDays(1)), new DailyEnergy(232, false, 353));
        String tile = TemplatePages.element(page, "is-behind");
        assertThat(tile).contains(">0h 00m<").contains(">refresha le app<").contains("href=\"/connections#salute\"")
                .doesNotContain("5h 10m").doesNotContain("notte del");
        assertThat(TemplatePages.element(page, "class=\"phone-behind\""))
                .contains("Il sonno di stanotte non è ancora arrivato").contains("refresha l’app del dispositivo di rilevamento e torna qui").doesNotContain("orologio").doesNotContain("apri").doesNotContain("aggiorna");
    }

    @Test
    @DisplayName("tutto di oggi: la notte con la sua data, e nessuna riga")
    void everythingArrived() {
        String page = hero(steps(4200), night(TODAY), new DailyEnergy(232, false, 353));
        assertThat(page).contains(">5h 10m<").contains(">27/10<").doesNotContain("is-behind")
                .doesNotContain("phone-behind");
        // The sleep tile's own «refresha le app», not «Myono dice», which says it too since 24/12.
        assertThat(page).doesNotContainPattern(">\\s*refresha le app\\s*<");
    }

    @Test
    @DisplayName("passi e calorie in attesa: la riga li nomina tutti e due, e il sonno di stanotte resta com'è")
    void stepsAndCaloriesAreNamed() {
        String page = hero(steps(0), night(TODAY), new DailyEnergy(0, false, 0, DailyEnergy.Scope.TRAINING, true));
        assertThat(TemplatePages.element(page, "class=\"phone-behind\""))
                .contains("I passi e le calorie di oggi non sono ancora arrivati");
        assertThat(page).contains(">5h 10m<");
    }

    /**
     * La casella vuota del sonno guardava i passi (fino al 26/10): con i passi e senza notti non c'era, e con le notti e
     * senza passi c'erano tutte e due le caselle del sonno.
     */
    @Test
    @DisplayName("la casella vuota del sonno c'è quando manca la notte, non quando mancano i passi")
    void theEmptySleepTileFollowsTheSleep() {
        String noNight = hero(steps(4200), null, new DailyEnergy(232, false, 353));
        assertThat(noNight.split("tile tile-small is-empty", -1)).as("il sonno vuoto, i passi no").hasSize(2);
        String noSteps = hero(null, night(TODAY), new DailyEnergy(232, false, 353))
                .replaceAll("(?s)<dialog class=\"checkin-dialog\" id=\"condizione\".*?</dialog>", "");
        assertThat(noSteps.split(">Sonno<", -1)).as("una casella del sonno sola, fuori dal foglio della condizione")
                .hasSize(2);
    }

    /** La riga nel colore di dettaglio della tavolozza, come chiesto («un testo color dettaglio»), non nell'accento. */
    @Test
    @DisplayName("la riga è nel colore di dettaglio")
    void theLineIsInTheDetailColour() throws java.io.IOException {
        Cascade.Winner colour = Cascade.app().winner(Cascade.chain("html", "body", "main.app-shell",
                "section.condition-card", "p.phone-behind"), "color", Cascade.Context.PHONE);
        assertThat(colour).isNotNull();
        assertThat(colour.value()).isEqualTo("var(--accent-2-text)");
    }

    /**
     * Luca, 26/10, su «Solo allenamento: il metabolismo basale [...] Collega un account» sotto «Bruciate oggi» con Apple
     * Salute che manda la giornata: «Ma non c'è nessun telefono collegato!!!», poi «Non ho capito l'utilita di quella
     * scritta», «Togli». Con la giornata del telefono la frase non c'è (la stima la dice «nostra stima» sui numeri); resta
     * per chi ha solo gli allenamenti, dove collegare qualcosa e' davvero il passo dopo.
     */
    @Test
    @DisplayName("«Collega un account» solo senza la giornata del telefono")
    void theConnectNoteOnlyWithoutThePhonesDay() {
        String withThePhone = hero(steps(4200), night(TODAY), new DailyEnergy(1632, false, 3132, DailyEnergy.Scope.DAY, false));
        assertThat(withThePhone).doesNotContain("load-estimate-note").doesNotContain("Collega un account");
        String trainingOnly = hero(steps(4200), night(TODAY), new DailyEnergy(232, false, 353));
        // «Ma porco dio non colleghiamo nessun account», «Al massimo parla di consensi»: la porta e' «I tuoi consensi».
        assertThat(TemplatePages.element(trainingOnly, "class=\"muted load-estimate-note\""))
                .contains("href=\"/consensi\"").contains(">I tuoi consensi<").doesNotContain("account")
                // «non è corretto in italiano» (Luca, 26/10): una frase che finisce sul collegamento.
                .contains("Per contarli, accendi le calorie del telefono in").doesNotContain("Solo allenamento:");
    }
}
