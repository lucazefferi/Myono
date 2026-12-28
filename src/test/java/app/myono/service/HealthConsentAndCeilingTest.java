package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.AthleteProfile;
import app.myono.dto.HealthStepsUpload;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthStepsRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

/**
 * Il consenso alla lettura dei dati sanitari, e il tetto a quanto se ne tiene.
 *
 * <p><b>Il consenso.</b> Nella pagina c'era una casella, e una casella e' una cosa che decide il
 * mittente: abilitava un bottone e non arrivava da nessuna parte. Il server accettava l'upload che
 * fosse stata spuntata o no, e dopo nessuno poteva dire quando l'atleta avesse acconsentito —
 * mentre l'art. 7(1) chiede al titolare di essere in grado di dimostrarlo, e questi sono dati
 * dell'art. 9. Adesso il consenso si scrive quando l'atleta risponde, quello che resta e' la cosa piu'
 * piccola che risponde alla domanda - un atleta, un ambito, un momento - e dal taglio 9 (27/09, D6) e'
 * il cancello di ogni caricamento: una lettura aggiorna un consenso che c'e', al testo di oggi, e senza
 * non scrive niente. Prima lo scriveva lei se mancava, e una pagina rimasta aperta ridava il consenso
 * appena ritirato.
 *
 * <p><b>Il tetto.</b> I limiti per richiesta limitano una raffica e non dicono niente di una
 * storia: sei richieste al minuto da cento riepiloghi sono trentaseimila righe l'ora, e ognuna e'
 * un allenamento nello storico e una riga che leggono le interrogazioni della dashboard. Il
 * telefono non puo' produrle — la finestra e' di trenta giorni — quindi il tetto rifiuta soltanto
 * un client che non e' l'app.
 */
class HealthConsentAndCeilingTest {

    private static final UUID USER = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-15T12:00:00Z");

    private final HealthConsentRepository consents = mock(HealthConsentRepository.class);

    // ---------- il consenso ----------

    @Test
    @DisplayName("un upload senza il consenso dell'atleta non e' nemmeno valido")
    void anUploadWithoutConsentIsRefusedBeforeItIsRead() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            var day = new HealthStepsUpload.Day(LocalDate.of(2026, 9, 15), 100);

            for (Boolean consent : new Boolean[] {null, false}) {
                assertThat(validator.validate(
                        new HealthStepsUpload("ticket", consent, "HEALTHKIT", List.of(day))))
                        .as("consent=%s", consent)
                        .isNotEmpty();
            }
            assertThat(validator.validate(
                    new HealthStepsUpload("ticket", true, "HEALTHKIT", List.of(day))))
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("i passi si salvano sotto un consenso che c'e', e ne lasciano il momento")
    void savingStepsPassesTheGate() {
        var repository = mock(HealthStepsRepository.class);
        var service = new HealthStepsService(repository, consents, true);
        var plan = HealthReadPlan.windows(ZoneId.of("UTC"), NOW);
        var day = new HealthStepsUpload.Day(plan.get(plan.size() - 1).date(), 4200);
        when(consents.readUnderConsent(USER, HealthConsentRepository.STEPS, NOW)).thenReturn(true);

        service.save(USER, new HealthStepsUpload("ticket", true, "HEALTHKIT", List.of(day)),
                "UTC", NOW, plan);

        verify(consents).readUnderConsent(USER, HealthConsentRepository.STEPS, NOW);
        verify(repository).save(eq(USER), eq("HEALTHKIT"), eq("UTC"), eq(NOW), any());
    }

    @Test
    @DisplayName("senza il consenso i passi non si scrivono, anche con consent: true nel corpo")
    void withoutTheConsentNothingIsWritten() {
        var repository = mock(HealthStepsRepository.class);
        var service = new HealthStepsService(repository, consents, true);
        var plan = HealthReadPlan.windows(ZoneId.of("UTC"), NOW);
        var day = new HealthStepsUpload.Day(plan.get(plan.size() - 1).date(), 4200);

        assertThatThrownBy(() -> service.save(USER,
                new HealthStepsUpload("ticket", true, "HEALTHKIT", List.of(day)), "UTC", NOW, plan))
                .isInstanceOf(NoHealthConsent.class);
        verify(repository, never()).save(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("cancellare quello che e' stato importato ritira i consensi, per primi")
    void erasingWithdrawsTheConsentFirst() {
        var steps = mock(HealthStepsService.class);
        var sleep = mock(HealthSleepService.class);
        var activities = mock(ActivityService.class);
        var jobs = mock(app.myono.repository.ImportJobRepository.class);
        var heart = mock(HealthHeartService.class);
        var series = mock(TelemetryIntake.class);

        DashboardService dashboard = mock(DashboardService.class);
        new PhoneImports(consents, jobs, mock(app.myono.repository.AccountResetRepository.class), activities, steps, sleep,
                heart, mock(app.myono.repository.TrashRepository.class), series, mock(FitFileStorage.class),
                dashboard, mock(SixMonths.class)).eraseAll(USER);

        var order = org.mockito.Mockito.inOrder(consents, jobs, series, activities, steps, sleep, heart);
        order.verify(consents).revokeAll(USER);
        order.verify(jobs).forgetAllOf(USER);
        order.verify(series).forgetTheImports(USER);
        order.verify(activities).deleteAllImported(USER);
        order.verify(steps).delete(USER);
        order.verify(sleep).delete(USER);
        order.verify(heart).forget(USER);
        org.mockito.Mockito.verify(dashboard).invalidate(USER);
    }

    @Test
    @DisplayName("e un allenamento senza consenso non si scrive, e non prende il lucchetto del provider")
    void aWorkoutWithoutConsentIsNotWritten() {
        var activities = mock(ActivityService.class);
        var service = new HealthWorkoutService(activities, mock(TrainingLoadCalculator.class),
                mock(UserService.class), mock(ApplicationEventPublisher.class), consents,
                mock(app.myono.repository.ActivityLapRepository.class));

        assertThatThrownBy(() -> service.save(USER, upload(), window())).isInstanceOf(NoHealthConsent.class);
        verify(activities, never()).lockSource(any(), any());
    }

    // ---------- il tetto ----------

    @Test
    @DisplayName("oltre il tetto per provider l'import e' rifiutato e non scrive niente")
    void theCeilingRefusesBeforeWriting() {
        HealthWorkoutService service = workoutService(HealthWorkoutService.MAX_STORED_PER_PROVIDER);

        assertThatThrownBy(() -> service.save(USER, upload(), window()))
                .isInstanceOf(HealthWorkoutService.TooManyStored.class);
    }

    @Test
    @DisplayName("sotto il tetto passa, e l'import passa dal consenso degli allenamenti")
    void theCeilingLetsOrdinaryImportsThrough() {
        assertThat(workoutService(10).save(USER, upload(), window()).received()).isEqualTo(1);

        verify(consents).readUnderConsent(eq(USER), eq(HealthConsentRepository.WORKOUTS), any());
    }

    @Test
    @DisplayName("«No» sulla prima Home spegne le letture già concesse, e non scrive niente per quelle mai date")
    void aNoStopsWhatWasOn() {
        when(consents.grantedAt(USER)).thenReturn(java.util.Map.of(app.myono.model.PhoneRead.STEPS.consentScope(), NOW));
        when(consents.switchedOff(USER)).thenReturn(java.util.Map.of());
        new HealthConsentService(consents, true).switchAllOff(USER, NOW);
        verify(consents).switchTo(USER, app.myono.model.PhoneRead.STEPS, false, NOW);
        verify(consents, never()).switchTo(eq(USER), org.mockito.ArgumentMatchers.argThat(read -> read != app.myono.model.PhoneRead.STEPS),
                org.mockito.ArgumentMatchers.anyBoolean(), any());
    }

    private HealthWorkoutService workoutService(long alreadyStored) {
        var activities = mock(ActivityService.class);
        var load = mock(TrainingLoadCalculator.class);
        var users = mock(UserService.class);
        when(users.getProfile(USER)).thenReturn(profile());
        when(load.calculate(any(), any(), any(), any())).thenReturn(42.0);
        when(consents.readUnderConsent(eq(USER), eq(HealthConsentRepository.WORKOUTS), any())).thenReturn(true);
        when(activities.countFromSource(eq(USER), anyString())).thenReturn(alreadyStored);
        when(activities.alreadyObserved(eq(USER), anyString(), any())).thenReturn(java.util.Map.of());
        when(activities.createKnownNewWithResult(eq(USER), any(), any()))
                .thenReturn(new ActivityService.WriteResult(
                        UUID.randomUUID(), ActivityService.WriteDisposition.CREATED));
        return new HealthWorkoutService(activities, load, users,
                mock(ApplicationEventPublisher.class), consents, mock(app.myono.repository.ActivityLapRepository.class));
    }

    private static HealthWorkoutUpload upload() {
        return new HealthWorkoutUpload("ticket", true, "HEALTHKIT",
                List.of(new HealthWorkoutUpload.Workout("apple-1", "Morning Run",
                        NOW.minusSeconds(3600), NOW, "RUNNING", 3500,
                        10_000d, 145, 171, 245, 510, 176d, 52d, 620, null)));
    }

    private static HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minusSeconds(30 * 86400L), NOW);
    }

    private static AthleteProfile profile() {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                new BigDecimal("80"), new BigDecimal("180"), (short) 190,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.ATOMIC,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, null, app.myono.model.LookStyle.BENTO, false);
    }
}
