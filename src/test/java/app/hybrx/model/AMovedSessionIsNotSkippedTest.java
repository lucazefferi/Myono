package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * «Ho deciso di farlo un altro giorno» sposta la seduta, non la salta: {@link SkipReason#MOVED} non
 * si salva mai, e il {@code CHECK} della colonna non lo ammette. Un chiamante nuovo di
 * {@code skip(MOVED)} era un 500 al commit, lontano da chi l'aveva scritto (scan, giro 3, S-191):
 * ora si ferma qui, con il perché.
 */
class AMovedSessionIsNotSkippedTest {

    @Test
    void skippingAsMovedIsRefused() {
        PlannedSession session = new PlannedSession(UUID.randomUUID());

        assertThatThrownBy(() -> session.skip(SkipReason.MOVED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("moveTo");
    }
}
