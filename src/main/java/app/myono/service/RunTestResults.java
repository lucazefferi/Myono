package app.myono.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import app.myono.dto.RaceResultForm;
import app.myono.event.RunTestRecorded;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.AthleteResultRepository;

/**
 * The time of a running test recorded live is its result (16/12, Luca: «da lì rileva il tempo sui 5k»): the day's running
 * «Test» without a result gets it, as if typed in «Com'è andata?», so the pace proposal follows. A result already written
 * is the athlete's, and is never written over.
 */
@Service
public class RunTestResults {

    private static final Logger log = LoggerFactory.getLogger(RunTestResults.class);

    private static final Set<SportType> RUNNING = Set.of(SportType.RUNNING, SportType.TRAIL);

    private final AthleteEventRepository events;
    private final AthleteResultRepository results;
    private final AthleteResultService writer;
    private final AthleteClock clock;

    public RunTestResults(AthleteEventRepository events, AthleteResultRepository results, AthleteResultService writer,
            AthleteClock clock) {
        this.events = events;
        this.results = results;
        this.writer = writer;
        this.clock = clock;
    }

    /** After the run is saved: the day's running test without a result takes the time and the distance. */
    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onRecorded(RunTestRecorded recorded) {
        if (recorded.seconds() <= 0 || recorded.metres() <= 0) {
            return;
        }
        LocalDate day = recorded.startedAt().atZone(clock.zoneOf(recorded.userId())).toLocalDate();
        events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(recorded.userId(), day, day).stream()
                .filter(event -> event.getKind() == EventKind.TEST && event.getSport() != null
                        && RUNNING.contains(event.getSport()))
                .filter(event -> results.findByEventIdAndUserId(event.getId(), recorded.userId()).isEmpty())
                .findFirst()
                .ifPresent(event -> write(recorded, event));
    }

    private void write(RunTestRecorded recorded, AthleteEvent event) {
        int seconds = recorded.seconds();
        String km = BigDecimal.valueOf(recorded.metres()).movePointLeft(3).stripTrailingZeros().toPlainString();
        RaceResultForm typed = new RaceResultForm(String.valueOf(seconds / 3600), String.valueOf(seconds % 3600 / 60),
                String.valueOf(seconds % 60), km, null, null, null);
        AthleteResultService.Outcome outcome = writer.record(recorded.userId(), event.getId(), typed);
        log.info("Running test {} of user {} written from the live run: {}", event.getId(), recorded.userId(), outcome);
    }
}
