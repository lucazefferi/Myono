package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import app.myono.model.WorkoutExerciseLog.SetFigures;

/**
 * La domanda sopra un esercizio della seduta quando, con questa scheda, l'atleta l'aveva già fatto con un altro (Luca,
 * 19/10: «deve ricordarmi che lo avevo sostituito, e con quale esercizio [...] se più di uno mostrarli tutti»).
 *
 * <p>Due momenti. {@link #isAsking()}: l'esercizio è ancora quello della scheda, e si propongono le sostituzioni di prima
 * ({@link #options}, la più recente prima). {@link #isKeeping()}: l'atleta ne ha ripresa una, e si chiede se metterla nella
 * scheda al posto di {@link #planName}, per sempre.
 *
 * @param planName il nome dell'esercizio della scheda
 * @param taken    l'esercizio ripreso, nel secondo momento; null nel primo
 */
public record PastSwapOffer(String planName, List<Option> options, String taken) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PastSwapOffer {
        options = options == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(options));
    }

    public boolean isAsking() {
        return taken == null;
    }

    public boolean isKeeping() {
        return taken != null;
    }

    /**
     * Un esercizio fatto al posto di quello della scheda, com'era l'ultima volta.
     *
     * @param key  la sua chiave ({@link ExerciseKey}): è quella che il bottone rimanda, e che il server cerca fra le sue
     * @param when il giorno dell'ultima volta, nel fuso dell'atleta
     * @param sets le serie di allora: le spuntate, o tutte se nessuna lo era
     */
    public record Option(String key, String name, String catalogId, LocalDate when, List<SetFigures> sets) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Option {
            sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
        }

        /** Il giorno di allora, «12/10»: è già nel fuso dell'atleta, e la pagina lo scrive così com'è. */
        public String whenText() {
            return when.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM"));
        }

        /** Il carico più alto di allora com'è scritto nella lingua della pagina («7,5»), o null se non ne aveva. */
        public String topWeightText(java.util.Locale locale) {
            BigDecimal top = topWeight();
            return top == null ? null
                    : new java.text.DecimalFormat("0.##", java.text.DecimalFormatSymbols.getInstance(locale)).format(top);
        }

        /** Il carico più alto di allora, o null se non ne aveva: «7,5 kg» accanto al nome. */
        public BigDecimal topWeight() {
            return sets.stream().map(SetFigures::weightKg).filter(java.util.Objects::nonNull)
                    .max(BigDecimal::compareTo).orElse(null);
        }
    }
}
