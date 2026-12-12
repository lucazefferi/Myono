package app.myono.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import app.myono.model.SportType;

/**
 * One schedule, as the templates read it.
 *
 * <p>A record tree rather than the entities: {@code open-in-view} is off, so an entity in a template
 * fails the moment it touches a lazy field, and a view holding only records cannot write anything by
 * accident (spec §4.4).
 *
 * <p>Purely a template's shape — how many exercises, how many sets — with no notion of progress.
 * Since V12 that belongs to a {@code WorkoutSessionView}: what happened is a different question
 * from what was planned, asked of a different table.
 *
 * <p><b>Lo sport e i blocchi</b> (V149, 08/10): una scheda di palestra ha esercizi, una di ogni altro sport blocchi. I
 * blocchi ci sono solo dove la pagina li legge - la scheda aperta e la libreria - e altrove sono vuoti anche quando la
 * scheda ne ha: la home e l'elenco delle sedute leggono le schede per il nome, e i blocchi sono una lettura in piu'.
 *
 * @param totalSets how many sets this schedule holds in total, for the library card
 * @param blocks    i blocchi in ordine, dove letti; vuoto per la palestra e dove non servono
 * @param myonoWrote se l'ha scritta Myono (V220): «Scegli la scheda» la mette fra le sue
 * @param imported   se è nata da una foto letta (V275): «Scegli la scheda» la mette fra le importate
 * @param createdAt  quando è nata, il giorno e l'ora che «Scegli la scheda» dice sotto il nome; null dove non letta
 */
public record TrainingPlanView(UUID id, String name, String summary,
        List<PlanExerciseView> exercises, long totalSets, SportType sport, List<PlanBlockView> blocks,
        boolean myonoWrote, boolean imported, Instant createdAt, String sportName) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public TrainingPlanView {
        blocks = blocks == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(blocks));
        exercises = exercises == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(exercises));
    }

    /** A card without a written sport name: every card but one of another sport (V285). */
    public TrainingPlanView(UUID id, String name, String summary, List<PlanExerciseView> exercises, long totalSets,
            SportType sport, List<PlanBlockView> blocks, boolean myonoWrote, boolean imported, Instant createdAt) {
        this(id, name, summary, exercises, totalSets, sport, blocks, myonoWrote, imported, createdAt, null);
    }

    public TrainingPlanView(UUID id, String name, String summary, List<PlanExerciseView> exercises, long totalSets,
            SportType sport, List<PlanBlockView> blocks, boolean myonoWrote) {
        this(id, name, summary, exercises, totalSets, sport, blocks, myonoWrote, false, null);
    }

    /** Senza sapere chi l'ha scritta: come fino al 08/11, una scheda dell'atleta. */
    public TrainingPlanView(UUID id, String name, String summary, List<PlanExerciseView> exercises, long totalSets,
            SportType sport, List<PlanBlockView> blocks) {
        this(id, name, summary, exercises, totalSets, sport, blocks, false);
    }

    /** Una scheda di palestra, senza blocchi: la forma di prima di V149, per chi scrive una scheda di palestra. */
    public TrainingPlanView(UUID id, String name, String summary, List<PlanExerciseView> exercises, long totalSets) {
        this(id, name, summary, exercises, totalSets, SportType.STRENGTH, List.of());
    }

    /** Vero quando Myono ha scritto anche il perché: sulle altre schede non c'è nessun perché. */
    public boolean hasSummary() {
        return summary != null && !summary.isBlank();
    }

    /** True when the schedule exists but has nothing in it — the card says so instead of blank. */
    public boolean isEmpty() {
        return sport.usesBlocks() ? blocks.isEmpty() : exercises.isEmpty();
    }

    /** La scheda di palestra nell'editor della bozza, con gli id che «Applica a questa» rimanda ({@link SavedGymDraft}). */
    public SavedGymDraft gymDraft() {
        return SavedGymDraft.of(this);
    }

    /** Fatta di blocchi: ogni sport tranne la palestra ({@link SportType#usesBlocks}). */
    public boolean usesBlocks() {
        return sport.usesBlocks();
    }

    /** I conti dei blocchi, per la riga piccola della libreria e il totale in fondo alla scheda. */
    public BlockSummary blockSummary() {
        return BlockSummary.of(blocks, sport);
    }
}
