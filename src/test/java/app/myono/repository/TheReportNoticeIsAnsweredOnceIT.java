package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * V238 e le due query della carta «Novità» dei referti (20/11): si vede finché l'atleta non ha risposto e non ha dato il
 * consenso; una risposta la chiude per sempre, e la prima risposta resta (una seconda non cambia l'istante).
 */
@SpringBootTest
@RequiresDocker
class TheReportNoticeIsAnsweredOnceIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MedicalReportRepository reports;

    @Test
    @DisplayName("si vede a chi non ha risposto; la risposta la chiude, e il consenso la chiude anche senza risposta")
    void shownUntilAnswered() {
        UUID answering = ItUsers.insert(jdbc, "novita-referti-risponde");
        UUID consenting = ItUsers.insert(jdbc, "novita-referti-consenso");

        assertThat(reports.noticeDue(answering)).isTrue();
        Instant first = Instant.parse("2026-11-20T09:00:00Z");
        reports.answerNotice(answering, first);
        reports.answerNotice(answering, first.plusSeconds(3600));
        assertThat(reports.noticeDue(answering)).isFalse();
        assertThat(jdbc.queryForObject("SELECT report_notice_at FROM users WHERE id = ?", java.sql.Timestamp.class, answering)
                .toInstant()).as("la prima risposta resta").isEqualTo(first);

        assertThat(reports.noticeDue(consenting)).isTrue();
        reports.grantConsent(consenting, first);
        assertThat(reports.noticeDue(consenting)).isFalse();
    }
}
