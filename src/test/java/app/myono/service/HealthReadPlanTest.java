package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HealthReadPlanTest {
    @Test
    void daylightSavingDaysAreNotAssumedToHaveTwentyFourHours() {
        var plan = HealthReadPlan.windows(ZoneId.of("Europe/Rome"), Instant.parse("2026-03-30T12:00:00Z"));
        assertThat(plan).hasSize(7);
        var changed = plan.stream().filter(w -> w.date().toString().equals("2026-03-29")).findFirst().orElseThrow();
        assertThat(Duration.between(changed.start(), changed.end())).isEqualTo(Duration.ofHours(23));
        assertThat(plan.getLast().end()).isEqualTo(Instant.parse("2026-03-30T12:00:00Z"));
    }

    @Test
    void midnightDoesNotProduceAnEmptyQuery() {
        var plan = HealthReadPlan.windows(ZoneId.of("UTC"), Instant.parse("2026-09-15T00:00:00Z"));
        assertThat(plan).hasSize(6);
        assertThat(plan).allSatisfy(w -> assertThat(w.end()).isAfter(w.start()));
    }

    /**
     * Una notte non è un giorno solare, ed è tutto il motivo per cui queste finestre esistono.
     *
     * <p>Una dormita normale attraversa la mezzanotte: letta dentro al giorno solare si spezza in
     * due — tre ore ieri e quattro oggi, su ogni singola notte — e nessuna delle due righe è il
     * sonno di qualcuno. La finestra va dalle 18:00 della sera prima alle 12:00 del giorno, ed è
     * etichettata con il giorno del <i>risveglio</i>, che è come una dormita viene raccontata.
     *
     * <p>Sul fuso dell'atleta e non su quello del server, come tutto il resto qui dentro: a Roma
     * «le 18:00» sono due ore prima che in UTC d'estate, e una finestra costruita dove sta il
     * container comincerebbe a metà pomeriggio.
     */
    @Test
    @DisplayName("la notte va dalla sera prima al mattino dopo, e porta il nome del risveglio")
    void aNightBelongsToTheMorningThatEndsIt() {
        var rome = ZoneId.of("Europe/Rome");
        var plan = HealthReadPlan.sleepWindows(rome, Instant.parse("2026-09-21T10:00:00Z"));

        assertThat(plan).hasSize(7);
        var lastNight = plan.get(plan.size() - 1);
        assertThat(lastNight.date()).isEqualTo(java.time.LocalDate.of(2026, 9, 21));
        // 18:00 a Roma il 20 settembre sono le 16:00 UTC: il fuso e' quello dell'atleta.
        assertThat(lastNight.start()).isEqualTo(Instant.parse("2026-09-20T16:00:00Z"));
        assertThat(lastNight.end())
                .as("sono le 12:00 di Roma, ma adesso sono le 12:00 meno due: non si legge il futuro")
                .isEqualTo(Instant.parse("2026-09-21T10:00:00Z"));

        var before = plan.get(plan.size() - 2);
        assertThat(before.date()).isEqualTo(java.time.LocalDate.of(2026, 9, 20));
        assertThat(Duration.between(before.start(), before.end()))
                .as("diciotto ore, che stanno sotto il tetto di ventisei del lettore nativo")
                .isEqualTo(Duration.ofHours(18));
        assertThat(plan).allSatisfy(w -> assertThat(w.end()).isAfter(w.start()));
        assertThat(plan.stream().map(w -> w.date()).distinct()).hasSize(7);
    }

    @Test
    void workoutReadIsBoundedToThirtyDays() {
        Instant now = Instant.parse("2026-09-15T12:00:00Z");
        var window = HealthReadPlan.workoutWindow(now);
        assertThat(window.end()).isEqualTo(now);
        assertThat(Duration.between(window.start(), window.end())).isEqualTo(Duration.ofDays(30));
    }
}
