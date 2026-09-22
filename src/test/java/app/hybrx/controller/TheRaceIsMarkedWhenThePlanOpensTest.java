package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteNow;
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
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Aprire un piano segna la sua gara sul calendario. Sempre, e una volta sola.
 *
 * <p><b>Segnalato così:</b> <i>"quando creo un programma di allenamenti per una gara si deve
 * automaticamente creare la gara fissata in quel giorno, perché ora un piano per una gara non genera
 * l'icona della stella in calendario né il promemoria in homepage per quella gara"</i>.
 *
 * <p>La scriveva <b>solo se</b> l'atleta compilava il campo del nome, che è facoltativo — e
 * lasciarlo vuoto è quello che succede, perché la data sopra arriva già compilata e il modulo sembra
 * finito. Il risultato era un blocco di dodici settimane verso una gara che per il resto
 * dell'applicazione non esisteva: niente stella nel mese, niente riga in home, niente nel prompt.
 *
 * <p>E l'altra metà, riportata due giorni prima con una schermata cerchiata: chi il nome lo scriveva
 * e poi riapriva il piano per correggerlo si ritrovava <b>la stessa gara segnata due volte</b>.
 * Stesso punto del codice, difetto opposto — ed è la ragione per cui questa classe verifica tutte e
 * due le cose insieme: sono una scelta sola.
 */
class TheRaceIsMarkedWhenThePlanOpensTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 19);
    private static final LocalDate RACE_DAY = LocalDate.of(2026, 12, 13);

    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final MacroCycleService cycles = mock(MacroCycleService.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final MessageSource words = mock(MessageSource.class);

    private String open(String raceName, UUID eventId) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        // Il nome di ripiego viene dal bundle: il finto restituisce la parola vera, perche' e'
        // esattamente quella che deve finire sulla riga del calendario.
        when(words.getMessage(eq("programme.goal.hyrox"), any(), any(String.class),
                any(Locale.class))).thenReturn("Hyrox");
        RedirectAttributes redirect = new RedirectAttributesModelMap();
        return new ProgrammeController(programme, cycles, athlete, currentUser, planned, events,
                mock(app.hybrx.service.AthleteResultService.class), words)
                .open("hyrox", "RACE", RACE_DAY, (short) 5, "30", 4, 45, null, raceName, eventId,
                        null, redirect);
    }

    @Test
    @DisplayName("senza nome la gara si segna lo stesso, col nome del tipo di gara")
    void aPlanWithoutANameStillMarksItsRace() {
        open(null, null);

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Hyrox", SportType.RUNNING);
    }

    @Test
    @DisplayName("col nome scritto, si segna quello")
    void theTypedNameIsTheOneMarked() {
        open("HYROX Milano", null);

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano",
                SportType.RUNNING);
    }

    /**
     * Il campo vuoto e il campo con dentro degli spazi sono la stessa cosa: chi tocca il campo e poi
     * cambia idea lascia una battuta di spazio, e "   " come nome di gara è una riga che non dice
     * niente.
     */
    @Test
    @DisplayName("un nome di soli spazi vale come nessun nome")
    void blankIsNoName() {
        open("   ", null);

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Hyrox", SportType.RUNNING);
    }

    /**
     * Chi arriva dalla riga del calendario porta già l'id: <b>quella</b> è la gara. Segnarne una
     * seconda con lo stesso giorno sarebbe la stella doppia sul mese e due nomi per la stessa
     * domenica — ed è anche il caso in cui il nome non viene nemmeno chiesto.
     */
    @Test
    @DisplayName("arrivando da una gara già segnata non se ne segna un'altra")
    void comingFromTheCalendarMarksNothing() {
        UUID already = UUID.randomUUID();
        // La gara e' dell'atleta: la query con la proprieta' dentro la trova.
        when(events.view(ATHLETE, already, TODAY))
                .thenReturn(java.util.Optional.of(mock(app.hybrx.dto.AthleteEventView.class)));

        open(null, already);

        verify(events, never()).markOnce(any(), any(), any(), any(), any());
        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.HYROX), eq(RACE_DAY), eq(already), any(),
                any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    /**
     * <b>E un id che non è dell'atleta non entra nel blocco.</b> Arrivava dalla richiesta e finiva
     * in {@code linkTo} così com'era, mentre il ramo gemello creava l'evento sotto l'atleta: una
     * scrittura cross-tenant a danno nullo, finché nessuno leggeva quell'id. Audit di sicurezza di
     * settembre 2026, B-1. Un id altrui vale come nessun id: si segna una gara nuova, dell'atleta.
     */
    @Test
    @DisplayName("un id di gara che non e' dell'atleta viene ignorato, e si segna la sua")
    void somebodyElsesEventIsDropped() {
        UUID somebodyElses = UUID.randomUUID();
        UUID marked = UUID.randomUUID();
        when(events.view(ATHLETE, somebodyElses, TODAY)).thenReturn(java.util.Optional.empty());
        when(events.markOnce(any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(marked));

        open(null, somebodyElses);

        verify(events).markOnce(eq(ATHLETE), eq(RACE_DAY), any(), any(), any());
        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.HYROX), eq(RACE_DAY), eq(marked), any(),
                any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    /**
     * La gara non si scrive, e il piano si apre lo stesso: <i>una data segnata che non si è scritta
     * non è una ragione per non dare all'atleta il programma che ha chiesto.</i>
     */
    @Test
    @DisplayName("se la gara non si riesce a segnare, il piano si apre comunque")
    void thePlanOpensEvenIfTheRaceCannotBeWritten() {
        when(events.markOnce(any(), any(), any(), any(), any())).thenReturn(Optional.empty());

        open("HYROX Milano", null);

        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.HYROX), eq(RACE_DAY),
                org.mockito.ArgumentMatchers.isNull(), any(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    /** E il blocco si lega alla riga segnata, che è ciò che tiene insieme il piano e la stella. */
    @Test
    @DisplayName("il blocco nasce legato alla gara appena segnata")
    void theCycleIsLinkedToTheMarkedRace() {
        UUID written = UUID.randomUUID();
        when(events.markOnce(any(), any(), any(), any(), any())).thenReturn(Optional.of(written));

        open("HYROX Milano", null);

        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.HYROX), eq(RACE_DAY), eq(written), any(),
                any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }
}
