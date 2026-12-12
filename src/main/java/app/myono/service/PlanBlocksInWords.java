package app.myono.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.myono.dto.BlockFields;
import app.myono.dto.BlockSummary;
import app.myono.dto.PlanBlockView;
import app.myono.dto.TrainingPlanView;

/**
 * Una scheda a blocchi in una riga per il prompt: «warm-up 2 km at 6:00/km; work 6 x 1000 m at 4:38/km, 90 s recovery;
 * cool-down 10:00. Total 10 km, about 55 min» (V149, DA-FARE §37 L5; le serie diverse una per una da V157).
 *
 * <p>Prima Java, poi il modello ({@code src/main/java/app/myono/service/CLAUDE.md}): i chilometri e i minuti li conta
 * {@link BlockSummary}, e la riga li dice gia' fatti; il modello legge la seduta, non la ricalcola. Senza i blocchi, il
 * modello aveva il nome della scheda e basta, ed e' da li' che parte l'invenzione - la stessa ragione per cui la palestra
 * passa i nomi degli esercizi.
 *
 * <p>In inglese, come il resto del prompt; il bersaglio («4:38/km», «Z2») e' scritto dall'atleta e passa com'e', dal
 * lato dell'atleta del messaggio.
 */
final class PlanBlocksInWords {

    /** Quanti blocchi al piu' nella riga: una scheda ne ha venti, e la riga e' una delle tante del prompt. */
    static final int MOST_BLOCKS = 12;

    private PlanBlocksInWords() {
    }

    static String of(TrainingPlanView plan) {
        List<String> parts = new ArrayList<>();
        for (PlanBlockView block : plan.blocks().stream().limit(MOST_BLOCKS).toList()) {
            parts.add(of(block));
        }
        if (plan.blocks().size() > MOST_BLOCKS) {
            parts.add("(more blocks not listed)");
        }
        if (parts.isEmpty()) {
            return "";
        }
        BlockSummary sum = plan.blockSummary();
        StringBuilder line = new StringBuilder(String.join("; ", parts)).append('.');
        if (sum.km() != null || sum.minutes() != null) {
            line.append(" Total");
            if (sum.km() != null) {
                line.append(' ').append(sum.km().stripTrailingZeros().toPlainString()).append(" km");
            }
            if (sum.minutes() != null) {
                line.append(sum.km() != null ? ", about " : " about ").append(sum.minutes()).append(" min");
            }
            line.append('.');
        }
        return line.toString();
    }

    /**
     * Un blocco: «work 6 x 1000 m at 4:38/km, 90 s recovery» quando le serie sono uguali, e serie per serie quando non lo
     * sono (V157): «work 3 sets: 1000 m at 4:30/km, 90 s recovery + 1000 m at 4:25/km + 2000 m at 4:40/km». Un blocco che
     * nomina un movimento lo dice dopo la misura: «work 50 m sled push», «work barbell thruster at 21 × 43 kg».
     */
    private static String of(PlanBlockView block) {
        StringBuilder words = new StringBuilder(block.kind().name().toLowerCase(Locale.ROOT).replace("warmup", "warm-up")
                .replace("cooldown", "cool-down"));
        // La stazione di Hyrox, o l'esercizio del catalogo che il blocco nomina (V251), col suo nome inglese. Mai tutti e
        // due: un blocco ha un nome solo.
        // A block of another sport is told in words (V285): its title, and how it is done.
        if (block.title() != null) {
            words.append(" \"").append(block.title()).append('"');
        }
        if (block.how() != null) {
            words.append(" (").append(block.how()).append(')');
        }
        String station = block.station() != null
                ? " " + block.station().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                : block.exerciseEn() != null ? " " + block.exerciseEn().toLowerCase(Locale.ROOT).strip() : "";
        if (block.sets().isEmpty() || block.uniform()) {
            PlanBlockView.SetView set = block.sets().isEmpty() ? new PlanBlockView.SetView(null, null, null, null)
                    : block.sets().get(0);
            words.append(' ');
            if (block.count() > 1) {
                words.append(block.count()).append(" x ");
            }
            words.append(measure(set, block.count() == 1)).append(station).append(tail(set, block.count() > 1));
        } else {
            words.append(station).append(' ').append(block.count()).append(" sets: ");
            List<String> sets = new ArrayList<>();
            for (PlanBlockView.SetView set : block.sets()) {
                sets.add(measure(set, false) + tail(set, true));
            }
            words.append(String.join(" + ", sets));
        }
        return words.toString().replaceAll(" +", " ").strip();
    }

    /** La misura di una serie: «1000 m», «2 km», «10:00». */
    private static String measure(PlanBlockView.SetView set, boolean inKm) {
        if (set.distanceM() != null) {
            return inKm && set.distanceM() >= 1000 && set.distanceM() % 100 == 0
                    ? BigDecimal.valueOf(set.distanceM(), 3).stripTrailingZeros().toPlainString() + " km"
                    : set.distanceM() + " m";
        }
        return set.durationS() != null ? BlockFields.clock(set.durationS()) : "";
    }

    /**
     * Il passo e il recupero di una serie, quando contano: « at 4:30/km, 90 s recovery», o a distanza e con il modo
     * (V179): «, 200 m recovery jogging».
     */
    private static String tail(PlanBlockView.SetView set, boolean withRecovery) {
        StringBuilder words = new StringBuilder();
        if (set.target() != null && !set.target().isBlank()) {
            words.append(" at ").append(set.target().strip());
        }
        // Le ripetizioni e i chili (V272): «, 50 reps × 6 kg».
        if (set.reps() != null || set.weightKg() != null) {
            words.append(", ");
            if (set.reps() != null) {
                words.append(set.reps()).append(" reps");
            }
            if (set.weightKg() != null) {
                words.append(set.reps() != null ? " × " : "")
                        .append(set.weightKg().stripTrailingZeros().toPlainString()).append(" kg");
            }
        }
        if (withRecovery && (set.recoveryS() != null || set.recoveryM() != null)) {
            words.append(", ").append(set.recoveryS() != null ? set.recoveryS() + " s" : set.recoveryM() + " m")
                    .append(" recovery");
            if (set.recoveryMode() != null) {
                words.append(' ').append(set.recoveryMode().name().toLowerCase(Locale.ROOT));
            }
        }
        return words.toString();
    }
}
