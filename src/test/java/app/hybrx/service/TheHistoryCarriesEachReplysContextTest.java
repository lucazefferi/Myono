package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.ChatMessageView;
import app.hybrx.model.ChatMessage;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.repository.ChatTurnContextRepository;
import app.hybrx.repository.UserAccountRepository;

/**
 * La pagina della chat porta a ogni risposta il suo contesto (04/10), letto in una query sola per tutte le
 * risposte della pagina - le domande non ne hanno e non si chiedono.
 */
class TheHistoryCarriesEachReplysContextTest {

    @Test
    @DisplayName("ogni risposta il suo contesto, una lettura sola, e niente sulle domande")
    void eachReplyItsOwn() {
        UUID athlete = UUID.randomUUID();
        UUID thread = UUID.randomUUID();
        ChatMessage question = new ChatMessage(UUID.randomUUID(), thread, athlete, ChatMessage.Role.USER, "FC medio?");
        ChatMessage reply = new ChatMessage(UUID.randomUUID(), thread, athlete, ChatMessage.Role.ASSISTANT, "158 bpm");
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(thread), eq(athlete), any(Pageable.class)))
                .thenReturn(List.of(reply, question));
        ChatTurnContextRepository rows = mock(ChatTurnContextRepository.class);
        when(rows.forMessages(eq(athlete), anyCollection())).thenReturn(Map.of(reply.getId(),
                new ChatTurnContextRepository.Row("--- BEGIN ATHLETE DATA ---", null, "You are Hybrx.", 2, "[]")));
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(athlete)).thenReturn(Optional.of(
                new UserAccount(athlete, "luca@example.com", "hash", "Luca", Instant.now())));
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        when(renderer.toSafeHtml(any())).thenAnswer(call -> call.getArgument(0));

        List<ChatMessageView> views = new ChatHistoryService(mock(ChatRepository.class), messages, renderer,
                new ChatTurnContexts(rows, app.hybrx.TestJson.mapper(), accounts, "luca@example.com"))
                .messagesOf(thread, athlete, 30);

        assertThat(views.get(0).context()).as("la domanda").isNull();
        assertThat(views.get(1).context().athleteData()).isEqualTo("--- BEGIN ATHLETE DATA ---");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<UUID>> asked = ArgumentCaptor.forClass(Collection.class);
        verify(rows).forMessages(eq(athlete), asked.capture());
        assertThat(asked.getValue()).containsExactly(reply.getId());
    }
}
