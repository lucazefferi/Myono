package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.model.EventKind;
import app.myono.model.RaceGoal;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.ProgrammeService;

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
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    /*
      Il nome della gara quando l'atleta non ne scrive uno viene dal bundle - "Maratona", "Hyrox" -
      quindi il controller ha bisogno delle parole. Il finto restituisce la chiave: quello che questi
      test guardano e' che una data segnata venga scritta, non come si chiama.
    */

    private AthleteEventView race(String title, long daysAway) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(daysAway), EventKind.RACE,
                title, null, SportType.RUNNING, daysAway, null, null, null, false);
    }

    private Model open() {
        return open(new ExtendedModelMap());
    }

    /** Con il modello già scritto: un flash, come {@code eventEditing}, ci arriva prima del metodo. */
    private Model open(Model model) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(programme.isAvailable()).thenReturn(true);
        when(programme.view(any(), any())).thenReturn(Optional.empty());

        new ProgrammeController(programme, athlete, currentUser, events,
                mock(app.myono.service.AthleteResultService.class), mock(app.myono.service.RaceRuns.class),
                mock(app.myono.service.PlanBookService.class), mock(app.myono.service.CatalogCards.class))
                .page(null, null, null, null, model);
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
     * passata è esattamente una riga su cui c'è da fare: scriverne il risultato o toglierla (correggerla no, dal 04/11). Senza, non si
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
                SportType.RUNNING, 0, LocalTime.of(hour, 0), (short) minutes, null, false);
    }

    /**
     * <b>La data da correggere c'è sempre</b> (04/11, Luca: <i>«verifica che ogni cosa sia effettivamente
     * modificabile»</i>). L'elenco ha una finestra di 180 giorni per parte, e una gara fra otto mesi - scritta a mano o
     * dal coach, che dopo il «Sì» offre «Correggi la data» - non c'era: «Modifica» arrivava su una pagina senza la sua
     * riga, e non si correggeva né si toglieva da nessuna parte. Ora la riga aperta si aggiunge, al suo posto per data.
     */
    @Test
    @DisplayName("una data fuori dalla finestra, aperta per correggerla, entra nell'elenco al suo posto")
    void theDateBeingCorrectedIsAlwaysThere() {
        AthleteEventView near = race("10k Milano", 8);
        AthleteEventView far = race("Maratona di Roma", 240);
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(near));
        when(events.view(ATHLETE, far.id(), TODAY)).thenReturn(Optional.of(far));
        Model model = new ExtendedModelMap();
        model.addAttribute("eventEditing", far.id());

        @SuppressWarnings("unchecked")
        List<AthleteEventView> recap = (List<AthleteEventView>) open(model).getAttribute("races");

        assertThat(recap).extracting(AthleteEventView::title).containsExactly("10k Milano", "Maratona di Roma");
    }
}
