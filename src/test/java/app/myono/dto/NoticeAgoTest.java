package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** How long ago a notice happened, against the athlete's own moment and zone (14/12). */
class NoticeAgoTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final AthleteNow NOW = AthleteNow.at(ROME, Instant.parse("2026-12-14T00:30:00Z"));

    private static Notice.Ago at(String instant) {
        return new Notice(Notice.Kind.FOLLOW, null, null, null, Instant.parse(instant), false).ago(NOW);
    }

    @Test
    @DisplayName("minuti sotto l'ora, ore sotto il giorno, poi «ieri» nel fuso dell'atleta, poi la data")
    void theWords() {
        assertThat(at("2026-12-14T00:28:00Z")).isEqualTo(new Notice.Ago("notices.minutes", 2, null));
        assertThat(at("2026-12-13T21:30:00Z")).isEqualTo(new Notice.Ago("notices.hours", 3, null));
        assertThat(at("2026-12-12T20:00:00Z")).as("il 12 alle 21 di Roma: l'altro ieri, con la data")
                .isEqualTo(new Notice.Ago(null, 0, LocalDate.parse("2026-12-12")));
        assertThat(at("2026-12-12T23:30:00Z")).as("il 13 alle 00:30 di Roma, più di un giorno fa").isEqualTo(
                new Notice.Ago("notices.yesterday", 0, null));
        assertThat(at("2026-12-14T01:00:00Z")).as("un orologio avanti non dà minuti negativi")
                .isEqualTo(new Notice.Ago("notices.minutes", 0, null));
    }
}
