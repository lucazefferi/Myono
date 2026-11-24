package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Part;
import app.myono.dto.CatalogWorkout.Step;
import app.myono.dto.PlanBlocksForm.BlockRow;
import app.myono.model.HyroxStation;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * Una versione di un allenamento del catalogo ({@link WorkoutCatalog}) scritta come i blocchi di una scheda, con i passi
 * dell'atleta (24/11, DA-FARE §104, lotto 1): le righe che «Nuovo circuito» mostra e che il salvataggio accetta, come se
 * le avesse scritte l'atleta.
 *
 * <p><b>Come diventa blocchi.</b> Un passo solo ripetuto è un blocco con le sue serie e il recupero fra l'una e l'altra
 * («6 × 500 m, recupero 1:30»). Più passi a giri sono un blocco per passo e per giro, nell'ordine in cui si fanno, con il
 * recupero dopo l'ultimo passo di ogni giro tranne l'ultimo: un blocco non contiene blocchi (V149), e la corsa sotto
 * fatica è proprio «il chilometro, poi la stazione, poi di nuovo il chilometro».
 *
 * <p><b>Il passo di una serie</b> è testo corto, come lo scriverebbe l'atleta: la corsa al suo passo in secondi
 * ({@link Paces}), una stazione con le parole dello sforzo - il peso per quelle che ne hanno uno, il ritmo per le altre -
 * e le ripetizioni davanti («25× peso gara»), perché un blocco misura metri o tempo e i wall ball si contano.
 */
@Component
public class WorkoutBlocks {

    /**
     * I passi di corsa dell'atleta, in secondi al chilometro: il lento, la corsa di gara, la soglia e le ripetute. Li
     * calcola chi chiama dai numeri dell'atleta e dagli scarti dei piani ({@link PlanWriter}).
     */
    public record Paces(int easy, int race, int threshold, int fast) {

        int of(CatalogWorkout.Pace pace) {
            return switch (pace) {
                case EASY -> easy;
                case RACE -> race;
                case THRESHOLD -> threshold;
                case FAST -> fast;
            };
        }
    }

    private final ExerciseCatalog exercises;
    private final MessageSource messages;

    public WorkoutBlocks(ExerciseCatalog exercises, MessageSource messages) {
        this.exercises = exercises;
        this.messages = messages;
    }

    /** I blocchi di {@code version}, nell'ordine in cui si fanno. Le righe non hanno id: la scheda nasce al salvataggio. */
    public List<BlockRow> rows(CatalogWorkout.Version version, Paces paces, Locale locale) {
        List<BlockRow> rows = new ArrayList<>();
        for (Part part : version.parts()) {
            if (part.steps().size() == 1) {
                rows.add(row(part.kind(), part.rounds(), part.steps().get(0), part.restS(), paces, locale));
                continue;
            }
            for (int round = 1; round <= part.rounds(); round++) {
                for (int at = 0; at < part.steps().size(); at++) {
                    boolean rests = at == part.steps().size() - 1 && round < part.rounds();
                    rows.add(row(part.kind(), 1, part.steps().get(at), rests ? part.restS() : null, paces, locale));
                }
            }
        }
        return rows;
    }

    private BlockRow row(Kind kind, int sets, Step step, Integer restS, Paces paces, Locale locale) {
        if (step.isRun()) {
            return BlockRow.uniform(kind, sets, step.run(), null, ScheduleTemplates.km(paces.of(step.pace())), restS,
                    null);
        }
        HyroxStation station = WorkoutCatalog.stationOf(step.exercise());
        return BlockRow.uniform(kind, sets, step.metres(), step.seconds(), target(step, locale), restS,
                station == null ? null : station.name());
    }

    /**
     * «peso gara», «forte», «25× peso gara»: lo sforzo, con le ripetizioni davanti quando la misura sono loro. Corto di
     * proposito: il campo «Passo» è stretto, e «25 rip. · peso gara» ci stava a metà (visto sulla pagina, 24/11).
     */
    String target(Step step, Locale locale) {
        String effort = say("workoutCatalog.effort." + (weighted(step.exercise()) ? "weight." : "pace.")
                + step.effort().name().toLowerCase(Locale.ROOT), locale);
        return step.reps() == null ? effort
                : messages.getMessage("workoutCatalog.reps", new Object[] {step.reps()}, step.reps() + "×", locale) + " "
                        + effort;
    }

    /**
     * Se l'esercizio si fa con un peso che si sceglie - la slitta, i manubri, il sacco, la palla - o no: un ergometro e
     * il corpo libero hanno un ritmo, non un carico.
     */
    private boolean weighted(String exerciseId) {
        CatalogExercise.Equipment equipment = exercises.find(exerciseId).map(CatalogExercise::equipment).orElse(null);
        return equipment != CatalogExercise.Equipment.MACHINE && equipment != CatalogExercise.Equipment.BODY_ONLY
                && equipment != CatalogExercise.Equipment.NONE;
    }

    private String say(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }
}
