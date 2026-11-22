package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.AiCallMoment;

/**
 * Il secchio di una corsia (04/11, Luca: «Applica secchio a tutto»): tre ottavi del numero al giorno di fila, poi uno ogni
 * giorno diviso il numero. Le domande, 25 al giorno, sono 10 di fila e una ogni 58 minuti: chi le finisce al mattino non
 * aspetta l'indomani.
 */
class AllowanceBucketTest {

    private final Instant now = Instant.parse("2026-11-04T09:00:00Z");
    private final AllowanceBucket questions = AllowanceBucket.daily(25);

    private List<AiCallMoment> calls(int times, Instant at) {
        List<AiCallMoment> made = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            made.add(new AiCallMoment(at, "chat", 0L, null, null, null));
        }
        return made;
    }

    private double level(List<AiCallMoment> made, Instant at) {
        return questions.level(made, one -> 1, at);
    }

    @Test
    @DisplayName("venticinque al giorno: dieci di fila, poi una ogni 58 minuti")
    void theNumbersOfTheQuestions() {
        assertThat(questions.capacity()).isEqualTo(10);
        assertThat(questions.perUnit()).isEqualTo(Duration.ofMillis(3_456_000));
        assertThat(AllowanceBucket.daily(16).perUnit()).isEqualTo(Duration.ofMinutes(90));
        assertThat(AllowanceBucket.daily(16).capacity()).isEqualTo(6);
        assertThat(AllowanceBucket.daily(10).capacity()).isEqualTo(4);
    }

    @Test
    @DisplayName("dieci domande nello stesso istante vuotano il secchio, e la prossima torna dopo 58 minuti")
    void emptiedItRefills() {
        List<AiCallMoment> made = calls(10, now);
        assertThat(questions.left(level(made, now))).isZero();
        assertThat(questions.untilOne(level(made, now))).isEqualTo(questions.perUnit());

        assertThat(questions.left(level(made, now.plus(Duration.ofMinutes(58))))).isEqualTo(1);
        assertThat(questions.left(level(made, now.plus(Duration.ofHours(3))))).isEqualTo(3);
    }

    @Test
    @DisplayName("mai oltre la capacità, e un giorno dopo è di nuovo pieno")
    void neverAboveTheCapacity() {
        assertThat(level(List.of(), now)).isEqualTo(10);
        List<AiCallMoment> yesterday = calls(25, now.minus(Duration.ofHours(30)));
        assertThat(level(yesterday, now)).as("più vecchie del giorno guardato: non contano").isEqualTo(10);
        List<AiCallMoment> lastNight = calls(3, now.minus(Duration.ofHours(10)));
        assertThat(level(lastNight, now)).as("tre di dieci ore fa: già rientrate").isEqualTo(10);
    }

    @Test
    @DisplayName("il ritmo vale anche usandolo: una ogni ora tutto il giorno non lo vuota")
    void anHourlyUseNeverEmptiesIt() {
        List<AiCallMoment> made = new ArrayList<>();
        for (int hour = 16; hour >= 1; hour--) {
            made.add(new AiCallMoment(now.minus(Duration.ofHours(hour)), "chat", 0L, null, null, null));
        }
        assertThat(questions.left(level(made, now))).isGreaterThanOrEqualTo(9);
    }
}
