package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'informativa dice per quanto restano conversazioni, note del coach e registro delle chiamate, con
 * i numeri che il codice usa.
 *
 * <p><b>Scan S-198.</b> Diceva che conversazioni e memoria del coach «restano finché il tuo account
 * esiste», e il codice ne cancella: ogni notte di chi ha più di {@code COMPACT_WHEN_OVER} messaggi
 * si tengono gli ultimi {@link ChatCompactionService#KEEP_RECENT} e i più vecchi diventano una nota;
 * le note scritte dall'applicazione si potano oltre {@link MemoryService#MAX_GENERATED_PER_USER}; e il
 * registro delle chiamate al modello (chi, quale funzione, quando, quanti token) resta
 * {@link NightlyJobs#KEEP_AI_CALLS_FOR} e non era nominato. Numeri letti dalle costanti, così una
 * soglia che cambia fa diventare rossa questa prova invece di far mentire l'informativa.
 */
class ThePolicySaysHowLongConversationsStayTest {

    private static String policy(String language) throws IOException {
        return Files.readString(Path.of("src/main/resources/templates/legal/privacy-policy-" + language + ".html"),
                StandardCharsets.UTF_8).replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("l'italiano dice i 60 messaggi, le 300 note e i 90 giorni del registro")
    void italian() throws IOException {
        assertThat(policy("it"))
                .contains("gli ultimi " + ChatCompactionService.KEEP_RECENT + " messaggi")
                // Anche la soglia, e contando tutte le conversazioni: la pagina diceva «quando una
                // conversazione supera i cento», e il codice le conta insieme (giro 9).
                .contains("superano i " + ChatCompactionService.COMPACT_WHEN_OVER + " messaggi")
                .contains("tutte le tue conversazioni insieme")
                .contains("le " + MemoryService.MAX_GENERATED_PER_USER + " più recenti")
                .contains(NightlyJobs.KEEP_AI_CALLS_FOR.toDays() + " giorni")
                .doesNotContain("conversazioni, memoria del coach e foto del profilo restano finché");
    }

    @Test
    @DisplayName("l'inglese dice le stesse cose")
    void english() throws IOException {
        assertThat(policy("en"))
                .contains("the last " + ChatCompactionService.KEEP_RECENT + " messages")
                .contains("go past " + ChatCompactionService.COMPACT_WHEN_OVER + " messages")
                .contains("the " + MemoryService.MAX_GENERATED_PER_USER + " most recent")
                .contains(NightlyJobs.KEEP_AI_CALLS_FOR.toDays() + " days")
                .doesNotContain("conversations, the coach's memory and your profile photo stay while");
    }
}
