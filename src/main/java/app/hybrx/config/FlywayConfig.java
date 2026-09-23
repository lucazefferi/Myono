package app.hybrx.config;

import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Migrates at start-up, and repairs the history first only when an operator asks for it.
 *
 * <p>The repair was once unconditional. The case it was written for happened: a migration named a
 * table that did not exist, and every later deploy was refused before the corrected migration could
 * run, with no way to run {@code flyway repair} by hand against the managed database.
 *
 * <p>But {@link Flyway#repair()} also realigns the checksum of an applied migration that has been
 * edited, and marks a renamed one as deleted - so on every boot it silently accepted exactly the
 * change {@code CLAUDE.md} forbids. The edit never ran in production and ran on every new database,
 * and the schemas drifted with nothing going red (scan S-029). So it is now an emergency switch,
 * {@code APP_FLYWAY_REPAIR_ON_BOOT=true}, set for one deploy and removed again (OPERAZIONI.md), and
 * {@code AppliedMigrationChecksumTest} keeps a checksum for every migration.
 */
@Configuration
public class FlywayConfig {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfig.class);

    @Bean
    FlywayMigrationStrategy migrateAndRepairOnlyWhenAsked(
            @Value("${app.flyway.repair-on-boot:false}") boolean repairOnBoot) {
        return flyway -> {
            if (repairOnBoot) {
                log.warn("Repairing the Flyway history before migrating (app.flyway.repair-on-boot)."
                        + " Remove the setting after this deploy.");
                flyway.repair();
            }
            flyway.migrate();
        };
    }
}
