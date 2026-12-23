package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ExerciseKey;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * Il difetto riferito il 31/10: <i>«a me spesso dice "non ho informazioni sulla scheda in programma oggi" perché ho schede
 * create o scansionate da me»</i>. Al coach della seduta di oggi arrivavano il nome e l'id della scheda, e il contenuto
 * stava solo fra le dieci schede più recenti. Ora la seduta di oggi e quella di domani portano la loro scheda letta per
 * intero, chiunque l'abbia scritta, con i distretti, le note e l'andamento; e un conflitto fra le due si dice.
 */
class TheCoachReadsTheScheduleOfTodayTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 31);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private final PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final SessionLoads loads = mock(SessionLoads.class);
    private final ExerciseTrends trends = mock(ExerciseTrends.class);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final app.myono.repository.TrainingPlanRepository planRows = mock(app.myono.repository.TrainingPlanRepository.class);
    private final ScheduledSessions scheduled = new ScheduledSessions(planned, plans, loads, trends, sessions, planRows,
            org.mockito.Mockito.mock(NamedSports.class));

    private static PlannedSession session(SportType sport, SessionKind kind, LocalDate day, UUID plan) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, sport == SportType.RUNNING ? new BigDecimal("8") : null, null, plan, null);
        session.classify(kind);
        return session;
    }

    @Test
    @DisplayName("una scheda scansionata oggi e le ripetute domani: esercizi, note, andamento, distretti e il conflitto")
    void todaysScheduleIsReadInFull() {
        UUID scanned = UUID.randomUUID();
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(
                session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, scanned),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY.plusDays(1), null)));
        when(plans.find(ATHLETE, scanned)).thenReturn(Optional.of(new TrainingPlanView(scanned, "Gambe dal foglio", null,
                List.of(new PlanExerciseView(UUID.randomUUID(), "Squat al multipower", "piedi larghi", List.of(
                        new PlanSetView(UUID.randomUUID(), (short) 1, "5", new BigDecimal("90"), (short) 150),
                        new PlanSetView(UUID.randomUUID(), (short) 2, "5", new BigDecimal("90"), (short) 150),
                        new PlanSetView(UUID.randomUUID(), (short) 3, "5", new BigDecimal("90"), (short) 150)), null)),
                3)));
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of(scanned, new SessionLoads.Load(
                Map.of(SessionLoads.Region.LOWER, SessionLoads.Intensity.HEAVY), Map.of(), List.of(), true)));
        when(trends.of(eq(ATHLETE), anyCollection(), any())).thenReturn(Map.of(
                ExerciseKey.ofLine(null, "Squat al multipower"), new ExerciseTrends.Trend("Squat al multipower",
                        "Squat al multipower: 4 sessions, top set 85 kg x 5 -> 90 kg x 5, trend rising",
                        List.of("2026-10-28: ginocchio ok"), "rising")));

        StringBuilder text = new StringBuilder();
        scheduled.appendTo(text, ATHLETE, TODAY, ROME, List.of());

        assertThat(text.toString())
                .contains("TODAY AND TOMORROW, IN DETAIL")
                .contains("schedule \"Gambe dal foglio\"")
                .contains("* Squat al multipower: 3 x 5 @ 90 kg, rest 150s; note in the schedule: piedi larghi")
                .contains("trend: Squat al multipower: 4 sessions, top set 85 kg x 5 -> 90 kg x 5, trend rising")
                .contains("written under it while training: 2026-10-28: ginocchio ok")
                .contains("loads: legs heavy")
                .contains("CLASH: tomorrow's session wants fresh legs");
        verify(plans, never()).forCoach(any());
    }

    /**
     * Una seduta di Hyrox con la scheda di un allenamento del catalogo (24/11, DA-FARE §108 lotto 4). Una scheda a blocchi
     * non ha esercizi da cui leggere il carico: letta come una palestra dava «nessun carico», e l'avviso per le ripetute
     * del giorno dopo spariva proprio quando ogni seduta di Hyrox di un piano ha preso una scheda. Carica come la sua
     * disciplina e il suo tipo.
     */
    @Test
    @DisplayName("una seduta di Hyrox con una scheda a blocchi carica come la sua disciplina, e il conflitto di domani si dice")
    void aBlockScheduleDoesNotHideTheLoadOfItsSession() {
        UUID card = UUID.randomUUID();
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(
                session(SportType.HYROX, SessionKind.COMPROMISED, TODAY, card),
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY.plusDays(1), null)));
        when(plans.find(ATHLETE, card)).thenReturn(Optional.of(new TrainingPlanView(card, "Corsa e slitte", null,
                List.of(), 0, SportType.HYROX, List.of(), true)));
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of(card, SessionLoads.Load.NOTHING));

        StringBuilder text = new StringBuilder();
        scheduled.appendTo(text, ATHLETE, TODAY, ROME, List.of());

        assertThat(text.toString()).contains("CLASH: tomorrow's session wants fresh legs")
                .contains(SessionLoads.describe(SessionLoads.ofSession(SportType.HYROX, SessionKind.COMPROMISED, null)));
    }

    /**
     * Il polpaccio destro a 8, la corsa e le ripetute in programma, e la condizione a 83 (Luca, 01/12: <i>«gli 83 punti di
     * condizione indicano che sei riposato ma il dolore alla tibia dx non si concilia con la corsa di oggi, non farla [...]
     * deve capire che dolori e infortuni ha l'atleta e consigliare di conseguenza»</i>). Il coach riceveva i dolori in un
     * blocco e le sedute in un altro, e metteva insieme da sé - o non lo faceva: la Home diceva «pronto». Ora Java dice
     * accanto alla seduta che carica il posto che fa male, e la regola dice di separarlo dalla condizione e cosa farne.
     */
    @Test
    @DisplayName("una seduta che carica un posto che fa male lo dice, con cosa farne; un dolore lieve o un'altra zona no")
    void aSessionThatLoadsAPainSaysSo() {
        UUID upper = UUID.randomUUID();
        when(planned.between(ATHLETE, TODAY, TODAY.plusDays(1))).thenReturn(List.of(
                session(SportType.RUNNING, SessionKind.QUALITY, TODAY, null),
                session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY.plusDays(1), upper)));
        when(plans.find(ATHLETE, upper)).thenReturn(Optional.of(new TrainingPlanView(upper, "Busto", null, List.of(), 0)));
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of(upper, new SessionLoads.Load(
                Map.of(SessionLoads.Region.UPPER, SessionLoads.Intensity.HEAVY), Map.of(), List.of(), true)));
        OpenInjuries injuries = mock(OpenInjuries.class);
        when(injuries.hurting(ATHLETE, TODAY)).thenReturn(List.of(
                new OpenInjuries.Hurt(app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 8, false, false),
                new OpenInjuries.Hurt(app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.LEFT, 0, true, false)));
        scheduled.setHurts(new org.springframework.beans.factory.support.StaticListableBeanFactory(
                Map.of("injuries", injuries)).getBeanProvider(OpenInjuries.class));

        StringBuilder text = new StringBuilder();
        scheduled.appendTo(text, ATHLETE, TODAY, ROME, List.of());

        assertThat(text.toString())
                .as("la corsa di oggi carica il polpaccio e il ginocchio, il dolore più forte prima")
                .containsSubsequence("(today) RUNNING", "HURTS: it loads calf, right, where they have an open pain, strong,"
                        + " 8/10.", "HURTS: it loads knee, left, where they have an open injury that still limits training.",
                        "(tomorrow) STRENGTH")
                .contains(ScheduledSessions.HURTS_TODAY);
        assertThat(ScheduledSessions.HURTS_TODAY.replaceAll("\\s+", " "))
                .as("la palestra resta, e gli esercizi sulla zona cambiano per fascia (Luca, 01/12)")
                .contains("A gym session stays")
                .contains("with a strong pain, leave them out")
                .contains("with a moderate pain, swap each for one that spares that place")
                .contains("with a mild pain or an injury that still limits, lighter loads");
        assertThat(text.toString().substring(text.indexOf("(tomorrow)")))
                .as("la palestra del busto non carica il polpaccio").doesNotContain("HURTS:");

        when(injuries.hurting(ATHLETE, TODAY)).thenReturn(List.of());
        StringBuilder none = new StringBuilder();
        scheduled.appendTo(none, ATHLETE, TODAY, ROME, List.of());
        assertThat(none.toString()).as("senza dolori, né le righe né la regola")
                .doesNotContain("HURTS").doesNotContain(ScheduledSessions.HURTS_TODAY);
    }

    @Test
    @DisplayName("una scheda qualunque per id, non solo le dieci più recenti; una che non è sua non c'è")
    void anyScheduleById() {
        UUID old = UUID.randomUUID();
        when(plans.find(ATHLETE, old)).thenReturn(Optional.of(new TrainingPlanView(old, "La mia vecchia scheda", null,
                List.of(), 0)));
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of());
        assertThat(scheduled.schedule(ATHLETE, old, ROME)).get()
                .satisfies(found -> assertThat(found).containsEntry("name", "La mia vecchia scheda"));
        assertThat(scheduled.schedule(ATHLETE, UUID.randomUUID(), ROME)).isEmpty();
    }

    /**
     * L'impronta per i riquadri della Home (13/11, DA-FARE §58): vuota senza sedute, e cambia quando la scheda di oggi è stata
     * modificata o i suoi esercizi letti, dalle sedute che la Home ha già letto e senza leggere il blocco intero.
     */
    @Test
    @DisplayName("l'impronta: vuota senza sedute, diversa quando la scheda di oggi è modificata o i suoi esercizi letti")
    void theFingerprintFollowsTheSchedule() {
        assertThat(scheduled.fingerprint(ATHLETE, List.of())).isEmpty();

        UUID plan = UUID.randomUUID();
        List<PlannedSession> today = List.of(session(SportType.STRENGTH, SessionKind.STRENGTH, TODAY, plan));
        when(planRows.editionsOf(eq(ATHLETE), anyCollection())).thenReturn(List.<Object[]>of(
                new Object[] {plan, java.time.Instant.parse("2026-10-31T08:00:00Z"), 6L, 0L}));
        String before = scheduled.fingerprint(ATHLETE, today);
        assertThat(before).isNotEmpty();
        when(planRows.editionsOf(eq(ATHLETE), anyCollection())).thenReturn(List.<Object[]>of(
                new Object[] {plan, java.time.Instant.parse("2026-10-31T08:00:00Z"), 6L, 6L}));
        String read = scheduled.fingerprint(ATHLETE, today);
        assertThat(read).as("gli esercizi letti dopo il salvataggio").isNotEqualTo(before);
        when(planRows.editionsOf(eq(ATHLETE), anyCollection())).thenReturn(List.<Object[]>of(
                new Object[] {plan, java.time.Instant.parse("2026-10-31T09:30:00Z"), 6L, 6L}));
        assertThat(scheduled.fingerprint(ATHLETE, today)).as("la scheda modificata").isNotEqualTo(read);
        verify(planned, never()).between(any(), any(), any());
        verify(plans, never()).find(any(), any());
    }
}
