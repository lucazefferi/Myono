package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.dto.ActivitySummary;
import app.myono.dto.LastSessionCard;
import app.myono.dto.WorkoutRating;
import app.myono.model.SportType;
import app.myono.model.WorkoutEffectiveness;

/**
 * La carta dell'ultima seduta di palestra ha sempre gli stessi quattro riquadri, allo stesso posto.
 *
 * <p><b>Chiesto così:</b> <i>«Il box dell'ultimo allenamento di palestra deve mostrare SEMPRE durata
 * in alto a sinistra, calorie bruciate in alto a destra, tonnellaggio in basso a sinistra e qualità
 * in basso a destra.»</i> Con la fotografia di una seduta di dieci minuti che ne mostrava due —
 * durata e qualità — e di una di un'ora e mezza che ne mostrava quattro diversi: serie, durata,
 * tonnellaggio, qualità.
 *
 * <p>Reso e non letto, perché «sempre» è una proprietà della resa: la seduta peggiore — niente
 * calorie, niente chili, niente voto — deve uscire con quattro riquadri che dicono che cosa manca,
 * nello stesso ordine della migliore.
 */
class TheGymCardAlwaysHasFourTilesTest {

    @Test
    @DisplayName("una seduta completa: durata, calorie, tonnellaggio, qualita'")
    void aFullSession() {
        String html = render(new LastSessionCard(gym(4980, 520), null,
                WorkoutRating.of(WorkoutEffectiveness.GOOD), 7082));

        assertThat(labels(html)).containsExactly("Durata", "Calorie totali", "Tonnellaggio",
                "Qualità allenamento");
        assertThat(html).contains("1:23:00").contains("520 kcal").contains("7.082 kg")
                .contains("BUONA")
                .as("le serie sono nella cartolina e nei dati dei coach, non qui")
                .doesNotContain("Serie");
    }

    @Test
    @DisplayName("una seduta a cui manca tutto: gli stessi quattro, che dicono cosa manca")
    void anEmptySession() {
        String html = render(new LastSessionCard(gym(null, null), null, WorkoutRating.none(), null));

        assertThat(labels(html)).containsExactly("Durata", "Calorie totali", "Tonnellaggio",
                "Qualità allenamento");
        assertThat(html).contains("Non registrata").contains("Non stimate")
                .contains("Non registrato").contains("Non valutato");
    }

    @Test
    @DisplayName("a corpo libero il tonnellaggio lo dice")
    void bodyweight() {
        String html = render(new LastSessionCard(gym(600, 60), null, WorkoutRating.none(), 0));

        assertThat(labels(html)).containsExactly("Durata", "Calorie totali", "Tonnellaggio",
                "Qualità allenamento");
        assertThat(html).contains("Corpo libero").doesNotContain("0 kg");
    }

    /**
     * Sull'allenamento in cima la quarta casella è «Valuta questo allenamento» (02/12, Luca: <i>«Box valutazione allenamento
     * fallo diventare bottone con simbolo AI»</i>, e <i>«voto non si calcola più»</i>): un bottone con la stella, nella
     * griglia, al posto della qualità; anche dove un voto scritto prima c'è.
     */
    @Test
    @DisplayName("in cima la quarta casella è il bottone «Valuta questo allenamento», con la stella")
    void theNewestAsksToBeAssessed() {
        String html = process("fragments/last-session", "sessionBlock", context -> {
            context.setVariable("block", new LastSessionCard(gym(4980, 520), null,
                    WorkoutRating.of(WorkoutEffectiveness.GOOD), 7082));
            context.setVariable("assessHere", true);
            context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        });
        String grid = html.substring(html.indexOf("<ul class=\"metric-grid\""),
                html.indexOf("</ul>", html.indexOf("<ul class=\"metric-grid\"")));

        assertThat(labels(html)).containsExactly("Durata", "Calorie totali", "Tonnellaggio");
        assertThat(grid).contains("<button class=\"metric-ask\"").contains("Valuta questo allenamento")
                .contains("box-ask-icon").contains("hx-post=\"/dashboard/comment/last_session\"")
                .doesNotContain("BUONA").doesNotContain("Qualità allenamento");
    }

    /**
     * <b>Sotto le calorie totali, quante sono attive</b> (Luca, 28/09): la carta diceva 353 e la home
     * 232 per lo stesso allenamento, e niente spiegava che la seconda e' la prima senza il riposo.
     */
    @Test
    @DisplayName("le calorie totali dicono quante sono attive, e senza attive non dicono niente in piu'")
    void theTotalSaysHowManyAreActive() {
        String html = render(new LastSessionCard(gym(4860, 353), null, WorkoutRating.none(), 7233, 232));
        assertThat(html).contains("353 kcal").contains("di cui 232 attive");

        assertThat(render(new LastSessionCard(gym(4860, 353), null, WorkoutRating.none(), 7233)))
                .doesNotContain("attive");
    }

    /**
     * The silhouettes in place of the tonnage (13/12, Luca: «anziché tonnellaggio metti anteprima silouette, solo silouette e
     * colori»): with a muscle map the third tile is the two flat figures with the groups' colours, no label and no kilos, and
     * a tap opens the large map on the workout's page. Without one the tonnage stays.
     */
    @Test
    @DisplayName("con la mappa dei muscoli la terza casella sono le due sagome, solo colori, e aprono la mappa grande")
    void theMusclesTakeTheTonnagesPlace() {
        app.myono.dto.MuscleMap map = new app.myono.dto.MuscleMap(false, 7082, List.of(
                new app.myono.dto.MuscleMap.Group(app.myono.dto.CatalogExercise.Muscle.CHEST, 3000, 42, "#e81c24"),
                new app.myono.dto.MuscleMap.Group(app.myono.dto.CatalogExercise.Muscle.TRICEPS, 700, 10, "#96b88c")));
        ActivitySummary workout = gym(4980, 520);
        String html = render(new LastSessionCard(workout, null, WorkoutRating.none(), 7082, null, map));
        String grid = html.substring(html.indexOf("<ul class=\"metric-grid\""),
                html.indexOf("</ul>", html.indexOf("<ul class=\"metric-grid\"")));

        assertThat(labels(html)).containsExactly("Durata", "Calorie totali", "Qualità allenamento");
        assertThat(grid).contains("class=\"metric metric-muscles\"")
                .contains("href=\"/sessions/" + workout.inAppSessionId() + "?mappa#muscoli\"")
                .contains("maschio-fronte-piatta.png").contains("maschio-retro-piatta.png")
                .contains("fill=\"#e81c24\"").contains("fill=\"#96b88c\"")
                .doesNotContain("7.082 kg").doesNotContain("Tonnellaggio");
    }

    /** Le etichette delle caselle, in ordine: le legge anche {@link ARunCardHasItsTimeAndGradeTest}. */
    static List<String> labelsOf(String html) {
        return labels(html);
    }

    private static List<String> labels(String html) {
        String grid = html.substring(html.indexOf("<ul class=\"metric-grid\""),
                html.indexOf("</ul>", html.indexOf("<ul class=\"metric-grid\"")));
        Matcher m = Pattern.compile("<span class=\"metric-label\">.*?<span>([^<]+)</span>\\s*</span>",
                Pattern.DOTALL).matcher(grid);
        List<String> out = new ArrayList<>();
        while (m.find()) {
            out.add(m.group(1).strip());
        }
        return out;
    }

    private static ActivitySummary gym(Integer seconds, Integer kcal) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-09-22T18:42:00Z"),
                SportType.STRENGTH.id(), null, seconds, null, null, null, null, null, null, null, kcal,
                "IN_APP", UUID.randomUUID(), null, null, null);
    }

    /** Un blocco della carta, reso come lo rende la home; lo usa anche {@link TheWorkoutSaysWhereItsDetailsAreTest}. */
    static String render(LastSessionCard block) {
        return process("fragments/last-session", "sessionBlock", context -> {
            context.setVariable("block", block);
            context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        });
    }

    /** A block as the newest of the card, with «Valuta questo allenamento» as its last tile. */
    static String renderNewest(LastSessionCard block) {
        return process("fragments/last-session", "sessionBlock", context -> {
            context.setVariable("block", block);
            context.setVariable("assessHere", true);
            context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        });
    }

    /**
     * Nell'app, sotto l'ultima sessione, la frase per chi usa un Garmin (30/11, Luca: «apri Garmin Connect e aspetta che
     * ricarichi per mandare l'allenamento a Myono»); nel browser no, perche' li' il telefono non si legge.
     */
    @Test
    void aGarminWorkoutWaitsForGarminConnect() {
        var days = List.of(new app.myono.dto.TrainingDay(java.time.LocalDate.of(2026, 9, 22),
                List.of(new LastSessionCard(gym(4980, 520), null, WorkoutRating.of(WorkoutEffectiveness.GOOD), 7082)),
                List.of()));
        String inTheApp = process("fragments/last-session", "lastSession", context -> {
            context.setVariable("trainingDays", days);
            context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
            context.setVariable("nativeApp", true);
        });

        assertThat(inTheApp).contains("Usi un Garmin? Apri Garmin Connect e aspetta che si aggiorni");
        assertThat(renderCard(days)).doesNotContain("Apri Garmin Connect");
    }

    /** La carta intera, con i suoi giorni: la riga-piega del giorno prima la guarda {@link TheWorkoutSaysWhereItsDetailsAreTest}. */
    static String renderCard(List<app.myono.dto.TrainingDay> days) {
        return process("fragments/last-session", "lastSession", context -> {
            context.setVariable("trainingDays", days);
            context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        });
    }

    static String process(String template, String fragment,
            java.util.function.Consumer<WebContext> variables) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext),
                        new MockHttpServletResponse());
        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        variables.accept(context);
        return ((TemplateEngine) engine).process(template, java.util.Set.of(fragment), context);
    }
}
