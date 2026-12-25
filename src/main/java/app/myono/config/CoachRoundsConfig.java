package app.myono.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * The threads of the rounds that call the model.
 *
 * <p>With virtual threads Spring runs every {@code fixedDelay} job on one thread, one after the other: on 25/12 nine jobs
 * shared it, three of them called the model, and a slow provider stopped the imports and the sign-outs as well.
 */
@Configuration
public class CoachRoundsConfig {

    /** The name a round that calls the model writes in its {@code @Scheduled(scheduler = ...)}. */
    public static final String COACH_ROUNDS = "coachRounds";

    /** One thread per round: the day's messages, the messages with the app closed, the notes said to the athlete. */
    static final int ROUNDS = 3;

    /** Not a default candidate: otherwise Boot would not create its own scheduler, and every job would run on this one. */
    @Bean(name = COACH_ROUNDS, defaultCandidate = false)
    ThreadPoolTaskScheduler coachRounds() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(ROUNDS);
        scheduler.setThreadNamePrefix("coach-round-");
        return scheduler;
    }
}
