package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.ConsentRow;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthStepsUpload;
import app.myono.dto.HealthStepsView;
import app.myono.model.PhoneRead;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthSleepRepository;
import app.myono.repository.HealthStepsRepository;

/**
 * «I tuoi consensi» (23/10): una lettura spenta non si scrive, quello che è arrivato resta, e la pagina dice lo stato di
 * ciascuna. Luca: «Ferma solo la lettura».
 *
 * <p>Il server non si fida della pagina: una pagina aperta da prima dello spegnimento manda ancora, e il caricamento guarda
 * quello che il database dice spento prima di scrivere.
 */
class ASwitchedOffReadingIsNotWrittenTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-23T08:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 23);

    private static Map<PhoneRead, Instant> off(PhoneRead... reads) {
        var off = new EnumMap<PhoneRead, Instant>(PhoneRead.class);
        for (PhoneRead read : reads) {
            off.put(read, NOW.minusSeconds(3600));
        }
        return off;
    }

    private static HealthStepsUpload stepsWithCalories() {
        return new HealthStepsUpload("ticket", true, "HEALTHKIT",
                List.of(new HealthStepsUpload.Day(TODAY, 4200, 310, 1500)));
    }

    @Test
    @DisplayName("i passi spenti non si scrivono, e non si chiede nemmeno il cancello del consenso")
    void stepsOffWriteNothing() {
        var repository = mock(HealthStepsRepository.class);
        var consents = mock(HealthConsentRepository.class);
        when(consents.switchedOff(ATHLETE)).thenReturn(off(PhoneRead.STEPS));
        new HealthStepsService(repository, consents, true).save(ATHLETE, stepsWithCalories(), "Europe/Rome", NOW,
                HealthReadPlan.windows(ZoneId.of("Europe/Rome"), NOW));
        verifyNoInteractions(repository);
        verify(consents, never()).readUnderConsent(any(), anyString(), any());
    }

    @Test
    @DisplayName("le calorie spente: i passi si scrivono, le calorie no - null, e quelle di prima restano")
    @SuppressWarnings("unchecked")
    void caloriesOffKeepTheSteps() {
        var repository = mock(HealthStepsRepository.class);
        var consents = mock(HealthConsentRepository.class);
        when(consents.switchedOff(ATHLETE)).thenReturn(off(PhoneRead.ENERGY));
        when(consents.readUnderConsent(eq(ATHLETE), eq(HealthConsentRepository.STEPS), any())).thenReturn(true);
        new HealthStepsService(repository, consents, true).save(ATHLETE, stepsWithCalories(), "Europe/Rome", NOW,
                HealthReadPlan.windows(ZoneId.of("Europe/Rome"), NOW));
        ArgumentCaptor<List<HealthStepsUpload.Day>> days = ArgumentCaptor.forClass(List.class);
        verify(repository).save(eq(ATHLETE), eq("HEALTHKIT"), eq("Europe/Rome"), eq(NOW), days.capture());
        assertThat(days.getValue()).containsExactly(new HealthStepsUpload.Day(TODAY, 4200, null, null));
    }

    @Test
    @DisplayName("le calorie senza il loro consenso (25/10, V175): i passi si scrivono, le calorie no; con il consenso sì")
    @SuppressWarnings("unchecked")
    void caloriesWithoutTheirConsentKeepTheSteps() {
        var repository = mock(HealthStepsRepository.class);
        var consents = mock(HealthConsentRepository.class);
        when(consents.switchedOff(ATHLETE)).thenReturn(off());
        when(consents.readUnderConsent(eq(ATHLETE), eq(HealthConsentRepository.STEPS), any())).thenReturn(true);
        when(consents.grantedAt(ATHLETE)).thenReturn(Map.of(HealthConsentRepository.STEPS, NOW));
        var service = new HealthStepsService(repository, consents, true);
        service.save(ATHLETE, stepsWithCalories(), "Europe/Rome", NOW, HealthReadPlan.windows(ZoneId.of("Europe/Rome"), NOW));
        ArgumentCaptor<List<HealthStepsUpload.Day>> days = ArgumentCaptor.forClass(List.class);
        verify(repository).save(eq(ATHLETE), eq("HEALTHKIT"), eq("Europe/Rome"), eq(NOW), days.capture());
        assertThat(days.getValue()).containsExactly(new HealthStepsUpload.Day(TODAY, 4200, null, null));

        when(consents.grantedAt(ATHLETE)).thenReturn(Map.of(HealthConsentRepository.STEPS, NOW,
                HealthConsentRepository.ENERGY, NOW));
        service.save(ATHLETE, stepsWithCalories(), "Europe/Rome", NOW, HealthReadPlan.windows(ZoneId.of("Europe/Rome"), NOW));
        verify(repository, org.mockito.Mockito.times(2)).save(eq(ATHLETE), eq("HEALTHKIT"), eq("Europe/Rome"), eq(NOW),
                days.capture());
        assertThat(days.getValue()).as("con il consenso le calorie arrivano").isEqualTo(stepsWithCalories().days());
    }

    @Test
    @DisplayName("il sonno spento non si scrive")
    void sleepOffWritesNothing() {
        var repository = mock(HealthSleepRepository.class);
        var consents = mock(HealthConsentRepository.class);
        when(consents.isOff(ATHLETE, PhoneRead.SLEEP)).thenReturn(true);
        new HealthSleepService(repository, consents, true).save(ATHLETE,
                new HealthSleepUpload("ticket", true, "HEALTHKIT", List.of()), "Europe/Rome", NOW, List.of());
        verifyNoInteractions(repository);
        verify(consents, never()).readUnderConsent(any(), anyString(), any());
    }

    @Test
    @DisplayName("la home: con i passi spenti niente «0 passi» inventato, e niente «calorie non ancora arrivate»")
    void theHomeDoesNotPromiseWhatIsOff() {
        var repository = mock(HealthStepsRepository.class);
        var consents = mock(HealthConsentRepository.class);
        var service = new HealthStepsService(repository, consents, true);
        when(repository.latest(ATHLETE)).thenReturn(Optional.of(
                new HealthStepsView("HEALTHKIT", TODAY.minusDays(1), "Europe/Rome", 7212)));
        when(repository.ofDay(ATHLETE, TODAY)).thenReturn(Optional.empty());
        when(repository.sendsEnergySince(eq(ATHLETE), any())).thenReturn(true);

        when(consents.isOff(ATHLETE, PhoneRead.STEPS)).thenReturn(true);
        assertThat(service.forTheHome(ATHLETE, TODAY)).as("spenti, e di oggi non è arrivato niente").isEmpty();

        when(consents.switchedOff(ATHLETE)).thenReturn(off(PhoneRead.ENERGY));
        assertThat(service.sendsEnergy(ATHLETE, TODAY)).as("calorie spente").isFalse();
        when(consents.switchedOff(ATHLETE)).thenReturn(off(PhoneRead.STEPS));
        assertThat(service.sendsEnergy(ATHLETE, TODAY)).as("passi spenti, e le calorie viaggiano con loro").isFalse();
        when(consents.switchedOff(ATHLETE)).thenReturn(off());
        assertThat(service.sendsEnergy(ATHLETE, TODAY)).isTrue();
    }

    @Test
    @DisplayName("la pagina: concesso con la data, spento con la sua, le calorie ferme con i passi spenti, mai concesso")
    void theRowsSayEachState() {
        var consents = mock(HealthConsentRepository.class);
        Instant given = Instant.parse("2026-10-17T09:00:00Z");
        when(consents.grantedAt(ATHLETE)).thenReturn(Map.of(HealthConsentRepository.STEPS, given,
                HealthConsentRepository.ENERGY, given, HealthConsentRepository.WORKOUTS, given));
        when(consents.switchedOff(ATHLETE)).thenReturn(off(PhoneRead.STEPS, PhoneRead.LOCATION));
        List<ConsentRow> rows = new HealthConsentService(consents, true).phoneRows(ATHLETE);
        assertThat(rows).extracting(ConsentRow::read).containsExactly(PhoneRead.values());
        assertThat(rows).extracting(ConsentRow::state).containsExactly(ConsentRow.State.OFF, ConsentRow.State.WAITS,
                ConsentRow.State.NOT_GIVEN, ConsentRow.State.NOT_GIVEN, ConsentRow.State.ON, ConsentRow.State.OFF);
        assertThat(rows.get(4).since()).isEqualTo(given);

        // Un consenso per lettura (25/10, V175): i passi concessi e le calorie no, le calorie chiedono il loro; e
        // «Sincronizza» legge solo quello che è concesso e acceso.
        when(consents.grantedAt(ATHLETE)).thenReturn(Map.of(HealthConsentRepository.STEPS, given,
                HealthConsentRepository.SLEEP, given));
        when(consents.switchedOff(ATHLETE)).thenReturn(off(PhoneRead.SLEEP));
        var service = new HealthConsentService(consents, true);
        assertThat(service.phoneRows(ATHLETE)).extracting(ConsentRow::state).containsExactly(ConsentRow.State.ON,
                ConsentRow.State.NOT_GIVEN, ConsentRow.State.OFF, ConsentRow.State.NOT_GIVEN, ConsentRow.State.NOT_GIVEN,
                ConsentRow.State.ON);
        assertThat(service.readable(ATHLETE)).as("i passi soli: il sonno è spento, il resto non concesso, il GPS non è suo")
                .containsExactly(PhoneRead.STEPS);

        when(consents.switchedOff(ATHLETE)).thenReturn(off());
        assertThat(new HealthConsentService(consents, false).phoneRows(ATHLETE))
                .as("pilota spento: le letture del telefono non si fanno per nessuno, resta il GPS")
                .extracting(ConsentRow::read).containsExactly(PhoneRead.LOCATION);
    }
}
