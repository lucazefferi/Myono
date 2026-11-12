package app.myono.config;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * All'avvio si migra; il repair solo quando un operatore lo chiede (scan S-029).
 *
 * <p>Un repair a ogni avvio riallinea in silenzio il checksum di una migrazione già applicata e
 * ritoccata, che è proprio il cambiamento che non deve passare.
 */
class FlywayRepairsOnlyWhenAskedTest {

    @Test
    @DisplayName("senza l'impostazione, si migra e basta")
    void byDefaultNoRepair() {
        Flyway flyway = mock(Flyway.class);

        new FlywayConfig().migrateAndRepairOnlyWhenAsked(false).migrate(flyway);

        verify(flyway, never()).repair();
        verify(flyway).migrate();
    }

    @Test
    @DisplayName("con l'impostazione d'emergenza, repair e poi migrazione")
    void repairWhenAsked() {
        Flyway flyway = mock(Flyway.class);

        new FlywayConfig().migrateAndRepairOnlyWhenAsked(true).migrate(flyway);

        verify(flyway).repair();
        verify(flyway).migrate();
    }
}
