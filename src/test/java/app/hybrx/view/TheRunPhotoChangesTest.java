package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PhotoDeck;

/**
 * La foto della corsa cambia (Luca, 03/10: <i>«Aggiungi queste foto alla categoria "corsa" col filtro uguale alle altre e
 * rendi randomica la foto nella card, così che non appaia sempre la stessa»</i>): tre foto, che girano una al giorno, e
 * le carte della stessa pagina non prendono la stessa finche' ce ne sono.
 */
class TheRunPhotoChangesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 3);

    @Test
    @DisplayName("tre carte della corsa nella stessa pagina: tre foto diverse; le altre discipline non cambiano")
    void threeCardsThreePhotos() {
        for (int seed = 0; seed < 20; seed++) {
            PhotoDeck deck = new PhotoDeck(UUID.randomUUID(), DAY.plusDays(seed));
            List<String> three = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                three.add(deck.next("run"));
            }
            assertThat(new HashSet<>(three)).as("seme %d: %s", seed, three).hasSize(3);
            assertThat(three).containsExactlyInAnyOrder(null, "2", "3");
            List<String> ocr = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                ocr.add(deck.next("ocr"));
            }
            assertThat(ocr).as("l'OCR ne ha sei (03/10)").containsExactlyInAnyOrder(null, "2", "3", "4", "5", "6");
            List<String> hyrox = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                hyrox.add(deck.next("hyrox"));
            }
            assertThat(hyrox).as("e Hyrox quattro (03/10)").containsExactlyInAnyOrder(null, "2", "3", "4");
            List<String> swim = java.util.Arrays.asList(deck.next("swim"), deck.next("swim"), deck.next("swim"));
            assertThat(swim).as("il nuoto tre (03/10)").containsExactlyInAnyOrder(null, "2", "3");
            assertThat(java.util.Arrays.asList(deck.next("crossfit"), deck.next("crossfit"), deck.next("crossfit")))
                    .as("CrossFit tre").containsExactlyInAnyOrder(null, "2", "3");
            assertThat(java.util.Arrays.asList(deck.next("trek"), deck.next("trek"), deck.next("trek")))
                    .as("il trekking tre").containsExactlyInAnyOrder(null, "2", "3");
            assertThat(java.util.Arrays.asList(deck.next("trail"), deck.next("trail")))
                    .as("il trail running due, solo sue (03/10)").containsExactlyInAnyOrder(null, "2");
            assertThat(deck.next("walk")).as("la camminata una").isNull();
            assertThat(deck.next(null)).isNull();
        }
    }

    /**
     * Luca, 03/10: <i>«La rotazione casuale delle card va a ogni giorno non a ogni apertura della home»</i>. Riaprendo la
     * home nello stesso giorno le foto restano quelle; il giorno dopo la prima carta passa alla foto successiva.
     */
    @Test
    @DisplayName("la foto cambia da un giorno all'altro, non da un'apertura all'altra")
    void theDeckTurnsOncePerDay() {
        UUID athlete = UUID.randomUUID();
        Set<String> week = new HashSet<>();
        for (int d = 0; d < 7; d++) {
            LocalDate day = DAY.plusDays(d);
            String first = new PhotoDeck(athlete, day).next("run");
            for (int open = 0; open < 5; open++) {
                assertThat(new PhotoDeck(athlete, day).next("run")).as("riaperta il %s", day).isEqualTo(first);
            }
            assertThat(new PhotoDeck(athlete, day.plusDays(1)).next("run")).as("il giorno dopo il %s", day)
                    .isNotEqualTo(first);
            week.add(String.valueOf(first));
        }
        assertThat(week).as("in una settimana passano tutte e tre").hasSize(3);
    }

    @Test
    @DisplayName("ogni numero ha il suo file nel foglio di stile, e il file c'e'")
    void everyVariantHasItsFile() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        for (String rule : List.of(
                ".week-plan[data-photo=\"run\"]::before { background-image: url('/img/home/corsa-pista.webp');",
                ".week-plan[data-photo=\"run\"][data-variant=\"2\"]::before { background-image: url('/img/home/corsa-porto-centro.webp');",
                ".week-plan[data-photo=\"run\"][data-variant=\"3\"]::before { background-image: url('/img/home/corsa-sole.webp');",
                ".week-plan[data-photo=\"ocr\"]::before { background-image: url('/img/home/ocr-muro.webp');",
                ".week-plan[data-photo=\"ocr\"][data-variant=\"2\"]::before { background-image: url('/img/home/ocr-sacco.webp');",
                ".week-plan[data-photo=\"ocr\"][data-variant=\"3\"]::before { background-image: url('/img/home/ocr-scala.webp');",
                ".week-plan[data-photo=\"hyrox\"][data-variant=\"2\"]::before { background-image: url('/img/home/hyrox-remo.webp');",
                ".week-plan[data-photo=\"hyrox\"][data-variant=\"3\"]::before { background-image: url('/img/home/hyrox-palla.webp');",
                ".week-plan[data-photo=\"hyrox\"][data-variant=\"4\"]::before { background-image: url('/img/home/hyrox-slitta.webp');",
                ".week-plan[data-photo=\"trail\"]::before { background-image: url('/img/home/trail-roccia.webp');",
                ".week-plan[data-photo=\"trail\"][data-variant=\"2\"]::before { background-image: url('/img/home/trail-colline.webp');",
                ".week-plan[data-photo=\"swim\"][data-variant=\"2\"]::before { background-image: url('/img/home/nuoto-corsia.webp');",
                ".week-plan[data-photo=\"swim\"][data-variant=\"3\"]::before { background-image: url('/img/home/nuoto-onda.webp');",
                ".week-plan[data-photo=\"crossfit\"][data-variant=\"2\"]::before { background-image: url('/img/home/crossfit-front.webp');",
                ".week-plan[data-photo=\"crossfit\"][data-variant=\"3\"]::before { background-image: url('/img/home/crossfit-slancio.webp');",
                ".week-plan[data-photo=\"ocr\"][data-variant=\"4\"]::before { background-image: url('/img/home/ocr-rete.webp');",
                ".week-plan[data-photo=\"ocr\"][data-variant=\"5\"]::before { background-image: url('/img/home/ocr-fango.webp');",
                ".week-plan[data-photo=\"ocr\"][data-variant=\"6\"]::before { background-image: url('/img/home/ocr-colline.webp');")) {
            assertThat(css).contains(rule);
        }
        for (String file : List.of("corsa-pista", "corsa-porto-centro", "corsa-sole", "ocr-muro", "ocr-sacco", "ocr-scala", "hyrox-remo", "hyrox-palla", "hyrox-slitta", "trail-roccia", "trail-colline", "nuoto-corsia", "nuoto-onda", "crossfit-front", "crossfit-slancio", "ocr-rete", "ocr-fango", "ocr-colline")) {
            Path path = Path.of("src/main/resources/static/img/home/" + file + ".webp");
            assertThat(path).exists();
            assertThat(Files.size(path)).isLessThan(60_000);
        }
    }

    @Test
    @DisplayName("la carta della gara di corsa porta il numero della sua foto")
    void theRaceCardCarriesItsVariant() {
        var race = new app.hybrx.dto.AthleteEventView(java.util.UUID.randomUUID(), java.time.LocalDate.of(2026, 10, 4),
                app.hybrx.model.EventKind.RACE, "10k", null, app.hybrx.model.SportType.RUNNING, 1, null, null);
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("raceCard", race);
        // Un giorno in cui il mazzo parte dalla seconda foto.
        UUID athlete = UUID.randomUUID();
        LocalDate day = DAY;
        while (!"2".equals(new PhotoDeck(athlete, day).next("run"))) {
            day = day.plusDays(1);
        }
        model.put("photoDeck", new PhotoDeck(athlete, day));
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model))
                .containsPattern("data-photo=\"run\"\\s+data-variant=\"2\"");
    }

    @Test
    @DisplayName("i giorni nascosti non consumano il mazzo: la gara e la corsa del giorno aperto restano diverse")
    void hiddenDaysDoNotAdvanceTheDeck() {
        for (int seed = 0; seed < 20; seed++) {
            PhotoDeck deck = new PhotoDeck(UUID.randomUUID(), DAY.plusDays(seed));
            String race = deck.next("run");
            for (int hidden = 0; hidden < 5; hidden++) {
                deck.any("run");
            }
            assertThat(deck.next("run")).as("seme %d", seed).isNotEqualTo(race);
        }
    }
}
