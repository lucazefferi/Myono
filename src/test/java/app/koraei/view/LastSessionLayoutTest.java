package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Two rules about the last-session card that live in the template and the stylesheet.
 *
 * <p>The first is the order of the four tiles. The athlete asked for a specific grid when a gym
 * schedule is completed — sets and duration on the top row, zone and quality on the bottom — and in a
 * CSS grid the order on screen <em>is</em> the order in the markup. Nothing else enforces it: moving a
 * tile up while editing something else renders perfectly and silently answers a different question.
 *
 * <p>The second is that the recent-workouts fold has to look like a fold. It was an uppercase line in
 * muted type with no marker, and the athlete read it as a heading — fair, since nothing about it said
 * there was anything behind it.
 */
class LastSessionLayoutTest {

    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/last-session.html");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the tiles are in the athlete's order: sets, duration, zone, then quality")
    void theGridIsInTheOrderTheAthleteAskedFor() throws IOException {
        String card = read(CARD);

        int sets = card.indexOf("#{lastSession.sets}");
        int distance = card.indexOf("#{lastSession.distance}");
        int duration = card.indexOf("#{lastSession.duration}");
        int pace = card.indexOf("#{lastSession.pace}");
        int zone = card.indexOf("#{lastSession.hrZone}");
        int quality = card.indexOf("fragments/effectiveness :: tile");

        assertThat(sets).isGreaterThan(0);
        assertThat(sets)
                .as("a gym workout is asked about in sets before anything else")
                .isLessThan(duration);
        assertThat(duration).isLessThan(zone);
        assertThat(zone)
                .as("the grade is the last tile, bottom right, whatever the sport")
                .isLessThan(quality);
        // A run's two figures sit in the same first two places, so the same markup gives distance and
        // pace to a run and sets and duration to a gym session without a branch per sport.
        assertThat(distance).isLessThan(zone);
        assertThat(pace).isLessThan(zone);
    }

    @Test
    @DisplayName("duration and distance are alternatives, so the grid stays at four tiles")
    void theGridNeverGrowsToFive() throws IOException {
        // showsDuration() is false whenever there is a distance. Asserting the template asks that
        // question rather than printing the duration unconditionally is what keeps a run at four
        // tiles - five would push the grade onto a third row.
        assertThat(read(CARD)).contains("th:if=\"${block.showsDuration()}\"");
    }

    @Test
    @DisplayName("one block per discipline, each with its own sport, date and figures")
    void everyDisciplineGetsItsOwnBlock() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("th:each=\"block, pos : ${lastSessions}\"");
        assertThat(card)
                .as("the newest workout of all was half an answer for somebody who lifts and runs")
                .doesNotContain("${lastSession.")
                .doesNotContain("${lastSessionZone}");
        // The grade travels per block, so two blocks cannot end up showing the same one.
        assertThat(card).contains("rating=${block.rating()}, ratingActivityId=${block.activity().id()}");
    }

    @Test
    @DisplayName("the recent-workouts fold looks like something that opens")
    void theFoldAdvertisesItself() throws IOException {
        String card = read(CARD);
        String css = read(STYLESHEET);

        // A label that counts what it hides cannot be read as a title.
        assertThat(card).contains("#{lastSession.more(${#lists.size(recentActivities)})}");
        // The chevron every other disclosure here uses, and the accent that means "you can press
        // this" in this interface.
        assertThat(css).contains(".last-session-more > summary::before");
        assertThat(css).contains(".last-session-more[open] > summary::before");
        assertThat(css)
                .as("styled in one place: two rules setting the same row is how a control ends up "
                        + "half-restyled")
                .doesNotContain(".last-session-more > summary,\n.session-bars > summary");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
