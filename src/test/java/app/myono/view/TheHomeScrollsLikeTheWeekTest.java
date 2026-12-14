package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 14/12 night, Davide: «il carosello fa schifo, non è fluido e non permette di scorrere a dx e sx. Quello della settimana va
 * bene fallo identico», and «La barra laterale dello scorrimento deve sparire ovunque». The parts of the home are slides of a
 * track the browser scrolls sideways with scroll-snap, like the week strip, and no box shows a scrollbar.
 */
class TheHomeScrollsLikeTheWeekTest {

    private static final List<Cascade.El> TRACK = Cascade.chain("html", "body", "main.app-shell.has-carousel[data-home-tab=oggi]",
            "div.home-track");
    private static final List<Cascade.El> SLIDE = Cascade.chain("html", "body", "main.app-shell.has-carousel[data-home-tab=oggi]",
            "div.home-track", "div.home-slide");

    private static String winner(List<Cascade.El> chain, String property) throws IOException {
        Cascade.Winner won = Cascade.app().winner(chain, property, Context.PHONE);
        return won == null ? null : won.value();
    }

    @Test
    @DisplayName("la pista della home scorre di lato con lo scroll-snap, come la settimana, una scheda per gesto")
    void theTrackSnapsLikeTheWeek() throws IOException {
        assertThat(winner(TRACK, "overflow-x")).isEqualTo("auto");
        assertThat(winner(TRACK, "overflow-y")).as("in verticale scorre la pagina").isEqualTo("hidden");
        assertThat(winner(TRACK, "scroll-snap-type")).isEqualTo("x mandatory");
        assertThat(winner(SLIDE, "scroll-snap-align")).isEqualTo("start");
        assertThat(winner(SLIDE, "scroll-snap-stop")).isEqualTo("always");
        assertThat(winner(SLIDE, "flex")).isEqualTo("0 0 100%");
    }

    /** 14/12 night: with pointer-events none on the track, for the tabs under it, the app on iPhone did not scroll it at all. */
    @Test
    @DisplayName("la pista e le sue pagine prendono il dito: senza, sull'iPhone non scorrono")
    void theTrackTakesTheFinger() throws IOException {
        assertThat(winner(TRACK, "pointer-events")).isNotEqualTo("none");
        assertThat(winner(SLIDE, "pointer-events")).isNotEqualTo("none");
    }

    @Test
    @DisplayName("nessuna barra di scorrimento, in nessuna scatola")
    void noScrollbarAnywhere() throws IOException {
        assertThat(winner(Cascade.chain("html", "body", "div.chat-thread"), "scrollbar-width")).isEqualTo("none");
        assertThat(winner(TRACK, "scrollbar-width")).isEqualTo("none");
    }
}
