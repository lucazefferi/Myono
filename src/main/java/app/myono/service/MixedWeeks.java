package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanReview;
import app.myono.dto.PlanWishes;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Workout;
import app.myono.service.SessionLoads.Intensity;
import app.myono.service.SessionLoads.Region;

/**
 * Le settimane di un piano di più discipline: le sedute di ogni disciplina dalla sua regola ({@link PlanWriter}), poi i
 * giorni e chi va in quale giorno, tutte insieme (31/10, Luca: *«il piano deve incastrare tutti con logica, mai ripetute
 * dopo squat pesanti, mai nuoto intenso dopo upper body pesante ecc»*).
 *
 * <p>I giorni sono quelli di {@link ProgrammeWriter#chooseDays} - al centro della settimana, un riposo fra due sedute dove
 * ci sta - e una seduta al giorno. Chi va dove lo decide il costo più basso fra tutte le disposizioni (al più 7! = 5040
 * per settimana), con le regole qui sotto, ognuna con il suo perché. Ogni seduta porta la frase che dice perché sta in quel
 * giorno, quando ce n'è una ({@link Placed#why}). Le regole e i pesi li rivede Davide (DA-FARE §55).
 *
 * <p><b>Le sedute che l'atleta ha già scritto a mano</b> (02/11, Luca: *«se l'utente crea un piano di allenamento deve
 * integrare quelle sedute se sono della stessa disciplina del piano»*; `docs/lavoro/DA-FARE.md` §65, passo 2) arrivano in
 * {@link Extras#pinned}: restano sul loro giorno, contano fra le sedute della loro disciplina in quella settimana - il piano
 * ne scrive di meno - e le regole del giorno prima e del giorno dopo le vedono come le altre. Il piano non le scrive, non le
 * sposta e non le cancella. Con una seduta fissata i giorni non li sceglie più {@link ProgrammeWriter#chooseDays}, che non
 * la vede: si provano tutti i giorni liberi, e il riposo fra due sedute diventa un costo ({@link #BACK_TO_BACK}).
 *
 * <p><b>Una palestra con il suo carico</b> ({@link PlanWriter.Session#load}, una scheda vera) si legge dai distretti che
 * carica, non dal tipo di seduta: gambe o busto pesanti da {@link SessionLoads.Load#heavyOrUnknown}, quindi una scheda con
 * esercizi non ancora letti vale pesante finché non si sa.
 */
final class MixedWeeks {

    private MixedWeeks() {
    }

    /**
     * Una seduta del piano spostata a mano dall'atleta (30/11): dove sta ora, e il giorno da cui è partita - la settimana in
     * cui conta. Spostata alla settimana dopo, quella di prima non la riscrive, e quella dopo la ha in più, come l'ha voluta lui.
     */
    record Kept(PlanWriter.Session session, LocalDate from) {

        Kept {
            from = from == null ? session.day() : from;
        }
    }

    /**
     * Una seduta nel suo giorno, con la chiave del perché o null.
     *
     * @param hardBeside dura, nel giorno di una seduta dura d'altri: ci sta solo perché l'atleta l'ha approvato ({@link
     *                   Extras#hardBesideOk}) e la ricerca non ha trovato un'altra disposizione
     */
    record Placed(PlanWriter.Session session, String why, boolean hardBeside) {

        Placed(PlanWriter.Session session, String why) {
            this(session, why, false);
        }
    }

    /**
     * Una settimana del piano.
     *
     * @param sessions le sedute che il piano scrive
     * @param counted  quante sedute scritte a mano dall'atleta il piano conta fra le sue, in questa settimana
     * @param deload   una settimana di scarico (anche quella del test finale e quelle verso la gara): le schede dell'atleta
     *                 si fanno con i carichi più leggeri - la seduta lo sa ({@code PlannedSession.lighter}, V195) e il
     *                 tracker li mette da solo ({@link LoadProgression#lighter}) -, e la nota lo dice a parole
     * @param hardSkipped i giorni in cui una seduta dura del piano non è entrata perché c'era già una dura d'altri, e
     *                    l'atleta non le vuole insieme ({@link Extras#hardBesideOk} falso)
     * @param kept        quante sedute del piano spostate a mano dall'atleta valgono in questa settimana ({@link
     *                    Extras#kept}): ci sono già, e il piano ne scrive di meno
     */
    record Week(int number, int total, List<Placed> sessions, int counted, boolean deload, List<LocalDate> hardSkipped,
            int kept) {

        Week {
            sessions = List.copyOf(sessions);
            hardSkipped = List.copyOf(hardSkipped);
        }
    }

    /**
     * Una scheda di palestra dell'atleta che il piano usa (V193, DA-FARE §65 passo 3), letta da {@link SessionLoads#ofCards}.
     *
     * @param heavyAreas quanti distretti hanno due esercizi o più: a parità di pesante, la scheda che ne ha di più prende il
     *                   giorno pesante, e poi quella con più serie (Luca, 02/11)
     */
    record Card(java.util.UUID id, SessionLoads.Load load, boolean heavy, int heavyAreas, int sets, DayOfWeek on) {

        /** A card on whichever day the week has for it. */
        Card(java.util.UUID id, SessionLoads.Load load, boolean heavy, int heavyAreas, int sets) {
            this(id, load, heavy, heavyAreas, sets, null);
        }

        /** La seduta della scheda nel giorno di {@code instead}, la seduta del generatore di cui prende il posto. */
        PlanWriter.Session instead(PlanWriter.Session instead) {
            return new PlanWriter.Session(instead.day(), SportType.STRENGTH, SessionKind.STRENGTH,
                    heavy ? Workout.GYM_HEAVY : Workout.GYM_VOLUME, null, null, List.of(), load, id);
        }
    }

    /**
     * Quello che il piano trova già nel calendario, quello che l'atleta ha detto della settimana, e le sue schede.
     *
     * @param pinned      le sedute scritte a mano nelle discipline del piano, ognuna con il suo giorno ({@link
     *                    #workoutOf} per il tipo, e il carico della sua scheda quando ce l'ha)
     * @param alikeInARow vero solo quando l'atleta ha detto che due attività uguali possono stare in giorni di fila
     *                    ({@code users.alike_days_apart} falso): finché non risponde vale «no» ({@link #ALIKE_REGION_AGAIN})
     * @param alikeSaidNo vero quando ha detto «Mai» o «Quando approvo io» ({@code users.alike_days_apart} vero): la sua
     *                    regola, che pesa {@link #ALIKE_SAID_NO}
     * @param cards       le schede di palestra dell'atleta che il piano usa, nell'ordine in cui le ha spuntate
     * @param wishes      quello che ha scritto sotto la proposta del piano (05/11): una disciplina in un giorno, i giorni
     *                    senza sedute dure ({@link #wishCost}); i giorni «no» stanno già fra quelli in cui non può
     * @param beside      le sedute degli altri piani, e quelle scritte a mano d'altre discipline, quando l'atleta ha scelto
     *                    «Mettile lo stesso» (30/11, {@code macro_cycles.beside_others}): non chiudono il giorno e non
     *                    contano fra le sedute del piano, ma pesano sulle regole di carico come se fossero sue
     *                    ({@link #besides}); due sedute dure nello stesso giorno le evita sempre ({@link #SAME_DAY_HARD}).
     *                    Vuoto, come fino ad allora: i loro giorni stanno fra quelli presi ({@code Spec.taken})
     * @param hardBesideOk dove la ricerca non ha potuto evitarlo, una seduta dura del piano nel giorno di una dura d'altri
     *                     si scrive lo stesso, e la proposta lo chiede (30/11, Luca: «le chiede all'atleta»; {@code
     *                     macro_cycles.hard_beside_ok}); falso, «Non metterle», si salta e il giorno si dice
     * @param kept         le sedute del piano che l'atleta ha spostato a mano (30/11, Luca: restano, in ogni riscrittura;
     *                     {@code planned_sessions.moved_by_hand}): come le fissate restano sul loro giorno e contano fra le
     *                     sedute della settimana da cui sono partite ({@link Kept#from}), ma non fra quelle scritte a mano
     *                     ({@link Week#counted}), perché sono del piano
     * @param review       the days the coach gave the sessions after reading the plan ({@link PlanReview}, 28/12): the first
     *                     week and every other one after the second go there wherever our rules allow it ({@link #COACH_MAY_COST})
     * @param own          the sport written by hand, when the plan has one (01/01)
     */
    record Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes,
            boolean alikeSaidNo, List<PlanWriter.Session> beside, boolean hardBesideOk, List<Kept> kept, PlanReview review,
            OwnSport own) {

        /** A plan without a sport of its own. */
        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes,
                boolean alikeSaidNo, List<PlanWriter.Session> beside, boolean hardBesideOk, List<Kept> kept, PlanReview review) {
            this(pinned, alikeInARow, cards, wishes, alikeSaidNo, beside, hardBesideOk, kept, review, OwnSport.UNREAD);
        }

        /** Before the coach has read the plan. */
        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes,
                boolean alikeSaidNo, List<PlanWriter.Session> beside, boolean hardBesideOk, List<Kept> kept) {
            this(pinned, alikeInARow, cards, wishes, alikeSaidNo, beside, hardBesideOk, kept, PlanReview.NONE);
        }

        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes,
                boolean alikeSaidNo, List<PlanWriter.Session> beside, boolean hardBesideOk) {
            this(pinned, alikeInARow, cards, wishes, alikeSaidNo, beside, hardBesideOk, List.of());
        }

        static final Extras NONE = new Extras(List.of(), false, List.of());

        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards) {
            this(pinned, alikeInARow, cards, PlanWishes.NONE);
        }

        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes) {
            this(pinned, alikeInARow, cards, wishes, false);
        }

        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes,
                boolean alikeSaidNo) {
            this(pinned, alikeInARow, cards, wishes, alikeSaidNo, List.of());
        }

        Extras(List<PlanWriter.Session> pinned, boolean alikeInARow, List<Card> cards, PlanWishes wishes,
                boolean alikeSaidNo, List<PlanWriter.Session> beside) {
            this(pinned, alikeInARow, cards, wishes, alikeSaidNo, beside, false);
        }

        /** Quanto costano due palestre uguali in giorni di fila: niente con il sì, la regola dell'atleta con il no. */
        double alikeWeight() {
            // «Mai due sedute uguali di fila» scritto nel riquadro (07/11) vale come il no della domanda, e vince sul sì.
            return wishes.apart() ? ALIKE_SAID_NO : alikeInARow ? 0 : alikeSaidNo ? ALIKE_SAID_NO : ALIKE_REGION_AGAIN;
        }

        Extras {
            pinned = List.copyOf(pinned);
            beside = beside == null ? List.of() : List.copyOf(beside);
            kept = kept == null ? List.of() : List.copyOf(kept);
            cards = List.copyOf(cards);
            wishes = wishes == null ? PlanWishes.NONE : wishes;
            review = review == null ? PlanReview.NONE : review;
            own = own == null ? OwnSport.UNREAD : own;
        }
    }

    /** Le settimane in cui le schede dell'atleta scaricano: lo scarico, il test finale (che è anche scarico) e la gara. */
    private static final Set<PlanWriter.Load> DELOADS = EnumSet.of(PlanWriter.Load.DELOAD, PlanWriter.Load.DELOAD_TEST,
            PlanWriter.Load.TAPER, PlanWriter.Load.RACE_WEEK);

    /** Il giorno dopo pesa sulle gambe: la palestra pesante (intera o di gambe) e i circuiti, che le caricano. */
    static final Set<Workout> HEAVY_LEGS = EnumSet.of(Workout.GYM_HEAVY, Workout.GYM_HEAVY_LOWER, Workout.GYM_TEST,
            Workout.GYM_LEGS,
            Workout.HYB_STRENGTH, Workout.HYB_METCON, Workout.HYB_COMPROMISED, Workout.HYB_WOD, Workout.HYB_TEST);

    /**
     * Il giorno dopo pesa su spalle e braccia: la palestra pesante (intera o di busto) o di volume, che non è solo gambe, e dal
     * 16/12 il WOD, che tira alla sbarra (Luca: «dorsali pesanti oggi e calisthenics o crossfit con sbarra domani»).
     */
    static final Set<Workout> HEAVY_UPPER = EnumSet.of(Workout.GYM_HEAVY, Workout.GYM_HEAVY_UPPER, Workout.GYM_TEST,
            Workout.GYM_VOLUME, Workout.HYB_STRENGTH, Workout.HYB_WOD);

    /** Le sedute che chiedono braccia fresche: il WOD, con la sbarra (16/12). */
    static final Set<Workout> WANTS_FRESH_UPPER = EnumSet.of(Workout.HYB_WOD);

    /** Le sedute che chiedono gambe fresche: le ripetute, la soglia, il fartlek, il lungo, le salite (16/12: anche di corsa). */
    static final Set<Workout> WANTS_FRESH_LEGS = EnumSet.of(Workout.RUN_INTERVALS, Workout.RUN_THRESHOLD,
            Workout.RUN_FARTLEK, Workout.RUN_HILLS, Workout.RUN_PROGRESSIVE, Workout.RUN_TEST, Workout.RUN_LONG,
            Workout.RUN_LONG_FINISH, Workout.RUN_LONG_BUILD, Workout.HIKE_HILLS, Workout.HIKE_LONG,
            Workout.HIKE_TEST, Workout.WALK_BRISK);

    /** The long session of each sport, which goes towards the end of the week. */
    private static final Set<Workout> LONG_ONES = EnumSet.of(Workout.RUN_LONG, Workout.RUN_LONG_FINISH,
            Workout.RUN_LONG_BUILD, Workout.SWIM_LONG, Workout.HIKE_LONG, Workout.WALK_LONG);

    /** Il nuoto intenso: a ritmo, veloce, il test, e il lungo. */
    static final Set<Workout> INTENSE_SWIM = EnumSet.of(Workout.SWIM_PACE, Workout.SWIM_SPEED, Workout.SWIM_TEST,
            Workout.SWIM_LONG);

    /*
     * THE RULES OF THE WEEK, IN ORDER (28/12). Each group outweighs all the ones below it put together, so a rule gives way
     * only when no order of the days keeps it. Until then the weights were near each other, and two small preferences could
     * buy a long run the day after leg work. TheWeekKeepsItsRulesTest checks it on every mix of sessions, cards and days off.
     *
     *   1. what the athlete said: a day never for a sport, no two alike in a row; and two hard sessions on one day
     *   2. the test first, the days they asked for, the days with nothing hard
     *   3. fresh legs and fresh arms: no leg work the day before a hard or a long run, heavy or not, and no two of them in a
     *      row; no heavy back the day before a WOD or an intense swim
     *   4. all the rest, by weight: the same card or the same muscles two days in a row, hard after hard, heavy legs next to
     *      a run, the long run at the weekend, the days of the week before, a rest in between
     */

    /** Le ripetute o il lungo il giorno dopo gambe pesanti: la regola di Luca, la più cara del gruppo 3. */
    static final double FRESH_LEGS_AFTER_HEAVY = 1_000;
    /**
     * A gym session with some leg work - an upper-body card with a quads recall, a total body - the day before a hard or a
     * long run (28/12, on a proposal with legs on Tuesday, the recall on Thursday and the long run on Friday: «ti sembra
     * normale?»). Until then only a card heavy on the legs counted, and three sets of leg extension the day before cost
     * nothing.
     */
    static final double FRESH_LEGS_AFTER_SOME = 600;
    /** Two key runs in a row, hard or long (28/12): until then a hard run and the long one the day after cost
     * {@link #SAME_SPORT_IN_A_ROW} alone. */
    static final double KEY_RUNS_IN_A_ROW = 900;
    /** Heavy legs in the gym the day after a long run (28/12): a long run is no «hard» session, and it cost nothing. */
    static final double HEAVY_LEGS_AFTER_A_LONG_RUN = 8;
    /** Some leg work in the gym the day after a hard or a long run: it may stay, another day is better (28/12). */
    static final double SOME_LEGS_AFTER_A_KEY_RUN = 3;
    /**
     * Leg work in the gym the day after leg work in the gym, one of the two heavy (28/12: <i>«gambe, richiamo il giorno
     * dopo»</i>): the same muscles two days running. It counts also for who said that two gyms may be in a row, where {@link
     * #ALIKE_REGION_AGAIN} is zero and a quads recall on the Monday after a leg day cost nothing. More than {@link
     * #HARD_TWO_DAYS_APART}, so between one week and the next it counts whole ({@link #acrossTheWeek}).
     */
    static final double LEGS_IN_THE_GYM_AGAIN = 30;
    /** A hard run and a long one with a single day between them (28/12). */
    static final double KEY_RUNS_TWO_DAYS_APART = 3;
    /**
     * Heavy legs with a single day before a hard or a long run (28/12): the rule kept on 21/12 is three days before the next
     * one, where the week has room for them.
     */
    static final double HEAVY_LEGS_TWO_DAYS_BEFORE = 3;
    /**
     * Two hard sessions in a row that load different halves of the body, a heavy upper-body gym and a hard run (28/12): less
     * than {@link #HARD_AFTER_HARD}, or the back the day before the intervals counted as much as the squats.
     */
    static final double HARD_AFTER_HARD_ELSEWHERE = 5;
    /** Il nuoto intenso il giorno dopo la palestra pesante sopra: la seconda regola di Luca. */
    static final double SWIM_AFTER_UPPER = 1_000;
    /** Il WOD il giorno dopo la palestra pesante sopra: le braccia come le gambe (16/12). */
    static final double FRESH_UPPER_AFTER_HEAVY = 1_000;
    /** Due sedute dure di fila, di qualunque disciplina. */
    static final double HARD_AFTER_HARD = 15;
    /**
     * Due sedute dure della stessa disciplina con un giorno solo in mezzo (05/11, Luca, con le ripetute di sabato e quelle di
     * lunedì: «Non ha senso mettere ripetute così vicine tra loro»): poco meno di due dure di fila. Vale anche fra la domenica
     * e il lunedì dopo ({@link #acrossTheWeek}). Una regola di allenamento: Davide la può rivedere.
     */
    static final double HARD_TWO_DAYS_APART = 12;
    /** La stessa disciplina due giorni di fila: si preferisce alternare. */
    static final double SAME_SPORT_IN_A_ROW = 4;
    /**
     * Lo stesso distretto pesante due giorni di fila (31/10): fra due sedute pesanti dello stesso gruppo muscolare servono
     * 48 ore (ACSM, «Progression models in resistance training», 2009). Come due sedute dure di fila e un poco di più,
     * perché qui è lo stesso muscolo.
     */
    static final double SAME_REGION_HEAVY_AGAIN = 20;
    /**
     * The same card two days running (28/12), on top of its muscles: it can only fall between a Sunday and the Monday after,
     * and a plan with one run and three gyms had the chest card on both. The two together are {@link #COACH_MAY_COST}, so the
     * coach's days do not bring it back.
     */
    static final double SAME_CARD_AGAIN = 40;
    /**
     * Due palestre almeno medie sullo stesso distretto (gambe o busto) in giorni di fila, quando l'atleta non ha detto di sì
     * (Luca, 02/11: *«Due sedute medie sullo stesso distretto possono stare in giorni vicini? Sì, ma solo se in fase di
     * creazione di piano di allenamento l'utente ha scelto che due discipline uguali possono stare in due giorni
     * consecutivi»*). Finché l'atleta non risponde pesa come lo stesso distretto pesante; quando ha detto di no, {@link
     * #ALIKE_SAID_NO}.
     */
    static final double ALIKE_REGION_AGAIN = 20;
    /**
     * Le stesse due palestre di fila quando l'atleta ha detto «Mai» o «Quando approvo io» (06/11): una regola sua, che pesa più
     * di tutte le regole di carico insieme, così due palestre di fila restano solo quando non c'è un'altra disposizione. Fino
     * ad allora pesava come quando non ha risposto (20), meno delle gambe fresche, e Davide, con «Quando approvo io», si è
     * trovato tre coppie di palestre total body attaccate: <i>«ha inserito due palestre consecutive senza chiedermi
     * permesso»</i>.
     */
    static final double ALIKE_SAID_NO = 500_000;
    /**
     * Con una seduta fissata, due sedute qualunque in giorni di fila: il riposo in mezzo dove ci sta, la regola di
     * {@link ProgrammeWriter#chooseDays} detta come un costo, il più piccolo, perché qui i giorni si scelgono tutti insieme.
     */
    static final double BACK_TO_BACK = 2;
    /** La palestra pesante verso l'inizio e il lungo verso la fine: mezzo punto per giorno di distanza. */
    static final double PER_DAY_OUT_OF_PLACE = 0.5;
    /**
     * What leaving the days of {@link ProgrammeWriter#chooseDays} costs, for each point of its own cost (28/12). Until then a
     * mixed week was arranged inside those days only, and with five sessions no order kept the legs apart: now every free day
     * is tried, and the spread of the week still decides between two weeks that treat the legs the same.
     */
    static final double OFF_THE_CHOSEN_DAYS = 0.2;
    /** The long run from Monday to Friday (28/12): it takes the time a weekend has, where the week allows it. */
    static final double LONG_ON_A_WEEKDAY = 16;
    /**
     * How much a small clash with the week before counts (28/12): it happens once, the order of the week comes back every
     * week. One that touches the fresh legs counts whole.
     */
    static final double ONCE = 0.3;
    /**
     * A session on a weekday that was free the week before (28/12): the days one trains stay the same, or who runs once a week
     * ran on a Saturday, then on a Wednesday, then on a Sunday. Half in a week of runs only, where two days
     * moved must cost less than two hard runs close to each other ({@link #HARD_TWO_DAYS_APART}).
     */
    static final double A_DAY_THAT_WAS_FREE = 6;
    /**
     * The same session on the same weekday as last week (01/01, Davide: <i>«un po' di rotazione nei giorni»</i>): inside the
     * days one trains the sessions change place. Less than any rule about the legs. The runs do not
     * count: they move only to make room, and the hard ones keep their distance.
     */
    static final double SAME_AS_LAST_WEEK = 4;
    /**
     * Una seduta che nella prima settimana viene prima del test della sua disciplina ({@link #testsLate}): più di ogni regola
     * di carico, perché il test misura da dove si parte, e una seduta prima corre con i passi ancora da misurare.
     */
    static final double TEST_NOT_FIRST = 25_000;

    /**
     * Un giorno in cui l'atleta ha chiesto una disciplina («domenica sempre corsa») senza quella disciplina, in una settimana
     * che ce l'ha (05/11, le parole sotto la proposta): più di ogni regola di carico, meno del test della prima settimana.
     */
    static final double WISHED_DAY = 20_000;

    /** Una seduta dura in un giorno senza sedute dure («mai attività pesanti al giovedì»): l'ha detto «mai». */
    static final double HARD_ON_AN_EASY_DAY = 30_000;

    /**
     * A discipline on a weekday the athlete said must never have it («Domenica mai palestra», 16/12): above every load rule
     * and every other wish, as the athlete's «no» to two alike gyms in a row.
     */
    static final double NEVER_ON_THAT_DAY = ALIKE_SAID_NO;

    /**
     * Due sedute dure nello stesso giorno, una del piano e una d'altri accanto (30/11). È un costo più alto di ogni
     * disposizione possibile, così la ricerca la evita dove può; dove non può, la seduta del piano si scrive se l'atleta l'ha
     * approvato ({@link Extras#hardBesideOk}, Luca: «le chiede all'atleta») e la proposta ne elenca i giorni, e se no salta e
     * il suo giorno si dice ({@link Week#hardSkipped}).
     */
    static final double SAME_DAY_HARD = 100_000_000;

    /**
     * Una seduta del piano in un giorno che ha già un allenamento d'altri, anche leggero (30/11): poco, perché si può, ma un
     * giorno libero vale di più. Con la stessa disciplina (due palestre nello stesso giorno) di più.
     */
    static final double BESIDE_SAME_DAY = 6;
    static final double BESIDE_SAME_SPORT = 25;

    /**
     * How much more than our best order the coach's may cost (28/12, «faglielo leggere al modello visto che il nostro codice fa
     * cazzate»): three or four of the small rules, a tenth of the least of the others. So the coach decides on the small ones -
     * the heavy legs after the hard run, the rest days, the long run at the weekend, which card comes first - and never breaks
     * one of the first three groups that our order keeps. Nor does it put two gyms on the same muscles in a row where ours does
     * not, or leg work in the gym the day after leg work in the gym, even for who said two gyms may be in a row.
     */
    static final double COACH_MAY_COST = 60;

    /**
     * The week before, by weekday: this plan's sessions alone, which the new week keeps its shape by, and with those of other
     * plans beside them, which the rules between two days read ({@link #besides}).
     */
    private record LastWeek(PlanWriter.Session[] own, PlanWriter.Session[] seen) {
    }

    /** Le settimane del piano, senza niente di già scritto. */
    static List<Week> write(PlanWriter.Spec base, DisciplineMix mix) {
        return write(base, mix, Extras.NONE);
    }

    /**
     * Le settimane del piano, dalla prima all'ultima.
     *
     * @param base lo stesso di un piano di una disciplina: lo scopo, le date, i giorni «no» e quelli di altri piani
     * @param mix  le discipline e le volte di ognuna; una sola per un piano di una disciplina con sedute fissate
     */
    static List<Week> write(PlanWriter.Spec base, DisciplineMix mix, Extras extras) {
        if (base == null || mix == null || mix.parts().isEmpty() || base.planStart() == null) {
            return List.of();
        }
        LocalDate firstMonday = base.planStart().with(DayOfWeek.MONDAY);
        Map<Integer, List<PlanWriter.Session>> pinnedByWeek = new HashMap<>();
        for (PlanWriter.Session one : extras.pinned()) {
            int w = (int) ChronoUnit.WEEKS.between(firstMonday, one.day().with(DayOfWeek.MONDAY));
            pinnedByWeek.computeIfAbsent(w, key -> new ArrayList<>()).add(one);
        }
        // Le spostate a mano stanno fra le fissate del giorno dove sono, e si contano a parte nella settimana da cui sono
        // partite: sono del piano, non scritte dall'atleta.
        // Partita da una settimana che la riscrittura non scrive più - passata - non conta in nessuna: là non c'è niente da
        // togliere, e qui è in più, come l'ha voluta l'atleta (revisione del 30/11: contata là, le saltate risultavano meno).
        LocalDate writtenFrom = (base.writeFrom() == null ? base.planStart() : base.writeFrom()).with(DayOfWeek.MONDAY);
        Map<Integer, List<PlanWriter.Session>> fixedByWeek = new HashMap<>();
        Map<Integer, List<PlanWriter.Session>> keptByWeek = new HashMap<>();
        for (Kept one : extras.kept()) {
            int here = (int) ChronoUnit.WEEKS.between(firstMonday, one.session().day().with(DayOfWeek.MONDAY));
            int from = (int) ChronoUnit.WEEKS.between(firstMonday, one.from().with(DayOfWeek.MONDAY));
            fixedByWeek.computeIfAbsent(here, key -> new ArrayList<>()).add(one.session());
            if (!one.from().with(DayOfWeek.MONDAY).isBefore(writtenFrom)) {
                keptByWeek.computeIfAbsent(from, key -> new ArrayList<>()).add(one.session());
            }
        }
        Map<Integer, List<PlanWriter.Session>> besideByWeek = new HashMap<>();
        for (PlanWriter.Session one : extras.beside()) {
            int w = (int) ChronoUnit.WEEKS.between(firstMonday, one.day().with(DayOfWeek.MONDAY));
            besideByWeek.computeIfAbsent(w, key -> new ArrayList<>()).add(one);
        }
        List<DisciplineMix.Part> parts = runsTogether(mix.parts());
        int onTheTrail = parts.size() == mix.parts().size() ? 0 : timesOf(mix, SportType.TRAIL);
        List<Map<Integer, List<PlanWriter.Week>>> byDiscipline = new ArrayList<>();
        int count = Integer.MAX_VALUE;
        for (DisciplineMix.Part part : parts) {
            Map<Integer, List<PlanWriter.Week>> byTimes = new HashMap<>();
            byDiscipline.add(byTimes);
            count = Math.min(count, weeksOf(base, part, part.times(), byTimes).size());
        }
        List<PlanWriter.Week> lead = byDiscipline.get(0).get(parts.get(0).times());
        List<Week> weeks = new ArrayList<>();
        // I test della prima settimana che non hanno trovato un giorno (05/11, Luca: «il primo allenamento nei piani deve
        // sempre essere un test»): passano alla settimana dopo, al posto della prima seduta della loro disciplina.
        List<PlanWriter.Session> pendingTests = new ArrayList<>();
        LastWeek last = new LastWeek(new PlanWriter.Session[8], new PlanWriter.Session[8]);
        for (int w = 0; w < count; w++) {
            List<PlanWriter.Session> handWritten = pinnedByWeek.getOrDefault(w, List.of());
            List<PlanWriter.Session> keptHere = keptByWeek.getOrDefault(w, List.of());
            List<PlanWriter.Session> pinned = new ArrayList<>(handWritten);
            pinned.addAll(fixedByWeek.getOrDefault(w, List.of()));
            List<PlanWriter.Session> sessions = new ArrayList<>();
            int counted = 0;
            int kept = 0;
            for (int p = 0; p < parts.size(); p++) {
                DisciplineMix.Part part = parts.get(p);
                boolean bothRuns = onTheTrail > 0 && part.sport() == SportType.RUNNING;
                Predicate<PlanWriter.Session> ofPart = one -> one.sport() == part.sport() || bothRuns && one.sport() == SportType.TRAIL;
                long written = handWritten.stream().filter(ofPart).count();
                // A run of the plan is a run, whichever way it was written: the test of a trail plan is on the road.
                long ours = keptHere.stream().filter(ofPart.or(one -> part.sport().isRun() && one.sport() != null && one.sport().isRun())).count();
                int theirs = (int) Math.min(part.times(), written + ours);
                int keptOfPart = (int) Math.min(theirs, ours);
                kept += keptOfPart;
                counted += theirs - keptOfPart;
                if (part.times() > theirs) {
                    List<PlanWriter.Week> fewer = weeksOf(base, part, part.times() - theirs, byDiscipline.get(p));
                    if (w < fewer.size()) {
                        long there = java.util.stream.Stream.concat(handWritten.stream(), keptHere.stream())
                                .filter(one -> one.sport() == SportType.TRAIL).count();
                        sessions.addAll(part.sport() == SportType.OTHER ? ofTheirSport(fewer.get(w).sessions(), extras.own())
                                : !bothRuns ? fewer.get(w).sessions()
                                : withTrail(fewer.get(w).sessions(), (int) Math.max(0, onTheTrail - there)));
                    }
                }
            }
            int gymTimes = timesOf(mix, SportType.STRENGTH);
            sessions = withCards(sessions, extras.cards(), gymTimes, w, w == 0 ? base.planStart().getDayOfWeek() : DayOfWeek.MONDAY);
            if (mix.isMixed()) {
                sessions = split(sessions);
            }
            // A week that already has its test, one moved there by hand included, takes no test left behind (27/12).
            LocalDate thisMonday = firstMonday.plusWeeks(w);
            pendingTests.removeIf(test -> base.testedIn(test.sport(), thisMonday));
            boolean testsHere = w == 0 || !pendingTests.isEmpty();
            if (w > 0 && !pendingTests.isEmpty()) {
                sessions = withTests(sessions, pendingTests);
            }
            PlanWriter.Week first = lead.get(w);
            List<PlanWriter.Session> aside = besideByWeek.getOrDefault(w, List.of());
            List<PlanWriter.Session> skipped = new ArrayList<>();
            // The coach read one week: every other one is it, and the ones between change its days (01/01).
            List<Placed> placed = place(base, firstMonday.plusWeeks(w), sessions, pinned, extras.alikeWeight(), testsHere,
                    extras.wishes(), w % 2 == 0 && w > 0 ? PlanReview.NONE : extras.review(), daysOf(extras.cards()), last, aside, extras.hardBesideOk(), skipped);
            List<PlanWriter.Session> testsAsked = sessions.stream().filter(one -> PlanTests.Test.is(one.workout())).toList();
            pendingTests = new ArrayList<>(testsAsked.stream().filter(test -> placed.stream()
                    .noneMatch(one -> one.session().sport() == test.sport() && PlanTests.Test.is(one.session().workout())))
                    .toList());
            PlanWriter.Session[] own = new PlanWriter.Session[8];
            for (PlanWriter.Session one : pinned) {
                own[one.day().getDayOfWeek().getValue()] = one;
            }
            // A session left out keeps its weekday in the turn of the days: a yes or a no to two hard ones gives the same weeks.
            for (PlanWriter.Session one : skipped) {
                own[one.day().getDayOfWeek().getValue()] = one;
            }
            for (Placed one : placed) {
                own[one.session().day().getDayOfWeek().getValue()] = one.session();
            }
            // Le sedute accanto contano anche per la settimana dopo: una palestra pesante d'altri la domenica pesa sul lunedì.
            last = new LastWeek(own, besides(own, asideOf(aside)));
            weeks.add(new Week(first.number(), first.total(), placed, counted, DELOADS.contains(first.load()),
                    skipped.stream().map(PlanWriter.Session::day).toList(), kept));
        }
        return List.copyOf(weeks);
    }

    private static int timesOf(DisciplineMix mix, SportType sport) {
        return mix.parts().stream().filter(part -> part.sport() == sport).mapToInt(DisciplineMix.Part::times).findFirst().orElse(0);
    }

    /**
     * Running and trail as one part (29/12): the week of a runner, with one long run and one round of hard ones. Written each on
     * its own they gave the same legs two long runs and two hard runs a week.
     */
    private static List<DisciplineMix.Part> runsTogether(List<DisciplineMix.Part> parts) {
        int runs = parts.stream().filter(part -> part.sport().isRun()).mapToInt(DisciplineMix.Part::times).sum();
        if (parts.stream().filter(part -> part.sport().isRun()).count() < 2) {
            return parts;
        }
        List<DisciplineMix.Part> together = new ArrayList<>();
        for (DisciplineMix.Part part : parts) {
            if (!part.sport().isRun()) {
                together.add(part);
            } else if (together.stream().noneMatch(one -> one.sport().isRun())) {
                together.add(new DisciplineMix.Part(SportType.RUNNING, runs));
            }
        }
        return List.copyOf(together);
    }

    /** What goes on the trail first: the long run, the hills, then the easy ones. The paces of the hard runs want the road. */
    private static final List<Workout> TRAIL_FIRST = List.of(Workout.RUN_LONG, Workout.RUN_LONG_FINISH, Workout.RUN_LONG_BUILD,
            Workout.RUN_HILLS, Workout.RUN_MEDIUM, Workout.RUN_EASY, Workout.RUN_WALK, Workout.RUN_STRIDES, Workout.RUN_RECOVERY,
            Workout.RUN_FARTLEK, Workout.RUN_PROGRESSIVE, Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS);

    /** The runs of a week with {@code times} of them on the trail: one stays on the road, and so does the test. */
    static List<PlanWriter.Session> withTrail(List<PlanWriter.Session> runs, int times) {
        Set<PlanWriter.Session> trail = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        runs.stream().filter(one -> TRAIL_FIRST.contains(one.workout()))
                .sorted(java.util.Comparator.comparingInt(one -> TRAIL_FIRST.indexOf(one.workout())))
                .limit(runs.size() == 1 ? times : Math.min(times, runs.size() - 1)).forEach(trail::add);
        return runs.stream().map(one -> !trail.contains(one) ? one : new PlanWriter.Session(one.day(), SportType.TRAIL, one.kind(),
                one.workout(), one.km(), one.minutes(), one.args(), one.load(), one.scheduleId())).toList();
    }

    /** The same activity for the rules between two days: the road and the trail are the same legs. */
    private static boolean alikeSports(PlanWriter.Session one, PlanWriter.Session other) {
        return one.sport() == other.sport() || one.sport() != null && one.sport().isRun() && other.sport() != null && other.sport().isRun();
    }

    /**
     * Le settimane di una disciplina con {@code times} sedute: {@link PlanWriter#writeFor} sceglie quali restano con
     * l'ordine di sempre, così una settimana con una corsa scritta a mano perde la seduta che il piano terrebbe per ultima.
     */
    private static List<PlanWriter.Week> weeksOf(PlanWriter.Spec base, DisciplineMix.Part part, int times,
            Map<Integer, List<PlanWriter.Week>> byTimes) {
        // The written sport has no weeks of its own: it takes the days of a gym, and its sessions are put there after.
        SportType sport = part.sport() == SportType.OTHER ? SportType.STRENGTH : part.sport();
        return byTimes.computeIfAbsent(times, n -> PlanWriter.writeFor(new PlanWriter.Spec(base.purpose(), sport,
                null, base.planStart(), base.writeFrom(), base.end(), base.raceDay(),
                Math.max(part.sport().isRun() ? 1 : 2, part.times()), Set.of(),
                Set.of(), base.weeklyKm(), base.flatPace(), base.novice(), base.tested(), base.levels(), base.hardRuns()), n));
    }

    /**
     * The sport of the plan the app does not have.
     *
     * @param load    what a session of it costs the days around it, read from its name ({@link SportLoad#inAPlan}); «non si sa»
     *                until it is read, which counts as heavy
     * @param minutes how long it is taken to last
     */
    record OwnSport(SessionLoads.Load load, int minutes) {

        static final OwnSport UNREAD = new OwnSport(SessionLoads.Load.UNKNOWN, PlanWriter.ownMinutes(null));
    }

    /** The sessions of the sport written by hand (01/01), one for each of these: Myono counts them, and keeps the legs fresh. */
    private static List<PlanWriter.Session> ofTheirSport(List<PlanWriter.Session> days, OwnSport own) {
        return days.stream().map(one -> new PlanWriter.Session(one.day(), SportType.OTHER, Workout.OTHER_OWN.kind(),
                Workout.OTHER_OWN, null, own.minutes(), List.of(PlanWriter.OWN_SPORT, own.minutes()), own.load(), null)).toList();
    }

    /**
     * Le schede dell'atleta al posto delle palestre del generatore, nella settimana {@code w} (da 0). La scheda pesante
     * prende il posto della seduta pesante, le altre delle altre, e quelle che mancano restano del generatore. Con più schede
     * che palestre a settimana ({@code times}) le schede ruotano: la settimana A (pari) prende le prime {@code times}
     * nell'ordine dell'atleta, la B (dispari) le seguenti, ricominciando dalla prima quando finiscono (Luca, 02/11: «le
     * schede ruotano, settimana A e settimana B»; al più il doppio, lo controlla {@code PlanBookService}). Una settimana con
     * meno palestre (le sedute a mano, lo scarico, la gara) usa le prime della sua. <b>Il test di forza resta</b> (03/11): una
     * scheda prendeva il suo posto per prima, e chi usava le sue schede non faceva mai il test che ricalibra i carichi.
     * <b>And it takes the place of the card heaviest on the legs</b> (28/12), not of the last one ticked: it is squats and
     * deadlifts, and with the leg card beside it that week had the legs in the gym two days running.
     */
    static List<PlanWriter.Session> withCards(List<PlanWriter.Session> sessions, List<Card> cards, int times, int w) {
        return withCards(sessions, cards, times, w, DayOfWeek.MONDAY);
    }

    /** @param starts the first day the week can use: a plan begun on Wednesday has no Monday for the card of Monday */
    private static List<PlanWriter.Session> withCards(List<PlanWriter.Session> sessions, List<Card> cards, int times, int w,
            DayOfWeek starts) {
        if (cards.isEmpty() || times <= 0) {
            return sessions;
        }
        List<Card> week = ofTheWeek(cards, times, w, starts);
        List<PlanWriter.Session> gym = sessions.stream()
                .filter(one -> one.sport() == SportType.STRENGTH && one.scheduleId() == null
                        && one.workout() != Workout.GYM_TEST)
                .sorted(java.util.Comparator.comparingInt(one -> one.workout() == Workout.GYM_HEAVY ? 0
                        : one.workout() == Workout.GYM_VOLUME ? 1 : 2))
                .toList();
        List<Card> used = new ArrayList<>(week);
        if (used.size() > gym.size() && sessions.stream().anyMatch(one -> one.workout() == Workout.GYM_TEST)) {
            used.remove(used.stream().max(java.util.Comparator.comparingInt(MixedWeeks::onTheLegs)).orElseThrow());
        }
        used = new ArrayList<>(used.subList(0, Math.min(gym.size(), used.size())));
        used.sort(java.util.Comparator.comparing(Card::heavy).thenComparingInt(Card::heavyAreas)
                .thenComparingInt(Card::sets).reversed());
        Map<PlanWriter.Session, PlanWriter.Session> instead = new java.util.IdentityHashMap<>();
        for (int i = 0; i < used.size(); i++) {
            instead.put(gym.get(i), used.get(i).instead(gym.get(i)));
        }
        return sessions.stream().map(one -> instead.getOrDefault(one, one)).toList();
    }

    /** How much a card loads the legs, 0 for not at all; one that has not been read may load them. */
    private static int onTheLegs(Card card) {
        Intensity legs = card.load().of(Region.LOWER);
        return legs != null ? legs.ordinal() + 1 : card.load().known() ? 0 : Intensity.HEAVY.ordinal() + 1;
    }

    /**
     * The cards of a week: the ones with a day of their own, every week, then the others in turn on what is left. In a week
     * that begins after its day, a card comes last: there if nothing else fills the session.
     */
    static List<Card> ofTheWeek(List<Card> cards, int times, int w, DayOfWeek starts) {
        List<Card> theirDay = cards.stream().filter(one -> one.on() != null).toList();
        if (theirDay.isEmpty()) {
            return rotation(cards, times, w);
        }
        List<Card> week = new ArrayList<>(theirDay.stream().filter(one -> one.on().compareTo(starts) >= 0).toList());
        List<Card> others = cards.stream().filter(one -> one.on() == null).toList();
        if (!others.isEmpty() && times > theirDay.size()) {
            week.addAll(rotation(others, times - theirDay.size(), w));
        }
        theirDay.stream().filter(one -> !week.contains(one)).forEach(week::add);
        return week;
    }

    /** The day each card has, for {@link #offItsDay}. */
    private static Map<DayOfWeek, java.util.UUID> daysOf(List<Card> cards) {
        Map<DayOfWeek, java.util.UUID> days = new java.util.EnumMap<>(DayOfWeek.class);
        cards.stream().filter(one -> one.on() != null).forEach(one -> days.put(one.on(), one.id()));
        return days;
    }

    /** A card away from the day the athlete gave it: worse than any rule between two days, except two hard sessions in one. */
    static final double CARD_OFF_ITS_DAY = 5_000_000;

    /** {@link #CARD_OFF_ITS_DAY} for every day whose card is in the week, and not there. */
    static double offItsDay(PlanWriter.Session[] onDay, Map<DayOfWeek, java.util.UUID> days) {
        double cost = 0;
        for (var day : days.entrySet()) {
            PlanWriter.Session there = onDay[day.getKey().getValue()];
            boolean here = there != null && day.getValue().equals(there.scheduleId());
            if (!here && java.util.Arrays.stream(onDay).anyMatch(one -> one != null && day.getValue().equals(one.scheduleId()))) {
                cost += CARD_OFF_ITS_DAY;
            }
        }
        return cost;
    }

    /** Le schede della settimana {@code w}: tutte quando bastano, se no la A o la B. */
    static List<Card> rotation(List<Card> cards, int times, int w) {
        if (cards.size() <= times) {
            return cards;
        }
        int from = w % 2 == 0 ? 0 : times;
        List<Card> week = new ArrayList<>(times);
        for (int i = 0; i < times; i++) {
            week.add(cards.get((from + i) % cards.size()));
        }
        return week;
    }

    /**
     * Che seduta del generatore somiglia a una scritta a mano, per le regole fra i giorni: dalla disciplina e dal tipo,
     * quando c'è. La palestra è la pesante intera: il suo carico vero lo dice la scheda ({@link PlanWriter.Session#load}),
     * e senza scheda non si sa, e costa come se caricasse ({@link SessionLoads.Load#UNKNOWN}).
     */
    static Workout workoutOf(SportType sport, SessionKind kind) {
        if (sport == null) {
            return Workout.HYB_AEROBIC;
        }
        return switch (sport) {
            case RUNNING, TRAIL -> kind == SessionKind.LONG_RUN ? Workout.RUN_LONG
                    : kind == SessionKind.QUALITY || kind == SessionKind.COMPROMISED ? Workout.RUN_INTERVALS
                    : Workout.RUN_EASY;
            case SWIMMING -> kind == SessionKind.QUALITY ? Workout.SWIM_PACE : Workout.SWIM_EASY;
            case WALKING -> kind == SessionKind.QUALITY ? Workout.WALK_BRISK : Workout.WALK_EASY;
            case HIKING -> kind == SessionKind.QUALITY ? Workout.HIKE_HILLS
                    : kind == SessionKind.LONG_RUN ? Workout.HIKE_LONG : Workout.HIKE_EASY;
            case HYROX, OCR -> kind == SessionKind.COMPROMISED ? Workout.HYB_COMPROMISED : Workout.HYB_METCON;
            case CROSSFIT -> Workout.HYB_WOD;
            case STRENGTH -> Workout.GYM_HEAVY;
            default -> Workout.HYB_AEROBIC;
        };
    }

    /**
     * La palestra pesante divisa fra gambe e busto (31/10, Luca: «la palestra pesante va divisa»). In un piano con altre
     * discipline una seduta pesante intera stanca insieme le gambe della corsa e le spalle del nuoto: divisa, le gambe
     * pesanti vanno lontano dalla corsa di qualità e il busto lontano dal nuoto duro. Con due sedute di palestra o più la
     * prima pesante diventa di gambe e la seconda di busto (lo schema sopra/sotto, il più usato con l'allenamento
     * concorrente); con una sola resta intera, perché dividerla vorrebbe dire allenare ogni distretto una settimana su due.
     * Una scheda dell'atleta non si divide mai: è già quella che è ({@link PlanWriter.Session#scheduleId}).
     */
    static List<PlanWriter.Session> split(List<PlanWriter.Session> sessions) {
        List<PlanWriter.Session> gym = sessions.stream()
                .filter(one -> one.sport() == SportType.STRENGTH && one.scheduleId() == null).toList();
        PlanWriter.Session heavy = gym.stream().filter(one -> one.workout() == Workout.GYM_HEAVY).findFirst().orElse(null);
        PlanWriter.Session other = gym.stream()
                .filter(one -> one.workout() == Workout.GYM_VOLUME || one.workout() == Workout.GYM_ACCESSORY)
                .findFirst().orElse(null);
        if (heavy == null || other == null) {
            return sessions;
        }
        List<PlanWriter.Session> out = new ArrayList<>();
        for (PlanWriter.Session one : sessions) {
            Workout as = one == heavy ? Workout.GYM_HEAVY_LOWER : one == other ? Workout.GYM_HEAVY_UPPER : one.workout();
            // Gli argomenti di chi diventa: minuti e serie della seduta pesante, che sono le stesse della chiave nuova.
            List<Object> args = one == other ? heavy.args() : one.args();
            out.add(as == one.workout() ? one
                    : new PlanWriter.Session(one.day(), one.sport(), one.kind(), as, one.km(), heavy.minutes(), args));
        }
        return out;
    }

    /**
     * La settimana con i test rimasti indietro al posto della prima seduta della loro disciplina: la più dura, se ce n'è una,
     * così la settimana resta con una seduta dura sola, come il test d'inizio dei blocchi verso una gara. The strength test in
     * the place of the gym heaviest on the legs, as in {@link #withCards}.
     */
    static List<PlanWriter.Session> withTests(List<PlanWriter.Session> sessions, List<PlanWriter.Session> tests) {
        List<PlanWriter.Session> out = new ArrayList<>(sessions);
        for (PlanWriter.Session test : tests) {
            if (out.stream().anyMatch(one -> alikeSports(one, test) && PlanTests.Test.is(one.workout()))) {
                continue;
            }
            int at = -1;
            for (int i = 0; i < out.size(); i++) {
                if (alikeSports(out.get(i), test) && (at < 0 || likeATest(out.get(i)) > likeATest(out.get(at)))) {
                    at = i;
                }
            }
            if (at >= 0) {
                out.set(at, test.on(out.get(at).day()));
            }
        }
        return out;
    }

    /** How like a test a session is: hard, and in the gym heavy on the legs. */
    private static int likeATest(PlanWriter.Session one) {
        return !hard(one) ? 0 : one.sport() == SportType.STRENGTH && legsHeavy(one) ? 2 : 1;
    }

    /**
     * I giorni della settimana e chi va dove: si provano tutti i giorni liberi, e le sedute fissate restano dove sono. Senza
     * fissate, i giorni di {@link ProgrammeWriter#chooseDays} si lasciano solo quando le gambe ci guadagnano (28/12, {@link
     * #OFF_THE_CHOSEN_DAYS}); fino ad allora erano gli unici provati.
     *
     * @param hardOk     una dura del piano nel giorno di una dura d'altri, dove la ricerca non ha potuto evitarlo, si scrive
     *                   ({@link Extras#hardBesideOk})
     * @param skipped dove si annotano i giorni di quelle che, senza {@code hardOk}, non si scrivono
     */
    private static List<Placed> place(PlanWriter.Spec base, LocalDate monday, List<PlanWriter.Session> sessions,
            List<PlanWriter.Session> pinned, double alike, boolean firstWeek, PlanWishes wishes, PlanReview review,
            Map<DayOfWeek, java.util.UUID> cardDays, LastWeek last, List<PlanWriter.Session> beside, boolean hardOk, List<PlanWriter.Session> skipped) {
        PlanWriter.Session[] aside = asideOf(beside);
        Set<DayOfWeek> blocked = EnumSet.noneOf(DayOfWeek.class);
        blocked.addAll(base.unavailable() == null ? Set.of() : base.unavailable());
        LocalDate from = base.writeFrom() == null ? base.planStart() : base.writeFrom();
        Set<LocalDate> taken = base.taken() == null ? Set.of() : base.taken();
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            boolean nearTheRace = base.raceDay() != null && !day.isBefore(base.raceDay().minusDays(2))
                    && !day.isAfter(base.raceDay());
            if (day.isBefore(from) || day.isAfter(base.end()) || taken.contains(day) || nearTheRace) {
                blocked.add(day.getDayOfWeek());
            }
        }
        PlanWriter.Session[] fixed = new PlanWriter.Session[8];
        for (PlanWriter.Session one : pinned) {
            int d = one.day().getDayOfWeek().getValue();
            if (fixed[d] == null) {
                fixed[d] = one;
            }
        }
        boolean spread = !pinned.isEmpty() || !wishes.isEmpty() || !beside.isEmpty() || !cardDays.isEmpty();
        List<DayOfWeek> days = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            if (!blocked.contains(day) && fixed[day.getValue()] == null) {
                days.add(day);
            }
        }
        // Meno giorni che sedute: restano fuori le ultime, cioè le più leggere di ogni disciplina (PlanWriter le mette
        // in coda), cominciando dalla disciplina che ne ha di più.
        List<PlanWriter.Session> kept = trimmed(sessions, days.size());
        double chosenDays = spread || kept.isEmpty() ? 0 : ProgrammeWriter.cost(ProgrammeWriter.chooseDays(kept.size(), blocked)
                .stream().map(DayOfWeek::getValue).toList());
        int[] order = new Search(kept, days, fixed, alike, spread, chosenDays, firstWeek, wishes, review, cardDays, last, aside).best();
        PlanWriter.Session[] onDay = fixed.clone();
        for (int i = 0; i < kept.size(); i++) {
            onDay[days.get(order[i]).getValue()] = kept.get(i);
        }
        List<Placed> placed = new ArrayList<>();
        PlanWriter.Session[] seen = besides(onDay, aside);
        for (int d = 1; d <= 7; d++) {
            if (onDay[d] == null || fixed[d] != null) {
                continue;
            }
            // Due dure nello stesso giorno (30/11): la ricerca le evita sempre (SAME_DAY_HARD); dove non ha potuto, la seduta
            // del piano si scrive se l'atleta le ha approvate - la proposta le elenca - e se no si salta, e il giorno si dice.
            boolean together = aside[d] != null && hard(aside[d]) && hard(onDay[d]);
            LocalDate day = monday.plusDays(d - 1L);
            if (together && !hardOk) {
                skipped.add(onDay[d].on(day));
                continue;
            }
            placed.add(new Placed(onDay[d].on(day), why(seen, d), together));
        }
        return List.copyOf(placed);
    }

    private static List<PlanWriter.Session> trimmed(List<PlanWriter.Session> sessions, int room) {
        List<PlanWriter.Session> kept = new ArrayList<>(sessions);
        while (kept.size() > room) {
            PlanWriter.Session drop = null;
            long most = -1;
            for (PlanWriter.Session one : kept) {
                long same = kept.stream().filter(other -> alikeSports(other, one)).count();
                if (same >= most) {
                    most = same;
                    drop = one;
                }
            }
            kept.remove(drop);
        }
        return kept;
    }

    /**
     * La disposizione che costa meno: per ogni seduta l'indice del suo giorno fra quelli possibili. Si provano tutte, in
     * ordine lessicografico, e a parità vince la prima trovata: al più 7! = 5040, con sei o sette sedute su sette giorni.
     * When the coach has read the plan they are all tried again, and the one nearest to its week wins among those that cost
     * at most {@link #COACH_MAY_COST} more.
     */
    private static final class Search {

        private final List<PlanWriter.Session> sessions;
        private final List<DayOfWeek> days;
        private final PlanWriter.Session[] fixed;
        private final double alike;
        private final boolean spread;
        private final double chosenDays;
        private final boolean firstWeek;
        private final PlanWishes wishes;
        private final PlanReview review;
        private final Map<DayOfWeek, java.util.UUID> cardDays;
        private final LastWeek last;
        private final PlanWriter.Session[] aside;
        private final int[] current;
        private final boolean[] used;
        private int[] best;
        private double bestCost = Double.MAX_VALUE;
        /**
         * The second look, with the coach's week: the most an order may cost, our own best, and how far from the coach's week
         * the nearest one is.
         */
        private double limit = -1;
        private PlanWriter.Session[] ours;
        private double nearest = Double.MAX_VALUE;

        Search(List<PlanWriter.Session> sessions, List<DayOfWeek> days, PlanWriter.Session[] fixed,
                double alike, boolean spread, double chosenDays, boolean firstWeek, PlanWishes wishes, PlanReview review,
                Map<DayOfWeek, java.util.UUID> cardDays, LastWeek last, PlanWriter.Session[] aside) {
            this.sessions = sessions;
            this.aside = aside;
            this.wishes = wishes;
            this.review = review;
            this.cardDays = cardDays;
            this.last = last;
            this.days = days;
            this.fixed = fixed;
            this.alike = alike;
            this.spread = spread;
            this.chosenDays = chosenDays;
            this.firstWeek = firstWeek;
            this.current = new int[sessions.size()];
            this.used = new boolean[days.size()];
            this.best = new int[sessions.size()];
            for (int i = 0; i < best.length; i++) {
                best[i] = i;
            }
        }

        int[] best() {
            visit(0);
            if (!review.days().isEmpty() && !sessions.isEmpty()) {
                limit = bestCost + COACH_MAY_COST;
                ours = besides(onTheDays(best), aside);
                bestCost = Double.MAX_VALUE;
                visit(0);
            }
            return best;
        }

        /** The week with each session on its day, the fixed ones too. */
        private PlanWriter.Session[] onTheDays(int[] order) {
            PlanWriter.Session[] onDay = fixed.clone();
            for (int k = 0; k < sessions.size(); k++) {
                onDay[days.get(order[k]).getValue()] = sessions.get(k);
            }
            return onDay;
        }

        /** Whether this order is the best so far: the cheapest, or on the second look the nearest to the coach's week. */
        private boolean better(PlanWriter.Session[] onDay, PlanWriter.Session[] seen, double cost) {
            if (limit < 0) {
                return cost < bestCost;
            }
            if (cost >= limit || alike > 0 && moreInARow(seen, MixedWeeks::alikeAgain)
                    || moreInARow(seen, MixedWeeks::legsInTheGymAgain)) {
                return false;
            }
            double away = away(onDay, fixed, review);
            if (away < nearest || (away == nearest && cost < bestCost)) {
                nearest = away;
                return true;
            }
            return false;
        }

        /** Whether more of these pairs are on consecutive days than in our order, with the Monday after a Sunday or without. */
        private boolean moreInARow(PlanWriter.Session[] seen, BiPredicate<PlanWriter.Session, PlanWriter.Session> pair) {
            return inARow(seen, false, pair) > inARow(ours, false, pair) || inARow(seen, true, pair) > inARow(ours, true, pair);
        }

        /** How far these days are from the spread {@link ProgrammeWriter#chooseDays} gives; the pinned weeks have their own. */
        private double offTheChosenDays() {
            if (spread || current.length == 0) {
                return 0;
            }
            List<Integer> on = java.util.Arrays.stream(current).map(j -> days.get(j).getValue()).sorted().boxed().toList();
            return OFF_THE_CHOSEN_DAYS * (ProgrammeWriter.cost(on) - chosenDays);
        }

        private void visit(int i) {
            if (i == sessions.size()) {
                PlanWriter.Session[] onDay = onTheDays(current);
                // Le regole fra i giorni sulla settimana con le sedute accanto (30/11): la più dura di ogni giorno.
                PlanWriter.Session[] seen = besides(onDay, aside);
                double cost = cost(seen, alike, spread) + (firstWeek ? testsLate(sessions, current, days) : 0)
                        + wishCost(onDay, wishes) + offItsDay(onDay, cardDays) + acrossTheWeek(last.seen(), seen, alike) + sameDay(onDay, fixed, aside)
                        + offTheChosenDays() + besideLastWeek(last.own(), onDay);
                if (better(onDay, seen, cost)) {
                    bestCost = cost;
                    best = current.clone();
                }
                return;
            }
            for (int j = 0; j < days.size(); j++) {
                if (!used[j]) {
                    used[j] = true;
                    current[i] = j;
                    visit(i + 1);
                    used[j] = false;
                }
            }
        }
    }

    /**
     * Le sedute accanto di una settimana per giorno (1 lunedì … 7 domenica): la più dura, dove un giorno ne ha più d'una.
     */
    static PlanWriter.Session[] asideOf(List<PlanWriter.Session> beside) {
        PlanWriter.Session[] aside = new PlanWriter.Session[8];
        for (PlanWriter.Session one : beside) {
            int d = one.day().getDayOfWeek().getValue();
            if (aside[d] == null || (hard(one) && !hard(aside[d]))) {
                aside[d] = one;
            }
        }
        return aside;
    }

    /**
     * La settimana come la leggono le regole fra i giorni, con le sedute accanto (30/11): per ogni giorno quella del piano, o
     * quella d'altri se il piano lì non ha niente o se è la più dura. Così il lunedì di una palestra pesante d'altri pesa sul
     * martedì del piano nuovo come se fosse sua.
     */
    static PlanWriter.Session[] besides(PlanWriter.Session[] onDay, PlanWriter.Session[] aside) {
        PlanWriter.Session[] seen = onDay.clone();
        for (int d = 1; d <= 7; d++) {
            if (aside[d] != null && (seen[d] == null || (hard(aside[d]) && !hard(seen[d])))) {
                seen[d] = aside[d];
            }
        }
        return seen;
    }

    /** Quanto costano le sedute del piano nei giorni con un allenamento d'altri accanto (30/11). */
    static double sameDay(PlanWriter.Session[] onDay, PlanWriter.Session[] fixed, PlanWriter.Session[] aside) {
        double cost = 0;
        for (int d = 1; d <= 7; d++) {
            if (onDay[d] == null || fixed[d] != null || aside[d] == null) {
                continue;
            }
            cost += BESIDE_SAME_DAY;
            if (alikeSports(onDay[d], aside[d])) {
                cost += BESIDE_SAME_SPORT;
            }
            if (hard(onDay[d]) && hard(aside[d])) {
                cost += SAME_DAY_HARD;
            }
        }
        return cost;
    }

    /**
     * Nella prima settimana del piano il test di ogni disciplina è la sua prima seduta (Luca, 03/11: «tipicamente la prima
     * seduta di ogni disciplina dovrebbe essere un test che ricalibra eventualmente tutto il piano»): {@link #TEST_NOT_FIRST}
     * per ogni seduta della stessa disciplina che il piano mette prima del suo test. Le sedute fissate (fatte o scritte a
     * mano) non contano: sono dell'atleta, e il piano non le sposta.
     */
    static double testsLate(List<PlanWriter.Session> sessions, int[] dayIndex, List<DayOfWeek> days) {
        double cost = 0;
        for (int t = 0; t < sessions.size(); t++) {
            PlanWriter.Session test = sessions.get(t);
            if (!PlanTests.Test.is(test.workout())) {
                continue;
            }
            int testDay = days.get(dayIndex[t]).getValue();
            for (int k = 0; k < sessions.size(); k++) {
                if (k != t && alikeSports(sessions.get(k), test) && days.get(dayIndex[k]).getValue() < testDay) {
                    cost += TEST_NOT_FIRST;
                }
            }
        }
        return cost;
    }

    /**
     * Quanto costa una settimana, giorno per giorno (1 lunedì … 7 domenica): le regole di carico fra giorni di fila, poi
     * dove stanno le sedute nella settimana.
     *
     * @param alikeInARow l'atleta ha detto che due attività uguali possono stare in giorni di fila
     * @param spread      i giorni non li ha scelti {@link ProgrammeWriter#chooseDays}: il riposo in mezzo è un costo
     */
    static double cost(PlanWriter.Session[] onDay, boolean alikeInARow, boolean spread) {
        return cost(onDay, alikeInARow ? 0 : ALIKE_REGION_AGAIN, spread);
    }

    /** Come {@link #cost(PlanWriter.Session[], boolean, boolean)}, con il peso di due palestre uguali di fila già scelto. */
    static double cost(PlanWriter.Session[] onDay, double alike, boolean spread) {
        double cost = 0;
        for (int d = 1; d <= 7; d++) {
            PlanWriter.Session one = onDay[d];
            if (one == null) {
                continue;
            }
            if (legsHeavy(one) || upperHeavy(one)) {
                cost += PER_DAY_OUT_OF_PLACE * (d - 1);
            }
            Workout w = one.workout();
            if (LONG_ONES.contains(w)) {
                cost += PER_DAY_OUT_OF_PLACE * (7 - d) + (d <= DayOfWeek.FRIDAY.getValue() ? LONG_ON_A_WEEKDAY : 0);
            }
        }
        for (int d = 2; d <= 7; d++) {
            PlanWriter.Session before = onDay[d - 1];
            PlanWriter.Session today = onDay[d];
            cost += d >= 3 ? twoDaysApart(onDay[d - 2], today) : 0;
            if (before == null || today == null) {
                continue;
            }
            cost += clashCost(before, today) + sameAgain(before, today, alike);
            if (alikeSports(before, today)) {
                cost += SAME_SPORT_IN_A_ROW;
            }
            if (spread) {
                cost += BACK_TO_BACK;
            }
        }
        // La domenica e il lunedì dopo (06/11 le due palestre, 28/12 ogni regola): le settimane si dispongono una alla volta e
        // si somigliano, quindi la domenica si guarda contro il lunedì della stessa settimana. Senza, ogni settimana chiudeva
        // con le gambe pesanti la domenica e apriva con il lungo il lunedì. Un test non c'è la settimana dopo, e non conta.
        PlanWriter.Session saturday = nextWeekToo(onDay[6]);
        PlanWriter.Session sunday = nextWeekToo(onDay[7]);
        PlanWriter.Session monday = nextWeekToo(onDay[1]);
        if (sunday != null && monday != null) {
            cost += clashCost(sunday, monday) + sameAgain(sunday, monday, alike);
        } else if (onDay[7] != null && onDay[1] != null && alike >= ALIKE_SAID_NO
                && alikeAgain(onDay[7], onDay[1], alike)) {
            cost += alike;
        }
        return cost + twoDaysApart(saturday, monday) + twoDaysApart(sunday, nextWeekToo(onDay[2]));
    }

    /**
     * What two days running on the same thing cost: the athlete's rule first when they have not said yes (06/11), also between
     * two heavy gyms, or the same muscles heavy again. Counted from Sunday to Monday too (28/12): with a yes the plan closed a
     * week with the chest card and opened the next with the same one.
     */
    private static double sameAgain(PlanWriter.Session before, PlanWriter.Session today, double alike) {
        double card = sameCard(before, today) ? SAME_CARD_AGAIN : 0;
        if (alike > 0 && alikeAgain(before, today, alike)) {
            return card + alike;
        }
        return (legsHeavy(before) && legsHeavy(today)) || (upperHeavy(before) && upperHeavy(today))
                ? card + SAME_REGION_HEAVY_AGAIN : card;
    }

    /** The same gym: the athlete's same card, or the same of Myono's, which writes one card for each kind. */
    static boolean sameCard(PlanWriter.Session before, PlanWriter.Session today) {
        if (before.sport() != SportType.STRENGTH || today.sport() != SportType.STRENGTH) {
            return false;
        }
        return before.scheduleId() != null ? before.scheduleId().equals(today.scheduleId())
                : today.scheduleId() == null && before.load() == null && today.load() == null
                        && before.workout() == today.workout();
    }

    /** A session the week after will have too, or null: a test comes back weeks later. */
    private static PlanWriter.Session nextWeekToo(PlanWriter.Session one) {
        return one == null || PlanTests.Test.is(one.workout()) ? null : one;
    }

    /**
     * Quanto una settimana si allontana da quello che l'atleta ha scritto sotto la proposta del piano (05/11): {@link
     * #WISHED_DAY} per ogni giorno chiesto per una disciplina che quel giorno non ce l'ha, quando la settimana ne ha almeno una
     * (una settimana senza nuoto non ha un nuoto da mettere di domenica); {@link #HARD_ON_AN_EASY_DAY} per ogni seduta dura in
     * un giorno senza sedute dure.
     */
    static double wishCost(PlanWriter.Session[] onDay, PlanWishes wishes) {
        if (wishes == null || wishes.isEmpty()) {
            return 0;
        }
        double cost = 0;
        for (var wish : wishes.sports().entrySet()) {
            boolean inTheWeek = false;
            for (int d = 1; d <= 7; d++) {
                inTheWeek |= onDay[d] != null && onDay[d].sport() == wish.getValue();
            }
            PlanWriter.Session there = onDay[wish.getKey().getValue()];
            if (inTheWeek && (there == null || there.sport() != wish.getValue())) {
                cost += WISHED_DAY;
            }
        }
        for (DayOfWeek day : wishes.easy()) {
            PlanWriter.Session there = onDay[day.getValue()];
            if (there != null && hard(there)) {
                cost += HARD_ON_AN_EASY_DAY;
            }
        }
        for (DayOfWeek day : wishes.never().keySet()) {
            PlanWriter.Session there = onDay[day.getValue()];
            if (there != null && wishes.never(day, there.sport())) {
                cost += NEVER_ON_THAT_DAY;
            }
        }
        return cost;
    }

    /**
     * Le regole fra un giorno e il dopo anche a cavallo di due settimane (05/11): fino ad allora ogni settimana si disponeva
     * da sola, e il lungo della domenica poteva avere le ripetute il lunedì dopo. {@code before} sono le sedute della
     * settimana prima per giorno (6 sabato, 7 domenica), fatte, scritte a mano o del piano.
     */
    static double acrossTheWeek(PlanWriter.Session[] before, PlanWriter.Session[] onDay) {
        return acrossTheWeek(before, onDay, 0);
    }

    /**
     * Come {@link #acrossTheWeek(PlanWriter.Session[], PlanWriter.Session[])}, e con le due palestre uguali fra la domenica e
     * il lunedì (06/11): senza, la regola dell'atleta valeva dentro alla settimana e non fra una e l'altra.
     */
    static double acrossTheWeek(PlanWriter.Session[] before, PlanWriter.Session[] onDay, double alike) {
        if (before == null) {
            return 0;
        }
        PlanWriter.Session saturday = before[6];
        PlanWriter.Session sunday = before[7];
        PlanWriter.Session monday = onDay[1];
        PlanWriter.Session tuesday = onDay[2];
        double cost = twoDaysApart(saturday, monday) + twoDaysApart(sunday, tuesday);
        if (sunday != null && monday != null) {
            cost += clashCost(sunday, monday) + sameAgain(sunday, monday, alike);
        }
        return cost < HARD_TWO_DAYS_APART ? cost * ONCE : cost;
    }

    /**
     * How far a week is from the days the coach gave: one for each of the plan's sessions on a day the coach gave to another
     * sport or left free, half when the sport is right and the kind is not (a card of week B on the day of one of week A).
     */
    static double away(PlanWriter.Session[] onDay, PlanWriter.Session[] fixed, PlanReview review) {
        double away = 0;
        for (int d = 1; d <= 7; d++) {
            if (onDay[d] == null || fixed[d] != null) {
                continue;
            }
            PlanReview.Slot wanted = review.days().get(DayOfWeek.of(d));
            PlanReview.Slot there = slotOf(onDay[d]);
            away += wanted == null || wanted.sport() != there.sport() ? 1 : wanted.role() != there.role() ? 0.5 : 0;
        }
        return away;
    }

    /** What a session is in the week, as the coach reads it and moves it ({@link PlanReview.Slot}). */
    static PlanReview.Slot slotOf(PlanWriter.Session one) {
        PlanReview.Role role;
        if (one.sport() == SportType.STRENGTH) {
            boolean legs = legsHeavy(one) || someLegs(one);
            boolean upper = upperHeavy(one);
            role = legs && upper ? PlanReview.Role.WHOLE : legs ? PlanReview.Role.LEGS
                    : upper ? PlanReview.Role.UPPER : PlanReview.Role.LIGHT;
        } else {
            role = LONG_ONES.contains(one.workout()) ? PlanReview.Role.LONG
                    : hard(one) ? PlanReview.Role.HARD : PlanReview.Role.EASY;
        }
        return new PlanReview.Slot(one.sport(), role);
    }

    /** How many of these pairs are on consecutive days, with the Monday after a Sunday or without. */
    private static int inARow(PlanWriter.Session[] onDay, boolean intoMonday,
            BiPredicate<PlanWriter.Session, PlanWriter.Session> pair) {
        int pairs = 0;
        for (int d = intoMonday ? 1 : 2; d <= 7; d++) {
            PlanWriter.Session before = d == 1 ? onDay[7] : onDay[d - 1];
            pairs += before != null && onDay[d] != null && pair.test(before, onDay[d]) ? 1 : 0;
        }
        return pairs;
    }

    /**
     * {@link #A_DAY_THAT_WAS_FREE} and {@link #SAME_AS_LAST_WEEK}, for each session of the week; a test counts for none.
     */
    static double besideLastWeek(PlanWriter.Session[] before, PlanWriter.Session[] onDay) {
        if (before == null) {
            return 0;
        }
        boolean onlyRuns = java.util.Arrays.stream(onDay).allMatch(one -> one == null || one.sport().isRun());
        double cost = 0;
        for (int d = 1; d <= 7; d++) {
            PlanWriter.Session now = nextWeekToo(onDay[d]);
            if (now == null) {
                continue;
            }
            if (before[d] == null) {
                cost += onlyRuns ? A_DAY_THAT_WAS_FREE / 2 : A_DAY_THAT_WAS_FREE;
            } else if (!now.sport().isRun() && sameAsLastWeek(before[d], now)) {
                cost += SAME_AS_LAST_WEEK;
            }
        }
        return cost;
    }

    /** The same card, or the same part of the week. */
    private static boolean sameAsLastWeek(PlanWriter.Session was, PlanWriter.Session now) {
        return now.sport() == SportType.STRENGTH ? sameCard(was, now) : slotOf(was).equals(slotOf(now));
    }

    /** Pesa sulle gambe il giorno dopo: dal carico della scheda quando c'è, se no dal tipo di seduta. */
    static boolean legsHeavy(PlanWriter.Session one) {
        return one.load() == null ? HEAVY_LEGS.contains(one.workout())
                : !Boolean.FALSE.equals(one.load().heavyOrUnknown(Region.LOWER));
    }

    /** Pesa su spalle e braccia il giorno dopo: come {@link #legsHeavy}, per il busto. */
    static boolean upperHeavy(PlanWriter.Session one) {
        return one.load() == null ? HEAVY_UPPER.contains(one.workout())
                : !Boolean.FALSE.equals(one.load().heavyOrUnknown(Region.UPPER));
    }

    /** Una seduta dura: dal tipo, o per una palestra con il suo carico, pesante su un distretto. */
    static boolean hard(PlanWriter.Session one) {
        return one.load() == null ? one.workout().hard() : legsHeavy(one) || upperHeavy(one);
    }

    /**
     * What one session costs the day after another, for the rules that clash whatever the sport: fresh legs after a session
     * heavy on the legs, an intense swim or a WOD after one heavy on the upper body, leg work in the gym after leg work in
     * the gym, and a hard one after a hard one. The week's cost ({@link #cost}) adds it day by day, and a test put back in the
     * plan ({@code TestPlacement}) goes only where it is zero, before and after.
     */
    static double clashCost(PlanWriter.Session before, PlanWriter.Session today) {
        double cost = legsCost(before, today);
        if (upperHeavy(before) && INTENSE_SWIM.contains(today.workout())) {
            cost += SWIM_AFTER_UPPER;
        }
        if (upperHeavy(before) && wantsFreshUpper(today)) {
            cost += FRESH_UPPER_AFTER_HEAVY;
        }
        if (legsInTheGymAgain(before, today)) {
            cost += LEGS_IN_THE_GYM_AGAIN;
        }
        if (hard(before) && hard(today)) {
            cost += legsAndArms(before, today) || legsAndArms(today, before) ? HARD_AFTER_HARD_ELSEWHERE : HARD_AFTER_HARD;
        }
        return cost;
    }

    /** {@link #LEGS_IN_THE_GYM_AGAIN}: two gyms with leg work in both, one of the two heavy. */
    static boolean legsInTheGymAgain(PlanWriter.Session before, PlanWriter.Session today) {
        return someLegs(before) && someLegs(today) && (legsHeavy(before) || legsHeavy(today));
    }

    /**
     * The legs from one day to the next (28/12). Before a key run - a hard or a long one - no leg work in the gym, heavy or
     * not, and no other key run; after one, no heavy legs. Heavy legs after a hard run are already {@link #HARD_AFTER_HARD}.
     */
    private static double legsCost(PlanWriter.Session before, PlanWriter.Session today) {
        boolean keyBefore = keyRun(before);
        if (keyRun(today)) {
            return legsHeavy(before) ? FRESH_LEGS_AFTER_HEAVY : keyBefore ? KEY_RUNS_IN_A_ROW
                    : someLegs(before) ? FRESH_LEGS_AFTER_SOME : 0;
        }
        if (!keyBefore) {
            return 0;
        }
        return legsHeavy(today) ? hard(before) ? 0 : HEAVY_LEGS_AFTER_A_LONG_RUN
                : someLegs(today) ? SOME_LEGS_AFTER_A_KEY_RUN : 0;
    }

    /** A session that wants fresh legs and leaves them tired: a hard or a long run, the same on a trail or a hike, a match. */
    private static boolean keyRun(PlanWriter.Session one) {
        return WANTS_FRESH_LEGS.contains(one.workout()) || one.workout() == Workout.OTHER_OWN && legsHeavy(one);
    }

    /** A session that wants fresh arms: a WOD, or a sport of theirs that loads them («arrampicata»). */
    private static boolean wantsFreshUpper(PlanWriter.Session one) {
        return WANTS_FRESH_UPPER.contains(one.workout()) || one.workout() == Workout.OTHER_OWN && upperHeavy(one);
    }

    /** One is all legs and the other all upper body, by what they load heavily. */
    private static boolean legsAndArms(PlanWriter.Session legs, PlanWriter.Session arms) {
        return (keyRun(legs) || legsHeavy(legs)) && !upperHeavy(legs)
                && (upperHeavy(arms) || INTENSE_SWIM.contains(arms.workout())) && !legsHeavy(arms) && !keyRun(arms);
    }

    /** A gym session with at least some leg work: a recall card, a total body. */
    private static boolean someLegs(PlanWriter.Session one) {
        return one.sport() == SportType.STRENGTH && level(one, Region.LOWER).compareTo(Intensity.MODERATE) >= 0;
    }

    /** Two sessions with a day between them: two hard ones of a sport, a hard run and the long one, heavy legs and a key run. */
    private static double twoDaysApart(PlanWriter.Session twoBefore, PlanWriter.Session today) {
        if (twoBefore == null || today == null) {
            return 0;
        }
        if (hard(twoBefore) && hard(today) && alikeSports(twoBefore, today)) {
            return HARD_TWO_DAYS_APART;
        }
        if (!keyRun(today)) {
            return 0;
        }
        return keyRun(twoBefore) ? KEY_RUNS_TWO_DAYS_APART : legsHeavy(twoBefore) ? HEAVY_LEGS_TWO_DAYS_BEFORE : 0;
    }

    /** Whether {@code today} clashes with {@code before}, the day before it ({@link #clashCost}). */
    static boolean clashes(PlanWriter.Session before, PlanWriter.Session today) {
        return clashCost(before, today) > 0;
    }

    /** The test of a discipline, as the plans write it: one per sport, hard, with its own rules for the days around it. */
    static Workout testOf(SportType sport) {
        if (sport == null) {
            return Workout.OTHER_TEST;
        }
        return switch (sport) {
            case RUNNING, TRAIL -> Workout.RUN_TEST;
            case SWIMMING -> Workout.SWIM_TEST;
            case STRENGTH -> Workout.GYM_TEST;
            case WALKING -> Workout.WALK_TEST;
            case HIKING -> Workout.HIKE_TEST;
            case HYROX, OCR, CROSSFIT -> Workout.HYB_TEST;
            default -> Workout.OTHER_TEST;
        };
    }

    /**
     * I giorni con una seduta dura fra queste: per il blocco verso una gara accanto agli altri (30/11, {@code
     * PlanCalendar.raceBlock}), che la stessa regola la legge da qui.
     */
    static Set<LocalDate> hardDaysOf(List<PlanWriter.Session> sessions) {
        return sessions.stream().filter(MixedWeeks::hard).map(PlanWriter.Session::day)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** I giorni dopo una seduta che pesa sulle gambe, fra queste: lì una dura vuole le gambe fresche ({@link #legsHeavy}). */
    static Set<LocalDate> afterLegsHeavyOf(List<PlanWriter.Session> sessions) {
        return sessions.stream().filter(MixedWeeks::legsHeavy).map(one -> one.day().plusDays(1))
                .collect(java.util.stream.Collectors.toSet());
    }

    /**
     * Due sedute «uguali» in giorni di fila, per la regola che pesa {@code alike}: due palestre sullo stesso distretto
     * ({@link #alikeAgain(PlanWriter.Session, PlanWriter.Session)}), e con il no dell'atleta ({@link #ALIKE_SAID_NO}, o «mai
     * due sedute uguali di fila» scritto nel riquadro) anche due sedute della stessa disciplina qualunque (Luca, 07/11, con
     * il test dei 5 km e la corsa del giorno dopo: «non deve mettere sedute vicine»). Fino ad allora il no valeva per la sola
     * palestra, e due corse di fila costavano {@link #SAME_SPORT_IN_A_ROW}, meno di quasi ogni altra regola.
     */
    static boolean alikeAgain(PlanWriter.Session before, PlanWriter.Session today, double alike) {
        if (alike >= ALIKE_SAID_NO && alikeSports(before, today)) {
            return true;
        }
        return alikeAgain(before, today);
    }

    /** Due palestre almeno medie sullo stesso distretto, gambe o busto. */
    static boolean alikeAgain(PlanWriter.Session before, PlanWriter.Session today) {
        if (before.sport() != SportType.STRENGTH || today.sport() != SportType.STRENGTH) {
            return false;
        }
        for (Region region : List.of(Region.LOWER, Region.UPPER)) {
            if (level(before, region).compareTo(Intensity.MODERATE) >= 0
                    && level(today, region).compareTo(Intensity.MODERATE) >= 0) {
                return true;
            }
        }
        return false;
    }

    /** Quanto una palestra carica un distretto: dalla sua scheda, o dal tipo della seduta del generatore. */
    private static Intensity level(PlanWriter.Session one, Region region) {
        if (one.load() != null) {
            Boolean heavy = one.load().heavyOrUnknown(region);
            if (heavy == null || heavy) {
                return Intensity.HEAVY;
            }
            Intensity level = one.load().of(region);
            return level == null ? Intensity.LIGHT : level;
        }
        return switch (one.workout()) {
            case GYM_HEAVY, GYM_TEST -> Intensity.HEAVY;
            case GYM_HEAVY_LOWER -> region == Region.LOWER ? Intensity.HEAVY : Intensity.LIGHT;
            case GYM_HEAVY_UPPER -> region == Region.UPPER ? Intensity.HEAVY : Intensity.LIGHT;
            case GYM_VOLUME, HYB_STRENGTH -> Intensity.MODERATE;
            case GYM_LEGS -> region == Region.LOWER ? Intensity.MODERATE : Intensity.LIGHT;
            default -> Intensity.LIGHT;
        };
    }

    /** Perché la seduta del giorno {@code d} sta lì: la chiave della frase, o null quando non c'è niente da dire. */
    private static String why(PlanWriter.Session[] onDay, int d) {
        PlanWriter.Session today = onDay[d];
        PlanWriter.Session before = d > 1 ? onDay[d - 1] : null;
        int first = 1;
        while (first <= 7 && onDay[first] == null) {
            first++;
        }
        if (legsHeavy(today) && d == first) {
            return "mixedPlan.why.heavyFirst";
        }
        if (before != null && legsHeavy(before) && !WANTS_FRESH_LEGS.contains(today.workout()) && !hard(today)) {
            return "mixedPlan.why.afterLegs";
        }
        if (before != null && upperHeavy(before) && today.sport() == SportType.SWIMMING) {
            return "mixedPlan.why.afterUpper";
        }
        // «Arriva fresca» solo quando un riposo la separa da una seduta pesante: detta su ogni seduta dura, dopo un giorno
        // vuoto qualunque, era la stessa frase su tutto il piano (visto con l'utente di prova, 31/10).
        PlanWriter.Session twoBefore = d > 2 ? onDay[d - 2] : null;
        if ((hard(today) || WANTS_FRESH_LEGS.contains(today.workout())) && before == null && twoBefore != null
                && (hard(twoBefore) || legsHeavy(twoBefore))) {
            return "mixedPlan.why.fresh";
        }
        return null;
    }
}
