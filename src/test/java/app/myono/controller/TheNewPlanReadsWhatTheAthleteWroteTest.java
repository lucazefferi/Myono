package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.PlanWishes;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanNoteReader;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * Il riquadro di «Nuovo piano» arriva al piano (05/11, Luca: <i>«la creazione del piano le tiene in considerazione»</i>): le
 * parole si leggono una volta per le discipline del piano, i giorni «no» si uniscono a quelli spuntati, il resto va al piano,
 * e la pagina del piano dice cosa ha tenuto. Senza parole, nessuna lettura.
 */
class TheNewPlanReadsWhatTheAthleteWroteTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final PlanNoteReader reader = mock(PlanNoteReader.class);
    private final PlanBookController controller;

    TheNewPlanReadsWhatTheAthleteWroteTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(book, mock(ProgrammeService.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), reader);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0));
    }

    /** Corsa due volte e palestra due, il sabato spuntato fra i giorni «no», e le parole del riquadro. */
    private RedirectAttributesModelMap send(String words) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, "RUNNING", null, "settimane", "8", null, null, null, null, null, null,
                (short) 4, null, null, null, null, null, List.of("STRENGTH"), "nuove", null, null,
                List.of("", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SUNDAY"),
                words, Map.of("volte_STRENGTH", "2", "volte_RUNNING", "2"), Locale.ITALIAN, redirect);
        return redirect;
    }

    @Test
    @DisplayName("«domenica sempre corsa, lunedì no, mai pesanti al giovedì»: letto per corsa e palestra, e il piano lo tiene")
    void theWordsReachThePlan() {
        PlanWishes read = new PlanWishes(Set.of(DayOfWeek.MONDAY), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING),
                Set.of(DayOfWeek.THURSDAY));
        String words = "domenica sempre corsa, il lunedì non posso, mai attività pesanti al giovedì";
        when(reader.read(eq(ATHLETE), any(), eq(words))).thenReturn(new PlanNoteReader.Read(read, null));

        RedirectAttributesModelMap redirect = send(words);

        verify(reader).read(ATHLETE, List.of(SportType.RUNNING, SportType.STRENGTH), words);
        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), request.capture());
        assertThat(request.getValue().daysOff()).as("spuntato e scritto").containsExactlyInAnyOrder(DayOfWeek.SATURDAY,
                DayOfWeek.MONDAY);
        assertThat(request.getValue().wishes()).isEqualTo(read);
        assertThat(redirect.getFlashAttributes().get("planNoteSaid")).asList().extracting("key")
                .containsExactly("trainingPlan.note.rule.off", "trainingPlan.note.rule.easy", "trainingPlan.note.rule.sport");
    }

    @Test
    @DisplayName("verso una mezza le sedute dure le sceglie il blocco della gara: il turno letto non arriva al piano, e non si spunta")
    void aRaceBlockKeepsItsOwnHardRuns() {
        PlanWishes read = new PlanWishes(Set.of(), Map.of(), Set.of(), false, false, Map.of(),
                List.of(PlanWishes.HardRun.THRESHOLD, PlanWishes.HardRun.INTERVALS));
        String words = "alterna una settimana soglia e una ripetute";
        when(reader.read(eq(ATHLETE), any(), eq(words))).thenReturn(new PlanNoteReader.Read(read, null));

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save("RACE", null, "RUNNING", null, "settimane", "8", null, null, null, "Mezza di prova", "2027-03-07",
                "HALF_MARATHON", (short) 4, null, null, null, null, null, List.of(), null, null, null,
                List.of("", "MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SUNDAY"),
                words, Map.of(), Locale.ITALIAN, redirect);

        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), request.capture());
        assertThat(request.getValue().wishes().runs()).isEmpty();
        assertThat(redirect.getFlashAttributes().get("planNoteSaid")).as("the turn was the only rule, and it is not kept")
                .isNull();
    }

    @Test
    @DisplayName("senza parole niente lettura; con una lettura mancata il piano nasce lo stesso, e lo dice")
    void noWordsNoCall() {
        send("   ");
        verify(reader, never()).read(any(), any(), any());

        when(reader.read(any(), any(), any())).thenReturn(new PlanNoteReader.Read(PlanWishes.NONE, "trainingPlan.note.unread"));
        RedirectAttributesModelMap redirect = send("domenica corsa");
        assertThat(redirect.getFlashAttributes().get("planNoteKey")).isEqualTo("trainingPlan.note.unread");
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("trainingPlan.created");
    }
}
