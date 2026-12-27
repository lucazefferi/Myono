package app.myono.service;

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

import app.myono.model.UserAccount;
import app.myono.repository.AccountResetRepository;
import app.myono.repository.RememberedDeviceRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

/**
 * Cancellare l'account cancella anche ciò che nessuna cascade raggiunge.
 *
 * <p>Il javadoc di {@code deleteAccount} diceva «every row that belongs to it», e una tabella non ha una
 * chiave esterna da cui ereditare la cancellazione: {@code persistent_logins}, che è di Spring ed è chiavata
 * sull'email come testo. Audit di sicurezza di settembre 2026, M-2. (La seconda era {@code provider_events},
 * chiavata sull'id di una fonte esterna, M-3: è uscita con quella fonte, DECISIONI 2026-10-19 (9).)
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
                mock(WeightLogService.class), mock(AthleteClock.class), mock(PlatformTransactionManager.class));

        users.deleteAccount(userId);

        // Prima, perche' dopo non c'e' piu' niente da cui leggere l'email.
        var order = inOrder(devices, accounts);
        order.verify(devices).removeUserTokens("atleta@example.com");
        order.verify(accounts).deleteTheAccountRow(userId);
    }

    /**
     * L'ordine della cancellazione (verifiche del taglio 9, 27/09). Prima i file venivano cancellati per primi, e
     * poi la transazione cominciava da {@code DELETE FROM users}: con un {@code .FIT} in importazione era un
     * deadlock, e l'account restava senza i suoi file. Ora i due cancelli per primi dentro la transazione, e
     * quello che sta fuori dal database - i file - solo dopo il commit. Le due transazioni intrecciate sono in
     * {@code AnAccountDeletionWaitsForTheWorkInFlightIT}.
     */
    @Test
    @DisplayName("i cancelli per primi nella transazione; i file dopo il commit")
    void theGatesFirstAndTheOutsideAfter() {
        UserService users = mock(UserService.class);
        var profile = mock(app.myono.dto.AthleteProfile.class);
        when(profile.email()).thenReturn("a@example.com");
        when(users.findProfile(userId)).thenReturn(Optional.of(profile));
        when(users.deleteAccount(userId)).thenReturn(true);
        when(users.findForAuthentication(any())).thenReturn(Optional.of(
                new app.myono.dto.AuthenticationView(userId, "a@example.com", "A",
                        app.myono.model.Role.USER, "{bcrypt}hash", app.myono.model.AccountStatus.ACTIVE)));
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.matches(anyString(), any())).thenReturn(true);
        AccountResetRepository erasure = mock(AccountResetRepository.class);
        TelemetryQueryService charts = mock(TelemetryQueryService.class);
        DashboardService dashboard = mock(DashboardService.class);
        SixMonths sixMonths = mock(SixMonths.class);
        FitFileStorage storage = mock(FitFileStorage.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        YearRecapService yearRecap = mock(YearRecapService.class);
        GdprService gdpr = new GdprService(users, erasure, dashboard, charts, sixMonths, yearRecap,
                storage, encoder, transactions);

        assertThat(gdpr.deleteAccount(userId, "la-password")).isEqualTo(GdprService.Deletion.DELETED);

        var order = inOrder(transactions, erasure, users, charts, dashboard, sixMonths, yearRecap, storage);
        order.verify(transactions).getTransaction(any());
        // Un DELETE solo, a cascata su un anno di telemetria: oltre i trenta secondi di ogni
        // connessione, e non deve fallire (scan S-135).
        order.verify(erasure).allowALongErasure();
        // I cancelli per primi: un lavoro in corso finisce, e se ne va con l'account.
        order.verify(erasure).takeTheGates(userId);
        order.verify(users).deleteAccount(userId);
        order.verify(transactions).commit(any());
        // Le memorie, dopo il commit: prima, una richiesta nello stesso istante le ripopolava da
        // righe che stavano per sparire. I grafici (S-137) e, fino al 24/09 dimenticata, la home.
        order.verify(charts).forget(userId);
        order.verify(dashboard).invalidate(userId);
        // The coach's summary of six months: for six hours after «Ricomincia da zero» it still had it (audit, 25/12).
        order.verify(sixMonths).forget(userId);
        order.verify(yearRecap).forget(userId);
        // Fuori dal database, dopo: una cancellazione fallita lascia l'account intero, con i suoi file.
        order.verify(storage).deleteAllFor(userId);
        // E solo lì: una volta, non prima della transazione.
        verify(storage).deleteAllFor(userId);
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
                mock(app.myono.repository.UserActivitySummaryRepository.class),
                mock(DashboardService.class), mock(PlannedSessionService.class),
                mock(WeightLogService.class), mock(DailyCheckInService.class),
                mock(NutritionService.class), mock(HealthSleepService.class), mock(HealthStepsService.class), mock(MemoryService.class), mock(CoachClient.class),
                mock(ChatCompactionService.class), mock(AthleteLanguage.class),
                mock(HabitSentences.class), mock(TrainingHistoryService.class),
                mock(AthleteClock.class), mock(app.myono.repository.AiCallRepository.class), devices, mock(app.myono.repository.MorningCheckRepository.class), 30);

        Instant before = Instant.now();
        jobs.purgeStaleRememberedDevices();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(devices).deleteUnusedBefore(cutoff.capture(), org.mockito.ArgumentMatchers.anyInt());
        assertThat(Duration.between(cutoff.getValue(), before))
                .as("trenta giorni, gli stessi del cookie")
                .isBetween(Duration.ofDays(30).minusSeconds(5), Duration.ofDays(30).plusSeconds(5));
    }
}
