package app.myono.view;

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

import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DailyCheckInView;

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
    @DisplayName("la colonna dei numeri non dice la sua altezza, e la ridice solo con una piega aperta")
    void theNumbersTakeTheRingsHeight() throws Exception {
        String css = css();
        assertThat(css).contains(".condition-numbers { flex: 1 1 0; min-width: 0; container-type: size; }")
                .contains(".condition-numbers:has(details[open]) { container-type: inline-size; }")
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
     * <b>Le «?» sono fumetti, ovunque, uno alla volta</b> (Luca, 30/09: <i>«le ? non devono fare allargare la card, devono essere
     * tooltip»</i>, poi <i>«tutti i ? devono seguire nuova regola, inoltre quando apro un nuovo ? quello precedente deve chiudersi, un
     * solo fumetto a schermo alla volta»</i>). Il comportamento l'ha visto Chromium, con un dito vero, su tutte le «?» della home, della
     * carta «Oggi» e dei collegamenti: la pagina non cresce di un punto, due tocchi lasciano un fumetto solo, la stessa «?» o un tocco
     * fuori lo chiudono. Qui si tiene fermo quello che lo produce: il tocco sulla «?» non apre la piega, il fumetto e' uno solo e figlio
     * di {@code <body>} - dentro alla piega le carte lo tagliavano e le tessere accanto gli passavano sopra - e non prende il dito.
     */
    @Test
    @DisplayName("una «?» apre un fumetto solo, sopra la pagina, largo quanto la sua carta")
    void theQuestionMarksAreBubbles() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        String bubbles = js.substring(js.indexOf(" * Le «?» sono fumetti."), js.indexOf("})();", js.indexOf(" * Le «?» sono fumetti.")));
        assertThat(bubbles).contains("event.target.closest('details.explain > summary')").contains("event.preventDefault();")
                .contains("document.body.appendChild(fumetto);").contains("chiudi();\n    var foglio = piega.closest('dialog[open]');")
                .as("dentro a un foglio aperto il fumetto va nel foglio, o il <dialog> modale lo copre (03/10)")
                .contains("if (fumetto.parentNode !== casa) casa.appendChild(fumetto);")
                .as("fuori da carte e sezioni, la riga della «?» e non la «?»: era un fumetto largo 22 punti (26/10)")
                .contains("|| piega.closest('section') || piega.parentElement || piega;")
                .contains("Math.min(Math.max(r.width, LARGO_ALMENO), 520, window.innerWidth - 2 * margine)")
                .contains("piega.closest('.readiness') || piega.closest('.card, .page-top, .record-sheet-body')\n        || piega.closest('section')")
                .as("il testo passa come testo").doesNotContain("innerHTML");
        String css = css();
        String rule = css.substring(css.indexOf(".fumetto {"), css.indexOf("}", css.indexOf(".fumetto {")));
        assertThat(rule).contains("position: absolute;").contains("pointer-events: none;").contains("background: var(--accent);")
                .contains("color: #000;");
        assertThat(css).as("sul viola pieno il nero fa 3,3 a 1: il fondo si schiarisce")
                .contains(":root[data-accent=\"chrome\"] .fumetto { background: color-mix(in srgb, var(--accent) 55%, white); }");
        assertThat(css).contains(".condition-card .readiness > .readiness-left,\n.condition-card .readiness > .condition-numbers { flex: 1 1 50%; }");
    }

    @Test
    @DisplayName("il check-up fatto lascia la tessera verso /check-up; da fare apre il foglio")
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
                .contains("href=\"/check-up\"")
                .as("dal 12/11 una tessera: «Check-up» sopra e lo stato sotto")
                .containsPattern("checkin-door-label\"[^>]*>Check-up<").containsPattern("checkin-door-word\"[^>]*>Fatto<")
                .as("fatto, niente foglio e niente aggancio per lo script").doesNotContain("checkin-dialog")
                .doesNotContain("data-checkin-open");
    }
}
