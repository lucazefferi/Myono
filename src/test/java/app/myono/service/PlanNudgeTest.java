package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.repository.PlanNudgeRepository;

/**
 * «Imposta il tuo piano» (Luca, 02/11): a chi non ha un piano, sparisce al tocco, e torna dopo sette giorni esatti se il
 * piano non c'è ancora. L'ora è fissata: un orologio vero accanto a un tocco finto è una bomba a tempo (src/test/CLAUDE.md).
 */
class PlanNudgeTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Lunedì 2 novembre, 20:00 a Roma. */
    private static final Instant NOW = Instant.parse("2026-11-02T19:00:00Z");

    @Test
    @DisplayName("senza piano e mai toccata, la carta si vede")
    void neverTappedShows() {
        assertThat(PlanNudge.shows(false, null, NOW)).isTrue();
    }

    @Test
    @DisplayName("toccata 6 giorni e 23 ore fa, non si vede ancora")
    void justUnderSevenDaysHides() {
        Instant tapped = NOW.minus(Duration.ofDays(6).plusHours(23));
        assertThat(PlanNudge.shows(false, tapped, NOW)).isFalse();
        assertThat(PlanNudge.shows(false, NOW.minusSeconds(60), NOW)).as("appena toccata").isFalse();
        assertThat(PlanNudge.shows(false, NOW.minus(Duration.ofDays(7)).plusSeconds(60), NOW))
                .as("un minuto prima dei sette giorni").isFalse();
    }

    @Test
    @DisplayName("toccata esattamente 7 giorni fa, si rivede (e dopo anche)")
    void exactlySevenDaysShows() {
        assertThat(PlanNudge.shows(false, NOW.minus(Duration.ofDays(7)), NOW)).isTrue();
        assertThat(PlanNudge.shows(false, NOW.minus(Duration.ofDays(30)), NOW)).isTrue();
    }

    @Test
    @DisplayName("con un piano aperto non si vede mai, toccata o no")
    void aPlanHidesItAlways() {
        assertThat(PlanNudge.shows(true, null, NOW)).isFalse();
        assertThat(PlanNudge.shows(true, NOW.minus(Duration.ofDays(7)), NOW)).isFalse();
        assertThat(PlanNudge.shows(true, NOW.minus(Duration.ofDays(400)), NOW)).isFalse();
    }

    @Test
    @DisplayName("il servizio legge il giorno dell'atleta, confronta con il momento della richiesta e scrive quel momento")
    void theServiceUsesTheMomentOfTheRequest() {
        PlanNudgeRepository repository = mock(PlanNudgeRepository.class);
        UUID athlete = UUID.randomUUID();
        AthleteNow now = AthleteNow.at(ROME, NOW);
        when(repository.of(athlete, LocalDate.of(2026, 11, 2)))
                .thenReturn(Optional.of(new PlanNudgeRepository.Seen(NOW.minus(Duration.ofDays(7)), false)));
        PlanNudge nudge = new PlanNudge(repository);

        assertThat(nudge.asksFor(athlete, now).shown()).isTrue();
        nudge.tapped(athlete, now);
        verify(repository).tapped(athlete, NOW);

        assertThat(nudge.asksFor(UUID.randomUUID(), now).shown()).as("un account che non c'è").isFalse();
        assertThat(nudge.asksFor(null, now).shown()).isFalse();
        nudge.tapped(null, now);
        verify(repository, never()).tapped(org.mockito.ArgumentMatchers.isNull(), any());
    }
}
