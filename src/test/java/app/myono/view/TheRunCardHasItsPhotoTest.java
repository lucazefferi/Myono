package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * La carta «In programma · oggi» e' quella delle schede palestra, con la foto della disciplina (Luca, 29/09:
 * <i>«identica a schede palestra ma con immagine di corsa snella con sfondo nero che sfuma verso il colore della
 * card, sempre scura»</i>; <i>«mettici solo "in programma oggi", "Corsa - ripetute" e il tasto "dettagli" con la
 * freccia bassa accentata che apre le informazioni espandendo la card. E togli i bordini colorati»</i>), e le foto
 * di Hyrox, CrossFit e nuoto. La corsa e il nuoto la portano dallo sport; Hyrox e CrossFit da un obiettivo
 * dichiarato, e solo su una seduta di forza o di allenamento generico.
 */
class TheRunCardHasItsPhotoTest {

    private static final LocalDate OGGI = LocalDate.of(2026, 9, 29);
    private static final Path CSS_FILE = Path.of("src/main/resources/static/css/app.css");

    private static PlannedSessionView session(SportType sport, String note) {
        return new PlannedSessionView(UUID.randomUUID(), sport, OGGI, null, null, (short) 60, null, null, note,
                PlannedStatus.PLANNED, null, null);
    }

    private static String box(String declared, PlannedSessionView... sessions) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", OGGI);
        model.put("weekPlans", List.of(new DayPlan(OGGI, List.of(sessions))));
        model.put("openDay", OGGI);
        model.put("trainingPhoto", declared);
        String plans = TemplatePages.view("fragments/week-strip :: plans", model);
        return TemplatePages.element(plans, "<div class=\"card next-planned week-plan");
    }

    /** Tutte le carte di un giorno, una per seduta, nell'ordine in cui la pagina le scrive. */
    private static List<String> cards(String declared, PlannedSessionView... sessions) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", OGGI);
        model.put("weekPlans", List.of(new DayPlan(OGGI, List.of(sessions))));
        model.put("openDay", OGGI);
        model.put("trainingPhoto", declared);
        String plans = TemplatePages.view("fragments/week-strip :: plans", model);
        String day = TemplatePages.element(plans, "<div class=\"week-plan-day\"");
        List<String> found = new java.util.ArrayList<>();
        int from = 0;
        String marker = "<div class=\"card next-planned week-plan\"";
        for (int at = day.indexOf(marker, from); at >= 0; at = day.indexOf(marker, from)) {
            String card = TemplatePages.element(day.substring(at), marker);
            found.add(card);
            from = at + card.length();
        }
        return found;
    }

    private static String opening(String box) {
        return box.substring(0, box.indexOf('>'));
    }

    @Test
    @DisplayName("ogni disciplina ha la sua foto: corsa, nuoto, camminata, palestra")
    void everyDisciplineHasItsOwnPhoto() {
        assertThat(session(SportType.RUNNING, null).photo(null)).isEqualTo("run");
        assertThat(session(SportType.SWIMMING, null).photo("hyrox")).as("il nuoto non e' Hyrox").isEqualTo("swim");
        assertThat(session(SportType.STRENGTH, null).photo(null)).as("la forza ha la foto della palestra").isEqualTo("gym");
        assertThat(session(SportType.TRAINING, null).photo(null)).isEqualTo("gym");
        assertThat(session(SportType.STRENGTH, null).photo("hyrox")).as("Hyrox e CrossFit, se la home li passera'")
                .isEqualTo("hyrox");
        assertThat(session(SportType.STRENGTH, null).photo("crossfit")).isEqualTo("crossfit");
        assertThat(session(SportType.WALKING, null).photo(null)).as("la camminata sul tapis roulant").isEqualTo("walk");
        assertThat(session(SportType.WALKING, null).photo("hyrox")).as("la camminata non e' Hyrox").isEqualTo("walk");
    }

    @Test
    @DisplayName("piu' discipline nello stesso giorno: altrettante carte, una sopra l'altra, ognuna con la sua foto")
    void oneCardPerDiscipline() {
        List<String> cards = cards(null, session(SportType.WALKING, null), session(SportType.STRENGTH, "Forza B"));
        assertThat(cards).as("due discipline, due carte").hasSize(2);
        assertThat(opening(cards.get(0))).as("la camminata ha la sua foto, non quella della palestra").contains("data-photo=\"walk\"");
        assertThat(cards.get(0)).contains("Camminata").doesNotContain("Palestra");
        assertThat(opening(cards.get(1))).contains("data-photo=\"gym\"");
        assertThat(cards.get(1)).contains("Palestra").doesNotContain("Camminata");

        List<String> swimAndGym = cards(null, session(SportType.SWIMMING, null), session(SportType.STRENGTH, null));
        assertThat(opening(swimAndGym.get(0))).contains("data-photo=\"swim\"");
        assertThat(opening(swimAndGym.get(1))).contains("data-photo=\"gym\"");

        assertThat(cards(null)).as("un giorno vuoto ha la sua carta sola").hasSize(1);
        assertThat(cards(null).get(0)).contains("Niente in programma");
    }

    @Test
    @DisplayName("il titolo segue il tipo di seduta: Lungo, Fondo lento, Ripetute - non sempre le ripetute")
    void theTitleFollowsTheKindOfSession() {
        record Case(SessionKind kind, String expected) { }
        for (Case c : List.of(new Case(SessionKind.LONG_RUN, "Lungo"), new Case(SessionKind.EASY_RUN, "Fondo lento"),
                new Case(SessionKind.QUALITY, "Ripetute"))) {
            PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, OGGI, null, null,
                    (short) 60, null, null, "Una nota qualsiasi · con dei dettagli", PlannedStatus.PLANNED, null, null,
                    c.kind());
            String title = box(null, run);
            title = title.substring(title.indexOf("next-planned-title"), title.indexOf("</h3>"));
            assertThat(title).contains("Corsa").contains(c.expected()).doesNotContain("Una nota qualsiasi");
        }
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, OGGI, null, null,
                (short) 45, null, null, "Forza B", PlannedStatus.PLANNED, null, null, SessionKind.STRENGTH);
        String title = box(null, gym);
        assertThat(title.substring(title.indexOf("next-planned-title"), title.indexOf("</h3>")))
                .as("senza un tipo che dica di piu' il titolo e' la sola disciplina, non la nota")
                .contains("Palestra").doesNotContain("Forza B");
    }

    @Test
    @DisplayName("la carta porta data-photo, il titolo, «Dettagli» che apre la piega, e niente tessere colorate")
    void theCardIsTheCompactOne() {
        String box = box(null, session(SportType.RUNNING, "Ripetute · 4×1.000 m @ 4:38"));
        assertThat(opening(box)).contains("data-photo=\"run\"");
        assertThat(box).contains("next-planned-title")
                .containsPattern("(?s)<details class=\"next-planned-more\">\\s*<summary")
                .contains("aria-label=\"Dettagli\"").doesNotContain("next-planned-more-label");
        assertThat(box).doesNotContain("is-main").doesNotContain("orb-x");
        assertThat(opening(box(null, session(SportType.STRENGTH, "Forza B")))).contains("data-photo=\"gym\"");
        assertThat(opening(box(null, session(SportType.WALKING, null)))).contains("data-photo=\"walk\"");
        assertThat(opening(box("crossfit", session(SportType.STRENGTH, "Forza B")))).contains("data-photo=\"crossfit\"");
    }

    /**
     * Lo sport scritto dall'atleta (08/11, il motocross): la carta dice il suo nome, non «Altro sport», con la foto «Custom
     * activity» che ha mandato Luca e l'omino che corre di «Aggiungi attivita'».
     */
    @Test
    @DisplayName("«Altro» col nome: la carta dice «Motocross», con la sua foto")
    void anotherSportSaysItsName() {
        PlannedSessionView motocross = new PlannedSessionView(UUID.randomUUID(), SportType.OTHER, OGGI, null, null,
                (short) 90, null, null, null, PlannedStatus.PLANNED, null, null, null, null, null, "Motocross");
        String card = box(null, motocross);
        assertThat(opening(card)).contains("data-photo=\"other\"");
        assertThat(card.substring(card.indexOf("next-planned-title"), card.indexOf("</h3>"))).contains("Motocross")
                .doesNotContain("Altro");
        PlannedSessionView nameless = new PlannedSessionView(UUID.randomUUID(), SportType.OTHER, OGGI, null, null,
                (short) 90, null, null, null, PlannedStatus.PLANNED, null, null);
        String plain = box(null, nameless);
        assertThat(plain.substring(plain.indexOf("next-planned-title"), plain.indexOf("</h3>")))
                .as("senza nome resta lo sport").contains("Altro");
    }

    @Test
    @DisplayName("ogni foto e' il file che il foglio di stile nomina, a destra, con la maschera, scura e leggera")
    void thePhotosAreThereAndFadeIntoTheCard() throws Exception {
        String css = Files.readString(CSS_FILE).replaceAll("(?s)/\\*.*?\\*/", "");
        int rule = css.indexOf(".week-plan[data-photo]::before {");
        assertThat(rule).isPositive();
        assertThat(css.substring(rule, css.indexOf('}', rule))).contains("right: 0").contains("mask-image")
                .contains("pointer-events: none").contains("z-index: -1");
        for (String photo : List.of("run:corsa-pista-luce", "swim:nuoto-vasca", "hyrox:hyrox-muro", "crossfit:crossfit-squat",
                "gym:palestra-manubrio", "walk:camminata-tapis", "other:altro-attivita-riquadro")) {
            String key = photo.substring(0, photo.indexOf(':'));
            String file = photo.substring(photo.indexOf(':') + 1) + ".webp";
            assertThat(css).as("la regola di %s nomina il file", key)
                    .contains(":is(.week-plan, .today-slide, .post-stock)[data-photo=\"" + key + "\"]::before { background-image: url('/img/home/" + file + "');");
            Path path = Path.of("src/main/resources/static/img/home/" + file);
            assertThat(path).exists();
            assertThat(Files.size(path)).as("una foto di sfondo pesa poco").isLessThan(60_000);
        }
    }

    /**
     * La V che apre la carta sta sulla riga del nome e a 16 punti dal bordo (17 fino al 29/10, la scala degli 8), come le altre carte (Luca, 29/09: <i>«le V che
     * aprono le schede, allineate tra loro e allineate verticalmente al testo a cui fanno riferimento»</i>). Misurato nel
     * browser: il centro del segno a 1,2 punti dal centro del nome, su tutte e quattro le carte, a 390 e a 360.
     */
    @Test
    @DisplayName("la V della carta sta sulla riga del nome, a 16 punti dal bordo come quella delle schede e di «+ un'altra»")
    void theChevronIsOnTheTitleLine() throws Exception {
        String css = Files.readString(CSS_FILE).replaceAll("(?s)/\\*.*?\\*/", "");
        int rule = css.indexOf(".week-plan .next-planned-more > summary {");
        String summary = css.substring(rule, css.indexOf('}', rule));
        assertThat(summary).contains("top: 26.5px;").contains("align-items: center;").contains("padding: 0 16px 0 0;")
                .doesNotContain("bottom:");
        assertThat(css).as("«+ un'altra» a 16 anche lei")
                .contains("margin-right: 88px; padding: 0 16px 0 0; }");
    }
}
