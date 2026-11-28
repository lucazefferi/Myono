package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ConcurrentModel;

import app.myono.dto.AthleteNow;
import app.myono.dto.GymCoachReply;
import app.myono.model.BodyArea;
import app.myono.model.DashboardBox;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.DashboardCommentService;
import app.myono.service.PainFollowUp;
import app.myono.controller.DashboardCommentController;

/**
 * <b>Nessun consiglio del giorno finché il dolore non è detto</b> (Luca, 14/10: «Il coach non deve caricare nessun
 * consiglio del giorno finché l'utente non ha compilato il report sui dolori, in modo che appena l'utente ha compilato
 * il report sui dolori, il coach può aggiornare il consiglio del giorno basandosi sui dolori segnalati. Quindi evitiamo
 * il doppio calcolo»). La home con «Come va?» non chiede consigli, e la richiesta che li scrive da sola non li scrive -
 * nemmeno da una pagina rimasta aperta da prima. Il cibo sì: /diet scrive il suo come sempre.
 */
class NoAdviceBeforeThePainIsToldTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("la home con «Come va?»: nessun consiglio da chiedere, e nemmeno la domanda di quali lo sarebbero")
    void theHomeAsksForNoAdvice() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(new PainFollowUp.Ask(BodyArea.CALF,
                BodyArea.Side.RIGHT, "Polpaccio", "Polpaccio, lato destro", "Lunedì 12/10", 3, false, "martedì 06/10")));

        String page = home.render(Map.of());

        assertThat(page).as("nessun riquadro chiede il suo consiglio al caricamento").doesNotContain("load delay:");
        // Su ogni forma: con quella a due argomenti il controllo guardava un metodo che la home non usa dal 19/10, ed era verde
        // comunque (23/10); e il 20/11 la home è passata da cinque a sei argomenti. Una forma sola torna vacua al prossimo cambio.
        verify(home.comments, never()).needingAdvice(any(), any(), any(), any(), any(), any());
        verify(home.comments, never()).needingAdvice(any(), any(), any(), any(), any());
        verify(home.comments, never()).needingAdvice(any(), any());
    }

    private static DashboardCommentController controller(DashboardCommentService comments, boolean painDue) {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        AthleteClock clock = mock(AthleteClock.class);
        AthleteNow now = new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 14), LocalTime.of(8, 0));
        when(clock.now(ATHLETE)).thenReturn(now);
        PainFollowUp pains = mock(PainFollowUp.class);
        when(pains.askDue(ATHLETE, now)).thenReturn(painDue);
        return new DashboardCommentController(comments, current, pains, clock, new app.myono.service.AthleteTouches(), org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class));
    }

    @Test
    @DisplayName("la richiesta che scrive da sola: niente con un dolore da dire, il cibo sì, e con il dolore detto tutto")
    void theAutomaticRequestWritesNothingYet() {
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.generate(any(), any(), anyBoolean())).thenReturn(GymCoachReply.answered("ok"));

        controller(comments, true).comment("load", true, true, new ConcurrentModel());
        verify(comments, never()).generate(any(), eq(DashboardBox.LOAD), anyBoolean());

        controller(comments, true).comment("nutrition", true, true, new ConcurrentModel());
        verify(comments).generate(ATHLETE, DashboardBox.NUTRITION, true);

        controller(comments, false).comment("load", true, true, new ConcurrentModel());
        verify(comments).generate(ATHLETE, DashboardBox.LOAD, true);
    }

    @Test
    @DisplayName("la carta del mattino: con un dolore da dire non si calcola, nemmeno da una home rimasta aperta da prima")
    void theMorningCardWaitsForThePain() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        AthleteNow now = new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 29), LocalTime.of(8, 0));
        app.myono.controller.CurrentAthlete athlete = mock(app.myono.controller.CurrentAthlete.class);
        when(athlete.now()).thenReturn(now);
        PainFollowUp pains = mock(PainFollowUp.class);
        when(pains.askDue(ATHLETE, now)).thenReturn(true);
        app.myono.service.MorningCheck morning = mock(app.myono.service.MorningCheck.class);
        ConcurrentModel model = new ConcurrentModel();

        new app.myono.controller.MorningCheckController(morning, current, athlete, pains).card(model,
                java.util.Locale.ITALIAN);

        assertThat(model.getAttribute("morning")).isNull();
        verify(morning, never()).card(any(), any(), any());
    }
}
