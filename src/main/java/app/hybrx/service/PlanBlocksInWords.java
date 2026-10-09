package app.hybrx.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.hybrx.dto.BlockFields;
import app.hybrx.dto.BlockSummary;
import app.hybrx.dto.PlanBlockView;
import app.hybrx.dto.TrainingPlanView;

/**
 * Una scheda a blocchi in una riga per il prompt: «warm-up 2 km at 6:00/km; 6 x 1000 m at 4:38/km, 90 s recovery;
 * cool-down 10:00. Total 10 km, about 55 min» (V149, DA-FARE §37 L5).
 *
 * <p>Prima Java, poi il modello ({@code src/main/java/app/hybrx/service/CLAUDE.md}): i chilometri e i minuti li conta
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

    private static String of(PlanBlockView block) {
        StringBuilder words = new StringBuilder(block.kind().name().toLowerCase(Locale.ROOT).replace("warmup", "warm-up")
                .replace("cooldown", "cool-down"));
        words.append(' ');
        if (block.repeats() > 1) {
            words.append(block.repeats()).append(" x ");
        }
        if (block.distanceM() != null) {
            words.append(block.distanceM() >= 1000 && block.distanceM() % 100 == 0 && block.repeats() == 1
                    ? BigDecimal.valueOf(block.distanceM(), 3).stripTrailingZeros().toPlainString() + " km"
                    : block.distanceM() + " m");
        } else if (block.durationS() != null) {
            words.append(BlockFields.clock(block.durationS()));
        }
        if (block.station() != null) {
            words.append(' ').append(block.station().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        }
        if (block.target() != null && !block.target().isBlank()) {
            words.append(" at ").append(block.target().strip());
        }
        if (block.recoveryS() != null && block.repeats() > 1) {
            words.append(", ").append(block.recoveryS()).append(" s recovery");
        }
        return words.toString().strip();
    }
}
