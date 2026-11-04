package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatMessageView;
import app.hybrx.model.AppSection;

/**
 * <b>Il coach apre i fogli che si compilano</b> (04/11, Luca, con la cattura: «Apri inserimento pasto», e la risposta «Non posso
 * aprire direttamente l'inserimento del pasto da qui; ti ho messo a disposizione la sezione Dieta»). Fra le destinazioni del
 * coach c'erano solo le pagine; ora ci sono anche il pasto, il peso e l'allenamento scritto a mano, aperti come dal «+», e lo
 * strumento dice al modello di offrirli quando gli si chiede di aprire qualcosa.
 */
class TheCoachOpensTheFormsTest {

    private static final Instant NOW = Instant.parse("2026-11-04T10:34:00Z");

    @Test
    @DisplayName("«Registra un pasto» sotto la risposta apre il foglio del pasto; il peso e l'allenamento il loro")
    void theFormsAreDestinations() throws Exception {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "Apri inserimento pasto", NOW, List.of(), null, null),
                new ChatMessageView(true, "<p>Eccolo.</p>", NOW.plusSeconds(3),
                        List.of(AppSection.MEAL_LOG, AppSection.WEIGH_IN, AppSection.WORKOUT_LOG), null, null)));

        String reply = TemplatePages.element(CoachPages.render(chat.get("/chat/" + thread, Map.of())),
                "id=\"chat-ultimo\"");
        assertThat(reply).contains("href=\"/diet?pasto=true#pasto\"").contains(">Registra un pasto<")
                .contains("href=\"/weight?pesa=true#pesa\"").contains(">Segna il peso<")
                .contains("href=\"/sessions?inserisci#manual-sheet\"").contains(">Registra un allenamento<");
    }

    @Test
    @DisplayName("lo strumento le nomina, e dice di offrirle invece di rispondere che non si può")
    void theToolSaysSo() throws Exception {
        String catalog = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/hybrx/service/AiCoachToolCatalog.java"));
        assertThat(catalog).contains("MEAL_LOG (log a meal)").contains("WEIGH_IN").contains("WORKOUT_LOG")
                .contains("offer it here instead of saying you cannot");
        assertThat(AppSection.named("meal_log")).contains(AppSection.MEAL_LOG);
    }
}
