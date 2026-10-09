package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * Anche una seduta <b>programmata</b> porta al coach i suoi esercizi.
 *
 * <p>Quarta segnalazione della stessa frase, e la prima su un allenamento non ancora fatto:
 * <i>"non hai ancora completato l'allenamento di forza per la parte inferiore del corpo previsto per
 * oggi"</i>, su una scheda che si chiama "A-Forza" e che di gambe non parla. Le tre correzioni
 * precedenti riguardavano le sedute <b>svolte</b>, e {@link CoachSeesTheExercisesTest} le tiene
 * ferme; il programmato usciva da un'altra riga del prompt, che al modello dava lo sport e il nome
 * della scheda e nient'altro. Con quei due soli dati l'anatomia non poteva che essere inventata.
 *
 * <p>Eseguito, non letto. Due correzioni di questa classe sono gia' state spedite rotte con test
 * verdi che cercavano una riga nel sorgente: la riga c'era ed era sbagliata.
 */
class CoachReadsThePlannedScheduleTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 11);

    private TrainingPlanService plans;
    private DashboardCommentService service;

    @BeforeEach
    void setUp() {
        plans = mock(TrainingPlanService.class);
        service = new DashboardCommentService(
                mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                plans,
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class),
                mock(MemoryService.class, RETURNS_DEEP_STUBS),
                mock(AthleteClock.class, RETURNS_DEEP_STUBS),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(mock(app.hybrx.repository.LifestyleRepository.class)));
    }

    /** La seduta di oggi: palestra, nessun orario, e punta alla scheda "A-Forza". */
    private static PlannedSessionView todaysGymSession() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, TODAY, null,
                null, null, PLAN, "A-Forza", null, PlannedStatus.PLANNED, null, null);
    }

    /**
     * Una seduta di oggi gia' chiusa dall'allenamento che e' arrivato.
     *
     * <p>E' il caso del difetto: la palestra finita alle 14:01 e la camminata alle 15:04, con il
     * consiglio scritto alle 15:47 che diceva ancora <i>"oggi hai pianificato una sessione di forza
     * full body… dopo la sessione, fai la camminata di 2 km"</i>.
     */
    private static PlannedSessionView doneToday(SportType sport, java.math.BigDecimal actualKm) {
        return new PlannedSessionView(UUID.randomUUID(), sport, TODAY, null,
                new java.math.BigDecimal("2.0"), null, null, null, null,
                PlannedStatus.DONE, actualKm, null);
    }

    /**
     * <b>Segnalato così:</b> <i>"i consigli sono sempre indietro, non considera gli allenamenti che
     * ho fatto: aggiorna il consiglio nel momento in cui sincronizzo qualche attività ma non ne tiene
     * conto"</i>.
     *
     * <p>Il consiglio si riscriveva davvero. Quello che non arrivava era il <b>fatto</b>: questa riga
     * diceva giorno, ora, disciplina, chilometri, scheda e nota, e non diceva se la seduta fosse già
     * andata — quindi il modello leggeva un elenco di cose da fare e scriveva un elenco di cose da
     * fare.
     *
     * <p>È la stessa forma di un difetto già pagato: due blocchi che dicono cose diverse sulla stessa
     * giornata, e il modello crede a quello attaccato alla riga. La tabella della settimana diceva
     * già DONE su oggi; questo blocco, più specifico e più vicino, lasciava intendere il contrario.
     */
    @Test
    @DisplayName("una seduta gia' fatta lo dice, con il numero vero accanto a quello previsto")
    void aSessionAlreadyDoneSaysSo() {
        StringBuilder text = new StringBuilder();
        service.appendPlannedLine(text, doneToday(SportType.WALKING, new java.math.BigDecimal("1.5")),
                TODAY, Map.of());

        String line = text.toString();
        assertThat(line).contains("ALREADY DONE");
        assertThat(line)
                .as("il numero vero, cosi' il coach non deve ricavarlo dalla differenza di due"
                        + " blocchi lontani")
                // Con il punto e non la virgola: il prompt e' scritto in Locale.ROOT come tutto il
                // resto di questa classe - i numeri li legge un modello, non l'atleta.
                .contains("1.5 km");
        assertThat(line)
                .as("e l'ordine esplicito, perche' il blocco si chiama pur sempre «what is planned"
                        + " for today»")
                .contains("Do NOT tell them to go and do it");
    }

    @Test
    @DisplayName("una seduta ancora aperta lo dice altrettanto")
    void aSessionStillOpenSaysSo() {
        StringBuilder text = new StringBuilder();
        service.appendPlannedLine(text, todaysGymSession(), TODAY, Map.of());

        assertThat(text.toString()).contains("NOT DONE YET");
    }

    /**
     * Il ginocchio di Luca (10/10): le ripetute di sabato alleggerite da 8 a 6 km con il suo «Sì», e la carta della home
     * le diceva «4×1.000 m @ 4:38 · 1 km di riscaldamento» mentre il coach, sopra, scriveva «Non eseguire le ripetute».
     * La riga ora dice che la seduta e' gia' stata alleggerita d'accordo con l'atleta, da quanti km, e che e' quella da
     * fare: il coach non la cambia a parole.
     */
    @Test
    @DisplayName("una seduta alleggerita d'accordo con l'atleta lo dice, e il coach non la cambia a parole")
    void anEasedSessionIsTheAgreedOne() {
        PlannedSessionView eased = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new java.math.BigDecimal("6"), null, null, null, "Ripetute · 4×1.000 m @ 4:38 · rec 90″",
                PlannedStatus.PLANNED, null, null, null, null, null, new java.math.BigDecimal("8"), null);

        StringBuilder text = new StringBuilder();
        service.appendPlannedLine(text, eased, TODAY, Map.of());

        assertThat(text.toString()).contains("ALREADY LIGHTENED with the athlete's confirmation, from 8 km")
                .contains("never tell them to skip the intervals")
                .contains("above 5 out of 10");

        StringBuilder plain = new StringBuilder();
        service.appendPlannedLine(plain, todaysGymSession(), TODAY, Map.of());
        assertThat(plain.toString()).doesNotContain("LIGHTENED");
    }

    /** Saltata non è "in attesa": è una decisione già presa, e va detta come tale. */
    @Test
    @DisplayName("una seduta saltata non sta aspettando di essere fatta")
    void aSkippedSessionIsNotWaiting() {
        PlannedSessionView skipped = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING,
                TODAY, null, null, null, null, null, null, PlannedStatus.SKIPPED, null, null);

        StringBuilder text = new StringBuilder();
        service.appendPlannedLine(text, skipped, TODAY, Map.of());

        assertThat(text.toString())
                .contains("SKIPPED")
                .contains("not waiting to be done");
    }

    /** Full body per costruzione: uno squat, una panca e dei dorsali. */
    private void aFullBodyScheduleOnFile() {
        when(plans.find(ATHLETE, PLAN)).thenReturn(Optional.of(new TrainingPlanView(
                PLAN, "A-Forza", null,
                List.of(new PlanExerciseView(UUID.randomUUID(), "Squat", null, List.of(), null),
                        new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of(), null),
                        new PlanExerciseView(UUID.randomUUID(), "Trazioni", null, List.of(), null)),
                0)));
    }

    @Test
    @DisplayName("gli esercizi della scheda programmata arrivano nel prompt")
    void thePlannedScheduleCarriesItsExercises() {
        aFullBodyScheduleOnFile();
        PlannedSessionView today = todaysGymSession();

        Map<UUID, DashboardCommentService.ScheduleText> contents = service.scheduleContents(ATHLETE, List.of(today));
        StringBuilder text = new StringBuilder();
        service.appendPlannedLine(text, today, TODAY, contents);

        assertThat(text.toString())
                .as("cio' che il coach deve leggere al posto del nome della scheda")
                .contains("Squat")
                .contains("Panca piana")
                .contains("Trazioni");
    }

    @Test
    @DisplayName("una scheda di cui non si sa niente lo dice, invece di tacere")
    void anUnknownScheduleSaysSo() {
        when(plans.find(any(), any())).thenReturn(Optional.empty());
        PlannedSessionView today = todaysGymSession();

        StringBuilder text = new StringBuilder();
        service.appendPlannedLine(text, today, TODAY,
                service.scheduleContents(ATHLETE, List.of(today)));

        assertThat(text.toString())
                .as("il silenzio lascerebbe il modello con il solo nome, che e' da dove parte"
                        + " l'invenzione")
                .contains("NOT on file");
    }

    /**
     * <b>Una seduta accorciata non e' la sua scheda intera</b> (DA-FARE §37 L5): il dolore ha portato il lungo da 16 a
     * 10 km, e il prompt diceva insieme «10 km» e i blocchi da 16. Due numeri, e il modello sceglieva quello sbagliato.
     */
    @Test
    @DisplayName("una seduta piu' corta della sua scheda a blocchi lo dice, e la scheda intera non si rimette")
    void aShortenedSessionIsNotTheWholeSchedule() {
        when(plans.find(ATHLETE, PLAN)).thenReturn(Optional.of(new app.hybrx.dto.TrainingPlanView(PLAN, "Lungo",
                null, List.of(), 0, SportType.RUNNING, List.of(app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(),
                        app.hybrx.model.TrainingPlanBlock.Kind.WORK, 1, 16000, null, "6:00/km", null, null)))));
        PlannedSessionView eased = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new java.math.BigDecimal("10.0"), null, PLAN, "Lungo", null, PlannedStatus.PLANNED, null, null);
        PlannedSessionView whole = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, TODAY, null,
                new java.math.BigDecimal("16.0"), null, PLAN, "Lungo", null, PlannedStatus.PLANNED, null, null);

        StringBuilder shorter = new StringBuilder();
        service.appendPlannedLine(shorter, eased, TODAY, service.scheduleContents(ATHLETE, List.of(eased)));
        StringBuilder same = new StringBuilder();
        service.appendPlannedLine(same, whole, TODAY, service.scheduleContents(ATHLETE, List.of(whole)));

        assertThat(shorter.toString()).contains("made of these blocks").contains("THIS SESSION IS SHORTER")
                .contains("about 96 min. THIS SESSION IS SHORTER than its schedule (10 km instead of");
        assertThat(same.toString()).doesNotContain("SHORTER");
    }

    /**
     * La stessa scheda in piu' giorni si legge una volta sola.
     *
     * <p>Non e' un'ottimizzazione gratuita: il programmato puo' essere una decina di righe e una
     * lettura per riga sarebbe una decina di query per dire tre volte la stessa cosa.
     */
    @Test
    @DisplayName("una lettura per scheda, non una per riga")
    void oneLookupPerSchedule() {
        aFullBodyScheduleOnFile();
        List<PlannedSessionView> week =
                List.of(todaysGymSession(), todaysGymSession(), todaysGymSession());

        assertThat(service.scheduleContents(ATHLETE, week)).hasSize(1);
        org.mockito.Mockito.verify(plans, org.mockito.Mockito.times(1)).find(ATHLETE, PLAN);
    }
}
