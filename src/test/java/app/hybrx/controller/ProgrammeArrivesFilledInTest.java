package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.EventKind;
import app.hybrx.model.Role;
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
 * Arrivare dal calendario porta la data della gara dentro al modulo.
 *
 * <p><b>Chiesto così:</b> <i>"Quando l'utente fissa una data in calendario per gara o test dobbiamo
 * chiedergli se creare un piano di allenamento apposta e portarlo a questa schermata."</i>
 *
 * <p><b>Perché questo test guarda il modello e non il template.</b> C'era già un test su questa
 * funzione, e controllava il template: che il link portasse l'id, che il modulo lo rimandasse
 * indietro, che la riga dicesse per quale gara. Passava — e la data della gara <b>non arrivava</b>,
 * perché il controller la scriveva e due righe dopo un valore di ripiego la sovrascriveva. Le due
 * righe erano una accanto all'altra e sembravano corrette entrambe; nel template non si vedono
 * affatto.
 *
 * <p>È la stessa forma di difetto del campo del passo: tutto corretto riga per riga, e la cosa che
 * l'atleta vede è sbagliata. Lì l'ha trovato una schermata, qui una rilettura fatta perché l'atleta
 * ha chiesto <i>"l'hai fatto?"</i>.
 */
class ProgrammeArrivesFilledInTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 14);
    private static final LocalDate RACE_DAY = LocalDate.of(2026, 10, 18);
    private static final UUID RACE_ID = UUID.randomUUID();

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

    private Model open(UUID evento) {
        when(currentUser.get())
                .thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(programme.isAvailable()).thenReturn(true);
        when(programme.view(any(), any())).thenReturn(Optional.empty());
        when(planned.thisWeek(ATHLETE)).thenReturn(new WeekAtAGlance(List.of()));

        Model model = new ExtendedModelMap();
        new ProgrammeController(programme, cycles, athlete, currentUser, planned, events, mock(app.hybrx.service.AthleteResultService.class), words, new app.hybrx.util.RateLimiter(), 30)
                .page(null, evento, null, null, null, model);
        return model;
    }

    private void thereIsARaceOnTheCalendar() {
        when(events.view(ATHLETE, RACE_ID, TODAY)).thenReturn(Optional.of(
                new AthleteEventView(RACE_ID, RACE_DAY, EventKind.RACE, "10k Marassi", null,
                        null, 34, null, null)));
    }

    @Test
    @DisplayName("la data proposta è quella della gara, non il ripiego a dodici settimane")
    void theRaceDayWins() {
        thereIsARaceOnTheCalendar();

        Model model = open(RACE_ID);

        assertThat(model.getAttribute("suggestedRace"))
                .as("il ripiego a dodici settimane la sovrascriveva, ogni volta, proprio nel caso"
                        + " per cui quelle righe esistono")
                .isEqualTo(RACE_DAY);
        assertThat(model.getAttribute("fromEvent"))
                .as("e il modulo sa per cosa sta costruendo")
                .isNotNull();
    }

    @Test
    @DisplayName("senza una gara resta il ripiego, che è una domenica")
    void withoutARaceTheFallbackStands() {
        when(events.view(any(), any(), any())).thenReturn(Optional.empty());

        Model model = open(null);

        LocalDate suggested = (LocalDate) model.getAttribute("suggestedRace");
        assertThat(suggested).isNotNull().isAfter(TODAY);
        assertThat(suggested.getDayOfWeek()).isEqualTo(java.time.DayOfWeek.SUNDAY);
        assertThat(model.getAttribute("fromEvent")).isNull();
    }

    /**
     * Un id che non è di questo atleta non è un errore: il servizio cerca per id <em>e</em> per
     * atleta, quindi qui arriva vuoto e la pagina si disegna come se nessuno avesse passato niente.
     */
    @Test
    @DisplayName("un evento che non è suo non riempie niente e non rompe la pagina")
    void someoneElsesEventFillsNothing() {
        when(events.view(any(), any(), any())).thenReturn(Optional.empty());

        Model model = open(UUID.randomUUID());

        assertThat(model.getAttribute("fromEvent")).isNull();
        assertThat(model.getAttribute("suggestedRace")).isNotNull();
    }

    /**
     * «La settimana più alta» è un numero di chilometri, e la colonna ({@code NUMERIC(5,1)}) ne
     * tiene al massimo 9999,9: «12500» - i metri al posto dei km - segnava la gara e poi tornava un
     * 500 dal database (scan, giro 3, S-187). Fuori da una settimana possibile è «non detto».
     */
    @org.junit.jupiter.api.Test
    void aWeekNobodyRunsIsNotSaid() {
        org.assertj.core.api.Assertions.assertThat(ProgrammeController.number("12500")).isNull();
        org.assertj.core.api.Assertions.assertThat(ProgrammeController.number("-5")).isNull();
        org.assertj.core.api.Assertions.assertThat(ProgrammeController.number("42,5"))
                .isEqualByComparingTo("42.5");
    }
}
