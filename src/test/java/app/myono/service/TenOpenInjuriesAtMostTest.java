package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteInjury;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * Al più dieci infortuni aperti per atleta: deciso da Luca il 25/09 (<i>«Massimo 10 infortuni
 * aperti, poi ti dice che non puoi»</i>).
 *
 * <p>Senza un tetto la home e ogni coach li leggevano tutti a ogni richiesta, e nessuno li limitava
 * (scan S-237). Quelli guariti non contano: restano nello storico, e il coach li legge quando serve.
 * Il tetto sta nel servizio, così vale per la pagina, per il coach e per qualunque strada venga dopo;
 * e vale anche per riaprirne uno guarito, che è un altro modo di averne uno aperto in più.
 */
class TenOpenInjuriesAtMostTest {

    private final AthleteInjuryRepository injuries = mock(AthleteInjuryRepository.class);
    private final HistoryAndRecordsService history = new HistoryAndRecordsService(
            mock(ActivityQueryRepository.class), mock(GymRecordRepository.class),
            mock(AthleteRecordRepository.class), injuries, mock(HiddenRecordRepository.class),
            CatalogLinks.EMPTY_CATALOG, event -> { }, mock(app.myono.repository.ActivityRepository.class));
    private final UUID athlete = UUID.randomUUID();
    private final LocalDate today = LocalDate.of(2026, 9, 25);

    @Test
    @DisplayName("con nove aperti se ne scrive un decimo; con dieci no, e non si scrive niente")
    void theEleventhIsRefused() {
        when(injuries.countByUserIdAndResolvedOnIsNull(athlete)).thenReturn(9L);
        assertThat(history.hurt(athlete, "Ginocchio destro", today, null)).isPresent();

        when(injuries.countByUserIdAndResolvedOnIsNull(athlete)).thenReturn(10L);
        assertThat(history.hasRoomForAnOpenInjury(athlete)).isFalse();
        assertThat(history.hurt(athlete, "Polpaccio", today, null)).isEmpty();
        verify(injuries, org.mockito.Mockito.times(1)).save(any());
    }

    @Test
    @DisplayName("riaprirne uno guarito con dieci già aperti è rifiutato; segnarne uno guarito sempre no")
    void reopeningCountsToo() {
        AthleteInjury healed = new AthleteInjury(athlete, "Spalla", today.minusDays(40), null);
        healed.resolvedOn(today.minusDays(10));
        when(injuries.findByIdAndUserId(healed.getId(), athlete)).thenReturn(Optional.of(healed));
        when(injuries.countByUserIdAndResolvedOnIsNull(athlete)).thenReturn(10L);

        assertThat(history.healed(athlete, healed.getId(), null)).as("riaperto")
                .isEqualTo(HistoryAndRecordsService.Healing.FULL);
        assertThat(healed.getResolvedOn()).isEqualTo(today.minusDays(10));

        AthleteInjury open = new AthleteInjury(athlete, "Caviglia", today.minusDays(3), null);
        when(injuries.findByIdAndUserId(open.getId(), athlete)).thenReturn(Optional.of(open));
        assertThat(history.healed(athlete, open.getId(), today)).as("segnato guarito")
                .isEqualTo(HistoryAndRecordsService.Healing.DONE);
        verify(injuries, never()).deleteByIdAndUserId(any(), any());
    }
}
