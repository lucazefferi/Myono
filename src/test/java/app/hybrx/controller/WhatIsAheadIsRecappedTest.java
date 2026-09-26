package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.PlanInTheAgenda;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.EventKind;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.Role;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

/**
 * «Preparazione gare» apre su un recap: cosa ho segnato, e cosa sto seguendo.
 *
 * <p><b>Chiesto così:</b> <i>"«Prepara una gara» deve diventare «Preparazione gare» e, se aperto,
 * deve mostrare un recap delle gare fissate e dei piani attualmente in essere."</i>
 *
 * <p>La pagina era un modulo e basta: ci si arrivava per aprire un piano, e per sapere che gare si
 * avevano in calendario bisognava tornare in home. Col nome al plurale la domanda che si prende in
 * carico non è più «come apro un piano» ma <b>a che punto sono</b>.
 *
 * <p>Il modello e non il template, ed è una lezione già pagata su questa stessa pagina: la data
 * della gara arrivava scritta e due righe dopo un valore di ripiego la sovrascriveva. Riga per riga
 * sembrava corretto, e nel template non si vedeva affatto.
 */
class WhatIsAheadIsRecappedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 19);

    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final MacroCycleService cycles = mock(MacroCycleService.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    /*
      Il nome della gara quando l'atleta non ne scrive uno viene dal bundle - "Maratona", "Hyrox" -
      quindi il controller ha bisogno delle parole. Il finto restituisce la chiave: quello che questi
      test guardano e' che una data segnata venga scritta, non come si chiama.
    */
    private final org.springframework.context.MessageSource words =
            mock(org.springframework.context.MessageSource.class);

    private AthleteEventView race(String title, long daysAway) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(daysAway), EventKind.RACE,
                title, null, SportType.RUNNING, daysAway, null, null);
    }

    private Model open() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(programme.isAvailable()).thenReturn(true);
        when(programme.view(any(), any())).thenReturn(Optional.empty());
        when(planned.thisWeek(ATHLETE)).thenReturn(new WeekAtAGlance(List.of()));

        Model model = new ExtendedModelMap();
        new ProgrammeController(programme, cycles, athlete, currentUser, planned, events, mock(app.hybrx.service.AthleteResultService.class), words, new app.hybrx.util.RateLimiter(), 30)
                .page(null, null, null, null, null, model);
        return model;
    }

    /**
     * <b>Anche quelle già passate, e prima no.</b>
     *
     * <p>Il filtro c'era, e la ragione era buona finché questa carta era solo un riepilogo: un recap
     * di <i>preparazione</i> parla di quello che c'è da preparare, e una gara passata sarebbe stata
     * una riga su cui non si può fare niente.
     *
     * <p>Da quando è anche <b>il posto in cui le date si scrivono e si correggono</b>, una gara
     * passata è esattamente una riga su cui c'è da fare: correggerla o toglierla. Senza, non si
     * vedeva e non si correggeva da nessuna parte — e «Modifica» da una casella del calendario del
     * mese atterrava qui su una pagina che quella riga non ce l'aveva. Proprio il caso per cui la
     * correzione esiste: <i>«una gara di ieri si corregge eccome, è il caso in cui il nome o la data
     * erano sbagliati»</i>.
     *
     * <p>Quello che non cambia è la finestra, che resta quella di {@code forTheDashboard}: indietro
     * non all'infinito, perché una lista che cresce per sempre è una lista che nessuno guarda più.
     */
    @Test
    @DisplayName("il recap porta le gare segnate, anche quelle gia' passate")
    void pastRacesAreRecappedToo() {
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(
                race("Corsa di due settimane fa", -14),
                race("10k Milano", 8),
                race("HYROX Milano", 85)));

        @SuppressWarnings("unchecked")
        List<AthleteEventView> recap = (List<AthleteEventView>) open().getAttribute("races");

        assertThat(recap).extracting(AthleteEventView::title)
                .as("nessuna scartata: e' l'unico elenco da cui una data si corregge")
                .containsExactly("Corsa di due settimane fa", "10k Milano", "HYROX Milano");
    }

    /** E una di oggi non è né passata né lontana: c'è, come tutte le altre. */
    @Test
    @DisplayName("una gara di oggi resta nel recap")
    void aRaceTodayIsStillAhead() {
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(race("Oggi", 0)));

        @SuppressWarnings("unchecked")
        List<AthleteEventView> recap = (List<AthleteEventView>) open().getAttribute("races");

        assertThat(recap).hasSize(1);
    }

    /**
     * <b>La gara di oggi gia' finita la riga la tratta come passata</b>: chiede il risultato, e
     * mostra il tempo quando c'e'. A dirlo e' la fine della gara al momento della richiesta (alle 9
     * del mattino una 5 km delle 8 da mezz'ora e' finita, una delle 10 no), non la data.
     */
    @Test
    @DisplayName("le gare di oggi gia' finite sono dette alla pagina; quelle che devono ancora finire no")
    void theRacesOverTodayAreNamed() {
        AthleteEventView over = timed("5k delle 8", 8, 30);
        AthleteEventView later = timed("10k delle 10", 10, 60);
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(over, later, race("Senza ora", 0)));

        @SuppressWarnings("unchecked")
        java.util.Set<UUID> ended = (java.util.Set<UUID>) open().getAttribute("endedToday");

        assertThat(ended).containsExactly(over.id());
    }

    private AthleteEventView timed(String title, int hour, int minutes) {
        return new AthleteEventView(UUID.randomUUID(), TODAY, EventKind.RACE, title, null,
                SportType.RUNNING, 0, LocalTime.of(hour, 0), (short) minutes);
    }

    /**
     * <b>I piani stanno nel modello in tutti e due i rami della pagina.</b> Chi si ritrova il
     * calendario pieno di piani sovrapposti non ha un blocco aperto — i suoi piani sono tutti
     * abbandonati — quindi è esattamente il ramo del modulo quello in cui l'elenco deve esserci.
     */
    @Test
    @DisplayName("e i piani in essere ci sono anche quando la pagina mostra il modulo")
    void thePlansAreThereEvenOnTheFormBranch() {
        when(programme.plans(any(), any())).thenReturn(List.of(
                new PlanInTheAgenda(UUID.randomUUID(), RaceGoal.HYROX, "13 dicembre 2026", true,
                        42, 0)));

        Model model = open();

        assertThat(model.getAttribute("cycle")).as("nessun blocco aperto: e' il ramo del modulo")
                .isNull();
        assertThat((List<?>) model.getAttribute("plans")).hasSize(1);
    }
}
