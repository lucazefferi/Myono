package app.myono.view;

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

import app.myono.dto.PhotoDeck;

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
            // Dal 03/11 la pista di prima, la strada sotto il ponte, la pista con la tribuna e la partenza vista da dietro
            // (Luca, scegliendo fra i mock: «Per la corsa teniamo A, D, E e la F rifatta», «F3 ok»).
            List<String> four = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                four.add(deck.next("run"));
            }
            assertThat(new HashSet<>(four)).as("seme %d: %s", seed, four).hasSize(4);
            assertThat(four).containsExactlyInAnyOrder(null, "2", "3", "4");
            List<String> ocr = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                ocr.add(deck.next("ocr"));
            }
            assertThat(ocr).as("l'OCR ne ha cinque (03/10)").containsExactlyInAnyOrder(null, "2", "3", "4", "5");
            List<String> hyrox = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                hyrox.add(deck.next("hyrox"));
            }
            assertThat(hyrox).as("e Hyrox quattro (03/10)").containsExactlyInAnyOrder(null, "2", "3", "4");
            List<String> swim = java.util.Arrays.asList(deck.next("swim"), deck.next("swim"), deck.next("swim"));
            assertThat(swim).as("il nuoto tre (03/10)").containsExactlyInAnyOrder(null, "2", "3");
            List<String> crossfit = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                crossfit.add(deck.next("crossfit"));
            }
            assertThat(crossfit).as("CrossFit sette, senza sesso nel profilo")
                    .containsExactlyInAnyOrder(null, "2", "3", "4", "5", "6", "7");
            assertThat(java.util.Arrays.asList(deck.next("trek"), deck.next("trek"), deck.next("trek")))
                    .as("il trekking tre").containsExactlyInAnyOrder(null, "2", "3");
            assertThat(java.util.Arrays.asList(deck.next("trail"), deck.next("trail")))
                    .as("il trail running due, solo sue (03/10)").containsExactlyInAnyOrder(null, "2");
            // Luca, 03/11: «Nel caso in cui in programma ci siano due palestre consecutive, sostituisci l'immagine della
            // seconda scheda di palestra con un'altra immagine di palestra».
            assertThat(java.util.Arrays.asList(deck.next("gym"), deck.next("gym")))
                    .as("la palestra due: due carte, due foto (03/11)").containsExactlyInAnyOrder(null, "2");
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
        assertThat(week).as("in una settimana passano tutte e quattro").hasSize(4);
    }

    @Test
    @DisplayName("ogni numero ha il suo file nel foglio di stile, e il file c'e'")
    void everyVariantHasItsFile() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        for (String rule : List.of(
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"ocr\"]::before { background-image: url('/img/home/ocr-sacco-luce.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"ocr\"][data-variant=\"2\"]::before { background-image: url('/img/home/ocr-scala-luce.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"ocr\"][data-variant=\"3\"]::before { background-image: url('/img/home/ocr-rete.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"ocr\"][data-variant=\"4\"]::before { background-image: url('/img/home/ocr-fango.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"ocr\"][data-variant=\"5\"]::before { background-image: url('/img/home/ocr-colline.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"run\"]::before { background-image: url('/img/home/corsa-pista-luce.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"run\"][data-variant=\"2\"]::before { background-image: url('/img/home/corsa-citta-ponte.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"run\"][data-variant=\"3\"]::before { background-image: url('/img/home/corsa-pista-tribuna.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"run\"][data-variant=\"4\"]::before { background-image: url('/img/home/corsa-scarpa-testa.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"hyrox\"][data-variant=\"2\"]::before { background-image: url('/img/home/hyrox-remo-luce.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"hyrox\"][data-variant=\"3\"]::before { background-image: url('/img/home/hyrox-palla-luce.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"hyrox\"][data-variant=\"4\"]::before { background-image: url('/img/home/hyrox-slitta.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"trail\"]::before { background-image: url('/img/home/trail-roccia.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"trail\"][data-variant=\"2\"]::before { background-image: url('/img/home/trail-colline.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"swim\"][data-variant=\"2\"]::before { background-image: url('/img/home/nuoto-corsia.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"swim\"][data-variant=\"3\"]::before { background-image: url('/img/home/nuoto-onda.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"crossfit\"][data-variant=\"2\"]::before { background-image: url('/img/home/crossfit-front.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"crossfit\"][data-variant=\"3\"]::before { background-image: url('/img/home/crossfit-slancio.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"crossfit\"][data-variant=\"4\"]::before { background-image: url('/img/home/crossfit-lsit.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"crossfit\"][data-variant=\"5\"]::before { background-image: url('/img/home/crossfit-trazioni.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"crossfit\"][data-variant=\"6\"]::before { background-image: url('/img/home/crossfit-donna.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"crossfit\"][data-variant=\"7\"]::before { background-image: url('/img/home/crossfit-basso.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"gym\"][data-variant=\"2\"]::before { background-image: url('/img/home/palestra-squat-bilanciere.webp');",
                ":is(.week-plan, .today-slide, .post-stock)[data-photo=\"race-run\"]::before { background-image: url('/img/home/gara-corsa-pista.webp');")) {
            assertThat(css).contains(rule);
        }
        for (String file : List.of("corsa-pista-luce", "ocr-sacco-luce", "ocr-scala-luce", "hyrox-remo-luce", "hyrox-palla-luce", "hyrox-slitta", "trail-roccia", "trail-colline", "nuoto-corsia", "nuoto-onda", "crossfit-front", "crossfit-slancio", "crossfit-lsit", "crossfit-trazioni", "crossfit-donna", "crossfit-basso", "ocr-rete", "ocr-fango", "ocr-colline", "palestra-squat-bilanciere", "corsa-citta-ponte", "corsa-pista-tribuna", "corsa-scarpa-testa", "gara-corsa-pista")) {
            Path path = Path.of("src/main/resources/static/img/home/" + file + ".webp");
            assertThat(path).exists();
            assertThat(Files.size(path)).isLessThan(60_000);
        }
        // Luca, 03/11, scegliendo fra i mock: «Per la corsa teniamo A, D, E» - la strada al porto e quella al sole se ne vanno.
        for (String gone : List.of("corsa-porto-centro-luce", "corsa-sole-luce")) {
            assertThat(Path.of("src/main/resources/static/img/home/" + gone + ".webp")).doesNotExist();
        }
    }

    /**
     * La carta della prossima gara: dal 01/11 le medaglie per ogni disciplina; dal 03/11 una gara di corsa ha la pista (Luca,
     * scegliendo fra i mock: «per le gare di corsa va bene la H»), e i risultati da scrivere restano con le medaglie («L'immagine
     * delle medaglie rimane per tutte le card di inserimento dei risultati»). Nessuna delle due pesca dal mazzo delle corse.
     */
    @Test
    @DisplayName("la prossima gara di corsa ha la pista, le altre gare e i risultati le medaglie, e nessuna pesca dal mazzo")
    void theRaceCardCarriesItsPhoto() throws Exception {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("photoDeck", new PhotoDeck(UUID.randomUUID(), DAY));
        model.put("raceCard", race(app.myono.model.SportType.RUNNING, 1));
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model))
                .contains("data-photo=\"race-run\"").doesNotContain("data-variant");
        model.put("raceCard", race(app.myono.model.SportType.SWIMMING, 1));
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model))
                .contains("data-photo=\"race\"").doesNotContain("data-variant");
        // I risultati da scrivere di una gara hanno le medaglie (dal 03/11 la foto la dice ResultPrompt.cardPhoto: un test ha
        // quella della sua disciplina), e nessuna pesca dal mazzo.
        model.put("racesWaiting", java.util.List.of(new app.myono.dto.ResultPrompt(UUID.randomUUID(), "10k Chiavari", DAY, 1)));
        assertThat(TemplatePages.view("fragments/week-strip :: resultCards", model))
                .contains("data-photo=\"race\"").doesNotContain("data-variant");
        assertThat(Path.of("src/main/resources/static/img/home/gara-medaglie.webp")).exists();
    }

    private static app.myono.dto.AthleteEventView race(app.myono.model.SportType sport, int daysAway) {
        return new app.myono.dto.AthleteEventView(UUID.randomUUID(), DAY.plusDays(daysAway), app.myono.model.EventKind.RACE,
                "10k", null, sport, daysAway, null, null, null, false);
    }

    /**
     * Luca, 03/11: <i>«d'ora in poi le card delle attività programmate devono cambiare randomicamente, dove abbiamo più
     * immagini per ogni disciplina. Randomicamente deve mostrare un'immagine, poi un'altra, mai due volte le stesse immagini
     * consecutivamente»</i>. Ogni carta della pagina prende la foto successiva del mazzo, anche quelle dei giorni sotto la
     * settimana (fino al 03/11 prendevano tutte la foto del giorno, e due corse una dopo l'altra erano la stessa); l'ordine
     * e' mescolato, per atleta e disciplina; e la prima carta di un giorno non e' quella del giorno prima.
     */
    @Test
    @DisplayName("le carte in fila non hanno mai la stessa foto due volte di seguito, in un ordine mescolato, e cambiano ogni giorno")
    void neverTheSamePhotoTwiceInARow() {
        boolean shuffled = false;
        for (int seed = 0; seed < 30; seed++) {
            UUID athlete = UUID.randomUUID();
            for (String sport : List.of("run", "gym", "crossfit", "swim")) {
                PhotoDeck deck = new PhotoDeck(athlete, DAY.plusDays(seed));
                List<String> row = new ArrayList<>();
                for (int card = 0; card < 12; card++) {
                    row.add(deck.next(sport));
                }
                for (int i = 1; i < row.size(); i++) {
                    assertThat(row.get(i)).as("%s, seme %d: %s", sport, seed, row).isNotEqualTo(row.get(i - 1));
                }
                String tomorrow = new PhotoDeck(athlete, DAY.plusDays(seed + 1)).next(sport);
                assertThat(tomorrow).as("%s: la prima di domani non e' la prima di oggi", sport).isNotEqualTo(row.get(0));
                if (sport.equals("run")) {
                    List<Integer> numbers = row.subList(0, 4).stream().map(v -> v == null ? 1 : Integer.parseInt(v)).toList();
                    List<Integer> rising = new ArrayList<>();
                    for (int i = 0; i < 4; i++) {
                        rising.add((numbers.get(0) - 1 + i) % 4 + 1);
                    }
                    shuffled |= !numbers.equals(rising);
                }
            }
        }
        assertThat(shuffled).as("l'ordine e' mescolato, non 1, 2, 3, 4").isTrue();
    }

    @Test
    @DisplayName("le carte dei giorni sotto la settimana pescano dal mazzo come quelle in cima")
    void everyCardDrawsFromTheDeck() throws Exception {
        String strip = Files.readString(Path.of("src/main/resources/templates/fragments/week-strip.html"));
        assertThat(strip).contains("data-variant=${photoDeck?.next(photo)}").doesNotContain("photoDeck?.any(");
    }

    /**
     * Luca, 03/10: <i>«in base al sesso dell'utente deve mostrare foto di donne anziché di uomo quando disponibile»</i>. Le
     * foto con una donna sono la 6 di CrossFit e la 3 di Hyrox (la palla): un'atleta vede quelle, un atleta le altre.
     */
    @Test
    @DisplayName("un'atleta vede le foto con una donna quando ci sono, un atleta quelle con un uomo")
    void theAthleteSeesHerOwn() {
        for (int seed = 0; seed < 20; seed++) {
            UUID athlete = UUID.randomUUID();
            LocalDate day = DAY.plusDays(seed);
            PhotoDeck her = new PhotoDeck(athlete, day, app.myono.model.Sex.FEMALE);
            assertThat(her.next("crossfit")).isEqualTo("6");
            assertThat(her.next("crossfit")).as("una sola, quindi sempre lei").isEqualTo("6");
            assertThat(her.next("hyrox")).isEqualTo("3");
            assertThat(her.next("run")).as("la corsa non ne ha: tutte").isIn(null, "2", "3", "4");

            PhotoDeck him = new PhotoDeck(athlete, day, app.myono.model.Sex.MALE);
            List<String> his = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                his.add(him.next("crossfit"));
            }
            assertThat(his).doesNotContain("6").containsExactlyInAnyOrder(null, "2", "3", "4", "5", "7");
            assertThat(him.next("hyrox")).isNotEqualTo("3");
        }
    }
}
