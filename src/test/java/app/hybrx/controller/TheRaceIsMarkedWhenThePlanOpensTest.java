package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.CycleView;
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
 *
 * <p><b>Dal 25/09 il modulo e' il foglio «Fissa una gara o un evento»</b>, lo stesso di
 * {@code POST /events} con due passi in piu', e manda i nomi di quello: {@code eventOn} e
 * {@code title} al posto di {@code raceOn} e {@code raceName}, piu' disciplina, ora, durata e nota
 * che il vecchio modulo perdeva - segnava la gara con il solo nome, e sempre di corsa. E un programma
 * rifiutato non segna piu' la gara: una data gia' passata lasciava una riga nel calendario sotto un
 * errore che diceva il contrario.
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

    private final RedirectAttributes redirect = new RedirectAttributesModelMap();

    /** Il programma si apre, salvo le prove che dicono il contrario. */
    private final CycleView opened = new CycleView(RaceGoal.HYROX, "13 dicembre 2026");

    private String send(EventSheetPost sheet) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        // Il nome di ripiego viene dal bundle: il finto restituisce la parola vera, perche' e'
        // esattamente quella che deve finire sulla riga del calendario.
        when(words.getMessage(eq("programme.goal.hyrox"), any(), any(String.class),
                any(Locale.class))).thenReturn("Hyrox");
        return sheet.sendTo(new ProgrammeController(programme, cycles, athlete, currentUser, planned,
                events, mock(app.hybrx.service.AthleteResultService.class), words, new app.hybrx.util.RateLimiter(), 30), redirect);
    }

    private void theProgrammeOpens() {
        when(cycles.open(any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(Optional.of(opened));
    }

    private static EventSheetPost race() {
        return new EventSheetPost(RACE_DAY);
    }

    /** Una gara dell'atleta gia' segnata, il giorno della gara. */
    private static app.hybrx.dto.AthleteEventView marked(UUID id) {
        return new app.hybrx.dto.AthleteEventView(id, RACE_DAY, EventKind.RACE, "Maratona di Verona",
                null, SportType.RUNNING, 85, null, null);
    }

    @Test
    @DisplayName("senza nome la gara si segna lo stesso, col nome del tipo di gara")
    void aPlanWithoutANameStillMarksItsRace() {
        theProgrammeOpens();
        send(race());

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Hyrox", null,
                SportType.RUNNING, null, null);
    }

    @Test
    @DisplayName("col nome scritto, si segna quello")
    void theTypedNameIsTheOneMarked() {
        theProgrammeOpens();
        send(race().title("HYROX Milano"));

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "HYROX Milano", null,
                SportType.RUNNING, null, null);
    }

    /**
     * Il campo vuoto e il campo con dentro degli spazi sono la stessa cosa: chi tocca il campo e poi
     * cambia idea lascia una battuta di spazio, e "   " come nome di gara è una riga che non dice
     * niente.
     */
    @Test
    @DisplayName("un nome di soli spazi vale come nessun nome")
    void blankIsNoName() {
        theProgrammeOpens();
        send(race().title("   "));

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Hyrox", null,
                SportType.RUNNING, null, null);
    }

    /**
     * <b>Quello che si scrive in «Altri dettagli» arriva sulla riga.</b> Il modulo del programma
     * segnava la gara con il nome e la corsa d'ufficio, e basta: una granfondo diventava una gara di
     * corsa senza ora, e la domanda «com'e' andata» arrivava a mezzanotte invece che dopo l'arrivo.
     */
    @Test
    @DisplayName("disciplina, ora, durata e nota arrivano fino alla gara segnata")
    void theDetailsReachTheRow() {
        theProgrammeOpens();
        send(race().title("Granfondo").sport("CYCLING").startsAt(LocalTime.of(9, 30))
                .lasting((short) 1, (short) 35).note("griglia 3"));

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Granfondo", "griglia 3",
                SportType.CYCLING, LocalTime.of(9, 30), (short) 95);
    }

    /**
     * Una disciplina non scelta, su una gara, e' la corsa: e' quello che il modulo del programma ha
     * sempre segnato, e i tre programmi che sa costruire sono di corsa. Su «Salva la data», che passa
     * da {@code /events}, resta invece nulla: li' e' una data e basta.
     */
    @Test
    @DisplayName("una disciplina vuota, su una gara con il programma, e' la corsa")
    void aBlankDisciplineIsRunning() {
        theProgrammeOpens();
        send(race().title("Maratona di Verona").sport(""));

        verify(events).markOnce(ATHLETE, RACE_DAY, EventKind.RACE, "Maratona di Verona", null,
                SportType.RUNNING, null, null);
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
                .thenReturn(Optional.of(marked(already)));
        theProgrammeOpens();

        send(race().eventId(already));

        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.HYROX), eq(RACE_DAY), any(), any(), any(),
                any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    /**
     * <b>Il giorno di una gara gia' segnata lo dice la sua riga, non la richiesta.</b> La data in
     * sola lettura c'era solo nel browser: una richiesta con l'id della Maratona di Verona del 20/12
     * e il 14 febbraio apriva dodici settimane verso il 14 febbraio, e non segnava niente perche' la
     * gara risultava gia' segnata - cioe' un programma verso una gara che per il resto
     * dell'applicazione non esiste, proprio quello che markOnce esiste per evitare.
     */
    @Test
    @DisplayName("arrivando da una gara segnata, il programma va verso il suo giorno")
    void theMarkedRaceDecidesTheDay() {
        UUID already = UUID.randomUUID();
        when(events.view(ATHLETE, already, TODAY)).thenReturn(Optional.of(marked(already)));
        theProgrammeOpens();

        send(new EventSheetPost(LocalDate.of(2027, 2, 14)).eventId(already).goal("marathon"));

        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.MARATHON), eq(RACE_DAY), any(), any(), any(),
                any(), anyBoolean());
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
    }

    /**
     * <b>E un id che non è dell'atleta non conta.</b> Arrivava dalla richiesta e finiva nel blocco
     * così com'era, mentre il ramo gemello creava l'evento sotto l'atleta: una scrittura cross-tenant
     * a danno nullo, finché nessuno leggeva quell'id. Audit di sicurezza di settembre 2026, B-1. Il
     * blocco l'id non lo tiene più (scan S-164), e un id altrui vale come nessun id: si segna una
     * gara nuova, dell'atleta.
     */
    @Test
    @DisplayName("un id di gara che non e' dell'atleta viene ignorato, e si segna la sua")
    void somebodyElsesEventIsDropped() {
        UUID somebodyElses = UUID.randomUUID();
        when(events.view(ATHLETE, somebodyElses, TODAY)).thenReturn(java.util.Optional.empty());
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(UUID.randomUUID()));
        theProgrammeOpens();

        send(race().eventId(somebodyElses));

        verify(events).markOnce(eq(ATHLETE), eq(RACE_DAY), any(), any(), any(), any(), any(),
                any());
    }

    /**
     * La gara non si scrive, e il piano si apre lo stesso: <i>una data segnata che non si è scritta
     * non è una ragione per non dare all'atleta il programma che ha chiesto.</i>
     */
    @Test
    @DisplayName("se la gara non si riesce a segnare, il piano si apre comunque")
    void thePlanOpensEvenIfTheRaceCannotBeWritten() {
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        theProgrammeOpens();

        send(race().title("HYROX Milano"));

        verify(cycles).open(eq(ATHLETE), eq(RaceGoal.HYROX), eq(RACE_DAY), any(), any(), any(),
                any(), org.mockito.ArgumentMatchers.anyBoolean());
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("programme.opened");
    }

    /**
     * <b>Un programma rifiutato non segna la gara.</b> Il blocco si apriva DOPO aver scritto la
     * data: una gara di ieri con «Costruisci il programma» lasciava una riga nel calendario sotto
     * l'errore «quel giorno di gara e' gia' passato», cioe' una data segnata che l'atleta credeva
     * rifiutata. La regola della data passata la tiene solo {@code MacroCycleService.open}: aprirlo
     * prima non la scrive una seconda volta.
     */
    @Test
    @DisplayName("se il programma non si apre, la gara non si segna e l'errore torna nel foglio")
    void aRefusedProgrammeMarksNothing() {
        when(cycles.open(any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(Optional.empty());

        String where = send(race().title("Gara di ieri"));

        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        assertThat(where).isEqualTo("redirect:/programma");
        assertThat(redirect.getFlashAttributes().get("eventError"))
                .as("nel foglio, che si riapre da solo sull'errore")
                .isEqualTo("programme.error.notopened");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("programmeError");
        assertThat(redirect.asMap()).doesNotContainKey("evento");
    }

    /**
     * Arrivando da una gara gia' segnata, il rifiuto riporta alla stessa gara: senza {@code ?evento}
     * il foglio si riapriva al passo 1, vuoto, e la gara da cui si era partiti non c'era piu'.
     */
    @Test
    @DisplayName("un rifiuto arrivando da una gara segnata torna su quella gara")
    void aRefusalFromAMarkedRaceKeepsTheRace() {
        UUID already = UUID.randomUUID();
        when(events.view(ATHLETE, already, TODAY))
                .thenReturn(Optional.of(marked(already)));
        when(cycles.open(any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(Optional.empty());

        send(race().eventId(already));

        assertThat(redirect.getFlashAttributes().get("eventError"))
                .isEqualTo("programme.error.notopened");
        assertThat(redirect.asMap().get("evento")).isEqualTo(already.toString());
    }

    /** Una gara che il programma non conosce: il foglio si riapre, e non si scrive niente. */
    @Test
    @DisplayName("una gara sconosciuta e' un errore del foglio, e torna sulla gara segnata")
    void anUnknownGoalIsAnErrorOfTheSheet() {
        UUID already = UUID.randomUUID();
        when(events.view(ATHLETE, already, TODAY))
                .thenReturn(Optional.of(marked(already)));

        String where = send(race().goal("xxx").eventId(already));

        assertThat(where).isEqualTo("redirect:/programma");
        assertThat(redirect.getFlashAttributes().get("eventError"))
                .isEqualTo("programme.error.incomplete");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("programmeError");
        assertThat(redirect.asMap().get("evento")).isEqualTo(already.toString());
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        verify(cycles, never()).open(any(), any(), any(), any(), any(), any(), any(),
                anyBoolean());
    }

    /** Senza il giorno non c'e' niente da segnare ne' da preparare. */
    @Test
    @DisplayName("senza il giorno, l'errore torna nel foglio")
    void noDayIsAnErrorOfTheSheet() {
        String where = send(new EventSheetPost(null).title("Maratona"));

        assertThat(where).isEqualTo("redirect:/programma");
        assertThat(redirect.getFlashAttributes().get("eventError"))
                .isEqualTo("programme.error.incomplete");
        assertThat(redirect.getFlashAttributes()).doesNotContainKey("programmeError");
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
