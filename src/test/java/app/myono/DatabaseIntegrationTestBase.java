package app.myono;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for tests that need a real database.
 *
 * <p>They run against {@code timescale/timescaledb-ha:pg16}, with the schema created by the actual
 * Flyway migrations. The same PostgreSQL major as production, not the same image: production runs
 * the Railway template {@code timescale-postgis-ssl:pg16-ts2.13}, an older TimescaleDB, and the
 * way to close that gap is in {@code OPERAZIONI.md} §6.1 (scan S-010). That is what makes the hypertable, the
 * HNSW index, the continuous aggregate and the dedup constraints genuinely tested rather than
 * assumed.
 *
 * <p>H2 is deliberately banned in this project (spec §13.2): it supports none of these extensions
 * and would hand out green builds for SQL that fails in production.
 *
 * <p>The container is {@code static} and started once for the whole JVM, so one instance is shared
 * by every subclass in the run instead of paying startup cost per test class — see the field for why
 * that has to be done by hand rather than with {@code @Container}.
 */
@ActiveProfiles("test")
public abstract class DatabaseIntegrationTestBase {

    /**
     * Started once for the whole JVM, and never stopped by us.
     *
     * <p>This used to carry {@code @Container} with {@code @Testcontainers} on the class, and that
     * combination is what had CI red on every run for two days: nineteen errors, all of them
     * "Failed to obtain JDBC Connection", in every integration test except the first one to run.
     *
     * <p>The reason is a collision between two lifecycles. JUnit's Testcontainers extension starts a
     * static container before a test class and <em>stops it after that class</em> — per class, even
     * though the field is one shared static. Spring, meanwhile, caches the application context across
     * test classes, and the context was built from the mapped port of the container that has now been
     * thrown away. The second integration test class therefore pointed a cached datasource at a port
     * nobody was listening on: connection refused, with nothing wrong in the code under test.
     *
     * <p>So the container's lifetime is the JVM's, which is what a shared static field means. Nothing
     * stops it explicitly: Testcontainers' own reaper removes it when the JVM exits, and the mapped
     * port stays valid for as long as the cached context that uses it.
     *
     * <p>Guarded on Docker being present, because {@link RequiresDocker} evaluates a method on this
     * class — loading it must not throw on a machine with no daemon, or the skip it exists to provide
     * would never be reached.
     */
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("timescale/timescaledb-ha:pg16")
                    .asCompatibleSubstituteFor("postgres"));

    static {
        if (dockerAvailable()) {
            POSTGRES.start();
        }
    }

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
