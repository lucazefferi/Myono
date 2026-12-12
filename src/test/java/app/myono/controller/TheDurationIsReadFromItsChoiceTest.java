package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.util.RateLimiter;

/**
 * «Quanto dura» decide quale campo conta (25/11, Luca: <i>«se seleziono in weeks devo vedere solo "Weeks, 1 to 52" se
 * seleziono Until vedo solo il campo Until, il server deve prendere il valore in base al tipo di "how long" selezionato»</i>).
 * Con i due campi a vista si scrivevano le settimane con «Fino al» scelto, e il piano chiedeva la data. La pagina mostra un
 * campo per scelta, legato al valore della sua pastiglia; il server legge solo quello della scelta, anche quando arrivano
 * tutti e due (senza script si vedono tutti e due).
 */
class TheDurationIsReadFromItsChoiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String UNTIL = "2027-01-31";

    private final PlanBookService book = mock(PlanBookService.class);
    private final PlanBookController controller;

    TheDurationIsReadFromItsChoiceTest() {
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        controller = new PlanBookController(book, mock(ProgrammeService.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class), currentUser, mock(CurrentAthlete.class), new RateLimiter(), 30,
                mock(app.myono.service.OnboardingService.class), mock(GymBuilder.class),
                mock(app.myono.service.WeekAvailabilityService.class), null);
        when(book.create(any(), any())).thenReturn(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 8, 0, 0));
    }

    private PlanBookService.Request send(String duration) {
        controller.save("IMPROVE_SPORT", null, "RUNNING", null, duration, "8", UNTIL, null, null, null, null, null,
                (short) 3, null, null, null, null, null, null, "nuove", null, null, List.of("", "MONDAY", "WEDNESDAY",
                        "FRIDAY"), null, Map.of(), Locale.ITALIAN, new RedirectAttributesModelMap());
        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), request.capture());
        return request.getValue();
    }

    @Test
    @DisplayName("«In settimane» legge le settimane, anche con un giorno scritto in «Fino al»")
    void weeksReadTheWeeks() {
        PlanBookService.Request request = send("settimane");
        assertThat(request.weeks()).isEqualTo(8);
        assertThat(request.until()).isNull();
    }

    @Test
    @DisplayName("«Fino a un giorno» legge il giorno, anche con le settimane scritte")
    void aDateReadsTheDate() {
        PlanBookService.Request request = send("data");
        assertThat(request.until()).isEqualTo(LocalDate.parse(UNTIL));
        assertThat(request.weeks()).isNull();
    }

    @Test
    @DisplayName("la pagina ha un campo per scelta, legato al valore della pastiglia, e lo script li alterna")
    void thePageShowsOneFieldPerChoice() throws IOException {
        String page = Files.readString(Path.of("src/main/resources/templates/training/plan-new.html"),
                StandardCharsets.UTF_8);
        Matcher radio = Pattern.compile("name=\"durata\" value=\"([a-z]+)\"[^>]*data-plan-duration>").matcher(page);
        List<String> choices = radio.results().map(found -> found.group(1)).toList();
        assertThat(choices).as("le due pastiglie si fanno trovare dallo script").containsExactly("settimane", "data");
        String weeks = between(page, "data-plan-duration-for=\"settimane\"", "</div>");
        String date = between(page, "data-plan-duration-for=\"data\"", "</div>");
        assertThat(weeks).contains("name=\"settimane\"").doesNotContain("name=\"fine\"");
        assertThat(date).contains("name=\"fine\"").doesNotContain("name=\"settimane\"");

        // Dal 30/11 lo script della pagina è plan-new.js, e ridisegna le parti a ogni scelta cambiata, la durata compresa.
        String script = Files.readString(Path.of("src/main/resources/static/js/plan-new.js"), StandardCharsets.UTF_8);
        assertThat(script).as("lo script nasconde il campo dell'altra scelta, e riguarda quando la scelta cambia")
                .contains("'[data-plan-duration-for]'").contains("[data-plan-duration]:checked")
                .containsPattern("addEventListener\\('change'[\\s\\S]*?refresh\\(form\\);\\s*(keep\\(form\\);\\s*)?\\}\\);");
    }

    private static String between(String text, String from, String to) {
        int start = text.indexOf(from);
        assertThat(start).as("c'è %s", from).isNotNegative();
        return text.substring(start, text.indexOf(to, start));
    }
}
