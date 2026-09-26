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

import java.time.LocalTime;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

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
                null, SportType.RUNNING, null, null);

        assertThat(id).isPresent();
        verify(events).save(any(AthleteEvent.class));
    }

    @Test
    @DisplayName("se c'è già, riusa quella e non ne scrive una seconda")
    void theSecondTimeReusesTheFirst() {
        AthleteEvent already = race("HYROX Milano");
        alreadyMarked(already);

        Optional<UUID> id = service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                null, SportType.RUNNING, null, null);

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
                null, SportType.RUNNING, null, null)).contains(already.getId());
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
                null, SportType.RUNNING, null, null)).isPresent();
        verify(events).save(any(AthleteEvent.class));
    }

    @Test
    @DisplayName("un tipo diverso non è la stessa cosa")
    void anotherKindIsNotTheSameThing() {
        AthleteEvent test = new AthleteEvent(ATHLETE, RACE_DAY, EventKind.TEST, "HYROX Milano",
                null, SportType.RUNNING);
        alreadyMarked(test);

        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                null, SportType.RUNNING, null, null)).isPresent();
        verify(events).save(any(AthleteEvent.class));
    }

    /**
     * <b>I dettagli arrivano fino alla riga.</b> Il modulo del programma perdeva disciplina, ora,
     * durata e nota: segnava la gara con il solo nome e la corsa d'ufficio. Da quando «Fissa una gara
     * o un evento» e' un foglio solo, «Costruisci il programma» manda gli stessi campi di «Salva la
     * data», e una riga nuova li tiene tutti.
     */
    @Test
    @DisplayName("una riga nuova tiene nota, disciplina, ora e durata")
    void aNewRowKeepsTheDetails() {
        alreadyMarked();

        service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Granfondo", "partenza in griglia 3",
                SportType.CYCLING, LocalTime.of(9, 30), (short) 95);

        ArgumentCaptor<AthleteEvent> saved = ArgumentCaptor.forClass(AthleteEvent.class);
        verify(events).save(saved.capture());
        assertThat(saved.getValue().getNote()).isEqualTo("partenza in griglia 3");
        assertThat(saved.getValue().getSport()).isEqualTo(SportType.CYCLING);
        assertThat(saved.getValue().getStartsAt()).isEqualTo(LocalTime.of(9, 30));
        assertThat(saved.getValue().getExpectedMinutes()).isEqualTo((short) 95);
    }

    /**
     * <b>Una riga che c'e' gia' si riusa cosi' com'e'.</b> Non si fonde niente: quello che si scrive
     * in «Altri dettagli» su una gara gia' segnata con lo stesso giorno e lo stesso nome non arriva
     * sulla riga. E' un limite scritto in {@code docs/DECISIONI.md} (25/09, «Gare, eventi e obiettivi»
     * e' la prima pagina del mock) e in {@code DA-FARE.md} §23: fonderli sarebbe una funzione nuova, e
     * la riga si corregge in un tocco dalla sua penna.
     */
    @Test
    @DisplayName("una riga riusata non si riscrive con i dettagli nuovi")
    void aReusedRowIsNotRewritten() {
        AthleteEvent already = race("HYROX Milano");
        alreadyMarked(already);

        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano", "nota nuova",
                SportType.CYCLING, LocalTime.of(8, 0), (short) 80)).contains(already.getId());
        verify(events, never()).save(any(AthleteEvent.class));
        assertThat(already.getNote()).isNull();
        assertThat(already.getSport()).isEqualTo(SportType.RUNNING);
        assertThat(already.getStartsAt()).isNull();
    }

    /** Senza nome non si scrive niente: una riga che dice solo "GARA" fra un mese non si riconosce. */
    @Test
    @DisplayName("senza un nome non si segna niente")
    void nothingIsWrittenWithoutAName() {
        assertThat(service.markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "  ", null,
                SportType.RUNNING, null, null))
                .isEmpty();
        verify(events, never()).save(any(AthleteEvent.class));
    }
}
