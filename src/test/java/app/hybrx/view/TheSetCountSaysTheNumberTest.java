package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * <b>«3 serie», non «COUNT serie»</b> (05/10, trovato nelle catture del lotto 3 del catalogo). Sotto il nome di ogni
 * esercizio della scheda nuova lo script riscrive quante serie ha, da una frase che il template gli lascia con un
 * segnaposto. Il segnaposto era {@code __COUNT__}, e i doppi trattini bassi in Thymeleaf sono la pre-elaborazione:
 * l'attributo usciva «COUNT serie», lo script cercava {@code __COUNT__}, non lo trovava, e l'atleta leggeva «COUNT
 * serie» su ogni esercizio della proposta di Hybrx e dopo ogni serie aggiunta o tolta. Un legame fra due file si prova
 * sui due lati: la pagina resa, e il segnaposto che lo script sostituisce.
 */
class TheSetCountSaysTheNumberTest {

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("la frase delle serie porta il segnaposto che lo script sostituisce")
    void theScriptFindsItsPlaceholder() throws IOException {
        Map<String, Object> model = new GymPages.Server().newPlan("own");
        model.put("currentPath", "/plans");
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String page = LayoutPages.render("plan/new", model, true);
        Matcher attribute = Pattern.compile("data-plan-create-set-many=\"([^\"]*)\"").matcher(page);
        assertThat(attribute.find()).as("la frase sul modulo").isTrue();

        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        String setCountText = script.substring(script.indexOf("function setCountText("));
        Matcher placeholder = Pattern.compile("many\\.replace\\('([^']+)'").matcher(setCountText);
        assertThat(placeholder.find()).as("il segnaposto che lo script sostituisce").isTrue();

        assertThat(attribute.group(1).replace(placeholder.group(1), "3")).isEqualTo("3 serie");
    }
}
