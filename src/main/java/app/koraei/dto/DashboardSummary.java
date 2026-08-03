package app.koraei.dto;

import java.util.List;

import app.koraei.model.SportType;

/**
 * The figures shown on the dashboard (RF-09).
 *
 * @param acuteLoad      training load of the last 7 days
 * @param chronicLoad    average weekly load over the last 28 days, i.e. the athlete's usual volume
 * @param acuteChronicRatio acute divided by chronic, or null when there is not enough history
 * @param weeklyVolumes  the last weeks of training, oldest first
 * @param recentActivities the five most recent sessions
 * @param plannedWeek      what the athlete said their week would be, and how much of it is done
 */
public record DashboardSummary(
        double acuteLoad,
        double chronicLoad,
        Double acuteChronicRatio,
        List<WeeklyVolumePoint> weeklyVolumes,
        VolumeBasis volumeBasis,
        List<ActivitySummary> recentActivities,
        PlannedWeek plannedWeek) {

    /**
     * What a week's volume is being measured against, so the chart can say "82%" and mean it.
     *
     * <p>Kilometres alone do not tell an athlete whether a week was good. Eighty is a light week
     * for one person and a personal best for another, and neither of them can read that off a bar
     * labelled "80 km".
     *
     * <p>Two possible yardsticks and both are the athlete's own. Their declared weekly target, when
     * they have set one on the profile — that is what they are aiming at, so it is the right
     * denominator. Otherwise the median of their completed weeks, which is what they actually do.
     *
     * <p>What there is not, deliberately, is a "percentage of your potential". This application has
     * no measurement of anybody's potential; inventing one would be the same class of number as
     * the calorie figures it refuses to make up, dressed as sports science.
     *
     * @param weeklyKm the denominator
     * @param fromTarget true when it is the athlete's declared target, false when it is their usual
     */
    public record VolumeBasis(double weeklyKm, boolean fromTarget) {

        /** Whether there is anything to measure against at all. */
        public boolean exists() {
            return weeklyKm > 0;
        }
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
     * medical assessment, and the interface says so — a real readiness score would need sleep,
     * resting heart rate and HRV, none of which this MVP collects.
     *
     * @return 0-100, or {@code null} when there is not enough history to say anything honest
     */
    public Integer readiness() {
        // The same ratio the tile prints, so the ring and the percentage under it cannot disagree.
        // When the athlete has a plan that is progress against the plan, which is also the reading
        // that stops a return from injury being scored 10/100 for having trained twice.
        Double effective = effectiveRatio();
        if (effective == null) {
            return null;
        }
        double acuteChronicRatio = effective;
        // Anything at or below the top of the adapted range is full readiness: rested and
        // well-matched weeks are both states in which an athlete can train hard.
        if (acuteChronicRatio <= ADAPTED_MAX) {
            return 100;
        }
        // Past it the score falls steeply, so that the conventional warning line (1.5) lands
        // clearly inside "caution" rather than still reading as "ready".
        double score = 100 - (acuteChronicRatio - ADAPTED_MAX) * FALL_PER_UNIT_OVER;
        return (int) Math.round(Math.max(10, Math.min(100, score)));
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
            return planned > 0;
        }

        /** How much of this discipline's week is done, uncapped so overreaching still shows. */
        public double ratio() {
            return exists() ? done / planned : 0;
        }

        public int percent() {
            return (int) Math.round(ratio() * 100);
        }

        /** The i18n key suffix for the unit, so the template does not decide wording. */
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

        public String unitSuffix() {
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
     * <p>Taken from the disciplines they filled in on the goals page. It is a target, not an
     * observation, which is exactly why it is worth more than the observation.
     *
     * @param disciplines one row per declared discipline that carries a target, in the order shown
     */
    public record PlannedWeek(List<DisciplineProgress> disciplines) {

        /** No declared target anywhere means there is nothing to measure against. */
        public boolean exists() {
            return disciplines.stream().anyMatch(DisciplineProgress::exists);
        }

        /**
         * How much of the planned week is done, over the whole plan.
         *
         * <p>The mean of the per-discipline ratios rather than a sum, because the units do not add
         * up: three sessions and twelve kilometres have no common total. The mean is what "how much
         * of my week have I done" means when the week is made of two different kinds of thing, and
         * it is explainable in one sentence — which a weighted contrivance would not be.
         */
        public double ratio() {
            var counted = disciplines.stream().filter(DisciplineProgress::exists).toList();
            if (counted.isEmpty()) {
                return 0;
            }
            return counted.stream().mapToDouble(DisciplineProgress::ratio).sum() / counted.size();
        }

        /** The rows to draw, targets only: a discipline with no number has nothing to show. */
        public List<DisciplineProgress> counters() {
            return disciplines.stream().filter(DisciplineProgress::exists).toList();
        }

        /** How many workouts the whole week asks for, for the sentence under the tile. */
        public int plannedSessions() {
            return (int) Math.round(disciplines.stream()
                    .filter(row -> row.unit() == DisciplineProgress.Unit.SESSIONS)
                    .mapToDouble(DisciplineProgress::planned).sum());
        }

        /** Whether any declared discipline was left without a target, so the tile can say so. */
        public boolean hasUntargetedDiscipline() {
            return disciplines.stream().anyMatch(row -> !row.exists());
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
     */
    public String factsFingerprint() {
        String facts = weekPercent() + "/" + (isAgainstPlan() ? "plan" : "usual")
                + "/" + readiness()
                + "/" + (plannedWeek == null ? "-" : plannedWeek.counters().toString())
                + "/" + (recentActivities.isEmpty() ? "none" : recentActivities.get(0).id());
        return weekPercent() + (isAgainstPlan() ? "p" : "u") + "-" + digestOf(facts);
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

    /** Top of the range where load matches what the body has adapted to. */
    private static final double ADAPTED_MAX = 1.3;

    /**
     * How fast the score falls once past {@link #ADAPTED_MAX}. Chosen so that 1.5 — the ratio at
     * which {@link #isLoadSpiking()} raises a warning — scores 70, i.e. "caution" and not "ready".
     * The two signals must not contradict each other on screen.
     */
    private static final double FALL_PER_UNIT_OVER = 150;

    /**
     * A one-word reading of the state, for the label under the ring.
     *
     * <p>{@code rested} is its own state rather than a high {@code ready}: a week with no training
     * at all deserves to be named, because "Ready 100" over an empty week invites a hard session
     * from someone who may be coming back from illness or injury, and says nothing about the
     * fitness a long gap costs.
     *
     * @return an i18n key suffix: {@code rested}, {@code ready}, {@code caution}, {@code easeOff}
     *     or {@code unknown}
     */
    public String readinessLabel() {
        Integer score = readiness();
        if (score == null) {
            return "unknown";
        }
        // "Rested" is having done nothing, and what counts as nothing depends on the basis:
        // no sessions at all against a plan, no load at all against a history.
        boolean nothingYet = isAgainstPlan()
                ? plannedWeek.counters().stream().allMatch(row -> row.done() <= 0)
                : acuteLoad <= 0;
        if (nothingYet) {
            return "rested";
        }
        if (score >= 75) {
            return "ready";
        }
        return score >= 45 ? "caution" : "easeOff";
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
     * One bar of the weekly volume chart.
     *
     * @param percentOfMax height relative to the tallest week on screen, 0-100. Computed here
     *     rather than in the template: a view should place values, not derive them
     */
    public record WeeklyVolumePoint(
            String weekLabel, double distanceKm, int durationSeconds, int sessions,
            double percentOfMax, Integer percentOfBasis) {

        /**
         * The effort figure the bar is labelled with, or null when there is nothing to compare to.
         *
         * <p>The bar's height still comes from {@link #percentOfMax} — scaled against the busiest
         * week on screen, so the shape of a training block reads the same whatever the numbers are,
         * and a week over target is visibly over rather than clipped at the top.
         */
        public boolean hasEffort() {
            return percentOfBasis != null;
        }

        /**
         * The CSS class that gives this bar its height, e.g. {@code bar-85}.
         *
         * <p>The obvious implementation is {@code style="height:85%"} in the template, and that is
         * what this replaced — it silently did nothing. Our Content-Security-Policy is
         * {@code style-src 'self'} with no {@code 'unsafe-inline'}, and that blocks {@code style}
         * attributes just as firmly as it blocks {@code <style>} blocks, so every bar collapsed to
         * its border. The choice was to punch a hole in the policy for one chart or to stop
         * generating styles at runtime; the policy is worth more than exact bar heights.
         *
         * <p>Rounding to 5% steps keeps this to 21 classes in the stylesheet. At the size these
         * bars are drawn, 5% is under two pixels — nothing an athlete could read off the chart.
         */
        public String heightClass() {
            int clamped = (int) Math.max(0, Math.min(100, Math.round(percentOfMax)));
            return "bar-" + (Math.round(clamped / 5.0) * 5);
        }
    }
}
