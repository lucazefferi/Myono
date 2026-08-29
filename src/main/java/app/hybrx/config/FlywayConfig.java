package app.hybrx.config;

import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Repairs the Flyway history before migrating, so a migration that failed once cannot keep the
 * application from ever starting again.
 *
 * <p>The case this exists for happened: a migration named a table that did not exist, failed on the
 * production database, and — because a failed entry can be left in the schema history — every
 * subsequent deploy was refused by validation before the corrected migration could run. With
 * {@code ddl-auto=validate} the application then would not start at all, and there is no way to run
 * {@code flyway repair} by hand against a managed database from here.
 *
 * <p>{@link Flyway#repair()} removes failed entries and realigns checksums; then {@link
 * Flyway#migrate()} applies what is pending. Both are idempotent: on a healthy history repair changes
 * nothing and this is exactly Spring Boot's default behaviour with one harmless step in front of it.
 * The one thing repair would also do — accept a changed checksum on an already-applied migration —
 * is what {@code AppliedMigrationChecksumTest} exists to forbid, so an applied migration still may
 * not be edited.
 */
@Configuration
public class FlywayConfig {

    @Bean
    FlywayMigrationStrategy repairThenMigrate() {
        return flyway -> {
            flyway.repair();
            flyway.migrate();
        };
    }
}
