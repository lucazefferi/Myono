package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PhotoDeck;

/**
 * La foto della corsa cambia (Luca, 03/10: <i>«Aggiungi queste foto alla categoria "corsa" col filtro uguale alle altre e
 * rendi randomica la foto nella card, così che non appaia sempre la stessa»</i>): tre foto, una a caso per pagina, e
 * le carte della stessa pagina non prendono la stessa finche' ce ne sono.
 */
class TheRunPhotoChangesTest {

    @Test
    @DisplayName("tre carte della corsa nella stessa pagina: tre foto diverse; le altre discipline non cambiano")
    void threeCardsThreePhotos() {
        for (int seed = 0; seed < 20; seed++) {
            PhotoDeck deck = new PhotoDeck(new Random(seed));
            List<String> three = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                three.add(deck.next("run"));
            }
            assertThat(new HashSet<>(three)).as("seme %d: %s", seed, three).hasSize(3);
            assertThat(three).containsExactlyInAnyOrder(null, "2", "3");
            List<String> ocr = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                ocr.add(deck.next("ocr"));
            }
            assertThat(ocr).as("l'OCR ha tre foto anche lui (03/10)").containsExactlyInAnyOrder(null, "2", "3");
            List<String> hyrox = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                hyrox.add(deck.next("hyrox"));
            }
            assertThat(hyrox).as("e Hyrox (03/10)").containsExactlyInAnyOrder(null, "2", "3");
            assertThat(deck.next("swim")).isNull();
            assertThat(deck.next(null)).isNull();
        }
        java.util.Set<String> firsts = new HashSet<>();
        for (int seed = 0; seed < 50; seed++) {
            firsts.add(String.valueOf(new PhotoDeck(new Random(seed)).next("run")));
        }
        assertThat(firsts).as("la prima carta non prende sempre la stessa").hasSize(3);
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
                ".week-plan[data-photo=\"hyrox\"][data-variant=\"3\"]::before { background-image: url('/img/home/hyrox-palla.webp');")) {
            assertThat(css).contains(rule);
        }
        for (String file : List.of("corsa-pista", "corsa-porto-centro", "corsa-sole", "ocr-muro", "ocr-sacco", "ocr-scala", "hyrox-remo", "hyrox-palla")) {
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
        // Un mazzo che parte dalla seconda foto.
        PhotoDeck deck = new PhotoDeck(new Random() {
            @Override public int nextInt(int bound) { return 1; }
        });
        model.put("photoDeck", deck);
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model))
                .containsPattern("data-photo=\"run\"\\s+data-variant=\"2\"");
    }

    @Test
    @DisplayName("i giorni nascosti non consumano il mazzo: la gara e la corsa del giorno aperto restano diverse")
    void hiddenDaysDoNotAdvanceTheDeck() {
        for (int seed = 0; seed < 20; seed++) {
            PhotoDeck deck = new PhotoDeck(new Random(seed));
            String race = deck.next("run");
            for (int hidden = 0; hidden < 5; hidden++) {
                deck.any("run");
            }
            assertThat(deck.next("run")).as("seme %d", seed).isNotEqualTo(race);
        }
    }
}
