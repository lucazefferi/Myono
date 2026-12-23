package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import app.myono.dto.AthleteNow;
import app.myono.model.BodyArea;
import app.myono.repository.EffortRepository;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PainReportRepository.PainReport;
import app.myono.repository.UserAccountRepository;

/**
 * Quello che la Home ha già letto non si rilegge (15/11, DA-FARE §83): il sesso per la carta dello sforzo, dal profilo
 * della richiesta, e i dolori aperti per l'impronta del coach, letti per «Come va?». Le due forme danno lo stesso
 * risultato di prima; la differenza è una lettura in meno a ogni apertura della Home, misurata da
 * {@code TheHomeCountsItsQueriesIT}.
 */
class TheHomeHandsOverWhatItReadTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("la carta dello sforzo con il sesso del profilo non legge l'account; senza, lo legge come prima")
    void theEffortCardTakesTheSex() {
        EffortRepository efforts = mock(EffortRepository.class);
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(efforts.waiting(any(), any(), any())).thenReturn(Optional.of(
                new EffortRepository.Waiting(UUID.randomUUID(), "Corsa lenta", "running", Instant.now())));
        EffortAsk ask = new EffortAsk(efforts, accounts, new StaticMessageSource(), mock(AthleteClock.class),
                mock(DashboardService.class));
        AthleteNow now = AthleteNow.in(ZoneId.of("Europe/Rome"));

        assertThat(ask.waiting(ATHLETE, now, List.of(), Locale.ITALIAN, true)).get()
                .extracting(EffortAsk.Card::female).isEqualTo(true);
        verify(accounts, never()).findById(any());

        ask.waiting(ATHLETE, now, List.of(), Locale.ITALIAN);
        verify(accounts).findById(ATHLETE);
    }

    @Test
    @DisplayName("l'impronta dei dolori con i dolori della pagina non li rilegge, e dà la stessa impronta")
    void theFingerprintTakesThePains() {
        PainReportRepository pains = mock(PainReportRepository.class);
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        List<PainReport> open = List.of(new PainReport(BodyArea.values()[0], BodyArea.Side.values()[0], 6,
                LocalDate.of(2026, 11, 10), Instant.parse("2026-11-14T08:00:00Z"), null));
        when(pains.openFor(ATHLETE)).thenReturn(open);
        OpenInjuries injuries = new OpenInjuries(history, pains);

        String handed = injuries.fingerprint(ATHLETE, open);
        verify(pains, never()).openFor(any());
        assertThat(injuries.fingerprint(ATHLETE, null)).as("la stessa impronta letta qui").isEqualTo(handed);
    }

    /** Every home draws the silhouette since 23/12: what hurts is in the coach's fingerprint too, and it was read for each. */
    @Test
    @DisplayName("l'impronta del coach e la sagoma leggono gli infortuni una volta per pagina, e i dolori li hanno dalla pagina")
    void whatHurtsIsReadOnce() {
        PainReportRepository pains = mock(PainReportRepository.class);
        HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
        LocalDate today = LocalDate.of(2026, 12, 23);
        List<PainReport> open = List.of(new PainReport(BodyArea.KNEE, BodyArea.Side.LEFT, 3, today, Instant.parse("2026-12-23T08:00:00Z"),
                null));
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        OpenInjuries injuries = new OpenInjuries(history, pains);
        OnePageReads page = OnePageReads.of(ATHLETE, mock(WeekAvailabilityService.class), mock(DailyCheckInService.class));

        injuries.fingerprint(ATHLETE, open, today, page);
        assertThat(injuries.hurting(ATHLETE, today, open, page)).containsExactly(
                new OpenInjuries.Hurt(BodyArea.KNEE, BodyArea.Side.LEFT, 3, false, false));
        verify(history, org.mockito.Mockito.times(1)).openInjuries(ATHLETE);
        verify(pains, never()).openFor(any());
    }
}
