package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.dto.PlanDraftView;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Un nome scritto si collega al catalogo con una regola sola</b> (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §7.3):
 * l'id scelto dalla lista vale solo con uno dei suoi due nomi, un sinonimo univoco collega, una parola di ricerca no,
 * e un nome libero resta un esercizio a sé (Luca: <i>«viene trattato come esercizio a sé»</i>). La regola si guarda
 * da sola e su ogni strada che scrive un esercizio: la scheda nuova, il foglio, la foto, Myono, il tracker,
 * «Memorizza per prossime sedute» e la seduta copiata dalla scheda.
 */
class AWrittenNameLinksToTheCatalogueTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final CatalogLink LINKS = CatalogLinks.on(CATALOG);
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String LAT = "Wide-Grip_Lat_Pulldown";

    private final UUID athlete = UUID.randomUUID();

    @Test
    @DisplayName("l'id scelto vale con uno dei suoi due nomi; un altro nome, un id ignoto o storto lo buttano")
    void theChosenIdHoldsOnlyWithItsName() {
        assertThat(LINKS.of("Panca piana con bilanciere", BENCH))
                .isEqualTo(new CatalogLink.Link(BENCH, CatalogLinkedBy.CHOICE));
        assertThat(LINKS.of("barbell BENCH press", BENCH))
                .as("anche il nome inglese, senza badare alle maiuscole").extracting(CatalogLink.Link::by)
                .isEqualTo(CatalogLinkedBy.CHOICE);
        assertThat(LINKS.of("Panca piana stretta", BENCH))
                .as("scelta «Panca piana» e poi riscritta: è un altro esercizio").isEqualTo(CatalogLink.Link.NONE);
        assertThat(LINKS.of("Bench press", "Not_In_The_Catalogue"))
                .as("un id ignoto si butta, il sinonimo collega")
                .isEqualTo(new CatalogLink.Link(BENCH, CatalogLinkedBy.ALIAS));
        assertThat(LINKS.of("Bench press", "<script>")).extracting(CatalogLink.Link::by)
                .isEqualTo(CatalogLinkedBy.ALIAS);
    }

    @Test
    @DisplayName("un esercizio ritirato non si sceglie più")
    void aRetiredExerciseIsNotAChoice() {
        CatalogExercise old = CatalogRows.row("old", "Vecchio", "Old", List.of(), List.of(), true);
        CatalogLink links = CatalogLinks.on(ExerciseCatalog.of(List.of(old)));

        assertThat(links.of("Vecchio", "old")).isEqualTo(CatalogLink.Link.NONE);
    }

    @Test
    @DisplayName("un sinonimo collega, una parola di ricerca no, un nome libero resta suo")
    void aSynonymLinksAWordDoesNot() {
        assertThat(LINKS.byName("Lat machine")).isEqualTo(new CatalogLink.Link(LAT, CatalogLinkedBy.ALIAS));
        assertThat(LINKS.byName("panca")).as("sta su più esercizi").isEqualTo(CatalogLink.Link.NONE);
        assertThat(LINKS.byName("Panca personal")).isEqualTo(CatalogLink.Link.NONE);
    }

    @Test
    @DisplayName("la scheda nuova: la scelta, il sinonimo e il nome libero, ognuno com'è")
    void aNewCardLinksEachRow() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Spinta");
        form.setExercises(new ArrayList<>(List.of(row(null, "Panca piana con bilanciere", BENCH),
                row(null, "lat PULLDOWN", null), row(null, "Panca personal", null))));

        assertThat(service(plans).createStarted(athlete, form)).isPresent();

        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        org.mockito.Mockito.verify(plans).save(saved.capture());
        List<TrainingPlanExercise> rows = saved.getValue().getExercises();
        assertThat(rows).extracting(TrainingPlanExercise::getCatalogId).containsExactly(BENCH, LAT, null);
        assertThat(rows).extracting(TrainingPlanExercise::getCatalogLinkedBy)
                .containsExactly(CatalogLinkedBy.CHOICE, CatalogLinkedBy.ALIAS, null);
        assertThat(rows).extracting(TrainingPlanExercise::getName)
                .as("il sinonimo prende il nome standard, il nome libero resta com'è scritto")
                .containsExactly("Panca piana con bilanciere", "Lat machine", "Panca personal");
    }

    /** What it loads is known with the card and not after the save: the proposal of a plan arranges its week on it (28/12). */
    @Test
    @DisplayName("un esercizio che Java conosce nasce con il suo carico; un nome che non conosce aspetta la lettura")
    void anExerciseJavaKnowsIsBornWithItsLoad() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Gambe");
        form.setExercises(new ArrayList<>(List.of(row(null, "Squat con bilanciere", null), row(null, "Panca personal", null),
                row(null, "La mossa di mio cugino", null))));

        assertThat(service(plans).createStarted(athlete, form)).isPresent();

        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        org.mockito.Mockito.verify(plans).save(saved.capture());
        List<TrainingPlanExercise> rows = saved.getValue().getExercises();
        assertThat(rows).extracting(TrainingPlanExercise::getMuscleLoad).as("dal catalogo, dai nomi comuni, da nessuno")
                .containsExactly(app.myono.model.ExerciseLoad.HEAVY_LEGS, app.myono.model.ExerciseLoad.UPPER, null);
        assertThat(rows).extracting(TrainingPlanExercise::needsReading).containsExactly(false, false, true);
        assertThat(rows.get(1).needsZones()).as("le zone di un nome libero si leggono dopo, come prima").isTrue();
    }

    /**
     * La carta della scheda: il nome scelto dalla lista torna con il suo id (il campo nascosto accanto al nome) e resta
     * una scelta; un nome nuovo è un collegamento nuovo.
     */
    @Test
    @DisplayName("la carta: la scelta resta una scelta, un nome nuovo rifà il collegamento")
    void theSheetFollowsTheName() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        UUID planId = UUID.randomUUID();
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spinta");
        TrainingPlanExercise chosen = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        chosen.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        TrainingPlanExercise renamed = plan.addExercise(UUID.randomUUID(), "Lat machine", null);
        renamed.linkToCatalog(LAT, CatalogLinkedBy.ALIAS);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));

        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row(chosen.getId(), "Panca piana con bilanciere", BENCH),
                row(renamed.getId(), "Trazioni alla sbarra mie", null))));
        assertThat(service(plans).saveAll(athlete, planId, form)).isEmpty();

        assertThat(chosen.getCatalogId()).isEqualTo(BENCH);
        assertThat(chosen.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.CHOICE);
        assertThat(renamed.getCatalogId()).as("un nome libero, un esercizio a sé").isNull();
        assertThat(renamed.getCatalogLinkedBy()).isNull();

        PlanSaveForm field = new PlanSaveForm();
        field.setExercises(new ArrayList<>(List.of(row(renamed.getId(), "Bench press", null))));
        service(plans).saveAll(athlete, planId, field);
        assertThat(renamed.getCatalogId()).as("il salvataggio campo per campo segue la stessa regola")
                .isEqualTo(BENCH);
        assertThat(renamed.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.ALIAS);
    }

    /**
     * <b>Il collegamento lo decide il nome, a ogni salvataggio</b> (Luca, 05/10: <i>«se lo user seleziona un nome dal
     * menu a tendina o scrive un nome identico deve essere collegato automaticamente, se invece scrive un nome che non
     * esiste deve essere trattato come un esercizio a sé»</i>). Non c'è più un collegamento a mano che il salvataggio
     * debba rispettare: un nome libero con un collegamento rimasto da prima lo perde, un sinonimo senza collegamento
     * lo prende - anche quando il nome non cambia, e allora il nome resta com'è.
     */
    @Test
    @DisplayName("il nome decide il collegamento a ogni salvataggio, anche senza cambiarlo")
    void theNameDecidesTheLink() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        UUID planId = UUID.randomUUID();
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spinta");
        TrainingPlanExercise mine = plan.addExercise(UUID.randomUUID(), "Panca personal", null);
        mine.linkToCatalog(BENCH, CatalogLinkedBy.ALIAS);
        TrainingPlanExercise synonym = plan.addExercise(UUID.randomUUID(), "Bench press", null);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));

        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row(mine.getId(), "Panca personal", null),
                row(synonym.getId(), "Bench press", null))));
        assertThat(service(plans).saveAll(athlete, planId, form)).isEmpty();

        assertThat(mine.getCatalogId()).as("un nome che non esiste è un esercizio a sé").isNull();
        assertThat(mine.getCatalogLinkedBy()).isNull();
        assertThat(synonym.getCatalogId()).isEqualTo(BENCH);
        assertThat(synonym.getName()).as("il nome lasciato com'era resta").isEqualTo("Bench press");
    }

    /**
     * Un altro esercizio sulla stessa riga non si porta dietro il consiglio di salire di quello di prima: il «+2,5 kg»
     * pronto per la panca sarebbe salito sulla lat machine alla prossima «Esegui» (critica dell'architetto, 05/10). Le
     * maiuscole non fanno un altro esercizio, e il consiglio resta.
     */
    @Test
    @DisplayName("un altro esercizio sulla riga perde il consiglio di salire; le maiuscole no")
    void anotherExerciseDropsTheRaise() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        UUID planId = UUID.randomUUID();
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        bench.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        bench.setCoachRaiseStep(new java.math.BigDecimal("2.5"));
        TrainingPlanExercise mine = plan.addExercise(UUID.randomUUID(), "Panca personal", null);
        mine.setCoachRaiseStep(new java.math.BigDecimal("2.5"));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));

        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row(bench.getId(), "Lat machine", LAT),
                row(mine.getId(), "panca PERSONAL", null))));
        assertThat(service(plans).saveAll(athlete, planId, form)).isEmpty();

        assertThat(bench.getCatalogId()).isEqualTo(LAT);
        assertThat(bench.getCoachRaiseStepKg()).as("era della panca").isNull();
        assertThat(mine.getCoachRaiseStepKg()).as("le maiuscole non fanno un altro esercizio").isEqualByComparingTo("2.5");
    }

    @Test
    @DisplayName("la foto di una scheda e Myono collegano solo con i sinonimi")
    void aPhotoAndMyonoLinkBySynonyms() {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        List<ScannedExercise> read = List.of(
                new ScannedExercise("Bench press", List.of(new ScannedSet("8", null, null)), null),
                new ScannedExercise("panca", List.of(new ScannedSet("8", null, null)), null));

        // La foto (dal 19/10) riempie l'editor con i nomi letti, senza id: li collega «Crea scheda» come una scheda scritta.
        PlanDraftView draft = service(plans).scannedDraft(athlete, read).orElseThrow();
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Dalla foto");
        form.setExercises(new ArrayList<>(draft.exercises().stream().map(exercise -> row(null, exercise.name(), null))
                .toList()));
        assertThat(service(plans).createStarted(athlete, form)).isPresent();
        ArgumentCaptor<TrainingPlan> scanned = ArgumentCaptor.forClass(TrainingPlan.class);
        org.mockito.Mockito.verify(plans).save(scanned.capture());
        assertThat(scanned.getValue().getExercises()).extracting(TrainingPlanExercise::getCatalogId)
                .containsExactly(BENCH, null);
        assertThat(scanned.getValue().getExercises()).extracting(TrainingPlanExercise::getName)
                .containsExactly("Panca piana con bilanciere", "Panca");

        TrainingPlanRepository drafted = mock(TrainingPlanRepository.class);
        assertThat(service(drafted).createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft(
                "Spinta", "Perché", read)))).isPresent();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrainingPlan>> written = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(drafted).saveAll(written.capture());
        assertThat(written.getValue().get(0).getExercises()).extracting(TrainingPlanExercise::getCatalogLinkedBy)
                .containsExactly(CatalogLinkedBy.ALIAS, null);
        assertThat(written.getValue().get(0).getExercises()).extracting(TrainingPlanExercise::getName)
                .containsExactly("Panca piana con bilanciere", "Panca");
    }

    /**
     * Le schede scritte dal catalogo (05/10, lotto 3) portano l'id che Java ha scelto, e nascono collegate per scelta;
     * un id che il nome non conferma non vale, come dal modulo.
     */
    @Test
    @DisplayName("le schede scritte dal catalogo nascono collegate per scelta")
    void aCatalogueCardIsLinkedByChoice() {
        TrainingPlanRepository drafted = mock(TrainingPlanRepository.class);
        List<ScannedExercise> chosen = List.of(
                new ScannedExercise("Panca piana con bilanciere", List.of(new ScannedSet("8", null, null)), null, BENCH),
                new ScannedExercise("Un altro nome", List.of(new ScannedSet("8", null, null)), null, BENCH));

        assertThat(service(drafted).createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft(
                "Spinta", "Perché", chosen)))).isPresent();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrainingPlan>> written = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(drafted).saveAll(written.capture());
        assertThat(written.getValue().get(0).getExercises()).extracting(TrainingPlanExercise::getCatalogLinkedBy)
                .containsExactly(CatalogLinkedBy.CHOICE, null);
    }

    /**
     * Il tracker: un esercizio aggiunto in palestra prende il collegamento del nome che gli si scrive, la seduta
     * copiata dalla scheda prende quello della scheda, e «Memorizza per prossime sedute» lo porta nella scheda.
     */
    @Test
    @DisplayName("la palestra: l'esercizio aggiunto, la seduta dalla scheda, e «Memorizza» nella scheda")
    void theGymKeepsTheLink() {
        UUID planId = UUID.randomUUID();
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        bench.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        bench.addSet(UUID.randomUUID(), "8", new BigDecimal("80"), (short) 90);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        WorkoutSessionService service = workouts(sessions, plans);

        assertThat(service.start(athlete, planId).sessionId()).isNotNull();
        ArgumentCaptor<WorkoutSession> started = ArgumentCaptor.forClass(WorkoutSession.class);
        org.mockito.Mockito.verify(sessions).save(started.capture());
        WorkoutSession session = started.getValue();
        assertThat(session.getExercises().get(0).getCatalogId()).as("copiato dalla scheda").isEqualTo(BENCH);

        when(sessions.findByIdAndUserId(session.getId(), athlete)).thenReturn(Optional.of(session));
        WorkoutExerciseLog added = session.addExercise(UUID.randomUUID(), null, TrainingPlanService.NEW_EXERCISE_NAME);
        added.addSet(UUID.randomUUID(), "10", new BigDecimal("50"), (short) 60);
        service.saveExercise(athlete, session.getId(), added.getId(), java.util.Map.of(), null,
                "Lat machine con presa larga", LAT);
        assertThat(added.getCatalogId()).as("un altro nome da quello scelto: libero").isNull();
        service.saveExercise(athlete, session.getId(), added.getId(), java.util.Map.of(), null,
                "Lat pulldown", null);
        assertThat(added.getCatalogId()).as("il sinonimo collega").isEqualTo(LAT);
        assertThat(added.getExerciseName()).as("e prende il nome standard").isEqualTo("Lat machine");

        added.getSets().get(0).toggle();
        service.keepInPlan(athlete, session.getId(), added.getId(), true);
        service.finish(athlete, session.getId());
        TrainingPlanExercise kept = plan.getExercises().get(1);
        assertThat(kept.getName()).isEqualTo("Lat machine");
        assertThat(kept.getCatalogId()).isEqualTo(LAT);
        // Il nome standard, con l'id della seduta: una scelta, come dalla lista.
        assertThat(kept.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.CHOICE);
    }

    /**
     * <b>Un nome che il catalogo riconosce prende il nome standard</b> (Luca, 05/10: <i>«se metto panca piana ma
     * abbiamo Panca Piana deve diventare nome standard»</i>, e <i>«i nomi devono essere case insensitive»</i>), nella
     * lingua dell'atleta. Un nome libero resta com'è scritto - <i>«se lo user non li ha collegati sono esercizi a
     * sé»</i>. Un nome lasciato com'era non si tocca: lo porta al nome standard la migrazione V140, una volta.
     */
    @Test
    @DisplayName("un nome riconosciuto, con qualunque maiuscola, diventa il nome standard; il libero resta")
    void aKnownNameBecomesTheStandardOne() {
        assertThat(LINKS.standardName("Panca piana", LINKS.of("Panca piana", null), athlete))
                .isEqualTo("Panca piana con bilanciere");
        assertThat(CatalogLinks.on(CATALOG, app.myono.model.SupportedLanguage.ENGLISH)
                .standardName("PANCA PIANA", LINKS.of("PANCA PIANA", null), athlete))
                .as("nella lingua dell'atleta").isEqualTo("Barbell bench press");
        assertThat(LINKS.standardName("Panca personal", CatalogLink.Link.NONE, athlete)).isEqualTo("Panca personal");

        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        UUID planId = UUID.randomUUID();
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spinta");
        TrainingPlanExercise free = plan.addExercise(UUID.randomUUID(), "Squat mio", null);
        TrainingPlanExercise chosen = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        chosen.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        TrainingPlanExercise mine = plan.addExercise(UUID.randomUUID(), "Panca personal", null);
        TrainingPlanExercise old = plan.addExercise(UUID.randomUUID(), "Lat pulldown", null);
        old.linkToCatalog(LAT, CatalogLinkedBy.ALIAS);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));

        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(row(free.getId(), "panca PIANA", null),
                row(chosen.getId(), "panca piana con BILANCIERE", null), row(mine.getId(), "Panca PERSONAL", null),
                row(old.getId(), "Lat pulldown", null))));
        assertThat(service(plans).saveAll(athlete, planId, form)).isEmpty();

        assertThat(free.getName()).isEqualTo("Panca piana con bilanciere");
        assertThat(free.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.ALIAS);
        assertThat(chosen.getName()).as("solo le maiuscole cambiate: torna il nome standard")
                .isEqualTo("Panca piana con bilanciere");
        assertThat(mine.getName()).as("un nome libero resta com'è scritto").isEqualTo("Panca PERSONAL");
        assertThat(mine.getCatalogId()).isNull();
        assertThat(old.getName()).as("lasciato com'era: non si tocca").isEqualTo("Lat pulldown");
    }

    private static PlanSaveForm.ExerciseRow row(UUID id, String name, String catalogId) {
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setId(id);
        row.setName(name);
        row.setCatalogId(catalogId);
        return row;
    }

    /**
     * «Modifica o integra questa scheda» (14/10): l'editor letto come una scheda proposta, con le regole della creazione -
     * il nome dell'esercizio, il carico con la virgola, il recupero in secondi, un rifiuto per quello che non si legge -, e
     * il carico scritto dall'atleta arriva sulla scheda creata dal builder. La chat no: Myono non propone carichi.
     */
    @Test
    @DisplayName("la scheda modificata nella proposta: letta con le regole della creazione, e il carico dell'atleta resta")
    void anEditedProposedCardKeepsTheAthletesLoad() {
        PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
        set.setReps("12");
        set.setWeightKg("8,5");
        set.setRestSeconds("60");
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setName("  Alzate laterali ai cavi ");
        row.setSets(List.of(set));
        PlanSaveForm.ExerciseRow empty = new PlanSaveForm.ExerciseRow();
        empty.setName(" ");
        PlanSaveForm form = new PlanSaveForm();
        form.setName("Spalle");
        form.setExercises(List.of(row, empty));

        TrainingPlanService.EditedCard edited = TrainingPlanService.editedCard(form);
        assertThat(edited.refused()).isFalse();
        assertThat(edited.name()).isEqualTo("Spalle");
        assertThat(edited.exercises()).singleElement().satisfies(exercise -> {
            assertThat(exercise.name()).isEqualTo("Alzate laterali ai cavi");
            assertThat(exercise.sets()).containsExactly(new ScannedSet("12", new java.math.BigDecimal("8.5"), (short) 60));
        });
        set.setWeightKg("5000");
        assertThat(TrainingPlanService.editedCard(form).errorKey()).isEqualTo("plan.refused.weight");
        set.setWeightKg(null);
        set.setRestSeconds("1,5");
        assertThat(TrainingPlanService.editedCard(form).errorKey()).isEqualTo("plan.refused.rest");
        assertThat(TrainingPlanService.editedCard(new PlanSaveForm()).errorKey()).isEqualTo("plan.refused.exerciseName");

        TrainingPlanRepository drafted = mock(TrainingPlanRepository.class);
        service(drafted).createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spalle", null,
                edited.exercises())));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrainingPlan>> written = ArgumentCaptor.forClass(List.class);
        org.mockito.Mockito.verify(drafted).saveAll(written.capture());
        assertThat(written.getValue().get(0).getExercises().get(0).getSets().get(0).getWeightKg())
                .as("il carico scritto dall'atleta").isEqualByComparingTo("8.5");
    }

    private static TrainingPlanService service(TrainingPlanRepository plans) {
        return new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                mock(ApplicationEventPublisher.class), LINKS, new GymCandidates(CATALOG), CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
    }

    private static WorkoutSessionService workouts(WorkoutSessionRepository sessions, TrainingPlanRepository plans) {
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.myono.dto.GymCoachReply.unavailable("gym.coach.unavailable"));
        return new WorkoutSessionService(sessions, plans, new IdGenerator(), coach, mock(InAppWorkoutHistory.class),
                TestClocks.utc(), transactions, new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), mock(HeavyLegs.class), mock(ApplicationEventPublisher.class), LINKS, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));
    }
}
