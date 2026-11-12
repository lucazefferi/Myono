package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.model.AthleteResult;
import app.myono.model.SportType;
import app.myono.repository.AthleteResultRepository;

/**
 * Gli ultimi test dell'atleta, detti al coach (07/11, Luca: «Correzione 4 ok», cioè i risultati dei test nel prompt).
 *
 * <p>Fino ad allora i risultati dei test li leggevano solo i carichi proposti nelle altre schede di palestra
 * ({@link StrengthTestLoads}) e la proposta del passo dopo un test di corsa: il coach, in chat e quando scrive un piano o una
 * scheda, non sapeva che squat aveva fatto l'atleta al test di martedì. Ora ha, per ogni disciplina, il test più recente degli
 * ultimi sei mesi ({@link LongMemory#DAYS}): le alzate con il massimale stimato (Brzycki, calcolato da Java:
 * {@link StrengthTestLoads#oneRepMax}), o il tempo e la distanza.
 *
 * <p><b>Una classe, per due superfici</b>, come {@link LabFacts}: la chat e chi scrive un piano o una scheda
 * ({@link AthletePortrait}), per la regola dei blocchi del prompt. Una riga per disciplina, i giorni contati da Java.
 */
@Component
public class TestFacts {

    static final String HEADER = "\nLATEST TESTS (the athlete's own test results, newest per discipline; the reference for"
            + " loads and paces)\n";

    static final String INSTRUCTIONS = "  - Read loads and paces against these: a working set is a share of the estimated"
            + " max, a pace a share of the test pace. Say how old a test is when it matters; never recompute the max.\n";

    private final AthleteResultRepository results;

    public TestFacts(AthleteResultRepository results) {
        this.results = results;
    }

    /** Il blocco per questo atleta, o niente senza test negli ultimi sei mesi. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        appendTo(text, results.testsSince(userId, today.minusDays(LongMemory.DAYS)), today);
    }

    static void appendTo(StringBuilder text, List<AthleteResult> newestFirst, LocalDate today) {
        StringBuilder lines = new StringBuilder();
        Set<SportType> told = EnumSet.noneOf(SportType.class);
        for (AthleteResult test : newestFirst) {
            SportType sport = test.getSport();
            if (sport == null || !told.add(sport)) {
                continue;
            }
            String line = lineOf(test);
            if (line.isEmpty()) {
                told.remove(sport);
                continue;
            }
            long days = ChronoUnit.DAYS.between(test.getHappenedOn(), today);
            lines.append("- ").append(sport.name()).append(", ").append(test.getHappenedOn()).append(" (")
                    .append(days).append(days == 1 ? " day ago" : " days ago").append("): ").append(line).append('\n');
        }
        if (lines.isEmpty()) {
            return;
        }
        text.append(HEADER).append(INSTRUCTIONS).append(lines);
    }

    /** Le alzate con il massimale stimato, o il tempo e la distanza; vuoto quando il test non dice niente. */
    static String lineOf(AthleteResult test) {
        List<String> parts = new java.util.ArrayList<>();
        lift(parts, "squat", test.getSquatKg(), test.getSquatReps());
        lift(parts, "bench press", test.getBenchKg(), test.getBenchReps());
        lift(parts, "deadlift", test.getDeadliftKg(), test.getDeadliftReps());
        if (test.getDurationSeconds() != null && test.getDurationSeconds() > 0) {
            String time = clock(test.getDurationSeconds());
            if (test.getDistanceMetres() != null && test.getDistanceMetres().signum() > 0) {
                BigDecimal km = test.getDistanceMetres().divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP)
                        .stripTrailingZeros();
                long perKm = Math.round(test.getDurationSeconds() / km.doubleValue());
                parts.add(km.toPlainString() + " km in " + time + " (" + clock((int) perKm) + "/km)");
            } else {
                parts.add("time " + time);
            }
        }
        if (test.getSplitSeconds() != null && test.getSplitSeconds() > 0) {
            parts.add("split " + clock(test.getSplitSeconds()));
        }
        return String.join("; ", parts);
    }

    private static void lift(List<String> parts, String name, BigDecimal kg, Short reps) {
        if (kg == null || kg.signum() <= 0) {
            return;
        }
        String load = kg.stripTrailingZeros().toPlainString();
        if (reps == null || reps < 1 || reps > 12) {
            parts.add(name + " " + load + " kg");
            return;
        }
        BigDecimal max = StrengthTestLoads.oneRepMax(kg, reps).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros();
        parts.add(name + " " + load + "x" + reps + " (estimated max " + max.toPlainString() + " kg)");
    }

    private static String clock(int seconds) {
        int h = seconds / 3600;
        int m = seconds % 3600 / 60;
        int s = seconds % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }
}
