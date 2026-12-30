package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import app.myono.config.TouchInterceptor;
import app.myono.controller.DashboardCommentController;
import app.myono.dto.BoxAdvice;
import app.myono.dto.GymCoachReply;
import app.myono.model.DashboardBox;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteTouches;
import app.myono.service.DashboardCommentService;

/**
 * I consigli della home aspettano che l'atleta smetta di toccare, e al tetto del giorno resta l'ultimo (04/11).
 *
 * <p>Luca, sul consiglio riscritto cinque volte in sei minuti mentre compilava il check-up, applicava «Riorganizza» e
 * cambiava le ore: <i>«aspettare che smetti di toccare, lo porterei a 5 minuti»</i>. E su un beta tester al tetto: <i>«non
 * gli appare un messaggio rosso di errore [...] ma gli rimane l'ultimo consiglio valido, con scritto in fondo tetto
 * giornaliero raggiunto, attendi»</i>. Il controller vero, e il frammento reso con quello che il controller scrive.
 */
class TheAdviceWaitsForTheAthleteTest {

    private final UUID athlete = UUID.randomUUID();
    private final DashboardCommentService comments = mock(DashboardCommentService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final AthleteTouches touches = new AthleteTouches();
    private final BoxAdvice today = new BoxAdvice("<p>Oggi corsa facile.</p>", Instant.now().minusSeconds(600),
            LocalDate.now(), false, 1, "x");

    TheAdviceWaitsForTheAthleteTest() {
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "l@example.com", "Luca", Role.USER));
        when(currentUser.find()).thenReturn(java.util.Optional.of(new CurrentUser(athlete, "l@example.com", "Luca",
                Role.USER)));
        when(comments.stored(any())).thenReturn(new java.util.EnumMap<>(Map.of(DashboardBox.LOAD, today)));
    }

    private DashboardCommentController controller() {
        app.myono.service.AthleteClock clock = mock(app.myono.service.AthleteClock.class);
        when(clock.now(athlete)).thenReturn(app.myono.dto.AthleteNow.in(java.time.ZoneId.systemDefault()));
        return new DashboardCommentController(comments, currentUser, mock(app.myono.service.PainFollowUp.class),
                clock, touches, mock(app.myono.service.AiBudgetGuard.class));
    }

    @Test
    @DisplayName("appena toccato qualcosa il consiglio di oggi resta, non attenuato, e il riquadro richiede dopo")
    void theAdviceWaitsWhileTheAthleteTouches() {
        touches.touched(athlete, Instant.now().minusSeconds(60));
        ExtendedModelMap model = new ExtendedModelMap();
        controller().comment("load", true, true, model);

        verify(comments, never()).generate(any(), any(), anyBoolean());
        long wait = (Long) model.getAttribute("boxQuietMs");
        assertThat(wait).isBetween(Duration.ofMinutes(3).toMillis(), Duration.ofMinutes(4).toMillis());
        model.addAttribute("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String markup = AWithheldAnswerLeavesTheBoxEmptyTest.render(model);
        assertThat(markup).contains("Oggi corsa facile.").doesNotContain("is-superseded")
                .containsPattern("hx-trigger=\"load delay:2[0-9]{5}ms\"")
                // E in silenzio (07/11, Luca: «Elimina questa scritta orribile!»): niente «Si aggiorna fra poco».
                .doesNotContain("dashboard.comment.settling").doesNotContain("Si aggiorna fra poco");
    }

    @Test
    @DisplayName("fermo da cinque minuti, o senza un consiglio di oggi, si scrive subito")
    void quietOrEmptyWritesNow() {
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.answered("<p>Nuovo.</p>"));
        touches.touched(athlete, Instant.now().minus(AthleteTouches.QUIET).minusSeconds(1));
        controller().comment("load", true, true, new ExtendedModelMap());

        touches.touched(athlete, Instant.now());
        when(comments.stored(any())).thenReturn(new java.util.EnumMap<>(DashboardBox.class));
        controller().comment("load", true, true, new ExtendedModelMap());
        verify(comments, org.mockito.Mockito.times(2)).generate(athlete, DashboardBox.LOAD, true);
    }

    /** Davide, 30/12: «Perch rimane consiglio di ieri?». The pain told after the check-up was a touch, and yesterday's advice stayed. */
    @Test
    @DisplayName("il consiglio di ieri non aspetta che l'atleta smetta di toccare: quello di oggi si scrive subito")
    void yesterdaysAdviceDoesNotWait() {
        BoxAdvice yesterday = new BoxAdvice("<p>Oggi la palestra è fatta.</p>", Instant.now().minus(Duration.ofDays(1)),
                LocalDate.now().minusDays(1), false, 1, "x");
        when(comments.stored(any())).thenReturn(new java.util.EnumMap<>(Map.of(DashboardBox.LOAD, yesterday)));
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.answered("<p>Nuovo.</p>"));
        touches.touched(athlete, Instant.now().minusSeconds(5));

        controller().comment("load", true, true, new ExtendedModelMap());

        verify(comments).generate(athlete, DashboardBox.LOAD, true);
    }

    @Test
    @DisplayName("al tetto del giorno resta l'ultimo consiglio, con la riga grigia del tetto e niente di rosso")
    void theCapKeepsTheLastAdvice() {
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.unavailable("dashboard.comment.error.dailyCap"));
        ExtendedModelMap model = new ExtendedModelMap();
        controller().comment("load", true, true, model);

        model.addAttribute("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String markup = AWithheldAnswerLeavesTheBoxEmptyTest.render(model);
        assertThat(markup).contains("Oggi corsa facile.").contains("dashboard.comment.capped")
                .doesNotContain("alert-error").doesNotContain("dashboard.comment.error.dailyCap");
    }

    @Test
    @DisplayName("è un tocco ogni gesto che salva; non le richieste che la pagina fa da sola, né una lettura")
    void whatCountsAsATouch() throws Exception {
        TouchInterceptor interceptor = new TouchInterceptor(touches, currentUser);
        for (String automatic : new String[] {"/dashboard/comment/load", "/api/health/steps", "/oggi/mattino"}) {
            interceptor.preHandle(new MockHttpServletRequest("POST", automatic), new MockHttpServletResponse(), null);
        }
        interceptor.preHandle(new MockHttpServletRequest("GET", "/planned"), new MockHttpServletResponse(), null);
        assertThat(touches.stillTouching(athlete, Instant.now())).isZero();

        interceptor.preHandle(new MockHttpServletRequest("POST", "/planned/ripianifica/giorno"), new MockHttpServletResponse(), null);
        assertThat(touches.stillTouching(athlete, Instant.now())).isGreaterThan(Duration.ofMinutes(4));
    }

    /**
     * Il check-up non fa aspettare, e cancella l'attesa dei tocchi di prima (Luca, 04/11: <i>«Dopo check-up deve sempre
     * aggiornarsi immediatamente il consiglio in testa»</i>): tornando sulla home il consiglio si riscrive subito.
     */
    @Test
    @DisplayName("il check-up, da tutte e due le porte, toglie l'attesa: il consiglio si riscrive subito")
    void aCheckUpEndsTheWait() throws Exception {
        TouchInterceptor interceptor = new TouchInterceptor(touches, currentUser);
        for (String door : new String[] {"/check-in", "/check-up"}) {
            interceptor.preHandle(new MockHttpServletRequest("POST", "/planned/ripianifica/giorno"), new MockHttpServletResponse(), null);
            assertThat(touches.stillTouching(athlete, Instant.now())).isPositive();
            interceptor.preHandle(new MockHttpServletRequest("POST", door), new MockHttpServletResponse(), null);
            assertThat(touches.stillTouching(athlete, Instant.now())).as(door).isZero();
        }
    }

    /** Davide, 19/11: il consiglio fermo alle 23 di ieri, senza una parola: un 500 a una richiesta della pagina non cambia niente a schermo. */
    @Test
    @DisplayName("una scrittura che solleva non lascia la pagina muta: il consiglio che c'e', con la frase")
    void aFailedWriteSaysSo() {
        when(comments.generate(any(), any(), anyBoolean())).thenThrow(new IllegalStateException("boom"));
        ExtendedModelMap model = new ExtendedModelMap();

        controller().comment("load", true, true, model);

        assertThat(model.getAttribute("boxCommentError")).isEqualTo("dashboard.comment.error.failed");
        assertThat(model.getAttribute("boxCommentPending")).isEqualTo(false);
        assertThat(model.getAttribute("boxAdvice")).isSameAs(today);
    }
}
