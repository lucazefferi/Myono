package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteNow;
import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.PlannedSession;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Il programma atterra sull'agenda, e ci si può atterrare due volte.
 *
 * <p><b>Chiesto così:</b> <i>"Manca un comando per salvare e caricare il piano di allenamento."</i>
 * Fino a qui le dodici settimane erano un conto e restavano un conto.
 *
 * <p>La proprietà che ha deciso la forma non è «scrive le sedute» — quella si vede — è <b>si può
 * premere due volte</b>. Dopo un «troppo» o una gara spostata il programma è un altro, e risalvarlo
 * deve sostituire invece di aggiungere: senza, la seconda pressione lascia l'agenda doppia e nessun
 * modo di distinguere le righe vecchie dalle nuove. È il difetto che un test funziona a trovare e
 * un'occhiata no, perché la prima pressione è sempre giusta.
 *
 * <p>Dal 03/10 il blocco si scrive da solo quando nasce, e la scrittura sta in {@link PlanCalendar} con quella di
 * ogni altro piano; «Metti in calendario» la ripete ({@link PlanCalendar#writeTheBlock}). Le proprietà sono le
 * stesse, e la nota dice anche cosa fare (il catalogo {@code planWorkout.*}).
 */
class TheProgrammeLandsOnTheCalendarTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 14);

    private final MacroCycleRepository cycles = mock(MacroCycleRepository.class);
    private final PlannedSessionRepository agenda = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final org.springframework.context.MessageSource words =
            mock(org.springframework.context.MessageSource.class);

    private MacroCycle open() {
        return open(12);
    }

    private MacroCycle open(int weeks) {
        MacroCycle cycle = new MacroCycle(ATHLETE, RaceGoal.MARATHON, TODAY,
                TODAY.plusWeeks(weeks - 1).plusDays(6));
        cycle.startFrom((short) 5, null, new BigDecimal("40"), (short) 270);
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(Optional.of(cycle));
        when(cycles.findByIdAndUserId(cycle.getId(), ATHLETE)).thenReturn(Optional.of(cycle));
        when(clock.now(ATHLETE)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> call.getArgument(0) + " · " + java.util.Arrays.toString(
                        (Object[]) call.getArgument(1)));
        return cycle;
    }

    private PlanCalendar service() {
        return calendar(true, mock(PlannedSessionService.class));
    }

    /** Le discipline dell'atleta: nessuna, finché una prova non ne dichiara. */
    private final UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);

    private PlanCalendar calendar(boolean on, PlannedSessionService theAgenda) {
        return new PlanCalendar(cycles, new MacroCycleService(cycles, clock, on), agenda, theAgenda,
                disciplines, mock(app.myono.repository.MacroCycleDayRepository.class),
                mock(TrainingPlanService.class), clock, words, mock(SessionLoads.class), mock(app.myono.repository.UserAccountRepository.class),
                mock(app.myono.repository.MacroCycleCardRepository.class), mock(PlanTests.class));
    }

    /**
     * Ingresso di S-079: il programma salvato riscrive anche oggi, e se la seduta di oggi era già
     * fatta la riga nuova lo deve sapere. Qui si guarda che la chiusura parta, con il servizio
     * dell'agenda al posto suo; cosa chiude lo prova {@code AWorkoutAlreadyDoneClosesTheSessionTest}.
     */
    @Test
    @DisplayName("salvato il programma, la seduta di oggi già fatta si chiude")
    void todayIsClosedIfAlreadyDone() {
        open();
        PlannedSessionService theAgenda = mock(PlannedSessionService.class);

        calendar(true, theAgenda).writeTheBlock(ATHLETE, Locale.ITALIAN);

        verify(theAgenda).closeIfAlreadyDone(ATHLETE, TODAY);
    }

    @SuppressWarnings("unchecked")
    private List<PlannedSession> written() {
        ArgumentCaptor<Iterable<PlannedSession>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(agenda, org.mockito.Mockito.atLeastOnce()).saveAll(saved.capture());
        List<PlannedSession> all = new ArrayList<>();
        saved.getValue().forEach(all::add);
        return all;
    }

    @Test
    @DisplayName("scrive una seduta per ogni giornata che ne ha una, e nessuna per i riposi")
    void itWritesOneSessionPerTrainingDay() {
        open();
        PlanCalendar service = service();

        int count = service.writeTheBlock(ATHLETE, Locale.ITALIAN).written();

        assertThat(count).as("dodici settimane da cinque sedute, meno la settimana di gara")
                .isBetween(40, 70);
        List<PlannedSession> sessions = written();
        assertThat(sessions).hasSize(count);
        assertThat(sessions).allSatisfy(one -> {
            // Il campo e non un getter: l'applicazione non lo legge mai dall'entita' (le query
            // filtrano per atleta), e un getter tenuto vivo solo da questa riga era codice morto.
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(one, "userId"))
                    .isEqualTo(ATHLETE);
            assertThat(one.getSport()).isNotNull();
            assertThat(one.getPlannedOn()).isNotNull().isAfterOrEqualTo(TODAY);
        });
    }

    /**
     * Dal 13/11 lo scheletro sta sui giorni «no» del piano, e solo su loro (Luca: <i>«le regole sui giorni in cui non mettere
     * allenamenti li prende dalla fase di creazione allenamenti»</i>). Dal 31/10 (F2, DA-FARE §49) vi si aggiungevano i riposi
     * della settimana tipo di «Stile di vita e orari»: la settimana tipo non c'è più, e un giorno tolto in «Riorganizza» vale
     * per la sua settimana sola. Il calendario non legge più i giorni toccati: non ha nemmeno chi glieli dia.
     */
    @Test
    @DisplayName("lo scheletro sta fuori dai giorni «no» del piano, in tutte le sue settimane")
    void theSkeletonKeepsOffThePlansNoDays() {
        open().setUnavailableDays("FRIDAY,MONDAY");

        service().writeTheBlock(ATHLETE, Locale.ITALIAN);

        assertThat(written()).as("nessuna seduta il lunedì o il venerdì, i giorni «no»").isNotEmpty()
                .noneMatch(one -> one.getPlannedOn().getDayOfWeek() == java.time.DayOfWeek.MONDAY
                        || one.getPlannedOn().getDayOfWeek() == java.time.DayOfWeek.FRIDAY);
    }

    /**
     * Chi ha detto il tempo di Hyrox ma non il passo di corsa (24/11, DA-FARE §108 lotto 4): il piano prende il chilometro
     * secco dal tempo, come le schede del catalogo ({@code ScheduleTemplates.flatPaceOf}). Prima era il ripiego di 5:00, e
     * la corsa facile del piano e quella della scheda dello stesso atleta dicevano due passi diversi.
     */
    @Test
    @DisplayName("il chilometro secco del piano: quello detto, o dal tempo di Hyrox, o il ripiego")
    void theFlatPaceOfThePlan() {
        MacroCycle plan = open();
        assertThat(service().specOf(ATHLETE, plan, TODAY, java.util.Set.of()).flatPace())
                .as("il passo scritto nel modulo del piano vince su tutto").isEqualTo(270);
        // Senza un passo nel modulo decide quello che l'atleta ha dichiarato.
        plan.startFrom((short) 5, null, new BigDecimal("40"), null);
        assertThat(service().specOf(ATHLETE, plan, TODAY, java.util.Set.of()).flatPace()).as("niente di detto").isEqualTo(300);

        app.myono.dto.AthleteDiscipline.Level hyrox =
                new app.myono.dto.AthleteDiscipline.Level(2, null, null, null, null, null, 4320, null, null);
        org.mockito.Mockito.when(disciplines.findFor(ATHLETE)).thenReturn(java.util.List.of(
                new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.HYROX, null, 3, hyrox)));
        assertThat(service().specOf(ATHLETE, plan, TODAY, java.util.Set.of()).flatPace())
                .as("1:12:00 di Hyrox: 4:30 in gara, 3:50 secco").isEqualTo(230);

        app.myono.dto.AthleteDiscipline.Level running =
                new app.myono.dto.AthleteDiscipline.Level(2, 255, null, null, null, null, null, null, null);
        org.mockito.Mockito.when(disciplines.findFor(ATHLETE)).thenReturn(java.util.List.of(
                new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.HYROX, null, 3, hyrox),
                new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.RUNNING, null, 3, running)));
        assertThat(service().specOf(ATHLETE, plan, TODAY, java.util.Set.of()).flatPace())
                .as("il passo detto per la corsa vince").isEqualTo(255);
    }

    @Test
    @DisplayName("anche un piano di PlanWriter legge i giorni «no» del piano, e nient'altro")
    void theOtherPlansReadThePlansNoDays() {
        MacroCycle plan = open();
        assertThat(service().specOf(ATHLETE, plan, TODAY, java.util.Set.of()).unavailable()).isEmpty();

        plan.setUnavailableDays("FRIDAY,MONDAY");
        assertThat(service().specOf(ATHLETE, plan, TODAY, java.util.Set.of()).unavailable())
                .containsExactlyInAnyOrder(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.FRIDAY);
    }

    /**
     * Un piano di più discipline (31/10, DA-FARE §55) scrive le sedute di ognuna, mai nei giorni «no», e il perché del giorno
     * in coda alla nota: in testa diventava il titolo della riga del piano, che legge fino al primo « · ».
     */
    @Test
    @DisplayName("un piano di più discipline: corsa, palestra e nuoto in calendario, mai nel fine settimana, il perché in coda")
    void aMixedPlanLandsWithItsWhy() {
        MacroCycle plan = new MacroCycle(ATHLETE, null, TODAY, TODAY.plusWeeks(4).minusDays(1));
        plan.startFrom((short) 5, null, new BigDecimal("25"), (short) 330);
        plan.describe(java.util.Set.of(app.myono.model.PlanPurpose.IMPROVE_SPORT), "Tre sport", SportType.RUNNING, null);
        plan.setUnavailableDays("SATURDAY,SUNDAY");
        plan.setDisciplineMix(app.myono.dto.DisciplineMix.read("RUNNING:2,STRENGTH:1,SWIMMING:1"));
        when(cycles.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> "[" + call.getArgument(0) + "]");

        service().write(ATHLETE, plan.getId(), Locale.ITALIAN);

        List<PlannedSession> sessions = written();
        assertThat(sessions).extracting(PlannedSession::getSport)
                .contains(SportType.RUNNING, SportType.STRENGTH, SportType.SWIMMING);
        assertThat(sessions).noneMatch(one -> one.getPlannedOn().getDayOfWeek() == java.time.DayOfWeek.SATURDAY
                || one.getPlannedOn().getDayOfWeek() == java.time.DayOfWeek.SUNDAY);
        assertThat(sessions).filteredOn(one -> one.getNote().contains("[mixedPlan.why."))
                .isNotEmpty()
                .allSatisfy(one -> assertThat(one.getNote()).startsWith("[planWorkout."));
    }

    /**
     * La gara è già sul calendario come evento: scriverla anche come seduta vorrebbe dire due righe
     * per lo stesso giorno, e la seconda cancellabile senza che la gara sparisca — cioè una riga che
     * dice il falso.
     */
    @Test
    @DisplayName("la palestra messa in calendario senza un piano occupa il suo giorno: la corsa non ci va sopra")
    void theGymWithoutAPlanTakesItsDay() {
        // Luca, 30/10: «Ho creato due piani di allenamento separati, uno per corsa e uno per palestra [...] eppure me li ha
        // organizzati con corsa e palestra negli stessi giorni». Le schede della creazione guidata vanno in calendario senza
        // un piano (fino al 31/10; da allora con un piano di schede), e il piano di corsa saltava solo i giorni di un altro piano: martedì e giovedì doppi.
        open();
        List<PlannedSession> gyms = new ArrayList<>();
        for (LocalDate day = TODAY.plusDays(1); day.isBefore(TODAY.plusWeeks(12)); day = day.plusDays(1)) {
            if (day.getDayOfWeek() == java.time.DayOfWeek.TUESDAY || day.getDayOfWeek() == java.time.DayOfWeek.THURSDAY) {
                PlannedSession gym = new PlannedSession(ATHLETE);
                gym.describe(app.myono.model.SportType.STRENGTH, day, null, null, (short) 60, UUID.randomUUID(), null);
                gyms.add(gym);
            }
        }
        when(agenda.between(any(), any(), any())).thenReturn(gyms);

        service().writeTheBlock(ATHLETE, Locale.ITALIAN);

        java.util.Set<LocalDate> gymDays = gyms.stream().map(PlannedSession::getPlannedOn)
                .collect(java.util.stream.Collectors.toSet());
        assertThat(written()).as("nessuna seduta del piano sul giorno della palestra")
                .noneMatch(one -> gymDays.contains(one.getPlannedOn()));
    }

    @Test
    @DisplayName("la gara non diventa una seduta: sul calendario c'è già")
    void theRaceIsNotWrittenTwice() {
        MacroCycle cycle = open();
        service().writeTheBlock(ATHLETE, Locale.ITALIAN).written();

        assertThat(written())
                .as("nessuna riga il giorno della gara")
                .noneMatch(one -> one.getPlannedOn().equals(cycle.getRaceOn()));
    }

    /** Il requisito che ha deciso la forma di tutto il resto. */
    @Test
    @DisplayName("risalvare sostituisce: toglie quelle che aveva scritto prima")
    void savingAgainReplacesInsteadOfAdding() {
        MacroCycle cycle = open();
        PlanCalendar service = service();

        service.writeTheBlock(ATHLETE, Locale.ITALIAN).written();

        // La seconda volta trova le sue e le toglie, invece di affiancarle.
        List<PlannedSession> alreadyThere = new ArrayList<>(written());
        when(agenda.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(
                ATHLETE, cycle.getId(), TODAY)).thenReturn(alreadyThere);

        service.writeTheBlock(ATHLETE, Locale.ITALIAN).written();

        verify(agenda).deleteAll(alreadyThere);
        assertThat(alreadyThere)
                .as("e sono proprio le sue: ognuna porta l'id del blocco che l'ha scritta")
                .allSatisfy(one -> assertThat(one.getMacroCycleId()).isEqualTo(cycle.getId()));
    }

    /**
     * Una seduta scritta a mano, o accettata dalla proposta del coach, non viene da nessun blocco e
     * non deve sparire quando un blocco si riscrive. È la ragione per cui l'origine è un id e non un
     * flag.
     */
    @Test
    @DisplayName("tocca solo le sue, e solo da oggi in avanti")
    void itOnlyTouchesItsOwn() {
        MacroCycle cycle = open();
        service().writeTheBlock(ATHLETE, Locale.ITALIAN).written();

        verify(agenda).findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(
                eq(ATHLETE), eq(cycle.getId()), eq(TODAY));
    }

    @Test
    @DisplayName("quello che la riga non può contenere finisce nella nota")
    void whatTheRowCannotHoldGoesInTheNote() {
        open();
        service().writeTheBlock(ATHLETE, Locale.ITALIAN).written();

        assertThat(written())
                .as("ogni seduta dice cos'è, anche quando la riga ha solo sport e chilometri: dal catalogo")
                .allSatisfy(one -> assertThat(one.getNote()).startsWith("planWorkout."))
                .as("e la nota sta nei trecento caratteri della colonna")
                .allSatisfy(one -> assertThat(one.getNote().length()).isLessThanOrEqualTo(300));

        assertThat(written())
                .filteredOn(one -> one.getSport() == SportType.STRENGTH)
                .as("la sala pesi porta i minuti, non i chilometri")
                .allSatisfy(one -> {
                    assertThat(one.getDurationMin()).isNotNull();
                    assertThat(one.getDistanceKm()).isNull();
                });
    }

    @Test
    @DisplayName("senza un blocco aperto non scrive niente")
    void withoutACycleItWritesNothing() {
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE)).thenReturn(Optional.empty());

        assertThat(service().writeTheBlock(ATHLETE, Locale.ITALIAN).written()).isZero();
        verify(agenda, org.mockito.Mockito.never()).saveAll(any());
    }

    @Test
    @DisplayName("a generatore spento nemmeno")
    void offMeansNothingIsWritten() {
        open();
        var off = calendar(false, mock(PlannedSessionService.class));

        assertThat(off.writeTheBlock(ATHLETE, Locale.ITALIAN).written()).isZero();
        verify(agenda, org.mockito.Mockito.never()).saveAll(any());
    }

    // ---------- «Ripianificare il resto del blocco» (fase B2 della settimana adattiva, §3.8) ----------

    private static BigDecimal kmOfTheWeek(List<PlannedSession> sessions, LocalDate monday) {
        return sessions.stream().filter(one -> !one.getPlannedOn().isBefore(monday)
                        && one.getPlannedOn().isBefore(monday.plusWeeks(1)) && one.getDistanceKm() != null)
                .map(PlannedSession::getDistanceKm).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    @DisplayName("ripianificare dall'ottava settimana di venti: il carico riparte da quello iniziale, picco e scarico non salgono")
    void replanningStartsTheBlockAgain() {
        MacroCycle cycle = open(20);
        LocalDate eighth = TODAY.plusWeeks(8);
        service().writeTheBlock(ATHLETE, Locale.ITALIAN);
        List<PlannedSession> was = written();

        assertThat(service().replanFrom(ATHLETE, cycle.getId(), eighth, Locale.ITALIAN).written()).isPositive();

        List<PlannedSession> again = written();
        assertThat(again).allSatisfy(one -> assertThat(one.getPlannedOn()).isAfterOrEqualTo(eighth));
        assertThat(kmOfTheWeek(again, eighth)).as("51 km diventano 40, quelli della prima settimana")
                .isEqualByComparingTo(kmOfTheWeek(was, TODAY)).isLessThan(kmOfTheWeek(was, eighth));
        // Since 20/12 a week grows 10% at most (ProgrammeWriter.GROWTH): from the first week's load the peak is not
        // reached in one jump, so the peak is never above what it was, and the taper stays below it.
        BigDecimal peak = BigDecimal.ZERO;
        BigDecimal peakWas = BigDecimal.ZERO;
        for (int week = 14; week < 17; week++) {
            peak = peak.max(kmOfTheWeek(again, TODAY.plusWeeks(week)));
            peakWas = peakWas.max(kmOfTheWeek(was, TODAY.plusWeeks(week)));
        }
        assertThat(peak).as("il picco").isLessThanOrEqualTo(peakWas);
        assertThat(kmOfTheWeek(again, TODAY.plusWeeks(18))).as("lo scarico sotto il picco").isLessThan(peak);
        assertThat(cycle.periodisedFrom()).isEqualTo(eighth);
        assertThat(cycle.getStartedOn()).as("il piano è nato lo stesso giorno").isEqualTo(TODAY);
        verify(agenda).findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(ATHLETE, cycle.getId(), eighth);
    }

    private PlannedSession aMissedLongRun(MacroCycle cycle, LocalDate day) {
        PlannedSession one = new PlannedSession(ATHLETE);
        one.describe(SportType.RUNNING, day, null, new BigDecimal("16"), (short) 100, null, null);
        one.classify(app.myono.model.SessionKind.LONG_RUN);
        one.writtenBy(cycle.getId());
        one.skip();
        return one;
    }

    @Test
    @DisplayName("si propone solo con un'altra settimana persa, un piano del generatore acceso e la gara non troppo vicina")
    void replanOnlyWhenItMeansSomething() {
        MacroCycle cycle = open(20);
        LocalDate monday = TODAY.plusWeeks(7);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), monday, LocalTime.of(9, 0)));

        when(agenda.between(any(), any(), any())).thenReturn(List.of());
        assertThat(service().canReplan(ATHLETE, cycle.getId(), monday)).as("nessun'altra settimana persa").isFalse();

        when(agenda.between(ATHLETE, monday.minusWeeks(3), monday.minusDays(1)))
                .thenReturn(List.of(aMissedLongRun(cycle, monday.minusDays(2))));
        assertThat(service().canReplan(ATHLETE, cycle.getId(), monday)).isTrue();
        assertThat(calendar(false, mock(PlannedSessionService.class)).canReplan(ATHLETE, cycle.getId(), monday))
                .as("a generatore spento").isFalse();

        LocalDate late = TODAY.plusWeeks(10);
        when(agenda.between(ATHLETE, late.minusWeeks(3), late.minusDays(1)))
                .thenReturn(List.of(aMissedLongRun(cycle, late.minusDays(2))));
        assertThat(service().canReplan(ATHLETE, cycle.getId(), late))
                .as("da qui il blocco riscritto avrebbe lo scarico più corto").isFalse();
    }

    private PlanTests tests = mock(PlanTests.class);

    private final PlannedSessionService planned = mock(PlannedSessionService.class);

    private PlanCalendar withTests() {
        return new PlanCalendar(cycles, new MacroCycleService(cycles, clock, true), agenda, planned,
                mock(UserDisciplineRepository.class), mock(app.myono.repository.MacroCycleDayRepository.class),
                mock(TrainingPlanService.class), clock, words, mock(SessionLoads.class),
                mock(app.myono.repository.UserAccountRepository.class),
                mock(app.myono.repository.MacroCycleCardRepository.class), tests);
    }

    private List<PlannedSession> firstWeek() {
        return written().stream().filter(one -> one.getPlannedOn().isBefore(TODAY.plusWeeks(1)))
                .sorted(java.util.Comparator.comparing(PlannedSession::getPlannedOn)).toList();
    }

    @Test
    @DisplayName("un blocco verso la maratona comincia con il test dei 5 km, ed e' una data «Test»")
    void aRaceBlockOpensWithItsTest() {
        open();
        withTests().writeTheBlock(ATHLETE, Locale.ITALIAN);

        List<PlannedSession> week = firstWeek();
        assertThat(week.get(0).getNote()).startsWith("planWorkout.run_test");
        assertThat(week).filteredOn(one -> one.getSessionKind() == app.myono.model.SessionKind.QUALITY)
                .as("il test e' la seduta dura della settimana").hasSize(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PlanTests.Test>> marked = ArgumentCaptor.forClass(List.class);
        verify(tests).mark(any(), any(), any(), marked.capture(), any(), any());
        assertThat(marked.getValue()).extracting(PlanTests.Test::workout).containsExactly(PlanWriter.Workout.RUN_TEST);
        assertThat(marked.getValue().get(0).day()).isEqualTo(week.get(0).getPlannedOn());
    }

    @Test
    @DisplayName("un blocco Hyrox comincia con il circuito di riferimento, e la seduta dura prende il giorno della prima")
    void aHyroxBlockOpensWithItsTest() {
        MacroCycle cycle = open();
        org.springframework.test.util.ReflectionTestUtils.setField(cycle, "goal", RaceGoal.HYROX);
        withTests().writeTheBlock(ATHLETE, Locale.ITALIAN);

        List<PlannedSession> week = firstWeek();
        assertThat(week.get(0).getNote()).startsWith("planWorkout.hyb_test");
        assertThat(week.get(0).getSport()).isEqualTo(app.myono.model.SportType.HYROX);
        assertThat(week).filteredOn(one -> one.getSessionKind() == app.myono.model.SessionKind.STRENGTH)
                .as("la forza della prima seduta non si perde: va nel giorno della corsa compromessa").hasSize(2);
        assertThat(week).filteredOn(one -> one.getSessionKind() == app.myono.model.SessionKind.COMPROMISED).isEmpty();
    }

    @Test
    @DisplayName("riscritto dopo il test, il blocco non lo rimette nella stessa settimana")
    void aRaceBlockDoesNotTestTwice() {
        open();
        when(tests.behind(any(), any(), any())).thenReturn(
                java.util.Map.of(app.myono.model.SportType.RUNNING, java.util.Set.of(TODAY)));
        withTests().writeTheBlock(ATHLETE, Locale.ITALIAN);

        assertThat(firstWeek()).noneMatch(one -> one.getNote() != null && one.getNote().startsWith("planWorkout.run_test"));
    }

    @Test
    @DisplayName("un test della disciplina negli ultimi due mesi, anche di un altro piano, e il piano nuovo non comincia con un altro")
    void aRecentTestIsNotRepeated() {
        // Luca, 07/11: «Se c'è un test già fatto negli ultimi 2 mesi, non deve rimettere i test, ma deve partire da quello».
        open();
        when(tests.recentlyDone(any(), any())).thenReturn(java.util.Set.of(app.myono.model.SportType.RUNNING));
        withTests().writeTheBlock(ATHLETE, Locale.ITALIAN);

        assertThat(firstWeek()).noneMatch(one -> one.getNote() != null && one.getNote().startsWith("planWorkout.run_test"));
        verify(tests).recentlyDone(ATHLETE, TODAY);
    }

    @Test
    @DisplayName("un test del piano sostituito: il piano si riscrive da oggi senza, e al suo posto c'è la seduta normale")
    void aTestBecomesTheSessionThePlanWouldHaveWritten() {
        // Luca, 07/11: «sostituisci le sedute previste [...] con delle sedute di allenamento classico di forza e corsa».
        MacroCycle cycle = open();
        java.util.UUID test = java.util.UUID.randomUUID();
        when(tests.replaceable(ATHLETE, test, TODAY)).thenReturn(Optional.of(
                new PlanTests.Replaceable(test, TODAY, app.myono.model.SportType.RUNNING, cycle.getId())));

        assertThat(withTests().replaceTests(ATHLETE, List.of(test), Locale.ITALIAN)).isEqualTo(1);
        assertThat(firstWeek()).as("la prima settimana senza il test").isNotEmpty()
                .noneMatch(one -> one.getNote() != null && one.getNote().startsWith("planWorkout.run_test"));
        verify(tests, org.mockito.Mockito.never()).forget(any(), any());
    }

    @Test
    @DisplayName("un test segnato a mano sostituito: la data se ne va, e nel suo giorno entra una seduta della stessa disciplina")
    void aMarkedTestBecomesASession() {
        java.util.UUID test = java.util.UUID.randomUUID();
        LocalDate monday = TODAY.plusDays(2);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(tests.replaceable(ATHLETE, test, TODAY)).thenReturn(Optional.of(
                new PlanTests.Replaceable(test, monday, app.myono.model.SportType.STRENGTH, null)));

        assertThat(withTests().replaceTests(ATHLETE, List.of(test), Locale.ITALIAN)).isEqualTo(1);
        verify(tests).forget(ATHLETE, test);
        verify(planned).adopt(ATHLETE, app.myono.model.SportType.STRENGTH, monday, null, null, null, null);
    }

    @Test
    @DisplayName("tutti o nessuno: un test fatto o passato fra quelli chiesti, e non si sostituisce niente")
    void allOrNothing() {
        java.util.UUID good = java.util.UUID.randomUUID();
        java.util.UUID gone = java.util.UUID.randomUUID();
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(tests.replaceable(ATHLETE, good, TODAY)).thenReturn(Optional.of(
                new PlanTests.Replaceable(good, TODAY.plusDays(2), app.myono.model.SportType.STRENGTH, null)));

        assertThat(withTests().replaceTests(ATHLETE, List.of(good, gone), Locale.ITALIAN)).isZero();
        verify(tests, org.mockito.Mockito.never()).forget(any(), any());
        verify(planned, org.mockito.Mockito.never()).adopt(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("«Applica» dopo un test: il blocco prende il passo nuovo, e le sedute riscritte corrono con lui")
    void aTestRecalibratesTheBlock() {
        MacroCycle cycle = open();
        withTests().recalibrate(ATHLETE, cycle.getId(), 255, Locale.ITALIAN);

        assertThat(cycle.getBaselinePaceSecPerKm()).isEqualTo((short) 255);
        assertThat(written()).isNotEmpty();
    }
}

