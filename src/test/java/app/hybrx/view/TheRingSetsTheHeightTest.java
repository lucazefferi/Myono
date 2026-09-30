package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.dto.DailyCheckInView;

/**
 * <b>Nella carta «Oggi» l'altezza la decide il riquadro dell'anello</b> (Luca, 30/09, con le fotografie di due home: <i>«c'è
 * troppo spazio vuoto [...] estendile verticalmente per quadrare con box del cerchio (rimetti collegamento al check-in sotto al
 * cerchio) [...] se ci sono sonno e passi comprimi verticalmente le altre due e facci rientrare le card sonno e passi senza
 * modificare dimensione del box del cerchio»</i>). La fila era alta quanto la colonna dei numeri, e sotto lo stato dell'anello
 * restava un vuoto; con il check-up fatto la pastiglia spariva e il vuoto cresceva.
 *
 * <p>Le misure le ha prese Chromium alle due larghezze (360 e 390), con e senza passi e sonno: qui si tiene ferma la regola che le
 * produce, perche' la cascata delle prove non sa valutare {@code container-type} ne' {@code :has}.
 */
class TheRingSetsTheHeightTest {

    private static String css() throws Exception {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("la colonna dei numeri non dice la sua altezza, e la ridice solo con «e altre N» aperto")
    void theNumbersTakeTheRingsHeight() throws Exception {
        String css = css();
        assertThat(css).contains(".condition-numbers { flex: 1 1 0; min-width: 0; container-type: size; }")
                .contains(".condition-numbers:has(.week-more[open]) { container-type: inline-size; }")
                .contains(".condition-numbers .tiles > .tile-wide { align-self: stretch; }")
                .as("una misura minima delle tessere allungherebbe di nuovo la fila oltre l'anello")
                .doesNotContain(".condition-numbers .tiles > .tile-wide { min-height");
    }

    @Test
    @DisplayName("passi e sonno restano affiancati anche a 360: una sotto l'altra schiacciavano le tessere grandi")
    void stepsAndSleepSideBySide() throws Exception {
        assertThat(css()).contains("grid-template-columns: 1fr 1fr;").doesNotContain("minmax(72px, 1fr)");
    }

    /**
     * Sul telefono di Davide (30/09) una riga vuota fra «Questa settimana» e «17%», e «e altre 1» sul bordo basso: la piega
     * dell'etichetta ({@code .explain}, {@code flex: 1 1 auto}, scritto per le righe) cresceva nella tessera, che e' una colonna, e si
     * prendeva lo spazio avanzato. E «oggi non hai ancora registrato niente» andava su due righe, la seconda sul bordo.
     */
    @Test
    @DisplayName("l'etichetta non cresce, cifra e piede stanno a meta', e la frase delle calorie sta su una riga")
    void noRoomAboveAndNothingOnTheEdge() throws Exception {
        String css = css();
        assertThat(css).contains(".condition-numbers .tile-wide > .tile-explain { flex: none; }")
                .contains(".condition-numbers .tile-wide .tile-value, .condition-numbers .tile-wide .tile-value b { line-height: 1; }")
                .contains(".condition-numbers .tiles .tile-burn .tile-hint { white-space: nowrap;");
    }

    /**
     * <b>Le «?» sono fumetti, non allungano la carta</b> (Luca, 30/09: <i>«le ? non devono fare allargare la card, devono essere
     * tooltip, altrimenti si sminchia tutto, si allunga»</i>). La spiegazione aperta esce dal flusso ed e' larga quanto la fila, e le
     * due colonne sono larghe uguale, perche' la misura del fumetto parte da una delle due. Visto in Chromium a 360 e 390: la fila resta
     * alta 266 con ognuna delle tre spiegazioni aperta.
     */
    @Test
    @DisplayName("le tre «?» della carta «Oggi» si aprono sopra la carta, larghe quanto la fila")
    void theQuestionMarksAreTooltips() throws Exception {
        String css = css();
        assertThat(css).contains("""
                .condition-card .readiness-left .readiness-state[open] > .explain-body,
                .condition-numbers .tile-explain[open] > .explain-body {
                  position: absolute;""")
                .contains("  width: calc(200% + 16px);")
                .contains(".condition-card .readiness > .readiness-left,\n.condition-card .readiness > .condition-numbers { flex: 1 1 50%; }")
                .contains(".condition-card .readiness-left,\n.condition-numbers .tile-photo { overflow: visible; }")
                .as("una piega aperta non ridice piu' l'altezza della colonna").doesNotContain(".condition-numbers:has(details[open])");
    }

    @Test
    @DisplayName("il check-up fatto lascia la pastiglia, verde, verso /check-up; da fare apre il foglio")
    void theCheckUpDoorStays() {
        Map<String, Object> model = new HashMap<>();
        model.put("checkInForm", new DailyCheckInForm());
        String todo = TemplatePages.view("fragments/daily-check-in :: door", model);
        assertThat(todo).contains("href=\"/check-up?compila=true\"").contains("checkin-dialog");

        LocalDate today = LocalDate.of(2026, 9, 30);
        model.put("dailyCheckIn", new DailyCheckInView(today, 4, 2, 2, 2, 4, Set.of(), null,
                Instant.parse("2026-09-30T07:00:00Z")));
        String done = TemplatePages.view("fragments/daily-check-in :: door", model);
        assertThat(done).contains("class=\"checkin-door\"").contains("class=\"checkin-state is-done\"")
                .contains("href=\"/check-up\"").contains("Check-up fatto")
                .as("fatto, niente foglio e niente aggancio per lo script").doesNotContain("checkin-dialog")
                .doesNotContain("data-checkin-open");
    }
}
