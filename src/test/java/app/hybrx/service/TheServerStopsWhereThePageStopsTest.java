package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.AthleteRecord;
import app.hybrx.model.AthleteResult;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.EventKind;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.ProgrammeFeedback;
import app.hybrx.model.RaceGoal;
import app.hybrx.repository.AthleteEventRepository;
import app.hybrx.repository.AthleteInjuryRepository;
import app.hybrx.repository.AthleteRecordRepository;
import app.hybrx.repository.AthleteResultRepository;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.ProgrammeFeedbackRepository;
import app.hybrx.security.DatabaseUserDetailsService;

/**
 * Il server si ferma dove si ferma la pagina, nei punti in cui prima non si fermava.
 *
 * <p>La pagina taglia mentre si scrive ({@code th:maxlength} da {@link TextLimits}), ma una richiesta
 * la puo' scrivere chiunque. Qui, prima, il testo arrivava intero alla colonna: il nome di un
 * infortunio {@code VARCHAR(120)}, il nome di un record, la nota del feedback sul programma
 * {@code VARCHAR(600)} - e una colonna superata e' un 500. I numeri scritti come testo arrivavano
 * interi al loro lettore. Viste fallire tutte sul codice di prima.
 *
 * <p>Il resto dei limiti il server li applicava gia'; che siano gli stessi numeri della pagina lo
 * tiene {@code EveryTextFieldIsBoundOnBothSidesTest}.
 */
class TheServerStopsWhereThePageStopsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 14);

    @Test
    @DisplayName("un infortunio: nome e nota tagliati alle loro colonne, non un 500")
    void anInjuryIsCut() {
        AthleteInjuryRepository injuries = mock(AthleteInjuryRepository.class);
        history(injuries, mock(AthleteRecordRepository.class))
                .hurt(ATHLETE, "n".repeat(500), TODAY, "x".repeat(5000));

        ArgumentCaptor<AthleteInjury> saved = ArgumentCaptor.forClass(AthleteInjury.class);
        verify(injuries).save(saved.capture());
        assertThat(saved.getValue().getName()).hasSize(TextLimits.INJURY_NAME);
        assertThat(saved.getValue().getNote()).hasSize(TextLimits.INJURY_NOTE);
    }

    @Test
    @DisplayName("un record: il nome tagliato alla sua colonna, e un valore piu' lungo della casella rifiuta tutto")
    void aRecordIsCut() {
        AthleteRecordRepository records = mock(AthleteRecordRepository.class);
        HistoryAndRecordsService history = history(mock(AthleteInjuryRepository.class), records);

        assertThat(history.declare(ATHLETE, new app.hybrx.dto.RecordForm("gym", "p".repeat(500), null,
                "100", null, null, null, null, TODAY))).isEqualTo(HistoryAndRecordsService.RecordOutcome.SAVED);
        ArgumentCaptor<AthleteRecord> saved = ArgumentCaptor.forClass(AthleteRecord.class);
        verify(records).save(saved.capture());
        assertThat(saved.getValue().getLabel()).hasSize(TextLimits.RECORD_LABEL);

        // Un valore vero, ma con piu' cifre di quante la casella ne lasci scrivere: non ha la forma, e
        // dal 27/09 (taglio 8, D4) il modulo e' rifiutato con la frase - niente scritto, com'era, ma
        // non piu' in silenzio.
        assertThat(history.declare(ATHLETE, new app.hybrx.dto.RecordForm("gym", "Panca", null,
                "0".repeat(TextLimits.RECORD_VALUE) + "1", null, null, null, null, TODAY)))
                .isEqualTo(HistoryAndRecordsService.RecordOutcome.UNREADABLE);
        verify(records).save(any());
    }

    @Test
    @DisplayName("il feedback sul programma: la nota tagliata a VARCHAR(600), non un 500 che annulla tutto")
    void theProgrammeFeedbackIsCut() {
        MacroCycleRepository cycles = mock(MacroCycleRepository.class);
        ProgrammeFeedbackRepository notes = mock(ProgrammeFeedbackRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        MacroCycle cycle = new MacroCycle(ATHLETE, RaceGoal.values()[0], TODAY, TODAY.plusWeeks(11).plusDays(6));
        cycle.startFrom((short) 5, null, new BigDecimal("40"), (short) 285);
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE)).thenReturn(Optional.of(cycle));
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        ProgrammeService programme = new ProgrammeService(new MacroCycleService(cycles, clock, true), cycles,
                notes, mock(app.hybrx.repository.PlannedSessionRepository.class),
                mock(PlannedSessionService.class), clock,
                new WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class)));

        programme.applyFeedback(ATHLETE, 1, ProgrammeAdjustment.values()[0], "f".repeat(5000));

        ArgumentCaptor<ProgrammeFeedback> saved = ArgumentCaptor.forClass(ProgrammeFeedback.class);
        verify(notes).save(saved.capture());
        assertThat((String) org.springframework.test.util.ReflectionTestUtils.getField(saved.getValue(), "note"))
                .hasSize(TextLimits.PROGRAMME_FEEDBACK);
    }

    /**
     * Fino al 27/09 un numero troppo lungo «non si leggeva» e il risultato si scriveva con quel campo
     * vuoto - cioe' cancellava quello che c'era. La regola nuova (taglio 8, D7): un campo senza la sua
     * forma rifiuta il modulo intero, e niente si scrive.
     */
    @Test
    @DisplayName("un risultato di gara: un numero piu' lungo della sua casella rifiuta tutto, e non scrive niente")
    void aResultNumberLongerThanItsBoxIsNotRead() {
        UUID eventId = UUID.randomUUID();
        AthleteEventRepository events = mock(AthleteEventRepository.class);
        AthleteResultRepository results = mock(AthleteResultRepository.class);
        AthleteEvent race = mock(AthleteEvent.class);
        when(race.getKind()).thenReturn(EventKind.RACE);
        when(race.getEventOn()).thenReturn(TODAY);
        when(events.findByIdAndUserId(eventId, ATHLETE)).thenReturn(Optional.of(race));

        // «00042.195»: 42,195 km, ma in piu' caratteri di quanti la casella ne lasci scrivere.
        assertThat(new AthleteResultService(results, events, mock(DashboardService.class))
                .record(ATHLETE, eventId, new app.hybrx.dto.RaceResultForm("3", "30", "00",
                        "0".repeat(TextLimits.RESULT_DISTANCE_KM) + "42", null, null, null)))
                .isEqualTo(AthleteResultService.Outcome.UNREADABLE);

        verify(results, never()).claim(any(), any(), any(), any(), any());
        verify(results, never()).save(any());
    }

    @Test
    @DisplayName("l'accesso: un indirizzo piu' lungo di users.email non va nemmeno a cercarlo")
    void aLoginLongerThanAnyEmailIsNotLookedUp() {
        UserService users = mock(UserService.class);
        DatabaseUserDetailsService login = new DatabaseUserDetailsService(users);

        assertThatThrownBy(() -> login.loadUserByUsername("a".repeat(TextLimits.EMAIL) + "@x.it"))
                .isInstanceOf(UsernameNotFoundException.class);
        verify(users, never()).findForAuthentication(any());
    }

    private static HistoryAndRecordsService history(AthleteInjuryRepository injuries,
            AthleteRecordRepository records) {
        return new HistoryAndRecordsService(mock(app.hybrx.repository.ActivityQueryRepository.class),
                mock(app.hybrx.repository.GymRecordRepository.class), records, injuries,
                mock(app.hybrx.repository.HiddenRecordRepository.class), CatalogLinks.EMPTY_CATALOG, event -> { });
    }
}
