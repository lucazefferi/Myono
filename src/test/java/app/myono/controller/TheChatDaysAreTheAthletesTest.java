package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.ChatDay;
import app.myono.dto.ChatMessageView;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.ChatHistoryService;
import app.myono.service.ChatService;
import app.myono.service.CoachActionTurns;
import app.myono.service.CoachNudges;
import app.myono.service.CoachUnread;
import app.myono.service.DashboardCommentService;

/**
 * La chat divide i messaggi con la mezzanotte dell'atleta (22/11, Luca, pensando agli atleti all'estero): era quella di
 * Roma per tutti, e un atleta a New York che scrive alle otto di sera leggeva il messaggio sotto il giorno dopo, perché a
 * Roma erano le due di notte.
 */
class TheChatDaysAreTheAthletesTest {

    /** Le 23:30 di sabato 21 a Roma, le 17:30 a New York. */
    private static final Instant SATURDAY_EVENING = Instant.parse("2026-11-21T22:30:00Z");
    /** Le 2 di domenica 22 a Roma, le 20 di sabato 21 a New York. */
    private static final Instant TWO_IN_ROME = Instant.parse("2026-11-22T01:00:00Z");

    @Test
    @DisplayName("a New York le otto di sera sono ancora sabato: un giorno solo; a Roma due")
    void theDayEndsAtTheAthletesMidnight() {
        List<ChatMessageView> thread = List.of(message("Com'è andata?", SATURDAY_EVENING), message("Bene!", TWO_IN_ROME));

        assertThat(ChatDay.group(thread, ZoneId.of("America/New_York"))).extracting(ChatDay::date)
                .containsExactly(LocalDate.of(2026, 11, 21));
        assertThat(ChatDay.group(thread, ZoneId.of("Europe/Rome"))).extracting(ChatDay::date)
                .containsExactly(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 22));
    }

    @Test
    @DisplayName("la pagina della chat chiede il fuso all'orologio dell'atleta")
    void theChatPageAsksTheAthletesClock() {
        UUID athlete = UUID.randomUUID();
        UUID thread = UUID.randomUUID();
        ChatHistoryService history = mock(ChatHistoryService.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class, RETURNS_DEEP_STUBS);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "atleta@example.test", "Atleta", Role.USER));
        when(history.mostRecentConversationId(athlete)).thenReturn(Optional.of(thread));
        when(history.messagesOf(org.mockito.ArgumentMatchers.eq(thread), org.mockito.ArgumentMatchers.eq(athlete),
                anyInt())).thenReturn(List.of(message("Com'è andata?", SATURDAY_EVENING), message("Bene!", TWO_IN_ROME)));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(athlete)).thenReturn(ZoneId.of("America/New_York"));
        ChatController controller = new ChatController(mock(ChatService.class), history, currentUser,
                mock(MessageSource.class), mock(CoachActionTurns.class), mock(PhotoUploadLimit.class), mock(PhotoIntake.class),
                mock(DashboardCommentService.class, RETURNS_DEEP_STUBS), new app.myono.util.RateLimiter(), 300,
                mock(app.myono.service.ActivityService.class), new PhotoBatches(), mock(CoachNudges.class),
                mock(CoachUnread.class), clock);

        ExtendedModelMap model = new ExtendedModelMap();
        controller.chatPage(model, null);

        @SuppressWarnings("unchecked")
        List<ChatDay> days = (List<ChatDay>) model.get("chatDays");
        assertThat(days).extracting(ChatDay::date).containsExactly(LocalDate.of(2026, 11, 21));
    }

    @Test
    @DisplayName("«Oggi» e «Ieri» si dicono rispetto all'oggi dell'atleta")
    void todayIsTheAthletes() {
        ZoneId tokyo = ZoneId.of("Asia/Tokyo");
        List<ChatDay> days = ChatDay.group(List.of(message("Ieri", Instant.now().minus(java.time.Duration.ofDays(1))),
                message("Adesso", Instant.now())), tokyo);

        assertThat(days.get(days.size() - 1).isToday()).isTrue();
        assertThat(days.get(days.size() - 1).date()).isEqualTo(LocalDate.now(tokyo));
        assertThat(days.get(0).isYesterday()).isTrue();
    }

    private static ChatMessageView message(String text, Instant at) {
        return new ChatMessageView(false, text, at, List.of(), null, null, null, null, null);
    }
}
