package app.koraei.service;

import java.time.Duration;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * Import pipeline measurements (spec §12.1, NFR-P3 and NFR-P4).
 *
 * <p>The two numbers that matter operationally: how long a file takes end to end, and how many
 * jobs fail. A rising failure rate usually means a device producing files the parser has not seen
 * before — worth knowing before athletes start reporting it.
 */
@Component
public class ImportMetrics {

    private final MeterRegistry registry;

    public ImportMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /**
     * Records one finished job.
     *
     * @param status terminal status, used as a tag so failure rate is a query rather than a
     *               log search
     */
    public void recordJob(Duration duration, String status) {
        Timer.builder("import.job.duration").register(registry).record(duration);
        Counter.builder("import.job.result").tag("status", status).register(registry).increment();
    }

    /** Counts telemetry rows written, which is the throughput target in NFR-P4. */
    public void recordSamplesInserted(int rows) {
        Counter.builder("import.samples.inserted").register(registry).increment(rows);
    }
}
