package app.hybrx.view;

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

import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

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

    private static String opening(String box) {
        return box.substring(0, box.indexOf('>'));
    }

    private static DayPlan day(SportType... sports) {
        return new DayPlan(OGGI, java.util.Arrays.stream(sports).map(sport -> session(sport, null)).toList());
    }

    @Test
    @DisplayName("la foto e' quella della prima disciplina che ne ha una: camminata e palestra, palestra; nuoto e palestra, nuoto")
    void thePhotoIsTheFirstDisciplineThatHasOne() {
        assertThat(day(SportType.RUNNING).photo(null)).isEqualTo("run");
        assertThat(day(SportType.SWIMMING).photo("hyrox")).as("il nuoto non e' Hyrox").isEqualTo("swim");
        assertThat(day(SportType.STRENGTH).photo(null)).as("la forza ha la foto della palestra").isEqualTo("gym");
        assertThat(day(SportType.TRAINING).photo(null)).isEqualTo("gym");
        assertThat(day(SportType.WALKING, SportType.STRENGTH).photo(null))
                .as("la camminata non ha la foto: si prende quella della palestra").isEqualTo("gym");
        assertThat(day(SportType.SWIMMING, SportType.STRENGTH).photo(null)).as("nuoto e palestra: nuoto").isEqualTo("swim");
        assertThat(day(SportType.STRENGTH, SportType.SWIMMING).photo(null))
                .as("l'ordine e' quello del titolo: la prima esposta").isEqualTo("gym");
        assertThat(day(SportType.RUNNING, SportType.STRENGTH).photo(null)).isEqualTo("run");
        assertThat(day(SportType.WALKING).photo(null)).as("la sola camminata non ha una foto").isNull();
        assertThat(day(SportType.STRENGTH).photo("hyrox")).as("Hyrox e CrossFit, se la home li passera'")
                .isEqualTo("hyrox");
        assertThat(day(SportType.STRENGTH).photo("crossfit")).isEqualTo("crossfit");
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
        assertThat(opening(box(null, session(SportType.WALKING, null)))).doesNotContain("data-photo");
        assertThat(opening(box("crossfit", session(SportType.STRENGTH, "Forza B")))).contains("data-photo=\"crossfit\"");
    }

    @Test
    @DisplayName("ogni foto e' il file che il foglio di stile nomina, a destra, con la maschera, scura e leggera")
    void thePhotosAreThereAndFadeIntoTheCard() throws Exception {
        String css = Files.readString(CSS_FILE).replaceAll("(?s)/\\*.*?\\*/", "");
        int rule = css.indexOf(".week-plan[data-photo]::before {");
        assertThat(rule).isPositive();
        assertThat(css.substring(rule, css.indexOf('}', rule))).contains("right: 0").contains("mask-image")
                .contains("pointer-events: none").contains("z-index: -1");
        for (String photo : List.of("run:corsa-oggi", "swim:nuoto-oggi", "hyrox:hyrox-oggi", "crossfit:crossfit-oggi",
                "gym:schede-palestra")) {
            String key = photo.substring(0, photo.indexOf(':'));
            String file = photo.substring(photo.indexOf(':') + 1) + ".webp";
            assertThat(css).as("la regola di %s nomina il file", key)
                    .contains(".week-plan[data-photo=\"" + key + "\"]::before { background-image: url('/img/home/" + file + "');");
            Path path = Path.of("src/main/resources/static/img/home/" + file);
            assertThat(path).exists();
            assertThat(Files.size(path)).as("una foto di sfondo pesa poco").isLessThan(60_000);
        }
    }
}
