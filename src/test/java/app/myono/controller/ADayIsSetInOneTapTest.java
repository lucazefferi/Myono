package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.repository.WeekAvailabilityRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.WeekAvailabilityService;

/**
 * I giorni a un tocco nel foglio «Riorganizza la settimana» (Luca, 04/11: <i>«Tocco, seleziona, lo ritocco, lo
 * deseleziono»</i>), dal 13/11 senza le ore e salvati da {@link WeekRequestController} (Luca: <i>«la riorganizzazione
 * settimanale passa solo dalla pagina riorganizza e le regole sui giorni in cui non mettere allenamenti li prende dalla fase di
 * creazione allenamenti»</i>). Fino ad allora il tocco passava da «Stile di vita e orari» ({@code POST /orari/giorno}), che
 * salvava anche le ore del giorno e copiava la settimana in avanti.
 */
class ADayIsSetInOneTapTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Venerdì 30 ottobre (PlannedSessionTestAthlete): questa settimana è del 26, la prossima del 2 novembre. */
    private static final LocalDate THIS_MONDAY = LocalDate.of(2026, 10, 26);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 11, 2);
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private final WeekAvailabilityService weeks = mock(WeekAvailabilityService.class);
    private final WeekRequestController controller;

    ADayIsSetInOneTapTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        controller = new WeekRequestController(mock(app.myono.service.WeekRequestReader.class),
                mock(app.myono.service.WeekRearrangementService.class), mock(app.myono.service.AdaptedWeekService.class),
                current, PlannedSessionTestAthlete.today(), weeks);
    }

    @Test
    @DisplayName("un tocco sul giorno del foglio cambia quel giorno di questa settimana, e torna sui giorni con l'anteprima")
    void aTapChangesTheDayOfThisWeek() {
        when(weeks.touch(ATHLETE, TODAY, THIS_MONDAY, DayOfWeek.TUESDAY)).thenReturn(true);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String next = controller.touchDay("TUESDAY", null, "1", redirect);

        verify(weeks).touch(ATHLETE, TODAY, THIS_MONDAY, DayOfWeek.TUESDAY);
        assertThat(next).isEqualTo("redirect:/planned?ripianifica&anteprima&giorno=TUESDAY#ripianifica-giorni");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("replanError");
    }

    @Test
    @DisplayName("la settimana dopo è settimana=1, come le pastiglie del foglio, e ci si torna")
    void theWeekAfter() {
        when(weeks.touch(ATHLETE, TODAY, NEXT_MONDAY, DayOfWeek.SUNDAY)).thenReturn(true);

        String next = controller.touchDay("SUNDAY", 1, null, new RedirectAttributesModelMap());

        verify(weeks).touch(ATHLETE, TODAY, NEXT_MONDAY, DayOfWeek.SUNDAY);
        assertThat(next).isEqualTo("redirect:/planned?ripianifica&settimana=1&giorno=SUNDAY#ripianifica-giorni");
    }

    @Test
    @DisplayName("un giorno storto o un tocco che il servizio rifiuta tornano al foglio con la frase, senza cambiare niente")
    void aCrookedDayIsRefused() {
        RedirectAttributesModelMap crooked = new RedirectAttributesModelMap();
        assertThat(controller.touchDay("DOMENICA", null, null, crooked)).isEqualTo("redirect:/planned?ripianifica#ripianifica-giorni");
        assertThat(crooked.getFlashAttributes().get("replanError")).isEqualTo("replan.error.day");
        verify(weeks, never()).touch(any(), any(), any(), any());

        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        controller.touchDay("MONDAY", null, null, refused);
        assertThat(refused.getFlashAttributes().get("replanError")).isEqualTo("replan.error.day");
    }

    @Test
    @DisplayName("l'indirizzo di prima, per il rilascio: il tocco del foglio passa, le ore che il modulo mandava no")
    void theOldAddressTakesOnlyTheTap() {
        when(weeks.touch(ATHLETE, TODAY, NEXT_MONDAY, DayOfWeek.FRIDAY)).thenReturn(true);

        String tap = controller.touchDayFromBefore("2026-11-02", "FRIDAY", "1", "ripianifica", "1",
                new RedirectAttributesModelMap());
        verify(weeks).touch(ATHLETE, TODAY, NEXT_MONDAY, DayOfWeek.FRIDAY);
        assertThat(tap).isEqualTo("redirect:/planned?ripianifica&settimana=1&anteprima&giorno=FRIDAY#ripianifica-giorni");

        // Il pannello delle ore di prima (spunta, allena, minuti) arriva senza «tocco»: non cambia niente, e si torna al foglio.
        String hours = controller.touchDayFromBefore("2026-10-26", "MONDAY", null, "ripianifica", null,
                new RedirectAttributesModelMap());
        assertThat(hours).isEqualTo("redirect:/planned?ripianifica&giorno=MONDAY#ripianifica-giorni");
        verify(weeks, never()).touch(ATHLETE, TODAY, THIS_MONDAY, DayOfWeek.MONDAY);
    }

    // ---------- il servizio: il tocco e le regole dei piani ----------

    private final WeekAvailabilityRepository repository = mock(WeekAvailabilityRepository.class);
    private final WeekAvailabilityService service = new WeekAvailabilityService(repository);

    @Test
    @DisplayName("senza tocchi i giorni «no» del piano sono i riposi; un tocco li cambia per quella settimana, e vince")
    void thePlanSaysFirstAndATapWins() {
        when(repository.planDaysOff(ATHLETE, THIS_MONDAY)).thenReturn(List.of("SATURDAY,SUNDAY", "WEDNESDAY"));
        assertThat(service.week(ATHLETE, THIS_MONDAY).restDays())
                .as("i giorni «no» di tutti i piani in corso").containsExactlyInAnyOrder(DayOfWeek.WEDNESDAY,
                        DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

        when(repository.read(ATHLETE, THIS_MONDAY)).thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(false,
                Map.of(DayOfWeek.SUNDAY, true, DayOfWeek.MONDAY, false))));
        var week = service.week(ATHLETE, THIS_MONDAY);
        assertThat(week.restDays()).as("domenica toccata: si allena; lunedì toccato: riposa")
                .containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY);
        assertThat(week.day(DayOfWeek.SUNDAY).touched()).isTrue();
        assertThat(week.day(DayOfWeek.SATURDAY).touched()).isFalse();
        assertThat(service.week(ATHLETE, NEXT_MONDAY).restDays()).as("la settimana dopo non vede i tocchi di questa").isEmpty();
    }

    @Test
    @DisplayName("un tocco scrive il contrario di adesso, e torna a «decidono i piani» quando ci riporta")
    void aTapWritesTheOpposite() {
        when(repository.planDaysOff(ATHLETE, THIS_MONDAY)).thenReturn(List.of("SUNDAY"));

        assertThat(service.touch(ATHLETE, TODAY, THIS_MONDAY, DayOfWeek.FRIDAY)).isTrue();
        verify(repository).setDay(ATHLETE, THIS_MONDAY, DayOfWeek.FRIDAY, false);

        service.touch(ATHLETE, TODAY, THIS_MONDAY, DayOfWeek.SUNDAY);
        verify(repository).setDay(ATHLETE, THIS_MONDAY, DayOfWeek.SUNDAY, true);

        when(repository.read(ATHLETE, THIS_MONDAY)).thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(false,
                Map.of(DayOfWeek.SUNDAY, true))));
        service.touch(ATHLETE, TODAY, THIS_MONDAY, DayOfWeek.SUNDAY);
        verify(repository).setDay(ATHLETE, THIS_MONDAY, DayOfWeek.SUNDAY, null);
    }

    @Test
    @DisplayName("si toccano solo questa settimana e la prossima")
    void onlyTheTwoWeeksOfTheSheet() {
        assertThat(service.touch(ATHLETE, TODAY, THIS_MONDAY.minusWeeks(1), DayOfWeek.MONDAY)).isFalse();
        assertThat(service.touch(ATHLETE, TODAY, NEXT_MONDAY.plusWeeks(1), DayOfWeek.MONDAY)).isFalse();
        verify(repository, never()).setDay(any(), any(), any(), any());
    }
}
