package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La parte della spesa che l'app fa da sola (27/11) è una regola sola scritta in due posti: {@link AiBudgetGuard#isUnprompted}
 * per le chiamate di oggi che il guardiano conta, e i tre modelli come testo nella query della pagina «Utenti». Se si
 * allontanano, la riga «Automatica» dice una cifra che il guardiano non conta, senza che niente diventi rosso. Fino al 01/12
 * c'era anche la query della spesa prima di oggi, quando la parte era della settimana.
 */
class TheUnpromptedShareIsOneRuleTest {

    /**
     * La riga «Automatica» della pagina «Utenti» (30/11), che conta la stessa parte nella sua query: un fatto del sorgente,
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
        assertThat(source.split("c\\.feature NOT LIKE '" + AiBudgetGuard.ASKED_ADVICE_PREFIX + "%'", -1)).hasSize(4);
    }

    @Test
    @DisplayName("sono automatici i commenti, i messaggi della giornata e la domanda su una nota; il resto no")
    void theRowsThatCount() {
        assertThat(AiBudgetGuard.isUnprompted("advice:box-load")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("advice:effectiveness")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("service:day-open")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("service:day-sleep")).isTrue();
        assertThat(AiBudgetGuard.isUnprompted("service:note-follow-up")).isTrue();

        assertThat(AiBudgetGuard.isUnprompted("advice:asked-box-nutrition"))
                .as("il bottone del cibo lo preme l'atleta (01/12)").isFalse();
        assertThat(AiBudgetGuard.isUnprompted("advice:asked-box-load")).as("il consiglio dopo la chat").isFalse();
        assertThat(AiBudgetGuard.isUnprompted("service:chat-compaction")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("service:exercise-load")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("chat")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted("photo:chat")).isFalse();
        assertThat(AiBudgetGuard.isUnprompted(null)).isFalse();
    }
}
