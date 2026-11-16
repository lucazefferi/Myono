package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.CountedStatements;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteNow;
import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.PainReportRepository;

/**
 * Il giro di «com'è adesso?» su PostgreSQL vero, contato istruzione per istruzione (16/11, la revisione: chiedeva
 * {@code coach_nudges} una volta per ogni dolore e infortunio dovuto). Due atleti con tutto già chiesto - il caso di ogni
 * giro dopo il primo della finestra -, uno con un dolore e un infortunio e uno con sei e sei: lo stesso numero.
 *
 * <p>Non è nella prova della Home: la sua prima apertura fa 132 istruzioni, contro il tetto di 64 fissato sulla seconda,
 * perché riempie le cache e fa il giro dei messaggi intero, e una soglia lì sarebbe un secondo tetto da tenere. Qui si
 * conta solo il giro di questa carta.
 */
@SpringBootTest
@Import(CountedStatements.class)
@RequiresDocker
class ThePainCheckRoundCountsItsQueriesIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CoachNudges nudges;
    @Autowired private CoachNudgeRepository claims;
    @Autowired private PainReportRepository pains;
    @Autowired private HistoryAndRecordsService history;
    @Autowired private ChatService chat;

    @Test
    @DisplayName("il giro con tutto già chiesto costa le stesse istruzioni con uno o sei dolori e infortuni")
    void noQueryPerRow() {
        AthleteNow now = new AthleteNow(ROME, java.time.LocalDate.now(ROME), LocalTime.of(9, 0));
        int one = statementsOfTheRound(athleteWith(1), now);
        int six = statementsOfTheRound(athleteWith(6), now);

        System.out.println("PAIN_CHECK round statements: one=" + one + " six=" + six);
        assertThat(six).as("nessuna query per riga").isEqualTo(one);
    }

    private UUID athleteWith(int howMany) {
        UUID athlete = ItUsers.insert(jdbc, "com-e-adesso-" + howMany);
        jdbc.update("UPDATE users SET time_zone = 'Europe/Rome' WHERE id = ?", athlete);
        List<BodyArea> areas = List.of(BodyArea.HAMSTRINGS, BodyArea.KNEE, BodyArea.CALF, BodyArea.QUADS, BodyArea.HIP,
                BodyArea.SHOULDER);
        for (int i = 0; i < howMany; i++) {
            jdbc.update("""
                    INSERT INTO pain_reports (id, user_id, area, side, intensity, started_on, rated_at)
                    VALUES (gen_random_uuid(), ?, ?, 'LEFT', 4, current_date - 6, now() - interval '3 days')
                    """, athlete, areas.get(i).name());
            String name = "Infortunio " + i;
            jdbc.update("""
                    INSERT INTO athlete_injuries (id, user_id, name, started_on, check_read_of)
                    VALUES (gen_random_uuid(), ?, ?, current_date - 8, ?)
                    """, athlete, name, AthleteInjury.fingerprintOf(name, null));
        }
        return athlete;
    }

    /** Tutto quello che è dovuto, già chiesto; la conversazione c'è già. Poi il giro, contato. */
    private int statementsOfTheRound(UUID athlete, AthleteNow now) {
        List<CoachNudges.PainCheckDue> due = CoachNudges.painChecksDue(pains.openFor(athlete),
                history.openInjuries(athlete), now.today(), now.zone());
        assertThat(due).isNotEmpty();
        due.forEach(one -> claims.claim(athlete, CoachNudges.Kind.PAIN_CHECK.name(), one.subject()));
        chat.conversationOf(athlete, null);

        CountedStatements.startOnThisThread();
        assertThat(nudges.askHowItIsNow(athlete, now)).isZero();
        return CountedStatements.STATEMENTS.getAndSet(0);
    }
}
