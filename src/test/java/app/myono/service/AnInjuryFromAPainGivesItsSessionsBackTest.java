package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.event.InjuryHealed;
import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.AthleteRecordRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.HiddenRecordRepository;

/**
 * Un dolore di sette giorni diventato infortunio lascia le sue sedute alleggerite all'infortunio, e quando l'infortunio
 * guarisce - o si toglie mentre è aperto - le sedute tornano (04/11, DA-FARE §54 difetto b).
 *
 * <p>Il difetto: {@code CoachOperations.applyInjury} toglieva la riga del dolore con {@code pains.forget}, e le sedute
 * alleggerite per lui portavano il suo nome; il dolore non poteva più passare, e nessuno le rimetteva. Qui la metà del
 * servizio degli infortuni: dice chi non c'è più, per ogni strada che passa da lui. L'altra metà, che rimette le sedute,
 * è {@code CoachOperationsTest.anInjuryThatHealsGivesTheSessionsBack}.
 */
class AnInjuryFromAPainGivesItsSessionsBackTest {

    private final AthleteInjuryRepository injuries = mock(AthleteInjuryRepository.class);
    private final List<Object> published = new ArrayList<>();
    private final HistoryAndRecordsService history = new HistoryAndRecordsService(
            mock(ActivityQueryRepository.class), mock(GymRecordRepository.class),
            mock(AthleteRecordRepository.class), injuries, mock(HiddenRecordRepository.class),
            CatalogLinks.EMPTY_CATALOG, published::add, mock(app.myono.repository.ActivityRepository.class));
    private final UUID athlete = UUID.randomUUID();
    private final LocalDate today = LocalDate.of(2026, 11, 4);

    /** «Ginocchio, lato destro», nato da un dolore: la zona e il lato del dolore (V145). */
    private AthleteInjury fromAPain() {
        AthleteInjury injury = new AthleteInjury(athlete, "Ginocchio, lato destro", today.minusDays(20), null);
        injury.locate(BodyArea.KNEE, BodyArea.Side.RIGHT);
        when(injuries.findByIdAndUserId(injury.getId(), athlete)).thenReturn(Optional.of(injury));
        return injury;
    }

    @Test
    @DisplayName("segnato guarito, l'infortunio nato da un dolore dice la sua zona e il suo lato")
    void healedItSaysSo() {
        AthleteInjury knee = fromAPain();

        assertThat(history.healed(athlete, knee.getId(), today)).isEqualTo(HistoryAndRecordsService.Healing.DONE);

        assertThat(published).containsExactly(new InjuryHealed(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT));
    }

    @Test
    @DisplayName("tolto mentre era aperto lo dice anche lui; guarito già prima, o riaperto, no")
    void removedOpenItSaysSoToo() {
        AthleteInjury knee = fromAPain();
        history.forgetInjury(athlete, knee.getId());
        assertThat(published).hasSize(1);

        AthleteInjury healed = fromAPain();
        healed.resolvedOn(today.minusDays(2));
        history.healed(athlete, healed.getId(), today);
        history.healed(athlete, healed.getId(), null);

        assertThat(published).as("niente di nuovo").hasSize(1);
    }

    @Test
    @DisplayName("uno scritto per nome non ha sedute legate a un dolore: non dice niente")
    void oneWrittenByNameSaysNothing() {
        AthleteInjury written = new AthleteInjury(athlete, "Tendinite rotulea", today.minusDays(20), null);
        when(injuries.findByIdAndUserId(written.getId(), athlete)).thenReturn(Optional.of(written));

        history.healed(athlete, written.getId(), today);

        assertThat(published).isEmpty();
    }
}
