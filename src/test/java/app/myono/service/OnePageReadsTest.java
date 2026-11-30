package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.DailyCheckIn;
import app.myono.repository.WeekAvailabilityRepository;

/**
 * Le letture di una pagina (20/11, DA-FARE §83): la domenica la Home leggeva la settimana della carta tre volte, i giorni «no»
 * dei piani due e l'ultimo check-up due. Qui le domande della carta e dell'impronta dei riquadri sulle stesse letture: ognuna
 * una volta, e le risposte quelle di chi legge da sé; e chi passa le letture ai servizi più in fondo le passa davvero.
 */
class OnePageReadsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Domenica 22 novembre 2026: la carta chiede la settimana dopo. */
    private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 22);
    private static final LocalDate THIS_MONDAY = LocalDate.of(2026, 11, 16);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 11, 23);

    private final WeekAvailabilityRepository repository = mock(WeekAvailabilityRepository.class);
    private final WeekAvailabilityService weeks = new WeekAvailabilityService(repository);
    private final DailyCheckInService checkIns = mock(DailyCheckInService.class);
    private final DaysOff daysOff = new DaysOff(weeks);

    @Test
    @DisplayName("la carta, i giorni di riposo dei riquadri e due domande sul check-up: ogni cosa letta una volta")
    void eachThingIsReadOnce() {
        when(repository.read(ATHLETE, NEXT_MONDAY))
                .thenReturn(Optional.of(new WeekAvailabilityRepository.Stored(false, Map.of(DayOfWeek.FRIDAY, false))));
        when(repository.planDaysOff(ATHLETE, NEXT_MONDAY)).thenReturn(List.of("SATURDAY,SUNDAY"));
        List<app.myono.repository.DomsRepository.Doms> latest = List.of(new app.myono.repository.DomsRepository.Doms(
                app.myono.model.SorenessArea.LEGS, 4, SUNDAY));
        when(checkIns.doms(ATHLETE)).thenReturn(latest);
        String readAlone = daysOff.fingerprint(ATHLETE, SUNDAY);

        OnePageReads page = OnePageReads.of(ATHLETE, weeks, checkIns);
        assertThat(weeks.toAskOnTheHome(ATHLETE, SUNDAY, page)).contains(NEXT_MONDAY);
        assertThat(weeks.week(ATHLETE, NEXT_MONDAY, page)).as("la settimana del piano per la carta")
                .isEqualTo(weeks.week(ATHLETE, NEXT_MONDAY));
        assertThat(daysOff.fingerprint(ATHLETE, SUNDAY, page)).as("l'impronta di chi legge da sé").isEqualTo(readAlone);
        assertThat(page.doms()).isSameAs(latest);
        assertThat(page.doms()).isSameAs(latest);

        // Due da sé (l'impronta e il confronto qui sopra), e una sola con la pagina: per la carta, la settimana e l'impronta.
        verify(repository, times(3)).read(ATHLETE, NEXT_MONDAY);
        verify(repository, times(3)).planDaysOff(ATHLETE, NEXT_MONDAY);
        verify(repository, times(2)).read(ATHLETE, THIS_MONDAY);
        verify(checkIns, times(1)).doms(ATHLETE);
    }

    @Test
    @DisplayName("un giorno senza la carta non legge niente in più, e i DOMS che non ci sono si leggono una volta")
    void nothingIsReadUntilAsked() {
        when(checkIns.doms(ATHLETE)).thenReturn(List.of());
        OnePageReads page = OnePageReads.of(ATHLETE, weeks, checkIns);

        assertThat(weeks.toAskOnTheHome(ATHLETE, LocalDate.of(2026, 11, 19), page)).isEmpty();
        assertThat(page.doms()).isEmpty();
        assertThat(page.doms()).isEmpty();

        org.mockito.Mockito.verifyNoInteractions(repository);
        verify(checkIns, times(1)).doms(ATHLETE);
    }

    @Test
    @DisplayName("la settimana della carta e la riga dei DOMS ricevono le letture della pagina, non le rileggono")
    void theReadsReachTheServicesBelow() {
        OnePageReads page = OnePageReads.of(ATHLETE, weeks, checkIns);
        WeekRearrangementService rearrangement = mock(WeekRearrangementService.class);
        when(rearrangement.forTheWeek(ATHLETE, NEXT_MONDAY, page)).thenReturn(new WeekRearrangementService.ForTheWeek(
                List.of(), null, null, List.of(), NEXT_MONDAY, Map.of(), java.util.Set.of()));
        new AdaptedWeekService(rearrangement, null, null, null).plannedOf(ATHLETE, NEXT_MONDAY, page);
        verify(rearrangement).forTheWeek(ATHLETE, NEXT_MONDAY, page);

        app.myono.dto.AthleteNow now = new app.myono.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"), SUNDAY,
                java.time.LocalTime.of(9, 0));
        new PainFollowUp(null, null, rearrangement).domsLine(ATHLETE, now, java.util.Locale.ITALIAN, page);
        verify(rearrangement).forDoms(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.eq(SUNDAY),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.same(page));
    }

    @Test
    @DisplayName("le letture di un atleta non entrano nella pagina di un altro")
    void oneAthleteOnly() {
        OnePageReads page = OnePageReads.of(ATHLETE, weeks, checkIns);
        assertThatThrownBy(() -> weeks.week(UUID.randomUUID(), NEXT_MONDAY, page))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> weeks.toAskOnTheHome(UUID.randomUUID(), SUNDAY, page))
                .isInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verifyNoInteractions(repository);
    }
}
