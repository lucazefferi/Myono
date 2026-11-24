package app.myono.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Part;
import app.myono.dto.CatalogWorkout.Step;
import app.myono.dto.PlanBlocksForm.BlockRow;
import app.myono.model.HyroxStation;
import app.myono.model.Sex;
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
 * ({@link Paces}), una stazione con il suo sforzo - il peso per quelle che ne hanno uno, il ritmo per le altre - e le
 * ripetizioni davanti («25 × 6 kg»), perché un blocco misura metri o tempo e i wall ball si contano.
 *
 * <p><b>Il peso di gara è in chili</b> quando si sa di chi è (Davide, 24/11: <i>«wall balls e sotto 25 per 6 kg»</i>):
 * quelli della categoria Open per il sesso dell'atleta ({@link #raceKg}). Senza il sesso resta «peso gara», e
 * «leggero» e «pesante» restano parole: di quanto alleggerire non c'è una regola scritta, e un numero inventato qui
 * l'atleta lo caricherebbe.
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

    /**
     * I chili di gara di ogni stazione che ha un peso, categoria Open: donne e uomini. Dal regolamento di Hyrox come lo
     * riportano le guide di Red Bull e di Puma, lette il 24/11/2026: slitta a spinta 102 e 152 kg, slitta compresa, a
     * tiro 78 e 103, farmers carry due kettlebell da 16 e da 24, sacco 10 e 20, palla 4 e 6. La Pro è più pesante
     * (per le donne i pesi Open degli uomini): la categoria l'atleta non la dice ancora, e la Open è quella di chi
     * comincia. Scritti come si leggono nel campo «Passo», che è testo. Da riguardare a ogni stagione.
     */
    private static final Map<HyroxStation, String[]> RACE_KG = openWeights();

    private static Map<HyroxStation, String[]> openWeights() {
        Map<HyroxStation, String[]> kilos = new EnumMap<>(HyroxStation.class);
        kilos.put(HyroxStation.SLED_PUSH, new String[] {"102 kg", "152 kg"});
        kilos.put(HyroxStation.SLED_PULL, new String[] {"78 kg", "103 kg"});
        kilos.put(HyroxStation.FARMERS_CARRY, new String[] {"2 × 16 kg", "2 × 24 kg"});
        kilos.put(HyroxStation.SANDBAG_LUNGES, new String[] {"10 kg", "20 kg"});
        kilos.put(HyroxStation.WALL_BALLS, new String[] {"4 kg", "6 kg"});
        return kilos;
    }

    private final ExerciseCatalog exercises;
    private final MessageSource messages;

    public WorkoutBlocks(ExerciseCatalog exercises, MessageSource messages) {
        this.exercises = exercises;
        this.messages = messages;
    }

    /**
     * I blocchi di {@code version}, nell'ordine in cui si fanno. Le righe non hanno id: la scheda nasce al salvataggio.
     *
     * @param sex il sesso dell'atleta, per i chili di gara; null se non l'ha detto
     */
    public List<BlockRow> rows(CatalogWorkout.Version version, Paces paces, Sex sex, Locale locale) {
        List<BlockRow> rows = new ArrayList<>();
        for (Part part : version.parts()) {
            if (part.steps().size() == 1) {
                rows.add(row(part.kind(), part.rounds(), part.steps().get(0), part.restS(), paces, sex, locale));
                continue;
            }
            for (int round = 1; round <= part.rounds(); round++) {
                for (int at = 0; at < part.steps().size(); at++) {
                    boolean rests = at == part.steps().size() - 1 && round < part.rounds();
                    rows.add(row(part.kind(), 1, part.steps().get(at), rests ? part.restS() : null, paces, sex,
                            locale));
                }
            }
        }
        return rows;
    }

    private BlockRow row(Kind kind, int sets, Step step, Integer restS, Paces paces, Sex sex, Locale locale) {
        if (step.isRun()) {
            return BlockRow.uniform(kind, sets, step.run(), null, ScheduleTemplates.km(paces.of(step.pace())), restS,
                    null);
        }
        HyroxStation station = WorkoutCatalog.stationOf(step.exercise());
        return BlockRow.uniform(kind, sets, step.metres(), step.seconds(), target(step, sex, locale), restS,
                station == null ? null : station.name());
    }

    /**
     * «152 kg», «forte», «25 × 6 kg»: lo sforzo, con le ripetizioni davanti quando la misura sono loro. Il peso di gara
     * in chili se si sa il sesso ({@link #raceKg}), altrimenti «peso gara». Corto di proposito: il campo «Passo» è
     * stretto, e «25 rip. · peso gara» ci stava a metà (visto sulla pagina, 24/11).
     */
    String target(Step step, Sex sex, Locale locale) {
        String kilos = step.effort() == CatalogWorkout.Effort.RACE
                ? raceKg(WorkoutCatalog.stationOf(step.exercise()), sex) : null;
        String effort = kilos != null ? kilos
                : say("workoutCatalog.effort." + (weighted(step.exercise()) ? "weight." : "pace.")
                        + step.effort().name().toLowerCase(Locale.ROOT), locale);
        return step.reps() == null ? effort
                : messages.getMessage("workoutCatalog.reps", new Object[] {step.reps()}, step.reps() + " ×", locale) + " "
                        + effort;
    }

    /**
     * I chili di gara di {@code station} per {@code sex}, come si scrivono («2 × 24 kg»), o null: una stazione senza un
     * peso (gli ergometri, i burpee), nessuna stazione, o un atleta che il sesso non l'ha detto.
     */
    static String raceKg(HyroxStation station, Sex sex) {
        String[] kilos = station == null || sex == null ? null : RACE_KG.get(station);
        return kilos == null ? null : kilos[sex == Sex.FEMALE ? 0 : 1];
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
