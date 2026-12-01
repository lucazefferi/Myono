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
 * Quando un commento della Home si riscrive: la sua impronta, riquadro per riquadro.
 *
 * <p>Nata per il riquadro delle schede di palestra (da cui il nome): consigliava una scheda che l'atleta aveva cancellato,
 * perché l'impronta era fatta delle cifre della settimana e cancellare una scheda non ne muoveva nessuna. Quel commento
 * non c'è più dal 30/11 (Luca: «Toglilo del tutto»: stava dentro la piega della palestra di oggi e si pagava a ogni
 * apertura della Home), e con lui le sue prove - un nome cambiato, un contenuto cambiato, una scheda cancellata.
 *
 * <p>Resta la regola nei due versi: un riquadro si riscrive quando si muove un fatto di cui parla, e <b>non</b> quando si
 * muove un fatto che non lo riguarda - il giorno e non la sera, le ore e il check-up per il consiglio in testa e non per
 * l'ultima sessione, e dal 30/11 l'ultima sessione solo per gli allenamenti.
 */
class ScheduleFingerprintTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 9);
    /** Gli allenamenti recenti come li dice il riepilogo: fermi, finché una prova non ne fa arrivare uno. */
    private static final String TRAINING = "gli-allenamenti-di-sempre";
    /** L'istante unico che il servizio riceve in queste prove. */
    private static final app.myono.dto.AthleteNow NOW =
            new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY, java.time.LocalTime.NOON);

    private DashboardCommentRepository comments;
    private PlannedSessionService planned;
    private MemoryService memory;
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
        memory = mock(MemoryService.class);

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
        // Gli allenamenti recenti da soli, per il riquadro dell'ultima sessione (30/11).
        when(summary.trainingFacts()).thenReturn(TRAINING);
        when(dashboard.summaryFor(any(UUID.class))).thenReturn(summary);

        // The athlete has nothing dated, which is what the real service returns as "none". Stubbed
        // because a mock answers null for a String, and the fingerprint is hashed - a null there
        // fails inside the digest rather than where the test could explain it.
        planned = mock(PlannedSessionService.class);
        when(planned.agenda(any(UUID.class))).thenReturn(new app.myono.service.PlannedSessionService.Agenda("none", java.util.List.of()));

        service = new DashboardCommentService(
                comments,
                mock(OneShotCoach.class),
                dashboard,
                mock(NutritionService.class),
                mock(DailyEnergyService.class),
                mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class),
                mock(UserGoalRepository.class),
                memory,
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

    /**
     * Il giorno, non la fascia (27/11): gli stessi fatti la sera non riscrivono il commento di mezzogiorno, il giorno dopo
     * sì. Con la fascia il Carico, l'Ultima sessione e i Piani si riscrivevano 3,1-3,3 volte al giorno per atleta, ed erano
     * metà della spesa dell'AI; senza niente, un «oggi» dell'Ultima sessione e dei Piani, che il giorno nuovo non riscrive
     * per regola, resterebbe lì il giorno dopo.
     */
    @Test
    @DisplayName("gli stessi fatti la sera non riscrivono il commento; il giorno dopo sì")
    void theDayRewritesTheAdviceAndTheEveningDoesNot() {
        String atNoon = pendingSharedFingerprintFor(DashboardBox.LOAD);

        when(clock.now(any(UUID.class))).thenReturn(
                new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY, java.time.LocalTime.of(21, 30)));
        adviceOnFile(DashboardBox.LOAD, atNoon);
        assertThat(service.needingAdvice(ATHLETE, summary)).as("la sera, niente di nuovo").doesNotContain(DashboardBox.LOAD);

        when(clock.now(any(UUID.class))).thenReturn(
                new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY.plusDays(1), java.time.LocalTime.of(9, 0)));
        adviceOnFile(DashboardBox.LOAD, atNoon);
        assertThat(service.needingAdvice(ATHLETE, summary)).as("il giorno dopo alle 9, senza check-up: aspetta")
                .doesNotContain(DashboardBox.LOAD);

        when(clock.now(any(UUID.class))).thenReturn(
                new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY.plusDays(1), java.time.LocalTime.of(13, 0)));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("il giorno dopo alle 13").contains(DashboardBox.LOAD);
    }

    private void adviceOnFile(DashboardBox box, String fingerprint) {
        when(comments.advice(ATHLETE)).thenReturn(Map.of(box,
                new BoxAdvice("<p>Oggi facile.</p>", AT_EIGHT, TODAY, false, 1, fingerprint)));
    }

    /** Il consiglio scritto alle 8 di stamattina (01/12: quando si riscrive dipende dall'ora in cui è stato scritto). */
    private static final Instant AT_EIGHT = TODAY.atTime(8, 0).toInstant(java.time.ZoneOffset.UTC);

    /** L'atleta alle 13:30, dopo la finestra delle 13: un fatto mosso dalle 8 riscrive il consiglio in testa. */
    private void afterOnePm() {
        when(clock.now(any(UUID.class))).thenReturn(
                new app.myono.dto.AthleteNow(ZoneId.of("UTC"), TODAY, java.time.LocalTime.of(13, 30)));
    }

    /** L'impronta del consiglio in testa per questi fatti condivisi, senza sonno e senza check-up (01/12). */
    private static String load(String sharedFacts) {
        return DashboardCommentService.loadFingerprint(sharedFacts, false, "");
    }

    /**
     * L'ultima sessione non si scrive mai da sola dal 01/12 (Luca: «si scrive solo quando l'utente clicca per avere una
     * valutazione sull'allenamento preciso»): nemmeno per un allenamento arrivato. Fino ad allora si riscriveva per ogni
     * allenamento, e fino al 30/11 anche per la settimana, le sedute in programma e le note. Il consiglio in testa, che di
     * quei fatti parla, li legge alle 13 (e alle 20).
     */
    @Test
    @DisplayName("l'ultima sessione non si scrive da sola; il consiglio in testa legge la settimana, una seduta e una nota alle 13")
    void theLastSessionFollowsOnlyTheTraining() {
        afterOnePm();
        String loadBefore = load(sharedFacts());
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", AT_EIGHT, TODAY, false, 1, loadBefore),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint())));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("niente di nuovo")
                .doesNotContain(DashboardBox.LOAD).doesNotContain(DashboardBox.LAST_SESSION);

        // La settimana, l'anello, il sonno arrivato: le cifre della pagina si muovono, gli allenamenti no.
        when(summary.factsFingerprint()).thenReturn("55p-bbbbbbbbbbbbbbbbbbbbbbbb");
        // Una seduta spostata in programma.
        when(planned.agenda(any(UUID.class))).thenReturn(
                new app.myono.service.PlannedSessionService.Agenda("giovedì al posto di mercoledì", java.util.List.of()));
        // Una nota scritta in chat.
        app.myono.dto.MemoryEntry note = mock(app.myono.dto.MemoryEntry.class);
        when(note.id()).thenReturn(UUID.randomUUID());
        when(note.createdAt()).thenReturn(Instant.parse("2026-08-09T10:00:00Z"));
        when(memory.listOpen(ATHLETE)).thenReturn(List.of(note));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("la settimana, una seduta spostata e una nota")
                .contains(DashboardBox.LOAD).doesNotContain(DashboardBox.LAST_SESSION);

        when(summary.trainingFacts()).thenReturn("un-allenamento-nuovo");
        assertThat(service.needingAdvice(ATHLETE, summary)).as("un allenamento arrivato: si scrive con il suo bottone")
                .doesNotContain(DashboardBox.LAST_SESSION);
    }

    /**
     * Un dolore sì (revisione del 30/11): l'ultima sessione dice cosa cambia un dolore, e uno detto dopo la seduta la
     * riscrive ancora, anche con gli allenamenti fermi.
     */
    @Test
    @DisplayName("un dolore detto dopo la seduta non scrive da solo l'ultima sessione (01/12: solo il bottone)")
    void aPainStillRewritesTheLastSession() {
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint())));
        assertThat(service.needingAdvice(ATHLETE, summary, comments.advice(ATHLETE), List.of()))
                .as("nessun dolore").doesNotContain(DashboardBox.LAST_SESSION);

        var pain = new app.myono.repository.PainReportRepository.PainReport(app.myono.model.BodyArea.values()[0],
                app.myono.model.BodyArea.Side.values()[0], 6, TODAY, Instant.parse("2026-08-09T11:00:00Z"));
        assertThat(service.needingAdvice(ATHLETE, summary, comments.advice(ATHLETE), List.of(pain)))
                .as("un dolore detto adesso").doesNotContain(DashboardBox.LAST_SESSION);
    }

    /**
     * Le ore dell'atleta non riscrivono il riquadro dell'ultima sessione (04/11): parla dell'allenamento fatto, e il 04/11
     * quattro cambi delle ore in sei minuti l'hanno fatto riscrivere quattro volte. Il consiglio sotto l'anello sì: dice
     * cosa fare, e quando.
     */
    @Test
    @DisplayName("le ore cambiate riscrivono il consiglio della giornata, non quello dell'ultima sessione")
    void theHoursLeaveTheLastSessionAlone() {
        afterOnePm();
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", AT_EIGHT, TODAY, false, 1,
                        load(sharedFacts("ore-di-prima", true))),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint())));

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
        when(summary.checkUpMark()).thenReturn("c1762255860");
        String before = load(sharedFacts());
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, before),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint())));
        assertThat(service.needingAdvice(ATHLETE, summary)).contains(DashboardBox.LOAD)
                .doesNotContain(DashboardBox.LAST_SESSION);

        String after = DashboardCommentService.loadFingerprint(sharedFacts() + "-c1762255860", false, "-c1762255860");
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, after)));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("scritto dopo quel check-up").doesNotContain(DashboardBox.LOAD);
    }

    /**
     * Il buongiorno non entra nell'impronta del consiglio in testa (01/12, revisione). Dal 27/11 il suo segno lo faceva
     * riscrivere alla prima apertura dopo le 8; dal 01/12 il buongiorno lo scrive Java e non porta fatti nuovi, e con il
     * segno un check-up delle 7 e il buongiorno delle 8 spendevano le due scritture del mattino, senza posto per il sonno.
     */
    @Test
    @DisplayName("il buongiorno non fa riscrivere il consiglio in testa: la Home non guarda la chat per decidere")
    void theGoodMorningDoesNotRewriteTheHeadline() {
        String facts = load(sharedFacts());
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", Instant.now(), TODAY, false, 1, facts),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint())));
        assertThat(service.needingAdvice(ATHLETE, summary)).doesNotContain(DashboardBox.LOAD)
                .doesNotContain(DashboardBox.LAST_SESSION);
        org.mockito.Mockito.verifyNoInteractions(chats);
    }

    /**
     * Il sonno arrivato al mattino riscrive il consiglio in testa (01/12, Luca: «secondo check-up mattutino automatico
     * (massimo due automatici al mattino) quando entra sonno»; con Garmin il sonno arriva quando si apre Garmin Connect,
     * spesso dopo Myono). Al più due scritture prima delle 13. Il buongiorno, che dal 27/11 lo riscriveva, non lo fa più: lo
     * stesso evento era pagato due volte.
     */
    @Test
    @DisplayName("il sonno arrivato al mattino riscrive il consiglio in testa, al più due volte; il buongiorno no")
    void theNightsSleepRewritesTheHeadlineInTheMorning() {
        String before = load(sharedFacts());
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", AT_EIGHT, TODAY, false, 1, before)));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("niente di nuovo").doesNotContain(DashboardBox.LOAD);

        when(summary.condition()).thenReturn(new app.myono.dto.ConditionToday(List.of(), java.util.Set.of()));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("arrivato il sonno, a mezzogiorno").contains(DashboardBox.LOAD);

        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi facile.</p>", AT_EIGHT, TODAY, false, 2, before)));
        assertThat(service.needingAdvice(ATHLETE, summary)).as("già due scritture stamattina: aspetta le 13")
                .doesNotContain(DashboardBox.LOAD);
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
        String hours = digest(new DaysOff(new WeekAvailabilityService(org.mockito.Mockito.mock(
                app.myono.repository.WeekAvailabilityRepository.class))).fingerprint(UUID.randomUUID(), NOW.today()));
        when(scheduled.fingerprint(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.anyList()))
                .thenReturn("2026-08-09:STRENGTH:null:PLANNED:p@2026-08-09T08:00:00Z:0|");
        afterOnePm();
        String before = load(sharedFacts(hours + "-"
                + digest("2026-08-09:STRENGTH:null:PLANNED:p@2026-08-09T08:00:00Z:0|"), true));
        when(comments.advice(ATHLETE)).thenReturn(Map.of(
                DashboardBox.LOAD, new BoxAdvice("<p>Oggi gambe.</p>", AT_EIGHT, TODAY, false, 1, before),
                DashboardBox.LAST_SESSION, new BoxAdvice("<p>Bella corsa.</p>", Instant.now(), TODAY, false, 1,
                        lastSessionFingerprint())));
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
     * <p>L'impronta usata qui e' quella che il servizio accetta ({@link #pendingSharedFingerprintFor}),
     * quindi e' la sua e non una copia.
     */
    @Test
    @DisplayName("l'impronta salvata sta nella colonna da 64, per ogni riquadro")
    void theStoredFingerprintFitsItsColumn() {
        assertThat(pendingSharedFingerprintFor(DashboardBox.LOAD)).hasSizeLessThanOrEqualTo(64);
        assertThat(pendingSharedFingerprintFor(DashboardBox.LAST_SESSION)).hasSizeLessThanOrEqualTo(64);
    }

    /**
     * L'impronta che il servizio usa adesso per un riquadro: calcolata qui come la calcola lui e poi <em>verificata contro
     * di lui</em> - un consiglio che la porta va in archivio, e il riquadro non deve tornare da scrivere. Senza la verifica
     * un algoritmo rispecchiato andrebbe d'accordo con uno rotto.
     */
    private String pendingSharedFingerprintFor(DashboardBox box) {
        String candidate = box == DashboardBox.LAST_SESSION ? lastSessionFingerprint() : sharedFingerprint();
        // Alle 13:30 e scritto alle 8: per il consiglio in testa un'impronta diversa da quella del servizio si vedrebbe.
        afterOnePm();
        when(comments.advice(ATHLETE)).thenReturn(Map.of(box,
                new BoxAdvice("<p>x</p>", AT_EIGHT, TODAY, false, 1, candidate)));
        assertThat(service.needingAdvice(ATHLETE, summary))
                .as("the fingerprint this test computed must be the one the service computes")
                .doesNotContain(box);
        return candidate;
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
        return load(sharedFacts());
    }

    /**
     * L'impronta del riquadro dell'ultima sessione (30/11): gli allenamenti recenti, gli infortuni (vuoti) e il giorno. Fino
     * ad allora quella degli altri senza le ore dell'atleta.
     */
    private String lastSessionFingerprint() {
        return DashboardCommentService.storable(generation() + "-" + TRAINING + "-" + digest("")
                + "-" + NOW.today());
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
