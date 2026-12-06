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
 * <b>La proposta di più schede mostra gli esercizi come quella di una scheda sola</b> (06/12, Luca sulle catture di una
 * proposta di tre schede: <i>«Non fa vedere la scheda come nella singola con disegni degli esercizi e blocchi
 * espandibili»</i>). Fino ad allora un elenco di nomi con «3 × 8»: niente disegno, e «Pressa» non diceva che era il lavoro per
 * i quadricipiti che il perché nominava. Il controller è quello vero, la pagina è resa.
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
    @DisplayName("ogni esercizio è una riga che si apre, con il disegno del catalogo, le serie e la nota")
    void everyExerciseIsARowThatOpens() {
        String page = proposal();

        assertThat(count(page, "<details class=\"plan-read-fold\" data-plan-read-fold")).as("due esercizi per tre schede")
                .isEqualTo(6);
        assertThat(count(page, "class=\"exercise-thumb has-photos\"")).as("il disegno, nella riga e nella carta aperta")
                .isEqualTo(12);
        assertThat(page).contains("Esercizio 1").contains("Esercizio 2").contains("2 × 10")
                .contains("<span class=\"gym-card-box\">62,5</span>").contains("<span class=\"gym-card-box\">90</span>")
                .contains("Scendi finché il bacino resta appoggiato.");
    }

    @Test
    @DisplayName("le scatole si leggono e basta: non sono campi, non partono con «Crea le 3 schede» e non lo fermano")
    void theBoxesAreOnlyRead() {
        String page = proposal();

        assertThat(count(page, "class=\"gym-card-box\"")).as("tre scatole per serie, tre serie per scheda").isEqualTo(27);
        String cards = page.substring(page.indexOf("class=\"gym-card card\""), page.indexOf("gym-revise"));
        assertThat(cards).doesNotContain("<input").doesNotContain("<textarea")
                .doesNotContain("data-plan-create-exercise-list");
    }
}
