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
        service = new DashboardCommentService(
                mock(DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class), clock,
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS));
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
     * Il prompt è cambiato, quindi le frasi già scritte vanno in pensione.
     *
     * <p>Una modifica al prompt non muove nessun fatto, quindi senza alzare la generazione le
     * risposte salvate restano — compresa quella con il 5:11 dentro.
     */
    @Test
    @DisplayName("la generazione è stata alzata, o le frasi col passo sbagliato restano")
    void theGenerationWasRaised() throws IOException {
        assertThat(Files.readString(
                Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java"),
                StandardCharsets.UTF_8))
                .contains("ADVICE_GENERATION = \"g8\"");
    }
}
