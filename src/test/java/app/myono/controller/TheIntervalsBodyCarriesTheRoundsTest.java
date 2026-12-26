package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il corpo delle ripetute dal vivo porta i giri di un AMRAP (V273, 04/12, DA-FARE §40 lotto 4), un campo {@code g} in ogni
 * serie, e dal 26/12 il passo, come la corsa ({@code trailSeconds}, {@code trailMeters}): un allenamento a blocchi registrato
 * in Myono non aveva il grafico del passo. Il lettore è severo - un campo in più o in meno è un 400 -, quindi il corpo di una
 * pagina aperta prima del rilascio, senza il passo, si legge con il lettore di prima: le ripetute a metà durante il deploy si
 * salvano lo stesso. Quello di prima della V273, senza i giri, non si legge più dal 26/12 (OPERAZIONI.md diceva dal 06/12).
 */
class TheIntervalsBodyCarriesTheRoundsTest {

    private static final String BODY = """
            {"key":"%s","planId":"%s","planPrint":"0123456789abcdef","sport":"CROSSFIT","startedAt":1764800000000,
             "stoppedAt":1764801200000,"movingSeconds":1200,"distanceMeters":null,"sentAt":1764801210000,
             "owner":"abc","steps":[%s]%s}""";

    private static byte[] body(String steps, String trail) {
        return BODY.formatted(UUID.randomUUID(), UUID.randomUUID(), steps, trail).getBytes(StandardCharsets.UTF_8);
    }

    private static final String TRAIL = ",\"trailSeconds\":[0,5,10],\"trailMeters\":[0,16,33]";
    private static final String NO_TRAIL = ",\"trailSeconds\":null,\"trailMeters\":null";

    @Test
    @DisplayName("il corpo di adesso porta i giri e il passo, quello senza il passo si legge ancora, uno con un campo sconosciuto no")
    void theRoundsAndTheTrailTravel() {
        LiveWorkoutController.IntervalsBody now = LiveWorkoutController.parseIntervals(
                body("{\"t\":720,\"m\":null,\"r\":null,\"g\":7},{\"t\":null,\"m\":null,\"r\":null,\"g\":7}", TRAIL))
                .orElseThrow();
        assertThat(now.steps()).extracting(LiveWorkoutController.StepBody::g).containsExactly(7, 7);
        var run = LiveWorkoutController.intervalsOf(now).orElseThrow();
        assertThat(run.steps()).extracting(app.myono.service.LiveWorkoutService.StepMeasure::rounds).containsExactly(7, 7);
        assertThat(run.trail().seconds()).containsExactly(0, 5, 10);
        assertThat(run.trail().meters()).containsExactly(0, 16, 33);

        assertThat(LiveWorkoutController.intervalsOf(LiveWorkoutController.parseIntervals(
                body("{\"t\":720,\"m\":null,\"r\":null,\"g\":null}", NO_TRAIL)).orElseThrow()).orElseThrow().trail())
                .as("senza GPS il passo non c'è").isNull();

        LiveWorkoutController.IntervalsBody before = LiveWorkoutController.parseIntervals(
                body("{\"t\":720,\"m\":null,\"r\":null,\"g\":7}", "")).orElseThrow();
        assertThat(before.steps()).singleElement().satisfies(step -> assertThat(step.t()).isEqualTo(720));
        assertThat(LiveWorkoutController.intervalsOf(before).orElseThrow().trail())
                .as("una pagina di prima del 26/12 non manda il passo").isNull();

        assertThat(LiveWorkoutController.parseIntervals(body("{\"t\":720,\"m\":null,\"r\":null,\"g\":7,\"x\":1}", TRAIL)))
                .as("il lettore resta severo").isEmpty();
        assertThat(LiveWorkoutController.parseIntervals(body("{\"t\":720,\"m\":null,\"r\":null}", "")))
                .as("il corpo di prima della V273 non si legge più").isEmpty();
        assertThat(LiveWorkoutController.parseIntervals(body("{\"t\":720,\"m\":null,\"r\":null,\"g\":7}",
                ",\"trailSeconds\":[0,5.5],\"trailMeters\":[0,16]"))).as("un secondo non intero è un 400").isEmpty();
    }

    /** The largest body a page sends - two hundred sets and a whole trail - fits under the cap, and reads (26/12). */
    @Test
    @DisplayName("duecento serie e il passo intero stanno sotto il tetto del corpo")
    void theLargestBodyFits() {
        String steps = java.util.stream.IntStream.range(0, app.myono.dto.RunSteps.MOST_STEPS)
                .mapToObj(i -> "{\"t\":36000,\"m\":42195,\"r\":3600,\"g\":999}")
                .collect(java.util.stream.Collectors.joining(","));
        int points = app.myono.service.LiveWorkoutService.MOST_TRAIL_POINTS;
        String seconds = java.util.stream.IntStream.range(0, points).mapToObj(i -> String.valueOf(36000 - points + i))
                .collect(java.util.stream.Collectors.joining(","));
        String meters = java.util.stream.IntStream.range(0, points).mapToObj(i -> String.valueOf(42195 - points + i))
                .collect(java.util.stream.Collectors.joining(","));
        byte[] largest = body(steps, ",\"trailSeconds\":[" + seconds + "],\"trailMeters\":[" + meters + "]");
        assertThat(largest.length).isLessThan(LiveWorkoutController.MOST_INTERVALS_BYTES);
        assertThat(LiveWorkoutController.parseIntervals(largest)).isPresent();
    }
}
