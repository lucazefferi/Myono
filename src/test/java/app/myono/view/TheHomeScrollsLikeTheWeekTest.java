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

    /**
     * 15/12, Luca: «Lo scorrimento di feed e attività recenti è pessimo». A drop-shadow on the full-height frame of every
     * slide was a filter the compositor repainted at each frame: 83 ms frames entering the feed, 33 without. Only the strip
     * of the cut is filtered.
     */
    @Test
    @DisplayName("la cornice alta quanto la scheda non ha filtri: solo la striscia del cartiglio")
    void theTallFrameIsNotFiltered() throws IOException {
        List<Cascade.El> frame = Cascade.chain("html", "body", "main.app-shell.has-carousel[data-home-tab=oggi]",
                "div.home-track", "div.home-slide", "div.home-tab-frame");
        assertThat(winner(frame, "filter")).isNull();
        List<Cascade.El> cut = Cascade.chain("html", "body", "main.app-shell.has-carousel[data-home-tab=oggi]",
                "div.home-track", "div.home-slide", "div.home-tab-frame", "span.home-tab-cut");
        assertThat(winner(cut, "height")).as("una striscia, non la scheda").contains("--tab-h");
    }

    /** 15/12, Luca: «I fascicoli devono portarsi già la loro icona nel cartiglio, che si illumina appena entra in posizione». */
    @Test
    @DisplayName("ogni scheda porta la sua icona, accesa solo a scheda ferma")
    void eachSlideCarriesItsIcon() throws IOException {
        List<Cascade.El> resting = Cascade.chain("html", "body", "main.app-shell.has-carousel[data-home-tab=feed]",
                "div.home-track", "div.home-slide[data-slide=feed]", "span.home-slide-ico");
        assertThat(winner(resting, "display")).isEqualTo("grid");
        assertThat(winner(resting, "color")).isEqualTo("var(--accent-text)");
        List<Cascade.El> sliding = Cascade.chain("html", "body", "main.app-shell.has-carousel.is-sliding[data-home-tab=feed]",
                "div.home-track", "div.home-slide[data-slide=feed]", "span.home-slide-ico");
        assertThat(winner(sliding, "color")).isEqualTo("var(--mut)");
    }

    /** 15/12, Luca: «le animazioni non partono proprio più dopo la prima». A part beside the screen waits on its first frame. */
    @Test
    @DisplayName("una figura di una scheda accanto aspetta ferma al primo fotogramma")
    void aHeldFigureWaitsOnItsFirstFrame() throws IOException {
        List<Cascade.El> wave = Cascade.chain("html", "body", "main.app-shell.has-carousel", "div.home-track",
                "div.home-slide", "div.nutrition-progress.is-visible.is-held", "span.macro-fill");
        assertThat(winner(wave, "animation-play-state")).isEqualTo("paused");
    }
}
