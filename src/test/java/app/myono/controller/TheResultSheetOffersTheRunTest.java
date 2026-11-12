package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.RaceRun;
import app.myono.dto.ResultView;
import app.myono.model.EventKind;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.AthleteResultService;
import app.myono.service.RaceRuns;
import app.myono.util.RateLimiter;

/**
 * Il foglio del risultato dice quale corsa è la gara, e si riempie dall'orologio (04/10, scelto da Luca:
 * collegamento automatico e modificabile, risultato precompilato, «quello che scrivi tu vince»).
 */
class TheResultSheetOffersTheRunTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final AthleteEventView HALF = new AthleteEventView(UUID.randomUUID(), LocalDate.of(2026, 9, 27),
            EventKind.RACE, "Mezza di Verona", null, SportType.RUNNING, -7, LocalTime.of(9, 30), (short) 120,
            null, false);

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static ActivitySummary activity(String start, String sport, int seconds, Double metres) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse(start), sport, null, seconds, metres, 290.4,
                168, null, null, 84, null, null, "STRAVA", null, null, null, 35.0);
    }

    private static String sheet(ResultView result, Map<UUID, RaceRun> runs) {
        return TheGymCardAlwaysHasFourTilesTest.process("fragments/athlete-events", "resultForm", context -> {
            context.setVariable("event", HALF);
            context.setVariable("result", result);
            context.setVariable("from", "programma");
            context.setVariable("raceRuns", runs);
            context.setVariable("when", new AthleteTimeFormat(ROME));
        });
    }

    @Test
    @DisplayName("la corsa collegata è scelta nel menu, con le altre del giorno e «nessuna», e riempie i campi")
    void theLinkedRunIsChosenAndFillsTheFields() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        ActivitySummary warmUp = activity("2026-09-27T06:40:00Z", "RUNNING", 900, 2_500.0);
        ActivitySummary race = activity("2026-09-27T07:31:00Z", "RUNNING", 6127, 21_100.0);

        String html = sheet(null, Map.of(HALF.id(), new RaceRun(List.of(warmUp, race), race)));

        assertThat(html).contains("name=\"run\"")
                .containsPattern("<option value=\"" + race.id() + "\"\\s+selected=\"selected\">Corsa · 09:31 · 21,1 km</option>")
                .contains("<option value=\"" + warmUp.id() + "\">Corsa · 08:40 · 2,5 km</option>")
                .contains("<option value=\"none\">Nessuna di queste</option>");
        assertThat(html).as("il tempo dell'orologio nelle tre caselle, i km, i battiti e il dislivello")
                .containsPattern("name=\"hours\"[^>]*value=\"1\"")
                .containsPattern("name=\"minutes\"[^>]*value=\"42\"")
                .containsPattern("name=\"distanceKm\"[^>]*value=\"21,1\"")
                .containsPattern("name=\"heartRate\"[^>]*value=\"168\"")
                .containsPattern("name=\"elevation\"[^>]*value=\"35\"");
    }

    @Test
    @DisplayName("quello che l'atleta ha scritto vince, e senza attività quel giorno il menu non c'è")
    void whatTheAthleteWroteWins() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        ActivitySummary race = activity("2026-09-27T07:31:00Z", "RUNNING", 6127, 21_100.0);

        String written = sheet(new ResultView("1:39:58", new BigDecimal("21.0975"), null, null, null),
                Map.of(HALF.id(), new RaceRun(List.of(race), race)));
        assertThat(written).containsPattern("name=\"minutes\"[^>]*value=\"39\"")
                .doesNotContainPattern("name=\"heartRate\"[^>]*value=\"168\"");

        String noRun = sheet(null, Map.of(HALF.id(), new RaceRun(List.of(), null)));
        assertThat(noRun).doesNotContain("name=\"run\"");
    }

    /**
     * Un test non si riempie dall'orologio (03/11, Luca: «nello sport nulla deve restare ambiguo, sopratutto in un test che
     * deve dare valori misurabili»): l'attività è tutta la seduta, riscaldamento e defaticamento compresi, e 9 km in 52 minuti
     * non sono 5 km a tutta.
     */
    @Test
    @DisplayName("un test: la corsa si sceglie, ma i campi restano vuoti e la frase dice di scrivere solo la prova")
    void aTestIsNotFilledFromTheWholeSession() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        AthleteEventView test = new AthleteEventView(UUID.randomUUID(), LocalDate.of(2026, 11, 4), EventKind.TEST,
                "Test dei 5 km", null, SportType.RUNNING, 0, null, null, null, false);
        ActivitySummary session = activity("2026-11-04T17:00:00Z", "RUNNING", 52 * 60, 9_300.0);

        String html = TheGymCardAlwaysHasFourTilesTest.process("fragments/athlete-events", "resultForm", context -> {
            context.setVariable("event", test);
            context.setVariable("result", null);
            context.setVariable("from", "programma");
            context.setVariable("raceRuns", Map.of(test.id(), new RaceRun(List.of(session), session)));
            context.setVariable("when", new AthleteTimeFormat(ROME));
        });

        assertThat(html).contains("name=\"run\"").contains("scrivi solo la prova")
                .doesNotContainPattern("name=\"minutes\"[^>]*value=\"52\"")
                .doesNotContainPattern("name=\"distanceKm\"[^>]*value=\"9,3\"")
                .doesNotContain("I campi che non hai scritto li riempie lei");
    }

    /**
     * Il test di forza fatto con la sua scheda (06/11, Davide: il risultato «dalla serie da 5»): i chili e le ripetizioni della
     * serie più pesante di ogni alzata arrivano nei campi, e l'atleta conferma. Quello che ha già scritto vince.
     */
    @Test
    @DisplayName("un test di forza: i chili e le ripetizioni arrivano dalla seduta della sua scheda, lo scritto vince")
    void aStrengthTestIsFilledFromItsCard() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        AthleteEventView test = new AthleteEventView(UUID.randomUUID(), LocalDate.of(2026, 11, 9), EventKind.TEST,
                "Test di forza", null, SportType.STRENGTH, 0, null, null, null, false);
        ResultView.Test lifts = new ResultView.Test(null, new BigDecimal("85"), (short) 5, new BigDecimal("62.5"), (short) 4,
                null, null);
        RaceRun run = new RaceRun(List.of(), null, lifts);

        String filled = TheGymCardAlwaysHasFourTilesTest.process("fragments/athlete-events", "resultForm", context -> {
            context.setVariable("event", test);
            context.setVariable("result", null);
            context.setVariable("from", "programma");
            context.setVariable("raceRuns", Map.of(test.id(), run));
            context.setVariable("when", new AthleteTimeFormat(ROME));
        });

        assertThat(filled).containsPattern("name=\"squatKg\"[^>]*value=\"85\"")
                .containsPattern("name=\"squatReps\"[^>]*value=\"5\"")
                .containsPattern("name=\"benchKg\"[^>]*value=\"62,5\"")
                .doesNotContainPattern("name=\"deadliftKg\"[^>]*value=\"[^\"]");
    }

    // ---------- il salvataggio ----------

    private final UUID athlete = UUID.randomUUID();
    private final AthleteResultService results = mock(AthleteResultService.class);
    private final RaceRuns raceRuns = mock(RaceRuns.class);

    private AthleteEventController controller() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "Giulia", Role.USER));
        return new AthleteEventController(mock(AthleteEventService.class), results, raceRuns, users,
                mock(CurrentAthlete.class), mock(RateLimiter.class), 30);
    }

    /** La scelta si scrive solo con il risultato scritto, e solo se il foglio l'ha mandata. */
    @Test
    @DisplayName("la corsa scelta si salva con il risultato; un rifiuto o un foglio senza la scelta non la toccano")
    void theChoiceIsSavedWithTheResult() {
        UUID raceId = UUID.randomUUID();
        when(results.record(eq(athlete), eq(raceId), any(), any())).thenReturn(AthleteResultService.Outcome.WRITTEN);

        controller().recordResult(raceId, "1", "42", "7", null, null, null, null, "none", "programma", null,
                null, null, null, null, null, null, null, null, new RedirectAttributesModelMap());
        verify(raceRuns).choose(athlete, raceId, "none");

        UUID untouched = UUID.randomUUID();
        when(results.record(eq(athlete), eq(untouched), any(), any())).thenReturn(AthleteResultService.Outcome.WRITTEN);
        controller().recordResult(untouched, "1", "42", "7", null, null, null, null, null, "programma", null,
                null, null, null, null, null, null, null, null, new RedirectAttributesModelMap());
        verify(raceRuns, never()).choose(eq(athlete), eq(untouched), any());

        UUID refused = UUID.randomUUID();
        when(results.record(eq(athlete), eq(refused), any(), any())).thenReturn(AthleteResultService.Outcome.UNREADABLE);
        controller().recordResult(refused, "x", null, null, null, null, null, null, "none", "programma", null,
                null, null, null, null, null, null, null, null, new RedirectAttributesModelMap());
        verify(raceRuns, never()).choose(eq(athlete), eq(refused), any());
    }
}
