package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.CycleView;
import app.hybrx.dto.CycleWeek;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.model.CyclePhase;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.AthleteResultService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.MessageSource;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

/**
 * Sfogliare oltre la dodicesima settimana non è un errore: è una freccia premuta una volta di
 * troppo.
 *
 * <p><i>"Visionabili una ad una."</i> Il numero arriva da {@code ?settimana=N}, cioè da un
 * indirizzo che chiunque può scrivere, e fuori intervallo la risposta giusta è la prima o l'ultima
 * settimana - non una pagina d'errore.
 *
 * <p>La prova stava su {@code ProgrammeService.week}, un metodo che la pagina non chiamava: il
 * taglio che conta è sempre stato questo del controller, scritto una seconda volta, e non lo
 * guardava nessuno. Il metodo è stato tolto con la potatura dello scan (S-139), e la garanzia è
 * venuta qui.
 */
class AWeekTooFarGivesTheFirstOrTheLastTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 24);
    private static final int WEEKS = 12;
    private static final int THIS_WEEK = 5;

    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);

    private static WeekProgramme numbered(int number) {
        LocalDate monday = TODAY.plusWeeks(number - THIS_WEEK);
        return new WeekProgramme(
                new CycleWeek(number, WEEKS, CyclePhase.BUILD, false, monday, monday.plusDays(6)),
                BigDecimal.ZERO, List.of());
    }

    /** La pagina con un blocco aperto di dodici settimane, oggi nella quinta. */
    private Model open(Integer settimana) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(programme.isAvailable()).thenReturn(true);
        when(programme.view(any(), any())).thenReturn(Optional.of(new CycleView(
                UUID.randomUUID(), RaceGoal.HYROX, TODAY.minusWeeks(THIS_WEEK - 1),
                TODAY.plusWeeks(WEEKS - THIS_WEEK), "HYROX", (short) 4, BigDecimal.ONE, Set.of())));
        when(programme.programme(ATHLETE))
                .thenReturn(IntStream.rangeClosed(1, WEEKS).mapToObj(n -> numbered(n)).toList());
        when(programme.weekNumberOn(ATHLETE, TODAY)).thenReturn(THIS_WEEK);

        Model model = new ExtendedModelMap();
        new ProgrammeController(programme, mock(MacroCycleService.class), athlete, currentUser,
                mock(PlannedSessionService.class), mock(AthleteEventService.class),
                mock(AthleteResultService.class), mock(MessageSource.class))
                .page(settimana, null, null, null, null, model);
        return model;
    }

    private static int shownIn(Model model) {
        assertThat(((WeekProgramme) model.getAttribute("week")).week().number())
                .as("la settimana aperta e la pastiglia accesa sono la stessa")
                .isEqualTo(model.getAttribute("shown"));
        return (int) model.getAttribute("shown");
    }

    @ParameterizedTest(name = "?settimana={0} apre la {1}")
    @CsvSource({"0, 1", "-4, 1", "99, 12", "13, 12", "7, 7"})
    @DisplayName("una settimana fuori intervallo dà la prima o l'ultima")
    void outOfRangeGivesTheFirstOrTheLast(int asked, int opened) {
        assertThat(shownIn(open(asked))).isEqualTo(opened);
    }

    @Test
    @DisplayName("senza numero la pagina si apre sulla settimana di oggi")
    void withoutANumberItOpensOnToday() {
        assertThat(shownIn(open(null))).isEqualTo(THIS_WEEK);
    }
}
