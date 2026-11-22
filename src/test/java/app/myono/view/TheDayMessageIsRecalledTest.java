package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ChatDay;
import app.myono.dto.ChatMessageView;
import app.myono.model.AppSection;
import app.myono.model.ChatMessage;

/**
 * Il buongiorno e la buonanotte non si perdono nella chat (10/11, Luca: <i>«I messaggi buongiorno e buonanotte sono buoni il
 * problema è che con chat corta ogni nuovo messaggio lo manda indietro e si perdono anche io non li avevo visti»</i>, con lo
 * spazio a sinistra di «Chiedi a Myono» cerchiato).
 *
 * <p>Due cose: una pastiglia in quello spazio che porta al messaggio della giornata di oggi (A), e la chat che si apre sul
 * primo messaggio del coach non ancora visto invece che in fondo (B).
 */
class TheDayMessageIsRecalledTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static ChatMessageView coach(String text, Instant at, ChatMessage.OfTheDay ofTheDay) {
        return new ChatMessageView(true, text, at, List.of(), null, null, null, null, ofTheDay);
    }

    private static ChatMessageView athlete(String text, Instant at) {
        return new ChatMessageView(false, text, at, List.of(), null, null, null, null, null);
    }

    private static String page(List<ChatMessageView> messages) {
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.messagesOf(any(), any(), anyInt())).thenReturn(messages);
        String main = CoachPages.render(chat.get("/chat/" + UUID.randomUUID(), Map.of()));
        return main.substring(main.indexOf("<main"));
    }

    @Test
    @DisplayName("il segno della giornata sta sul messaggio, e non diventa un collegamento a una sezione")
    void theMarkTravelsWithTheMessage() {
        ChatMessage message = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ChatMessage.Role.ASSISTANT, "Buongiorno!");
        assertThat(message.ofTheDay()).isNull();

        message.offerSections(List.of(AppSection.values()[0]));
        message.markOfTheDay(ChatMessage.OfTheDay.CLOSING);

        assertThat(message.ofTheDay()).isEqualTo(ChatMessage.OfTheDay.CLOSING);
        assertThat(message.offeredSections()).as("il segno non è una sezione").containsExactly(AppSection.values()[0]);
    }

    @Test
    @DisplayName("la pastiglia porta all'ultimo messaggio della giornata di oggi; ieri e senza, niente")
    void theLastOfTodayIsRecalled() {
        Instant now = Instant.now();
        ChatMessageView opening = coach("Buongiorno! ☀️", now, ChatMessage.OfTheDay.OPENING);
        ChatMessageView checkUp = coach("Visto che hai dormito poco…", now, ChatMessage.OfTheDay.CHECKUP);
        ChatMessageView answer = coach("Una risposta", now, null);

        assertThat(ChatDay.lastOfToday(ChatDay.group(List.of(opening, athlete("Ok", now), checkUp, answer), java.time.ZoneId.of("Europe/Rome"))))
                .as("l'ultimo dei messaggi della giornata, non l'ultima risposta").isSameAs(checkUp);
        assertThat(ChatDay.lastOfToday(ChatDay.group(List.of(answer), java.time.ZoneId.of("Europe/Rome")))).isNull();
        ChatMessageView yesterday = coach("Buonanotte", now.minus(Duration.ofDays(1)), ChatMessage.OfTheDay.CLOSING);
        assertThat(ChatDay.lastOfToday(ChatDay.group(List.of(yesterday), java.time.ZoneId.of("Europe/Rome")))).as("solo di oggi").isNull();
    }

    @Test
    @DisplayName("la pastiglia è nella testata, prima del titolo, e l'ancora è sul messaggio, una volta")
    void thePillLeadsToTheMessage() {
        Instant now = Instant.now();
        String main = page(List.of(coach("Buongiorno! ☀️ Visto che il ginocchio…", now, ChatMessage.OfTheDay.OPENING),
                athlete("Grazie", now), coach("Prego", now, null)));

        String top = TemplatePages.element(main, "class=\"page-top");
        assertThat(top).contains("href=\"#giornata\"").contains("Buongiorno").contains("<time");
        assertThat(top.indexOf("chat-day-mark")).as("a sinistra del titolo").isLessThan(top.indexOf("<h1"));
        assertThat(main.split("id=\"giornata\"", -1)).as("un'ancora sola").hasSize(2);
        int anchor = main.indexOf("id=\"giornata\"");
        assertThat(main.indexOf("Visto che il ginocchio")).as("dentro al buongiorno").isGreaterThan(anchor);
        assertThat(main.indexOf("Grazie")).isGreaterThan(main.indexOf("Visto che il ginocchio"));
    }

    @Test
    @DisplayName("senza messaggio della giornata oggi, nessuna pastiglia e nessuna ancora")
    void withoutItNothing() {
        Instant now = Instant.now();
        String main = page(List.of(coach("Buonanotte 🌙", now.minus(Duration.ofDays(1)), ChatMessage.OfTheDay.CLOSING),
                coach("Prego", now, null)));

        assertThat(main).doesNotContain("chat-day-mark").doesNotContain("id=\"giornata\"");
    }

    /**
     * L'apertura sul primo nuovo (B): lo script parte da lì al caricamento e arrivando senza ricaricare, e al {@code load} non
     * torna in fondo sopra a un dito che sta già leggendo. Quello che si vede lo guarda il banco con il browser.
     */
    @Test
    @DisplayName("la chat si apre sul primo messaggio nuovo, non in fondo")
    void itOpensOnTheFirstNew() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8);
        int start = js.indexOf("document.addEventListener('DOMContentLoaded', function () {\n    mossa = false;");
        assertThat(start).as("il caricamento parte dal primo nuovo").isPositive();
        assertThat(js.substring(start, start + 200)).contains("toStart();").doesNotContain("toBottom(false);");
        assertThat(js).contains("t.querySelector('.bubble.is-new')");
    }
}
