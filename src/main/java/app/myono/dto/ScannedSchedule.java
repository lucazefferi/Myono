package app.myono.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What was read off a photograph of a schedule, before any of it reaches the database.
 *
 * <p>Failure is a value rather than an exception, the same choice {@link ChatReply} and
 * {@link GymCoachReply} make: the athlete pointing a camera at a gym printout should be told "I
 * could not read that, try a straighter photo" and keep their schedule, not meet an error page
 * (spec §9.10).
 *
 * <p>Nothing here holds the image. The bytes are read from the upload, sent to the model and
 * dropped when the request ends — they are never written to disk and never stored in a column.
 *
 * @param exercises  what was recognised, in the order it appeared on the page; empty when nothing
 *                   was read
 * @param messageKey i18n key explaining why there is nothing; null on success
 */
public record ScannedSchedule(List<ScannedExercise> exercises, String messageKey) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ScannedSchedule {
        exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
    }

    public static ScannedSchedule read(List<ScannedExercise> exercises) {
        return new ScannedSchedule(List.copyOf(exercises), null);
    }

    public static ScannedSchedule unavailable(String messageKey) {
        return new ScannedSchedule(List.of(), messageKey);
    }

    /** True when the model answered and something usable came back. */
    public boolean isRead() {
        return messageKey == null && !exercises.isEmpty();
    }

    /**
     * One exercise as it was printed on the page.
     *
     * @param notes come si esegue, in una riga o due, e vive nella colonna {@code notes} della
     *     scheda — la stessa che l'atleta può riscrivere dal costruttore. Su una scheda
     *     fotografata è quasi sempre null: sul foglio del suo istruttore non c'è scritto come si
     *     fa una panca. Su una scritta da Myono c'è, ed è metà del motivo per cui serve: una
     *     scheda per chi non ne ha mai avuta una è anche la prima volta che fa quei movimenti
     * @param catalogId l'esercizio del catalogo (05/10): dal 28/11 lo sceglie il coach che progetta la scheda, per
     *     id, e il server tiene solo un id che il catalogo dell'atleta ha ({@code GymCardCheck}); o null: una foto
     *     scrive un nome, e il nome si collega da sé ({@code CatalogLink.byName}). Con l'id la scheda nasce
     *     collegata per scelta, non per somiglianza
     * @param effort how hard it is pushed (21/12): null no target, 0 to failure, 1 to 5 repetitions in reserve
     */
    public record ScannedExercise(String name, List<ScannedSet> sets, String notes, String catalogId, String muscle,
            boolean singleLimb, Short effort) implements java.io.Serializable {

        /** Le collezioni copiate: vedi il commento dentro. */
        public ScannedExercise {
            // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
            sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
        }

        /**
         * Senza il gruppo scelto e senza il lato singolo (11/12): tutto quello che non viene dall'editor della scheda. Un
         * record salvato prima, letto da una sessione, ha i due campi vuoti: la serializzazione dei record li lascia così.
         */
        public ScannedExercise(String name, List<ScannedSet> sets, String notes, String catalogId) {
            this(name, sets, notes, catalogId, null, false, null);
        }

        /** With the group and the side, without how hard it is pushed: the hand-written rows (21/12). */
        public ScannedExercise(String name, List<ScannedSet> sets, String notes, String catalogId, String muscle,
                boolean singleLimb) {
            this(name, sets, notes, catalogId, muscle, singleLimb, null);
        }

        /**
         * «4 × 4-6» on the closed card (21/12, the mock of RIR and CED), when every set has the same repetitions; null
         * otherwise, and the card says how many sets.
         */
        public String glance() {
            if (sets == null || sets.isEmpty() || sets.get(0) == null || sets.get(0).reps() == null
                    || sets.get(0).reps().isBlank()) {
                return null;
            }
            String reps = sets.get(0).reps().strip();
            boolean same = sets.stream().allMatch(set -> set != null && set.reps() != null && reps.equals(set.reps().strip()));
            return same ? sets.size() + " × " + reps : null;
        }

        /** The same exercise, pushed this hard (21/12): the coach's card. */
        public ScannedExercise withEffort(Short how) {
            return new ScannedExercise(name, sets, notes, catalogId, muscle, singleLimb, app.myono.model.Effort.valid(how));
        }

        /** Un esercizio letto o scritto per nome: una foto, la chat, lo scrittore senza catalogo. */
        public ScannedExercise(String name, List<ScannedSet> sets, String notes) {
            this(name, sets, notes, null);
        }
    }

    /**
     * One set. Every field is optional because real schedules leave them out — "Panca piana 4x8"
     * says nothing about weight, and a bodyweight exercise never will. A rest can be a range, «90/120»
     * ({@code restUpToSeconds}, the longer end; 01/11).
     */
    public record ScannedSet(String reps, BigDecimal weightKg, Short restSeconds, Short restUpToSeconds) implements java.io.Serializable {

        /** A set with one rest, or none: the coach's writers and every set before 01/11. */
        public ScannedSet(String reps, BigDecimal weightKg, Short restSeconds) {
            this(reps, weightKg, restSeconds, null);
        }

        /** Il recupero nella scatola della creazione guidata: «90», o «90/120» per un intervallo; null senza. */
        public String restForInput() {
            return new SetFields.Rest(restSeconds, restUpToSeconds).forInput();
        }

        /**
         * Il carico nella scatola della creazione guidata, come nella scheda e nel tracker: «62,5» in italiano, senza
         * gli zeri della colonna; null senza carico. Era {@code weightKg} grezzo, «62.5» in ogni lingua (DA-FARE §23).
         */
        public String weightForInput(java.util.Locale locale) {
            return SetDescription.kg(weightKg, locale);
        }
    }
}
