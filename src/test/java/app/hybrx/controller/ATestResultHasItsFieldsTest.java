package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.RaceResultForm;
import app.hybrx.dto.TestResultForm;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteResult;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.AthleteEventRepository;
import app.hybrx.repository.AthleteResultRepository;
import app.hybrx.service.AthleteResultService;
import app.hybrx.service.DashboardService;

/**
 * <b>Il risultato di un test di palestra e di nuoto ha i suoi campi</b> (Luca, 03/11, la tabella dei test per ogni disciplina:
 * per la palestra chili e ripetizioni su squat, panca e stacco; per il nuoto i due tempi, 400 m e 200 m). Il modulo delle gare
 * aveva solo tempo, distanza, frequenza e dislivello.
 */
class ATestResultHasItsFieldsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 3);

    @AfterEach
    void reset() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static AthleteEventView test(SportType sport) {
        return new AthleteEventView(UUID.randomUUID(), DAY, EventKind.TEST, "Test", null, sport, 0, null, null, null, false);
    }

    private static String fields(SportType sport) {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
        return TheGymCardAlwaysHasFourTilesTest.process("fragments/athlete-events", "resultForm", context -> {
            context.setVariable("event", test(sport));
            context.setVariable("from", "programma");
            context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        });
    }

    @Test
    @DisplayName("palestra: chili e ripetizioni per squat, panca e stacco, e niente tempo né distanza")
    void theGymTestAsksTheLifts() {
        String html = fields(SportType.STRENGTH);
        assertThat(html).contains("name=\"squatKg\"").contains("name=\"squatReps\"").contains("name=\"benchKg\"")
                .contains("name=\"benchReps\"").contains("name=\"deadliftKg\"").contains("name=\"deadliftReps\"")
                .contains(">Squat<").contains(">Panca piana<").contains(">Stacco da terra<")
                .doesNotContain("name=\"hours\"").doesNotContain("name=\"distanceKm\"");
    }

    @Test
    @DisplayName("nuoto: il tempo sui 400 m e quello sui 200 m, e niente distanza")
    void theSwimTestAsksTwoTimes() {
        String html = fields(SportType.SWIMMING);
        assertThat(html).contains("Tempo sui 400 m").contains("Tempo sui 200 m").contains("name=\"splitMinutes\"")
                .contains("name=\"splitSeconds\"").contains("name=\"minutes\"").doesNotContain("name=\"distanceKm\"");
        assertThat(fields(SportType.RUNNING)).as("la corsa resta com'era").contains("name=\"distanceKm\"")
                .doesNotContain("name=\"squatKg\"").doesNotContain("name=\"splitMinutes\"");
    }

    @Test
    @DisplayName("si leggono con la loro forma: chili fino a 500 con la virgola, ripetizioni da 1 a 30, il secondo tempo")
    void theyReadWithTheirShape() {
        TestResultForm typed = new TestResultForm("3", "45", "100", "5", "75,5", "6", "", "");
        assertThat(typed.readable()).isTrue();
        assertThat(typed.secondTime()).isEqualTo(225);
        assertThat(typed.squat()).isEqualByComparingTo("100");
        assertThat(typed.bench()).isEqualByComparingTo("75.5");
        assertThat(typed.deadlift()).isNull();
        assertThat(new TestResultForm("", "", "600", "5", "", "", "", "").readable()).as("600 kg").isFalse();
        assertThat(new TestResultForm("", "", "100", "31", "", "", "", "").readable()).as("31 ripetizioni").isFalse();
        assertThat(new TestResultForm("", "", "100", "0", "", "", "", "").readable()).as("0 ripetizioni").isFalse();
        assertThat(new TestResultForm("", "75", "", "", "", "", "", "").readable()).as("75 secondi").isFalse();
    }

    /** La riga che {@code claim} scrive con un INSERT: qui vuota, come la legge il servizio. */
    private static AthleteResult blankResult() {
        try {
            var made = AthleteResult.class.getDeclaredConstructor();
            made.setAccessible(true);
            return made.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("salvati: le alzate e il secondo tempo su un test, e il nuoto ha i suoi 400 m")
    void theyAreSaved() {
        UUID athlete = UUID.randomUUID();
        AthleteEvent swim = new AthleteEvent(athlete, DAY, EventKind.TEST, "Test dei 400 m", null, SportType.SWIMMING);
        AthleteResultRepository results = mock(AthleteResultRepository.class);
        AthleteEventRepository events = mock(AthleteEventRepository.class);
        when(events.findByIdAndUserId(swim.getId(), athlete)).thenReturn(Optional.of(swim));
        AthleteResult result = blankResult();
        when(results.findByEventIdAndUserId(swim.getId(), athlete)).thenReturn(Optional.of(result));
        when(results.save(any())).thenAnswer(call -> call.getArgument(0));
        AthleteResultService service = new AthleteResultService(results, events, mock(DashboardService.class));

        service.record(athlete, swim.getId(), new RaceResultForm("0", "7", "30", "", "", "", ""),
                new TestResultForm("3", "35", "", "", "", "", "", ""));

        assertThat(result.getDurationSeconds()).isEqualTo(450);
        assertThat(result.getSplitSeconds()).isEqualTo(215);
        assertThat(result.getDistanceMetres()).as("il test del nuoto è sui 400 m").isEqualByComparingTo(new BigDecimal("400"));
    }
}
