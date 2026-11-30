package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import app.myono.repository.AiCallRepository;

/**
 * La parte della spesa che l'app fa da sola (27/11) è una regola sola scritta in due posti: {@link AiBudgetGuard#isUnprompted}
 * per le chiamate di oggi, e i tre modelli come testo nella query della spesa prima di oggi
 * ({@link AiCallRepository#spentInTheMonthBefore}). Se si allontanano, un commento scritto ieri non conta più nella parte
 * della settimana e il tetto lascia passare quello che dovrebbe fermare, senza che niente diventi rosso.
 */
class TheUnpromptedShareIsOneRuleTest {

    @Test
    @DisplayName("la query della spesa conta le stesse righe di isUnprompted")
    void theQueryNamesTheSameRows() throws NoSuchMethodException {
        Method month = AiCallRepository.class.getMethod("spentInTheMonthBefore", UUID.class, Instant.class, Instant.class,
                Instant.class, String.class);
        String query = month.getAnnotation(Query.class).value();

        assertThat(query).contains("c.feature LIKE '" + AiBudgetGuard.ADVICE_PREFIX + "%'")
                .contains("c.feature LIKE '" + AiBudgetGuard.DAY_MESSAGE_PREFIX + "%'")
                .contains("c.feature = '" + AiBudgetGuard.NOTE_FOLLOW_UP + "'");
    }

    /**
     * E la riga «Automatica» della pagina «Utenti» (30/11), che conta la stessa parte nella sua query: un fatto del sorgente,
     * perché la query è SQL nativo in un metodo che prende array per atleta. Le tre corsie, tre volte (entrata, cache, uscita).
     */
    @Test
    @DisplayName("la query della pagina «Utenti» conta le stesse righe")
    void theAdminPageNamesTheSameRows() throws java.io.IOException {
        String source = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/myono/repository/AdminUsersRepository.java"));
        assertThat(source.split("c\\.feature LIKE '" + AiBudgetGuard.ADVICE_PREFIX + "%'", -1)).hasSize(4);
        assertThat(source.split("c\\.feature LIKE '" + AiBudgetGuard.DAY_MESSAGE_PREFIX + "%'", -1)).hasSize(4);
        assertThat(source.split("c\\.feature = '" + AiBudgetGuard.NOTE_FOLLOW_UP + "'", -1)).hasSize(4);
    }

    @Test
    @DisplayName("sono automatici i commenti, i messaggi della giornata e la domanda su una nota; il resto no")
    void theRowsThatCount() {
        assertThat(AiBudgetGuard.isUnprompted("advice:box-load")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("advice:effectiveness")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("service:day-open")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("service:day-sleep")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("service:note-follow-up")).isTrue();

        assertThat(AiBudgetGuard.isUnprompted("service:chat-compaction")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("service:exercise-load")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("chat")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("photo:chat")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted(null)).isFalse();
    }
}
