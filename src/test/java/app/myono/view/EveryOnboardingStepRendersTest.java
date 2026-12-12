package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import app.myono.dto.AthleteProfile;
import app.myono.dto.GoalsForm;
import app.myono.dto.ProfileForm;
import app.myono.model.Accent;
import app.myono.model.AthleteGoal;
import app.myono.model.Lifestyle;
import app.myono.model.OnboardingStep;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.service.OnboardingService;

/**
 * Ogni schermata della configurazione guidata si rende, e si rende tutta.
 *
 * <p>Sono undici schermate che **nessuno rivede mai**: si attraversano una volta sola, il giorno
 * dell'iscrizione, e chi lavora al progetto le ha già attraversate. Un difetto lì dentro non viene
 * riferito da nessuno — lo incontra solo chi si sta iscrivendo, cioè esattamente la persona che non
 * ha ancora un motivo per scrivere a qualcuno invece di chiudere la scheda.
 *
 * <p>Quindi si rendono qui, tutte, a ogni build. E si rendono <b>intere</b>: il modo in cui questa
 * applicazione si rompe più spesso è una pagina che si tronca a metà <b>con stato 200</b> — un
 * frammento a parametri dentro al {@code <main>}, un {@code #{...}} annidato — e sopra al taglio
 * sembra tutto a posto.
 *
 * <p>Le immagini che questo test scrive in {@code target/onboarding} sono l'altra metà: una regola
 * di disegno si verifica guardandola, e queste schermate non le guarda nessuno.
 */
class EveryOnboardingStepRendersTest {

    /** Dove finiscono le pagine rese, per poterle guardare. */
    private static final Path OUT = Path.of("target/onboarding");

    @Test
    @DisplayName("tutte e undici le schermate si rendono intere")
    void everyStepRendersWhole() throws Exception {
        Files.createDirectories(OUT);

        for (OnboardingStep step : OnboardingStep.values()) {
            String main = render(step);

            assertThat(main)
                    .as(step.id() + ": la pagina si è troncata, e una pagina troncata arriva con"
                            + " stato 200 — nessuno se ne accorge se non rendendola")
                    .contains("</main>");
            assertThat(main)
                    .as(step.id() + ": il guscio della procedura non c'è")
                    .contains("class=\"onboarding\"")
                    .contains("class=\"dash-progress\"");
            // La barra in basso non si disegna durante la configurazione: è una strada sola, e
            // cinque destinazioni in mezzo allo schermo sono un invito ad abbandonarla.
            assertThat(main)
                    .as(step.id() + ": la barra in basso non ha niente da fare qui")
                    .doesNotContain("class=\"bottom-bar\"");
            if (step == OnboardingStep.PLAN) {
                // Stessa lezione della schermata delle discipline: un banco che non semina
                // l'elenco rende un <select> vuoto ed è verde su un controllo senza scelte
                // dentro. La prima voce è "decide il coach", che è anche il valore di partenza.
                assertThat(main)
                        .as("le divisioni si disegnano, e la prima è quella che non sceglie")
                        .contains("Decidi tu, Myono")
                        .contains("Spinta / trazione / gambe")
                        .contains("name=\"days\"")
                        .as("e che tipo di scheda vuole ottenere, che è un'altra domanda")
                        .contains("Mettere massa")
                        .contains("name=\"focus\"");
            }
            if (step == OnboardingStep.SPORTS) {
                // Il banco passava un modulo vuoto, quindi l'elenco delle discipline non si
                // disegnava affatto e la prova era verde su una schermata senza niente dentro.
                // Un banco che non puo' vedere il guasto non e' una conferma.
                assertThat(main)
                        .as("le discipline si disegnano, e con loro i campi del livello")
                        .contains("discipline-pick")
                        .contains("discipline-level")
                        .as("il titolo che rende il livello una sezione invece di due caselle")
                        .contains("Il tuo livello")
                        .as("i due passi della corsa, che sono due domande diverse")
                        // In caselle dal 26/11 (la tastiera numerica dell'iPhone non ha i due punti): 3:40 e 4:15.
                        .containsPattern("disciplines\\[\\d+\\]\\.oneKmM\"[^>]*value=\"3\"")
                        .containsPattern("disciplines\\[\\d+\\]\\.oneKmS\"[^>]*value=\"40\"")
                        .containsPattern("disciplines\\[\\d+\\]\\.fiveKmM\"[^>]*value=\"4\"")
                        .containsPattern("disciplines\\[\\d+\\]\\.fiveKmS\"[^>]*value=\"15\"")
                        .as("i massimali della palestra")
                        .contains("110")
                        .as("e per ogni altra disciplina il suo dato (31/10): Hyrox, CrossFit, camminata; il nuoto è uscito il 12/12")
                        .doesNotContain("Passo sui 100 m").contains("Miglior tempo mezzo Hyrox").contains("Principiante")
                        .contains("Km medi a settimana");
            }

            Files.writeString(OUT.resolve(step.id() + ".html"),
                    withTheStylesheetInline(main));
        }
    }

    /**
     * La schermata intera, aperta come la apre il browser: il controller vero con i servizi finti
     * ({@link OnboardingPages}), e la vista risolta e resa con il layout.
     *
     * <p>Dal taglio 10 (27/09) non più un modello scritto a mano: quello aveva il passo precedente «body»
     * anche sul corpo e tutte le discipline con le sedute, e una prova sul modello a mano è verde su un
     * controller che non mette nel modello quello che la pagina legge (i campi del corpo, le due obbligatorie
     * del benvenuto, le barre).
     *
     * <p>Un atleta a metà strada, e non vuoto di proposito: un modulo vuoto non mostra come si vede una
     * risposta già data, e "ce l'hai già" è uno stato che queste schermate sanno dire. Il livello dichiarato
     * (i due passi e il massimale) e la palestra con il coach disponibile, perché un banco che non semina
     * l'elenco rende un {@code <select>} vuoto ed è verde su un controllo senza scelte dentro.
     */
    private static String render(OnboardingStep step) {
        OnboardingPages pages = new OnboardingPages();
        for (OnboardingStep before : OnboardingStep.values()) {
            if (before.ordinal() < step.ordinal() && before.asksSomething()) {
                pages.satisfied.put(before, true);
            }
        }
        org.mockito.Mockito.when(pages.users.getGoalsForm(OnboardingPages.ATHLETE)).thenAnswer(ask ->
                GoalsForm.of(List.of(), new java.math.BigDecimal("74"), List.of(
                        new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.RUNNING,
                                new BigDecimal("35"), 4,
                                new app.myono.dto.AthleteDiscipline.Level(6, 220, 255, null, null)),
                        new app.myono.dto.AthleteDiscipline(app.myono.model.SportType.STRENGTH,
                                null, 3,
                                new app.myono.dto.AthleteDiscipline.Level(2, null, null,
                                        new BigDecimal("110"), new BigDecimal("80"))))));
        org.mockito.Mockito.when(pages.gym.isAvailable()).thenReturn(true);
        org.mockito.Mockito.when(pages.gym.suggestedTimes(OnboardingPages.ATHLETE)).thenReturn(3);
        return pages.page(step);
    }

    /**
     * La stessa pagina con il foglio di stile dentro invece che linkato.
     *
     * <p>Serve solo a poterla aprire da un file: la CSP qui non c'e', e un {@code <link>} a
     * {@code /css/app.css} da {@code file://} non arriva da nessuna parte.
     */
    private static String withTheStylesheetInline(String html) throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        return html.replaceFirst(
                "<link[^>]*href=\"[^\"]*app\\.css[^\"]*\"[^>]*>",
                java.util.regex.Matcher.quoteReplacement("<style>" + css + "</style>"));
    }
}
