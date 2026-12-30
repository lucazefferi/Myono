package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * Il carosello di «Oggi» sulla home (06/12, Luca: <i>«La pastiglia attività in programma oggi portala sotto le altre e falla un
 * po' più bassa»</i> e <i>«voglio che la pastiglia abbia possibilità di scorrere lateralmente come in carosello mostrando le
 * prossime sedute programmate, senza ricaricare la pagina»</i>): al posto di «Questa settimana», sotto l'anello e i numeri, una
 * scheda per seduta - prima quelle di oggi, o il riposo, poi le prossime da fare -, e ognuna apre la sua scheda o l'agenda.
 */
class TodayCarouselTest {

    /** Domenica: il giorno dopo è lunedì, e la settimana della striscia finisce qui. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    private static PlannedSessionView session(SportType sport, LocalDate day, UUID planId, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, null, null, planId,
                planId == null ? null : "Gambe", null, status, null, null);
    }

    @Test
    @DisplayName("oggi prima, una da fare prima di una fatta e una con la scheda prima di una senza; poi le prossime da fare")
    void theSlidesInOrder() {
        PlannedSessionView run = session(SportType.RUNNING, TODAY, null, PlannedStatus.PLANNED);
        PlannedSessionView gym = session(SportType.STRENGTH, TODAY, UUID.randomUUID(), PlannedStatus.PLANNED);
        PlannedSessionView done = session(SportType.STRENGTH, TODAY, UUID.randomUUID(), PlannedStatus.DONE);
        PlannedSessionView skipped = session(SportType.SWIMMING, TODAY, null, PlannedStatus.SKIPPED);
        PlannedSessionView yesterday = session(SportType.RUNNING, TODAY.minusDays(1), null, PlannedStatus.PLANNED);
        PlannedSessionView tuesday = session(SportType.RUNNING, TODAY.plusDays(2), null, PlannedStatus.PLANNED);
        PlannedSessionView mondayDone = session(SportType.RUNNING, TODAY.plusDays(1), null, PlannedStatus.DONE);
        PlannedSessionView monday = session(SportType.STRENGTH, TODAY.plusDays(1), UUID.randomUUID(), PlannedStatus.PLANNED);

        List<DayPlan.Slide> slides = DayPlan.slides(List.of(
                new DayPlan(TODAY.minusDays(1), List.of(yesterday)),
                new DayPlan(TODAY, List.of(done, skipped, run, gym)),
                new DayPlan(TODAY.plusDays(1), List.of(mondayDone, monday)),
                new DayPlan(TODAY.plusDays(2), List.of(tuesday))), TODAY);

        assertThat(slides).extracting(DayPlan.Slide::session).containsExactly(gym, run, done, monday, tuesday);
        assertThat(slides.get(0).nearnessKey(TODAY)).isEqualTo("planned.today");
        assertThat(slides.get(3).nearnessKey(TODAY)).isEqualTo("planned.tomorrow");
        assertThat(slides.get(4).nearnessKey(TODAY)).as("martedì si dice col nome").isNull();
    }

    @Test
    @DisplayName("oggi senza sedute è il riposo, e il carosello si ferma a sette schede")
    void restAndAtMostSeven() {
        List<DayPlan> days = new java.util.ArrayList<>();
        days.add(new DayPlan(TODAY, List.of()));
        for (int day = 1; day <= 14; day++) {
            days.add(new DayPlan(TODAY.plusDays(day), List.of(session(SportType.RUNNING, TODAY.plusDays(day), null,
                    PlannedStatus.PLANNED))));
        }
        List<DayPlan.Slide> slides = DayPlan.slides(days, TODAY);
        assertThat(slides).hasSize(DayPlan.SLIDES);
        assertThat(slides.get(0).isRest()).isTrue();
        assertThat(slides.get(0).day()).isEqualTo(TODAY);
        assertThat(slides.get(1).day()).isEqualTo(TODAY.plusDays(1));

        assertThat(DayPlan.slides(null, TODAY)).as("senza giorni letti, niente carosello").isEmpty();
    }

    @Test
    @DisplayName("con la striscia sfogliata lontano oggi non è fra i giorni letti: niente carosello, non un riposo che non c'è")
    void noCarouselWhenTodayWasNotRead() {
        List<DayPlan> farAway = List.of(new DayPlan(TODAY.plusWeeks(3), List.of(
                session(SportType.RUNNING, TODAY.plusWeeks(3), null, PlannedStatus.PLANNED))));
        assertThat(DayPlan.slides(farAway, TODAY)).isEmpty();
    }

    @Test
    @DisplayName("ogni scheda è un collegamento: la scheda d'allenamento, o l'agenda sulla seduta; il riposo apre la settimana")
    void everySlideIsALink() {
        PlannedSessionView gym = session(SportType.STRENGTH, TODAY, UUID.randomUUID(), PlannedStatus.PLANNED);
        PlannedSessionView run = session(SportType.RUNNING, TODAY.plusDays(3), null, PlannedStatus.PLANNED);
        String carousel = carousel(DayPlan.slides(List.of(new DayPlan(TODAY, List.of(gym)),
                new DayPlan(TODAY.plusDays(3), List.of(run))), TODAY));

        assertThat(carousel).contains("role=\"region\"").contains("aria-label=\"Oggi e le prossime sedute\"");
        assertThat(carousel).contains("<a class=\"today-slide\" href=\"/plans/" + gym.planId() + "\" data-photo=\"gym\"")
                // The new Bento's discipline sign leads the word, hidden in Galassia (15/12).
                .containsPattern("(?s)<span class=\"today-slide-when\"><span class=\"today-slide-sign only-bento\" aria-hidden=\"true\">.*?</span>oggi</span>")
                .contains("<span class=\"today-slide-name\">Palestra</span>");
        assertThat(carousel).contains("href=\"/planned?seduta=" + run.id() + "#settimana\" data-photo=\"run\"")
                .containsPattern("(?s)<span class=\"today-slide-when\"><span class=\"today-slide-sign only-bento\".*?</span>mercoledì 9</span>")
                .contains("<span class=\"today-slide-name\">Corsa</span>");

        String rest = carousel(DayPlan.slides(List.of(new DayPlan(TODAY, List.of())), TODAY));
        assertThat(rest).contains("<a class=\"today-slide is-rest\" href=\"/planned#settimana\" data-photo=\"calendar\"")
                .contains("<span class=\"today-slide-name\">Riposo</span>");
    }

    @Test
    @DisplayName("il carosello è l'ultima della colonna dei numeri, sotto «Energia istantanea», e «Questa settimana» non c'è più")
    void lastInTheNumbersColumn() {
        Map<String, Object> model = model(DayPlan.slides(List.of(new DayPlan(TODAY, List.of())), TODAY));
        model.put("instantEnergy", new app.myono.dto.InstantEnergy(app.myono.dto.InstantEnergy.State.READY, 60));
        String hero = TemplatePages.view("fragments/readiness-hero :: hero", model);
        assertThat(hero).doesNotContain("tile-week").doesNotContain("Questa settimana");
        // Luca, 06/12, con il disegno: «la pastiglia dell'attività sotto a quella delle calorie lì, dei passi e del sonno».
        String tiles = TemplatePages.element(hero, "class=\"tiles");
        int energy = tiles.indexOf("class=\"energy-now");
        int carousel = tiles.indexOf("class=\"today-carousel\"");
        assertThat(energy).isPositive();
        assertThat(carousel).as("dentro alla colonna dei numeri, dopo «Energia istantanea»").isGreaterThan(energy);
    }

    /**
     * Luca, 06/12, cerchiando il bordo destro della pastiglia: <i>«Nella pastiglia non deve vedersi la fetta della
     * successiva»</i>; e <i>«l'immagine dentro la pastiglia un po' più grande perché sennò si legge male»</i>.
     */
    @Test
    @DisplayName("una scheda alla volta, senza la fetta della prossima, e la foto più larga")
    void oneSlideAtATime() throws java.io.IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> slide = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "section.condition-card", "div.readiness", "div.condition-numbers", "div.tiles", "div.today-carousel",
                    "a.today-slide");
            assertThat(css.winner(slide, "flex", phone).value()).as("in %s", style).isEqualTo("0 0 100%");
            // In the new Bento (15/12) the photo is the whole pastille, under the gradient.
            assertThat(css.winner(slide, "width", phone, "::before").value()).as("la foto, in %s", style)
                    .isEqualTo(style.equals("galassia") ? "85%" : "100%");
        }
    }

    /** Luca, 07/12, cerchiando «OGGI» sulla pastiglia: <i>«Color dettaglio»</i>; era nel colore principale. */
    @Test
    @DisplayName("«Oggi» sulla pastiglia nel colore di dettaglio")
    void theKickerIsInTheDetailColour() throws java.io.IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> when = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "section.condition-card", "div.readiness", "div.condition-numbers", "div.tiles", "div.today-carousel",
                    "a.today-slide", "span.today-slide-when");
            assertThat(css.winner(when, "color", phone).value()).as("in %s", style).isEqualTo("var(--accent-2-text)");
        }
    }

    /**
     * Luca, 07/12: <i>«La pastiglia in programma oggi, falla con colore predominante dettaglio anziché accento (in pratica inverti
     * il gradiente)»</i>. Il principale a sinistra, sul fondo scuro, e il dettaglio a destra, sulla foto, dove il colore si vede.
     */
    @Test
    @DisplayName("la pastiglia è nel colore di dettaglio: il principale a sinistra, il dettaglio sulla foto")
    void theSlideIsInTheDetailColour() throws java.io.IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> slide = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "section.condition-card", "div.readiness", "div.condition-numbers", "div.tiles", "div.today-carousel",
                    "a.today-slide");
            assertThat(css.winner(slide, "background", phone, "::after").value()).as("in %s", style)
                    .startsWith("linear-gradient(115deg, var(--accent) 15%").endsWith("var(--accent-2) 100%)");
        }
    }

    /**
     * Luca, 17/12, on the Bento condition card: <i>«finché non è fatto il check-up appaia "check-up" e +1, +2 in base a quante
     * attività sono in programma quel giorno, una volta fatto il check-up rimane la scritta sotto "check-up fatto" e sopra torna
     * la prima attività programmata quel giorno»</i>.
     */
    @Test
    @DisplayName("in Bento «Oggi» è l'avviso «Check-up da fare» con «+N» finché non è fatto, poi torna la prima attività del giorno")
    void theCheckUpLeadsTheDayUntilDone() {
        PlannedSessionView gym = session(SportType.STRENGTH, TODAY, UUID.randomUUID(), PlannedStatus.PLANNED);
        PlannedSessionView run = session(SportType.RUNNING, TODAY, null, PlannedStatus.PLANNED);
        PlannedSessionView monday = session(SportType.RUNNING, TODAY.plusDays(1), null, PlannedStatus.PLANNED);
        List<DayPlan.Slide> slides = DayPlan.slides(List.of(new DayPlan(TODAY, List.of(gym, run)),
                new DayPlan(TODAY.plusDays(1), List.of(monday))), TODAY);
        assertThat(DayPlan.sessionsToday(slides, TODAY)).as("le due di oggi, non quella di domani").isEqualTo(2);

        Map<String, Object> model = model(slides);
        model.put("todaySessions", DayPlan.sessionsToday(slides, TODAY));
        String toDo = bentoToday(model);
        // Dal 20/12 un avviso, non la tessera con la foto (Luca: «rimane sopra "check-up da fare" e il resto che invita a
        // compilare check-up rendilo un po' più simile a un avviso»).
        assertThat(toDo).contains("<a class=\"checkup-alert\" href=\"/check-up?compila=true\" data-checkin-open>")
                .contains("<span class=\"checkup-alert-title\">Check-up da fare</span>")
                .containsPattern("checkup-alert-more\"[^>]*>\\+2<")
                .doesNotContain("data-photo=\"checkup\"")
                .as("finché non è fatto, il carosello non c'è").doesNotContain("today-carousel");

        List<DayPlan.Slide> rest = DayPlan.slides(List.of(new DayPlan(TODAY, List.of())), TODAY);
        Map<String, Object> restDay = model(rest);
        restDay.put("todaySessions", DayPlan.sessionsToday(rest, TODAY));
        assertThat(DayPlan.sessionsToday(rest, TODAY)).isZero();
        assertThat(bentoToday(restDay)).contains("checkup-alert").as("un giorno di riposo non ha il «+»")
                .doesNotContain("checkup-alert-more");

        model.put("dailyCheckIn", new app.myono.dto.DailyCheckInView(TODAY, 4, 2, 2, 2, 4, java.util.Set.of(), null,
                java.time.Instant.parse("2026-12-06T12:04:00Z")));
        String done = bentoToday(model);
        assertThat(done).doesNotContain("checkup-alert").contains("today-carousel");
        assertThat(done.indexOf("today-slide-name\">Palestra<")).as("in alto la prima attività di oggi").isPositive()
                .isLessThan(done.indexOf("today-slide-name\">Corsa<"));
    }

    /**
     * Luca, 18/12, with «Oggi · Riposo» on the morning of the Mezza Maratona di Roma: <i>«non deve dire oggi riposo se c'è una
     * gara fissata»</i>. The race of the day is the first card, and counts among today's activities.
     */
    @Test
    @DisplayName("una gara segnata oggi è la prima carta di «Oggi», al posto del riposo, e conta nel «+N»")
    void aRaceTodayIsNotRest() {
        app.myono.dto.AthleteEventView race = new app.myono.dto.AthleteEventView(UUID.randomUUID(), TODAY,
                app.myono.model.EventKind.RACE, "Mezza Maratona di Roma", null, SportType.RUNNING, 0, null, false);
        PlannedSessionView monday = session(SportType.RUNNING, TODAY.plusDays(1), null, PlannedStatus.PLANNED);
        List<DayPlan.Slide> slides = DayPlan.slides(List.of(new DayPlan(TODAY, List.of()),
                new DayPlan(TODAY.plusDays(1), List.of(monday))), TODAY, List.of(race));

        assertThat(slides).hasSize(2);
        assertThat(slides.get(0).isRest()).isFalse();
        assertThat(slides.get(0).race()).isEqualTo(race);
        assertThat(DayPlan.sessionsToday(slides, TODAY)).isEqualTo(1);

        String carousel = carousel(slides);
        assertThat(carousel).doesNotContain("Riposo")
                .containsPattern("<a class=\"today-slide is-race\" href=\"/planned#settimana\" data-photo=\"race")
                .contains("<span class=\"today-slide-name\">Gara corsa</span>");
    }

    /** Davide, 28/12, with the gym of 17:35 first in «Attività recenti» and nothing in the programme: «Perché dice oggi riposo?». */
    @Test
    @DisplayName("un allenamento fatto oggi senza niente in programma prende il posto del riposo, e apre quell'allenamento")
    void aWorkoutDoneIsNotRest() {
        app.myono.dto.ActivitySummary gym = workout("STRENGTH", UUID.randomUUID());
        app.myono.dto.ActivitySummary walk = workout("WALKING", null);
        DayPlan nothing = new DayPlan(TODAY, List.of(session(SportType.RUNNING, TODAY, null, PlannedStatus.SKIPPED)));
        List<DayPlan.Slide> slides = DayPlan.slides(List.of(nothing), TODAY, List.of(), List.of(gym, walk));

        assertThat(slides).extracting(DayPlan.Slide::workout).containsExactly(gym, walk);
        assertThat(slides).noneMatch(DayPlan.Slide::isRest);
        assertThat(DayPlan.sessionsToday(slides, TODAY)).as("già fatti: niente «+N» accanto al check-up").isZero();
        assertThat(carousel(slides)).doesNotContain("Riposo")
                .contains("<a class=\"today-slide is-done\" href=\"/sessions/" + gym.inAppSessionId() + "\" data-photo=\"gym\"")
                .contains("<a class=\"today-slide is-done\" href=\"/activities/" + walk.id() + "\" data-photo=\"walk\"")
                .contains("oggi · Fatta").contains("<span class=\"today-slide-name\">Palestra</span>");

        PlannedSessionView evening = session(SportType.RUNNING, TODAY, null, PlannedStatus.PLANNED);
        assertThat(DayPlan.slides(List.of(new DayPlan(TODAY, List.of(evening))), TODAY, List.of(), List.of(gym)))
                .as("con una seduta in programma la carta è lei").extracting(DayPlan.Slide::session).containsExactly(evening);
    }

    private static app.myono.dto.ActivitySummary workout(String sport, UUID doneHere) {
        return new app.myono.dto.ActivitySummary(UUID.randomUUID(), java.time.Instant.parse("2026-12-06T16:35:00Z"), sport, null,
                3300, null, null, null, null, null, null, null, null, doneHere == null ? "HEALTHKIT" : "IN_APP", doneHere, null,
                null, null);
    }

    private static String bentoToday(Map<String, Object> model) {
        return TemplatePages.element(TemplatePages.view("fragments/readiness-hero :: hero", model), "class=\"readiness-today");
    }

    private static String carousel(List<DayPlan.Slide> slides) {
        return TemplatePages.element(TemplatePages.view("fragments/readiness-hero :: hero", model(slides)), "today-carousel");
    }

    private static Map<String, Object> model(List<DayPlan.Slide> slides) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        model.put("summary", new app.myono.dto.DashboardSummary(0, 1.0, List.of(),
                List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)), List.of(),
                new app.myono.dto.DashboardSummary.PlannedWeek(List.of(new app.myono.dto.DashboardSummary.DisciplineProgress(
                        SportType.RUNNING, app.myono.dto.DashboardSummary.DisciplineProgress.Unit.SESSIONS, 2, 4))),
                app.myono.dto.ConditionToday.none()));
        model.put("todaySlides", slides);
        model.put("checkInForm", new app.myono.dto.DailyCheckInForm());
        model.put("energy", new app.myono.dto.DailyEnergy(0, false, 0));
        model.put("healthEnabled", false);
        return model;
    }
}
