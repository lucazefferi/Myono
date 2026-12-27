package app.myono.service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.myono.dto.BlockFields;
import app.myono.dto.BlockSummary;
import app.myono.dto.PlanBlockView;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.TrainingPlanView;

/**
 * A schedule in plain words, in the athlete's language, for the share button of the schedules' list (27/12, Davide with an
 * app's screenshot: «Sezione elenco schede ecc le voglio simile a questa»; mock B). The name, then one line per exercise
 * («1. Panca piana: 3 × 10 · 40 kg · recupero 1:30») or per block («Lavoro: 6 × 1000 m a 4:38/km, recupero 1:30»).
 * Written by Java from what is saved, never by the model; {@link PlanBlocksInWords} is the same for the prompt, in English.
 */
@Component
public class PlanAsText {

    private final MessageSource messages;
    private final ExerciseCatalog catalog;

    public PlanAsText(MessageSource messages, ExerciseCatalog catalog) {
        this.messages = messages;
        this.catalog = catalog;
    }

    /** The schedule's text, lines separated by a newline. */
    public String of(TrainingPlanView plan, Locale locale) {
        List<String> lines = new ArrayList<>();
        lines.add(plan.name());
        if (plan.usesBlocks()) {
            plan.blocks().forEach(block -> lines.add(block(block, locale)));
            String total = total(plan.blockSummary(), locale);
            if (!total.isEmpty()) {
                lines.add(total);
            }
        } else {
            int n = 1;
            for (PlanExerciseView exercise : plan.exercises()) {
                lines.add(n++ + ". " + exercise(exercise, locale));
            }
        }
        return String.join("\n", lines);
    }

    /** «Panca piana: 3 × 10 · 40 kg · recupero 1:30», or each set when they differ: «10 × 40 kg, 8 × 45 kg». */
    private String exercise(PlanExerciseView exercise, Locale locale) {
        List<PlanSetView> sets = exercise.sets() == null ? List.of() : exercise.sets();
        if (sets.isEmpty()) {
            return exercise.name();
        }
        PlanSetView first = sets.get(0);
        boolean same = sets.stream().allMatch(set -> Objects.equals(set.reps(), first.reps())
                && sameNumber(set.weightKg(), first.weightKg()));
        List<String> parts = new ArrayList<>();
        if (same) {
            parts.add(first.reps() == null || first.reps().isBlank() ? sets.size() + " ×" : sets.size() + " × " + first.reps().strip());
            if (first.weightKg() != null) {
                parts.add(kg(first.weightKg(), locale));
            }
        } else {
            List<String> each = new ArrayList<>();
            for (PlanSetView set : sets) {
                each.add(oneSet(set, locale));
            }
            parts.add(String.join(", ", each));
        }
        boolean sameRest = sets.stream().allMatch(set -> Objects.equals(set.restSeconds(), first.restSeconds())
                && Objects.equals(set.restUpToSeconds(), first.restUpToSeconds()));
        if (sameRest && first.restSeconds() != null) {
            String rest = BlockFields.clock((int) first.restSeconds())
                    + (first.restUpToSeconds() == null ? "" : "-" + BlockFields.clock((int) first.restUpToSeconds()));
            parts.add(say("plan.text.rest", locale, rest));
        }
        return exercise.name() + ": " + String.join(" · ", parts);
    }

    private static String oneSet(PlanSetView set, Locale locale) {
        String reps = set.reps() == null || set.reps().isBlank() ? null : set.reps().strip();
        if (set.weightKg() == null) {
            return reps == null ? "-" : reps;
        }
        return reps == null ? kg(set.weightKg(), locale) : reps + " × " + kg(set.weightKg(), locale);
    }

    /**
     * «Lavoro: 6 × 1000 m a 4:38/km, recupero 1:30 corsa lenta»; a block that names a movement says it after the measure
     * («Lavoro: 1000 m Sled push»), and a block of another sport has its own title and how it is done.
     */
    private String block(PlanBlockView block, Locale locale) {
        String head = block.title() != null && !block.title().isBlank() ? block.title().strip()
                : say("plan.blocks.kind." + block.kind().name(), locale);
        String named = block.station() != null
                ? say("programme.station." + block.station().name().toLowerCase(Locale.ROOT), locale)
                : catalog.nameOf(block.catalogId(), locale.getLanguage());
        String body;
        if (block.sets().isEmpty() || block.uniform()) {
            PlanBlockView.SetView set = block.sets().isEmpty() ? null : block.sets().get(0);
            StringBuilder words = new StringBuilder();
            if (block.count() > 1) {
                words.append(block.count()).append(" × ");
            }
            words.append(measure(set, block.count() == 1, locale));
            if (named != null) {
                words.append(' ').append(named);
            }
            words.append(tail(set, block.count() > 1, locale));
            body = words.toString();
        } else {
            List<String> sets = new ArrayList<>();
            for (PlanBlockView.SetView set : block.sets()) {
                sets.add(measure(set, false, locale) + tail(set, true, locale));
            }
            body = (named == null ? "" : named + " ") + say("plan.text.sets", locale, block.count(), String.join(" + ", sets));
        }
        if (block.how() != null && !block.how().isBlank()) {
            body = body + " (" + block.how().strip() + ")";
        }
        body = body.replaceAll(" +", " ").strip();
        return body.isEmpty() ? head : head + ": " + body;
    }

    /** The measure of a set: «1000 m», «2 km», «10:00». */
    private static String measure(PlanBlockView.SetView set, boolean inKm, Locale locale) {
        if (set == null) {
            return "";
        }
        if (set.distanceM() != null) {
            return inKm && set.distanceM() >= 1000 && set.distanceM() % 100 == 0
                    ? number(BigDecimal.valueOf(set.distanceM(), 3), locale) + " km"
                    : set.distanceM() + " m";
        }
        return set.durationS() != null ? BlockFields.clock(set.durationS()) : "";
    }

    /** The pace, the reps and kg, and the recovery after the set: « a 4:38/km, recupero 1:30 corsa lenta». */
    private String tail(PlanBlockView.SetView set, boolean withRecovery, Locale locale) {
        if (set == null) {
            return "";
        }
        StringBuilder words = new StringBuilder();
        if (set.target() != null && !set.target().isBlank()) {
            words.append(' ').append(say("plan.text.at", locale, set.target().strip()));
        }
        if (set.reps() != null || set.weightKg() != null) {
            words.append(", ");
            if (set.reps() != null) {
                words.append(set.reps());
            }
            if (set.weightKg() != null) {
                words.append(set.reps() != null ? " × " : "").append(kg(set.weightKg(), locale));
            }
        }
        if (withRecovery && (set.recoveryS() != null || set.recoveryM() != null)) {
            String recovery = set.recoveryS() != null ? BlockFields.clock(set.recoveryS()) : set.recoveryM() + " m";
            if (set.recoveryMode() != null) {
                recovery = recovery + " " + say("plan.blocks.recovery." + set.recoveryMode().name(), locale)
                        .toLowerCase(locale);
            }
            words.append(", ").append(say("plan.text.rest", locale, recovery));
        }
        return words.toString();
    }

    /** «10 km · ~55 min», as under the schedule's name. */
    private String total(BlockSummary sum, Locale locale) {
        List<String> parts = new ArrayList<>();
        if (sum.km() != null) {
            parts.add(say("plan.blocks.km", locale, number(sum.km(), locale)));
        }
        if (sum.minutes() != null) {
            parts.add(say("plan.blocks.minutes", locale, sum.minutes()));
        }
        return String.join(" · ", parts);
    }

    private static String kg(BigDecimal kg, Locale locale) {
        return number(kg, locale) + " kg";
    }

    /** A decimal as the athlete writes it: «62,5» in Italian, never «62.50». */
    private static String number(BigDecimal value, Locale locale) {
        NumberFormat format = NumberFormat.getNumberInstance(locale);
        format.setGroupingUsed(false);
        format.setMaximumFractionDigits(2);
        return format.format(value);
    }

    private static boolean sameNumber(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private String say(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}
