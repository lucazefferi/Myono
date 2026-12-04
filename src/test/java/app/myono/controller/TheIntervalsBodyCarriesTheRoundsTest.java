package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il corpo delle ripetute dal vivo porta i giri di un AMRAP (V273, 04/12, DA-FARE §40 lotto 4): un campo in più, {@code g}, in
 * ogni serie. Il lettore è severo - un campo in più o in meno è un 400 -, quindi il corpo di una pagina aperta prima del
 * rilascio, senza {@code g}, si legge con il lettore di prima: una corsa a metà durante il deploy si salva lo stesso.
 */
class TheIntervalsBodyCarriesTheRoundsTest {

    private static final String BODY = """
            {"key":"%s","planId":"%s","planPrint":"0123456789abcdef","sport":"CROSSFIT","startedAt":1764800000000,
             "stoppedAt":1764801200000,"movingSeconds":1200,"distanceMeters":null,"sentAt":1764801210000,
             "owner":"abc","steps":[%s]}""";

    private static byte[] body(String steps) {
        return BODY.formatted(UUID.randomUUID(), UUID.randomUUID(), steps).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il corpo di adesso porta i giri, quello di prima si legge ancora, uno con un campo sconosciuto no")
    void theRoundsTravel() {
        LiveWorkoutController.IntervalsBody now = LiveWorkoutController.parseIntervals(
                body("{\"t\":720,\"m\":null,\"r\":null,\"g\":7},{\"t\":null,\"m\":null,\"r\":null,\"g\":7}")).orElseThrow();
        assertThat(now.steps()).extracting(LiveWorkoutController.StepBody::g).containsExactly(7, 7);
        assertThat(LiveWorkoutController.intervalsOf(now).orElseThrow().steps())
                .extracting(app.myono.service.LiveWorkoutService.StepMeasure::rounds).containsExactly(7, 7);

        LiveWorkoutController.IntervalsBody before = LiveWorkoutController.parseIntervals(
                body("{\"t\":720,\"m\":null,\"r\":null}")).orElseThrow();
        assertThat(before.steps()).singleElement().satisfies(step -> {
            assertThat(step.t()).isEqualTo(720);
            assertThat(step.g()).as("una pagina di prima non conta giri").isNull();
        });

        assertThat(LiveWorkoutController.parseIntervals(body("{\"t\":720,\"m\":null,\"r\":null,\"g\":7,\"x\":1}")))
                .as("il lettore resta severo").isEmpty();
    }
}
