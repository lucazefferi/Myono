package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.sun.net.httpserver.HttpServer;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;

/**
 * <b>«Sì» e «No» sotto una proposta non pagano mai, sulla catena vera</b> (verifica delle prove del taglio 7,
 * 27/09).
 *
 * <p>Le prove del «non paga» erano su finti: {@code AStaleYesNeverReachesTheModelTest} guarda il servizio con
 * {@code verifyNoInteractions(coach, budget)}, e al livello HTTP {@code ChatService} era tutto finto. Nessuna
 * prova componeva il controller, {@code ChatService}, {@code CoachActionTurns} e {@code CoachOperations} veri,
 * sul database vero, e contava quello che si paga. Qui sì: l'applicazione intera, con PostgreSQL, e il fornitore
 * del modello è un server in questa prova, su 127.0.0.1, che conta le richieste ricevute - una chiamata che
 * scappasse si vedrebbe lì, e nel registro {@code ai_calls}.
 *
 * <p>Il giro: una proposta viva (una gara da segnare), «Sì» la applica una volta e scrive i due turni; un
 * secondo «Sì» - senza script, il doppio tocco - non scrive niente e dice la frase fissa che non invita a
 * richiederla (verifica del server, D1); «No» dopo, lo stesso. Zero richieste al fornitore, zero righe nel
 * registro.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class AButtonUnderAProposalIsNeverPaidIT extends DatabaseIntegrationTestBase {

    /** Il fornitore finto: ogni richiesta che arriva è una chiamata che si sarebbe pagata. */
    private static final AtomicInteger PROVIDER_REQUESTS = new AtomicInteger();
    private static final HttpServer PROVIDER = provider();

    @DynamicPropertySource
    static void theProviderIsHere(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.openai.base-url", () -> "http://127.0.0.1:" + PROVIDER.getAddress().getPort());
        registry.add("spring.ai.openai.api-key", () -> "sk-finta-non-valida");
    }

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
    @DisplayName("«Sì» applica una volta, il secondo «Sì» e il «No» non scrivono: nessuna chiamata, nessuna riga pagata")
    void theButtonsNeverPay() throws Exception {
        CurrentUserPrincipal athlete = anAthlete();
        UUID conversation = aConversationWithAProposal(athlete.userId());
        int requestsBefore = PROVIDER_REQUESTS.get();

        MvcResult yes = decide(athlete, conversation, "yes");
        assertThat(yes.getResponse().getRedirectedUrl()).isEqualTo("/chat#chat-ultimo");
        assertThat(count("SELECT count(*) FROM athlete_events WHERE user_id = ?")).as("la gara, una volta").isEqualTo(1);
        assertThat(count("SELECT count(*) FROM chat_messages WHERE conversation_id = ?", conversation))
                .as("«Sì» e «Fatto»").isEqualTo(2);

        MvcResult again = decide(athlete, conversation, "yes");
        assertThat(again.getResponse().getRedirectedUrl()).isEqualTo("/chat#chat-errore");
        assertThat(again.getFlashMap().get("errorKey")).isEqualTo("chat.action.expired");
        MvcResult no = decide(athlete, conversation, "no");
        assertThat(no.getFlashMap().get("errorKey")).isEqualTo("chat.action.alreadyClosed");

        assertThat(count("SELECT count(*) FROM athlete_events WHERE user_id = ?")).as("sempre una").isEqualTo(1);
        assertThat(count("SELECT count(*) FROM chat_messages WHERE conversation_id = ?", conversation))
                .as("un «Sì» su una proposta chiusa non scrive righe nel filo").isEqualTo(2);
        assertThat(count("SELECT count(*) FROM ai_calls WHERE user_id = ?")).as("nessuna riga nel registro").isZero();
        assertThat(PROVIDER_REQUESTS.get() - requestsBefore).as("nessuna richiesta al fornitore").isZero();
    }

    private MvcResult decide(CurrentUserPrincipal athlete, UUID conversation, String decision) throws Exception {
        return mvc.perform(multipart("/chat/messages").param("conversationId", conversation.toString())
                .param("decision", decision)
                // Come il browser: una sessione viva e la lunghezza del corpo, che UploadGate chiede a ogni multipart.
                .session(new org.springframework.mock.web.MockHttpSession()).content(new byte[256])
                .with(user(athlete)).with(csrf())).andReturn();
    }

    private int count(String sql) {
        return count(sql, athleteId);
    }

    private int count(String sql, UUID id) {
        Integer n = jdbc.queryForObject(sql, Integer.class, id);
        return n == null ? 0 : n;
    }

    /** Un atleta attivo, fatto l'ingresso, con il fuso di Roma. */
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

    /** Una conversazione con una proposta viva, scritta come la scrive il coach: una gara fra venti giorni. */
    private UUID aConversationWithAProposal(UUID athlete) {
        UUID conversation = UUID.randomUUID();
        String day = LocalDate.now().plusDays(20).toString();
        jdbc.update("""
                INSERT INTO chat_conversations (id, user_id, title, created_at, pending_action_type,
                    pending_action_payload, pending_action_summary, pending_action_created_at)
                VALUES (?, ?, 'Segna la gara', now(), 'EVENT_CREATE', ?, 'Segnare gara «Mezza di prova».', now())
                """, conversation, athlete,
                "{\"isoDay\":\"" + day + "\",\"kind\":\"RACE\",\"title\":\"Mezza di prova\",\"note\":null}");
        return conversation;
    }

    /** Un server sul portatile, che risponde 401 come una chiave non valida e conta chi bussa. */
    private static HttpServer provider() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                PROVIDER_REQUESTS.incrementAndGet();
                byte[] body = "{\"error\":{\"message\":\"finto\"}}".getBytes();
                exchange.sendResponseHeaders(401, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException cannot) {
            throw new IllegalStateException(cannot);
        }
    }
}
