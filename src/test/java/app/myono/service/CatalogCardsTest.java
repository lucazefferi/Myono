package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.PlanBlocksForm;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.service.PlanWriter.Workout;

/**
 * <b>La scheda di una seduta presa dal catalogo si scrive una volta e si ritrova</b> (V252, DA-FARE §104, lotto 4).
 *
 * <p>Lo stesso allenamento torna più volte in un piano, e il piano si riscrive: senza il segno sulla scheda ogni volta ne
 * nascerebbe un'altra uguale, fino al tetto delle cinquanta schede dell'atleta. Le regole: la prima seduta scrive la
 * scheda dalla strada di ogni scheda a blocchi e la segna, le altre la ritrovano - in questa scrittura e in quella dopo;
 * una settimana di scarico e una seduta che il catalogo non copre non leggono niente; e se la scheda non si può scrivere
 * la seduta resta quella di prima, senza fermare il piano.
 */
class CatalogCardsTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private TrainingPlanService cards;
    private TrainingPlanRepository plans;
    private UserDisciplineRepository disciplines;
    private UserAccountRepository accounts;
    private final app.myono.repository.PlannedSessionRepository sessions =
            mock(app.myono.repository.PlannedSessionRepository.class);
    private CatalogCards catalogCards;

    @BeforeEach
    void setUp() {
        cards = mock(TrainingPlanService.class);
        plans = mock(TrainingPlanRepository.class);
        disciplines = mock(UserDisciplineRepository.class);
        accounts = mock(UserAccountRepository.class);
        ExerciseCatalog exercises = new ExerciseCatalog(app.myono.TestJson.mapper());
        WorkoutCatalog workouts = new WorkoutCatalog(app.myono.TestJson.mapper(), exercises);
        ReloadableResourceBundleMessageSource messages = new ReloadableResourceBundleMessageSource();
        messages.setBasename("file:" + java.nio.file.Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        ScheduleTemplates templates = new ScheduleTemplates(disciplines, messages, workouts,
                new WorkoutBlocks(exercises, messages), accounts);
        catalogCards = new CatalogCards(workouts, templates, cards, plans, disciplines, accounts, sessions);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of());
        when(accounts.findById(ATHLETE)).thenReturn(Optional.empty());
        when(plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE)).thenReturn(List.of());
        when(plans.save(any(TrainingPlan.class))).thenAnswer(call -> call.getArgument(0));
    }

    /** Le schede nate, nell'ordine. */
    private final List<TrainingPlan> born = new java.util.ArrayList<>();

    /** {@code createBlocks} fa nascere una scheda nuova a ogni chiamata, come il servizio vero. */
    private void cardsAreBorn(SportType sport) {
        when(cards.createFromTheCatalogue(eq(ATHLETE), any(PlanBlocksForm.class))).thenAnswer(call -> {
            TrainingPlan card = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Scheda", sport);
            born.add(card);
            when(plans.findByIdAndUserId(card.getId(), ATHLETE)).thenReturn(Optional.of(card));
            return new TrainingPlanService.BlocksCreated(card.getId(), null);
        });
    }

    @Test
    @DisplayName("la prima seduta scrive la scheda e la segna; lo stesso allenamento dopo la ritrova, senza scriverne un'altra")
    void theCardIsWrittenOnceAndFoundAgain() {
        cardsAreBorn(SportType.CROSSFIT);
        CatalogCards.Writing writing = catalogCards.writing(ATHLETE, Locale.ITALIAN);

        CatalogCards.Chosen first = writing.sessionFor(SportType.CROSSFIT, Workout.HYB_AEROBIC, 1, 8, false).orElseThrow();
        TrainingPlan card = born.get(0);
        assertThat(first.cardId()).isEqualTo(card.getId());
        assertThat(first.version()).as("la versione del livello dell'atleta: chi non l'ha detto comincia")
                .isSameAs(first.workout().versions().get(SkillLevel.BEGINNER));
        assertThat(card.getFromWorkout()).isEqualTo(first.workout().id() + ":BEGINNER");
        assertThat(card.isMyonoWrote()).as("fra le schede di Myono, in «Scegli la scheda»").isTrue();

        // Gli aerobici di CrossFit sono due: la seconda settimana l'altro, con la sua scheda; la terza torna il primo, e la
        // scheda è quella di prima.
        CatalogCards.Chosen second = writing.sessionFor(SportType.CROSSFIT, Workout.HYB_AEROBIC, 2, 8, false).orElseThrow();
        assertThat(second.workout()).isNotSameAs(first.workout());
        assertThat(second.cardId()).isEqualTo(born.get(1).getId()).isNotEqualTo(card.getId());
        CatalogCards.Chosen again = writing.sessionFor(SportType.CROSSFIT, Workout.HYB_AEROBIC, 3, 8, false).orElseThrow();
        assertThat(again.workout()).isSameAs(first.workout());
        assertThat(again.cardId()).isEqualTo(card.getId());
        verify(cards, times(2)).createFromTheCatalogue(eq(ATHLETE), any(PlanBlocksForm.class));
        verify(disciplines, times(1)).findFor(ATHLETE);
        verify(plans, times(1)).findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE);

        // E la scrittura dopo - il piano riscritto, o il piano nuovo - le trova fra le schede dell'atleta, dal segno.
        when(plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE)).thenReturn(List.copyOf(born));
        assertThat(catalogCards.writing(ATHLETE, Locale.ITALIAN)
                .sessionFor(SportType.CROSSFIT, Workout.HYB_AEROBIC, 1, 8, false).orElseThrow().cardId())
                .isEqualTo(card.getId());
        verify(cards, times(2)).createFromTheCatalogue(eq(ATHLETE), any(PlanBlocksForm.class));
    }

    /**
     * Lo scarico (Luca, 25/11: <i>«Scarico a 2/3 del carico»</i>): lo stesso allenamento che toccherebbe, con la sua scheda
     * intera, e la seduta a due terzi dei minuti, ai cinque. Prima restava la riga generica di una volta, senza scheda.
     */
    @Test
    @DisplayName("in una settimana di scarico la seduta è lo stesso allenamento, a due terzi dei minuti")
    void aDeloadWeekIsTwoThirds() {
        cardsAreBorn(SportType.HYROX);
        CatalogCards.Chosen full = catalogCards.writing(ATHLETE, Locale.ITALIAN)
                .sessionFor(SportType.HYROX, Workout.HYB_METCON, 4, 8, false).orElseThrow();
        CatalogCards.Chosen eased = catalogCards.writing(ATHLETE, Locale.ITALIAN)
                .sessionFor(SportType.HYROX, Workout.HYB_METCON, 4, 8, true).orElseThrow();
        assertThat(eased.workout()).as("il giro non cambia").isSameAs(full.workout());
        assertThat(eased.version()).isSameAs(full.version());
        assertThat(full.eased()).isFalse();
        assertThat(full.minutes()).isEqualTo(full.version().minutes());
        assertThat(eased.eased()).isTrue();
        assertThat(eased.minutes()).as("due terzi, ai cinque minuti")
                .isEqualTo(Math.round(full.version().minutes() * 2 / 3f / 5f) * 5).isLessThan(full.minutes());
        CatalogCards.Chosen shortest = new CatalogCards.Chosen(full.workout(),
                new app.myono.dto.CatalogWorkout.Version(15, full.version().parts()), full.cardId(), true);
        assertThat(shortest.minutes()).as("mai sotto il quarto d'ora").isEqualTo(15);

        // I chilometri: la corsa e le stazioni della versione, due terzi in scarico (25/11).
        int metres = full.version().metres();
        assertThat(metres).isPositive();
        assertThat(full.km()).isEqualByComparingTo(java.math.BigDecimal.valueOf(metres / 100 / 10.0));
        assertThat(eased.km()).isEqualByComparingTo(java.math.BigDecimal.valueOf(Math.round(metres * 2 / 3.0 / 100) / 10.0));

        // La corsa dentro la seduta, senza le stazioni (25/11, «se ci sono km di corsa deve contarli»).
        int run = full.version().runMetres();
        assertThat(run).isPositive().isLessThan(metres);
        assertThat(full.runKm()).isEqualByComparingTo(java.math.BigDecimal.valueOf(Math.round(run / 100.0) / 10.0));

        // E il volume del blocco, che «Meno volume» e «Più volume» spostano: minuti e chilometri, la scheda resta quella.
        CatalogCards.Chosen less = full.withVolume(java.math.BigDecimal.valueOf(0.8));
        assertThat(less.cardId()).isEqualTo(full.cardId());
        assertThat(less.shortened()).isTrue();
        assertThat(less.minutes()).isEqualTo(Math.max(15, Math.round(full.version().minutes() * 0.8f / 5f) * 5));
        assertThat(less.km()).isEqualByComparingTo(java.math.BigDecimal.valueOf(Math.round(metres * 0.8 / 100) / 10.0));
        assertThat(full.withVolume(java.math.BigDecimal.ONE).shortened()).isFalse();
    }

    /**
     * Dove si allena l'atleta, dal profilo (V253, 25/11): a casa con i manubri la seduta è un allenamento che vi si fa -
     * mai la slitta - e quelli di Hyrox al posto delle stazioni che mancano entrano nel giro. Anche la pagina del
     * programma di un blocco nomina le sue giornate con la stessa scelta.
     */
    @Test
    @DisplayName("chi si allena a casa con i manubri riceve allenamenti che vi si fanno, mai la slitta")
    void thePlaceOfTheProfileDecides() {
        app.myono.model.UserAccount account = org.mockito.Mockito.mock(app.myono.model.UserAccount.class);
        when(account.getTrainingPlace()).thenReturn(app.myono.model.GymPlace.HOME_DUMBBELLS);
        when(accounts.findById(ATHLETE)).thenReturn(Optional.of(account));
        cardsAreBorn(SportType.HYROX);
        WorkoutCatalog catalog = new WorkoutCatalog(app.myono.TestJson.mapper(),
                new ExerciseCatalog(app.myono.TestJson.mapper()));
        CatalogCards.Writing writing = catalogCards.writing(ATHLETE, Locale.ITALIAN);
        boolean standIn = false;
        for (int week = 1; week <= 8; week++) {
            for (Workout asked : List.of(Workout.HYB_COMPROMISED, Workout.HYB_METCON)) {
                app.myono.dto.CatalogWorkout one = writing.sessionFor(SportType.HYROX, asked, week, 8, false)
                        .orElseThrow().workout();
                assertThat(catalog.placeOf(one)).as(one.id()).isNotEqualTo(app.myono.model.GymPlace.FULL_GYM)
                        .isNotEqualTo(app.myono.model.GymPlace.BASIC_GYM);
                standIn |= one.standIn();
            }
        }
        assertThat(standIn).as("gli allenamenti al posto delle stazioni entrano nel giro").isTrue();
    }

    @Test
    @DisplayName("una seduta che il catalogo non copre non legge e non scrive niente")
    void nothingIsReadWhenNothingComesFromTheCatalogue() {
        CatalogCards.Writing writing = catalogCards.writing(ATHLETE, Locale.ITALIAN);
        assertThat(writing.sessionFor(SportType.HYROX, Workout.RUN_LONG, 1, 8, false)).as("la corsa").isEmpty();
        assertThat(writing.sessionFor(SportType.OCR, Workout.HYB_METCON, 1, 8, false)).as("l'OCR").isEmpty();
        assertThat(writing.sessionFor(null, Workout.HYB_METCON, 1, 8, false)).isEmpty();
        assertThat(writing.sessionFor(SportType.HYROX, null, 1, 8, false)).isEmpty();
        verifyNoInteractions(cards, plans, disciplines, accounts, sessions);
    }

    /**
     * La pagina del programma di un blocco verso una gara di Hyrox nomina gli allenamenti che stanno sul calendario (la
     * revisione del 25/11): le sedute delle sue settimane con una scheda del catalogo, lette dalle righe e non rifacendo la
     * scelta - il calendario ha il test d'inizio, i giorni passati e quelli presi, e una seconda scelta li sbagliava. Una
     * seduta senza scheda del catalogo, e un'altra gara, non nominano niente.
     */
    @Test
    @DisplayName("le giornate di un blocco di Hyrox dicono l'allenamento che il calendario ha scritto; un'altra gara no")
    void theDaysOfAHyroxBlock() {
        java.time.LocalDate monday = java.time.LocalDate.of(2026, 11, 30);
        List<app.myono.dto.WeekProgramme> weeks = new java.util.ArrayList<>();
        for (int n = 1; n <= 2; n++) {
            java.time.LocalDate start = monday.plusWeeks(n - 1);
            weeks.add(new app.myono.dto.WeekProgramme(new app.myono.dto.CycleWeek(n, 2, app.myono.model.CyclePhase.BUILD,
                    n == 2, start, start.plusDays(6)), null, List.of()));
        }
        TrainingPlan sleds = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Corsa e slitte", SportType.HYROX);
        sleds.writtenFrom("hyrox_run_sleds:BEGINNER");
        TrainingPlan mine = new TrainingPlan(UUID.randomUUID(), ATHLETE, "La mia", SportType.HYROX);
        UUID block = UUID.randomUUID();
        java.util.function.BiFunction<java.time.LocalDate, UUID, app.myono.model.PlannedSession> row = (day, card) -> {
            app.myono.model.PlannedSession one = new app.myono.model.PlannedSession(ATHLETE);
            one.describe(SportType.HYROX, day, null, null, (short) 40, card, "nota");
            one.writtenBy(block);
            return one;
        };
        when(sessions.between(ATHLETE, monday, monday.plusDays(13))).thenReturn(List.of(
                row.apply(monday.plusDays(2), sleds.getId()), row.apply(monday.plusDays(9), mine.getId()),
                row.apply(monday.plusDays(11), null), row.apply(monday.plusDays(12), sleds.getId())));
        when(plans.findByUserIdAndIdIn(eq(ATHLETE), any())).thenReturn(List.of(sleds, mine));

        var named = catalogCards.ofTheBlock(ATHLETE, app.myono.model.RaceGoal.HYROX, weeks,
                java.math.BigDecimal.valueOf(0.9));
        assertThat(named).as("solo le sedute con la scheda del catalogo")
                .containsOnlyKeys(monday.plusDays(2), monday.plusDays(12));
        CatalogCards.Chosen full = named.get(monday.plusDays(2));
        assertThat(full.workout().id()).isEqualTo("hyrox_run_sleds");
        assertThat(full.version()).as("la versione della scheda").isSameAs(
                full.workout().versions().get(app.myono.model.SkillLevel.BEGINNER));
        // Il volume del piano (25/11, «Perche sparisce meno volume e più volume?»): la pagina ne dice i minuti, e lo scarico
        // della settimana due vale anche qui.
        int whole = full.version().minutes();
        assertThat(full.eased()).isFalse();
        assertThat(full.minutes()).as("il 90%").isEqualTo(Math.round(whole * 0.9f / 5f) * 5);
        CatalogCards.Chosen eased = named.get(monday.plusDays(12));
        assertThat(eased.eased()).as("la settimana di scarico").isTrue();
        assertThat(eased.minutes()).isEqualTo(Math.max(15, Math.round(whole * 2 / 3f * 0.9f / 5f) * 5));

        assertThat(CatalogCards.easy(new app.myono.dto.CycleWeek(4, 8, app.myono.model.CyclePhase.BUILD, true, monday,
                monday.plusDays(6)))).as("lo scarico").isTrue();
        assertThat(CatalogCards.easy(new app.myono.dto.CycleWeek(8, 8, app.myono.model.CyclePhase.TAPER, false, monday,
                monday.plusDays(6)))).as("l'avvicinamento").isTrue();
        assertThat(CatalogCards.easy(weeks.get(0).week())).isFalse();
        assertThat(catalogCards.ofTheBlock(ATHLETE, app.myono.model.RaceGoal.MARATHON, weeks, null)).isEmpty();
        assertThat(catalogCards.ofTheBlock(ATHLETE, app.myono.model.RaceGoal.HYROX, null, null)).isEmpty();
    }

    @Test
    @DisplayName("se la scheda non si può scrivere la seduta resta quella di prima, e in quella scrittura non si riprova")
    void aCardThatCannotBeWrittenLeavesTheSessionAsItWas() {
        when(cards.createFromTheCatalogue(eq(ATHLETE), any(PlanBlocksForm.class)))
                .thenReturn(new TrainingPlanService.BlocksCreated(null, null));
        CatalogCards.Writing writing = catalogCards.writing(ATHLETE, Locale.ITALIAN);
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_METCON, 1, 8, false)).as("la libreria al tetto").isEmpty();
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_METCON, 2, 8, false)).isEmpty();
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_COMPROMISED, 2, 8, false)).isEmpty();
        verify(cards, times(1)).createFromTheCatalogue(eq(ATHLETE), any(PlanBlocksForm.class));
        verify(plans, never()).save(any(TrainingPlan.class));

        // Un'altra scrittura riprova: nel frattempo l'atleta può aver fatto posto.
        cardsAreBorn(SportType.HYROX);
        assertThat(catalogCards.writing(ATHLETE, Locale.ITALIAN).sessionFor(SportType.HYROX, Workout.HYB_METCON, 1, 8, false))
                .isPresent().hasValueSatisfying(chosen -> assertThat(chosen.cardId()).isEqualTo(born.get(0).getId()));
    }
}
