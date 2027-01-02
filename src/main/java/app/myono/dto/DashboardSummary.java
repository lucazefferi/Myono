package app.myono.dto;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import app.myono.model.SportType;

/**
 * The figures shown on the dashboard (RF-09).
 *
 * @param acuteLoad      training load of the last 7 days
 * @param acuteChronicRatio acute divided by chronic, or null when there is not enough history
 * @param weeklyVolumes  the last weeks of training, oldest first
 * @param recentActivities the five most recent sessions
 * @param plannedWeek      what the athlete said their week would be, and how much of it is done
 * @param condition        what sleep, the check-up, the steps, pains, injuries and the energy take off the ring (29/10, 07/11, 30/12)
 * @param costs            what each workout of the last days cost the ring, from {@code WorkoutCosts} (07/11); null to
 *     estimate them from {@code recentActivities}, as the tests that build a summary by hand do
 * @param pace             how fast this athlete recovers, from age and lifestyle (07/11)
 */
public record DashboardSummary(
        double acuteLoad,
        Double acuteChronicRatio,
        List<WeeklyVolumePoint> weeklyVolumes,
        List<ActivitySummary> recentActivities,
        /**
         * The last seven days, one row each, oldest first.
         *
         * <p>It answers "what have I actually done", the question an athlete asks on a Thursday.
         * Asked for by Davide: the same chart with days instead of weeks, and the workouts of each
         * day written out beside it - a day with nothing on it says so.
         */
        List<DayPoint> lastSevenDays,
        PlannedWeek plannedWeek,
        ConditionToday condition,
        List<WorkoutCost> costs,
        RecoveryPace pace) {

    public DashboardSummary {
        // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
        lastSevenDays = lastSevenDays == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(lastSevenDays));
        recentActivities = recentActivities == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(recentActivities));
        weeklyVolumes = weeklyVolumes == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(weeklyVolumes));
        costs = costs == null ? null : List.copyOf(costs);
        pace = pace == null ? RecoveryPace.usual() : pace;
    }

    /** Senza i costi letti né il profilo: le prove che costruiscono il riepilogo a mano, con il ritmo di riferimento. */
    public DashboardSummary(double acuteLoad, Double acuteChronicRatio, List<WeeklyVolumePoint> weeklyVolumes,
            List<ActivitySummary> recentActivities, List<DayPoint> lastSevenDays, PlannedWeek plannedWeek,
            ConditionToday condition) {
        this(acuteLoad, acuteChronicRatio, weeklyVolumes, recentActivities, lastSevenDays, plannedWeek, condition, null,
                null);
    }

    /**
     * La condizione fisica, da 10 a 100: quanto l'atleta è pronto ad allenarsi adesso.
     *
     * <p><b>Dal 07/11 sono gli allenamenti e il recupero</b> ({@link #deficitAt}): 100 a riposo, ogni allenamento degli
     * ultimi giorni toglie quello che è costato ({@link WorkoutCost}), e il riposo lo rende ora per ora al ritmo di questo
     * atleta ({@link RecoveryPace}). Fino ad allora era il rapporto fra questa settimana e quelle solite, o il piano, con la
     * fatica degli ultimi tre giorni sopra: una seduta in più del previsto portava l'anello a 10.
     *
     * <p><b>E dal 29/10 non è il carico da solo</b> (Luca: <i>«Condizione deve sempre considerare anche sonno,
     * check-up, trend passi e macro assunti»</i>; dal 07/11 con i dolori e gli infortuni, dal 30/12 con «Energia istantanea»): {@link #condition}
     * toglie fino a {@link ConditionToday#MOST} punti, e mai sotto 10. Senza niente da cui partire resta {@code null}. La
     * frequenza a riposo e l'HRV non ci sono ancora (fase E del piano).
     *
     * <p>Una stima spiegabile, non una misura medica, e l'interfaccia lo dice.
     *
     * @return 10-100, or {@code null} when there is nothing to start from
     */
    public Integer readiness() {
        return readinessAt(Instant.now());
    }

    /** {@link #readiness()} a un'ora data: le prove guardano lo stesso atleta un'ora dopo l'altra. */
    Integer readinessAt(Instant now) {
        // Senza niente da cui partire - nessun allenamento, nessuna settimana, nessun piano - l'anello non ha un numero:
        // il primo giorno di un account nuovo non è «100, pronto».
        if (acuteChronicRatio == null && (plannedWeek == null || !plannedWeek.exists()) && recentActivities.isEmpty()
                && (costs == null || costs.isEmpty())) {
            return null;
        }
        double load = 100 - deficitAt(now);
        // Poi quello che il carico non vede, col suo tetto, e lo stesso pavimento.
        return (int) Math.round(Math.max(FLOOR, load - condition.points()));
    }

    /**
     * <b>La condizione nuova</b> (07/11, Luca: <i>«Sonno buono. Nessun allenamento eseguito nelle scorse 48 o 72 ore,
     * condizione 100%. [...] stima la pesantezza dell'esercizio e si sottrae alla condizione di 100%. Quando l'utente poi
     * sta fermo, gradualmente, ogni tot tempo, la condizione risale piano piano, fino a tornare al 100%. Se nell'arco di
     * 48-72 ore arrivano altri allenamenti, la ritira giù. La condizione massima si raggiunge partendo da un minimo di 10%
     * in 48 ore»</i>; e prima <i>«La condizione non deve essere legata al piano!»</i>).
     *
     * <p>Quello che manca ai 100, adesso: ogni allenamento, in ordine, toglie il suo costo ({@link WorkoutCost}), e fra uno
     * e l'altro, e fino a adesso, ne tornano {@link RecoveryPace#pointsPerHour()} all'ora, il ritmo di questo atleta. Mai
     * oltre 90: il pavimento è 10. Il piano, la settimana tipo e il rapporto fra le settimane non entrano: chi si allena
     * senza piano, o fa una seduta in più, ha la condizione dei suoi allenamenti e del suo recupero.
     *
     * <p>Fino al 07/11 l'anello era il tetto della settimana contro il piano o le settimane solite, meno la fatica degli
     * ultimi tre giorni (un peso che calava in linea retta per ogni seduta), meno il corpo: Davide è rimasto a 10 per due
     * giorni con «2 / 1 Palestra», perché la seduta in più valeva il 200% del piano.
     */
    private double deficitAt(Instant now) {
        return deficitOf(costsInOrder(now), pace, now);
    }

    /** The same for a moment gone by, without the workouts that came after it: the mornings of {@code FatigueEstimate}. */
    public static double deficitAt(List<WorkoutCost> costs, RecoveryPace pace, Instant moment) {
        return deficitOf(counted(costs.stream().filter(cost -> cost.end() != null && !cost.end().isAfter(moment)).toList(), moment),
                pace, moment);
    }

    private static double deficitOf(List<WorkoutCost> inOrder, RecoveryPace pace, Instant now) {
        double perHour = pace.pointsPerHour();
        double deficit = 0;
        Instant clock = null;
        for (WorkoutCost cost : inOrder) {
            Instant end = cost.end().isAfter(now) ? now : cost.end();
            if (clock != null) {
                deficit = Math.max(0, deficit - perHour * hoursBetween(clock, end));
            }
            deficit = Math.min(100 - FLOOR, deficit + cost.points());
            clock = end;
        }
        if (clock != null) {
            deficit = Math.max(0, deficit - perHour * hoursBetween(clock, now));
        }
        return deficit;
    }

    /**
     * The workouts the ring counts now, newest first, for the condition sheet (21/12, Luca: «Se io tocco il numero della
     * condizione deve aprirmi su un box che mi spiega cosa ha considerato [...] senza i numeri», then the confirmed mock).
     * One that is fully recovered is not there (30/12, Davide: «Allenamenti recuperati spariscono»): it takes nothing off.
     */
    public List<CountedWorkout> countedWorkouts() {
        return countedWorkoutsAt(Instant.now());
    }

    /** {@link #countedWorkouts()} at a given moment, for the tests. */
    List<CountedWorkout> countedWorkoutsAt(Instant now) {
        double perHour = pace.pointsPerHour();
        List<WorkoutCost> all = costsInOrder(now);
        List<WorkoutCost> weighing = all.stream().filter(cost -> CountedWorkout.weighs(leftOf(cost, perHour, now))).toList();
        // Close workouts are recovered one after the other: the ring can still be paying for them when each, alone, is back.
        if (weighing.isEmpty() && !all.isEmpty() && CountedWorkout.weighs(deficitAt(now))) {
            weighing = List.of(all.getLast());
        }
        return weighing.stream().map(cost -> {
            String title = cost.title();
            String sport = cost.sport();
            if (sport == null) {
                ActivitySummary seen = recentActivities == null ? null : recentActivities.stream().filter(one -> one.id().equals(cost.activityId()))
                        .findFirst().orElse(null);
                title = seen == null ? null : seen.title();
                sport = seen == null ? null : seen.sportType();
            }
            double left = leftOf(cost, perHour, now);
            return new CountedWorkout(title, sport, cost.end(), CountedWorkout.weightOf(cost.points()),
                    CountedWorkout.leftOf(cost.points(), left), CountedWorkout.recoveredOf(cost.points(), left));
        }).toList().reversed();
    }

    private static double leftOf(WorkoutCost cost, double perHour, Instant now) {
        return cost.points() - perHour * hoursBetween(cost.end(), now);
    }

    /**
     * One workout in the condition sheet, with no points: how much it weighed and how much of it is still there.
     *
     * @param title     what the athlete called it, or null
     * @param sport     its sport type, or null
     * @param end       when it ended
     * @param weight    how much it weighed when it ended
     * @param left      how much of it the athlete has recovered by now
     * @param recovered the share recovered, 0 to 95 in steps of 5: how much of its instrument is lit, never written as a number
     */
    public record CountedWorkout(String title, String sport, Instant end, Weight weight, Left left, int recovered) {

        /**
         * How much a workout weighed, on five dots as shares of a hard hour ({@link WorkoutCost#HARD_HOUR}, 55 points): five
         * from 0.9, four from 0.7, three from half, two from a quarter (26/12: «3 sono pochi, farei una scala a 5 pallini»;
         * until then three dots, from 40 and 20 points). A test weighs at least a hard hour, so five.
         */
        static final double MAXIMAL_FROM = 0.9 * WorkoutCost.HARD_HOUR;
        static final double HEAVY_FROM = 0.7 * WorkoutCost.HARD_HOUR;
        static final double MEDIUM_FROM = 0.5 * WorkoutCost.HARD_HOUR;
        static final double LIGHT_FROM = 0.25 * WorkoutCost.HARD_HOUR;

        public enum Weight { MAXIMAL, HEAVY, MEDIUM, LIGHT, VERY_LIGHT }

        public enum Left { STILL, MOSTLY_BACK }

        /** Whether anything of it is left: under a point the ring no longer moves for it. */
        static boolean weighs(double left) {
            return left >= 1;
        }

        static Weight weightOf(double points) {
            return points >= MAXIMAL_FROM ? Weight.MAXIMAL : points >= HEAVY_FROM ? Weight.HEAVY
                    : points >= MEDIUM_FROM ? Weight.MEDIUM : points >= LIGHT_FROM ? Weight.LIGHT : Weight.VERY_LIGHT;
        }

        static Left leftOf(double points, double left) {
            return left < points / 2 ? Left.MOSTLY_BACK : Left.STILL;
        }

        static int recoveredOf(double points, double left) {
            double share = 1 - Math.min(points, left) / points;
            return (int) Math.min(95, Math.round(share * 20) * 5);
        }

        /** How many of the {@link #DOTS} dots are lit, five for the most and one for the least. */
        public int dots() {
            return DOTS - weight.ordinal();
        }

        /** The dots of the scale. */
        public static final int DOTS = 5;

        /** The ticks of its instrument, lit as far as it is recovered: see {@link RingTicks}. */
        public String lit() {
            return RingTicks.lit(recovered / 100.0);
        }

        /** The sport's silhouette, as the rest of the home draws it. */
        public String iconName() {
            return app.myono.model.SportType.iconFor(sportKey());
        }

        /** The key suffix of the sport, as the rest of the home writes it. */
        public String sportKey() {
            return sport == null ? null : sport.strip().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** I costi da contare, dal più vecchio: quelli letti, o stimati dagli ultimi allenamenti del riepilogo. */
    private List<WorkoutCost> costsInOrder(Instant now) {
        List<WorkoutCost> all = costs != null ? costs
                : recentActivities.stream().filter(one -> one.startTime() != null).map(WorkoutCost::ofSummary).toList();
        return counted(all, now);
    }

    private static List<WorkoutCost> counted(List<WorkoutCost> all, Instant now) {
        return all.stream().filter(cost -> cost.end() != null && !cost.end().isBefore(now.minus(COUNTED)))
                .sorted(java.util.Comparator.comparing(WorkoutCost::end)).toList();
    }

    private static double hoursBetween(Instant from, Instant to) {
        return Math.max(0, Duration.between(from, to).toMinutes() / 60.0);
    }

    /** Il pavimento dell'anello: anche la settimana peggiore lascia qualcosa. */
    private static final int FLOOR = 10;

    /**
     * Fin dove indietro un allenamento si conta: quattro giorni, il tempo in cui chi recupera più piano torna da 10 a 100.
     * Oltre, quello che resta è zero per tutti.
     */
    public static final Duration COUNTED = Duration.ofHours(96);

    /**
     * The two halves of {@link #readiness()}, rounded, for whoever has to say why: what the workouts of the last days
     * still take off, and what the body takes. Null with no readiness.
     *
     * <p>Reported on 02/10: the ring read 54 and the sentence under it blamed the week, which was false. The sentence and
     * the coach writing the card above both read these now.
     */
    public ReadinessParts readinessParts() {
        if (readiness() == null) {
            return null;
        }
        return new ReadinessParts((int) Math.round(deficitAt(Instant.now())), condition.points());
    }

    /**
     * @param fatigue what the workouts of the last days still take off it
     * @param body    what sleep, the check-up, the steps, pains, injuries and the energy take off it ({@link ConditionToday})
     */
    public record ReadinessParts(int fatigue, int body) {

        /** Whether the body - sleep, check-up, steps, pains, injuries, energy - takes more than training. */
        public boolean bodyDecides() {
            return body > fatigue;
        }
    }

    /**
     * The sentence under the ring, as a key suffix: the label, said for the cause that decides it.
     *
     * <p>Every label under «ready» has two causes since 07/11 - the workouts of the last days, or the body (sleep, the
     * check-up, steps, a pain, an injury) - and a sentence each (see {@link #readinessParts()} for the day it read the
     * wrong one). The larger decides. «Ready» and «unknown» have one cause. The week and the plan are not causes any more:
     * the sentences that said «you are past the sessions you set yourself» left with them.
     */
    public String readinessNote() {
        String label = readinessLabel();
        if (feverish()) {
            return "fever";
        }
        if (List.of("good", "caution", "easeOff", "rest").contains(label)) {
            ReadinessParts parts = readinessParts();
            return (parts != null && parts.bodyDecides() ? "body." : "fatigue.") + label;
        }
        return label;
    }

    /**
     * One declared discipline, what was planned for it this week and what has been done.
     *
     * <p>Per discipline and in its own unit, because an athlete who trains two sports has two
     * different questions. "Three gym sessions" is answered in sessions and "fifteen kilometres of
     * running" is answered in kilometres, and a single figure covering both had to drop one of them
     * — which it did, silently: the tile counted the gym target and ignored the running distance, so
     * a week of running showed as nothing done.
     *
     * @param sport     the discipline
     * @param unit      what its target is counted in
     * @param done      how much has been done since Monday, in that unit
     * @param planned   how much was planned, in that unit
     */
    public record DisciplineProgress(SportType sport, Unit unit, double done, double planned) {

        /** What a target is measured in. There is no honest single unit for both. */
        public enum Unit {
            /** A count of workouts: "1 / 3". */
            SESSIONS,
            /** A distance: "7,5 / 12 km". */
            KILOMETRES
        }

        public boolean exists() {
            return planned > 0 || isExtra();
        }

        /**
         * Fatto senza essere in programma: uno sport allenato che il calendario della settimana non ha
         * (Luca, 05/10: «Il fatto conta sempre»; 08/10: «se faccio più del previsto supero il 100%»). Si
         * disegna «1 Camminata in più», e nella percentuale si aggiunge alle fatte senza toccare le
         * programmate ({@link PlannedWeek#ratio}).
         */
        public boolean isExtra() {
            return planned <= 0 && done > 0;
        }

        /** How much of this discipline's week is done, uncapped so overreaching still shows. */
        public double ratio() {
            return planned > 0 ? done / planned : 0;
        }

        public int percent() {
            return (int) Math.round(ratio() * 100);
        }
    }

    /**
     * The athlete's own answer to "what does a normal week look like for me", discipline by
     * discipline.
     *
     * <p>Dal 01/10 e' il calendario della settimana quando ce n'e' uno - le sedute programmate da
     * qualunque sezione, fatte su programmate (DashboardService.calendarWeek) - e gli obiettivi della
     * pagina Discipline solo a calendario vuoto. Tutti e due sono un programma, non un'osservazione,
     * ed e' per questo che valgono piu' dell'osservazione.
     *
     * @param disciplines one row per sport with something to count, in the order shown
     */
    public record PlannedWeek(List<DisciplineProgress> disciplines, boolean pooled) {

        /** Le collezioni copiate: vedi il commento dentro. */
        public PlannedWeek {
            // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
            disciplines = disciplines == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(disciplines));
        }

        /** The week of the athlete's targets: the mean of the per-discipline ratios. */
        public PlannedWeek(List<DisciplineProgress> disciplines) {
            this(disciplines, false);
        }

        /** No declared target anywhere means there is nothing to measure against. */
        public boolean exists() {
            return disciplines.stream().anyMatch(DisciplineProgress::exists);
        }

        /**
         * How much of the planned week is done, over the whole plan.
         *
         * <p>For the targets, the mean of the per-discipline ratios rather than a sum, because the units do
         * not add up: three sessions and twelve kilometres have no common total. The mean is what "how much
         * of my week have I done" means when the week is made of two different kinds of thing, and it is
         * explainable in one sentence - which a weighted contrivance would not be.
         *
         * <p><b>Il programma ha la precedenza su tutto</b> (Luca, 08/10, con «1 / 2 Corsa» e due camminate in più al 125%: <i>«solo le
         * attività programmate rientrano nella percentuale: se faccio otto camminate non posso essere al 125% se manca una corsa»</i>).
         * Ogni sport in programma pesa al più il suo 100% nella media, e quello che si fa in più - uno sport che il calendario non ha,
         * o più sedute del previsto - <b>non copre un buco di un altro sport</b>. Il «di più» alza la settimana solo quando tutto il
         * programma è fatto: due corse su due, due palestre su due e una nuotata fanno 100% + 1/4 = 125%; con una corsa su due, le
         * stesse due palestre e due camminate la settimana è al 75%, tre sedute programmate fatte su quattro. Prima di questo
         * giro il «di più» si sommava alla media comunque, e il 75% diventava 125%.
         *
         * <p>Per il calendario ({@code pooled}) il «di più» è sulle sedute programmate: quelle fatte fuori calendario e quelle oltre
         * il numero previsto in uno sport, divise per tutte le programmate. Per gli obiettivi, che non sommano (sedute e chilometri), a
         * obiettivi raggiunti vale la media senza tetto. Una camminata fatta e poi tolta dal calendario (05/10: 0 corse su 2 e 0
         * palestre su 1) è un di più come un altro: la settimana resta allo 0%, e la camminata si legge sotto, «1 Camminata in più».
         */
        public double ratio() {
            double programme = programmeRatio();
            return programme < 1 - 1e-9 ? programme : totalRatio();
        }

        /**
         * Quanto del programma è fatto, e solo del programma (Luca, 08/10, la tessera sdoppiata: «una percentuale del
         * programma»). Quello che si fa in più non c'entra.
         *
         * <p><b>Per il calendario, sedute fatte su sedute programmate</b> (07/11, Luca: <i>«La percentuale del programma deve
         * fare (100/n sedute programmate)*n sedute effettuate. Molto più semplice»</i>): ogni seduta in programma vale uguale,
         * e di uno sport contano al più le sue programmate. Fino ad allora era la media degli sport, e una palestra su una
         * con un test di corsa da fare era il 50%, come una palestra su una con dieci corse da fare. Per gli obiettivi, che
         * non sommano (sedute e chilometri), resta la media degli sport, ognuno al più il suo 100%.
         */
        public double programmeRatio() {
            var counted = disciplines.stream().filter(row -> row.planned() > 0).toList();
            if (counted.isEmpty()) {
                return 0;
            }
            if (pooled) {
                double planned = counted.stream().mapToDouble(DisciplineProgress::planned).sum();
                double done = counted.stream().mapToDouble(row -> Math.min(row.done(), row.planned())).sum();
                return done / planned;
            }
            return counted.stream().mapToDouble(row -> Math.min(1.0, row.ratio())).sum() / counted.size();
        }

        /**
         * Il carico totale: il programma più tutto quello che si è fatto in più - uno sport fuori calendario, o più sedute del
         * previsto - sulle sedute programmate (Luca, 08/10: «carico totale»). Mai sotto il programma. Per gli obiettivi, che
         * non sommano (sedute e chilometri), la media senza tetto.
         */
        public double totalRatio() {
            var counted = disciplines.stream().filter(row -> row.planned() > 0).toList();
            if (counted.isEmpty()) {
                return 0;
            }
            if (!pooled) {
                return counted.stream().mapToDouble(DisciplineProgress::ratio).sum() / counted.size();
            }
            double planned = counted.stream().mapToDouble(DisciplineProgress::planned).sum();
            double outOfTheCalendar = disciplines.stream().filter(DisciplineProgress::isExtra)
                    .mapToDouble(DisciplineProgress::done).sum();
            double overThePlan = counted.stream().mapToDouble(row -> Math.max(0, row.done() - row.planned())).sum();
            return programmeRatio() + (outOfTheCalendar + overThePlan) / planned;
        }

        /** The rows to draw, targets only: a discipline with no number has nothing to show. */
        public List<DisciplineProgress> counters() {
            return disciplines.stream().filter(DisciplineProgress::exists).toList();
        }

        /** No plan on file, which sends every figure back to the historical basis. */
        public static PlannedWeek none() {
            return new PlannedWeek(List.of());
        }
    }

    /**
     * The ratio the whole page is built on: this week against what a normal week is.
     *
     * <p><b>What "normal" means is the athlete's plan when they have written one, and their recent
     * history only when they have not.</b> That order matters, and getting it the other way round
     * produced the figure that made this change necessary.
     *
     * <p>The acute:chronic ratio — the last seven days of load over the average of the last
     * twenty-eight — is a real and useful measure with one degenerate case: it divides by the
     * athlete's recent weeks, so after a layoff it divides by almost nothing. An athlete coming
     * back from injury did two easy runs and was told they were at <b>162% of their usual week</b>,
     * with a readiness of 10 and a red warning telling them to ease off. Both numbers were
     * arithmetically correct. Both were useless, and one of them was actively discouraging exactly
     * the return to training it should have been supporting.
     *
     * <p>They had already told the application what a normal week is: three gym sessions and three
     * runs. Two sessions out of six is 33%, which is the true and obvious answer, and it needed no
     * history at all to compute.
     *
     * @return the ratio, or null when there is neither a plan nor enough history
     */
    public Double effectiveRatio() {
        if (plannedWeek != null && plannedWeek.exists()) {
            return plannedWeek.ratio();
        }
        return acuteChronicRatio;
    }

    /**
     * A short signature of the figures this page is showing.
     *
     * <p>Advice is a sentence about numbers, written once and stored. Everything that used to
     * invalidate it was an <em>event</em> — a workout arrived, the day turned, the week turned — and
     * the case that kept being reported is none of those. On Monday at 00:19 the coach wrote "your
     * week is at 162% of your usual, an excessive load". At 02:06 the tile directly above it read
     * "0% of the 3 sessions you set yourself". No workout had arrived, the day had not turned: by
     * every rule there was, that advice was fresh. What had changed was the arithmetic underneath
     * the percentage.
     *
     * <p>So the rule is stated once instead of enumerated: <b>if the figures moved, the sentence
     * about them is out of date.</b> A deploy that changes how a number is computed, a corrected
     * weight, a new weekly target, an activity deleted — all of them move this string, and none of
     * them is an event anybody would have remembered to add to a list.
     *
     * <p>Cheap on purpose. It is read from a summary the page has already computed and cached, so
     * checking freshness costs no query at all — which is what makes it affordable to check on
     * every render rather than only when something obvious happened.
     *
     * <p>And it is hashed rather than spelled out, which is not tidiness. The readable version was
     * the figures joined with slashes, including the per-discipline rows and an activity id: about
     * 130 characters for an athlete with two disciplines, into a column declared varchar(64). Every
     * attempt to store advice failed with "value too long", the athlete got a 500 where the coach's
     * paragraph should have been, and the dashboard fell back to its generic sentence — for ever,
     * because nothing could ever be written. A digest cannot outgrow its column no matter how many
     * disciplines somebody declares.
     *
     * <p>The percentage and the basis stay in front of it. They are the two things worth being able
     * to read straight off a row when working out why a sentence was rewritten, and they cost eight
     * characters.
     *
     * <p>L'anello entra a fasce (17/11, Luca: «cambio condizione [...] significativo nel momento in cui passa da una fascia
     * all'altra»): dal riposo sale ogni ora, e il numero esatto - poi la decina, che cambiava ogni due ore - faceva riscrivere
     * il commento a caso più volte al giorno. Cambia solo quando la parola cambia (ottima, buona, media, bassa, critica:
     * {@link #bandOf}).
     */
    public String factsFingerprint() {
        return factsFingerprintAt(Instant.now());
    }

    /** {@link #factsFingerprint()} a un'ora data, come {@link #readinessAt}. */
    String factsFingerprintAt(Instant now) {
        Integer ring = readinessAt(now);
        String facts = weekPercent() + "/" + (isAgainstPlan() ? "plan" : "usual")
                // La parola dell'anello, non la fascia nuda (revisione del 01/12): con un dolore forte «pronto» diventa
                // «buona», e un consiglio scritto per chi è pronto non deve restare sotto.
                + "/" + (ring == null ? null : labelOf(ring, condition))
                // Il sonno o i passi che arrivano cambiano quello che il consiglio sa, anche con la fascia ferma (19/11, Davide:
                // «è arrivato il sonno, i passi [...] e ancora il messaggio è bloccato»): una volta per fonte al giorno.
                + "/" + (condition == null ? "" : condition.missingInOrder())
                + "/" + (plannedWeek == null ? "-" : plannedWeek.counters().toString())
                + "/" + trainingFacts();
        return weekPercent() + (isAgainstPlan() ? "p" : "u") + "-" + digestOf(facts);
    }

    /**
     * Il check-up letto dall'anello, per l'impronta del consiglio in testa: vuoto senza, e un segno che cambia a ogni
     * salvataggio con (Luca, 04/11: <i>«Dopo check-up deve sempre aggiornarsi immediatamente il consiglio in testa»</i>).
     * L'anello entra nell'impronta a decine, e un check-up che lo spostava da 61 a 63 non faceva riscrivere niente: alle
     * 11:31 il consiglio era quello delle 11:12. Non nell'impronta di tutti ({@link #factsFingerprint()}): un check-up non
     * cambia cosa si dice dell'ultima sessione, e lì costerebbe una riscrittura.
     */
    public String checkUpMark() {
        return condition == null || condition.checkUp() == null ? "" : "c" + condition.checkUp().getEpochSecond();
    }

    /**
     * Every recent workout, not just the newest one.
     *
     * <p>This was the id of the most recent session alone, and that is too narrow in three ways an
     * athlete notices immediately. Training twice in a day - a gym session and a walk - moved it
     * once, so the advice was rewritten about the walk and never learnt about the gym. Correcting
     * the date of an earlier session moved nothing at all, because the newest id was unchanged.
     * Deleting one moved nothing either.
     *
     * <p>So it covers the id, the moment and the length of each recent session. Anything added,
     * removed, moved or edited changes the string, which is the standing rule: <b>when a workout is
     * recorded or changed in any way, every piece of advice has to take it into account.</b>
     *
     * <p>Still cheap. These rows are already on the summary the page has computed - this walks a
     * list of five, it opens no query, and the result is hashed with everything else into the
     * twenty-four characters the column holds.
     *
     * <p>Public since 30/11: the last session's comment is rewritten for these alone, not when the week, the ring
     * or the sleep move ({@code DashboardCommentService}).
     */
    public String trainingFacts() {
        if (recentActivities.isEmpty()) {
            return "none";
        }
        StringBuilder training = new StringBuilder();
        for (ActivitySummary workout : recentActivities) {
            training.append(workout.id())
                    .append('@').append(workout.startTime())
                    .append('x').append(workout.durationSeconds())
                    .append('|');
        }
        return digestOf(training.toString());
    }

    /** The first 24 hex characters of the SHA-256: short enough to store, wide enough to differ. */
    private static String digestOf(String facts) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(facts.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash).substring(0, 24);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }

    /**
     * The athlete's disciplines, once, for the legend.
     *
     * <p>Taken from the first week rather than assembled separately: the grid the query builds has
     * every discipline in every week, so any week carries the full set in the same order and with
     * the same colours. Deriving it twice would be two places for the order to differ, and the order
     * is what ties a colour to a name.
     *
     * <p>Empty when the week is not split by discipline, which is also what hides this half of the legend.
     */
    public List<DisciplineBar> disciplineLegend() {
        return weeklyVolumes.stream()
                .filter(WeeklyVolumePoint::isSplitByDiscipline)
                .findFirst()
                .map(WeeklyVolumePoint::disciplines)
                .orElse(List.of());
    }

    /**
     * The sports on the seven-day chart that are nobody's declared discipline but carry a colour of
     * their own — a walk, a hike — so the legend can name them too.
     *
     * <p>Half of the fix would have been the colour alone. A walk drawn in the accent read as a run
     * because the legend named only <i>Corsa</i> and <i>Pesi</i>; giving it a yellow of its own stops
     * it being mistaken for the run, and naming that yellow is what stops it being a colour with no
     * meaning. The tooltip on the figure is not an answer: nobody hovers on a phone.
     *
     * <p>Distinct and in the order the week happened, which for a walk on Monday and a hike on Sunday
     * is the order they are met going along the chart.
     */
    public List<LegendEntry> incidentalLegend() {
        if (lastSevenDays == null) {
            return List.of();
        }
        return lastSevenDays.stream()
                .flatMap(day -> day.entries().stream())
                .filter(entry -> SportColour.incidental(entry.sportSuffix()) != null
                        && entry.colourIndex() <= 0)
                .map(entry -> new LegendEntry(entry.sportSuffix(), entry.colourClass()))
                .distinct()
                .toList();
    }

    /** Whether either legend has anything in it, which is what decides the key is worth drawing. */
    public boolean hasLegend() {
        return !disciplineLegend().isEmpty() || !incidentalLegend().isEmpty();
    }

    /**
     * One line of the colour key: a colour and the sport it stands for.
     *
     * @param sportSuffix the lower-cased sport id, which is also the message-key suffix
     * @param colourClass the class the swatch wears, already decided by whoever drew the figure
     */
    public record LegendEntry(String sportSuffix, String colourClass) {

        /** Come {@link DisciplineBar#hasIcon()}, e per lo stesso motivo. */
        public boolean hasIcon() {
            return app.myono.model.SportType.hasSilhouette(sportSuffix);
        }
    }

    /** Whether the figures on this page are measured against the athlete's plan or their history. */
    public boolean isAgainstPlan() {
        return plannedWeek != null && plannedWeek.exists();
    }

    /**
     * This week as a percentage of a normal week.
     *
     * <p>The tiles used to print "249 punti carico" beside "279 punti carico" and a third reading
     * "0,88 rapporto", and the athlete's verdict was that it was not understandable — fair, because
     * a load point is an arbitrary quantity. 249 means nothing. Neither does 279. Only their
     * relationship does, and that is what this returns.
     *
     * <p>Percent rather than the 0.88 the ratio already was, because a decimal below one reads as a
     * fraction of something and invites the question "of what". A percentage carries its own
     * denominator in the way people are used to — and {@link #isAgainstPlan()} says which
     * denominator it was, so the label beside it can be honest about it.
     *
     * @return the percentage, or null when there is neither a plan nor enough history
     */
    public Integer weekPercent() {
        Double ratio = effectiveRatio();
        return ratio == null ? null : (int) Math.round(ratio * 100);
    }

    /**
     * A one-word reading of the state, for the label under the ring: the band of the score.
     *
     * <p><b>«Riposato» non c'è più</b> (Luca, 03/10: <i>«Riposato nelle fasce»</i>). Era uno stato a sé, per una settimana
     * senza allenamenti e tre giorni senza fatica, scritto sopra a un punteggio che diceva 100: due parole per la
     * stessa condizione, e la fascia è quella che si spiega con i numeri. Ora una settimana vuota è «Ottima» come ogni 100.
     *
     * <p><b>Con un dolore forte aperto la condizione non è mai «Ottima»</b> (01/12): il dolore toglie 10 punti, e da 93 restava 83,
     * con sotto «Hai recuperato: puoi allenarti come vuoi» e la seduta di qualità «è il giorno giusto» mentre il polpaccio
     * era a 8. La parola, la frase e il consiglio leggono tutti questa ({@link #readinessNote()}, {@code readiness-hero.html}).
     *
     * @return an i18n key suffix: {@code ready} (80 e oltre, «Ottima», mai con un dolore forte aperto), {@code good} (60-79,
     *     «Buona»), {@code caution} (40-59, «Media»), {@code easeOff} (20-39, «Bassa»), {@code rest} (sotto 20, «Critica») or
     *     {@code unknown} («n/d»); the words are one each since 23/12 (Luca: «CONDIZIONE: e le fasce»)
     */
    public String readinessLabel() {
        Integer score = readiness();
        return score == null ? "unknown" : labelOf(score, condition);
    }

    /** The advice beside {@link #readinessNote()}, as a key suffix: the band's, or the fever's, which is never a light session. */
    public String readinessTip() {
        return feverish() ? "fever" : readinessLabel();
    }

    private boolean feverish() {
        return readiness() != null && condition.fever();
    }

    /** La fascia del punteggio, e con un dolore forte aperto al più «Buona»: la regola sola dell'anello. */
    public static String labelOf(int score, ConditionToday condition) {
        String band = bandOf(score);
        boolean strongPain = condition != null && condition.reasons().contains(ConditionToday.Reason.PAIN_STRONG);
        return "ready".equals(band) && strongPain ? "good" : band;
    }

    /**
     * La parola per un punteggio, in cinque fasce (Luca, 03/10, con «Attenzione» sotto un 73: «0/20 riposo assoluto,
     * 20/40 consigliato il riposo, 40/60 attenzione, 60/80 buona condizione, 80/100 pronto a spingere»). Erano quattro,
     * con «Attenzione» da 45 a 74: un 73 di uno che sta bene si leggeva come un allarme. Il limite basso di ogni fascia
     * e' suo: 60 e' «Buona».
     */
    static String bandOf(int score) {
        if (score >= 80) {
            return "ready";
        }
        if (score >= 60) {
            return "good";
        }
        if (score >= 40) {
            return "caution";
        }
        return score >= 20 ? "easeOff" : "rest";
    }

    /**
     * How much of the ring to fill, as a stroke offset.
     *
     * <p>Computed here rather than in the template: a view should place values, not do geometry.
     *
     * @param circumference the ring's full circumference in SVG units
     */
    public double readinessDashOffset(double circumference) {
        Integer score = readiness();
        return circumference * (1 - (score == null ? 0 : score) / 100.0);
    }

    /** The same number on the dial of the Vetro home (22/12). */
    public ConditionDial dial() {
        return new ConditionDial(readiness());
    }

    /**
     * Whether the ratio suggests the athlete is ramping up faster than their body is adapting.
     *
     * <p>Above 1.5 is the conventional warning line: training much harder this week than the
     * recent norm is when injuries tend to happen. It is a prompt to look, not a diagnosis.
     */
    public boolean isLoadSpiking() {
        Double effective = effectiveRatio();
        return effective != null && effective > 1.5;
    }

    public boolean hasData() {
        return !recentActivities.isEmpty();
    }

    /**
     * A height in 5% steps, as a class name.
     *
     * <p>A class rather than a style attribute, for the same reason every bar height in this
     * application is one: the Content-Security-Policy allows no inline styles, and a chart drawn with
     * style="height: 43%" is a chart that does not render at all.
     */
    private static String lineClass(double heightPercent) {
        int clamped = (int) Math.max(0, Math.min(100, Math.round(heightPercent)));
        return "line-" + Math.round(clamped / 5.0) * 5;
    }

    /**
     * One discipline inside one week, for the legend: which sport, and which colour it wears.
     *
     * <p>It was a bar of the weekly volume chart, with its height and its figures; the chart left the
     * home on 28/09, and on 03/10 what only the bars read left with it.
     *
     * @param sportId     the discipline, for the colour class and the message key
     * @param colourIndex 1-7, fixed per discipline so a colour never moves between weeks or
     *     between visits; 0 means "the athlete has one discipline, use the chosen accent"
     */
    public record DisciplineBar(String sportId, int colourIndex) {

        /** The message-key suffix and the CSS suffix, which are the same string by design. */
        public String messageSuffix() {
            return sportId.toLowerCase(java.util.Locale.ROOT);
        }

        /**
         * Se questa disciplina ha una sagoma in {@code icons.html}.
         *
         * <p><b>Esiste perche' la legenda ha smesso di scrivere i nomi.</b> Chiesto cosi':
         * <i>"sostituisci le scritte corsa palestra camminata con una legenda con le icone delle
         * discipline allenate coi rispettivi colori"</i>. Le icone ci sono per corsa, palestra,
         * camminata, trekking e nuoto - e non per la bicicletta, che e' una disciplina dichiarabile.
         *
         * <p>{@code icons.html} per un nome che non conosce non disegna niente, di proposito: uno
         * spazio vuoto e' un modo piu' silenzioso di sbagliare di un quadrato grigio ripetuto in
         * colonna. Il che va benissimo sotto una colonna, dove la barra sopra dice gia' tutto, e
         * sarebbe un buco in una legenda: una riga fatta di sola icona, senza icona, e' una riga
         * invisibile - e la legenda e' l'unico posto dove quel colore viene spiegato.
         *
         * <p>Quindi chi non ha una sagoma tiene la parola. Non e' un ripiego: una legenda mista si
         * legge lo stesso, mentre una legenda con un buco non si legge affatto.
         */
        public boolean hasIcon() {
            return app.myono.model.SportType.hasSilhouette(messageSuffix());
        }

        /**
         * The colour class. {@code vol-accent} for an athlete with one discipline — their chosen
         * palette colour, as asked — and a fixed fluo variant for each of several.
         *
         * <p>No {@link SportColour} check here, unlike the seven-day chart: these bars are built only
         * from the disciplines the athlete declared, so every one of them is somebody's own training
         * and none is incidental.
         */
        public String colourClass() {
            return colourIndex <= 0 ? "vol-accent" : "vol-c" + colourIndex;
        }
    }

    /**
     * One day of the last seven, with whatever was trained on it.
     *
     * <p>A row per day rather than a row per workout, and every day present whether anything happened
     * on it or not. That is what makes rest visible by construction: an empty row IS a rest day, and no
     * count of sessions can disagree with it. The same reasoning as the seven day-rows on the proposed
     * week, one screen over.
     *
     * @param day          the date, in the athlete's own calendar
     * @param percentOfMax height against the busiest day on screen, 0-100
     * @param entries      what was done, in the order it was done
     */
    public record DayPoint(LocalDate day, double percentOfMax, List<DayEntry> entries) {

        /** Le collezioni copiate: vedi il commento dentro. */
        public DayPoint {
            // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
            entries = entries == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entries));
        }

        /** Nothing trained. Said by the layout, and by the word "rest" beside it. */
        public boolean isRest() {
            return entries.isEmpty();
        }

        /** "gio", in the athlete's language. Java's locale data, not a translation of ours. */
        public String dayName(Locale locale) {
            return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, locale);
        }

        /** "11/08", under the weekday. */
        public String dayLabel() {
            return java.time.format.DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT).format(day);
        }

        /** Today, so the row the athlete is standing in can be marked. */
        public boolean isToday(LocalDate today) {
            return day.equals(today);
        }

        /**
         * The CSS class that gives this bar its height, in 5% steps.
         *
         * <p>A class because {@code style="height:85%"} is blocked by {@code style-src 'self'}, and the
         * policy is worth more than exact bar heights.
         *
         * <p>{@code line-N} and not {@code bar-N}: the bar-N classes set a width as well as a height,
         * and a day at 50% would come out half as wide as its neighbours as well as half as tall. The line-N classes are height alone, which is
         * why they exist.
         */
        public String heightClass() {
            return lineClass(percentOfMax);
        }

        /**
         * The column in the colours of what was done, one band per discipline, from the bottom up in the order it was done.
         *
         * <p>Luca, 06/10, with the screenshot of the home: <i>«Le colonne devono prendere il colore della disciplina»</i>. The
         * figures under each column and the legend were already in the discipline's colour, and the column was the accent
         * for everybody: a pink 5,0 km under a violet bar. Each band is that discipline's share of the day's effort - the
         * same minutes-times-MET the height is made of - so a run and a gym session read as two bands as tall as what they
         * cost. Two runs on one day are one band: the colour is what says which sport.
         *
         * <p>The share is a {@code line-N} class of the column, for the reason {@link #heightClass} is one. The last band
         * takes what the rounding leaves (the stylesheet), so the bands always fill the column. With no effort to share
         * - a workout with no duration - the bands are equal.
         */
        public List<DayBand> bands() {
            java.util.Map<String, Double> byColour = new java.util.LinkedHashMap<>();
            for (DayEntry entry : entries) {
                byColour.merge(entry.colourClass(), Math.max(0, entry.effort()), Double::sum);
            }
            double total = byColour.values().stream().mapToDouble(Double::doubleValue).sum();
            List<DayBand> bands = new java.util.ArrayList<>();
            for (var colour : byColour.entrySet()) {
                double share = total > 0 ? colour.getValue() * 100.0 / total : 100.0 / byColour.size();
                bands.add(new DayBand(colour.getKey(), lineClass(share)));
            }
            return List.copyOf(bands);
        }
    }

    /**
     * One discipline's band in a day's column.
     *
     * @param colourClass the class of the discipline's colour, the one its figure and its legend wear
     * @param heightClass its share of the column, as a {@code line-N} class
     */
    public record DayBand(String colourClass, String heightClass) {
    }

    /**
     * One workout on a day: what it was, and how much of it.
     *
     * @param sportSuffix the message-key suffix, so the view names the sport in the athlete's language
     * @param amount      "8,2 km" or "45 min", already formatted - a view places values, it does not
     *                    decide which unit a discipline is measured in
     * @param colourIndex the discipline's colour in this athlete's charts, or 0 for the accent
     * @param effort      its minutes weighted by how hard they were, what the column's height is made of: its share of
     *                    the day is its band in the column ({@link DayPoint#bands})
     */
    public record DayEntry(String sportSuffix, String amount, int colourIndex, double effort) {

        /**
         * The same colour this discipline has in the legend under the chart.
         *
         * <p>Sixty pixels a column is enough for "8,2 km" and not for "Corsa 8,2 km", so the colour is
         * what says which sport it was - and it can only do that if it is the colour the legend names.
         * Hence the shared class rather than a palette of this card's own.
         *
         * <p>And why {@link SportColour} exists. A colour index of zero means this sport is not one the
         * athlete declared — the palette is handed out over the declared list and starts at one — and
         * the accent it used to fall through to is the colour running wears. So a walk read as a short
         * run under a legend naming only <i>Corsa</i> and <i>Pesi</i>. An undeclared sport with a
         * colour of its own takes that instead; a declared one is untouched, so an athlete who trains
         * walking keeps its place in the palette and in the legend.
         */
        public String colourClass() {
            if (colourIndex <= 0) {
                String own = SportColour.incidental(sportSuffix);
                if (own != null) {
                    return own;
                }
            }
            return colourIndex <= 0 ? "vol-accent" : "vol-c" + colourIndex;
        }
    }

    /**
     * One week of training, for the coach (the prompt, the tool, the habits) and for the legend.
     *
     * @param disciplines the athlete's disciplines in that week, empty when there are fewer than two
     */
    public record WeeklyVolumePoint(
            String weekLabel, double distanceKm, int sessions, List<DisciplineBar> disciplines) {

        /** Le collezioni copiate: vedi il commento dentro. */
        public WeeklyVolumePoint {
            // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
            disciplines = disciplines == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(disciplines));
        }

        /** Whether this week carries the athlete's disciplines, which is what the legend is made of. */
        public boolean isSplitByDiscipline() {
            return disciplines != null && !disciplines.isEmpty();
        }
    }
}
