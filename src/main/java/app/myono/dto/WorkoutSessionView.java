package app.myono.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One workout, as the tracker and its finished recap read it.
 *
 * @param aiSummary the coach's cached analysis of the whole session, safe HTML; null until the
 *                  workout is finished
 * @param statedMinutes how long the athlete says it lasted, for a workout written up afterwards;
 *                  null when the clock decides (S-080)
 * @param sport     lo sport della seduta: la palestra, o quello di una scheda a blocchi (V154, 09/10)
 * @param blocks    i blocchi di una seduta a blocchi; vuoto per la palestra
 * @param live      i totali di una corsa registrata dal vivo (V158, 10/10); null su ogni altra seduta
 * @param lighter   partita nella settimana di scarico di un piano, con i carichi più leggeri (V195, 03/11): il tracker lo
 *                  dice una volta, in cima
 * @param free      una «Palestra libera» (14/11): una seduta di palestra senza scheda. Il tracker non offre «Memorizza per
 *                  prossime sedute», che non avrebbe una scheda dove tenere, e dice che alla fine chiede se tenerla
 */
public record WorkoutSessionView(UUID id, String planName,
        Instant startedAt, Instant finishedAt, String notes, String aiSummary,
        List<WorkoutExerciseLogView> exercises, Integer statedMinutes, app.myono.model.SportType sport,
        List<WorkoutBlockLogView> blocks, LiveTotals live, boolean lighter, boolean free) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WorkoutSessionView {
        blocks = blocks == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(blocks));
        exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
    }

    /** Una seduta di una scheda, o comunque non libera: le viste costruite prima del 14/11, nelle prove. */
    public WorkoutSessionView(UUID id, String planName, Instant startedAt, Instant finishedAt, String notes,
            String aiSummary, List<WorkoutExerciseLogView> exercises, Integer statedMinutes,
            app.myono.model.SportType sport, List<WorkoutBlockLogView> blocks, LiveTotals live, boolean lighter) {
        this(id, planName, startedAt, finishedAt, notes, aiSummary, exercises, statedMinutes, sport, blocks, live, lighter,
                false);
    }

    /** Una seduta come tutte, senza lo scarico: le viste costruite prima del 03/11, nelle prove. */
    public WorkoutSessionView(UUID id, String planName, Instant startedAt, Instant finishedAt, String notes,
            String aiSummary, List<WorkoutExerciseLogView> exercises, Integer statedMinutes,
            app.myono.model.SportType sport, List<WorkoutBlockLogView> blocks, LiveTotals live) {
        this(id, planName, startedAt, finishedAt, notes, aiSummary, exercises, statedMinutes, sport, blocks, live, false);
    }

    /** Una seduta di uno sport, senza i totali dal vivo: tutte tranne la corsa dal vivo. */
    public WorkoutSessionView(UUID id, String planName, Instant startedAt, Instant finishedAt, String notes,
            String aiSummary, List<WorkoutExerciseLogView> exercises, Integer statedMinutes,
            app.myono.model.SportType sport, List<WorkoutBlockLogView> blocks) {
        this(id, planName, startedAt, finishedAt, notes, aiSummary, exercises, statedMinutes, sport, blocks, null);
    }

    /**
     * I totali di una corsa dal vivo: il tempo che ha contato il telefono, e i metri del GPS o quelli scritti dall'atleta.
     *
     * @param distanceM i metri del GPS o quelli scritti dall'atleta, o null: solo il tempo
     * @param movingS   il tempo senza le pause: il «Tempo» del riepilogo, quello che l'orologio della corsa contava
     * @param typed     se i metri li ha scritti l'atleta - il tapis roulant, i rulli, la cyclette (V159, lotto 1b)
     */
    public record LiveTotals(Integer distanceM, int movingS, int pauses, boolean typed) {

        /** Se c'e' una distanza: del GPS o scritta a mano. */
        public boolean hasDistance() {
            return distanceM != null;
        }

        /** Se la distanza l'ha misurata il GPS del telefono. */
        public boolean gps() {
            return distanceM != null && !typed;
        }

        /** «8,02», due decimali come l'anello della corsa; null senza distanza (del GPS o scritta a mano). */
        public String kmLabel(java.util.Locale locale) {
            if (distanceM == null) {
                return null;
            }
            java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(locale);
            format.setMinimumFractionDigits(2);
            format.setMaximumFractionDigits(2);
            return format.format(distanceM / 1000.0);
        }

        /** «40:12», o «1:02:05» oltre l'ora. */
        public String timeLabel() {
            return movingS >= 3600
                    ? "%d:%02d:%02d".formatted(movingS / 3600, (movingS % 3600) / 60, movingS % 60)
                    : "%02d:%02d".formatted(movingS / 60, movingS % 60);
        }

        /**
         * Il passo medio al chilometro sul tempo in movimento, «5:01»; null senza distanza, o oltre l'ora al chilometro
         * ({@link Pace#storable}), come nello storico: dieci metri in cinquanta minuti scrivevano «5000:00».
         */
        public String paceLabel() {
            if (distanceM == null || distanceM <= 0) {
                return null;
            }
            return Pace.perKm(Pace.storable(movingS * 1000.0 / distanceM));
        }

        /** La velocita' media in km/h, «24,6», per la bici; null senza distanza. */
        public String speedLabel(java.util.Locale locale) {
            if (distanceM == null || distanceM <= 0) {
                return null;
            }
            java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(locale);
            format.setMinimumFractionDigits(1);
            format.setMaximumFractionDigits(1);
            return format.format(distanceM / (double) movingS * 3.6);
        }
    }

    /**
     * Se e' una seduta registrata dal vivo: ha i suoi totali. La corsa libera nessun blocco, le ripetute dal vivo (lotto 2)
     * quelli della scheda.
     */
    public boolean isRecordedLive() {
        return live != null;
    }

    /** Una seduta di palestra: le viste costruite prima del 09/10, nelle prove. */
    public WorkoutSessionView(UUID id, String planName, Instant startedAt, Instant finishedAt, String notes,
            String aiSummary, List<WorkoutExerciseLogView> exercises, Integer statedMinutes) {
        this(id, planName, startedAt, finishedAt, notes, aiSummary, exercises, statedMinutes,
                app.myono.model.SportType.STRENGTH, List.of(), null);
    }

    /** Se si disegna il tracker a blocchi: lo sport non e' la palestra. */
    public boolean usesBlocks() {
        return sport != null && sport.usesBlocks();
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    /** Only the exercises that were actually trained, for the recap. */
    public List<WorkoutExerciseLogView> exercisesTrained() {
        return exercises.stream().filter(WorkoutExerciseLogView::wasTrained).toList();
    }

    /**
     * When the workout started, in epoch milliseconds, for the counter in the tracker.
     *
     * <p>A number rather than a formatted time because the only reader is a script, and a script
     * parsing a printed date is a script that breaks the first time somebody changes the format.
     */
    public long startedAtEpochMs() {
        return startedAt.toEpochMilli();
    }

    /**
     * How long this workout has lasted, as {@code h:mm:ss}.
     *
     * <p>Rendered by the server so the counter reads correctly before any script runs, and stays
     * correct if none ever does. On a finished workout this is the final duration and nothing moves
     * it; while it is running it is the time up to this render, and app.js takes over from there.
     *
     * <p>On a finished workout it is the recorded duration, under «Durata» in the head: the figure
     * ticking upwards during the session is the one the athlete finds there at the end, or they watch
     * one number for an hour and are shown another. Since 26/09 it is the only place the recap says
     * how long: «62 min» beside «Cosa hai fatto» said the same thing a second time, in another shape.
     *
     * <p>Clamped at zero. An athlete correcting the start time can type one in the future, and a
     * counter running backwards is a bug that looks like a haunting.
     */
    public String elapsedLabel() {
        java.time.Duration spent = java.time.Duration.between(
                startedAt, finishedAt != null ? finishedAt : Instant.now());
        long seconds = Math.max(0L, spent.getSeconds());
        return "%d:%02d:%02d".formatted(seconds / 3600, (seconds % 3600) / 60, seconds % 60);
    }

    /** Le serie spuntate, o su una seduta a blocchi le ripetute: il numero grande del contatore. */
    public long completedSets() {
        if (usesBlocks()) {
            return blocks.stream().mapToLong(WorkoutBlockLogView::done).sum();
        }
        return exercises.stream().flatMap(e -> e.sets().stream())
                .filter(WorkoutSetLogView::completed).count();
    }

    public long totalSets() {
        if (usesBlocks()) {
            return blocks.stream().mapToLong(block -> block.reps().size()).sum();
        }
        return exercises.stream().mapToLong(e -> e.sets().size()).sum();
    }

    /** Il primo blocco con una ripetuta ancora da spuntare: il trattino largo della barra, come per gli esercizi. */
    public WorkoutBlockLogView firstUnfinishedBlock() {
        return blocks.stream().filter(block -> !block.allDone()).findFirst().orElse(null);
    }

    /**
     * Il primo esercizio con una serie ancora da spuntare e non concluso: il trattino largo della barra in cima. Null a
     * seduta finita.
     */
    public WorkoutExerciseLogView firstUnfinishedExercise() {
        return exercises.stream().filter(exercise -> !exercise.allSetsDone() && !exercise.concluded())
                .findFirst().orElse(null);
    }

    /**
     * Il primo esercizio non concluso: la carta che il tracker apre da sé. Era sempre il primo, e dal 21/10 un esercizio
     * concluso non si riapre - «apre il successivo» (Luca) - quindi il primo che resta da fare.
     */
    public WorkoutExerciseLogView firstExerciseToDo() {
        return exercises.stream().filter(exercise -> !exercise.concluded()).findFirst().orElse(null);
    }
}
