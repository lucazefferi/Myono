package app.myono.service;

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

import app.myono.repository.AccountResetRepository;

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
        return app.myono.EveryTableGoesWithTheAccountTest.directlyUnderUsers();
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
            // Quando puo' allenarsi, settimana per settimana (V180, 29/10; la griglia di prima, V126, e' andata con la V181): come
            // le discipline, una preferenza e non un fatto registrato.
            "athlete_weeks", "athlete_week_days",
            // Le letture spente da «I tuoi consensi» (V172, 23/10): una scelta su cosa leggere, non un dato registrato. Chi
            // ricomincia da capo non deve ritrovarsi a leggere quello che aveva spento.
            "phone_reads_off",
            // Quello che ha accettato entrando (V214, 07/11): l'NDA e il messaggio del test. Un accordo detto resta detto, e
            // ricominciare da capo non deve riportare al percorso del test.
            "agreements",
            // Le aperture dell'app e i cambi di piano o di stato fatti da un admin (V246): conti dell'uso e del conto, come
            // il registro delle chiamate, non dati che l'atleta ha scritto; e un reset che li togliesse cancellerebbe chi
            // gli ha dato il piano.
            "app_opens", "account_changes",
            // I telefoni delle notifiche dei messaggi del coach (V258, 27/11): un collegamento del telefono, come la sessione,
            // non un dato dell'allenamento. Ricominciare da capo non deve spegnere le notifiche.
            "push_devices",
            // Who the athlete follows and has blocked (V286, 13/12): people, like the profile, not training data. Starting
            // over must not unfollow everybody or let a blocked person back in.
            "follows", "follow_blocks",
            // The flames the athlete gave (V289, 14/12): like who they follow. Those on their own workouts go with the
            // workouts, by the cascade from the activity.
            "workout_fires");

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
            assertThat(cleared.contains(table) || DELIBERATELY_KEPT.contains(table))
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
        when(users.getProfile(userId)).thenReturn(mock(app.myono.dto.AthleteProfile.class));
        when(users.findForAuthentication(any())).thenReturn(java.util.Optional.of(
                new app.myono.dto.AuthenticationView(
                        userId, "a@example.com", "A", app.myono.model.Role.USER,
                        "{bcrypt}hash", app.myono.model.AccountStatus.ACTIVE)));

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
