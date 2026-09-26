package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.CycleView;
import app.hybrx.dto.CycleWeek;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.model.CyclePhase;
import app.hybrx.model.EventKind;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.AthleteResultService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

/**
 * Quanti passi ha il foglio «Fissa una gara o un evento» lo decide il server.
 *
 * <p>Il foglio e' uno solo, e le domande del programma - per quale gara, quante volte a settimana, il
 * passo e i chilometri - hanno senso solo dove un programma si puo' aprire: il generatore acceso e
 * nessun blocco gia' aperto. Altrove il foglio e' il solo passo 1, e segna la data e basta.
 *
 * <p>{@code planSteps} e' la parola sola con cui il controller lo dice al template: un foglio che
 * decidesse da se' guardando {@code generatorOn} e {@code cycle} scriverebbe la stessa condizione
 * una seconda volta, e lo storico delle gare, che non ha ne' l'uno ne' l'altro, sbaglierebbe per
 * primo.
 */
class ProgrammeSheetStepsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 25);

    private final ProgrammeService programme = mock(ProgrammeService.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);

    private Model page(boolean generatorOn, boolean aBlockIsOpen, UUID evento) {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Atleta", Role.USER));
        when(athlete.now())
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(programme.isAvailable()).thenReturn(generatorOn);
        when(planned.thisWeek(ATHLETE)).thenReturn(new WeekAtAGlance(List.of()));
        if (aBlockIsOpen) {
            when(programme.view(any(), any()))
                    .thenReturn(Optional.of(new CycleView(RaceGoal.HYROX, "13 dicembre 2026")));
            when(programme.programme(ATHLETE)).thenReturn(List.of(new WeekProgramme(
                    new CycleWeek(1, 1, CyclePhase.BUILD, false, TODAY, TODAY.plusDays(6)),
                    BigDecimal.ZERO, List.of())));
            when(programme.weekNumberOn(ATHLETE, TODAY)).thenReturn(1);
        } else {
            when(programme.view(any(), any())).thenReturn(Optional.empty());
        }

        Model model = new ExtendedModelMap();
        new ProgrammeController(programme, mock(MacroCycleService.class), athlete, currentUser,
                planned, events, mock(AthleteResultService.class), mock(MessageSource.class), new app.hybrx.util.RateLimiter(), 30)
                .page(null, evento, null, null, null, model);
        return model;
    }

    @Test
    @DisplayName("generatore acceso e nessun blocco: tre passi, e tutto quello che servono")
    void withTheGeneratorOnTheSheetHasThreeSteps() {
        Model model = page(true, false, null);

        assertThat(model.getAttribute("planSteps")).isEqualTo(true);
        assertThat(model.getAttribute("goals")).isNotNull();
        assertThat(model.getAttribute("planKinds"))
                .as("i tipi con programma escono da EventKind.deservesAPlan()")
                .isEqualTo("RACE,TEST");
        assertThat(model.getAttribute("weekdays")).isNotNull();
        assertThat(model.getAttribute("suggestedRace")).isNotNull();
    }

    /**
     * A generatore spento il foglio segna la data e basta, e la settimana gia' programmata non si
     * legge: la domanda «riscrivila o parti da lunedi'» sta nel passo 3, che non c'e'. Era una query
     * per ogni visita della pagina, per una risposta che nessuno vedeva.
     */
    @Test
    @DisplayName("generatore spento: un passo solo, e la settimana non si legge")
    void withTheGeneratorOffTheSheetHasOneStep() {
        Model model = page(false, false, null);

        assertThat(model.getAttribute("planSteps")).isEqualTo(false);
        assertThat(model.getAttribute("planKinds")).isNull();
        assertThat(model.getAttribute("suggestedRace")).isNull();
        verify(planned, never()).thisWeek(any());
    }

    @Test
    @DisplayName("con un blocco aperto: il foglio non sa niente del programma")
    void withABlockOpenTheSheetHasOneStep() {
        Model model = page(true, true, null);

        assertThat(model.getAttribute("planSteps")).isNull();
        assertThat(model.getAttribute("planKinds")).isNull();
        assertThat(model.getAttribute("week")).isNotNull();
    }

    /**
     * <b>Un {@code ?evento=} di un tipo senza programma non apre niente.</b> Il foglio arrivato da
     * una gara parte dal passo 2 e ha solo Gara e Test fra i tipi: con un rientro si sarebbe aperto
     * su un passo senza il tipo scelto e senza un comando per fissarlo. L'offerta «Preparala» si fa
     * solo su gara e test, quindi l'indirizzo arriva cosi' solo scritto a mano.
     */
    @Test
    @DisplayName("un ?evento= di un rientro non apre il foglio del programma")
    void aReturnDoesNotComeWithAProgramme() {
        UUID rientro = UUID.randomUUID();
        when(events.view(ATHLETE, rientro, TODAY)).thenReturn(Optional.of(new AthleteEventView(
                rientro, TODAY.plusDays(20), EventKind.RETURN, "Rientro", null, null, 20, null,
                null)));

        Model model = page(true, false, rientro);

        assertThat(model.getAttribute("fromEvent")).isNull();
        assertThat(model.getAttribute("planSteps")).isEqualTo(true);
    }

    /**
     * <b>E nemmeno quello di una gara gia' corsa.</b> Il foglio si apriva al passo 2 con una data
     * passata in sola lettura, «Costruisci» veniva rifiutato sempre - la data e' passata - e il
     * rifiuto rimandava allo stesso {@code ?evento=}, cioe' allo stesso foglio con lo stesso errore:
     * un giro senza uscita. L'offerta «Preparala» si fa solo per le gare davanti, e la regola qui e'
     * la stessa.
     */
    @Test
    @DisplayName("un ?evento= di una gara gia' passata non apre il foglio su quella gara")
    void aPastRaceDoesNotComeWithAProgramme() {
        UUID corsa = UUID.randomUUID();
        when(events.view(ATHLETE, corsa, TODAY)).thenReturn(Optional.of(new AthleteEventView(
                corsa, TODAY.minusDays(34), EventKind.RACE, "Mezza di Bergamo", null, null, -34,
                null, null)));

        Model model = page(true, false, corsa);

        assertThat(model.getAttribute("fromEvent")).isNull();
        assertThat(model.getAttribute("suggestedRace")).isNotEqualTo(TODAY.minusDays(34));
    }

    /**
     * <b>Una gara di oggi non si prepara piu'.</b> Fino al 26/09 si': «il giorno stesso non e'
     * passato». Ma dodici settimane di preparazione verso una gara che si corre stasera - o che si e'
     * gia' corsa, come nella verifica del 26/09, dove fissare una gara di oggi gia' finita proponeva
     * «Vuoi un programma costruito apposta? Preparala» - sono un'offerta che dice che l'applicazione
     * non ha capito cosa e' stato scritto. La regola e' quella di AthleteEventView.canBePrepared: da
     * domani in poi.
     */
    @Test
    @DisplayName("un ?evento= di una gara di oggi non la porta nel foglio: si prepara da domani in poi")
    void aRaceTodayIsNotPreparedAnyMore() {
        UUID oggi = UUID.randomUUID();
        when(events.view(ATHLETE, oggi, TODAY)).thenReturn(Optional.of(new AthleteEventView(
                oggi, TODAY, EventKind.TEST, "Test dei 5000", null, null, 0, null, null)));

        assertThat(page(true, false, oggi).getAttribute("fromEvent")).isNull();

        UUID domani = UUID.randomUUID();
        when(events.view(ATHLETE, domani, TODAY)).thenReturn(Optional.of(new AthleteEventView(
                domani, TODAY.plusDays(1), EventKind.TEST, "Test dei 5000", null, null, 1, null, null)));
        assertThat(page(true, false, domani).getAttribute("fromEvent")).isNotNull();
    }

    @Test
    @DisplayName("un ?evento= di una gara la porta nel foglio")
    void aRaceComesWithItsProgramme() {
        UUID gara = UUID.randomUUID();
        when(events.view(ATHLETE, gara, TODAY)).thenReturn(Optional.of(new AthleteEventView(
                gara, TODAY.plusDays(40), EventKind.RACE, "Maratona", null, null, 40, null,
                null)));

        Model model = page(true, false, gara);

        assertThat(model.getAttribute("fromEvent")).isNotNull();
        assertThat(model.getAttribute("suggestedRace")).isEqualTo(TODAY.plusDays(40));
    }
}
