package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;

/**
 * Invio negli obiettivi fa «Avanti», non «Analizza» (taglio 10, D8, 27/09).
 *
 * <p><b>Prima</b> il primo bottone d'invio del modulo, in ordine di documento, era «Analizza» ({@code formaction}
 * verso la lettura del coach), e l'invio implicito - il tasto Invio, o «Vai» della tastiera del telefono nel peso
 * target - usa il primo: con la casella vuota si leggeva «Scrivi qualcosa in più.» e le spunte non si salvavano;
 * con del testo scritto, si pagava una lettura del modello che nessuno aveva chiesto.
 *
 * <p>Il bottone predefinito è il primo <b>del modulo</b>, compresi quelli fuori dal {@code <form>} che lo nominano
 * con {@code form=}: la prova calcola il proprietario di ogni bottone, così un «Analizza» portato fuori e messo
 * prima con {@code form="goals-form"} è rosso (critica del server, E11).
 */
class EnterOnTheGoalsIsContinueTest {

    @Test
    @DisplayName("il bottone predefinito del modulo degli obiettivi non ha formaction")
    void theDefaultButtonIsContinue() {
        String page = new OnboardingPages().page(OnboardingStep.GOALS);
        List<String> buttons = submittersOf(page, "goals-form");

        assertThat(buttons).as("il modulo ha i suoi bottoni").hasSizeGreaterThanOrEqualTo(2);
        assertThat(buttons.get(0)).as("il primo bottone d'invio del modulo, quello che parte con Invio")
                .doesNotContain("formaction");
        assertThat(buttons).anySatisfy(button -> assertThat(button).contains("formaction=\"/welcome/goals/read\""));
    }

    /** The opening tags of the submit buttons owned by the form with this id, in document order. */
    static List<String> submittersOf(String page, String formId) {
        int formStart = page.indexOf("id=\"" + formId + "\"");
        assertThat(formStart).as("il modulo " + formId + " c'è").isNotNegative();
        formStart = page.lastIndexOf("<form", formStart);
        int formEnd = page.indexOf("</form>", formStart);
        List<String> owned = new ArrayList<>();
        Matcher button = Pattern.compile("<button\\b[^>]*>").matcher(page);
        while (button.find()) {
            String tag = button.group();
            if (tag.contains("type=\"button\"")) {
                continue;
            }
            Matcher named = Pattern.compile("\\sform=\"([^\"]+)\"").matcher(tag);
            boolean mine = named.find() ? named.group(1).equals(formId)
                    : button.start() > formStart && button.start() < formEnd;
            if (mine) {
                owned.add(tag);
            }
        }
        return owned;
    }

    /** La prova vede anche il bottone portato fuori dal modulo con form=, messo prima di lui. */
    @Test
    @DisplayName("la prova vede un bottone con form= fuori dal modulo")
    void theTestSeesAButtonOutsideTheForm() {
        String page = "<button type=\"submit\" form=\"g\" formaction=\"/x\">A</button>"
                + "<form id=\"g\"><button type=\"submit\">B</button></form>";
        assertThat(submittersOf(page, "g").get(0)).contains("formaction");
    }
}
