package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.DayAvailability;
import app.myono.security.CurrentUserProvider;
import app.myono.service.WeekAvailabilityService;

/**
 * Gli orari a un tocco (Luca, 30/10): ogni tocco salva il giorno e si torna sullo stesso giorno. La casella sotto il giorno dice
 * «mi alleno»: tolta, il giorno è di riposo («il riposo basta deselezionare un giorno»); messa senza le ore, non c'è ancora
 * niente da salvare.
 */
class ADayIsSetInOneTapTest {

    /** Giovedì 29 ottobre: la settimana del 2 novembre si può impostare. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);
    private static final String MONDAY = "2026-11-02";

    private final UUID athleteId = UUID.randomUUID();
    private final WeekAvailabilityService weeks = mock(WeekAvailabilityService.class);
    private final LifestyleController controller;

    ADayIsSetInOneTapTest() {
        CurrentUserProvider users = mock(CurrentUserProvider.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(users.get().id()).thenReturn(athleteId);
        CurrentAthlete athlete = mock(CurrentAthlete.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(athlete.now().today()).thenReturn(TODAY);
        when(weeks.saveDay(eq(athleteId), eq(TODAY), any(), any())).thenReturn(true);
        controller = new LifestyleController(weeks, mock(app.myono.service.AthleteEventService.class), users, athlete,
                mock(app.myono.service.AdaptedWeekService.class));
    }

    private DayAvailability saved() {
        ArgumentCaptor<DayAvailability> day = ArgumentCaptor.forClass(DayAvailability.class);
        verify(weeks).saveDay(eq(athleteId), eq(TODAY), eq(LocalDate.parse(MONDAY)), day.capture());
        return day.getValue();
    }

    @Test
    @DisplayName("dal foglio «Riorganizza» si torna al foglio, sullo stesso giorno e con l'anteprima ricalcolata")
    void fromTheReplanSheetBackToIt() {
        // Luca, 02/11: i giorni e le ore stanno anche nel foglio «Riorganizza la settimana», e ogni tocco torna lì.
        String next = controller.saveDay(MONDAY, "TUESDAY", "120", null, "si", "1", "ripianifica",
                null, null, new RedirectAttributesModelMap());
        assertThat(next).startsWith("redirect:/planned?ripianifica").contains("giorno=TUESDAY")
                .endsWith("#ripianifica-giorni");
    }

    @Test
    @DisplayName("le ore toccate si salvano, e si torna sul giorno")
    void theHoursAreSaved() {
        String next = controller.saveDay(MONDAY, "TUESDAY", "120", null, "si", "1", null, null, null, new RedirectAttributesModelMap());

        assertThat(next).isEqualTo("redirect:/orari?settimana=2026-11-02&giorno=TUESDAY#orari-giorni");
        assertThat(saved().minutes()).isEqualTo(120);
    }

    @Test
    @DisplayName("la spunta tolta fa del giorno un riposo, anche con le ore rimaste nel modulo")
    void untickedIsARest() {
        controller.saveDay(MONDAY, "TUESDAY", "120", null, null, "1", null, null, null, new RedirectAttributesModelMap());

        assertThat(saved()).isEqualTo(DayAvailability.rest(DayOfWeek.TUESDAY));
    }

    @Test
    @DisplayName("la spunta messa senza le ore non salva niente: aspetta le ore")
    void tickedWithoutHoursWaits() {
        String next = controller.saveDay(MONDAY, "TUESDAY", null, null, "si", "1", null, null, null, new RedirectAttributesModelMap());

        assertThat(next).endsWith("giorno=TUESDAY#orari-giorni");
        verify(weeks, never()).saveDay(any(), any(), any(), any());
    }

    @Test
    @DisplayName("mezz'ore o più di sei ore: rifiutate, con la frase, sullo stesso giorno")
    void halfHoursAreRefused() {
        when(weeks.saveDay(any(), any(), any(), any())).thenReturn(true);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String next = controller.saveDay(MONDAY, "TUESDAY", "90", null, "si", "1", null, null, null, redirect);

        assertThat(next).endsWith("giorno=TUESDAY#orari-giorni");
        assertThat(redirect.getFlashAttributes().get("dayErrorKey")).isEqualTo("availability.error.refused");
        verify(weeks, never()).saveDay(any(), any(), any(), any());
    }

    /**
     * Il tocco nel foglio «Riorganizza» (Luca, 04/11: «Tocco, seleziona, lo ritocco, lo deseleziono»): il controller chiede al
     * servizio di cambiare il giorno com'è adesso, e torna al foglio sullo stesso giorno, con l'anteprima se c'era.
     */
    @Test
    @DisplayName("un tocco sul giorno del foglio lo seleziona o deseleziona, e torna lì con l'anteprima")
    void aTapTogglesTheDay() {
        when(weeks.touch(athleteId, TODAY, LocalDate.parse(MONDAY), java.time.DayOfWeek.TUESDAY)).thenReturn(true);
        String next = controller.saveDay(MONDAY, "TUESDAY", null, null, null, null, "ripianifica", "1", "1",
                new RedirectAttributesModelMap());
        verify(weeks).touch(athleteId, TODAY, LocalDate.parse(MONDAY), java.time.DayOfWeek.TUESDAY);
        verify(weeks, never()).saveDay(any(), any(), any(), any());
        assertThat(next).startsWith("redirect:/planned?ripianifica").contains("anteprima").contains("giorno=TUESDAY")
                .endsWith("#ripianifica-giorni");
    }

    /** Il giorno e le sue ore: un tocco deseleziona e ricorda, il tocco dopo rimette le ore di prima. */
    @Test
    @DisplayName("deselezionato ricorda le ore, riselezionato le rimette; senza ricordo prende quelle della settimana")
    void theHoursAreKept() {
        DayAvailability twoHours = new DayAvailability(java.time.DayOfWeek.FRIDAY, 120, app.myono.model.SportType.RUNNING);
        DayAvailability off = twoHours.touched(60);
        assertThat(off.trains()).isFalse();
        assertThat(off.kept()).isEqualTo(120);
        assertThat(off.sport()).isNull();
        assertThat(off.touched(60).minutes()).isEqualTo(120);
        assertThat(DayAvailability.rest(java.time.DayOfWeek.FRIDAY).touched(180).minutes()).isEqualTo(180);
        assertThat(new DayAvailability(java.time.DayOfWeek.FRIDAY, 120, null, 60).kept())
                .as("un giorno con le ore non ricorda niente").isNull();

        java.util.List<DayAvailability> days = java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(day -> day.getValue() <= 3 ? new DayAvailability(day, 120, null)
                        : day == java.time.DayOfWeek.THURSDAY ? new DayAvailability(day, 60, null) : DayAvailability.rest(day))
                .toList();
        assertThat(app.myono.service.WeekAvailabilityService.usualMinutes(new app.myono.dto.AvailableWeek(
                LocalDate.parse(MONDAY), days, app.myono.dto.AvailableWeek.State.OWN, null))).isEqualTo(120);
    }
}
