package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.RaceCourse;
import app.myono.dto.AthleteEventView;
import app.myono.model.EventKind;
import app.myono.model.SportType;

/**
 * La gara della settimana ha la sua carta sulla home (Luca, 03/10, con la «10k Sestri Levante» il giorno dopo: <i>«Ho in
 * programma una gara domani, dovrebbe venirmi mostrato con card dedicata e icona della gara come viene mostrato
 * programma di lunedì»</i>; poi <i>«Card B e deve essere mostrata a partire da 7 giorni prima della gara»</i>). Prima la
 * carta «In programma» apriva il primo giorno con una seduta, e la gara - una data segnata - non c'era.
 */
class TheRaceHasItsCardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);

    private static AthleteEventView event(EventKind kind, int daysAway) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(daysAway), kind, "10k Sestri Levante", null,
                SportType.RUNNING, daysAway, null, false);
    }

    @Test
    @DisplayName("la carta c'e' da sette giorni prima fino al giorno stesso, e solo per una gara")
    void fromSevenDaysBefore() {
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.RACE, 1)))).isNotNull();
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.RACE, 0)))).as("il giorno della gara").isNotNull();
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.RACE, 7)))).as("sette giorni prima").isNotNull();
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.RACE, 8)))).as("otto giorni prima").isNull();
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.RACE, -1)))).as("passata").isNull();
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.TEST, 1)))).as("un test resta una riga").isNull();
        AthleteEventView first = event(EventKind.RACE, 2);
        assertThat(AthleteEventView.raceCardOf(List.of(event(EventKind.TEST, 1), first, event(EventKind.RACE, 5))))
                .as("la prima gara, non il primo evento").isSameAs(first);
    }

    @Test
    @DisplayName("la carta B: la casella del giorno, la bandiera, «Gara · domani», il nome, mai l'ora né la durata (29/12), «Modifica la gara»")
    void theCardSaysIt() {
        AthleteEventView race = event(EventKind.RACE, 1);
        Map<String, Object> model = new HashMap<>();
        model.put("raceCard", race);
        String card = TemplatePages.view("fragments/week-strip :: raceCard", model);

        assertThat(card).as("una gara di corsa ha la pista (03/11; dal 01/11 le medaglie per ogni gara)")
                .containsPattern("class=\"card next-planned week-plan race-card\"\\s+data-photo=\"race-run\"")
                .as("la casella del giorno davanti al nome, come la sagoma di una seduta (09/11)")
                .containsPattern("class=\"next-planned-title is-big\"><span class=\"race-card-day\" aria-hidden=\"true\"><b>4</b><span>OTT</span></span><span>Gara corsa</span></h3>")
                .contains("race-card-flag").contains(">Gara<").contains(">domani<").doesNotContain("fra 1 giorno")
                .contains("<span class=\"race-card-name\">10k Sestri Levante</span>")
                .contains("href=\"/events?edit=" + race.id() + "&amp;from=dashboard#evento\"").contains("Modifica la gara");

        assertThat(card).as("di una gara di cui non si sa altro non si scrive altro").doesNotContain("race-card-course")
                .doesNotContain("race-card-facts").doesNotContain("alle ").doesNotContain("min<");
        model.put("raceCard", new AthleteEventView(race.id(), race.eventOn(), EventKind.RACE, "Trail del Conero", null, SportType.TRAIL, 1, null, false, new RaceCourse(new java.math.BigDecimal("21.5"), 900, "Sirolo")));
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model)).as("e quello che si è detto c'è (29/12)")
                .containsPattern("(?s)class=\"race-card-course\">\\s*<span>21,5 km</span>\\s*<span>900 m di salita</span>\\s*<span class=\"race-card-place\">Sirolo</span>");

        model.put("raceCard", new AthleteEventView(race.id(), race.eventOn(), EventKind.RACE, "Gara trail", null, SportType.TRAIL, 1, null, false));
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model)).as("una gara senza nome si chiama come è, una volta (29/12)")
                .contains("<span>Gara trail</span></h3>").doesNotContain("race-card-name");

        model.put("raceCard", null);
        assertThat(TemplatePages.view("fragments/week-strip :: raceCard", model)).doesNotContain("race-card");
    }

    @Test
    @DisplayName("la home la mette sotto la prossima seduta (dal 02/11 sera)")
    void itSitsBelowThePlannedCard() throws Exception {
        // Dal 02/11 sera sotto la prossima seduta (Luca: «per secondo [...] la prossima attività di allenamento programmata
        // [...], poi sotto la gara da cui inserire i risultati se c'è e sotto ancora la prossima gara»); prima stava sopra.
        // Dal 06/12 le carte stanno sotto la settimana, in week-strip :: upNext.
        String strip = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/fragments/week-strip.html"));
        String home = strip.substring(strip.indexOf("th:fragment=\"upNext\""));
        assertThat(home.indexOf("~{fragments/week-strip :: raceCard}")).isGreaterThan(home.indexOf("~{fragments/week-strip :: today}"));
    }

    /** La foto alta quanto la carta chiusa, e non la passa (Luca, 03/10: «Se la card è più alta mostra anche la parte bassa della foto»). */
    @Test
    @DisplayName("la foto della carta della gara e' alta quanto la carta chiusa")
    void thePhotoIsAsTallAsTheCard() throws Exception {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        // Dal 03/10 la foto e' alta 125 in ogni carta, la gara compresa: una regola sola (TheFoodDetailsFoldOnTheHomeTest).
        assertThat(css).doesNotContain(".week-plan.race-card[data-photo]::before");
    }
}
