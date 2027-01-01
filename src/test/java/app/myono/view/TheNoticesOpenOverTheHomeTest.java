package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.CoachNudgeRepository;
import app.myono.service.CoachNudges;
import app.myono.service.HomeNotices;

/**
 * <b>The notices of the Home open over it until they are settled</b> (23/12, Luca: «Adesso i dolori e altri avvisi come
 * scheda ma che siano fastidiosi finché non vengono risolti così siamo certi che utente li legga, mettici una X per
 * chiuderlo ma se non soddisfatto il giorno dopo torna»). Before, they were cards under «Oggi», and one left unread
 * stayed unread. The real controller and the real page: with something that asks the cards are drawn over everything,
 * with an X that closes them for the athlete's day only.
 */
class TheNoticesOpenOverTheHomeTest {

    private final HomePages home = new HomePages();
    private final CoachNudgeRepository marks = mock(CoachNudgeRepository.class);
    private final String todaysMark = "home-notices:" + BodyPages.NOW.today();

    private String page() throws Exception {
        home.controller.setHomeNotices(new HomeNotices(marks));
        return home.render(Map.of());
    }

    @Test
    @DisplayName("con un avviso che chiede qualcosa le carte si aprono sopra la Home, con la X")
    void theyOpenOverTheHome() throws Exception {
        when(home.planNudge.asksFor(any(), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);

        String page = page();

        assertThat(page).as("a dialog over the page, named by its title")
                .contains("<div class=\"notices-pop is-pop\" role=\"dialog\" aria-modal=\"true\" aria-labelledby=\"avvisi-titolo\">")
                .contains("<h2 class=\"notices-pop-title\" id=\"avvisi-titolo\">Avvisi</h2>");
        assertThat(page).as("the X is a plain form: closed for today")
                .contains("<form class=\"notices-pop-head\" action=\"/dashboard/avvisi-chiusi\" method=\"post\">")
                .contains("aria-label=\"Chiudi gli avvisi per oggi\"");
        int pop = page.indexOf("class=\"notices-pop is-pop\"");
        assertThat(page.indexOf("id=\"imposta-piano\"")).as("the same card, in its place inside the sheet").isGreaterThan(pop);
    }

    @Test
    @DisplayName("chiusi con la X restano nella pagina, come carte; e senza niente da chiedere non si apre niente")
    void closedForTodayTheyAreCards() throws Exception {
        when(home.planNudge.asksFor(any(), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);
        when(marks.taken(BodyPages.ATHLETE, CoachNudges.Kind.CHANGES_SEEN.name(), todaysMark)).thenReturn(true);

        String closed = page();

        assertThat(closed).contains("<div class=\"notices-pop\">").contains("id=\"imposta-piano\"")
                .doesNotContain("is-pop").doesNotContain("notices-pop-head").doesNotContain("role=\"dialog\"");

        when(home.planNudge.asksFor(any(), any())).thenReturn(app.myono.service.PlanNudge.Ask.NOTHING);
        when(marks.taken(any(), any(), any())).thenReturn(false);

        assertThat(page()).as("nothing asks: the Home is the Home").doesNotContain("is-pop").doesNotContain("notices-pop-head");
    }

    @Test
    @DisplayName("la X segna il giorno dell'atleta in sessione: domani il segno è un altro, e tornano")
    void theXIsForTheAthletesDay() {
        home.controller.setHomeNotices(new HomeNotices(marks));

        assertThat(home.controller.noticesClosed()).isEqualTo("redirect:/dashboard");

        verify(marks).claim(BodyPages.ATHLETE, CoachNudges.Kind.CHANGES_SEEN.name(), todaysMark);
        verify(marks, never()).claim(any(), any(), eq("home-notices:" + BodyPages.NOW.today().plusDays(1)));
        HomeNotices notices = new HomeNotices(marks);
        when(marks.taken(BodyPages.ATHLETE, CoachNudges.Kind.CHANGES_SEEN.name(), todaysMark)).thenReturn(true);
        assertThat(notices.closedToday(BodyPages.ATHLETE, BodyPages.NOW.today())).isTrue();
        assertThat(notices.closedToday(BodyPages.ATHLETE, BodyPages.NOW.today().plusDays(1)))
                .as("the day after nothing is marked").isFalse();
    }

    @Test
    @DisplayName("fino alle 04:00 il giorno degli avvisi è ancora ieri: niente peso di domani, e la X di ieri vale")
    void beforeFourTheDayIsStillYesterday() throws Exception {
        java.time.LocalDate today = BodyPages.NOW.today();
        String yesterdaysMark = "home-notices:" + today.minusDays(1);
        when(home.weights.reminderDue(any())).thenReturn(true);
        when(marks.taken(BodyPages.ATHLETE, CoachNudges.Kind.CHANGES_SEEN.name(), yesterdaysMark)).thenReturn(true);

        at(java.time.LocalTime.of(1, 28));
        assertThat(page()).as("01:28: the weight of the new day waits").doesNotContain("Pesati oggi");
        when(home.planNudge.asksFor(any(), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);
        assertThat(page()).as("01:28: closed yesterday evening, still closed").doesNotContain("is-pop");
        home.controller.noticesClosed();
        verify(marks).claim(BodyPages.ATHLETE, CoachNudges.Kind.CHANGES_SEEN.name(), yesterdaysMark);

        at(java.time.LocalTime.of(4, 0));
        assertThat(page()).as("from 04:00 they ask again").contains("is-pop").contains("Pesati oggi");
    }

    private void at(java.time.LocalTime time) {
        when(home.athlete.now()).thenReturn(new app.myono.dto.AthleteNow(BodyPages.NOW.zone(), BodyPages.NOW.today(), time));
    }

    /** Safari cuts what is fixed inside a box that scrolls: the carousel of the Home hid the X on iPhone only (31/12). */
    @Test
    @DisplayName("con gli avvisi aperti il carosello non scorre, o su iPhone taglia la X")
    void theCarouselDoesNotCutThem() throws Exception {
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css")))
                .contains("main.has-carousel .home-track:has(.notices-pop.is-pop) { overflow: visible; }");
    }
}
