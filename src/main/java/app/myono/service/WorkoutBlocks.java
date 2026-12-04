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
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * Una versione di un allenamento del catalogo ({@link WorkoutCatalog}) scritta come i blocchi di una scheda, con i passi
 * dell'atleta (24/11, DA-FARE §108, lotto 1): le righe che «Nuovo circuito» mostra e che il salvataggio accetta, come se
 * le avesse scritte l'atleta.
 *
 * <p><b>Come diventa blocchi.</b> Un passo solo ripetuto è un blocco con le sue serie e il recupero fra l'una e l'altra
 * («6 × 500 m, recupero 1:30»). Più passi a giri sono un blocco per passo e per giro, nell'ordine in cui si fanno, con il
 * recupero dopo l'ultimo passo di ogni giro tranne l'ultimo: un blocco non contiene blocchi (V149), e la corsa sotto
 * fatica è proprio «il chilometro, poi la stazione, poi di nuovo il chilometro».
 *
 * <p><b>Un lavoro a tempo</b> (lotto 2): di un «più giri possibile» si scrive prima il blocco con il suo tempo - «12:00 ·
 * più giri possibile» - e poi i passi di un giro, una volta; di un EMOM ogni passo è un blocco lungo quanto la finestra,
 * con dentro quello che c'è da fare («1:00 · 12 × 16 kg»), e un passo solo ripetuto è un blocco con una serie per finestra.
 *
 * <p><b>Il nome del blocco</b>: in una scheda di Hyrox la stazione, e ogni altro esercizio col suo nome del catalogo
 * (V251), come nel CrossFit.
 *
 * <p><b>Il passo di una serie</b> è testo corto, come lo scriverebbe l'atleta: la corsa al suo passo in secondi
 * ({@link Paces}), una stazione con il suo sforzo - il peso per quelle che ne hanno uno, il ritmo per le altre - e le
 * ripetizioni davanti («25 × 6 kg»), perché un blocco misura metri o tempo e i wall ball si contano.
 *
 * <p><b>I chili di un WOD</b> li dice il file, per le donne e per gli uomini ({@code kg}): si scrivono quelli dell'atleta.
 *
 * <p><b>Il peso di una stazione è in chili</b> quando si sa di chi è (Davide, 24/11: <i>«wall balls e sotto 25 per 6
 * kg»</i>): quelli della categoria Open per il sesso dell'atleta, e dal 25/11 anche leggero e pesante, due terzi e il 110%
 * (Luca: <i>«leggero a 2/3 del carico, pesante al 110%»</i>; {@link #raceKg}). Senza il sesso restano le parole -
 * «peso gara», «leggero», «pesante» - perché un numero sbagliato l'atleta lo caricherebbe.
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
     * I chili di gara di ogni stazione che ha un peso, categoria Open: quanti attrezzi, e i chili di ognuno per donne e
     * uomini. Dal regolamento di Hyrox come lo riportano le guide di Red Bull e di Puma, lette il 24/11/2026: slitta a
     * spinta 102 e 152 kg, slitta compresa, a tiro 78 e 103, farmers carry due kettlebell da 16 e da 24, sacco 10 e 20,
     * palla 4 e 6. La Pro è più pesante (per le donne i pesi Open degli uomini): la categoria l'atleta non la dice ancora, e
     * la Open è quella di chi comincia. Da riguardare a ogni stagione.
     */
    private record RaceWeight(int count, double women, double men) {
    }

    private static final Map<HyroxStation, RaceWeight> RACE_KG = openWeights();

    private static Map<HyroxStation, RaceWeight> openWeights() {
        Map<HyroxStation, RaceWeight> kilos = new EnumMap<>(HyroxStation.class);
        kilos.put(HyroxStation.SLED_PUSH, new RaceWeight(1, 102, 152));
        kilos.put(HyroxStation.SLED_PULL, new RaceWeight(1, 78, 103));
        kilos.put(HyroxStation.FARMERS_CARRY, new RaceWeight(2, 16, 24));
        kilos.put(HyroxStation.SANDBAG_LUNGES, new RaceWeight(1, 10, 20));
        kilos.put(HyroxStation.WALL_BALLS, new RaceWeight(1, 4, 6));
        return kilos;
    }

    /**
     * Quanto pesa uno sforzo rispetto al peso di gara (Luca, 25/11: <i>«leggero a 2/3 del carico, pesante al 110%»</i>):
     * leggero due terzi, di gara uguale, pesante il 110%. Arrotondato al chilo.
     */
    static double shareOf(CatalogWorkout.Effort effort) {
        return switch (effort) {
            case EASY -> 2.0 / 3.0;
            case RACE -> 1.0;
            case HARD -> 1.1;
        };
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
     * @param sex   il sesso dell'atleta, per i chili; null se non l'ha detto
     * @param sport lo sport della scheda che nasce: in una di Hyrox un blocco nomina la sua stazione, nelle altre
     *              l'esercizio del catalogo, col nome che il salvataggio riconosce ({@link TrainingPlanService})
     */
    public List<BlockRow> rows(CatalogWorkout.Version version, Paces paces, Sex sex, Locale locale, SportType sport) {
        Written how = new Written(paces, sex, locale, sport);
        List<BlockRow> rows = new ArrayList<>();
        for (Part part : version.parts()) {
            if (part.amrapS() != null) {
                // «Più giri possibile»: il blocco che dice il tempo, poi i passi di un giro, una volta. Un blocco non
                // contiene blocchi (V149), e quanti giri verranno non lo sa nessuno prima.
                rows.add(BlockRow.uniform(part.kind(), 1, null, part.amrapS(), say("workoutCatalog.amrap", locale), null,
                        null).timed(TrainingPlanBlock.Timing.AMRAP));
                part.steps().forEach(step -> rows.add(row(part.kind(), 1, step, null, null, how)));
                continue;
            }
            if (part.steps().size() == 1) {
                rows.add(row(part.kind(), part.rounds(), part.steps().get(0), part.restS(), part.everyS(), how));
                continue;
            }
            for (int round = 1; round <= part.rounds(); round++) {
                for (int at = 0; at < part.steps().size(); at++) {
                    boolean rests = at == part.steps().size() - 1 && round < part.rounds();
                    rows.add(row(part.kind(), 1, part.steps().get(at), rests ? part.restS() : null, part.everyS(),
                            how));
                }
            }
        }
        return rows;
    }

    /** Per chi si scrive: i suoi passi, il suo sesso, la sua lingua, e lo sport della scheda. */
    private record Written(Paces paces, Sex sex, Locale locale, SportType sport) {
    }

    /**
     * Un blocco da un passo. {@code everyS} è la finestra di un EMOM: il tempo del blocco è lei, e quello che c'è da fare
     * dentro - le ripetizioni, i metri - sta nel campo «Passo» («12 × 16 kg», «150 m»).
     */
    private BlockRow row(Kind kind, int sets, Step step, Integer restS, Integer everyS, Written how) {
        // Nell'Hyrox e nell'OCR un blocco non ha recupero (03/12): il cambio conta nel blocco dopo.
        if (TrainingPlanBlock.WITHOUT_RECOVERY.contains(how.sport())) {
            restS = null;
        }
        if (step.isRun()) {
            return BlockRow.uniform(kind, sets, step.run(), null, ScheduleTemplates.km(how.paces().of(step.pace())),
                    restS, null);
        }
        HyroxStation station = WorkoutCatalog.stationOf(step.exercise());
        boolean asStation = how.sport() == SportType.HYROX && station != null;
        // Le ripetizioni e i chili nei loro campi (V272, 03/12: «non imposta da solo rep kg e recupero»), dove il blocco li
        // prende - una stazione con un carico o un esercizio, la regola di TrainingPlanBlock.takesLoad. Nel passo resta solo
        // quello che non è un numero: lo sforzo a parole senza il sesso, «per mano» per due attrezzi.
        boolean loaded = asStation ? station.takesLoad() : step.exercise() != null;
        String target;
        Integer reps = null;
        java.math.BigDecimal kilos = null;
        if (loaded) {
            reps = step.reps();
            kilos = kilosOf(step, station, how.sex());
            target = kilos != null ? perHand(station, how.locale()) : effortWords(step, how.sex(), how.locale());
        } else {
            target = target(step, how.sex(), how.locale());
        }
        // Una stazione scrive solo le caselle che ha (03/12): i wall ball le ripetizioni e la palla, la slitta i metri e i
        // chili, gli ergometri metri e passo. Il passo di una stazione che non ne ha resta solo per le parole che non sono
        // un numero - «peso gara» senza il sesso, «per mano» -, che l'esecuzione dal vivo dice: la casella non si vede.
        if (asStation) {
            reps = station.takesReps() ? reps : null;
            kilos = station.takesKilos() ? kilos : null;
        }
        Integer metres = asStation && !station.takesAmount() ? null : step.metres();
        Integer seconds = asStation && !station.takesAmount() ? null : step.seconds();
        BlockRow row;
        if (everyS != null) {
            String inside = metres == null ? target
                    : metres + " m" + (target == null ? "" : " · " + target);
            row = BlockRow.uniform(kind, sets, null, everyS, inside, null, null).timed(TrainingPlanBlock.Timing.EMOM);
        } else {
            row = BlockRow.uniform(kind, sets, metres, seconds, target, restS, null);
        }
        // In una scheda di Hyrox una stazione è la stazione; un altro esercizio (25/11) si nomina, come nel CrossFit.
        if (asStation) {
            row.setStation(station.name());
        } else {
            row.naming(exerciseName(step.exercise(), how.locale()), step.exercise());
        }
        return loaded ? row.loaded(reps, kilos) : row;
    }

    /**
     * I chili di un passo come numero (V272), quelli di un attrezzo: dal file per il sesso dell'atleta, o per una stazione il
     * peso di gara per lo sforzo ({@link #raceKg}). Null senza il sesso, quando donne e uomini hanno pesi diversi: un numero
     * sbagliato l'atleta lo caricherebbe, e restano le parole.
     */
    static java.math.BigDecimal kilosOf(Step step, HyroxStation station, Sex sex) {
        if (step.kg() != null) {
            java.math.BigDecimal women = step.kg().get(0);
            java.math.BigDecimal men = step.kg().get(1);
            if (sex == null) {
                return women.compareTo(men) == 0 ? men : null;
            }
            return sex == Sex.FEMALE ? women : men;
        }
        RaceWeight weight = station == null || sex == null || step.effort() == null ? null : RACE_KG.get(station);
        if (weight == null) {
            return null;
        }
        long kilos = Math.max(1, Math.round((sex == Sex.FEMALE ? weight.women() : weight.men()) * shareOf(step.effort())));
        return java.math.BigDecimal.valueOf(kilos);
    }

    /** «per mano» quando i chili sono di uno di due attrezzi (il farmers carry), o null. */
    private String perHand(HyroxStation station, Locale locale) {
        RaceWeight weight = station == null ? null : RACE_KG.get(station);
        return weight != null && weight.count() > 1 ? say("workoutCatalog.perHand", locale) : null;
    }

    /** Lo sforzo a parole («peso gara», «leggero», «facile»), senza ripetizioni né chili: quando i chili non si sanno. */
    private String effortWords(Step step, Sex sex, Locale locale) {
        if (step.kg() != null) {
            return kilos(step.kg(), sex, locale);
        }
        return step.effort() == null ? null
                : say("workoutCatalog.effort." + (weighted(step.exercise()) ? "weight." : "pace.")
                        + step.effort().name().toLowerCase(Locale.ROOT), locale);
    }

    /**
     * Il nome di un esercizio del catalogo nella lingua della pagina, o null se non c'è: quello che il campo «Esercizio»
     * di un blocco mostra, e che il salvataggio riconosce.
     */
    public String exerciseName(String catalogId, Locale locale) {
        return exercises.nameOf(catalogId, locale.getLanguage());
    }

    /**
     * «152 kg», «forte», «25 × 6 kg», «10 rip.»: quanto forte, con le ripetizioni davanti quando la misura sono loro;
     * null per un movimento a metri o a secondi senza sforzo né carico. Il carico in chili se il passo li dice
     * ({@link #kilos}) o se è una stazione con un peso e si sa il sesso - il peso di gara, i suoi due terzi per leggero, il
     * 110% per pesante ({@link #raceKg}); altrimenti lo sforzo a parole. Corto di proposito: il campo «Passo» è stretto, e «25 rip. · peso gara» ci stava a metà (visto sulla
     * pagina, 24/11).
     */
    String target(Step step, Sex sex, Locale locale) {
        String kilos = step.kg() != null ? kilos(step.kg(), sex, locale)
                : step.effort() != null ? raceKg(WorkoutCatalog.stationOf(step.exercise()), sex, step.effort())
                : null;
        String effort = kilos != null ? kilos
                : step.effort() == null ? null
                : say("workoutCatalog.effort." + (weighted(step.exercise()) ? "weight." : "pace.")
                        + step.effort().name().toLowerCase(Locale.ROOT), locale);
        if (step.reps() == null) {
            return effort;
        }
        if (effort == null) {
            return messages.getMessage("workoutCatalog.repsOnly", new Object[] {step.reps()}, step.reps() + " rip.",
                    locale);
        }
        return messages.getMessage("workoutCatalog.reps", new Object[] {step.reps()}, step.reps() + " ×", locale) + " "
                + effort;
    }

    /**
     * I chili di un passo come si scrivono: quelli del sesso dell'atleta («43 kg»), o tutti e due quando non l'ha detto
     * («29/43 kg», donne e uomini), con la virgola in italiano («22,5 kg»).
     */
    static String kilos(List<java.math.BigDecimal> kg, Sex sex, Locale locale) {
        String women = number(kg.get(0), locale);
        String men = number(kg.get(1), locale);
        return (sex == null ? (women.equals(men) ? men : women + "/" + men) : sex == Sex.FEMALE ? women : men) + " kg";
    }

    private static String number(java.math.BigDecimal kilos, Locale locale) {
        String plain = kilos.stripTrailingZeros().toPlainString();
        return "it".equals(locale.getLanguage()) ? plain.replace('.', ',') : plain;
    }

    /**
     * I chili di gara di {@code station} per {@code sex}, come si scrivono («2 × 24 kg»), o null: una stazione senza un
     * peso (gli ergometri, i burpee), nessuna stazione, o un atleta che il sesso non l'ha detto.
     */
    static String raceKg(HyroxStation station, Sex sex) {
        return raceKg(station, sex, CatalogWorkout.Effort.RACE);
    }

    /**
     * Lo stesso, per uno sforzo: il peso di gara per la sua parte ({@link #shareOf}), arrotondato al chilo e mai sotto uno.
     * «Leggero» per un uomo alla slitta a spinta sono 101 kg, «pesante» 167.
     */
    static String raceKg(HyroxStation station, Sex sex, CatalogWorkout.Effort effort) {
        RaceWeight weight = station == null || sex == null || effort == null ? null : RACE_KG.get(station);
        if (weight == null) {
            return null;
        }
        long kilos = Math.max(1, Math.round((sex == Sex.FEMALE ? weight.women() : weight.men()) * shareOf(effort)));
        return (weight.count() > 1 ? weight.count() + " × " : "") + kilos + " kg";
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
