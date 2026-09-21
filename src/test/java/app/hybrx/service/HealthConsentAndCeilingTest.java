package app.hybrx.service;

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
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.dto.HealthWorkoutWindow;
import app.hybrx.model.Accent;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.repository.HealthStepsRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

/**
 * Il consenso alla lettura dei dati sanitari, e il tetto a quanto se ne tiene.
 *
 * <p><b>Il consenso.</b> Nella pagina c'era una casella, e una casella e' una cosa che decide il
 * mittente: abilitava un bottone e non arrivava da nessuna parte. Il server accettava l'upload che
 * fosse stata spuntata o no, e dopo nessuno poteva dire quando l'atleta avesse acconsentito —
 * mentre l'art. 7(1) chiede al titolare di essere in grado di dimostrarlo, e questi sono dati
 * dell'art. 9. Adesso l'affermazione viaggia con l'upload, il server rifiuta senza, e quello che
 * resta e' la cosa piu' piccola che risponde alla domanda: un atleta, un ambito, un momento.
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
    @DisplayName("i passi salvati lasciano dietro il momento in cui l'atleta ha acconsentito")
    void savingStepsRecordsTheConsent() {
        var repository = mock(HealthStepsRepository.class);
        var service = new HealthStepsService(repository, consents, true);
        var plan = HealthReadPlan.windows(ZoneId.of("UTC"), NOW);
        var day = new HealthStepsUpload.Day(plan.get(plan.size() - 1).date(), 4200);

        service.save(USER, new HealthStepsUpload("ticket", true, "HEALTHKIT", List.of(day)),
                "UTC", NOW, plan);

        verify(consents).record(USER, HealthConsentRepository.STEPS, NOW);
        verify(repository).save(eq(USER), eq("HEALTHKIT"), eq("UTC"), eq(NOW), any(), any());
    }

    @Test
    @DisplayName("cancellare quello che e' stato importato ritira anche il consenso")
    void erasingWithdrawsTheConsent() {
        var repository = mock(HealthStepsRepository.class);
        new HealthStepsService(repository, consents, true).delete(USER);

        verify(repository).deleteForUser(USER);
        verify(consents).revoke(USER, HealthConsentRepository.STEPS);
    }

    @Test
    @DisplayName("e lo stesso vale per gli allenamenti, che hanno il loro ambito")
    void workoutsHaveTheirOwnScope() {
        workoutService(0).delete(USER, "HEALTHKIT");

        verify(consents).revoke(USER, HealthConsentRepository.WORKOUTS);
        verify(consents, never()).revoke(USER, HealthConsentRepository.STEPS);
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
    @DisplayName("sotto il tetto passa, e l'import lascia il consenso degli allenamenti")
    void theCeilingLetsOrdinaryImportsThrough() {
        assertThat(workoutService(10).save(USER, upload(), window())).isEqualTo(1);

        verify(consents).record(eq(USER), eq(HealthConsentRepository.WORKOUTS), any());
    }

    private HealthWorkoutService workoutService(long alreadyStored) {
        var activities = mock(ActivityService.class);
        var load = mock(TrainingLoadCalculator.class);
        var users = mock(UserService.class);
        when(users.getProfile(USER)).thenReturn(profile());
        when(load.calculate(any(), any(), any(), any())).thenReturn(42.0);
        when(activities.countFromSource(eq(USER), anyString())).thenReturn(alreadyStored);
        when(activities.existingSourceIds(eq(USER), anyString(), any())).thenReturn(Set.of());
        when(activities.createKnownNewWithResult(eq(USER), any(), any(), any(), any()))
                .thenReturn(new ActivityService.WriteResult(
                        UUID.randomUUID(), ActivityService.WriteDisposition.CREATED));
        return new HealthWorkoutService(activities, load, users,
                mock(ApplicationEventPublisher.class), consents);
    }

    private static HealthWorkoutUpload upload() {
        return new HealthWorkoutUpload("ticket", true, "HEALTHKIT",
                List.of(new HealthWorkoutUpload.Workout("apple-1", "Morning Run",
                        "com.apple.health", NOW.minusSeconds(3600), NOW, "RUNNING", 3500,
                        10_000d, 145, 171, 245, 510, 176d, 52d, 620, NOW)));
    }

    private static HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minusSeconds(30 * 86400L), NOW);
    }

    private static AthleteProfile profile() {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                new BigDecimal("80"), new BigDecimal("180"), (short) 190,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, false);
    }
}
