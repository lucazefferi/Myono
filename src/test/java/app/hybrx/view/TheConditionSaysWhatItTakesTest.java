package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ConditionToday;
import app.hybrx.dto.ConditionToday.Reason;
import app.hybrx.dto.ConditionToday.Source;
import app.hybrx.dto.DailyCheckInForm;
import app.hybrx.dto.DashboardSummary;

/**
 * La «?» della condizione dice da cosa è fatta oggi e cosa manca (Luca, 29/10, la condizione completa:
 * {@code docs/lavoro/SETTIMANA-ADATTIVA.md} §3.0, «La «?» della condizione dice da cosa è fatta oggi e cosa manca, invece di
 * nasconderlo»), e la frase sotto l'anello nomina il corpo quando è lui a tenerlo giù.
 */
class TheConditionSaysWhatItTakesTest {

    private static String hero(ConditionToday condition) {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), condition));
        model.put("energy", new app.hybrx.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        return TemplatePages.view("fragments/readiness-hero :: hero", model);
    }

    private static String explanation(ConditionToday condition) {
        return textOf(hero(condition), "(?s)<details class=\"explain readiness-state\">.*?<p class=\"explain-body\">(.*?)</p>");
    }

    /** Il testo del primo pezzo che il modello trova, come lo legge il fumetto: senza tag, spazi uniti. */
    private static String textOf(String page, String pattern) {
        java.util.regex.Matcher found = java.util.regex.Pattern.compile(pattern).matcher(page);
        assertThat(found.find()).as(pattern).isTrue();
        return org.springframework.web.util.HtmlUtils.htmlUnescape(found.group(1).replaceAll("<[^>]+>", ""))
                .replaceAll("\\s+", " ").strip();
    }

    @Test
    @DisplayName("la «?» dice cosa pesa oggi, a parole, e cosa non sa")
    void theQuestionMarkSaysWhy() {
        String text = explanation(new ConditionToday(List.of(Reason.SLEEP_UNDER_6, Reason.FATIGUE_4),
                Set.of(Source.STEPS, Source.EATING)));

        assertThat(text).as("oggi per primo: il resto e' la spiegazione di sempre")
                .startsWith("Cosa pesa oggi: molto poco sonno stanotte, stanco secondo il check-up."
                        + " Non ho: i passi dei giorni scorsi, i pasti di ieri. Quanto sei pronto");
        // Luca, 02/11: le fasce, i punti tolti e le soglie sono segreti industriali. Era «da 80 pronto a spingere [...] toglie
        // fino a 30 punti», e ogni motivo con la sua soglia e i suoi punti: «sonno sotto le 6 ore (−10)».
        assertThat(text).as("nessuna cifra: ne' fasce, ne' punti, ne' soglie").doesNotContainPattern("[0-9]")
                .doesNotContain("punti").doesNotContain("−").doesNotContain("%");
    }

    @Test
    @DisplayName("con tutto in ordine dice che non pesa niente, e niente «Non ho»")
    void nothingTaken() {
        assertThat(explanation(ConditionToday.none())).startsWith("Oggi non pesa niente in più. Quanto sei pronto");
    }

    @Test
    @DisplayName("quando il corpo toglie più dell'allenamento, la frase sotto l'anello lo dice")
    void theNoteNamesTheBody() {
        String page = hero(new ConditionToday(List.of(Reason.SLEEP_UNDER_5, Reason.FATIGUE_5, Reason.STEPS_SPIKE),
                Set.of()));

        assertThat(textOf(page, "(?s)<p class=\"muted readiness-note\">(.*?)</p>"))
                .startsWith("Oggi il corpo è un po' sotto");
    }
}
