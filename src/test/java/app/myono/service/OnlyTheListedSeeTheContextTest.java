package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.ChatTurnContext;
import app.myono.model.UserAccount;
import app.myono.repository.ChatTurnContextRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;

/**
 * <b>Il contesto di una risposta lo vedono solo gli account elencati</b> (04/10, Luca: <i>«crea una nuova var,
 * solo le email li vedranno il contesto»</i>): dal 22/11 gli admin, {@code ADMIN_ACCOUNTS} ({@link AdminAccounts}), al
 * posto di {@code AI_CONTEXT_ACCOUNTS}. Per gli altri non si scrive niente e non si legge niente;
 * vuoto, il default, è la funzione spenta e non costa nemmeno una lettura dell'account. E si tiene quattordici
 * giorni.
 */
class OnlyTheListedSeeTheContextTest {

    private static final UUID LISTED = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final ChatTurnContextRepository rows = mock(ChatTurnContextRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);

    private ChatTurnContexts listing(String emails) {
        when(accounts.findById(LISTED)).thenReturn(Optional.of(
                app.myono.TestAccounts.active(new UserAccount(LISTED, "luca@example.com", "hash", "Luca", Instant.now()))));
        when(accounts.findById(OTHER)).thenReturn(Optional.of(
                app.myono.TestAccounts.active(new UserAccount(OTHER, "atleta@example.com", "hash", "Atleta", Instant.now()))));
        return new ChatTurnContexts(rows, app.myono.TestJson.mapper(), new AdminAccounts(accounts, emails));
    }

    private static ChatTurnContext context() {
        return new ChatTurnContext("--- BEGIN ATHLETE DATA ---", "WEIGHT TREND", "You are Myono.", 20,
                List.of(new ChatTurnContext.ToolUse("getRecentWorkouts", "{\"limit\":5}", "{\"workouts\":[]}")));
    }

    @Test
    @DisplayName("l'elenco: per email, senza maiuscole né spazi, e solo chi c'è")
    void onlyTheListed() {
        ChatTurnContexts contexts = listing(" Luca@Example.com , ");

        assertThat(contexts.shownTo(LISTED)).isTrue();
        assertThat(contexts.shownTo(OTHER)).isFalse();
    }

    @Test
    @DisplayName("vuoto, il default: spento, e nemmeno una lettura dell'account")
    void emptyIsOff() {
        ChatTurnContexts contexts = new ChatTurnContexts(rows, app.myono.TestJson.mapper(),
                new AdminAccounts(accounts, ""));

        assertThat(contexts.shownTo(LISTED)).isFalse();
        contexts.keep(UUID.randomUUID(), LISTED, context());
        assertThat(contexts.forReplies(LISTED, List.of(UUID.randomUUID()))).isEmpty();
        verifyNoInteractions(accounts, rows);
    }

    @Test
    @DisplayName("si scrive solo per chi è nell'elenco, con gli strumenti in JSON")
    void keptOnlyForTheListed() {
        ChatTurnContexts contexts = listing("luca@example.com");
        UUID reply = UUID.randomUUID();

        contexts.keep(reply, OTHER, context());
        verify(rows, never()).save(any(), any(), any());

        contexts.keep(reply, LISTED, context());
        ArgumentCaptor<ChatTurnContextRepository.Row> row = ArgumentCaptor.forClass(ChatTurnContextRepository.Row.class);
        verify(rows).save(eq(reply), eq(LISTED), row.capture());
        assertThat(row.getValue().athleteData()).isEqualTo("--- BEGIN ATHLETE DATA ---");
        assertThat(row.getValue().rules()).isEqualTo("You are Myono.");
        assertThat(row.getValue().tools()).contains("\"name\":\"getRecentWorkouts\"");
    }

    @Test
    @DisplayName("si legge solo per chi è nell'elenco, e gli strumenti tornano com'erano")
    void readOnlyForTheListed() throws Exception {
        ChatTurnContexts contexts = listing("luca@example.com");
        UUID reply = UUID.randomUUID();
        when(rows.forMessages(eq(LISTED), anyCollection())).thenReturn(Map.of(reply,
                new ChatTurnContextRepository.Row("data", null, "rules", 3,
                        app.myono.TestJson.mapper().writeValueAsString(context().tools()))));

        assertThat(contexts.forReplies(OTHER, List.of(reply))).isEmpty();
        verify(rows, never()).forMessages(eq(OTHER), anyCollection());

        ChatTurnContext read = contexts.forReplies(LISTED, List.of(reply)).get(reply);
        assertThat(read.tools()).containsExactlyElementsOf(context().tools());
        assertThat(read.historyMessages()).isEqualTo(3);
    }

    @Test
    @DisplayName("la notte toglie quello che ha più di quattordici giorni, a fette")
    void theNightKeepsFourteenDays() {
        ChatTurnContexts contexts = listing("");
        Instant before = Instant.parse("2026-09-20T01:55:00Z");
        when(rows.deleteOlderThan(eq(before), anyInt())).thenReturn(3);

        assertThat(contexts.purgeOlderThan(before).removed()).isEqualTo(3);
        assertThat(ChatTurnContexts.KEPT_FOR.toDays()).isEqualTo(14);
    }

    @Test
    @DisplayName("un risultato lungo si taglia, e lo dice")
    void aLongResultIsCut() {
        String cut = ChatTurnContexts.cut("x".repeat(ChatTurnContexts.RESULT_KEPT + 250), ChatTurnContexts.RESULT_KEPT);

        assertThat(cut).startsWith("x".repeat(ChatTurnContexts.RESULT_KEPT)).endsWith("[250 more characters]");
        assertThat(ChatTurnContexts.cut("corto", 10)).isEqualTo("corto");
    }
}
