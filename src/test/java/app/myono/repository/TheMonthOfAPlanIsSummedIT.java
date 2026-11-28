package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * La spesa del mese del piano prima di oggi, su un PostgreSQL vero (lotto 4, {@code MonthlySpend}): per modello, la
 * settimana dentro al mese, oggi fuori, le domande della settimana e le foto del mese. Le righe stanno nel 2099, così il
 * mese è solo loro.
 */
@SpringBootTest
@RequiresDocker
class TheMonthOfAPlanIsSummedIT extends DatabaseIntegrationTestBase {

    private static final Instant MONTH = Instant.parse("2099-03-10T09:00:00Z");
    private static final Instant WEEK = Instant.parse("2099-03-16T23:00:00Z");
    private static final Instant DAY = Instant.parse("2099-03-18T23:00:00Z");
    private static final String MINI = "gpt-4.1-mini-2025-04-14";
    private static final String LUNA = "gpt-6-luna-2026-09-22";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCallRepository calls;

    private void call(UUID athlete, Instant at, String feature, String model, Integer in, Integer cached, Integer out) {
        jdbc.update("""
                INSERT INTO ai_calls (id, user_id, feature, created_at, input_tokens, cached_input_tokens,
                                      output_tokens, model)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), athlete, feature, Timestamp.from(at), in, cached, out, model);
    }

    @Test
    @DisplayName("il mese e la settimana prima di oggi, per modello; oggi, prima del mese e gli altri atleti no")
    void theMonthBeforeTodayIsSummed() {
        UUID me = ItUsers.insert(jdbc, "mese-io");
        UUID other = ItUsers.insert(jdbc, "mese-altro");
        call(me, MONTH.plusSeconds(3_600), "chat", MINI, 1_000, 200, 100);
        call(me, MONTH.plusSeconds(7_200), "photo:meal-estimate", MINI, 5_000, 0, 500);
        call(me, WEEK.plusSeconds(60), "chat", MINI, 2_000, 1_000, 200);
        call(me, WEEK.plusSeconds(120), "advice:box-training", LUNA, 3_000, 0, 300);
        call(me, WEEK.plusSeconds(180), "photo:chat", null, null, null, null);
        call(me, WEEK.plusSeconds(240), "note", null, null, null, null);
        call(me, WEEK, "check:chat", LUNA, 400, 0, 4);
        call(me, MONTH.minusSeconds(60), "chat", MINI, 9_000, 0, 900);
        call(me, DAY, "chat", MINI, 7_000, 0, 700);
        call(other, WEEK.plusSeconds(60), "chat", MINI, 4_000, 0, 400);
        // Una foto che il modello non ha letto (24/11, DA-FARE §107): la riga passa a «unread:», e non è più una foto.
        UUID unread = UUID.randomUUID();
        jdbc.update("INSERT INTO ai_calls (id, user_id, feature, created_at) VALUES (?, ?, 'photo:labs-scan', ?)", unread,
                me, Timestamp.from(WEEK.plusSeconds(300)));
        assertThat(calls.markPhotoUnread(unread, "photo:", "unread:")).isEqualTo(1);
        assertThat(calls.markPhotoUnread(unread, "photo:", "unread:")).as("una seconda volta non fa niente").isZero();
        assertThat(jdbc.queryForObject("SELECT feature FROM ai_calls WHERE id = ?", String.class, unread))
                .isEqualTo("unread:labs-scan");

        Map<String, AiCallRepository.MonthSpend> mine = calls.spentInTheMonthBefore(me, MONTH, WEEK, DAY, "chat").stream()
                .collect(Collectors.toMap(row -> String.valueOf(row.getModel()), Function.identity()));

        assertThat(mine).containsOnlyKeys(MINI, LUNA, "null");
        AiCallRepository.MonthSpend mini = mine.get(MINI);
        assertThat(List.of(mini.getMonthInput(), mini.getMonthCached(), mini.getMonthOutput()))
                .as("dal mese a ieri: non prima del mese, non oggi").containsExactly(8_000L, 1_200L, 800L);
        assertThat(List.of(mini.getWeekInput(), mini.getWeekCached(), mini.getWeekOutput()))
                .containsExactly(2_000L, 1_000L, 200L);
        AiCallRepository.MonthSpend luna = mine.get(LUNA);
        assertThat(List.of(luna.getMonthInput(), luna.getWeekInput(), luna.getWeekOutput()))
                .as("il controllo all'inizio esatto della settimana è della settimana").containsExactly(3_400L, 3_400L, 304L);

        long questions = mine.values().stream().mapToLong(AiCallRepository.MonthSpend::getWeekQuestions).sum();
        long photos = mine.values().stream().mapToLong(AiCallRepository.MonthSpend::getWeekPhotos).sum();
        assertThat(questions).as("i messaggi in chat della settimana, non la nota (Luca, 22/11)").isEqualTo(1);
        assertThat(photos).as("le foto della settimana (dal 24/11), anche una senza risposta, non quella non letta")
                .isEqualTo(1);
        assertThat(mine.get("null").getMonthInput()).isZero();
    }

    /**
     * La parte della settimana che l'app spende da sola (27/11, {@code AiBudgetGuard.isUnprompted}): i commenti della Home,
     * i messaggi della giornata, la domanda su una nota; non il resto del servizio, non le domande, non prima della
     * settimana.
     */
    @Test
    @DisplayName("la parte automatica della settimana: commenti, messaggi della giornata e domanda su una nota, e nient'altro")
    void theUnpromptedPartOfTheWeekIsSummed() {
        UUID me = ItUsers.insert(jdbc, "mese-auto");
        call(me, WEEK.plusSeconds(60), "advice:box-load", LUNA, 1_000, 100, 10);
        call(me, WEEK.plusSeconds(120), "service:day-open", LUNA, 2_000, 200, 20);
        call(me, WEEK.plusSeconds(180), "service:note-follow-up", LUNA, 4_000, 400, 40);
        call(me, WEEK.plusSeconds(240), "service:chat-compaction", LUNA, 8_000, 800, 80);
        call(me, WEEK.plusSeconds(300), "chat", LUNA, 16_000, 1_600, 160);
        call(me, MONTH.plusSeconds(60), "advice:box-plans", LUNA, 32_000, 3_200, 320);

        AiCallRepository.MonthSpend luna = calls.spentInTheMonthBefore(me, MONTH, WEEK, DAY, "chat").getFirst();

        assertThat(List.of(luna.getWeekUnpromptedInput(), luna.getWeekUnpromptedCached(), luna.getWeekUnpromptedOutput()))
                .as("il commento, il buongiorno e la nota della settimana; non il riassunto della chat, la domanda, il commento"
                        + " di prima della settimana")
                .containsExactly(7_000L, 700L, 70L);
        assertThat(luna.getWeekInput()).as("e la spesa della settimana li ha tutti").isEqualTo(31_000L);
    }
}
