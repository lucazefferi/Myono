package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;
import app.hybrx.repository.AthleteEventRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La stessa gara, segnata una volta sola.
 *
 * <p><b>Riportato con una schermata cerchiata:</b> due <i>"HYROX Milano"</i> identiche, stesso 13
 * dicembre, una sotto l'altra. Vengono da aver aperto due volte lo stesso piano — la seconda per
 * correggere qualcosa — e ogni apertura segnava la sua gara.
 *
 * <p>Il doppione non è un fastidio estetico: la stella sul calendario, la riga in home e il conto
 * <i>"+ altre 3"</i> leggono quella tabella, e il prompt del coach pure. Due righe identiche sono
 * due gare, per tutto ciò che le legge.
 *
 * <p>Il rimedio sta <b>qui</b> e non nel controller apposta: chiunque un domani faccia segnare una
 * data all'applicazione — non all'atleta — deve poterlo fare senza doversi ricordare di controllare
 * prima. Il modulo a mano resta invece com'è: lì due righe sullo stesso giorno sono una scelta di
 * chi scrive, e un doppione lo vede e lo cancella.
 */
class TheSameRaceIsMarkedOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate RACE_DAY = LocalDate.of(2026, 12, 13);

    private final AthleteEventRepository events = mock(AthleteEventRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final MemoryService memory = mock(MemoryService.class);

    private final AthleteEventService service =
            new AthleteEventService(events, clock, dashboard, memory);

    private void alreadyMarked(AthleteEvent... existing) {
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, RACE_DAY, RACE_DAY))
                .thenReturn(List.of(existing));
    }

    private AthleteEvent race(String title) {
        return new AthleteEvent(ATHLETE, RACE_DAY, EventKind.RACE, title, null, SportType.RUNNING);
    }

    @Test
    @DisplayName("se non c'è, la scrive")
    void anUnmarkedRaceGetsWritten() {
        alreadyMarked();

        Optional<UUID> id = service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                SportType.RUNNING);

        assertThat(id).isPresent();
        verify(events).save(any(AthleteEvent.class));
    }

    @Test
    @DisplayName("se c'è già, riusa quella e non ne scrive una seconda")
    void theSecondTimeReusesTheFirst() {
        AthleteEvent already = race("HYROX Milano");
        alreadyMarked(already);

        Optional<UUID> id = service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                SportType.RUNNING);

        assertThat(id).contains(already.getId());
        verify(events, never()).save(any(AthleteEvent.class));
    }

    /**
     * Maiuscole e spazi non fanno una gara diversa: "HYROX Milano" e "hyrox milano " battute a un
     * mese di distanza sono la stessa domenica, e due righe che a occhio sono identiche sono
     * esattamente ciò che è stato riportato.
     */
    @Test
    @DisplayName("il nome si confronta senza maiuscole e senza spazi ai bordi")
    void theNameIsComparedLoosely() {
        AthleteEvent already = race("HYROX Milano");
        alreadyMarked(already);

        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "  hyrox milano ",
                SportType.RUNNING)).contains(already.getId());
        verify(events, never()).save(any(AthleteEvent.class));
    }

    /**
     * Ma una gara diversa lo stesso giorno resta una gara diversa — due partenze la stessa domenica
     * esistono — e un tipo diverso pure: un test e una gara sullo stesso giorno sono due cose che il
     * coach legge in due modi.
     */
    @Test
    @DisplayName("un altro nome, o un altro tipo, sono un'altra data segnata")
    void aDifferentRaceOnTheSameDayIsStillNew() {
        alreadyMarked(race("10k Milano"));

        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                SportType.RUNNING)).isPresent();
        verify(events).save(any(AthleteEvent.class));
    }

    @Test
    @DisplayName("un tipo diverso non è la stessa cosa")
    void anotherKindIsNotTheSameThing() {
        AthleteEvent test = new AthleteEvent(ATHLETE, RACE_DAY, EventKind.TEST, "HYROX Milano",
                null, SportType.RUNNING);
        alreadyMarked(test);

        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                SportType.RUNNING)).isPresent();
        verify(events).save(any(AthleteEvent.class));
    }

    /** Senza nome non si scrive niente: una riga che dice solo "GARA" fra un mese non si riconosce. */
    @Test
    @DisplayName("senza un nome non si segna niente")
    void nothingIsWrittenWithoutAName() {
        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "  ", SportType.RUNNING))
                .isEmpty();
        verify(events, never()).save(any(AthleteEvent.class));
    }
}
