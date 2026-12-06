package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.WeekRequest;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AdaptedWeekService;
import app.myono.service.WeekRearrangementService;
import app.myono.service.WeekRequestReader;

/**
 * «Ripianifica la settimana» (30/10): le parole tornano al foglio con l'anteprima o con la frase, e «Applica» rimanda l'elenco
 * nei campi nascosti - che li scrive il mittente: una data fuori dalla settimana, un id storto, dei minuti fuori misura non
 * chiedono niente.
 */
class TheWeekRequestComesBackToTheSheetTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Venerdì 30 ottobre: la settimana è quella del lunedì 26. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 26);

    private final WeekRequestReader reader = mock(WeekRequestReader.class);
    private final WeekRearrangementService rearrangement = mock(WeekRearrangementService.class);
    private final AdaptedWeekService adaptedWeeks = mock(AdaptedWeekService.class);
    private final app.myono.service.WeekAvailabilityService weeks = mock(app.myono.service.WeekAvailabilityService.class);
    private final app.myono.service.DashboardCommentService advice = mock(app.myono.service.DashboardCommentService.class);
    private final WeekRequestController controller;

    TheWeekRequestComesBackToTheSheetTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        when(rearrangement.forTheWeek(ATHLETE, MONDAY)).thenReturn(new WeekRearrangementService.ForTheWeek(List.of(),
                new app.myono.service.WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(),
                MONDAY.plusDays(4), Map.of(), Set.of()));
        controller = new WeekRequestController(reader, rearrangement, adaptedWeeks, current,
                PlannedSessionTestAthlete.today(), weeks, advice);
    }

    private static Map<String, Object> flashOf(RedirectAttributesModelMap redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }

    @Test
    @DisplayName("dai campi nascosti si tiene solo quello che sta nella settimana")
    void theHiddenFieldsAreCheckedAgain() {
        UUID longRun = UUID.randomUUID();
        UUID gym = UUID.randomUUID();
        WeekRequest request = WeekRequestController.requestOf(MONDAY,
                List.of("2026-10-31", "2026-11-02", "domani"),
                List.of(longRun + ":2026-11-01", gym + ":2026-10-30", gym + ":2026-10-29", UUID.randomUUID() + ":2026-10-31",
                        UUID.randomUUID() + ":2026-11-08", "non-un-id:2026-11-01"),
                List.of("2026-10-30:45", "2026-10-30:9000", "2026-10-30", "2026-11-09:30"), null,
                List.of("2026-11-01:STRENGTH", "2026-11-01:PALESTRA", "2026-10-31:RUNNING", "2026-11-09:STRENGTH"));

        assertThat(request.cannot()).containsExactly(LocalDate.of(2026, 10, 31));
        assertThat(request.moves()).as("due sedute, ognuna nel suo giorno; non in un giorno in cui non può, non fuori")
                .containsOnly(Map.entry(longRun, LocalDate.of(2026, 11, 1)), Map.entry(gym, LocalDate.of(2026, 10, 30)));
        assertThat(request.minutes()).containsExactly(Map.entry(LocalDate.of(2026, 10, 30), 45));
        assertThat(request.off()).as("domenica senza palestra; uno sport che non c'e', un giorno in cui non puo' e uno fuori no")
                .containsExactly(Map.entry(LocalDate.of(2026, 11, 1), java.util.Set.of(app.myono.model.SportType.STRENGTH)));
        assertThat(WeekRequestController.requestOf(MONDAY, null, List.of("non-un-id:2026-11-01"), null, null, null)
                .asksAnything()).isFalse();
    }

    @Test
    @DisplayName("le discipline che mancano tornano dal campo nascosto: dentro la settimana, uno sport che c'è, una volta")
    void theMissingComeBack() {
        assertThat(WeekRequestController.missingOf(MONDAY, List.of("2026-10-26:RUNNING", "2026-10-26:RUNNING",
                "2026-11-02:RUNNING", "2026-10-28:NUOTO", "storto", "2026-10-28:STRENGTH")))
                .containsExactly(new WeekRequest.Missing(MONDAY, app.myono.model.SportType.RUNNING),
                        new WeekRequest.Missing(MONDAY.plusDays(2), app.myono.model.SportType.STRENGTH));
        assertThat(WeekRequestController.missingOf(MONDAY, null)).isEmpty();
    }

    @Test
    @DisplayName("le scelte del coach tornano dai campi nascosti: id leggibili, giorni dentro la settimana, il perché nella sua misura")
    void theCoachsChoicesAreCheckedAgain() {
        UUID easyRun = UUID.randomUUID();
        WeekRequest request = WeekRequestController.withTheCoachsChoices(
                WeekRequestController.requestOf(MONDAY, List.of("2026-10-31"), null, null, null, null), MONDAY,
                List.of(easyRun.toString(), "non-un-id"), List.of("2026-10-30", "2026-10-31", "2026-11-09", "domani"),
                "x".repeat(400));

        assertThat(request.drops()).containsExactly(easyRun);
        assertThat(request.easy()).as("non in un giorno in cui non può, non fuori dalla settimana")
                .containsExactly(LocalDate.of(2026, 10, 30));
        assertThat(request.why()).hasSize(WeekRequest.WHY_MOST);
        assertThat(WeekRequestController.withTheCoachsChoices(new WeekRequest(Set.of(), Map.of(), Map.of()), MONDAY, null,
                null, "  ").asksAnything()).isFalse();
    }

    @Test
    @DisplayName("le parole tornano al foglio: con la richiesta letta, o con la frase di cosa non va; troppo lunghe, senza modello")
    void theWordsComeBack() {
        WeekRequest read = new WeekRequest(Set.of(LocalDate.of(2026, 10, 31)), Map.of(), Map.of());
        when(reader.read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(), eq("sabato sono via")))
                .thenReturn(new WeekRequestReader.Read(read, null));
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

        assertThat(controller.read("sabato sono via", null, null, flash)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(flashOf(flash)).containsEntry("replanRequest", read)
                .containsEntry("replanText", "sabato sono via");

        RedirectAttributesModelMap tooLong = new RedirectAttributesModelMap();
        controller.read("x".repeat(app.myono.dto.TextLimits.WEEK_REQUEST + 1), null, null, tooLong);
        assertThat(flashOf(tooLong)).containsEntry("replanError", "replan.error.long");
        verify(reader, never()).read(any(), any(), any(), any(), any(), any(), eq("x".repeat(app.myono.dto.TextLimits.WEEK_REQUEST + 1)));
    }

    @Test
    @DisplayName("la seconda casella del passo 2: le parole nuove si leggono con quelle di prima; troppo lunghe insieme, da sole")
    void theSecondBoxReadsWithTheFirst() {
        // Luca, 06/12: «sotto un secondo box di testo per scrivere nel caso il primo non andasse bene».
        WeekRequest read = new WeekRequest(Set.of(LocalDate.of(2026, 10, 31)), Map.of(), Map.of());
        when(reader.read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(), anyString()))
                .thenReturn(new WeekRequestReader.Read(read, null));

        RedirectAttributesModelMap again = new RedirectAttributesModelMap();
        assertThat(controller.read(" il lungo mettilo venerdì ", null, "sabato sono via", again))
                .isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        verify(reader).read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(),
                eq("sabato sono via\nil lungo mettilo venerdì"));
        assertThat(flashOf(again)).as("e la casella del passo 1 le ha tutte e due")
                .containsEntry("replanText", "sabato sono via\nil lungo mettilo venerdì");

        String long_ = "y".repeat(app.myono.dto.TextLimits.WEEK_REQUEST - 5);
        controller.read("domenica no", null, long_, new RedirectAttributesModelMap());
        verify(reader).read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(), eq("domenica no"));

        controller.read("  ", null, "martedì no", new RedirectAttributesModelMap());
        verify(reader).read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(), eq("martedì no"));
    }

    @Test
    @DisplayName("«Applica» fatto torna all'agenda con la frase; rifiutato torna al foglio con la richiesta e le parole")
    void applyComesBack() {
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN, done))
                .isEqualTo("redirect:/planned");
        assertThat(flashOf(done)).containsEntry("successKey", "replan.done");

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("vecchia"), any(), any()))
                .thenReturn("replan.error.changed");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "vecchia", null, "sabato", null, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                refused)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(flashOf(refused)).containsEntry("replanError", "replan.error.changed")
                .containsEntry("replanText", "sabato").containsKey("replanRequest");

        // Niente chiesto a parole: si applicano i giorni della settimana (Luca, 02/11: le disponibilità prima di tutto), e
        // l'impronta vista la ricontrolla.
        RedirectAttributesModelMap nothing = new RedirectAttributesModelMap();
        assertThat(controller.apply(null, null, null, "abc", null, null, null, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                nothing)).isEqualTo("redirect:/planned");
        verify(adaptedWeeks).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(r -> !r.asksAnything()),
                eq("abc"), any(), any());
    }

    @Test
    @DisplayName("una riorganizzazione confermata fa riscrivere subito il consiglio della Home; rifiutata o «Lascia così», no")
    void aConfirmedReorganisationRewritesTheHomeAdvice() {
        // Luca, 06/12: «ho spostato le sedute, lui però il consiglio ce lo ferma come avevo le sedute prima di riorganizzare».
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("vecchia"), any(), any()))
                .thenReturn("replan.error.changed");
        controller.apply(List.of("2026-10-31"), null, null, "vecchia", null, "sabato", null, null, null, null, null, null, null,
                null, null, null, null, Locale.ITALIAN, new RedirectAttributesModelMap());
        controller.keep(null, new RedirectAttributesModelMap());
        verify(advice, never()).markStale(any(), any(app.myono.model.DashboardBox[].class));

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("abc"), any(), any())).thenReturn(null);
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, null, null, null, null,
                null, null, null, null, Locale.ITALIAN, new RedirectAttributesModelMap());
        verify(advice).markStale(ATHLETE, app.myono.model.DashboardBox.LOAD);
    }

    @Test
    @DisplayName("la settimana dopo: letta dal lunedì dopo, il foglio torna su quella, «Applica» scrive lì")
    void theWeekAfter() {
        // Luca, 30/10: «ripianifica anche settimana dopo».
        LocalDate next = MONDAY.plusWeeks(1);
        when(rearrangement.forTheWeek(ATHLETE, next)).thenReturn(new WeekRearrangementService.ForTheWeek(List.of(),
                new app.myono.service.WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(), next, Map.of(),
                Set.of()));
        WeekRequest read = new WeekRequest(Set.of(next.plusDays(2)), Map.of(), Map.of());
        when(reader.read(eq(ATHLETE), any(), eq(next), eq(next), any(), any(), eq("mercoledì prossimo no")))
                .thenReturn(new WeekRequestReader.Read(read, null));
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

        assertThat(controller.read("mercoledì prossimo no", 1, null, flash))
                .isEqualTo("redirect:/planned?ripianifica&settimana=1&anteprima#settimana");
        assertThat(flashOf(flash)).containsEntry("replanRequest", read);

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(next), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of(next.plusDays(2).toString()), null, null, "abc", null, "", 1, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                done)).isEqualTo("redirect:/planned?settimana=1");
        assertThat(WeekRequestController.mondayFor(LocalDate.of(2026, 10, 30), 7)).as("solo questa o la prossima")
                .isEqualTo(MONDAY);
    }

    @Test
    @DisplayName("sedute spostate a mano: la domanda torna al foglio; «Lasciale così» non scrive, «Spostale» e il campo nascosto sì")
    void theHandMovedQuestion() {
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("abc"), any(), any())).thenAnswer(ask ->
                ((WeekRequest) ask.getArgument(2)).handMoved() == null ? AdaptedWeekService.HAND_MOVED : null);

        RedirectAttributesModelMap asked = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", "accept", "sabato", null, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN, asked)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(flashOf(asked)).containsEntry("replanAskHand", true).doesNotContainKey("replanError")
                .as("la soluzione scelta in «Il piano non torna» torna scelta").containsEntry("conflictChoice", "accept");

        RedirectAttributesModelMap keep = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "lascia", null, null, null, null, null, null, null, null, null, Locale.ITALIAN, keep)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(((WeekRequest) flashOf(keep).get("replanRequest")).keepsTheHandMoved()).isTrue();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(
                r -> r != null && Boolean.FALSE.equals(r.handMoved())), anyString(), any(), any());

        RedirectAttributesModelMap moved = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "sposta", null, null, null, null, null, null, null, null, null, Locale.ITALIAN, moved)).isEqualTo("redirect:/planned");

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, "lascia", null, null, null, null, null, null, null, null, Locale.ITALIAN, carried)).as("dopo «Lasciale così», «Applica» scrive").isEqualTo("redirect:/planned");
    }

    /**
     * La domanda sulle due sedute nello stesso giorno (Luca, 02/11: «preferisci sacrificare delle sedute o mettere due volte
     * corsa e palestra assieme?»): la risposta torna all'anteprima ricalcolata senza scrivere niente, e il campo nascosto la
     * porta ad «Applica».
     */
    @Test
    @DisplayName("«Due nello stesso giorno» e «Lascia saltare»: si torna all'anteprima con la risposta, e niente si scrive")
    void theDoublesAnswerComesBack() {
        RedirectAttributesModelMap yes = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "doppie-si", null, null, null, null, null, null, null, null, null, Locale.ITALIAN, yes)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(((WeekRequest) flashOf(yes).get("replanRequest")).allowsDoubles()).isTrue();

        RedirectAttributesModelMap no = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "doppie-no", null, null, null, null, null,
                null, null, null, null, Locale.ITALIAN, no);
        assertThat(((WeekRequest) flashOf(no).get("replanRequest")).doubles()).isFalse();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), any(), anyString(), any(), any());

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, "si", null, null, null,
                null, null, null, null, Locale.ITALIAN, carried);
        verify(adaptedWeeks).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(WeekRequest::allowsDoubles),
                anyString(), any(), any());
    }

    /**
     * «Quando approvo io» (Luca, 05/11): la domanda sulle due attività uguali di fila torna all'anteprima ricalcolata con la
     * risposta, senza scrivere niente, e il campo nascosto {@code difila} la porta ad «Applica».
     */
    @Test
    @DisplayName("«Sì, di fila» e «Lascia saltare»: si torna all'anteprima con la risposta, e niente si scrive")
    void theAlikeAnswerComesBack() {
        RedirectAttributesModelMap yes = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "difila-si", null, null, null,
                null, null, null, null, null, null, Locale.ITALIAN, yes)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(((WeekRequest) flashOf(yes).get("replanRequest")).allowsAlike()).isTrue();

        RedirectAttributesModelMap no = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "difila-no", null, null, null, null, null, null, null, null, null, Locale.ITALIAN, no);
        assertThat(((WeekRequest) flashOf(no).get("replanRequest")).alike()).isFalse();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), any(), anyString(), any(), any());

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, null, "si", null, null,
                null, null, null, null, Locale.ITALIAN, carried);
        verify(adaptedWeeks).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(WeekRequest::allowsAlike),
                anyString(), any(), any());
    }

    /**
     * «Applica» sistema anche la settimana che la carta «Sistema la settimana» della Home chiede (13/11): la riorganizzazione
     * passa solo da qui, e fino ad allora la confermava il passo 2 di «Sistema la settimana». Un rifiuto non conferma niente.
     */
    @Test
    @DisplayName("«Applica» fatto sistema la settimana e la carta della domenica se ne va; rifiutato no")
    void applyConfirmsTheWeek() {
        LocalDate next = MONDAY.plusWeeks(1);
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(next), any(), eq("abc"), any(), any())).thenReturn(null);
        assertThat(controller.apply(null, null, null, "abc", null, "", 1, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                new RedirectAttributesModelMap())).isEqualTo("redirect:/planned?settimana=1");
        verify(weeks).confirm(eq(ATHLETE), any(), eq(next));

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("vecchia"), any(), any()))
                .thenReturn("replan.error.changed");
        controller.apply(null, null, null, "vecchia", null, "", null, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                new RedirectAttributesModelMap());
        verify(weeks, never()).confirm(eq(ATHLETE), any(), eq(MONDAY));
    }

    /**
     * Luca, 06/12: <i>«aggiunto un bottone "lascia così" se utente non vuole cambiare nulla»</i>. Niente si scrive sulle sedute,
     * e la settimana è sistemata come con «Applica»: la carta «Sistema la settimana» se ne va.
     */
    @Test
    @DisplayName("«Lascia così» non tocca le sedute, sistema la settimana e chiude il foglio")
    void keepItAsItIs() {
        LocalDate next = MONDAY.plusWeeks(1);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(controller.keep(1, redirect)).isEqualTo("redirect:/planned?settimana=1");
        verify(weeks).confirm(eq(ATHLETE), any(), eq(next));
        verify(adaptedWeeks, never()).applyRequest(any(), any(), any(), any(), any(), any());
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("replan.kept");

        assertThat(controller.keep(null, new RedirectAttributesModelMap())).isEqualTo("redirect:/planned");
        verify(weeks).confirm(eq(ATHLETE), any(), eq(MONDAY));
    }

    @Test
    @DisplayName("l'indirizzo del passo 2 di «Sistema la settimana» porta al foglio «Riorganizza» della stessa settimana")
    void theSetupAddressLeadsToTheSheet() {
        assertThat(controller.setup(1)).isEqualTo("redirect:/planned?ripianifica&settimana=1#settimana");
        assertThat(controller.setup(null)).isEqualTo("redirect:/planned?ripianifica#settimana");
    }
}
