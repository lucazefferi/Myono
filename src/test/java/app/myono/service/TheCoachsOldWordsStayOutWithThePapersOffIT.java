package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteNow;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.DashboardBox;
import app.myono.repository.ChatRepository;
import app.myono.repository.MedicalReportRepository;

/**
 * With «Analisi e referti» switched off the coach no longer read a report, but it still read its own replies about it, in
 * the chat's history and in the home's cards (security audit, 25/12): what it wrote before the switch stays out of every
 * prompt, and returns with the switch.
 */
@SpringBootTest
@RequiresDocker
class TheCoachsOldWordsStayOutWithThePapersOffIT extends DatabaseIntegrationTestBase {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ChatService chat;
    @Autowired private ChatRepository conversations;
    @Autowired private DashboardCommentService home;
    @Autowired private MedicalReportRepository reports;
    @Autowired private AthleteClock clock;

    @Test
    @DisplayName("switched off, what the coach wrote before stays out of the chat and the home; switched on, it is back")
    void beforeTheSwitch() {
        UUID athlete = ItUsers.insert(jdbc, "referti-spenti");
        reports.grantConsent(athlete, NOW.minus(1, ChronoUnit.DAYS));
        UUID conversation = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title) VALUES (?, ?, 'x')", conversation, athlete);
        message(conversation, athlete, "USER", "com'è il ginocchio?", 40);
        message(conversation, athlete, "ASSISTANT", "Il referto parla del menisco.", 39);
        message(conversation, athlete, "ASSISTANT", "Oggi corri piano.", 5);
        card(athlete, DashboardBox.LOAD, "Visto il referto del menisco.", 30);
        card(athlete, DashboardBox.NUTRITION, "Colazione prima di correre.", 5);
        ChatConversation thread = conversations.findByIdAndUserId(conversation, athlete).orElseThrow();

        assertThat(said(thread, athlete)).contains("menisco").contains("corri piano");
        assertThat(cards(athlete)).contains("menisco").contains("Colazione");

        reports.coach(athlete, false, NOW.minus(20, ChronoUnit.MINUTES));

        assertThat(said(thread, athlete)).doesNotContain("menisco").contains("com'è il ginocchio?").contains("corri piano");
        assertThat(cards(athlete)).doesNotContain("menisco").contains("Colazione");

        reports.coach(athlete, true, NOW);

        assertThat(said(thread, athlete)).contains("menisco");
        assertThat(cards(athlete)).contains("menisco");
    }

    @Test
    @DisplayName("the night's summary of the chat leaves the same replies out, and keeps the athlete's words")
    void theSummary() {
        List<ChatMessage> old = List.of(written(ChatMessage.Role.USER, "mi fa male", NOW.minusSeconds(90)),
                written(ChatMessage.Role.ASSISTANT, "il referto dice menisco", NOW.minusSeconds(80)),
                written(ChatMessage.Role.ASSISTANT, "riposa", NOW.minusSeconds(10)));

        assertThat(ChatCompactionService.transcriptOf(old, Optional.of(NOW.minusSeconds(60))))
                .isEqualTo("USER: mi fa male\nASSISTANT: riposa");
        assertThat(ChatCompactionService.transcriptOf(old, Optional.empty())).contains("menisco");
    }

    private static ChatMessage written(ChatMessage.Role role, String text, Instant when) {
        ChatMessage message = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), role, text);
        ReflectionTestUtils.setField(message, "createdAt", when);
        return message;
    }

    private String said(ChatConversation thread, UUID athlete) {
        return String.join("\n", chat.recentHistory(thread, athlete).stream().map(Message::getText).toList());
    }

    /** The card's own previous words and the other cards', as a card about to be written reads them. */
    private String cards(UUID athlete) {
        StringBuilder text = new StringBuilder();
        AthleteNow now = clock.now(athlete);
        home.appendPreviousAdvice(text, athlete, now, DashboardBox.LOAD);
        home.appendOtherBoxes(text, athlete, now, DashboardBox.LOAD);
        return text.toString();
    }

    private void message(UUID conversation, UUID athlete, String role, String text, int minutesAgo) {
        jdbc.update("INSERT INTO chat_messages (id, conversation_id, user_id, role, content, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), conversation, athlete, role, text, Timestamp.from(NOW.minus(minutesAgo, ChronoUnit.MINUTES)));
    }

    private void card(UUID athlete, DashboardBox box, String text, int minutesAgo) {
        jdbc.update("""
                INSERT INTO dashboard_comments (user_id, box, comment, day, created_at) VALUES (?, ?, ?, ?, ?)
                """, athlete, box.id(), "<p>" + text + "</p>", clock.today(athlete),
                Timestamp.from(NOW.minus(minutesAgo, ChronoUnit.MINUTES)));
    }
}
