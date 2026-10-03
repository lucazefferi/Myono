package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.transaction.PlatformTransactionManager;

import app.hybrx.model.UserAccount;
import app.hybrx.repository.AccountResetRepository;
import app.hybrx.repository.RememberedDeviceRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.UserDisciplineRepository;
import app.hybrx.repository.UserGoalRepository;
import app.hybrx.service.strava.StravaEventPoller;
import app.hybrx.service.strava.StravaSyncService;
import app.hybrx.util.IdGenerator;

/**
 * Cancellare l'account cancella anche ciò che nessuna cascade raggiunge.
 *
 * <p>Il javadoc di {@code deleteAccount} diceva «every row that belongs to it», e due tabelle non
 * hanno una chiave esterna da cui ereditare la cancellazione: {@code persistent_logins}, che è di
 * Spring ed è chiavata sull'email come testo, e {@code provider_events}, chiavata sull'id Strava
 * dell'atleta. Audit di sicurezza di settembre 2026, M-2 e M-3.
 *
 * <p>Due conseguenze, e la seconda è la peggiore: l'email e le date di ultimo accesso restavano per
 * sempre dopo una cancellazione che l'informativa promette immediata; e un telefono con ancora il
 * cookie poteva entrare in un account <em>nuovo</em> registrato con lo stesso indirizzo entro trenta
 * giorni, senza password, perché la serie era ancora in tabella e il nome risolveva verso chiunque
 * lo avesse adesso.
 */
class DeletingTheAccountForgetsEverythingTest {

    private final UUID userId = UUID.randomUUID();

    @Test
    @DisplayName("i dispositivi ricordati vengono dimenticati prima che la riga sparisca")
    void rememberedDevicesGoFirst() {
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        PersistentTokenRepository devices = mock(PersistentTokenRepository.class);
        UserAccount account = mock(UserAccount.class);
        when(account.getEmail()).thenReturn("atleta@example.com");
        when(accounts.findById(userId)).thenReturn(Optional.of(account));
        UserService users = new UserService(accounts, mock(UserDisciplineRepository.class),
                mock(UserGoalRepository.class), new WeightGuardrail(), mock(PasswordEncoder.class),
                mock(IdGenerator.class), devices, mock(DashboardService.class),
                mock(WeightLogService.class), mock(AthleteClock.class));

        users.deleteAccount(userId);

        // Prima, perche' dopo non c'e' piu' niente da cui leggere l'email.
        var order = inOrder(devices, accounts);
        order.verify(devices).removeUserTokens("atleta@example.com");
        order.verify(accounts).deleteTheAccountRow(userId);
    }

    /**
     * L'ordine della cancellazione (verifiche del taglio 9, 27/09). Prima Strava veniva scollegata e i file
     * cancellati per primi, e poi la transazione cominciava da {@code DELETE FROM users}: con un {@code .FIT} in
     * importazione era un deadlock, e l'account restava - scollegato e senza i suoi file. Ora i due cancelli per
     * primi dentro la transazione, le ricevute di Strava con loro, e quello che sta fuori dal database - i file e
     * la revoca su Strava - solo dopo il commit. Le due transazioni intrecciate sono in
     * {@code AnAccountDeletionWaitsForTheWorkInFlightIT}.
     */
    @Test
    @DisplayName("i cancelli per primi nella transazione; i file e la revoca a Strava dopo il commit")
    void theGatesFirstAndTheOutsideAfter() {
        UserService users = mock(UserService.class);
        var profile = mock(app.hybrx.dto.AthleteProfile.class);
        when(profile.email()).thenReturn("a@example.com");
        when(users.findProfile(userId)).thenReturn(Optional.of(profile));
        when(users.deleteAccount(userId)).thenReturn(true);
        when(users.findForAuthentication(any())).thenReturn(Optional.of(
                new app.hybrx.dto.AuthenticationView(userId, "a@example.com", "A",
                        app.hybrx.model.Role.USER, "{bcrypt}hash", app.hybrx.model.AccountStatus.ACTIVE)));
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.matches(anyString(), any())).thenReturn(true);
        StravaSyncService strava = mock(StravaSyncService.class);
        var connection = mock(app.hybrx.dto.StravaConnection.class);
        when(strava.connectionOf(userId)).thenReturn(Optional.of(connection));
        AccountResetRepository erasure = mock(AccountResetRepository.class);
        TelemetryQueryService charts = mock(TelemetryQueryService.class);
        DashboardService dashboard = mock(DashboardService.class);
        FitFileStorage storage = mock(FitFileStorage.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        GdprService gdpr = new GdprService(users, erasure, dashboard, charts,
                storage, encoder, strava, transactions);

        assertThat(gdpr.deleteAccount(userId, "la-password")).isEqualTo(GdprService.Deletion.DELETED);

        var order = inOrder(strava, transactions, erasure, users, charts, dashboard, storage);
        order.verify(strava).connectionOf(userId);
        order.verify(transactions).getTransaction(any());
        // Un DELETE solo, a cascata su un anno di telemetria: oltre i trenta secondi di ogni
        // connessione, e non deve fallire (scan S-135).
        order.verify(erasure).allowALongErasure();
        // I cancelli per primi: un lavoro in corso finisce, e se ne va con l'account.
        order.verify(erasure).takeTheGates(userId);
        // Le ricevute chiavate sull'id Strava: nessuna cascata le raggiunge (M-3).
        order.verify(strava).forgetReceiptsOf(connection);
        order.verify(users).deleteAccount(userId);
        order.verify(transactions).commit(any());
        // Le memorie, dopo il commit: prima, una richiesta nello stesso istante le ripopolava da
        // righe che stavano per sparire. I grafici (S-137) e, fino al 24/09 dimenticata, la home.
        order.verify(charts).forget(userId);
        order.verify(dashboard).invalidate(userId);
        // Fuori dal database, dopo: una cancellazione fallita lascia l'account intero, collegato e con i
        // suoi file. La revoca fuori dalla transazione, perché dentro teneva occupata una delle
        // connessioni al database fino a ~26 s (scan, giro 3, S-178).
        order.verify(storage).deleteAllFor(userId);
        order.verify(strava).revoke(connection);
        // E solo lì: una volta ciascuno, nessuno dei due prima della transazione.
        verify(storage).deleteAllFor(userId);
        verify(strava).revoke(connection);
        verify(strava, org.mockito.Mockito.never()).disconnect(any());
    }

    /**
     * E la tabella dei dispositivi si svuota anche da sola, con la stessa finestra del cookie: i
     * trenta giorni erano una proprietà del solo cookie, mai della riga.
     */
    @Test
    @DisplayName("di notte i dispositivi non usati da trenta giorni vengono tolti dalla tabella")
    void staleDevicesArePurgedNightly() {
        RememberedDeviceRepository devices = mock(RememberedDeviceRepository.class);
        NightlyJobs jobs = new NightlyJobs(
                mock(app.hybrx.repository.UserActivitySummaryRepository.class),
                mock(DashboardService.class), mock(PlannedSessionService.class),
                mock(WeightLogService.class), mock(DailyCheckInService.class),
                mock(NutritionService.class), mock(MemoryService.class), mock(CoachClient.class),
                mock(ChatCompactionService.class), mock(AthleteLanguage.class),
                mock(HabitSentences.class), mock(AiMetrics.class), mock(TrainingHistoryService.class),
                mock(AthleteClock.class), mock(app.hybrx.repository.AiCallRepository.class), devices, 30);

        Instant before = Instant.now();
        jobs.purgeStaleRememberedDevices();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(devices).deleteUnusedBefore(cutoff.capture(), org.mockito.ArgumentMatchers.anyInt());
        assertThat(Duration.between(cutoff.getValue(), before))
                .as("trenta giorni, gli stessi del cookie")
                .isBetween(Duration.ofDays(30).minusSeconds(5), Duration.ofDays(30).plusSeconds(5));
    }

    /** E le ricevute PENDING di chi non ha piu' una connessione non restano per sempre. */
    @Test
    @DisplayName("la pulizia delle ricevute toglie anche le PENDING senza piu' connessione")
    void orphanedPendingReceiptsArePurged() {
        StravaEventQueue queue = mock(StravaEventQueue.class);
        StravaEventPoller poller = new StravaEventPoller(queue, mock(StravaSyncService.class),
                (short) 4);

        poller.purgeOldReceipts();

        verify(queue).purgeSettledBefore(any(), org.mockito.ArgumentMatchers.anyInt());
        verify(queue).purgeOrphanedPending(org.mockito.ArgumentMatchers.anyInt());
    }
}
