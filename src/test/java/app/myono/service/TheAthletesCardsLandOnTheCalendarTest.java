package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanWeekView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleCard;
import app.myono.model.PlanPurpose;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * Le schede dell'atleta in un piano scritto da Myono arrivano nel calendario (02/11, DA-FARE §65 passo 3): la seduta porta
 * la scheda ({@code plan_id}) e il piano, la nota il nome della scheda, e nella settimana di scarico lo dice; la pagina del
 * piano dice i suoi primi esercizi.
 */
class TheAthletesCardsLandOnTheCalendarTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Lunedì 2 novembre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final TrainingPlanService library = mock(TrainingPlanService.class);
    private final SessionLoads loads = mock(SessionLoads.class);
    private final MacroCycleCardRepository planCards = mock(MacroCycleCardRepository.class);
    private final org.springframework.context.MessageSource words = mock(org.springframework.context.MessageSource.class);
    private final PlanCalendar calendar = new PlanCalendar(plans, new MacroCycleService(plans, clock, true), sessions,
            mock(PlannedSessionService.class), mock(UserDisciplineRepository.class),
            mock(app.myono.repository.MacroCycleDayRepository.class), library,
            clock, words, loads,
            mock(app.myono.repository.UserAccountRepository.class), planCards, mock(PlanTests.class));

    private final UUID legs = UUID.randomUUID();
    private final UUID push = UUID.randomUUID();

    private MacroCycle gymPlan() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(9, 0)));
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> call.getArgument(0));
        MacroCycle plan = new MacroCycle(ATHLETE, null, MONDAY, MONDAY.plusWeeks(8).minusDays(1));
        plan.startFrom((short) 2, null, new BigDecimal("25"), (short) 300);
        plan.describe(Set.of(PlanPurpose.IMPROVE_SPORT), null, SportType.STRENGTH, null);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        when(planCards.ofPlan(ATHLETE, plan.getId())).thenReturn(List.of(
                new MacroCycleCard(ATHLETE, plan.getId(), push, 0, false),
                new MacroCycleCard(ATHLETE, plan.getId(), legs, 1, false)));
        List<TrainingPlanView> cards = List.of(
                new TrainingPlanView(legs, "Gambe", null, List.of(exercise("Squat"), exercise("Stacco rumeno"),
                        exercise("Pressa"), exercise("Affondi"), exercise("Polpacci")), 15),
                new TrainingPlanView(push, "Spinta", null, List.of(exercise("Panca")), 4));
        when(library.library(ATHLETE)).thenReturn(cards);
        // La pagina del piano legge solo le schede della settimana (24/11): quelle dell'atleta fra gli id chiesti.
        when(library.withIds(eq(ATHLETE), any())).thenAnswer(call -> {
            java.util.Collection<UUID> asked = call.getArgument(1);
            return cards.stream().filter(card -> asked.contains(card.id())).toList();
        });
        SessionLoads.Load heavyLegs = new SessionLoads.Load(
                Map.of(SessionLoads.Region.LOWER, SessionLoads.Intensity.HEAVY), Map.of(), List.of(), true);
        when(loads.ofCards(eq(ATHLETE), any())).thenReturn(Map.of(
                legs, new SessionLoads.Card(heavyLegs, SessionLoads.Shape.LEGS, null, 5, 15, true,
                        Set.of(app.myono.model.BodyArea.KNEE)),
                push, new SessionLoads.Card(SessionLoads.Load.NOTHING, SessionLoads.Shape.PUSH, null, 1, 4, false,
                        Set.of())));
        return plan;
    }

    private static PlanExerciseView exercise(String name) {
        return new PlanExerciseView(UUID.randomUUID(), name, null, List.of(), null);
    }

    @SuppressWarnings("unchecked")
    private List<PlannedSession> written() {
        ArgumentCaptor<Iterable<PlannedSession>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(sessions).saveAll(saved.capture());
        List<PlannedSession> all = new ArrayList<>();
        saved.getValue().forEach(all::add);
        return all;
    }

    @Test
    @DisplayName("due palestre a settimana, due schede: ogni seduta porta la sua scheda e il suo nome, lo scarico si dice, il test di forza resta")
    void everyGymDayIsACard() {
        MacroCycle plan = gymPlan();

        calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        List<PlannedSession> all = written();
        // Il test di forza resta (03/11, «la prima seduta di ogni disciplina dovrebbe essere un test»): le schede prendono
        // le altre palestre.
        assertThat(all).filteredOn(one -> one.getPlanId() == null)
                .as("le palestre senza scheda sono i test del piano, e il primo apre il piano").isNotEmpty()
                .allSatisfy(one -> assertThat(one.getNote()).startsWith("planWorkout.gym_test"));
        assertThat(all.stream().min(java.util.Comparator.comparing(PlannedSession::getPlannedOn)).orElseThrow().getNote())
                .startsWith("planWorkout.gym_test");
        List<PlannedSession> rows = all.stream().filter(one -> one.getPlanId() != null).toList();
        assertThat(rows).isNotEmpty().allSatisfy(one -> {
            assertThat(one.getPlanId()).isIn(legs, push);
            assertThat(one.getMacroCycleId()).isEqualTo(plan.getId());
            assertThat(one.getNote()).startsWith(legs.equals(one.getPlanId()) ? "Gambe" : "Spinta");
            assertThat(one.getDurationMin()).as("i numeri sono quelli della scheda").isNull();
        });
        assertThat(rows).as("una settimana di scarico: «Gambe · Settimana di scarico…»")
                .anyMatch(one -> one.getNote().contains(" · planCards.note.deload"))
                .anyMatch(one -> !one.getNote().contains("planCards.note.deload"));
        // E la seduta lo sa come fatto, non come parole (03/11, V195): è da lì che «Esegui» mette i carichi più leggeri.
        assertThat(rows).as("lo scarico è un fatto della seduta, solo nelle settimane di scarico").allSatisfy(one ->
                assertThat(one.isLighter()).isEqualTo(one.getNote().contains("planCards.note.deload")));
    }

    @Test
    @DisplayName("la pagina del piano: la scheda con i suoi primi tre esercizi e quanti altri, senza «Scritta da Myono»")
    void theWeekNamesTheExercises() {
        MacroCycle plan = gymPlan();
        PlannedSession ours = new PlannedSession(ATHLETE);
        ours.describe(SportType.STRENGTH, MONDAY.plusDays(1), null, null, null, legs, "Gambe");
        ours.writtenBy(plan.getId());
        when(sessions.between(ATHLETE, MONDAY, MONDAY.plusDays(6))).thenReturn(List.of(ours));
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);

        PlanWeekView week = calendar.week(ATHLETE, plan.getId(), 1, Locale.ITALIAN).orElseThrow();

        assertThat(week.rows()).singleElement().satisfies(row -> {
            assertThat(row.title()).isEqualTo("Gambe");
            assertThat(row.tag()).isNull();
            assertThat(row.how()).isEqualTo("trainingPlan.weeks.card");
        });
        verify(words).getMessage(eq("trainingPlan.weeks.card"), args.capture(), eq(""), eq(Locale.ITALIAN));
        assertThat(args.getValue()).containsExactly("Squat, Stacco rumeno, Pressa", 2);
    }

    /**
     * La riga è la scheda (03/11, Luca: <i>«myono deve creare delle vere e proprie schede con l'editor, eseguibili»</i>):
     * ogni seduta che porta una scheda della libreria dell'atleta - del piano, scritta da Myono, o messa a mano in una
     * disciplina del piano - dice quale, e la pagina la apre. Una scheda che non è nella sua libreria non porta da nessuna
     * parte.
     */
    @Test
    @DisplayName("ogni seduta con una scheda dell'atleta porta la scheda, quella di Myono con «Scritta da Myono»; una non sua no")
    void everyRowWithACardCarriesIt() {
        MacroCycle plan = gymPlan();
        when(planCards.ofPlan(ATHLETE, plan.getId())).thenReturn(List.of(
                new MacroCycleCard(ATHLETE, plan.getId(), legs, 0, false),
                new MacroCycleCard(ATHLETE, plan.getId(), push, 1, true)));
        PlannedSession athletes = new PlannedSession(ATHLETE);
        athletes.describe(SportType.STRENGTH, MONDAY, null, null, null, legs, "Gambe");
        athletes.writtenBy(plan.getId());
        PlannedSession myonos = new PlannedSession(ATHLETE);
        myonos.describe(SportType.STRENGTH, MONDAY.plusDays(2), null, null, null, push, "Spinta");
        myonos.writtenBy(plan.getId());
        PlannedSession byHand = new PlannedSession(ATHLETE);
        byHand.describe(SportType.STRENGTH, MONDAY.plusDays(4), null, null, null, legs, "Gambe");
        UUID notTheirs = UUID.randomUUID();
        PlannedSession stranger = new PlannedSession(ATHLETE);
        stranger.describe(SportType.STRENGTH, MONDAY.plusDays(5), null, null, null, notTheirs, "Altra");
        stranger.writtenBy(plan.getId());
        PlannedSession noCard = new PlannedSession(ATHLETE);
        noCard.describe(SportType.STRENGTH, MONDAY.plusDays(6), null, null, null, null, "Palestra");
        noCard.writtenBy(plan.getId());
        when(sessions.between(ATHLETE, MONDAY, MONDAY.plusDays(6)))
                .thenReturn(List.of(athletes, myonos, byHand, stranger, noCard));

        PlanWeekView week = calendar.week(ATHLETE, plan.getId(), 1, Locale.ITALIAN).orElseThrow();

        assertThat(week.rows()).extracting(PlanWeekView.Row::card)
                .containsExactly(legs, push, legs, null, null);
        assertThat(week.rows()).extracting(PlanWeekView.Row::tag)
                .containsExactly(null, "trainingPlan.weeks.byMyono", "trainingPlan.weeks.byYou", null, null);
    }
}

