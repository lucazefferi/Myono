package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La tabella dei lap dice quello che dice quella di Garmin, con gli stessi numeri.
 *
 * <p>I lap della schermata mandata da Luca il 25/09: sei chilometri e un pezzetto, 5:17.7 al primo,
 * passo totale 4:49.
 */
class TheLapTableReadsLikeGarminTest {

    private static final ActivityLaps RUN = new ActivityLaps(List.of(
            new ActivityLap(1, 317.7, 1000.0), new ActivityLap(2, 309.8, 1000.0),
            new ActivityLap(3, 266.8, 1000.0), new ActivityLap(4, 273.2, 1000.0),
            new ActivityLap(5, 279.4, 1000.0), new ActivityLap(6, 290.1, 1000.0),
            new ActivityLap(7, 1.5, 7.5)));

    @Test
    @DisplayName("ogni riga: tempo coi decimi, chilometri a due cifre, passo al secondo")
    void aRow() {
        ActivityLap first = RUN.laps().get(0);
        assertThat(RUN.time(first)).isEqualTo("5:17.7");
        assertThat(RUN.km(first, Locale.ITALIAN)).isEqualTo("1,00");
        assertThat(RUN.pace(first)).isEqualTo("5:18");
        assertThat(RUN.pace(RUN.laps().get(2))).isEqualTo("4:27");
    }

    @Test
    @DisplayName("il totale: la somma dei tempi e delle distanze, e il passo del totale")
    void theTotal() {
        assertThat(RUN.totalTime()).isEqualTo("28:58.5");
        assertThat(RUN.totalKm(Locale.ITALIAN)).isEqualTo("6,01");
        assertThat(RUN.totalPace()).isEqualTo("4:49");
    }

    @Test
    @DisplayName("una fonte esterna dà i secondi interi: niente decimi; oltre l'ora le ore")
    void wholeSecondsAndHours() {
        ActivityLaps whole = new ActivityLaps(List.of(new ActivityLap(1, 317, 1000.0),
                new ActivityLap(2, 3725, 12000.0)));
        assertThat(whole.time(whole.laps().get(0))).isEqualTo("5:17");
        assertThat(whole.time(whole.laps().get(1))).isEqualTo("1:02:05");
    }

    @Test
    @DisplayName("si tengono i lap con un tempo, rinumerati, al più cinquecento")
    void whatIsKept() {
        List<ActivityLap> raw = new ArrayList<>();
        raw.add(new ActivityLap(1, 0, 10.0));
        raw.add(new ActivityLap(2, 300, -5.0));
        raw.add(null);
        raw.add(new ActivityLap(4, 290, 1000.0));
        List<ActivityLap> kept = ActivityLap.keep(raw);

        assertThat(kept).containsExactly(new ActivityLap(1, 300, null), new ActivityLap(2, 290, 1000.0));

        List<ActivityLap> many = new ArrayList<>();
        for (int i = 1; i <= 600; i++) {
            many.add(new ActivityLap(i, 60, 200.0));
        }
        assertThat(ActivityLap.keep(many)).hasSize(ActivityLap.MOST_LAPS);
    }
}
