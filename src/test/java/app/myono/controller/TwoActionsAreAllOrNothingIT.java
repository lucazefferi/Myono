package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;

/**
 * Più azioni con un sì, sulla catena vera: tutte o nessuna (09/11).
 *
 * <p>Luca: <i>«Deve poter eseguire doppie azioni assieme»</i>. Un pacchetto di proposte ({@code ACTIONS_TOGETHER}) si
 * conferma con il bottone «Sì» come una proposta sola, e {@code CoachOperations.confirmPendingChange} le applica in una
 * transazione: se una non si può applicare, torna indietro anche quello che le altre avevano già scritto. Le prove con i
 * finti vedono il risultato; il ritorno indietro lo vede solo il database vero.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class TwoActionsAreAllOrNothingIT extends DatabaseIntegrationTestBase {

    // Niente fornitore finto né @DynamicPropertySource: il «Sì» non chiama il modello (lo prova
    // AButtonUnderAProposalIsNeverPaidIT), e una configurazione sua sarebbe un contesto di Spring in più nella cache,
    // con le sue connessioni - il 09/11 la CI di main ha finito quelle del PostgreSQL (76a2822d).

    @Autowired private MockMvc mvc;
    @Autowired private UserAccountRepository users;
    @Autowired private JdbcTemplate jdbc;

    private UUID athleteId;

    @AfterEach
    void cleanUp() {
        if (athleteId != null) {
            users.deleteById(athleteId);
        }
    }

    @Test
    @DisplayName("due gare in un pacchetto: un «Sì», e sono segnate tutte e due")
    void bothAreApplied() throws Exception {
        CurrentUserPrincipal athlete = anAthlete();
        UUID conversation = aPackage(athlete.userId(), race("Mezza di prova", 20), race("Dieci di prova", 40));

        decide(athlete, conversation, "yes");

        assertThat(count("SELECT count(*) FROM athlete_events WHERE user_id = ?")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT pending_action_type FROM chat_conversations WHERE id = ?", String.class,
                conversation)).as("il pacchetto è chiuso").isNull();
        assertThat(lastCoachMessage(conversation)).startsWith("Fatto, tutte e 2:");
    }

    @Test
    @DisplayName("la seconda non si può applicare: nemmeno la prima resta scritta")
    void oneRefusedLeavesNothingWritten() throws Exception {
        CurrentUserPrincipal athlete = anAthlete();
        UUID conversation = aPackage(athlete.userId(), race("Mezza di prova", 20),
                "{\"type\":\"NO_LONGER_A_THING\",\"payload\":\"{}\",\"summary\":\"Una cosa che non si può più fare.\"}");

        decide(athlete, conversation, "yes");

        assertThat(count("SELECT count(*) FROM athlete_events WHERE user_id = ?"))
                .as("la gara scritta dalla prima è tornata indietro con la seconda").isZero();
        assertThat(lastCoachMessage(conversation)).startsWith("Non ho applicato niente")
                .contains("Una cosa che non si può più fare.");
    }

    private static String race(String title, int inDays) {
        String day = LocalDate.now().plusDays(inDays).toString();
        String payload = "{\"isoDay\":\"" + day + "\",\"kind\":\"RACE\",\"title\":\"" + title + "\",\"note\":null}";
        return "{\"type\":\"EVENT_CREATE\",\"payload\":" + jsonString(payload) + ",\"summary\":\"Segnare gara «" + title
                + "».\"}";
    }

    private static String jsonString(String raw) {
        return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Una conversazione con un pacchetto vivo, scritto come lo scrive {@code CoachPendingActions}. */
    private UUID aPackage(UUID athlete, String... parts) {
        UUID conversation = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO chat_conversations (id, user_id, title, created_at, pending_action_type,
                    pending_action_payload, pending_action_summary, pending_action_created_at)
                VALUES (?, ?, 'Due cose', now(), 'ACTIONS_TOGETHER', ?, '1. Prima.\n2. Seconda.', now())
                """, conversation, athlete, "[" + String.join(",", parts) + "]");
        return conversation;
    }

    private void decide(CurrentUserPrincipal athlete, UUID conversation, String decision) throws Exception {
        mvc.perform(multipart("/chat/messages").param("conversationId", conversation.toString())
                .param("decision", decision)
                // Come il browser: una sessione viva e la lunghezza del corpo, che UploadGate chiede a ogni multipart.
                .session(new org.springframework.mock.web.MockHttpSession()).content(new byte[256])
                .with(user(athlete)).with(csrf())).andReturn();
    }

    private String lastCoachMessage(UUID conversation) {
        return jdbc.queryForObject("""
                SELECT content FROM chat_messages WHERE conversation_id = ? AND role = 'ASSISTANT'
                 ORDER BY created_at DESC LIMIT 1
                """, String.class, conversation);
    }

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class, athleteId);
        return n == null ? 0 : n;
    }

    private CurrentUserPrincipal anAthlete() {
        athleteId = UUID.randomUUID();
        String email = athleteId + "@example.com";
        UserAccount account = new UserAccount(athleteId, email, "unused-test-hash", "Test athlete", Instant.now());
        account.setBirthDate(LocalDate.of(1990, 1, 1));
        account.setAccountStatus(AccountStatus.ACTIVE);
        ReflectionTestUtils.setField(account, "onboardingDoneAt", Instant.now());
        account.setTimeZone("Europe/Rome");
        users.saveAndFlush(account);
        return new CurrentUserPrincipal(new CurrentUser(athleteId, email, "Test athlete", Role.USER),
                "unused-test-hash", app.myono.model.AccountStatus.ACTIVE);
    }
}
