package app.hybrx.controller;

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

import app.hybrx.dto.WeekRequest;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AdaptedWeekService;
import app.hybrx.service.WeekRearrangementService;
import app.hybrx.service.WeekRequestReader;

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
    private final WeekRequestController controller;

    TheWeekRequestComesBackToTheSheetTest() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        when(rearrangement.forTheWeek(ATHLETE, MONDAY)).thenReturn(new WeekRearrangementService.ForTheWeek(List.of(),
                new app.hybrx.service.WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(),
                MONDAY.plusDays(4), Map.of(), Set.of()));
        controller = new WeekRequestController(reader, rearrangement, adaptedWeeks, current,
                PlannedSessionTestAthlete.today());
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
                List.of("2026-10-30:45", "2026-10-30:9000", "2026-10-30", "2026-11-09:30"));

        assertThat(request.cannot()).containsExactly(LocalDate.of(2026, 10, 31));
        assertThat(request.moves()).as("due sedute, ognuna nel suo giorno; non in un giorno in cui non può, non fuori")
                .containsOnly(Map.entry(longRun, LocalDate.of(2026, 11, 1)), Map.entry(gym, LocalDate.of(2026, 10, 30)));
        assertThat(request.minutes()).containsExactly(Map.entry(LocalDate.of(2026, 10, 30), 45));
        assertThat(WeekRequestController.requestOf(MONDAY, null, List.of("non-un-id:2026-11-01"), null).asksAnything())
                .isFalse();
    }

    @Test
    @DisplayName("le parole tornano al foglio: con la richiesta letta, o con la frase di cosa non va; troppo lunghe, senza modello")
    void theWordsComeBack() {
        WeekRequest read = new WeekRequest(Set.of(LocalDate.of(2026, 10, 31)), Map.of(), Map.of());
        when(reader.read(eq(ATHLETE), any(), any(), eq(MONDAY), any(), eq("sabato sono via")))
                .thenReturn(new WeekRequestReader.Read(read, null));
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

        assertThat(controller.read("sabato sono via", null, flash)).isEqualTo("redirect:/planned?ripianifica#settimana");
        assertThat(flashOf(flash)).containsEntry("replanRequest", read)
                .containsEntry("replanText", "sabato sono via");

        RedirectAttributesModelMap tooLong = new RedirectAttributesModelMap();
        controller.read("x".repeat(app.hybrx.dto.TextLimits.WEEK_REQUEST + 1), null, tooLong);
        assertThat(flashOf(tooLong)).containsEntry("replanError", "replan.error.long");
        verify(reader, never()).read(any(), any(), any(), any(), any(), eq("x".repeat(app.hybrx.dto.TextLimits.WEEK_REQUEST + 1)));
    }

    @Test
    @DisplayName("«Applica» fatto torna all'agenda con la frase; rifiutato torna al foglio con la richiesta e le parole")
    void applyComesBack() {
        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, null, Locale.ITALIAN, done))
                .isEqualTo("redirect:/planned");
        assertThat(flashOf(done)).containsEntry("successKey", "replan.done");

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(MONDAY), any(), eq("vecchia"), any(), any()))
                .thenReturn("replan.error.changed");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "vecchia", null, "sabato", null, null, null, Locale.ITALIAN,
                refused)).isEqualTo("redirect:/planned?ripianifica#settimana");
        assertThat(flashOf(refused)).containsEntry("replanError", "replan.error.changed")
                .containsEntry("replanText", "sabato").containsKey("replanRequest");

        RedirectAttributesModelMap nothing = new RedirectAttributesModelMap();
        controller.apply(null, null, null, "abc", null, null, null, null, null, Locale.ITALIAN, nothing);
        assertThat(flashOf(nothing)).as("niente chiesto, niente da applicare")
                .containsEntry("replanError", "replan.error.changed");
        verify(adaptedWeeks, never()).applyRequest(any(), any(), eq(new WeekRequest(Set.of(), Map.of(), Map.of())),
                anyString(), any(), any());
    }

    @Test
    @DisplayName("la settimana dopo: letta dal lunedì dopo, il foglio torna su quella, «Applica» scrive lì")
    void theWeekAfter() {
        // Luca, 30/10: «ripianifica anche settimana dopo».
        LocalDate next = MONDAY.plusWeeks(1);
        when(rearrangement.forTheWeek(ATHLETE, next)).thenReturn(new WeekRearrangementService.ForTheWeek(List.of(),
                new app.hybrx.service.WeekRearranger.Plan(List.of(), Set.of(), true), null, List.of(), next, Map.of(),
                Set.of()));
        WeekRequest read = new WeekRequest(Set.of(next.plusDays(2)), Map.of(), Map.of());
        when(reader.read(eq(ATHLETE), any(), eq(next), eq(next), any(), eq("mercoledì prossimo no")))
                .thenReturn(new WeekRequestReader.Read(read, null));
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();

        assertThat(controller.read("mercoledì prossimo no", 1, flash))
                .isEqualTo("redirect:/planned?ripianifica&settimana=1#settimana");
        assertThat(flashOf(flash)).containsEntry("replanRequest", read);

        when(adaptedWeeks.applyRequest(eq(ATHLETE), eq(next), any(), eq("abc"), any(), any())).thenReturn(null);
        RedirectAttributesModelMap done = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of(next.plusDays(2).toString()), null, null, "abc", null, "", 1, null, null, Locale.ITALIAN,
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
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", "accept", "sabato", null, null, null,
                Locale.ITALIAN, asked)).isEqualTo("redirect:/planned?ripianifica#settimana");
        assertThat(flashOf(asked)).containsEntry("replanAskHand", true).doesNotContainKey("replanError")
                .as("la soluzione scelta in «Il piano non torna» torna scelta").containsEntry("conflictChoice", "accept");

        RedirectAttributesModelMap keep = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "lascia", null,
                Locale.ITALIAN, keep)).isEqualTo("redirect:/planned?ripianifica#settimana");
        assertThat(((WeekRequest) flashOf(keep).get("replanRequest")).keepsTheHandMoved()).isTrue();
        verify(adaptedWeeks, never()).applyRequest(any(), any(), org.mockito.ArgumentMatchers.argThat(
                r -> r != null && Boolean.FALSE.equals(r.handMoved())), anyString(), any(), any());

        RedirectAttributesModelMap moved = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, "sposta", null,
                Locale.ITALIAN, moved)).isEqualTo("redirect:/planned");

        RedirectAttributesModelMap carried = new RedirectAttributesModelMap();
        assertThat(controller.apply(List.of("2026-10-31"), null, null, "abc", null, "sabato", null, null, "lascia",
                Locale.ITALIAN, carried)).as("dopo «Lasciale così», «Applica» scrive").isEqualTo("redirect:/planned");
    }
}
