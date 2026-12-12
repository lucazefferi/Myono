package app.myono.service;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import app.myono.dto.CatalogWorkout;
import app.myono.dto.CatalogWorkout.Format;
import app.myono.dto.CatalogWorkout.Stimulus;
import app.myono.model.SportType;

/**
 * Quale allenamento del catalogo è una seduta del piano (24/11, DA-FARE §108, lotto 4).
 *
 * <p><b>Perché esiste.</b> Davide, 24/11: <i>«un database di schede sensate da cui attingere»</i>. Per Hyrox e CrossFit il
 * piano scriveva una riga generica - «Circuito · 25' a ritmo costante», «Corsa sotto fatica», «WOD» - e l'atleta doveva
 * inventarsi la seduta. Ora il generatore decide ancora il giorno e che cosa serve quel giorno ({@link PlanWriter}), e
 * qui si sceglie l'allenamento che lo fa: un conto, senza il modello, uguale ogni volta.
 *
 * <p><b>Come si sceglie.</b> Lo stimolo che la seduta chiede ({@link #stimuliOf}) restringe gli allenamenti della
 * disciplina; fra quelli si gira con il numero della settimana, nell'ordine del file: ogni allenamento ha il suo turno
 * prima che uno torni, e la scelta dipende dalla settimana e non da quante volte si è scritto il piano - riscriverlo da
 * metà ridà gli stessi allenamenti. Fa eccezione chi ha pochi allenamenti fra cui girare (l'aerobico di CrossFit ne ha
 * due): lì conta anche quello della seduta prima, per non ripeterlo, e dopo una settimana di scarico una riscrittura
 * può dare l'altro. Una simulazione di gara sta solo nella seconda metà del piano. Il livello non si sceglie qui: ogni allenamento ha la versione di ogni livello,
 * e quella dell'atleta la prende chi scrive la scheda ({@link ScheduleTemplates#levelOf}).
 *
 * <p><b>Nelle settimane di scarico e di avvicinamento alla gara</b> il giro continua - lo stesso allenamento che
 * toccherebbe, perché lo scarico toglie volume e non cambia lavoro - ma senza simulazioni di gara, e chi scrive la
 * seduta la porta a due terzi ({@link CatalogCards.Chosen#minutes}). Luca, 25/11: <i>«Scarico a 2/3 del carico»</i>.
 *
 * <p><b>Dove si allena l'atleta</b> ({@link Where}, 25/11): fuori dalla palestra completa restano gli allenamenti che vi
 * si fanno, e per l'Hyrox entrano quelli al posto delle stazioni che mancano. Chi non l'ha detto ha la scelta di prima,
 * per la palestra completa.
 */
final class CatalogSessions {

    private CatalogSessions() {
    }

    /**
     * Lo stimolo che una seduta del generatore chiede, per disciplina; vuoto per una seduta che non viene dal catalogo -
     * la corsa, la palestra, il test - e per l'OCR, che nel catalogo non c'è ancora (lotto 3).
     *
     * <p>Hyrox: la corsa sotto fatica è il ritmo e l'ordine della gara; il circuito un lavoro sostenuto o di forza che
     * dura. CrossFit: il WOD è il lavoro a tempo o di forza che dura, il circuito il ritmo costante, l'aerobico il motore.
     */
    static Set<Stimulus> stimuliOf(SportType sport, PlanWriter.Workout workout) {
        if (workout == null) {
            return EnumSet.noneOf(Stimulus.class);
        }
        if (sport == SportType.HYROX) {
            return switch (workout) {
                case HYB_COMPROMISED -> EnumSet.of(Stimulus.RACE_PACE);
                case HYB_METCON -> EnumSet.of(Stimulus.THRESHOLD, Stimulus.STRENGTH_ENDURANCE);
                default -> EnumSet.noneOf(Stimulus.class);
            };
        }
        if (sport == SportType.CROSSFIT) {
            return switch (workout) {
                case HYB_WOD -> EnumSet.of(Stimulus.RACE_PACE, Stimulus.STRENGTH_ENDURANCE);
                case HYB_METCON -> EnumSet.of(Stimulus.THRESHOLD);
                case HYB_AEROBIC -> EnumSet.of(Stimulus.AEROBIC);
                default -> EnumSet.noneOf(Stimulus.class);
            };
        }
        return EnumSet.noneOf(Stimulus.class);
    }

    /**
     * La seduta del generatore a cui corrisponde una giornata del blocco verso una gara di Hyrox
     * ({@link ProgrammeWriter}): la corsa sotto fatica e il circuito; null per le altre, che restano del blocco.
     */
    static PlanWriter.Workout ofTheBlock(app.myono.model.SessionKind kind) {
        return kind == app.myono.model.SessionKind.COMPROMISED ? PlanWriter.Workout.HYB_COMPROMISED
                : kind == app.myono.model.SessionKind.METCON ? PlanWriter.Workout.HYB_METCON : null;
    }

    /**
     * L'allenamento della seduta, o vuoto se la seduta non viene dal catalogo.
     *
     * @param all   gli allenamenti del catalogo, nell'ordine del file
     * @param week  il numero della settimana nel piano, da uno
     * @param total quante settimane ha il piano
     * @param last  l'id dell'ultimo allenamento scelto per la stessa seduta in questa scrittura, o null: non si ripete
     *              due volte di fila quando ce n'è un altro
     * @param easyWeek una settimana di scarico o di avvicinamento alla gara: niente simulazione
     */
    static Optional<CatalogWorkout> pick(List<CatalogWorkout> all, SportType sport, PlanWriter.Workout workout, int week,
            int total, String last, boolean easyWeek) {
        return pick(all, sport, workout, week, total, last, easyWeek, Where.EVERYTHING);
    }

    /**
     * Dove si allena l'atleta, per la scelta (25/11): quali allenamenti può fare, e se gli spettano quelli di Hyrox al
     * posto delle stazioni che mancano ({@link CatalogWorkout#standIn}).
     */
    record Where(java.util.function.Predicate<CatalogWorkout> fits, boolean standIns) {

        /** Chi ha la palestra completa, o non l'ha detto: tutto, tranne gli allenamenti «al posto di». */
        static final Where EVERYTHING = new Where(workout -> true, false);

        /**
         * Chi si allena in {@code place}: gli allenamenti che vi si fanno, e - fuori dalla palestra completa - quelli al
         * posto delle stazioni che mancano. Senza un luogo detto vale la palestra completa: la scelta di prima.
         *
         * <p>Il calisthenics (12/12) non sta sulla scala dei luoghi del catalogo, che va dalla palestra completa al corpo
         * libero: per gli allenamenti di Hyrox e di CrossFit vale il corpo libero, che nel catalogo comprende già la sbarra
         * e le parallele. Senza, il confronto degli ordinali non lasciava passare niente, e chi aveva scelto il calisthenics
         * nel profilo restava senza allenamento in ogni seduta del piano.
         */
        static Where at(app.myono.model.GymPlace place, WorkoutCatalog catalog) {
            if (place == null || place == app.myono.model.GymPlace.FULL_GYM) {
                return EVERYTHING;
            }
            app.myono.model.GymPlace rung = place == app.myono.model.GymPlace.CALISTHENICS
                    ? app.myono.model.GymPlace.BODYWEIGHT : place;
            return new Where(workout -> catalog.placeOf(workout).ordinal() >= rung.ordinal(), true);
        }
    }

    /** Lo stesso, per un atleta che si allena {@code where}. */
    static Optional<CatalogWorkout> pick(List<CatalogWorkout> all, SportType sport, PlanWriter.Workout workout, int week,
            int total, String last, boolean easyWeek, Where where) {
        Set<Stimulus> wanted = stimuliOf(sport, workout);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        boolean secondHalf = week * 2 > total;
        List<CatalogWorkout> fit = all.stream()
                .filter(one -> one.sports().contains(sport) && wanted.contains(one.stimulus()))
                .filter(one -> (!one.standIn() || where.standIns()) && where.fits().test(one))
                .filter(one -> one.format() != Format.SIMULATION || (secondHalf && !easyWeek))
                .toList();
        if (fit.isEmpty()) {
            return Optional.empty();
        }
        int at = Math.floorMod(week - 1, fit.size());
        CatalogWorkout chosen = fit.get(at);
        // Una settimana di scarico in mezzo, o due sedute uguali nella stessa settimana, e il conto ridarebbe l'allenamento
        // della seduta prima: con pochi allenamenti fra cui girare capita.
        if (fit.size() > 1 && chosen.id().equals(last)) {
            chosen = fit.get((at + 1) % fit.size());
        }
        return Optional.of(chosen);
    }
}
