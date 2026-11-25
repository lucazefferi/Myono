package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
        catalogCards = new CatalogCards(workouts, templates, cards, plans, disciplines, accounts);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of());
        when(accounts.findById(ATHLETE)).thenReturn(Optional.empty());
        when(plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE)).thenReturn(List.of());
        when(plans.save(any(TrainingPlan.class))).thenAnswer(call -> call.getArgument(0));
    }

    /** Le schede nate, nell'ordine. */
    private final List<TrainingPlan> born = new java.util.ArrayList<>();

    /** {@code createBlocks} fa nascere una scheda nuova a ogni chiamata, come il servizio vero. */
    private void cardsAreBorn(SportType sport) {
        when(cards.createBlocks(eq(ATHLETE), any(PlanBlocksForm.class), isNull())).thenAnswer(call -> {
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
        verify(cards, times(2)).createBlocks(eq(ATHLETE), any(PlanBlocksForm.class), isNull());
        verify(disciplines, times(1)).findFor(ATHLETE);
        verify(plans, times(1)).findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE);

        // E la scrittura dopo - il piano riscritto, o il piano nuovo - le trova fra le schede dell'atleta, dal segno.
        when(plans.findByUserIdAndFromWorkoutIsNotNullOrderByCreatedAtAsc(ATHLETE)).thenReturn(List.copyOf(born));
        assertThat(catalogCards.writing(ATHLETE, Locale.ITALIAN)
                .sessionFor(SportType.CROSSFIT, Workout.HYB_AEROBIC, 1, 8, false).orElseThrow().cardId())
                .isEqualTo(card.getId());
        verify(cards, times(2)).createBlocks(eq(ATHLETE), any(PlanBlocksForm.class), isNull());
    }

    @Test
    @DisplayName("una settimana di scarico e una seduta che il catalogo non copre non leggono e non scrivono niente")
    void nothingIsReadWhenNothingComesFromTheCatalogue() {
        CatalogCards.Writing writing = catalogCards.writing(ATHLETE, Locale.ITALIAN);
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_METCON, 4, 8, true)).as("lo scarico").isEmpty();
        assertThat(writing.sessionFor(SportType.HYROX, Workout.RUN_LONG, 1, 8, false)).as("la corsa").isEmpty();
        assertThat(writing.sessionFor(SportType.OCR, Workout.HYB_METCON, 1, 8, false)).as("l'OCR").isEmpty();
        assertThat(writing.sessionFor(null, Workout.HYB_METCON, 1, 8, false)).isEmpty();
        verifyNoInteractions(cards, plans, disciplines, accounts);
    }

    @Test
    @DisplayName("se la scheda non si può scrivere la seduta resta quella di prima, e in quella scrittura non si riprova")
    void aCardThatCannotBeWrittenLeavesTheSessionAsItWas() {
        when(cards.createBlocks(eq(ATHLETE), any(PlanBlocksForm.class), isNull()))
                .thenReturn(new TrainingPlanService.BlocksCreated(null, null));
        CatalogCards.Writing writing = catalogCards.writing(ATHLETE, Locale.ITALIAN);
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_METCON, 1, 8, false)).as("la libreria al tetto").isEmpty();
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_METCON, 2, 8, false)).isEmpty();
        assertThat(writing.sessionFor(SportType.HYROX, Workout.HYB_COMPROMISED, 2, 8, false)).isEmpty();
        verify(cards, times(1)).createBlocks(eq(ATHLETE), any(PlanBlocksForm.class), isNull());
        verify(plans, never()).save(any(TrainingPlan.class));

        // Un'altra scrittura riprova: nel frattempo l'atleta può aver fatto posto.
        cardsAreBorn(SportType.HYROX);
        assertThat(catalogCards.writing(ATHLETE, Locale.ITALIAN).sessionFor(SportType.HYROX, Workout.HYB_METCON, 1, 8, false))
                .isPresent().hasValueSatisfying(chosen -> assertThat(chosen.cardId()).isEqualTo(born.get(0).getId()));
    }
}
