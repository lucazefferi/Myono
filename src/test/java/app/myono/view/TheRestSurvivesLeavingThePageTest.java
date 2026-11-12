package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Il recupero sopravvive all'uscita dalla pagina</b> (02/11, Luca: <i>«Tornando alla home e poi di nuovo all'esecuzione il
 * timer del riposo è sparito, assolutamente non deve succedere, ingrandisci font del timer riposo»</i>). Il conto stava solo
 * nella memoria della pagina. Ora la scadenza sta sul telefono con la seduta a cui appartiene, e tornando la pillola riparte
 * dal suo istante. Provato anche nel browser: spuntata una serie, la home, e di nuovo la seduta, con il tempo che scorre.
 */
class TheRestSurvivesLeavingThePageTest {

    private static String rest() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("var pillola = document.querySelector('[data-rest-timer]');");
        assertThat(from).isPositive();
        return code.substring(from, code.indexOf("})();\n", code.indexOf("function riprendi()", from)));
    }

    @Test
    @DisplayName("la pillola si ricorda quando parte e con il +30, si dimentica quando se ne va, e riparte sulla sua seduta")
    void theRestIsRemembered() throws IOException {
        String rest = rest();
        assertThat(ScriptSource.function(rest, "ricorda")).contains("window.localStorage.setItem(CHIAVE")
                .contains("seduta: window.location.pathname").contains("fine: finisceA");
        assertThat(ScriptSource.function(rest, "parti")).contains("ricorda();");
        assertThat(ScriptSource.function(rest, "spegni")).contains("dimentica();");
        assertThat(rest.substring(rest.indexOf("finisceA += 30000;"))).contains("ricorda();");
        String back = rest.substring(rest.indexOf("function riprendi()"));
        assertThat(back).contains("salvato.seduta !== window.location.pathname")
                .contains("Date.now() >= salvato.fine")
                .contains(".session-top .session-counter[data-session-running]")
                .contains("finisceA = salvato.fine;").contains("battito = window.setInterval(disegna, 250);");
    }

    @Test
    @DisplayName("il tempo del recupero è a 30 punti")
    void theTimeIsBig() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        String rule = css.substring(css.indexOf("\n.rest-timer-n {"));
        assertThat(rule.substring(0, rule.indexOf('}'))).contains("font-size: 30px;");
    }
}
