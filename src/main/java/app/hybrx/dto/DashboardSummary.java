package app.hybrx.dto;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import app.hybrx.model.SportType;

/**
 * The figures shown on the dashboard (RF-09).
 *
 * @param acuteLoad      training load of the last 7 days
 * @param acuteChronicRatio acute divided by chronic, or null when there is not enough history
 * @param weeklyVolumes  the last weeks of training, oldest first
 * @param recentActivities the five most recent sessions
 * @param plannedWeek      what the athlete said their week would be, and how much of it is done
 * @param condition        what sleep, the check-up, the steps and yesterday's meals take off the ring (29/10)
 * @param usualWeekKnown   whether there was training before the last seven days, so the acute:chronic ratio compares this
 *     week with the athlete's own weeks and not with itself (07/11, {@link #fatigueRatio()})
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
        boolean usualWeekKnown) {

    /** Senza sapere se c'è storia prima della settimana: le prove che danno un rapporto lo danno come vero. */
    public DashboardSummary(double acuteLoad, Double acuteChronicRatio, List<WeeklyVolumePoint> weeklyVolumes,
            List<ActivitySummary> recentActivities, List<DayPoint> lastSevenDays, PlannedWeek plannedWeek,
            ConditionToday condition) {
        this(acuteLoad, acuteChronicRatio, weeklyVolumes, recentActivities, lastSevenDays, plannedWeek, condition, true);
    }

    /**
     * A single 0-100 figure for "how ready does your training load suggest you are?".
     *
     * <p>Derived from the acute:chronic ratio — the last 7 days of load against the athlete's usual
     * week — which is the one recovery signal this MVP can compute from uploaded files alone.
     * Sports science treats roughly 0.8–1.3 as the range where training matches what the body has
     * adapted to, and above about 1.5 as where injuries start to cluster.
     *
     * <p>Below that range the score stays at 100, and that is a deliberate correction. The first
     * version treated "trained less than usual" as reduced readiness, so an athlete who had rested
     * all week — ratio 0.00 — was told 64/100, "caution". That is backwards: someone who has not
     * trained is the most ready to train, not the least. The curve now only falls in the direction
     * that actually costs readiness, which is accumulating fatigue faster than the body adapts.
     *
     * <p>Resting for a long time does have a cost, but it is lost fitness, not lost readiness.
     * That is a different message, and {@link #readinessLabel()} carries it rather than hiding it
     * inside this number.
     *
     * <p>Deliberately a rough, explainable curve rather than a precise-looking number. It is not a
     * medical assessment, and the interface says so.
     *
     * <p><b>E dal 29/10 non è più il carico da solo</b> (Luca: <i>«Condizione deve sempre considerare anche sonno,
     * check-up, trend passi e macro assunti»</i>). Il carico fa la base; {@link #condition} le toglie fino a
     * {@link ConditionToday#MOST} punti per una notte corta, la fatica e l'indolenzimento del check-up, i passi molto sopra
     * il solito e i pasti di ieri sotto l'obiettivo, e mai sotto 10. Senza storia di allenamento resta {@code null}: senza
     * la base non c'è niente da cui togliere. La frequenza a riposo e l'HRV non ci sono ancora (fase E del piano).
     *
     * @return 0-100, or {@code null} when there is not enough history to say anything honest
     */
    public Integer readiness() {
        return readinessAt(Instant.now());
    }

    /** {@link #readiness()} a un'ora data: le prove guardano lo stesso atleta un'ora dopo l'altra. */
    Integer readinessAt(Instant now) {
        // Il carico della settimana come lo regge il corpo, non come lo aveva previsto il piano (07/11): fatigueRatio.
        Double effective = fatigueRatio();
        if (effective == null) {
            return null;
        }
        double ceiling = ceilingOf(effective, hoursOfRest(now));

        // And then the last three days, which the week could not see.
        //
        // This is what was reported: the ring read 100/100 PRONTO the evening after a run and a leg
        // session on consecutive days. Nothing was broken — the figure was the acute:chronic ratio
        // alone, a seven-day average, and an average is precisely the instrument that cannot tell
        // "two hard days back to back" from "two hard days spread over a week". Both are the same
        // seven-day total. They are not remotely the same thing to train on top of.
        //
        // So the week sets the ceiling and recent fatigue pulls it down. An athlete who ran two days
        // ago and has rested since keeps a high number, which is correct and is what the old curve
        // got right. One who trained yesterday, and again the day before, does not.
        double load = Math.max(10, Math.min(100, ceiling - recentFatigue(now)));
        // Poi quello che il carico non vede, col suo tetto, e lo stesso pavimento.
        return (int) Math.round(Math.max(10, load - condition.points()));
    }

    /**
     * The week's ceiling. Anything at or below the top of the adapted range leaves it at 100: rested and
     * well-matched weeks are both states in which an athlete can train hard. Past it the ceiling falls
     * steeply, so the conventional warning line (1.5) lands clearly inside "caution" rather than still
     * reading as "ready".
     *
     * <p><b>E il riposo lo rialza, ora per ora</b> (Davide, 11/10: <i>«la condizione fisica è ferma a 10 da ieri,
     * dovrebbe salire gradualmente»</i>, e poi <i>«deve salire ogni ora»</i>). La settimana del calendario non perde le
     * sedute fatte finché non finisce: al 175% il tetto restava a 33 tutta la domenica di riposo, la fatica che calava
     * finiva sotto al 10, e lunedì l'anello saltava a 100 di colpo. Ora quello che la settimana ha sopra il 130% si
     * dimezza ogni {@link #REST_HALF_LIFE_HOURS} ore dalla fine dell'ultima seduta, senza scalini.
     */
    private static double ceilingOf(double ratio, double hoursOfRest) {
        if (ratio <= ADAPTED_MAX) {
            return 100;
        }
        double excess = (ratio - ADAPTED_MAX) * Math.pow(0.5, hoursOfRest / REST_HALF_LIFE_HOURS);
        return 100 - excess * FALL_PER_UNIT_OVER;
    }

    /**
     * Le ore dalla fine dell'ultima seduta: l'inizio più la durata. Zero senza sedute recenti, che lascia il tetto della
     * settimana com'è - senza una seduta da cui contare, il riposo non si sa.
     */
    private double hoursOfRest(Instant now) {
        Instant lastEnd = null;
        for (ActivitySummary workout : recentActivities()) {
            if (workout.startTime() == null) {
                continue;
            }
            Instant end = workout.durationSeconds() == null ? workout.startTime()
                    : workout.startTime().plusSeconds(workout.durationSeconds());
            if (lastEnd == null || end.isAfter(lastEnd)) {
                lastEnd = end;
            }
        }
        return lastEnd == null ? 0 : Math.max(0, Duration.between(lastEnd, now).toMinutes() / 60.0);
    }

    /** In quante ore di riposo si dimezza quello che la settimana ha sopra il 130% (Davide, 11/10: un giorno). */
    private static final double REST_HALF_LIFE_HOURS = 24;

    /**
     * The two halves of {@link #readiness()}, rounded, for whoever has to say why: the week's ceiling and
     * what the last three days take off it. Null with no readiness.
     *
     * <p>Reported on 02/10: the ring read 54 with the week at 61% - no penalty from the week at all, 46
     * points from a run on Thursday and a walk that afternoon - and the sentence under it said «Hai già
     * fatto più sedute di quelle che ti eri dato», which was false. The sentence was chosen from the label
     * alone, and the coach writing the card above was handed "54/100" with nothing to say where it came
     * from. Both read these now.
     */
    public ReadinessParts readinessParts() {
        Double effective = fatigueRatio();
        if (effective == null) {
            return null;
        }
        Instant now = Instant.now();
        return new ReadinessParts((int) Math.round(ceilingOf(effective, hoursOfRest(now))),
                (int) Math.round(recentFatigue(now)), condition.points());
    }

    /**
     * @param ceiling the week's ceiling, 100 unless the week is past the adapted range
     * @param fatigue what the last three days take off it
     * @param body    what sleep, the check-up, the steps and yesterday's meals take off it ({@link ConditionToday})
     */
    public record ReadinessParts(int ceiling, int fatigue, int body) {

        /** Whether the last three days, and not the week, are what keeps the ring down. */
        public boolean fatigueDecides() {
            return !bodyDecides() && fatigue >= 100 - ceiling;
        }

        /** Whether the body - sleep, check-up, steps, meals - takes more than the week and the last three days. */
        public boolean bodyDecides() {
            return body > fatigue && body > 100 - ceiling;
        }
    }

    /**
     * The sentence under the ring, as a key suffix: the label, said for the cause that decides it.
     *
     * <p>Every label under «ready» has three causes - a week past the adapted range, the last three days, or since
     * 29/10 the body (sleep, check-up, steps, yesterday's meals) - and they need three sentences: one about sessions or
     * the usual week, one about the days just behind (see {@link #readinessParts()} for the day it read the wrong one),
     * one about what the load cannot see. The largest of the three decides. «Ready» and «unknown» have one cause.
     */
    public String readinessNote() {
        String label = readinessLabel();
        if (List.of("good", "caution", "easeOff", "rest").contains(label)) {
            ReadinessParts parts = readinessParts();
            if (parts != null && parts.bodyDecides()) {
                return "body." + label;
            }
            if (parts != null && parts.fatigueDecides()) {
                return "fatigue." + label;
            }
        }
        // Il piano dà la frase solo quando dice il vero: dentro alle sedute previste (07/11). Oltre il piano l'anello non
        // scende più per il piano (fatigueRatio), quindi le frasi «sei oltre le sedute che ti eri dato» non ci sono più.
        return "ready".equals(label) && isAgainstPlan() && plannedWeek.ratio() <= ADAPTED_MAX ? "plan.ready" : label;
    }

    /**
     * How much the last three days cost, in readiness points.
     *
     * <p>Two ideas, both deliberately crude and both explainable to an athlete in one sentence.
     *
     * <p><b>Recency.</b> Yesterday's session is still in the legs; the one three days ago mostly is
     * not. The weights fall away rather than cutting off at a boundary, so nothing changes character
     * because a clock passed midnight.
     *
     * <p><b>Intensity.</b> The training load (TRIMP) when a heart rate was recorded, because that is
     * the honest measure. When there is none — every gym session tracked here has no heart rate —
     * duration stands in for it. An hour of weights and an hour of easy running are not identical,
     * and this does not pretend otherwise; it says both cost something and a longer session costs
     * more, which is enough for a number the interface openly calls rough.
     *
     * <p>Calibrated so one hard session yesterday takes roughly a third off, and two on consecutive
     * days take enough to put the ring into the range where the label says recover. That is the
     * behaviour that was asked for, and the two constants below are where to change it.
     */
    private double recentFatigue(Instant now) {
        double fatigue = 0;
        for (ActivitySummary workout : recentActivities()) {
            if (workout.startTime() == null) {
                continue;
            }
            double hoursAgo = Duration.between(workout.startTime(), now).toMinutes() / 60.0;
            if (hoursAgo < 0 || hoursAgo > FATIGUE_WINDOW_HOURS) {
                continue;
            }
            // 1.0 for something finished in the last day, tailing to 0 at the edge of the window.
            double recency = 1.0 - (hoursAgo / FATIGUE_WINDOW_HOURS);
            fatigue += recency * costOf(workout);
        }
        return fatigue;
    }

    /**
     * What one session costs before recency is applied.
     *
     * <p>A TRIMP of 100 is a demanding hour; dividing by that and capping at one session's worth
     * keeps a single monstrous outing from driving the whole ring to its floor on its own. Without a
     * heart rate, ninety minutes is treated as that same demanding session.
     */
    private static double costOf(ActivitySummary workout) {
        double share = workout.trainingLoad() != null
                ? workout.trainingLoad() / 100.0
                : (workout.durationSeconds() == null ? 0 : workout.durationSeconds() / 5400.0);
        return Math.min(1.0, share) * FATIGUE_PER_HARD_SESSION;
    }

    /** How far back a session still costs readiness. Three days, tailing off across them. */
    private static final double FATIGUE_WINDOW_HOURS = 72;

    /**
     * What a hard session done in the last day takes off the ring.
     *
     * <p>Fifty-five, arrived at by working the two cases backwards rather than by taste. One hard
     * session yesterday leaves about 57: trained, not wrecked, and the label reads caution. A run two
     * days ago and legs yesterday leaves about 34, which is inside the range where the label tells
     * them to ease off — the state the athlete described as the one they want to be warned about.
     *
     * <p>Forty-five was tried first and put that second case at 46, one point the wrong side of the
     * boundary, reading "caution" for an athlete who had trained hard on two consecutive days. A
     * threshold that a real scenario lands on by a single point is not calibrated, it is lucky.
     */
    private static final double FATIGUE_PER_HARD_SESSION = 55;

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

        /**
         * Whether this counter is whole numbers.
         *
         * <p>Sessions are: half a gym session is not a thing, and "1,0 / 3,0 palestra" reads as a
         * measurement rather than a count. Kilometres are not, and 7,5 km is 7,5 km.
         *
         * <p>The formatting itself stays in the template, where the athlete's locale is - a comma
         * in Italian, a point in English. Doing it here produced "7.5 / 12.0 km" on an Italian page,
         * which is two mistakes: the wrong separator, and a decimal on a target that has none.
         */
        public boolean isWholeUnit() {
            return unit == Unit.SESSIONS;
        }

        /** The i18n key suffix for the unit, so the template does not decide wording; «extra» for a sport done out of the plan. */
        public String unitSuffix() {
            if (isExtra()) {
                return "extra";
            }
            return unit == Unit.SESSIONS ? "sessions" : "km";
        }

        public String sportSuffix() {
            return sport.id().toLowerCase(java.util.Locale.ROOT);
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
     * Il rapporto da cui l'anello prende il tetto della settimana: quanto questa settimana pesa rispetto a quello che il
     * corpo regge, non rispetto a quello che il piano aveva previsto.
     *
     * <p><b>Andare oltre il piano non è essere stanchi</b> (07/11, Luca, sull'anello di Davide a 10 per due giorni, con
     * «2 / 1 Palestra» e otto ore e tre quarti di sonno: <i>«se anche io avevo in programma solamente due palestre ma ne
     * riesco a fare tre per i fatti miei, non vuol dire che la condizione deve stare a zero, perché nella condizione in cui
     * un utente non avesse fatto piani per la settimana ma usa l'app solo per allenarsi e registrare gli allenamenti, non
     * esiste che gli venga data la condizione al minimo sempre»</i>). Fino ad allora il tetto era il rapporto col piano
     * ({@link #effectiveRatio()}): una palestra in più su una prevista era il 200%, e il tetto andava sotto a 10. E senza
     * piano il primo mese era peggio: la media delle quattro settimane conteneva solo questa, e ogni settimana era il 400%.
     *
     * <p>Quindi: con il piano e con una storia prima di questa settimana, il minore dei due - si è carichi solo se lo dicono
     * sia il piano sia le settimane dell'atleta, e il ritorno da un infortunio (due corse su sei previste, il 162% di
     * settimane vuote) resta al 33%. Senza storia prima di questa settimana, quello che si fa in più non abbassa il tetto
     * ({@link #ADAPTED_MAX} al più). Le sedute degli ultimi tre giorni e il corpo tolgono punti come sempre: quella è la
     * stanchezza vera.
     *
     * @return the ratio, or null when there is neither a plan nor any history
     */
    public Double fatigueRatio() {
        Double usual = acuteChronicRatio == null ? null
                : usualWeekKnown ? acuteChronicRatio : Math.min(acuteChronicRatio, ADAPTED_MAX);
        if (plannedWeek != null && plannedWeek.exists()) {
            double plan = plannedWeek.ratio();
            return usual == null ? Math.min(plan, ADAPTED_MAX) : Math.min(plan, usual);
        }
        return usual;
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
     * <p>L'anello entra a decine (11/10): dal riposo sale ogni ora, e il numero esatto avrebbe fatto riscrivere il commento
     * a ogni visita, finché il tetto di riscritture del giorno non lo fermava su un numero vecchio.
     */
    public String factsFingerprint() {
        return factsFingerprintAt(Instant.now());
    }

    /** {@link #factsFingerprint()} a un'ora data, come {@link #readinessAt}. */
    String factsFingerprintAt(Instant now) {
        Integer ring = readinessAt(now);
        String facts = weekPercent() + "/" + (isAgainstPlan() ? "plan" : "usual")
                + "/" + (ring == null ? null : ring / 10)
                + "/" + (plannedWeek == null ? "-" : plannedWeek.counters().toString())
                + "/" + trainingFingerprint();
        return weekPercent() + (isAgainstPlan() ? "p" : "u") + "-" + digestOf(facts);
    }

    /**
     * Il check-up letto dall'anello, per l'impronta del consiglio in testa: vuoto senza, e un segno che cambia a ogni
     * salvataggio con (Luca, 04/11: <i>«Dopo check-up deve sempre aggiornarsi immediatamente il consiglio in testa»</i>).
     * L'anello entra nell'impronta a decine, e un check-up che lo spostava da 61 a 63 non faceva riscrivere niente: alle
     * 11:31 il consiglio era quello delle 11:12. Non nell'impronta di tutti ({@link #factsFingerprint()}): un check-up non
     * cambia cosa si dice dell'ultima sessione o delle schede, e lì costerebbe una riscrittura per riquadro.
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
     */
    private String trainingFingerprint() {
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
            return app.hybrx.model.SportType.hasSilhouette(sportSuffix);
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
     * La barra sotto la percentuale della settimana, come quelle delle macro (Luca, 28/09: «con
     * barra percentuale nel completamento settimanale (come macro)»). La stessa regola delle macro,
     * dalla stessa classe: piena a 100 e oltre, a passi di cinque, perche' la larghezza la da' una
     * classe {@code fill-N} e non uno stile scritto nella pagina, che la CSP blocca.
     *
     * @return la barra, o null quando non c'e' nessuna percentuale da disegnare
     */
    public NutritionDay.Bar weekBar() {
        Integer percent = weekPercent();
        return percent == null ? null : NutritionDay.Bar.of(percent, 100);
    }

    /**
     * Il programma della settimana in percentuale, la prima delle due cifre della tessera sdoppiata (Luca, 08/10): quanto
     * del calendario è fatto, al più 100. Null quando la settimana non si misura sul calendario: lì c'è la cifra sola.
     */
    public Integer weekProgrammePercent() {
        return isAgainstPlan() ? (int) Math.round(plannedWeek.programmeRatio() * 100) : null;
    }

    /** Top of the range where load matches what the body has adapted to. */
    private static final double ADAPTED_MAX = 1.3;

    /**
     * How fast the score falls once past {@link #ADAPTED_MAX}. Chosen so that 1.5 — the ratio at
     * which {@link #isLoadSpiking()} raises a warning — scores 70, i.e. "good" and not "ready".
     * The two signals must not contradict each other on screen.
     */
    private static final double FALL_PER_UNIT_OVER = 150;

    /**
     * A one-word reading of the state, for the label under the ring: the band of the score.
     *
     * <p><b>«Riposato» non c'è più</b> (Luca, 03/10: <i>«Riposato nelle fasce»</i>). Era uno stato a sé, per una settimana
     * senza allenamenti e tre giorni senza fatica, scritto sopra a un punteggio che diceva 100: due parole per la
     * stessa condizione, e la fascia è quella che si spiega con i numeri. Ora una settimana vuota è «pronto a spingere»
     * come ogni 100.
     *
     * @return an i18n key suffix: {@code ready} (80 e oltre, «Pronto a spingere»), {@code good} (60-79),
     *     {@code caution} (40-59), {@code easeOff} (20-39, «Consigliato il riposo»), {@code rest} (sotto 20, «Riposo
     *     assoluto») or {@code unknown}
     */
    public String readinessLabel() {
        Integer score = readiness();
        return score == null ? "unknown" : bandOf(score);
    }

    /**
     * La parola per un punteggio, in cinque fasce (Luca, 03/10, con «Attenzione» sotto un 73: «0/20 riposo assoluto,
     * 20/40 consigliato il riposo, 40/60 attenzione, 60/80 buona condizione, 80/100 pronto a spingere»). Erano quattro,
     * con «Attenzione» da 45 a 74: un 73 di uno che sta bene si leggeva come un allarme. Il limite basso di ogni fascia
     * e' suo: 60 e' «buona condizione».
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
            return app.hybrx.model.SportType.hasSilhouette(messageSuffix());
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

        /** Whether this week carries the athlete's disciplines, which is what the legend is made of. */
        public boolean isSplitByDiscipline() {
            return disciplines != null && !disciplines.isEmpty();
        }
    }
}
