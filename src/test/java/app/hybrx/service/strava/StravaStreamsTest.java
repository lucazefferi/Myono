package app.hybrx.service.strava;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;

import app.hybrx.dto.ParsedSample;

/**
 * I flussi di Strava diventano le letture di un allenamento, come quelle di un {@code .FIT}.
 *
 * <p>Chiesto il 25/09: <i>«se strava manda dati telemetrici prendili assolutamente»</i>, e <i>«quanti
 * più dati possibili»</i>. Strava li dà con una chiamata per attività, una lista per grandezza, tutte
 * lunghe uguali e allineate sul tempo in secondi dall'inizio.
 */
class StravaStreamsTest {

    private static final Instant START = Instant.parse("2026-09-25T09:35:00Z");

    private static JsonNode json(String text) throws Exception {
        return JsonMapper.builder().build().readTree(text);
    }

    @Test
    @DisplayName("ogni secondo diventa una lettura: battito, velocita' e passo, potenza, cadenza, quota, distanza")
    void everySecondBecomesAReading() throws Exception {
        List<ParsedSample> samples = StravaStreams.toSamples(START, json("""
                {"time":{"data":[0,1,2]},
                 "distance":{"data":[0.0,3.4,6.9]},
                 "altitude":{"data":[120.2,120.4,120.9]},
                 "velocity_smooth":{"data":[0.0,3.4,3.5]},
                 "heartrate":{"data":[141,143,146]},
                 "cadence":{"data":[86,88,89]},
                 "watts":{"data":[240,255,262]}}
                """));

        assertThat(samples).hasSize(3);
        ParsedSample second = samples.get(1);
        assertThat(second.time()).isEqualTo(START.plusSeconds(1));
        assertThat(second.heartRate()).isEqualTo(143);
        assertThat(second.speedMs()).isEqualTo(3.4f);
        assertThat(second.paceSecKm()).isCloseTo(1000f / 3.4f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(second.powerWatts()).isEqualTo(255);
        assertThat(second.cadence()).isEqualTo(88);
        assertThat(second.altitudeM()).isEqualTo(120.4f);
        assertThat(second.distanceM()).isEqualTo(3.4f);
        assertThat(samples.get(0).paceSecKm()).as("fermo, non un passo infinito").isNull();
    }

    @Test
    @DisplayName("una grandezza che Strava non ha resta vuota, e un flusso piu' corto non sposta gli altri")
    void aMissingStreamIsEmpty() throws Exception {
        List<ParsedSample> samples = StravaStreams.toSamples(START, json("""
                {"time":{"data":[0,5,10]},
                 "heartrate":{"data":[120,125]}}
                """));

        assertThat(samples).extracting(ParsedSample::heartRate).containsExactly(120, 125, null);
        assertThat(samples).extracting(ParsedSample::powerWatts).containsOnlyNulls();
        assertThat(samples).extracting(ParsedSample::time)
                .containsExactly(START, START.plusSeconds(5), START.plusSeconds(10));
    }

    @Test
    @DisplayName("senza il tempo non c'e' niente da mettere su un grafico")
    void withoutTimeThereIsNothing() throws Exception {
        assertThat(StravaStreams.toSamples(START, json("{\"heartrate\":{\"data\":[120]}}"))).isEmpty();
        assertThat(StravaStreams.toSamples(START, json("[]"))).isEmpty();
    }

    @Test
    @DisplayName("si chiede tutto quello che dice com'e' andato l'allenamento, e non la posizione")
    void theKeysAskForTheWorkoutNotThePlace() {
        assertThat(StravaStreams.KEYS.split(","))
                .contains("time", "distance", "altitude", "velocity_smooth", "heartrate", "cadence", "watts")
                .doesNotContain("latlng");
    }
}
