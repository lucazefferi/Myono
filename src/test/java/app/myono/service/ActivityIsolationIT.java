package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.model.Accent;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ActivityFilter;
import app.myono.dto.ImportJobView;
import app.myono.dto.UploadedFile;
import app.myono.exception.NotFoundException;
import app.myono.model.TelemetryMetric;

/**
 * The multi-tenant isolation tests for the reading screens (spec §13.4).
 *
 * <p>Two athletes, one workout each. Every read path is then asked for the other athlete's data,
 * and must refuse. This is the class that would catch the single forgotten {@code WHERE user_id}
 * that turns a training app into a medical-data leak — which is why it exercises the real database
 * rather than mocks.
 */
@SpringBootTest
@RequiresDocker
class ActivityIsolationIT extends DatabaseIntegrationTestBase {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    @Autowired private UploadService uploadService;
    @Autowired private ImportJobPoller poller;
    @Autowired private ImportJobService importJobs;
    @Autowired private ActivityQueryService activityQueries;
    @Autowired private TelemetryQueryService telemetry;
    @Autowired private DashboardService dashboard;
    @Autowired private ActivityService activities;
    @Autowired private UserService users;
    @Autowired private ChatHistoryService chatHistory;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private UUID alice;
    private UUID bob;
    private UUID aliceActivity;

    @BeforeEach
    void setUp() throws IOException {
        jdbc.update("DELETE FROM users");
        alice = createAthlete("alice");
        bob = createAthlete("bob");

        uploadService.queue(alice, List.of(new UploadedFile(
                "running.fit", Files.readAllBytes(FIXTURES.resolve("running.fit")))));
        runPipeline(alice);

        aliceActivity = activityQueries.newest(alice, ActivityFilter.none()).get(0).id();

        // Preconditions, not ceremony. Every test below asks "does this refuse Bob?", and all of
        // them would pass for the wrong reason - or fail for one that has nothing to do with
        // isolation - if the two athletes turned out to be one, or if the workout under test were
        // not Alice's. Asserting it here means a failure lower down is about the guard being tested.
        assertThat(bob).as("two distinct athletes").isNotEqualTo(alice);
        assertThat(activityQueries.detail(aliceActivity, alice)).as("the workout is Alice's").isNotNull();
    }

    @Test
    @DisplayName("an athlete's list contains only their own activities")
    void listIsScopedToTheOwner() {
        assertThat(activityQueries.newest(alice, ActivityFilter.none())).hasSize(1);
        assertThat(activityQueries.newest(bob, ActivityFilter.none())).isEmpty();
    }

    @Test
    @DisplayName("asking for someone else's activity looks the same as asking for a missing one")
    void detailRefusesOtherAthletes() {
        // Identical failure for "does not exist" and "not yours", so the response cannot be used
        // to discover which activity ids are real (spec §7.6).
        assertThatThrownBy(() -> activityQueries.detail(aliceActivity, bob))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> activityQueries.detail(UUID.randomUUID(), bob))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("telemetry cannot be read across athletes")
    void telemetryRefusesOtherAthletes() {
        assertThat(telemetry.series(aliceActivity, alice, TelemetryMetric.HEART_RATE).values()).isNotEmpty();

        // The description goes in the call rather than in a chained .as(): assertThatThrownBy runs
        // the callable and fails on the spot when nothing is raised, so a description chained
        // afterwards is never reached - which is exactly what happened the first time this was
        // instrumented, and why the run that finally explained it printed no names.
        assertThatThrownBy(() -> telemetry.series(aliceActivity, bob, TelemetryMetric.HEART_RATE),
                "bob=%s must not read alice=%s activity=%s", bob, alice, aliceActivity)
                .isInstanceOf(NotFoundException.class);

        // And again, because the first call above put Alice's series in the cache. That is the whole
        // bug this test was reporting: a cache hit does not run the method, so the ownership check
        // on its first line never executed and Bob was served Alice's chart from memory.
        assertThatThrownBy(() -> telemetry.series(aliceActivity, bob, TelemetryMetric.HEART_RATE),
                "not even on a second attempt, with the series already cached")
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("an athlete cannot delete another's activity")
    void deleteRefusesOtherAthletes() {
        assertThatThrownBy(() -> activities.delete(aliceActivity, bob))
                .isInstanceOf(NotFoundException.class);

        // And the workout is still there afterwards.
        assertThat(activityQueries.newest(alice, ActivityFilter.none())).hasSize(1);
    }

    @Test
    @DisplayName("dashboards are computed and cached per athlete")
    void dashboardsAreScopedToTheOwner() {
        assertThat(dashboard.summaryFor(alice).hasData()).isTrue();

        // Bob trained nothing: a cache keyed by user would be the classic place for one athlete's
        // figures to leak into another's page.
        var bobSummary = dashboard.summaryFor(bob);
        assertThat(bobSummary.hasData()).isFalse();
        assertThat(bobSummary.acuteLoad()).isZero();
        assertThat(dashboard.summaryFor(alice).recentActivities()).hasSize(1);
    }

    /**
     * A conversation is refused to a stranger at the read, not only at the write.
     *
     * <p>Found by pointing two accounts at each other's ids on a running instance. Nothing leaked:
     * every query in the history service filters by user, so Bob got an empty thread. But he got it
     * with a 200 and with Alice's conversation id rendered into the hidden field the page posts
     * back — so the only thing between the two athletes was one ownership check at the far end of
     * the write path, where everything else in the application has two.
     *
     * <p>The assertion is on the refusal rather than on the emptiness, because emptiness is what it
     * looked like when it was wrong.
     *
     * <p>The row is inserted rather than created through {@code ChatService}, and that is not
     * shortcutting: asking the coach a question needs a model, CI has no provider configured, and
     * the first version of this test duly started from a null id and failed for a reason that had
     * nothing to do with isolation. What is under test is whether a stranger can reach a row, so
     * the row is what the test needs.
     */
    @Test
    @DisplayName("a conversation cannot be opened by an athlete who does not own it")
    void conversationsRefuseOtherAthletes() {
        UUID aliceConversation = UUID.randomUUID();
        jdbc.update("INSERT INTO chat_conversations (id, user_id, title, created_at)"
                + " VALUES (?, ?, ?, now())", aliceConversation, alice, "Come sto andando?");

        assertThatThrownBy(() -> chatHistory.requireOwned(aliceConversation, bob))
                .isInstanceOf(NotFoundException.class);
        // And the same answer for an id that never existed, so the difference between "not yours"
        // and "no such thing" cannot be used to ask whether something exists.
        assertThatThrownBy(() -> chatHistory.requireOwned(UUID.randomUUID(), bob))
                .isInstanceOf(NotFoundException.class);

        chatHistory.requireOwned(aliceConversation, alice);
    }

    @Test
    @DisplayName("an injection attempt in the metric name resolves to nothing")
    void rejectsUnknownMetrics() {
        // The column name is interpolated into the query, so it must never come from the request.
        // TelemetryMetric is the gate: anything unrecognised simply has no constant to map to.
        assertThat(TelemetryMetric.fromCode("hr; DROP TABLE users--")).isEmpty();
        assertThat(TelemetryMetric.fromCode("hr")).contains(TelemetryMetric.HEART_RATE);
    }

    private UUID createAthlete(String name) {
        return users.createAccount(
                name + "-" + UUID.randomUUID() + "@example.com",
                passwordEncoder.encode("correct horse battery staple"),
                name,
                Instant.now(),
                Accent.DEFAULT,
                LocalDate.of(1990, 4, 2)).id();
    }

    private void runPipeline(UUID userId) {
        Awaitility.await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    poller.pollQueue();
                    assertThat(importJobs.recentFor(userId)).noneMatch(ImportJobView::active);
                });
    }
}
