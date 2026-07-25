package app.aicoach;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for tests that need a real database.
 *
 * <p>They run against {@code timescale/timescaledb-ha:pg16} — the same image production uses —
 * with the schema created by the actual Flyway migrations. That is what makes the hypertable, the
 * HNSW index, the continuous aggregate and the dedup constraints genuinely tested rather than
 * assumed.
 *
 * <p>H2 is deliberately banned in this project (spec §13.2): it supports none of these extensions
 * and would hand out green builds for SQL that fails in production.
 *
 * <p>The container is {@code static}, so one instance is shared by every subclass in the run
 * instead of paying startup cost per test class.
 */
@Testcontainers
@ActiveProfiles("test")
public abstract class DatabaseIntegrationTestBase {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("timescale/timescaledb-ha:pg16")
                    .asCompatibleSubstituteFor("postgres"));

    /**
     * Skips these tests where no usable Docker daemon exists, instead of failing with an error that
     * says nothing about the code under test.
     *
     * <p>Used by {@link RequiresDocker}, which each integration test carries.
     */
    static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
