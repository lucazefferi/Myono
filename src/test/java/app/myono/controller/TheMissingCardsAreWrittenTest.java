package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCalendar;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * Le schede di palestra che mancano a un piano le scrive Myono come schede vere (02/11, Luca: *«Le schede "Nuove", o quelle
 * che mancano, le scrive Myono come schede vere»*; `docs/lavoro/DA-FARE.md` §65 passo 4): con «Nuove» tutte, con meno schede
 * spuntate che palestre quelle che mancano, dopo il piano, e si attaccano al piano. Senza palestra, niente.
 */
class TheMissingCardsAreWrittenTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private final PlanBookService book = mock(PlanBookService.class);
    private final GymBuilder builder = mock(GymBuilder.class);
    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final PlanBookController controller;

    TheMissingCardsAreWrittenTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(book, programme, mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), builder, mock(app.myono.service.WeekAvailabilityService.class));
        when(programme.isAvailable()).thenReturn(true);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0));
    }

    /** Nothing asked about the cards, and the two runs of the plan beside them, so the coach knows whose legs they are (23/12). */
    private static final app.myono.dto.GymBrief RUNS_TOO = app.myono.dto.GymBrief.forAPlan(3)
            .withBeside(List.of(new app.myono.dto.DisciplineMix.Part(app.myono.model.SportType.RUNNING, 2)));

    /** Corsa due volte e palestra tre, con le schede scelte dal modulo. */
    private RedirectAttributesModelMap send(String schede, List<String> ticked) {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, "STRENGTH", null, "settimane", "8", null, null, null, null, null, null,
                (short) 5, null, null, null, null, null, List.of("RUNNING"), schede, ticked, null, null, null,
                Map.of("volte_STRENGTH", "3", "volte_RUNNING", "2"), Locale.ITALIAN, redirect);
        return redirect;
    }

    @Test
    @DisplayName("«Nuove, me le scrive Myono» con tre palestre: Myono ne scrive tre, e si attaccano al piano")
    void newOnesAreAllWritten() {
        List<UUID> written = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        when(builder.writeForAPlan(ATHLETE, 3, List.of(), RUNS_TOO)).thenReturn(written);
        when(book.attachMyonoCards(ATHLETE, PLAN, written)).thenReturn(Optional.of(new PlanCalendar.Written(24, 0, 0)));

        RedirectAttributesModelMap redirect = send("nuove", List.of(UUID.randomUUID().toString()));

        verify(builder).writeForAPlan(ATHLETE, 3, List.of(), RUNS_TOO);
        verify(book).attachMyonoCards(ATHLETE, PLAN, written);
        assertThat(redirect.getFlashAttributes().get("writtenCount")).isEqualTo(24);
    }

    @Test
    @DisplayName("«Uso le mie» con una scheda per tre palestre: Myono scrive le due che mancano, accanto a quella spuntata")
    void theMissingOnesAreWritten() {
        UUID legs = UUID.randomUUID();
        send("mie", List.of(legs.toString()));

        // Accanto alla scheda spuntata: le due che mancano la completano (03/11, «hai Gambe → scrive una parte alta»).
        verify(builder).writeForAPlan(ATHLETE, 2, List.of(legs), RUNS_TOO);
    }

    @Test
    @DisplayName("tre schede per tre palestre, o un piano senza palestra: Myono non scrive niente")
    void nothingIsMissing() {
        send("mie", List.of(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString()));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, "RUNNING", null, "settimane", "8", null, null, null, null, null, null,
                (short) 3, null, null, null, null, null, null, null, null, null, null, null, Map.of(), Locale.ITALIAN, redirect);

        verify(builder, never()).writeForAPlan(eq(ATHLETE), anyInt(), org.mockito.ArgumentMatchers.anyList(), any());
        assertThat(redirect.getFlashAttributes().get("writtenCount")).as("e le sedute sono quelle del piano").isEqualTo(16);
    }

    /**
     * Dopo «Crea il piano» la pagina del piano dice in grande che si adatta, e con il piano da questa settimana chiede i
     * giorni (04/11, Luca: «Quando creo un nuovo piano deve essere scritto bello grande che si riadatterà ogni volta alle mie
     * disponibilità»; mock B).
     */
    @Test
    @DisplayName("dopo «Crea il piano»: la carta «si adatta a te», e i giorni solo se parte da questa settimana")
    void aNewPlanSaysItAdapts() {
        RedirectAttributesModelMap now = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, "RUNNING", null, "settimane", "8", null, null, null, null, null, null,
                (short) 3, null, null, null, null, null, null, null, null, null, null, null, Map.of(), Locale.ITALIAN, now);
        assertThat(now.getFlashAttributes().get("planAdapts")).isEqualTo(true);
        assertThat(now.getFlashAttributes().get("planThisWeek")).isEqualTo(true);

        RedirectAttributesModelMap next = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, "RUNNING", null, "settimane", "8", null, null, null, null, null, null,
                (short) 3, null, null, null, "next", null, null, null, null, null, null, null, Map.of(), Locale.ITALIAN, next);
        assertThat(next.getFlashAttributes().get("planAdapts")).isEqualTo(true);
        assertThat(next.getFlashAttributes().get("planThisWeek")).isEqualTo(false);
    }

    @Test
    @DisplayName("il tetto dei piani aperti, rifiutato dal modulo, dice il numero")
    void theCapSaysItsNumber() {
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(null, "trainingPlan.error.tooMany", null));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        controller.save("IMPROVE_SPORT", null, "RUNNING", null, "settimane", "8", null, null, null, null, null, null,
                (short) 3, null, null, null, null, null, null, null, null, null, null, null, Map.of(), Locale.ITALIAN, redirect);
        assertThat(redirect.getFlashAttributes().get("planError")).isEqualTo("trainingPlan.error.tooMany");
        assertThat(redirect.getFlashAttributes().get("planErrorArg")).isEqualTo(PlanBookService.MOST_OPEN);
    }
}
