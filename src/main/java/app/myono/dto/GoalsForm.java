package app.myono.dto;

import app.myono.model.AthleteGoal;
import app.myono.model.SportType;
import app.myono.repository.UserGoalRepository.SelectedGoal;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The goals page, as it arrives back from the browser.
 *
 * <p>One row per goal in the vocabulary rather than a list of the ticked ones, because a checkbox
 * that is unticked sends nothing at all: without a row for every goal there is no way to tell "the
 * athlete cleared this" from "the athlete never saw it". Same shape, and the same reason, as
 * {@link ProfileForm}'s disciplines.
 *
 * <p>The measurements sit here too. They belong to the same page and the same save, and splitting
 * them into a second form would mean two submits for one intention.
 */
public class GoalsForm {

    private List<Row> goals = new ArrayList<>();

    /** The weight they are aiming for. Validated by {@code WeightGuardrail}, not by an annotation. */
    private BigDecimal targetWeightKg;

    /**
     * The two tiles on top of «Obiettivi» (16/12, the mock of 15/12: «Allenarmi», «Gestire il peso»): null where the page
     * does not ask them (the sign-up), false when the athlete switched the part off - and then its answers go.
     */
    private Boolean training;
    private Boolean weight;

    /**
     * The sports they train and how much of each they mean to do in a week.
     *
     * <p>Here rather than on the profile, where it used to live. "Three gym sessions and three runs
     * a week" is an intention, not a measurement: it belongs with the goals it serves, next to the
     * marathon and the target weight, and not between the athlete's height and their resting heart
     * rate. It is also the denominator of the percentage on the dashboard, which made a target
     * edited on one page and read on another harder to reason about than it needed to be.
     *
     * <p>Every sport is present even when none is ticked, because a checkbox that is off still has
     * to render and indexed binding needs the same list out and back. Filtering happens on save. Last comes the
     * {@link SportType#OTHER} row (28/11, V261), always ticked: what decides whether it is kept is its name, so a page
     * that lists the ticked rows skips it ({@link DisciplineChoice#isOwnDiscipline}) or says the name.
     */
    private List<DisciplineChoice> disciplines = new ArrayList<>();

    /** The same, with the athlete's disciplines ticked and their weekly targets filled in. */
    public static GoalsForm of(List<SelectedGoal> selected, BigDecimal targetWeightKg,
            List<AthleteDiscipline> chosen) {
        GoalsForm form = of(selected, targetWeightKg);
        // La prima riga di uno sport vince: una richiesta scritta a mano può nominare la corsa a due indici
        // (il binder fa crescere la lista fino a quello che trova), e un rifiuto ridisegna la pagina da qui.
        // Con il doppione toMap lanciava, e il rifiuto dei km all'indice 150 era un 500 (26/09).
        Map<SportType, AthleteDiscipline> bySport = chosen.stream()
                .collect(Collectors.toMap(AthleteDiscipline::sport, Function.identity(), (first, later) -> first));
        // Quattro, non sette: vedi SportType.declarable(). Le tre "gare" - CrossFit, Hyrox, OCR -
        // stanno nella stessa lista sulla pagina ma sono obiettivi, non discipline, perche' nessun
        // orologio registra un Hyrox.
        for (SportType sport : SportType.declarable()) {
            DisciplineChoice row = new DisciplineChoice(sport);
            AthleteDiscipline stored = bySport.get(sport);
            if (stored != null) {
                row.setSelected(true);
                row.setWeeklyKm(stored.weeklyKm());
                row.setWeeklySessions(stored.weeklySessions());
                // Anche il livello torna nel modulo, o riaprire la schermata e salvare lo
                // cancellerebbe: e' la stessa perdita silenziosa che gli abbinamenti hanno gia'
                // avuto una volta - nessuna schermata direbbe che e' successo.
                row.setYearsTraining(stored.level().yearsTraining());
                row.setPaceOneKm(stored.level().oneKmAsWritten());
                row.setPaceFiveKm(stored.level().fiveKmAsWritten());
                row.setBestSquatKg(text(stored.level().bestSquatKg()));
                row.setBestBenchKg(text(stored.level().bestBenchKg()));
                row.setPaceHundredM(AthleteDiscipline.Level.asWritten(stored.level().paceHundredM()));
                row.setHyroxFull(AthleteDiscipline.Level.timeAsWritten(stored.level().hyroxFull()));
                row.setHyroxHalf(AthleteDiscipline.Level.timeAsWritten(stored.level().hyroxHalf()));
                row.setSkillLevel(stored.level().skill() == null ? null : stored.level().skill().name());
                // La fascia detta, o quella degli anni scritti all'ingresso (V293): la tendina parte da lì.
                row.setExperience(stored.level().band() == null ? null : stored.level().band().name());
            }
            form.disciplines.add(row);
        }
        // In fondo, la disciplina che l'app non ha (28/11, V261): sempre presente, come le altre, cosi' le pagine che non la
        // chiedono la portano nascosta e un salvataggio non la cancella. La spunta e' il nome: senza, la riga non si tiene.
        DisciplineChoice own = new DisciplineChoice(SportType.OTHER);
        AthleteDiscipline stored = bySport.get(SportType.OTHER);
        own.setSelected(true);
        if (stored != null) {
            own.setSportName(stored.ownName());
            own.setYearsTraining(stored.level().yearsTraining());
            own.setExperience(stored.level().band() == null ? null : stored.level().band().name());
        }
        form.disciplines.add(own);
        form.training = chosen.stream().anyMatch(row -> row.sport() != SportType.OTHER || row.ownName() != null);
        form.weight = targetWeightKg != null || selected.stream()
                .anyMatch(row -> row.goal() != null && "weight".equals(row.goal().category().messageSuffix()));
        return form;
    }

    /**
     * A part switched off takes its answers with it (16/12): «Allenarmi» off unticks every discipline, «Gestire il peso» off
     * the weight goals and the target. A part the page did not ask (null) is left as it came.
     */
    public void dropTheSwitchedOff() {
        if (Boolean.FALSE.equals(training) && disciplines != null) {
            disciplines.stream().filter(java.util.Objects::nonNull).forEach(row -> row.setSelected(false));
        }
        if (Boolean.FALSE.equals(weight)) {
            targetWeightKg = null;
            goals.stream().filter(java.util.Objects::nonNull).filter(row -> "weight".equals(row.getCategory()))
                    .forEach(row -> row.setSelected(false));
        }
    }

    public Boolean getTraining() {
        return training;
    }

    public void setTraining(Boolean training) {
        this.training = training;
    }

    public Boolean getWeight() {
        return weight;
    }

    public void setWeight(Boolean weight) {
        this.weight = weight;
    }

    /** Un decimale come lo si batte: senza gli zeri di coda che la colonna porta con se'. */
    private static String text(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    /** The disciplines the athlete ticked, ready to store. */
    public List<AthleteDiscipline> selectedDisciplines() {
        // La prima riga di uno sport vince, come in of(): una richiesta scritta a mano con due righe dello stesso sport -
        // e dal 28/11 ogni testo sconosciuto è OTHER - faceva due INSERT sulla stessa chiave, un 500.
        Map<SportType, AthleteDiscipline> bySport = new java.util.LinkedHashMap<>();
        disciplines.stream()
                .filter(java.util.Objects::nonNull)
                .map(DisciplineChoice::toDiscipline)
                .filter(java.util.Objects::nonNull)
                .forEach(row -> bySport.putIfAbsent(row.sport(), row));
        return List.copyOf(bySport.values());
    }

    public List<DisciplineChoice> getDisciplines() {
        return disciplines;
    }

    public void setDisciplines(List<DisciplineChoice> disciplines) {
        // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
        this.disciplines = disciplines == null ? null : new java.util.ArrayList<>(disciplines);
    }

    /**
     * Every goal in the vocabulary, ticked or not, in the order the page draws them.
     *
     * <p>The circumferences used to be here too. They live on the profile now, with the height and
     * the weight: the body-fat estimate needs the waist, the neck and sometimes the hip, and three
     * fields split across two pages is how one of them stays empty forever.
     */
    public static GoalsForm of(List<SelectedGoal> selected, BigDecimal targetWeightKg) {
        GoalsForm form = new GoalsForm();
        for (AthleteGoal goal : AthleteGoal.values()) {
            SelectedGoal stored = selected.stream()
                    .filter(row -> row.goal() == goal).findFirst().orElse(null);
            Row row = new Row(goal, stored != null);
            if (stored != null) {
                row.setDetailText(stored.detailText());
                row.setObstacles(stored.obstacles());
                row.setDistanceKm(stored.distanceKm());
            }
            form.goals.add(row);
        }
        form.targetWeightKg = targetWeightKg;
        return form;
    }

    /**
     * Only the ticked ones, which is what gets stored.
     *
     * <p>Skips rows with no goal in them. Spring grows this list to fit whatever indices the request
     * happens to contain, so a form posting only {@code goals[8]} arrives with eight empty rows in
     * front of it — a stale page, or somebody editing the request by hand. Ignoring an empty row is
     * right; a null pointer while re-rendering is not, and that is what this used to do.
     */
    public List<AthleteGoal> selected() {
        return selectedWithDetails().stream().map(SelectedGoal::goal).toList();
    }

    /** The ticked goals with whatever was typed beside them, which is what gets stored. */
    public List<SelectedGoal> selectedWithDetails() {
        return goals.stream()
                .filter(row -> row != null && row.getGoal() != null && row.isSelected())
                .map(row -> new SelectedGoal(row.getGoal(), clean(row.getDetailText()),
                        within(row.getObstacles(), 0), within(row.getDistanceKm(), 1)))
                .toList();
    }

    /**
     * The range of {@code user_goals} ({@code detail_count} 0-200, {@code detail_km} 1-200), and
     * outside it "not said": the limit was only in the page, and a number past it reached the
     * {@code CHECK} and came back a 500 (scan, giro 3, S-187).
     */
    private static Integer within(Integer value, int least) {
        return value != null && value >= least && value <= 200 ? value : null;
    }

    /**
     * Trimmed, cut to the column, and blank becomes nothing.
     *
     * <p>The cut is the point: validation catches an over-long line on the page, but this is the
     * last thing before the database, and a value that slipped past would fail the insert with a
     * constraint error rather than simply being shortened.
     */
    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= MAX_DETAIL_LENGTH ? trimmed : trimmed.substring(0, MAX_DETAIL_LENGTH);
    }

    /** Matches {@code user_goals.detail_text}. */
    public static final int MAX_DETAIL_LENGTH = TextLimits.GOAL_DETAIL;

    /**
     * The same form with every goal in the vocabulary present, keeping what was ticked.
     *
     * <p>Used when a save is refused and the page has to be drawn again: whatever the request
     * contained, the page needs all ten rows in the vocabulary's order, and the athlete needs to see
     * their own ticks still there. Rebuilding from {@link #selected()} gives both.
     */
    public GoalsForm complete() {
        // The disciplines travel too, or a refused save silently unticks every sport the athlete
        // had chosen - they would fix the one field the message complained about and lose the rest.
        GoalsForm whole = of(selectedWithDetails(), targetWeightKg, selectedDisciplines());
        // The tiles as the athlete left them, not as the data reads: a part just switched on with nothing in it stays open.
        whole.training = training != null ? training : whole.training;
        whole.weight = weight != null ? weight : whole.weight;
        return whole;
    }

    /**
     * Whether a target weight is worth keeping: only when a goal that carries one is ticked (losing, gaining, and since
     * 28/11 recomposition), and never with maintenance - the weight it aims at is today's, even beside recomposition, so
     * switching from «lose to 70» to «maintain» stays one tick (review of 28/11).
     */
    public boolean wantsWeightTarget() {
        List<AthleteGoal> chosen = selected();
        return !chosen.contains(AthleteGoal.WEIGHT_MAINTENANCE) && chosen.stream().anyMatch(AthleteGoal::needsTargetWeight);
    }

    public List<Row> getGoals() {
        return goals;
    }

    public void setGoals(List<Row> goals) {
        // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
        this.goals = goals == null ? null : new java.util.ArrayList<>(goals);
    }

    public BigDecimal getTargetWeightKg() {
        return targetWeightKg;
    }

    public void setTargetWeightKg(BigDecimal targetWeightKg) {
        this.targetWeightKg = targetWeightKg;
    }





    /** One checkbox, and whatever the goal beside it asked for. Mutable: Spring binds field by field. */
    public static class Row {

        private AthleteGoal goal;
        private boolean selected;
        private String detailText;
        private Integer obstacles;
        private Integer distanceKm;

        public Row() {
        }

        public Row(AthleteGoal goal, boolean selected) {
            this.goal = goal;
            this.selected = selected;
        }

        /** Which extra controls this row draws, if any. Null-safe: Spring can hand us an empty row. */
        public boolean isNeedsText() {
            return goal != null && goal.needsText();
        }

        public boolean isNeedsObstacleCourse() {
            return goal != null && goal.needsObstacleCourse();
        }

        public String getDetailText() {
            return detailText;
        }

        public void setDetailText(String detailText) {
            this.detailText = detailText;
        }

        public Integer getObstacles() {
            return obstacles;
        }

        public void setObstacles(Integer obstacles) {
            this.obstacles = obstacles;
        }

        public Integer getDistanceKm() {
            return distanceKm;
        }

        public void setDistanceKm(Integer distanceKm) {
            this.distanceKm = distanceKm;
        }

        /**
         * Groups the checkboxes on the page without the template holding its own list.
         *
         * <p>Null-safe, and not defensively for its own sake: Spring fills this list to reach
         * whatever index a request names, so a row can genuinely arrive with no goal in it, and the
         * template reads this getter for every row it draws. An empty row belongs to no category and
         * is drawn by nothing.
         */
        public String getCategory() {
            return goal == null ? "" : goal.category().messageSuffix();
        }

        public String getMessageSuffix() {
            return goal == null ? "" : goal.messageSuffix();
        }

        /** La disciplina sotto cui la riga si apre ({@code AthleteGoal.discipline}), o vuoto; null-safe come le altre. */
        public String getDiscipline() {
            return goal == null || goal.discipline() == null ? "" : goal.discipline().name();
        }

        /**
         * L'icona accanto all'obiettivo, o {@code null} quando non ne ha una.
         *
         * <p>Null-safe come le altre e per la stessa ragione: Spring riempie la lista fino
         * all'indice che la richiesta nomina, quindi una riga puo' arrivare davvero senza obiettivo
         * dentro, e il foglio legge questo metodo per ogni riga che disegna.
         */
        public String getIconName() {
            return goal == null ? null : goal.iconName();
        }

        public AthleteGoal getGoal() {
            return goal;
        }

        public void setGoal(AthleteGoal goal) {
            this.goal = goal;
        }

        public boolean isSelected() {
            return selected;
        }

        public void setSelected(boolean selected) {
            this.selected = selected;
        }
    }
}
