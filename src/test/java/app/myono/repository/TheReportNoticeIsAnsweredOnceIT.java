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

    @Test
    @DisplayName("un referto si collega a un infortunio dell'atleta; di un altro atleta il collegamento non si scrive")
    void aReportNamesItsInjury() {
        UUID athlete = ItUsers.insert(jdbc, "referto-infortunio");
        UUID other = ItUsers.insert(jdbc, "referto-infortunio-altro");
        UUID mine = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Menisco destro', current_date)", mine, athlete);
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Altro', current_date)", theirs, other);
        reports.grantConsent(athlete, Instant.parse("2026-11-20T09:00:00Z"));

        UUID id = UUID.randomUUID();
        UUID stolen = UUID.randomUUID();
        var at = app.myono.dto.MedicalReport.Kind.MRI;
        assertThat(reports.saveUnderConsent(athlete, new app.myono.dto.MedicalReport(id, "RM", at, null,
                app.myono.model.BodyArea.Side.NONE, java.time.LocalDate.of(2026, 11, 16), null, null, "testo", null, null, null,
                mine, null))).isTrue();
        assertThat(reports.saveUnderConsent(athlete, new app.myono.dto.MedicalReport(stolen, "RM2", at, null,
                app.myono.model.BodyArea.Side.NONE, java.time.LocalDate.of(2026, 11, 16), null, null, "testo", null, null, null,
                theirs, null))).isTrue();

        assertThat(reports.ofReport(athlete, id).orElseThrow().injuryName()).isEqualTo("Menisco destro");
        assertThat(reports.ofReport(athlete, stolen).orElseThrow().injuryId()).as("l'infortunio di un altro non si lega").isNull();
        assertThat(reports.injuryChoices(athlete, 20)).extracting(MedicalReportRepository.InjuryChoice::name)
                .containsExactly("Menisco destro");

        jdbc.update("DELETE FROM athlete_injuries WHERE id = ?", mine);
        assertThat(reports.ofReport(athlete, id).orElseThrow().injuryId()).as("il referto resta, senza collegamento").isNull();
    }

    /** The injury opened from a report on save (13/12) is linked to it; another athlete's injury is never linked. */
    @Test
    @DisplayName("il referto salvato si collega all'infortunio appena aperto; a quello di un altro atleta no")
    void aSavedReportIsLinkedToItsNewInjury() {
        UUID athlete = ItUsers.insert(jdbc, "referto-nuovo-infortunio");
        UUID other = ItUsers.insert(jdbc, "referto-nuovo-infortunio-altro");
        UUID mine = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Sospetta infrazione C6', current_date)", mine, athlete);
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Altro', current_date)", theirs, other);
        reports.grantConsent(athlete, Instant.parse("2026-12-10T09:00:00Z"));
        UUID id = UUID.randomUUID();
        assertThat(reports.saveUnderConsent(athlete, new app.myono.dto.MedicalReport(id, "Visita cervicale",
                app.myono.dto.MedicalReport.Kind.VISIT, app.myono.model.BodyArea.NECK, app.myono.model.BodyArea.Side.NONE,
                java.time.LocalDate.of(2026, 12, 10), null, null, "testo", null, null, null, null, null))).isTrue();

        assertThat(reports.linkInjury(athlete, id, theirs)).isTrue();
        assertThat(reports.ofReport(athlete, id).orElseThrow().injuryId()).as("l'infortunio di un altro non si lega").isNull();
        assertThat(reports.linkInjury(other, id, theirs)).as("il referto di un altro").isFalse();

        assertThat(reports.linkInjury(athlete, id, mine)).isTrue();
        assertThat(reports.ofReport(athlete, id).orElseThrow().injuryName()).isEqualTo("Sospetta infrazione C6");
    }

    @Autowired
    private UserActivitySummaryRepository activity;

    @Test
    @DisplayName("i referti collegati a un infortunio si leggono in una query, e chi si è mosso da poco è attivo")
    void linkedReportsAndTheEngagedOne() {
        UUID athlete = ItUsers.insert(jdbc, "referto-elenco");
        UUID injury = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Menisco', current_date)", injury, athlete);
        reports.grantConsent(athlete, Instant.parse("2026-11-20T09:00:00Z"));
        var at = app.myono.dto.MedicalReport.Kind.MRI;
        for (String name : new String[] {"RM uno", "RM due"}) {
            reports.saveUnderConsent(athlete, new app.myono.dto.MedicalReport(UUID.randomUUID(), name, at, null,
                    app.myono.model.BodyArea.Side.NONE, java.time.LocalDate.of(2026, 11, "RM uno".equals(name) ? 10 : 16), null, null,
                    "testo", null, null, null, injury, null));
        }

        assertThat(reports.linkedTo(athlete, java.util.List.of(injury))).extracting(app.myono.dto.MedicalReport::name)
                .containsExactly("RM due", "RM uno");
        assertThat(reports.linkedTo(athlete, java.util.List.of())).isEmpty();
        assertThat(reports.linkedTo(UUID.randomUUID(), java.util.List.of(injury))).as("di un altro atleta, niente").isEmpty();

        assertThat(activity.isEngagedSince(athlete, Instant.now().minusSeconds(7 * 86400L), java.time.LocalDate.now().minusDays(8)))
                .as("senza niente fatto, non attivo").isFalse();
        jdbc.update("INSERT INTO weight_entries (user_id, weighed_on, weight_kg) VALUES (?, current_date, 70)", athlete);
        assertThat(activity.isEngagedSince(athlete, Instant.now().minusSeconds(7 * 86400L), java.time.LocalDate.now().minusDays(8)))
                .as("una pesata di oggi").isTrue();
    }

    @Test
    @DisplayName("il consenso spento: i referti restano, il coach non ne vede nessuno e non se ne salvano di nuovi; riacceso, tornano")
    void theCoachSwitch() {
        UUID athlete = ItUsers.insert(jdbc, "referti-al-coach");
        Instant given = Instant.parse("2026-11-20T09:00:00Z");
        reports.grantConsent(athlete, given);
        reports.saveUnderConsent(athlete, new app.myono.dto.MedicalReport(UUID.randomUUID(), "RM", app.myono.dto.MedicalReport.Kind.MRI,
                null, app.myono.model.BodyArea.Side.NONE, java.time.LocalDate.of(2026, 11, 16), null, null, "testo", null, null, null,
                null, null));
        assertThat(reports.consent(athlete).orElseThrow().on()).as("acceso di partenza, com'era").isTrue();
        assertThat(reports.latestForTheCoach(athlete, 8)).hasSize(1);

        Instant off = Instant.parse("2026-11-29T10:00:00Z");
        reports.coach(athlete, false, off);
        assertThat(reports.consent(athlete).orElseThrow().coachOffAt()).isEqualTo(off);
        assertThat(reports.consent(athlete).orElseThrow().grantedAt()).as("il consenso resta quello").isEqualTo(given);
        assertThat(reports.latestForTheCoach(athlete, 8)).as("spento, al coach niente").isEmpty();
        assertThat(reports.saveUnderConsent(athlete, new app.myono.dto.MedicalReport(UUID.randomUUID(), "RM2",
                app.myono.dto.MedicalReport.Kind.MRI, null, app.myono.model.BodyArea.Side.NONE, java.time.LocalDate.of(2026, 11, 17),
                null, null, "testo", null, null, null, null, null))).as("spento non se ne salvano di nuovi").isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM medical_reports WHERE user_id = ?", Integer.class, athlete))
                .as("quelli salvati restano").isEqualTo(1);

        reports.coach(athlete, true, off.plusSeconds(60));
        assertThat(reports.consent(athlete).orElseThrow().on()).isTrue();
        assertThat(reports.latestForTheCoach(athlete, 8)).hasSize(1);

        UUID stranger = ItUsers.insert(jdbc, "referti-al-coach-senza");
        reports.coach(stranger, true, off);
        assertThat(reports.consent(stranger)).as("senza consenso l'interruttore non ne scrive uno").isEmpty();
    }
}
