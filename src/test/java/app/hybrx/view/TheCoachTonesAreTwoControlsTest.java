package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.controller.CoachToneController;
import app.hybrx.dto.CoachTones;
import app.hybrx.model.CoachTone;
import app.hybrx.service.UserService;

/**
 * {@code /coach} è la pagina 22 del mock (taglio 7, 26/09): due controlli a tre pastiglie e una riga sotto.
 *
 * <p><b>Prima</b> erano sei riquadri, e in ognuno il nome e la frase intera in un {@code <label>}: il
 * maiuscolo spaziato della regola dei campi scriveva «PAZIENTE E SPIEGA IL PERCHÉ…» (regola 7 del mock: il
 * maiuscolo solo per etichette corte). <b>Ora</b> nella pastiglia c'è il nome del livello, e la frase sta
 * in una riga sotto, una per livello, legata al suo radio ({@code aria-describedby}): si vede quella del
 * livello scelto, e senza script (o senza {@code :has()}) tutte e tre. Un modulo solo, e il salva resta
 * la barra in sovraimpressione con «Annulla» (la richiesta scritta, contro il «si salva al tocco» del mock).
 */
class TheCoachTonesAreTwoControlsTest {

    @Test
    @DisplayName("un modulo, due gruppi di tre pastiglie, il nome del livello nell'etichetta e la frase fuori")
    void twoControlsOfThree() {
        String main = page();
        String form = TemplatePages.element(main, "id=\"coach-tone-form\"");

        assertThat(count(main, "<form")).as("un modulo solo").isEqualTo(1);
        assertThat(form).contains("autocomplete=\"off\"");
        assertThat(count(form, "<fieldset")).isEqualTo(2);
        assertThat(count(form, "class=\"programme-pill\"")).isEqualTo(6);
        Matcher label = Pattern.compile("(?s)<label class=\"programme-pill\">(.*?)</label>").matcher(form);
        while (label.find()) {
            String text = label.group(1).replaceAll("<[^>]+>", " ").strip();
            assertThat(text.length()).as("un'etichetta corta: %s", text).isLessThanOrEqualTo(12);
        }
        assertThat(count(form, "class=\"tone-what\"")).isEqualTo(6);
        assertThat(form).contains("Diretto e pratico, come un coach parla a chi si allena con regolarità.")
                .contains("Ti dice lo scarto rispetto ai tuoi obiettivi e si ferma lì.");
    }

    @Test
    @DisplayName("ogni radio dice la sua riga, e la riga c'è con quell'id")
    void everyRadioNamesItsLine() {
        String form = TemplatePages.element(page(), "id=\"coach-tone-form\"");
        Matcher radio = Pattern.compile("aria-describedby=\"([^\"]+)\"").matcher(form);
        int radios = 0;
        while (radio.find()) {
            assertThat(form).contains("id=\"" + radio.group(1) + "\"");
            radios++;
        }
        assertThat(radios).isEqualTo(6);
    }

    @Test
    @DisplayName("il salva resta: la barra con «Annulla» e «Salva», e il bottone del modulo visibile a tutti; la nota ultima")
    void theSaveStays() {
        String main = page();
        String bar = TemplatePages.element(main, "data-watch=\"coach-tone-form\"");
        assertThat(bar).as("la barra, con l'uscita e il salva (la richiesta scritta: «Salva, ma anche annulla»)")
                .contains("data-discard").contains("form=\"coach-tone-form\"");
        assertThat(main).contains("class=\"btn btn-primary coach-tone-save\"");
        assertThat(main.lastIndexOf("coach-tone-limits")).isGreaterThan(main.indexOf("coach-tone-form"));
    }

    @Test
    @DisplayName("il foglio di stile mostra la riga del livello scelto, per ognuno dei tre")
    void theStylesheetShowsTheChosenLine() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        for (CoachTone tone : CoachTone.values()) {
            assertThat(css).contains(".coach-tone-card:has(input[value=\"" + tone.id() + "\"]:checked)"
                    + " .tone-what:not([data-tone-what=\"" + tone.id() + "\"])");
        }
    }

    static String page() {
        UserService users = mock(UserService.class);
        when(users.getCoachTones(CoachPages.ATHLETE)).thenReturn(new CoachTones(CoachTone.BALANCED, CoachTone.BALANCED));
        ExtendedModelMap model = new ExtendedModelMap();
        String view = new CoachToneController(users, BodyPages.signedIn()).coachPage(model);
        return BodyPages.render(view, model);
    }

    static int count(String text, String needle) {
        return TheCheckUpPageReadsLikeTheMockTest.count(text, needle);
    }
}
