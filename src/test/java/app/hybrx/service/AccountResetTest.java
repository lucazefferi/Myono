package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.AccountResetRepository;

/**
 * What "start again" must and must not delete.
 *
 * <p>The list of tables lives in one constant, and that is exactly the kind of list that rots: a
 * table added next year is a table this feature silently stops clearing, and the athlete is told
 * their data is gone when some of it is not. So the list is checked against the schema itself —
 * every table that hangs off {@code users} is either cleared or named here as deliberately kept,
 * with the reason.
 */
public class AccountResetTest {

    /**
     * Ogni tabella che pende direttamente da {@code users}, letta dalle migrazioni.
     *
     * <p><b>Letta, non scritta a mano.</b> Qui c'era un elenco di sedici nomi battuto a mano, e il
     * commento sopra il repository diceva - e dice tuttora - che «the test that walks the schema is
     * what keeps the list honest». Non camminava su niente: camminava su questa costante. Quattro
     * tabelle nate dopo che era stata scritta - {@code weight_entries}, {@code planned_sessions},
     * {@code plan_proposals}, {@code diet_plans} - mancavano da entrambi gli elenchi, quindi il
     * reset non le svuotava e questo test non poteva accorgersene. Lo storico del peso sopravviveva
     * a un pulsante che promette di cancellare quello che l'atleta ha registrato.
     *
     * <p>Una costante che elenca lo schema ha esattamente il difetto che doveva impedire: marcisce
     * in silenzio, e marcisce insieme alla cosa che sorveglia. Le migrazioni invece sono lo schema:
     * sono immutabili una volta applicate, quindi leggerle qui non e' un'approssimazione, e' la
     * fonte.
     *
     * <p>E le legge lo stesso lettore di {@code EveryTableGoesWithTheAccountTest}: questo ne aveva uno
     * suo, che vedeva la chiave nella {@code CREATE TABLE} e nella {@code ADD COLUMN} ma non quella
     * aggiunta come vincolo, e {@code health_request_limits} restava fuori (scan, giro 3, S-189).
     */
    private static List<String> hangsOffUsers() {
        return app.hybrx.EveryTableGoesWithTheAccountTest.directlyUnderUsers();
    }

    /**
     * Le tabelle tenute di proposito. Pubblica perché la leggono altre due prove invece di riscriverla
     * (taglio 9, 27/09): {@code TheResetKeepsWhatItPromisesIT}, che le guarda intatte dopo il reset su
     * PostgreSQL, e {@link TheResetSaysWhatItErasesTest}, che le cerca nella frase di quello che resta.
     */
    public static final List<String> DELIBERATELY_KEPT = List.of(
            // The spending ledger. The daily cap is counted from it, so clearing it would make this
            // button a way of buying a fresh allowance.
            "ai_calls",
            // The same for the phone's health requests: a window of counters, emptied every night,
            // and a reset that cleared it would reopen the limit on demand.
            "health_request_limits",
            // Who the athlete is and what they train for, not what they have done.
            "user_disciplines", "user_goals", "user_photos",
            // Quando puo' allenarsi e quando lavora (V126, 30/09): come le discipline, una preferenza e non un fatto registrato.
            "athlete_lifestyle", "athlete_lifestyle_weeks",
            // Le letture spente da «I tuoi consensi» (V172, 23/10): una scelta su cosa leggere, non un dato registrato. Chi
            // ricomincia da capo non deve ritrovarsi a leggere quello che aveva spento.
            "phone_reads_off");

    /**
     * Le tabelle che se ne vanno nel rilascio dopo: il reset ha già smesso di toccarle, perché la migrazione che le toglie
     * gira mentre la versione di prima serve ancora le pagine, e quella non deve trovarle sparite sotto un reset
     * ({@code src/main/resources/db/CLAUDE.md}). Una riga lasciata da un reset non la legge nessuno. Si vuota con la
     * migrazione che le toglie.
     */
    static final List<String> LEAVING_NEXT_RELEASE = List.of(
            // Il segno della riunione delle note di prima del 22/10, tolta il 23/10 (DECISIONI 2026-10-23 (13)).
            "notes_tidied");

    /**
     * Che il lettore delle migrazioni stia davvero leggendo.
     *
     * <p>Il difetto peggiore di un test che deriva la propria lista e' che la derivazione smetta di
     * funzionare: un'espressione regolare che non trova piu' niente perche' e' cambiata la forma di
     * una migrazione lascia il test verde su una lista vuota, e verde e' esattamente quello che
     * dice anche quando tutto va bene. Quindi prima si controlla che la lista sia una lista.
     */
    @Test
    @DisplayName("lo schema viene letto davvero, non dedotto dal nulla")
    void theSchemaIsActuallyRead() {
        List<String> underUsers = hangsOffUsers();

        assertThat(underUsers)
                .as("le migrazioni descrivono una ventina di tabelle dell'atleta: una manciata"
                        + " significa che il lettore ha smesso di leggere")
                .hasSizeGreaterThanOrEqualTo(15)
                .as("tre che ci sono da sempre, una nata dopo il primo elenco scritto a mano")
                .contains("activities", "workout_sessions", "ai_memory", "weight_entries")
                .as("users non pende da se stessa")
                .doesNotContain("users");
    }

    @Test
    @DisplayName("every table under users is either cleared or deliberately kept")
    void theListCoversTheSchema() {
        List<String> cleared = AccountResetRepository.clearedTables();

        for (String table : hangsOffUsers()) {
            assertThat(cleared.contains(table) || DELIBERATELY_KEPT.contains(table)
                    || LEAVING_NEXT_RELEASE.contains(table))
                    .as("%s is neither cleared by the reset nor listed as deliberately kept - "
                            + "decide which it is", table)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("the AI ledger is never cleared: a reset must not buy a fresh daily allowance")
    void theLedgerSurvives() {
        assertThat(AccountResetRepository.clearedTables())
                .as("clearing ai_calls would reset the athlete's daily cap on demand")
                .doesNotContain("ai_calls");
    }

    @Test
    @DisplayName("nothing is deleted when the password is wrong")
    void wrongPasswordDeletesNothing() {
        UUID userId = UUID.randomUUID();
        AccountResetRepository reset = mock(AccountResetRepository.class);
        FitFileStorage storage = mock(FitFileStorage.class);
        var encoder = mock(org.springframework.security.crypto.password.PasswordEncoder.class);
        when(encoder.matches(anyString(), any())).thenReturn(false);

        var users = mock(UserService.class);
        when(users.getProfile(userId)).thenReturn(mock(app.hybrx.dto.AthleteProfile.class));
        when(users.findForAuthentication(any())).thenReturn(java.util.Optional.of(
                new app.hybrx.dto.AuthenticationView(
                        userId, "a@example.com", "A", app.hybrx.model.Role.USER,
                        "{bcrypt}hash", app.hybrx.model.AccountStatus.ACTIVE)));

        GdprService gdpr = new GdprService(
                users, reset, mock(DashboardService.class), mock(TelemetryQueryService.class), storage, encoder,
                mock(org.springframework.transaction.PlatformTransactionManager.class));

        assertThat(gdpr.resetRecordedData(userId, "not-the-password")).isFalse();

        // Both halves matter. The rows are the obvious one; the files are the one that would leave
        // an athlete with a history pointing at nothing.
        verify(reset, never()).deleteRecordedDataOf(any());
        verify(storage, never()).deleteAllFor(any());
    }
}
