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
    private final WeekRequestController controller;

    TheWeekRequestComesBackToTheSheetTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        when(rearrangement.forTheWeek(ATHLETE, MONDAY)).thenReturn(new WeekRearrangementService.ForTheWeek(List.of(),
                new app.myono.service.WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(),
                MONDAY.plusDays(4), Map.of(), Set.of()));
        controller = new WeekRequestController(reader, rearrangement, adaptedWeeks, current,
                PlannedSessionTestAthlete.today(), weeks);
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
    @DisplayName("le parole tornano al foglio: con la richiesta letta, o con la frase di cosa non va; troppo lunghe, senza modello")
    void theWordsComeBack() {
        WeekRequest read = new WeekRequest(Set.of(LocalDate.of(2026, 10, 31)), Map.of(), Map.of());
        when(reader.read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(), eq("sabato sono via")))
                .thenReturn(new WeekRequestReader.Read(read, null));
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

        assertThat(controller.read("sabato sono via", null, flash)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(flashOf(flash)).containsEntry("replanRequest", read)
                .containsEntry("replanText", "sabato sono via");

        RedirectAttributesModelMap tooLong = new RedirectAttributesModelMap();
        controller.read("x".repeat(app.myono.dto.TextLimits.WEEK_REQUEST + 1), null, tooLong);
        assertThat(flashOf(tooLong)).containsEntry("replanError", "replan.error.long");
        verify(reader, never()).read(any(), any(), any(), any(), any(), any(), eq("x".repeat(app.myono.dto.TextLimits.WEEK_REQUEST + 1)));
    }

    @Test
    @DisplayName("«Applica» fatto torna all'agenda con la frase; rifiutato torna al foglio con la richiesta e le parole")
    void applyComesBack() {
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, null, null, null, null, null, null, Locale.ITALIAN, done))
                .isEqualTo("redirect:/planned");
        assertThat(flashOf(done)).containsEntry("successKey", "replan.done");

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("vecchia"), any(), any()))
                .thenReturn("replan.error.changed");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "vecchia", null, "sabato", null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                refused)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(flashOf(refused)).containsEntry("replanError", "replan.error.changed")
                .containsEntry("replanText", "sabato").containsKey("replanRequest");

        // Niente chiesto a parole: si applica la settimana degli orari (Luca, 02/11: le disponibilità prima di tutto), e
        // l'impronta vista la ricontrolla.
        RedirectAttributesModelMap nothing = new RedirectAttributesModelMap();
        assertThat(controller.apply(null, null, null, "abc", null, null, null, null, null, null, null, null, null, null, null, Locale.ITALIAN,
                nothing)).isEqualTo("redirect:/planned");
        verify(adaptedWeeks).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(r -> !r.asksAnything()),
                eq("abc"), any(), any());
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

        assertThat(controller.read("mercoledì prossimo no", 1, flash))
                .isEqualTo("redirect:/planned?ripianifica&settimana=1&anteprima#settimana");
        assertThat(flashOf(flash)).containsEntry("replanRequest", read);

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(next), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of(next.plusDays(2).toString()), null, null, "abc", null, "", 1, null, null, null, null, null, null, null, null, Locale.ITALIAN,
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
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", "accept", "sabato", null, null, null, null, null, null, null,
                null, null, Locale.ITALIAN, asked)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(flashOf(asked)).containsEntry("replanAskHand", true).doesNotContainKey("replanError")
                .as("la soluzione scelta in «Il piano non torna» torna scelta").containsEntry("conflictChoice", "accept");

        RedirectAttributesModelMap keep = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "lascia", null, null, null, null, null,
                null, null, Locale.ITALIAN, keep)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(((WeekRequest) flashOf(keep).get("replanRequest")).keepsTheHandMoved()).isTrue();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(
                r -> r != null && Boolean.FALSE.equals(r.handMoved())), anyString(), any(), any());

        RedirectAttributesModelMap moved = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "sposta", null, null, null, null, null,
                null, null, Locale.ITALIAN, moved)).isEqualTo("redirect:/planned");

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, "lascia", null, null, null, null,
                null, null, Locale.ITALIAN, carried)).as("dopo «Lasciale così», «Applica» scrive").isEqualTo("redirect:/planned");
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
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "doppie-si", null, null, null, null, null,
                null, null, Locale.ITALIAN, yes)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(((WeekRequest) flashOf(yes).get("replanRequest")).allowsDoubles()).isTrue();

        RedirectAttributesModelMap no = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "doppie-no", null, null, null, null, null, null, null,
                Locale.ITALIAN, no);
        assertThat(((WeekRequest) flashOf(no).get("replanRequest")).doubles()).isFalse();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), any(), anyString(), any(), any());

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, "si", null, null, null, null, null,
                Locale.ITALIAN, carried);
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
                null, null, null, null, Locale.ITALIAN, yes)).isEqualTo("redirect:/planned?ripianifica&anteprima#settimana");
        assertThat(((WeekRequest) flashOf(yes).get("replanRequest")).allowsAlike()).isTrue();

        RedirectAttributesModelMap no = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "difila-no", null, null, null, null, null, null,
                null, Locale.ITALIAN, no);
        assertThat(((WeekRequest) flashOf(no).get("replanRequest")).alike()).isFalse();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), any(), anyString(), any(), any());

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, null, "si", null, null, null, null,
                Locale.ITALIAN, carried);
        verify(adaptedWeeks).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(WeekRequest::allowsAlike),
                anyString(), any(), any());
    }

    /**
     * «Sistema la settimana» (31/10, F4 di DA-FARE §49), il passo 1: «Mostra la settimana» senza parole non chiama il modello -
     * la settimana è quella degli orari - e con le parole le legge come «Riorganizza»; si va sempre al passo 2.
     */
    @Test
    @DisplayName("«Mostra la settimana»: senza parole niente modello, con le parole la lettura; sempre al passo 2")
    void showGoesToStepTwo() {
        RedirectAttributesModelMap silent = new RedirectAttributesModelMap();
        assertThat(controller.show("  ", 1, silent)).isEqualTo("redirect:/settimana?settimana=1");
        assertThat(flashOf(silent)).containsEntry("replanRequest", WeekRequestController.NOTHING_ASKED);
        verify(reader, never()).read(any(), any(), any(), any(), any(), any(), anyString());

        when(rearrangement.forTheWeek(ATHLETE, MONDAY)).thenReturn(new WeekRearrangementService.ForTheWeek(List.of(),
                new app.myono.service.WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(),
                MONDAY.plusDays(4), Map.of(), Set.of()));
        WeekRequest asked = new WeekRequest(Set.of(MONDAY.plusDays(5)), Map.of(), Map.of(), null);
        when(reader.read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), any(), eq("sabato no")))
                .thenReturn(new WeekRequestReader.Read(asked, null));
        RedirectAttributesModelMap said = new RedirectAttributesModelMap();
        assertThat(controller.show("sabato no", null, said)).isEqualTo("redirect:/settimana");
        assertThat(flashOf(said)).containsEntry("replanRequest", asked).containsEntry("replanText", "sabato no");
    }

    /**
     * Il passo 2: «Conferma la settimana» applica i passi anche senza parole (la settimana degli orari ha i suoi) e conferma la
     * settimana degli orari, e la carta della domenica se ne va; una settimana che va già bene si conferma e basta
     * ({@code nulla}). Un rifiuto torna al passo 2, non al foglio di «Riorganizza».
     */
    @Test
    @DisplayName("«Conferma la settimana»: applica e conferma gli orari; una settimana già buona si conferma; un rifiuto torna al passo 2")
    void confirmTheWeek() {
        LocalDate next = MONDAY.plusWeeks(1);
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(next), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(null, null, null, "abc", null, "", 1, null, null, null, null, null, null, "settimana", null, Locale.ITALIAN, done))
                .isEqualTo("redirect:/planned?settimana=1");
        assertThat(flashOf(done)).containsEntry("successKey", "setup.done");
        verify(weeks).confirm(eq(ATHLETE), any(), eq(next));

        RedirectAttributesModelMap same = new RedirectAttributesModelMap();
        assertThat(controller.apply(null, null, null, "zzz", null, "", 1, null, null, null, null, null, null, "settimana", "1", Locale.ITALIAN, same))
                .isEqualTo("redirect:/planned?settimana=1");
        verify(adaptedWeeks, never()).applyRequest(any(), any(), any(), eq("zzz"), any(), any());

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(next), any(), eq("vecchia"), any(), any()))
                .thenReturn("replan.error.changed");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.apply(null, null, null, "vecchia", null, "", 1, null, null, null, null, null, null, "settimana", null, Locale.ITALIAN,
                refused)).isEqualTo("redirect:/settimana?settimana=1");
        assertThat(flashOf(refused)).containsEntry("replanError", "replan.error.changed");
    }

    @Test
    @DisplayName("la pagina del passo 2 calcola l'anteprima dalla richiesta in flash, o dagli orari soli")
    void stepTwoComputesThePreview() {
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        assertThat(controller.setup(1, model, Locale.ITALIAN)).isEqualTo("training/week-setup");
        verify(adaptedWeeks).ofRequest(ATHLETE, MONDAY.plusWeeks(1), WeekRequestController.NOTHING_ASKED, Locale.ITALIAN);
        assertThat(model.get("setupNext")).isEqualTo(true);
        assertThat(model.get("setupMonday")).isEqualTo(MONDAY.plusWeeks(1));
    }
}
