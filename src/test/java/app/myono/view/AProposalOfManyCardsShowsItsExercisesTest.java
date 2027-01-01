package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBriefForm;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

/**
 * <b>La proposta di più schede mostra i disegni degli esercizi</b> (06/12, Luca sulle catture di una
 * proposta di tre schede: <i>«Non fa vedere la scheda come nella singola con disegni degli esercizi e blocchi
 * espandibili»</i>). Fino ad allora un elenco di nomi con «3 × 8»: niente disegno, e «Pressa» non diceva che era il lavoro per
 * i quadricipiti che il perché nominava. Dal 01/01 le schede sono un carosello, e una riga dice il disegno, il nome e le serie. Il controller è quello vero, la pagina è resa.
 */
class AProposalOfManyCardsShowsItsExercisesTest {

    private static final String PRESS = "Leg_Press";

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static GymCard card(String name, DayOfWeek day) {
        return new GymCard(name, day, "Perché " + name + ".", List.of(
                new ScannedExercise("Pressa", List.of(new ScannedSet("10", new BigDecimal("62.5"), (short) 90),
                        new ScannedSet("10", null, (short) 90)), "Scendi finché il bacino resta appoggiato.", PRESS),
                new ScannedExercise("Plank", List.of(new ScannedSet("30\"", null, (short) 60)), null, "Plank")));
    }

    private static String proposal() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any())).thenReturn(GymDraft.of(List.of(
                card("Total body A", DayOfWeek.MONDAY), card("Total body B", DayOfWeek.WEDNESDAY),
                card("Total body C", DayOfWeek.SATURDAY))));
        GymBriefForm form = new GymBriefForm();
        form.setGymTimes("3");
        form.setGymCards("day");
        ExtendedModelMap model = new ExtendedModelMap();
        server.controller.draftPlan(new AthleteIntakeForm(), form, "true", model, new MockHttpSession(),
                new MockHttpServletResponse());
        String page = TemplatePages.view("fragments/plan-create :: steps", new HashMap<>(model));
        int start = page.indexOf("gym-proposal");
        assertThat(start).as("la proposta di più schede").isPositive();
        return page.substring(start);
    }

    private static int count(String page, String regex) {
        return (int) Pattern.compile(regex).matcher(page).results().count();
    }

    @Test
    @DisplayName("ogni esercizio è una riga con il disegno del catalogo, le serie e le ripetizioni, e dopo il perché della scheda")
    void everyExerciseIsARowWithItsDrawing() {
        String page = proposal();

        assertThat(count(page, "class=\"gc-what\"")).as("due esercizi per tre schede").isEqualTo(6);
        assertThat(count(page, "class=\"exercise-thumb has-photos\"")).as("il disegno").isEqualTo(6);
        assertThat(page).containsPattern("(?s)gc-what\">Pressa</span>\\s*<span class=\"gc-much\">2 × 10<").contains("1 × 30&quot;")
                .contains("<li class=\"gc-why\">Perché Total body B.</li>");
    }

    @Test
    @DisplayName("le schede si leggono e basta: nessun campo parte con «Salva le schede»")
    void theCardsAreOnlyRead() {
        String page = proposal();
        String cards = page.substring(page.indexOf("class=\"gc-track\""), page.indexOf("gym-revise"));
        assertThat(cards.substring(0, cards.indexOf("</ol>\n    <script"))).doesNotContain("<input").doesNotContain("<textarea");
    }
}
