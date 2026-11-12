package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La home scrive i messaggi del coach prima di disegnarsi, e accende il pallino del fumetto per quelli che ha appena scritto
 * (06/11, Davide: «non è apparso il pallino delle notifiche. Pallino deve apparire sia che ci sia un solo messaggio che più di
 * uno»). Fino ad allora li scriveva in sottofondo, e il pallino arrivava alla pagina dopo: se la pagina dopo era la chat, mai.
 */
class TheHomeLightsTheDotItWritesTest {

    @Test
    @DisplayName("un messaggio scritto aprendo la home accende il pallino di questa pagina")
    void aMessageWrittenNowLightsTheDot() throws Exception {
        HomePages home = new HomePages();
        when(home.nudges.homeMayCatchUp(BodyPages.ATHLETE)).thenReturn(true);
        when(home.nudges.catchUp(eq(BodyPages.ATHLETE), any())).thenReturn(1);

        assertThat(home.model(Map.of("coachUnread", false)).get("coachUnread")).isEqualTo(true);
    }

    @Test
    @DisplayName("niente di scritto: il pallino resta com'era; e senza il permesso del giro la home non rilegge niente")
    void nothingWrittenLeavesItAlone() throws Exception {
        HomePages home = new HomePages();
        when(home.nudges.homeMayCatchUp(BodyPages.ATHLETE)).thenReturn(true);
        when(home.nudges.catchUp(eq(BodyPages.ATHLETE), any())).thenReturn(0);
        assertThat(home.model(Map.of("coachUnread", false)).get("coachUnread")).isEqualTo(false);

        HomePages again = new HomePages();
        again.model(Map.of());
        verify(again.nudges, never()).catchUp(any(), any());
    }

    @Test
    @DisplayName("un errore nei messaggi non ferma la home")
    void aFailureDoesNotStopTheHome() throws Exception {
        HomePages home = new HomePages();
        when(home.nudges.homeMayCatchUp(BodyPages.ATHLETE)).thenReturn(true);
        when(home.nudges.catchUp(eq(BodyPages.ATHLETE), any())).thenThrow(new IllegalStateException("giù"));
        assertThat(home.model(Map.of("coachUnread", false)).get("coachUnread")).isEqualTo(false);
    }
}
