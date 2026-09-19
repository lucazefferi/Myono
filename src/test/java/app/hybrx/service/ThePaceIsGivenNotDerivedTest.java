package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * Il passo si consegna calcolato, e il prompt non offre un secondo modo di ottenerlo.
 *
 * <p><b>Il report.</b> <i>"Parla di aver chiuso la gara a una media di 5:11 al km quando in realtà ho
 * corso a 4:49."</i> La gara c'era, i 5 km c'erano, e il 4:49 era scritto nel prompt — giusto,
 * calcolato in Java, lo stesso numero che l'atleta legge sulla scheda dell'ultima sessione.
 *
 * <p>Il modello ha diviso lo stesso, perché da un'altra parte del prompt aveva una seconda coppia
 * distanza/durata: la riga "recorded" della seduta programmata, <i>5,0 km, 26 min</i>. Ventisei
 * diviso cinque fa 5:12. Due strade per lo stesso numero, e ha preso quella che porta al numero
 * sbagliato.
 *
 * <p><b>E il numero sbagliato non è un arrotondamento.</b> Il tempo trascorso comprende le pause, il
 * passo è misurato in movimento: su una gara di cinque chilometri sono quasi due minuti di
 * differenza. Nessuna delle due cifre è errata di per sé — è la divisione a non dare quella che si
 * vede a schermo.
 *
 * <p>Eseguito e non letto: il prompt è testo, e quello che conta è cosa ci finisce dentro.
 */
class ThePaceIsGivenNotDerivedTest {

    private static final ZoneId ROME = ZoneId.from(ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 12);
    private static final java.util.UUID ATHLETE = java.util.UUID.randomUUID();

    private DashboardCommentService service;

    /** La gara riferita: 5,0 km, 25:55 di tempo trascorso, 4:49 al km misurato in movimento. */
    private static final ActivitySummary THE_RACE = new ActivitySummary(
            java.util.UUID.randomUUID(),
            TODAY.atTime(18, 5).atZone(ROME).toInstant(),
            "RUNNING", "Gara 5 km",
            1555, 5000.0, 289.0,
            170, 178, null, null, null, null, "STRAVA", null, null);

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(java.util.UUID.class))).thenReturn(ROME);
        when(clock.today(any(java.util.UUID.class))).thenReturn(TODAY);

        // Lo storico della settimana con dentro la gara: 5,0 km, 26 minuti trascorsi, 4:49 al km.
        // I due numeri divisibili ci sono davvero, perche' e' la loro presenza il difetto.
        TrainingHistoryService history = mock(TrainingHistoryService.class);
        when(history.page(any(java.util.UUID.class), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(java.util.List.of(new app.hybrx.dto.HistoryRow(
                        app.hybrx.dto.HistoryRow.Kind.ACTIVITY, java.util.UUID.randomUUID(),
                        TODAY.atTime(18, 5).atZone(ROME).toInstant(),
                        "Gara 5 km", "RUNNING", 5.0, 26, 289.0, null, null, false, null)));
        service = new DashboardCommentService(
                mock(DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class), clock,
                mock(UserService.class, RETURNS_DEEP_STUBS), history,
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS));
    }

    private String sessionBlock() {
        StringBuilder text = new StringBuilder();
        service.appendSession(text, THE_RACE, ROME, TODAY);
        return text.toString();
    }

    /** Il passo esce già fatto, ed è quello che l'atleta vede sulla sua scheda. */
    @Test
    @DisplayName("il passo è scritto nel prompt, calcolato in Java")
    void thePaceIsHandedOverDone() {
        assertThat(sessionBlock())
                .as("289 secondi al chilometro sono 4:49, che è la cifra sullo schermo dell'atleta")
                .contains("- Average pace: 4:49 min/km");
    }

    /**
     * La durata dice <b>che cos'è</b>, e questo è metà della correzione.
     *
     * <p>Si chiamava "Duration: 25 minutes": un numero che non si poteva conciliare con il passo
     * accanto, perché è il tempo trascorso mentre il passo è misurato in movimento. Chiamarlo con il
     * suo nome è ciò che rende le due cifre compatibili invece che contraddittorie.
     */
    @Test
    @DisplayName("la durata si chiama tempo trascorso, e dice che comprende le pause")
    void theDurationSaysWhatItIs() {
        assertThat(sessionBlock())
                .contains("- Elapsed time: 25:55 (pauses included)")
                .as("\"Duration\" nudo è il nome che invitava a dividerlo per la distanza")
                .doesNotContain("- Duration:");
    }

    /** E il divieto sta accanto alla cifra che lo rende necessario, non in fondo al prompt. */
    @Test
    @DisplayName("accanto al passo c'è il divieto di ricalcolarlo, con il motivo")
    void dividingIsForbiddenWhereItMatters() {
        String block = sessionBlock();

        assertThat(block).contains("NEVER divide a time by a distance to get a pace");
        assertThat(block)
                .as("con il motivo, che è l'unica cosa che rende la regola qualcosa da capire"
                        + " invece che da ricordare")
                .contains("includes")
                .contains("pauses");
    }

    /**
     * La seconda coppia distanza/durata, quella da cui il modello ha effettivamente diviso.
     *
     * <p>Letto sul sorgente e non eseguito: costruire questo ramo vuole una seduta programmata con
     * un'attività che l'ha chiusa, e quello che serve verificare è che la riga non esca più nuda —
     * che è una proprietà del testo, non del percorso.
     */
    @Test
    @DisplayName("anche la riga del piano dice di non dividere le sue due cifre")
    void theOtherPairIsGuardedToo() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java"),
                StandardCharsets.UTF_8);

        assertThat(source)
                .as("i minuti della riga \"recorded\" sono tempo trascorso e adesso lo dicono")
                .contains("\" min elapsed\"");
        assertThat(source)
                .as("e la riga dichiara a cosa serve, cioè al confronto col piano e a nient'altro")
                .contains("do not divide them: the pace is given above");
    }

    /**
     * La terza sorgente, ed è quella da cui è uscito il 5:11 la seconda volta.
     *
     * <p>L'elenco degli allenamenti della settimana stampava <i>"TODAY: running, 5.0 km, 26 min"</i>
     * per ogni riga, senza passo. È la coppia più esposta di tutte: c'è per ogni allenamento e su
     * <b>ogni</b> scheda, non solo su quella del carico.
     *
     * <p>Le prime due volte la correzione è stata dirglielo — il passo scritto di fianco, poi il
     * divieto di ricalcolarlo. Non è bastata nessuna delle due, perché finché una coppia divisibile
     * esiste da qualche parte la divisione resta una strada aperta. Quindi il passo arriva fin qui
     * dal database: {@code HistoryRow} porta {@code avg_pace_s_km} come una colonna in più.
     *
     * <p><b>Eseguito e non letto</b>, e questa volta non è una preferenza di stile. Scritto come
     * lettura del sorgente questo test passava anche dopo aver disattivato la riga che stampa il
     * passo — la stringa restava nel file. È la trappola che questo progetto ha già documentato:
     * <i>"due correzioni di fila sono andate in produzione senza correggere niente perché i test
     * leggevano il sorgente invece di eseguirlo"</i>.
     */
    @Test
    @DisplayName("l'elenco della settimana porta il passo, e i minuti dicono di essere elapsed")
    void theWeeklyListCarriesThePaceToo() {
        String week = weekList();

        assertThat(week)
                .as("la gara di oggi, con il passo misurato di fianco ai due numeri divisibili")
                .contains("4:49 min/km measured moving");
        assertThat(week)
                .as("e i minuti si chiamano col loro nome, perché è il tempo trascorso")
                .contains("26 min elapsed")
                .doesNotContain("26 min,");
        assertThat(week)
                .as("il divieto sta sulla riga, non in fondo al prompt")
                .contains("never the duration above divided by the distance");
    }

    /**
     * L'elenco dei sette giorni, con dentro la gara riferita.
     *
     * <p><b>Il giorno e' TODAY, non {@code LocalDate.now()}.</b> Era l'orologio vero, accanto a una
     * gara fissata al 12 settembre 2026: la finestra di questo blocco sono i sette giorni che
     * finiscono oggi, quindi la prova ha funzionato fino al 18 e il 19 la gara ne e' uscita. Rossa
     * di sabato, su un commit che non l'aveva sfiorata.
     *
     * <p>E' la stessa regola che vale per il codice - <i>un solo momento di riferimento, letto una
     * volta e passato</i> - applicata a una prova: un dato finto e un orologio vero sono due tempi
     * diversi nella stessa stanza, e prima o poi si allontanano abbastanza da rompere qualcosa.
     */
    private String weekList() {
        StringBuilder text = new StringBuilder();
        service.appendThisWeek(text, ATHLETE,
                new app.hybrx.dto.AthleteNow(ROME, TODAY, java.time.LocalTime.NOON));
        return text.toString();
    }

    /**
     * La disciplina con due bersagli non deve leggersi come una contraddizione.
     *
     * <p><i>"Hai completato 3 delle 3 sessioni di corsa... e hai ancora 5.5 km di corsa da
     * coprire."</i> Tutte e due le metà sono vere — tre corse corte fanno tre sedute e non quindici
     * chilometri — ma i contatori stampavano due righe per la corsa e niente diceva che erano due
     * misure della stessa cosa.
     *
     * <p>Quali discipline compaiano due volte si conta in Java: chiedere al modello di accorgersene
     * è chiedergli di dedurre, che in questa classe non gli si chiede mai.
     */
    @Test
    @DisplayName("le due misure della stessa disciplina sono dichiarate tali")
    void twoTargetsForOneDisciplineAreNamedAsSuch() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java"),
                StandardCharsets.UTF_8);

        assertThat(source)
                .as("le righe doppie si contano qui, non le deduce il modello")
                .contains("lines.merge(row.sport(), 1, Integer::sum)")
                .contains("entry.getValue() > 1");
        assertThat(source)
                .as("e al coach si dice che non e' una contraddizione, con l'esempio")
                .contains("APPEARS TWICE ABOVE BECAUSE IT HAS TWO TARGETS")
                .contains("is NOT a")
                .contains("contradiction");
    }

    /**
     * Il prompt è cambiato, quindi le frasi già scritte vanno in pensione.
     *
     * <p>Una modifica al prompt non muove nessun fatto, quindi senza alzare la generazione le
     * risposte salvate restano — compresa quella con il 5:11 dentro.
     *
     * <p><b>Il numero non è fissato, è un minimo.</b> Scritto come {@code contains("g12")} questo
     * test falliva al primo scatto successivo, su una modifica che con il passo non c'entrava
     * niente: è un test che si rompe da solo e che si aggiusta cancellando l'assenso, cioè
     * esattamente il modo in cui una regola scritta una volta sparisce. Quello che deve restare
     * vero è che la generazione sia <em>almeno</em> quella in cui il passo ha smesso di essere
     * ricavato; da lì in avanti sale e basta.
     */
    @Test
    @DisplayName("la generazione è stata alzata, o le frasi col passo sbagliato restano")
    void theGenerationWasRaised() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java"),
                StandardCharsets.UTF_8);

        java.util.regex.Matcher declared = java.util.regex.Pattern
                .compile("ADVICE_GENERATION = \"g(\\d+)\"")
                .matcher(source);

        assertThat(declared.find()).as("la costante c'è, e si chiama ancora così").isTrue();
        assertThat(Integer.parseInt(declared.group(1)))
                .as("g12 è lo scatto in cui il passo ha smesso di essere ricavato: sotto,"
                        + " le frasi con il 5:11 dentro tornerebbero buone")
                .isGreaterThanOrEqualTo(12);
    }
}
