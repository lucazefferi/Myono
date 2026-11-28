package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BoxAdvice;
import app.myono.dto.DashboardSummary;
import app.myono.dto.TrainingPlanView;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Deleting a gym schedule makes the advice about it out of date.
 *
 * <p>Reported from a screenshot: the schedules card was telling the athlete to follow a programme
 * called "Lucrezia", which he had deleted. Nothing was going to take that sentence down. Advice is
 * rewritten when its fingerprint moves, the fingerprint was made of the week's figures, readiness,
 * the plan counters and the newest activity — and deleting a schedule moves none of those. The card
 * was, correctly by its own rules, perfectly fresh and completely wrong.
 *
 * <p>What this pins is the rule rather than the symptom: <b>a box's fingerprint must cover the facts
 * its prompt was built from.</b> The schedules block states a count and then names a few schedules
 * with their sizes, so all of that is in the fingerprint, and each of the ways it can change is
 * asserted separately below — a rename, an edit, a deletion.
 *
 * <p>And the other half, which is what makes this affordable: the same change must leave every other
 * card alone. A gym programme renamed is not a reason to spend a completion rewriting the advice
 * about what the athlete ate.
 */
class ScheduleFingerprintTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 9);
    /** L'istante unico che il servizio riceve in queste prove. */
    private static final app.myono.dto.AthleteNow NOW =
            new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY, java.time.LocalTime.NOON);

    private DashboardCommentRepository comments;
    private TrainingPlanService plans;
    /** The shared figures, handed to needingAdvice the way the dashboard hands it its own. */
    private DashboardSummary summary;
    private DashboardCommentService service;
    /** Le sedute di oggi e di domani lette per intero (13/11): un finto, che la prova sul blocco accende. */
    private final ScheduledSessions scheduled = mock(ScheduledSessions.class);
    /** La chat: se il buongiorno di oggi c'è già (27/11), per il consiglio in testa. Un finto, falso se non lo si accende. */
    private final ChatHistoryService chats = mock(ChatHistoryService.class);
    /** L'orologio dell'atleta: la prova sul giorno lo sposta alla sera e al giorno dopo. */
    private AthleteClock clock;

    @BeforeEach
    void setUp() {
        comments = mock(DashboardCommentRepository.class);
        plans = mock(TrainingPlanService.class);

        clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneId.of("UTC"));
        when(clock.dayOfEating(any(ZoneId.class))).thenReturn(TODAY);
        // L'istante unico che ogni prompt riceve adesso. Mezzogiorno: prima delle tre di notte il
        // giorno di alimentazione sarebbe quello prima, e queste prove non parlano di quel confine.
        when(clock.now(any(UUID.class))).thenReturn(NOW);

        DashboardService dashboard = mock(DashboardService.class);
        summary = mock(DashboardSummary.class);
        // The shared figures never move in this test. Anything that changes is a schedule, which is
        // the whole question: does a fingerprint made only of these figures notice?
        when(summary.factsFingerprint()).thenReturn("42p-aaaaaaaaaaaaaaaaaaaaaaaa");
        when(dashboard.summaryFor(any(UUID.class))).thenReturn(summary);

        // The athlete has nothing dated, which is what the real service returns as "none". Stubbed
        // because a mock answers null for a String, and the fingerprint is hashed - a null there
        // fails inside the digest rather than where the test could explain it.
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.agenda(any(UUID.class))).thenReturn(new app.myono.service.PlannedSessionService.Agenda("none", java.util.List.of()));

        service = new DashboardCommentService(
                comments,
                mock(OneShotCoach.class),
                dashboard,
                mock(NutritionService.class),
                mock(DailyEnergyService.class),
                plans,
                mock(WorkoutSessionService.class),
                mock(UserGoalRepository.class),
                mock(MemoryService.class),
                clock,
                mock(UserService.class),
                mock(TrainingHistoryService.class),
                mock(NextWorkoutService.class),
                planned, mock(WeightLogService.class),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))),
                scheduled, chats);
        // Oggi e domani niente: l'impronta di prima, e le prove sotto restano quelle di sempre.
        when(scheduled.fingerprint(any(UUID.class), org.mockito.ArgumentMatchers.anyList())).thenReturn("");
    }

    /** A schedule as the card lists it: a name and a size, which is all the prompt is given. */
    private static TrainingPlanView schedule(String name, int exercises, long sets) {
        return new TrainingPlanView(UUID.randomUUID(), name, null,
                java.util.Collections.nCopies(exercises, null), sets);
    }

    private void athleteHas(TrainingPlanView... schedules) {
        when(plans.all(ATHLETE)).thenReturn(List.of(schedules));
    }

    /** Advice written today from whatever the schedules were when {@code fingerprintNow} was taken. */
    private void adviceOnFileFrom(String fingerprint) {
        when(comments.advice(ATHLETE)).thenReturn(Map.of(DashboardBox.PLANS,
                new BoxAdvice("<p>Segui Lucrezia.</p>", Instant.now(), TODAY, false, 1, fingerprint)));
    }

    /**
     * The reported bug, in one assertion.
     *
     * <p>Advice is on file whose fingerprint was taken while the athlete had three schedules. One is
     * deleted. The box must come back pending.
     */
    @Test
    @DisplayName("deleting a schedule makes the schedules advice pending again")
    void deletingAScheduleInvalidatesTheAdvice() {
        athleteHas(schedule("Lucrezia", 9, 27), schedule("A", 4, 12), schedule("B", 5, 15));
        String withLucrezia = pendingFingerprintFor(DashboardBox.PLANS);

        adviceOnFileFrom(withLucrezia);
        assertThat(service.needingAdvice(ATHLETE, summary))
                .as("nothing changed, so nothing to rewrite")
                .doesNotContain(DashboardBox.PLANS);

        athleteHas(schedule("A", 4, 12), schedule("B", 5, 15));
        adviceOnFileFrom(withLucrezia);
        assertThat(service.needingAdvice(ATHLETE, summary))
                .as("the advice names a schedule that no longer exists")
                .contains(DashboardBox.PLANS);
    }

    /** Renaming counts too: the card quotes the name, so the old sentence is wrong. */
    @Test
    @DisplayName("renaming a schedule invalidates the advice that quoted it")
    void renamingInvalidatesTheAdvice() {
        athleteHas(schedule("Lucrezia", 9, 27));
        String before = pendingFingerprintFor(DashboardBox.PLANS);

        athleteHas(schedule("Gambe", 9, 27));
        adviceOnFileFrom(before);
        assertThat(service.needingAdvice(ATHLETE, summary)).contains(DashboardBox.PLANS);
    }

    /**
     * Il giorno, non la fascia (27/11): gli stessi fatti la sera non riscrivono il commento di mezzogiorno, il giorno dopo
     * sì. Con la fascia il Carico, l'Ultima sessione e i Piani si riscrivevano 3,1-3,3 volte al giorno per atleta, ed erano
     * metà della spesa dell'AI; senza niente, un «oggi» dell'Ultima sessione e dei Piani, che il giorno nuovo non riscrive
     * per regola, resterebbe lì il giorno dopo.
     */
    @Test
    @DisplayName("gli stessi fatti la sera non riscrivono il commento; il giorno dopo sì")
    void theDayRewritesTheAdviceAndTheEveningDoesNot() {
        athleteHas(schedule("A-Forza", 9, 27));
        String atNoon = pendingFingerprintFor(DashboardBox.PLANS);

        when(clock.now(any(UUID.class))).thenReturn(
                new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY, java.time.LocalTime.of(21, 30)));
        adviceOnFileFrom(atNoon);
        assertThat(service.needingAdvice(ATHLETE, summary)).as("la sera, niente di nuovo").doesNotContain(DashboardBox.PLANS);

        when(clock.now(any(UUID.class))).thenReturn(
                new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY.plusDays(1), java.time.LocalTime.of(9, 0)));
        adviceOnFileFrom(atNoon);
        assertThat(service.needingAdvice(ATHLETE, summary)).as("il giorno dopo").contains(DashboardBox.PLANS);
    }

    /** And editing one: nine exercises becoming eleven is a different schedule to advise on. */
    @Test
    @DisplayName("editing a schedule's contents invalidates the advice")
    void editingInvalidatesTheAdvice() {
        athleteHas(schedule("A-Forza", 9, 27));
        String before = pendingFingerprintFor(DashboardBox.PLANS);

        athleteHas(schedule("A-Forza", 11, 33));
        adviceOnFileFrom(before);
        assertThat(service.needingAdvice(ATHLETE, summary)).contains(DashboardBox.PLANS);
    }

    /**
     * The other half, and the reason this is not simply added to the shared fingerprint.
     *
     * <p>Every box shares one set of figures. If the schedules went into that, renaming a gym
     * programme would mark the eating card and the last-session card stale as well, and each of them
     * would spend a completion rewriting a sentence about something that had not changed.
     */
    @Test
    @DisplayName("a schedule changing leaves every other card alone")
    void theOtherCardsAreNotDisturbed() {
        athleteHas(schedule("A-Forza", 9, 27));
        // The shared half now carries the dated sessions as well as the figures, because every card
        // is told about them - see PlannedSessionTest. Nothing dated has changed here, so this value
        // stays put while the schedules move.
        String shared = sharedFingerprint();

        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.NUTRITION,
                new BoxAdvice("<p>Colazione.</p>", Instant.now(), TODAY, false, 1, shared),
                DashboardBox.LAST_SESSION,
                new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1, lastSessionFingerprint(""))));

        athleteHas(schedule("Gambe", 11, 33));

        assertThat(service.needingAdvice(ATHLETE, summary))
                .as("the gym programme changed; what they ate did not")
                .doesNotContain(DashboardBox.NUTRITION)
                .doesNotContain(DashboardBox.LAST_SESSION);
    }

    /**
     * Le ore dell'atleta non riscrivono il riquadro dell'ultima sessione (04/11): parla dell'allenamento fatto, e il 04/11
     * quattro cambi delle ore in sei minuti l'hanno fatto riscrivere quattro volte. Il consiglio sotto l'anello sì: dice
     * cosa fare, e quando.
     */
    @Test
    @DisplayName("le ore cambiate riscrivono il consiglio della giornata, non quello dell'ultima sessione")
    void theHoursLeaveTheLastSessionAlone() {
        athleteHas();
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1,
                        DashboardCommentService.storable(sharedFacts("ore-di-prima", true))),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint("ore-di-prima"))));

        assertThat(service.needingAdvice(ATHLETE, summary)).contains(DashboardBox.LOAD)
                .doesNotContain(DashboardBox.LAST_SESSION);
    }

    /**
     * Un check-up salvato riscrive il consiglio in testa, e solo lui (Luca, 04/11: <i>«Dopo check-up deve sempre aggiornarsi
     * immediatamente il consiglio in testa»</i>). L'anello entra nell'impronta a decine, e un check-up che lo spostava di due
     * punti non riscriveva niente; l'ultima sessione non parla del check-up, e non si riscrive per lui.
     */
    @Test
    @DisplayName("un check-up nuovo riscrive il consiglio in testa, non quello dell'ultima sessione; lo stesso check-up niente")
    void aCheckUpRewritesTheHeadline() {
        athleteHas();
        when(summary.checkUpMark()).thenReturn("c1762255860");
        String before = DashboardCommentService.storable(sharedFacts());
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, before),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint(""))));
        assertThat(service.needingAdvice(ATHLETE, summary)).contains(DashboardBox.LOAD)
                .doesNotContain(DashboardBox.LAST_SESSION);

        String after = DashboardCommentService.storable(sharedFacts() + "-c1762255860");
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, after)));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("scritto dopo quel check-up").doesNotContain(DashboardBox.LOAD);
    }

    /**
     * Il buongiorno (27/11): dal 27/11 non riscrive più il Carico in sottofondo, e il giorno nell'impronta cambia solo a
     * mezzanotte; una Home aperta alle 7:30 avrebbe tenuto fino a sera un Carico scritto prima del buongiorno. Con il segno
     * il Carico si riscrive una volta alla prima apertura dopo il buongiorno; l'ultima sessione no.
     */
    @Test
    @DisplayName("il buongiorno arrivato riscrive il consiglio in testa una volta, non quello dell'ultima sessione")
    void theGoodMorningRewritesTheHeadlineOnce() {
        athleteHas();
        String before = DashboardCommentService.storable(sharedFacts());
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, before),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint(""))));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("prima del buongiorno, niente")
                .doesNotContain(DashboardBox.LOAD).doesNotContain(DashboardBox.LAST_SESSION);

        when(chats.openedToday(org.mockito.ArgumentMatchers.eq(ATHLETE), any())).thenReturn(true);
        assertThat(service.needingAdvice(ATHLETE, summary)).as("arrivato il buongiorno").contains(DashboardBox.LOAD)
                .doesNotContain(DashboardBox.LAST_SESSION);

        String after = DashboardCommentService.storable(sharedFacts() + "-open");
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, after)));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("scritto dopo il buongiorno").doesNotContain(DashboardBox.LOAD);
    }

    /**
     * La scheda di oggi e di domani nei riquadri (13/11, DA-FARE §58): una scheda modificata o una seduta cambiata riscrive il
     * consiglio della giornata, come le ore; l'ultima sessione no, perché non la legge. Senza sedute la parte della scheda
     * manca, e l'impronta è quella delle altre prove (il rilascio riscrive comunque una volta tutti i riquadri: le istruzioni
     * del blocco sono nell'impronta del prompt).
     */
    @Test
    @DisplayName("la scheda di oggi cambiata riscrive il consiglio della giornata, non quello dell'ultima sessione")
    void todaysScheduleRewritesTheDay() {
        athleteHas();
        String hours = digest(new DaysOff(new WeekAvailabilityService(org.mockito.Mockito.mock(
                app.myono.repository.WeekAvailabilityRepository.class))).fingerprint(UUID.randomUUID(), NOW.today()));
        when(scheduled.fingerprint(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.anyList()))
                .thenReturn("2026-08-09:STRENGTH:null:PLANNED:p@2026-08-09T08:00:00Z:0|");
        String before = DashboardCommentService.storable(sharedFacts(hours + "-"
                + digest("2026-08-09:STRENGTH:null:PLANNED:p@2026-08-09T08:00:00Z:0|"), true));
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi gambe.</p>", Instant.now(), TODAY, false, 1, before),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint(""))));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("la stessa scheda").doesNotContain(DashboardBox.LOAD);

        when(scheduled.fingerprint(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.anyList()))
                .thenReturn("2026-08-09:STRENGTH:null:PLANNED:p@2026-08-09T09:30:00Z:0|");
        assertThat(service.needingAdvice(ATHLETE, summary)).as("la scheda modificata alle 9:30").contains(DashboardBox.LOAD)
                .doesNotContain(DashboardBox.LAST_SESSION);
    }

    /**
     * L'impronta che il servizio salva sta nella sua colonna, {@code varchar(64)}, per ogni riquadro.
     *
     * <p>Rotta due volte dallo stesso difetto. Prima il solo riquadro delle schede (scan di
     * produzione S-001: 75 errori 500 in una settimana); poi, il 23/09, tutti i riquadri insieme,
     * quando gli infortuni hanno aggiunto nove caratteri alla parte condivisa - e in produzione ogni
     * consiglio della home e' rimasto su «Myono sta rifacendo questa lettura», con una chiamata al
     * modello pagata e buttata a ogni tentativo. Non si vedeva da nessuna parte fuorche' nel log:
     * {@code value too long for type character varying(64)}.
     *
     * <p>L'impronta usata qui e' quella che il servizio accetta ({@link #pendingFingerprintFor}),
     * quindi e' la sua e non una copia.
     */
    @Test
    @DisplayName("l'impronta salvata sta nella colonna da 64, per le schede e per gli altri riquadri")
    void theStoredFingerprintFitsItsColumn() {
        athleteHas(schedule("Programma di forza per la maratona di primavera", 9, 27),
                schedule("Scheda B con un nome molto lungo scritto dall'atleta", 5, 15));
        assertThat(pendingFingerprintFor(DashboardBox.PLANS)).hasSizeLessThanOrEqualTo(64);
        assertThat(pendingSharedFingerprintFor(DashboardBox.LAST_SESSION)).hasSizeLessThanOrEqualTo(64);
    }

    /** La stessa verifica di {@link #pendingFingerprintFor}, per un riquadro senza schede. */
    private String pendingSharedFingerprintFor(DashboardBox box) {
        String candidate = box == DashboardBox.LAST_SESSION ? lastSessionFingerprint("") : sharedFingerprint();
        when(comments.advice(ATHLETE)).thenReturn(Map.of(box,
                new BoxAdvice("<p>x</p>", Instant.now(), TODAY, false, 1, candidate)));
        assertThat(service.needingAdvice(ATHLETE, summary))
                .as("the fingerprint this test computed must be the one the service computes")
                .doesNotContain(box);
        return candidate;
    }

    /**
     * The fingerprint the service is currently using for a box.
     *
     * <p>{@link BoxAdvice} compares rather than exposes, so the value cannot simply be read off it.
     * It is computed here the way the service computes it and then <em>checked against the
     * service</em>: advice carrying the candidate is put on file, and the box must come back not
     * pending. Without that check a mirrored algorithm would happily agree with a broken one, and
     * every assertion in this class would pass for the wrong reason.
     */
    private String pendingFingerprintFor(DashboardBox box) {
        String candidate = candidateFingerprint();
        when(comments.advice(ATHLETE)).thenReturn(Map.of(box,
                new BoxAdvice("<p>x</p>", Instant.now(), TODAY, false, 1, candidate)));
        assertThat(service.needingAdvice(ATHLETE, summary))
                .as("the fingerprint this test computed must be the one the service computes")
                .doesNotContain(box);
        return candidate;
    }

    /**
     * The schedules half of the fingerprint, mirrored from the service and checked against it.
     *
     * <p>Six parts now: the shared figures, the athlete's dated sessions - "none" throughout this
     * class - the open notes, which are none because the memory service is a bare mock, the open
     * injuries, none for the same reason, the third of the day, and the schedules this class is
     * about.
     *
     * <p>The last two are what makes the advice follow the athlete rather than only their training:
     * a note written in the evening and the evening itself both make a morning's sentence stale. The
     * stretch of day is asked of the same helper the service asks, in the same zone, so the two
     * cannot drift - and it changes three times a day, which a test that hard-coded "am" would
     * discover twice a day for the rest of its life.
     */
    private String candidateFingerprint() {
        // Il conto e le prime tre, come le davano count e recent prima del 23/10: l'impronta e' la stessa.
        List<TrainingPlanView> all = plans.all(ATHLETE);
        StringBuilder given = new StringBuilder().append(all.size());
        all.stream().limit(TrainingPlanService.RECENT_ON_DASHBOARD).forEach(plan -> given.append('|').append(plan.name())
                .append(':').append(plan.exercises().size())
                .append(':').append(plan.totalSets()));
        return DashboardCommentService.storable(sharedFacts() + "-" + digest(given.toString()));
    }

    /**
     * La meta' che ogni scheda condivide, scritta una volta sola perche' due repliche divergono.
     *
     * <p>Apre con la generazione del coach: quando cambiano i prompt si alza a mano quel valore e
     * ogni frase in archivio smette di combaciare, che e' l'unico modo per cui un prompt nuovo
     * arrivi a parlare senza aspettare che si muova un fatto. Qui e' letto per riflessione invece di
     * essere ricopiato, perche' una costante ricopiata in un test e' una costante che il giorno
     * dell'aggiornamento resta indietro senza far fallire niente.
     */
    private String sharedFingerprint() {
        return DashboardCommentService.storable(sharedFacts());
    }

    /** L'impronta del riquadro dell'ultima sessione: la stessa, senza le ore dell'atleta (04/11). */
    private String lastSessionFingerprint(String hoursDigest) {
        return DashboardCommentService.storable(sharedFacts(hoursDigest, false));
    }

    /**
     * I fatti condivisi come il servizio li compone, prima di ridurli alla lunghezza della colonna.
     * La riduzione e' quella del servizio ({@link DashboardCommentService#storable}), non una copia:
     * quello che si rispecchia qui e' cosa entra nei fatti, che e' la parte che puo' divergere.
     */
    private String sharedFacts() {
        return sharedFacts(digest(new DaysOff(new WeekAvailabilityService(org.mockito.Mockito.mock(
                app.myono.repository.WeekAvailabilityRepository.class))).fingerprint(java.util.UUID.randomUUID(),
                        NOW.today())), true);
    }

    /** I fatti condivisi con un'impronta delle ore data, con le ore o senza (il riquadro dell'ultima sessione). */
    private String sharedFacts(String hoursDigest, boolean withHours) {
        // L'ora dell'istante fissato in setUp, e non l'orologio di sistema. Il servizio non legge
        // piu' l'orologio per conto suo: riceve un AthleteNow e usa quello, quindi un rispecchiamento
        // che leggesse LocalTime.now() combacerebbe solo per caso - e smetterebbe di combaciare a
        // mezzogiorno preciso, cioe' una volta ogni tanto e senza un motivo visibile.
        return generation() + "-42p-aaaaaaaaaaaaaaaaaaaaaaaa-"
                // Le note (vuote), gli orari (non compilati: il blocco fisso che lo dice, 03/10), gli
                // infortuni (vuoti), poi il giorno (fino al 27/11 la fascia del giorno).
                + digest("none") + "-" + digest("") + "-"
                + (withHours ? hoursDigest + "-" : "") + digest("")
                + "-" + NOW.today();
    }

    /** L'impronta del prompt, letta dal servizio: non piu' una costante, un calcolo. */
    private static String generation() {
        try {
            java.lang.reflect.Field field =
                    DashboardCommentService.class.getDeclaredField("PROMPT_FINGERPRINT");
            field.setAccessible(true);
            return (String) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "PROMPT_FINGERPRINT must stay in DashboardCommentService", e);
        }
    }

    private static String digest(String facts) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(facts.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash).substring(0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }
}
