package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.TrainingPlanExerciseRepository;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.service.WeekRearranger.Ask;
import app.hybrx.service.WeekRearranger.Change;
import app.hybrx.service.WeekRearranger.Habits;
import app.hybrx.service.WeekRearranger.Op;
import app.hybrx.service.WeekRearranger.Plan;
import app.hybrx.service.WeekRearranger.Session;

/**
 * La palestra il giorno prima delle ripetute va bene, purché la scheda non carichi le gambe.
 *
 * <p>Chiesto così: <i>«la palestra il giorno prima delle ripetute va bene purché sia una scheda che
 * non prevede gambe pesanti; nel caso il coach deve avvisare in home [...]»</i>. Tre metà: quando
 * c'è da avvisare, quando no, e il pianificatore della settimana che smette di trattare ogni
 * palestra come gambe pesanti.
 */
class HeavyLegsBeforeAHardRunTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 22);

    private final TrainingPlanExerciseRepository exercises = mock(TrainingPlanExerciseRepository.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
    private final org.springframework.context.ApplicationEventPublisher events =
            mock(org.springframework.context.ApplicationEventPublisher.class);
    private final HeavyLegs heavyLegs = new HeavyLegs(exercises, plans, planned, events,
            new SessionLoads(exercises, ExerciseCatalog.of(List.of()), events));

    private final TrainingPlan legs = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe A");

    private static PlannedSession session(SportType sport, SessionKind kind, LocalDate day, UUID plan) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, sport == SportType.RUNNING ? new BigDecimal("8") : null,
                null, plan, null);
        session.classify(kind);
        return session;
    }

    /** Un esercizio letto, con tre serie da cinque: per le gambe, tre serie basse di un multiarticolare sono «pesanti». */
    private TrainingPlanExercise read(String name, ExerciseLoad load, String lighter) {
        return read(name, load, lighter, 3, "5");
    }

    private TrainingPlanExercise read(String name, ExerciseLoad load, String lighter, int sets, String reps) {
        TrainingPlanExercise exercise = legs.addExercise(UUID.randomUUID(), name, null);
        for (int i = 0; i < sets; i++) {
            exercise.addSet(UUID.randomUUID(), reps, new BigDecimal("80"), (short) 120);
        }
        if (load != null) {
            exercise.read(name, load, lighter);
        }
        return exercise;
    }

    @BeforeEach
    void thePlan() {
        when(plans.findByIdAndUserId(legs.getId(), ATHLETE)).thenReturn(Optional.of(legs));
        when(exercises.inPlans(any(), anyCollection())).thenAnswer(call -> legs.getExercises());
        when(exercises.inPlansWithSets(any(), anyCollection())).thenAnswer(call -> legs.getExercises());
    }

    private void theWeek(PlannedSession... sessions) {
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(sessions));
    }

    @Test
    @DisplayName("scheda con squat oggi, ripetute domani: la home avvisa, con l'alternativa")
    void squatTodayIntervalsTomorrow() {
        read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat");
        read("Panca piana", ExerciseLoad.UPPER, null);
        theWeek(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, legs.getId()),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY.plusDays(1), null));

        HeavyLegs.Warning warning = heavyLegs.forToday(ATHLETE, TODAY).orElseThrow();

        assertThat(warning.keySuffix()).isEqualTo("tomorrow.quality");
        assertThat(warning.planName()).isEqualTo("Gambe A");
        assertThat(warning.heavy()).extracting(HeavyLegs.Exercise::name).containsExactly("Squat");
        assertThat(warning.heavy().get(0).lighter()).isEqualTo("Goblet squat");
    }

    @Test
    @DisplayName("una scheda di busto il giorno prima delle ripetute va bene: niente avviso")
    void anUpperBodyPlanIsFine() {
        read("Panca piana", ExerciseLoad.UPPER, null);
        read("Trazioni", ExerciseLoad.UPPER, null);
        theWeek(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, legs.getId()),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY.plusDays(1), null));

        assertThat(heavyLegs.forToday(ATHLETE, TODAY)).isEmpty();
    }

    @Test
    @DisplayName("gambe pesanti e un lento domani: niente avviso, il lento non è una corsa dura")
    void anEasyRunIsNotHard() {
        read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat");
        theWeek(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, legs.getId()),
                session(SportType.RUNNING, SessionKind.EASY_RUN, TODAY.plusDays(1), null));

        assertThat(heavyLegs.forToday(ATHLETE, TODAY)).isEmpty();
    }

    @Test
    @DisplayName("ripetute oggi stesso: l'avviso c'è, e dice oggi")
    void theSameDay() {
        read("Stacco", ExerciseLoad.HEAVY_LEGS, "Glute bridge");
        theWeek(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, legs.getId()),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY, null));

        assertThat(heavyLegs.forToday(ATHLETE, TODAY)).map(HeavyLegs.Warning::keySuffix)
                .contains("today.quality");
    }

    @Test
    @DisplayName("un esercizio non ancora letto non fa avvisare, ma si chiede di leggerlo")
    void anUnreadExerciseIsAskedFor() {
        read("Pistol squat al bosu", null, null);
        theWeek(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, legs.getId()),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY.plusDays(1), null));

        assertThat(heavyLegs.forToday(ATHLETE, TODAY)).isEmpty();
        verify(events).publishEvent(new app.hybrx.event.UnreadExercisesSeen(ATHLETE));
    }

    @Test
    @DisplayName("per il pianificatore: sì, no, e «non si sa» quando un esercizio non è letto")
    void thePlannerReadsThreeAnswers() {
        read("Panca piana", ExerciseLoad.UPPER, null);
        assertThat(legsOf()).isFalse();
        verify(events, never()).publishEvent(any(Object.class));

        read("Nuovo nome strano", null, null);
        assertThat(legsOf()).isNull();

        read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat");
        assertThat(legsOf()).isTrue();
    }

    /**
     * La soglia (31/10, SessionLoads): un esercizio di gambe da due serie da dodici non è «gambe pesanti» per le ripetute di
     * domani; fino al 31/10 bastava il nome di un esercizio di gambe, a qualunque dose.
     */
    @Test
    @DisplayName("due serie da dodici di affondi non sono gambe pesanti: niente avviso; sei serie sì")
    void theDoseDecides() {
        read("Affondi", ExerciseLoad.HEAVY_LEGS, "Step-up", 2, "12");
        theWeek(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, legs.getId()),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY.plusDays(1), null));
        assertThat(legsOf()).isFalse();
        assertThat(heavyLegs.forToday(ATHLETE, TODAY)).isEmpty();

        read("Pressa", ExerciseLoad.HEAVY_LEGS, "Leg extension", 4, "12");
        assertThat(legsOf()).as("sei serie di gambe").isTrue();
        assertThat(heavyLegs.forToday(ATHLETE, TODAY)).isPresent();
    }

    private Boolean legsOf() {
        return heavyLegs.loadsOf(ATHLETE, Set.of(legs.getId())).get(legs.getId())
                .heavyOrUnknown(SessionLoads.Region.LOWER);
    }

    // ---------- il pianificatore della settimana ----------

    private static final LocalDate MON = LocalDate.of(2026, 9, 21);
    private static final Habits APART = new Habits(true, false, EnumSet.noneOf(DayOfWeek.class),
            EnumSet.noneOf(DayOfWeek.class));

    private static Session run(SessionKind kind, LocalDate day) {
        return new Session(UUID.randomUUID(), SportType.RUNNING, kind, day, new BigDecimal("8"), true);
    }

    private static Session staying(SessionKind kind, LocalDate day) {
        return new Session(UUID.randomUUID(), SportType.RUNNING, kind, day, new BigDecimal("8"), false);
    }

    /**
     * Lunedì non può, e la palestra deve andare da qualche parte: martedì, il giorno prima delle
     * ripetute di mercoledì, o sabato, più lontano. Gli altri giorni hanno una corsa, e corsa e
     * palestra stanno in giorni diversi. Martedì costa meno di sabato solo se la palestra non stanca
     * le gambe. Le corse stanno ferme (scritte a mano, o fatte): dal 30/10 tre corse di fila del piano si separerebbero da
     * sole ({@code WeekRearranger.SAME_TWO_DAYS_RUNNING}), e qui si guarda solo dove va la palestra.
     */
    private LocalDate whereTheGymGoes(Boolean heavyLegs) {
        Session gym = new Session(UUID.randomUUID(), SportType.STRENGTH, SessionKind.STRENGTH, MON,
                null, true, heavyLegs);
        List<Session> week = List.of(gym, staying(SessionKind.QUALITY, MON.plusDays(2)),
                staying(SessionKind.EASY_RUN, MON.plusDays(3)), staying(SessionKind.EASY_RUN, MON.plusDays(4)),
                staying(SessionKind.EASY_RUN, MON.plusDays(6)));
        Plan plan = WeekRearranger.rearrange(week, List.of(), APART,
                new Ask(MON, MON.plusDays(6), Set.of(MON), null, null));
        assertThat(plan.found()).isTrue();
        return plan.changes().stream().filter(c -> c.session().id().equals(gym.id())
                        && c.op() == Op.MOVE)
                .map(Change::to).findFirst().orElse(null);
    }

    @Test
    @DisplayName("una palestra senza gambe pesanti può stare il giorno prima delle ripetute")
    void anUpperBodyDayFitsBeforeTheIntervals() {
        assertThat(whereTheGymGoes(false)).isEqualTo(MON.plusDays(1));
    }

    @ParameterizedTest(name = "gambe pesanti: {0}")
    @NullSource
    @ValueSource(booleans = true)
    @DisplayName("con gambe pesanti, o quando non si sa, il giorno prima delle ripetute si evita")
    void heavyLegsKeepAwayFromTheIntervals(Boolean heavy) {
        assertThat(whereTheGymGoes(heavy)).isEqualTo(MON.plusDays(5));
    }

    /**
     * Il busto pesante il giorno prima del nuoto duro (31/10, la stessa regola su un altro distretto, SessionLoads): con il
     * nuoto di qualità mercoledì, una scheda di busto pesante va lontano dal martedì; una che il busto non lo carica no.
     */
    private LocalDate whereTheGymGoesBeforeASwim(Boolean heavyUpper) {
        Session gym = new Session(UUID.randomUUID(), SportType.STRENGTH, SessionKind.STRENGTH, MON,
                null, true, false, null, heavyUpper);
        List<Session> week = List.of(gym,
                new Session(UUID.randomUUID(), SportType.SWIMMING, SessionKind.QUALITY, MON.plusDays(2), null, false),
                staying(SessionKind.EASY_RUN, MON.plusDays(3)), staying(SessionKind.EASY_RUN, MON.plusDays(4)),
                staying(SessionKind.EASY_RUN, MON.plusDays(6)));
        Plan plan = WeekRearranger.rearrange(week, List.of(), APART,
                new Ask(MON, MON.plusDays(6), Set.of(MON), null, null));
        assertThat(plan.found()).isTrue();
        return plan.changes().stream().filter(c -> c.session().id().equals(gym.id()) && c.op() == Op.MOVE)
                .map(Change::to).findFirst().orElse(null);
    }

    @Test
    @DisplayName("busto pesante, o non si sa, il giorno prima del nuoto duro si evita; senza busto pesante no")
    void heavyUpperKeepsAwayFromTheSwim() {
        assertThat(whereTheGymGoesBeforeASwim(false)).isEqualTo(MON.plusDays(1));
        assertThat(whereTheGymGoesBeforeASwim(true)).isEqualTo(MON.plusDays(5));
        assertThat(whereTheGymGoesBeforeASwim(null)).isEqualTo(MON.plusDays(5));
    }
}
