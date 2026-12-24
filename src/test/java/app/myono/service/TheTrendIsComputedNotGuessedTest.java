package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.TrendSet;

/**
 * L'andamento di un esercizio per il coach (31/10, Luca: «deve anche valutare andamento e trend dei carichi, rep rest»):
 * calcolato in Java dalle serie fatte, con il verdetto, i recuperi, le serie lasciate a metà e le note scritte sotto.
 */
class TheTrendIsComputedNotGuessedTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final Instant NOW = Instant.parse("2026-10-30T17:00:00Z");

    /** Una seduta di un esercizio, {@code daysAgo} giorni fa: le serie (kg, ripetizioni), il recupero e la nota. */
    private static List<TrendSet> session(int daysAgo, String kg, String reps, int sets, Short rest, Short planned,
            String note, int undone) {
        UUID sessionId = UUID.randomUUID();
        UUID log = UUID.randomUUID();
        List<TrendSet> rows = new ArrayList<>();
        for (int i = 0; i < sets; i++) {
            rows.add(new TrendSet(sessionId, NOW.minusSeconds(86_400L * daysAgo), log, "Barbell_Bench_Press_-_Medium_Grip",
                    "Panca piana", null, note, new BigDecimal(kg), reps, i < sets - undone, rest, planned));
        }
        return rows;
    }

    private static ExerciseTrends.Trend trend(List<List<TrendSet>> newestFirst) {
        List<TrendSet> rows = new ArrayList<>();
        newestFirst.forEach(rows::addAll);
        return ExerciseTrends.trendOf("Panca piana", ExerciseTrends.sessionsOf(rows, ROME));
    }

    @Test
    @DisplayName("70 → 75 kg in quattro sedute: in salita, con il volume e le date")
    void rising() {
        ExerciseTrends.Trend trend = trend(List.of(session(1, "75", "6", 4, null, null, null, 0),
                session(8, "72.5", "6", 4, null, null, null, 0), session(15, "70", "6", 4, null, null, null, 0),
                session(22, "70", "6", 4, null, null, null, 0)));
        assertThat(trend.verdict()).isEqualTo("rising");
        assertThat(trend.line()).contains("top set 70 kg x 6 -> 75 kg x 6").contains("volume 1680 -> 1800 kg")
                .contains("4 sessions from 2026-10-08 to 2026-10-29");
    }

    @Test
    @DisplayName("lo stesso carico e le stesse ripetizioni per tre sedute: ferma")
    void stalled() {
        assertThat(trend(List.of(session(1, "80", "5", 3, null, null, null, 0), session(5, "80", "5", 3, null, null, null, 0),
                session(9, "80", "5", 3, null, null, null, 0), session(13, "77.5", "5", 3, null, null, null, 0)))
                .verdict()).isEqualTo("stalled");
    }

    @Test
    @DisplayName("da 80 a 72,5 kg: in calo; le serie lasciate a metà e i recuperi lunghi si dicono")
    void fallingWithLongRests() {
        ExerciseTrends.Trend trend = trend(List.of(session(1, "72.5", "6", 4, (short) 180, (short) 120, null, 1),
                session(8, "80", "6", 4, (short) 120, (short) 120, null, 0)));
        assertThat(trend.verdict()).isEqualTo("falling");
        assertThat(trend.line()).contains("sets left undone in 1 of the last 2")
                .contains("rests longer than planned (180s on 120s)");
    }

    @Test
    @DisplayName("le note scritte sotto l'esercizio arrivano con la data, al più tre, dalla più recente")
    void theNotesArrive() {
        ExerciseTrends.Trend trend = trend(List.of(session(1, "70", "6", 3, null, null, "spalla che tira", 0),
                session(8, "70", "8", 3, null, null, null, 0), session(15, "70", "8", 3, null, null, "facile", 0)));
        assertThat(trend.notes()).containsExactly("2026-10-29: spalla che tira", "2026-10-15: facile");
        assertThat(trend.verdict()).as("stesse chili, due ripetizioni in meno").isEqualTo("falling");
    }
}
