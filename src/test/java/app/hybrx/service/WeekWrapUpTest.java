package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The homepage's invitation to plan, and the two facts it has to keep apart.
 *
 * <p>Reported by Davide on a Sunday afternoon, reading "la tua settimana è finita" about a week that
 * had a day left in it: <i>"Oggi è domenica quindi 'la tua settimana finisce stasera, vuoi
 * programmare la prossima?' E domani che è lunedì 'la tua settimana è finita, vuoi programmare la
 * nuova settimana?'"</i>. One banner, one sentence, and it was wrong about the only thing it was
 * about.
 *
 * <p>The hour is the other half and it is the half nobody would ever catch by looking: the day turns
 * at 05:00 in the athlete's own zone, so somebody on their phone at half past midnight on a Sunday
 * night is still told their week ends tonight. Running the suite at 00:30 is not a plan, so the
 * arithmetic is exercised at the hours it exists for.
 */
class WeekWrapUpTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate SUNDAY = LocalDate.of(2026, 8, 16);
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 17);

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private static LocalDate wakingDayAt(LocalDate day, int hour, int minute) {
        return AthleteClock.wakingDayAt(ZonedDateTime.of(day, LocalTime.of(hour, minute), ROME));
    }

    /**
     * Half past midnight on a Sunday night is still Sunday.
     *
     * <p>Which is the whole of Davide's "aggiornamento alle 05:00": the sentence changes when the
     * athlete wakes up, not when the date does.
     */
    @Test
    @DisplayName("the day turns at 05:00, not at midnight")
    void theDayTurnsAtFive() {
        assertThat(wakingDayAt(MONDAY, 0, 30)).as("00:30 Monday").isEqualTo(SUNDAY);
        assertThat(wakingDayAt(MONDAY, 4, 59)).as("04:59 Monday").isEqualTo(SUNDAY);
        assertThat(wakingDayAt(MONDAY, 5, 0)).as("05:00 Monday").isEqualTo(MONDAY);
        assertThat(wakingDayAt(SUNDAY, 23, 59)).as("late Sunday").isEqualTo(SUNDAY);
    }

    /**
     * And it is the athlete's own zone, which is the other thing he named.
     *
     * <p>21:00 UTC on the Sunday is 23:00 in Rome and still Sunday there; the same instant read in
     * UTC would have been Sunday too, but 23:30 UTC would already be Monday. The zone is applied
     * before the hour, so neither the date nor the boundary is ever taken from the server's clock.
     */
    @Test
    @DisplayName("the hour is read in the athlete's zone, never the server's")
    void theZoneComesFirst() {
        ZonedDateTime lateSundayUtc = ZonedDateTime.of(SUNDAY, LocalTime.of(23, 30), ZoneId.of("UTC"));

        assertThat(AthleteClock.wakingDayAt(lateSundayUtc.withZoneSameInstant(ROME)))
                .as("01:30 Monday in Rome is still their Sunday")
                .isEqualTo(SUNDAY);
    }

    /** Two days, two sentences, and Saturday says nothing because neither would be true on it. */
    @Test
    @DisplayName("Sunday and Monday get different wordings, and no other day gets one")
    void twoDaysAndTwoSentences() throws IOException {
        String service = read("src/main/java/app/hybrx/service/PlannedSessionService.java");

        assertThat(service)
                .as("the state is named, not a boolean that the page then has to interpret")
                .contains("public enum WeekWrapUp")
                .contains("ENDS_TONIGHT")
                .contains("IS_OVER");
        assertThat(service)
                .as("Sunday plans next week, Monday plans the week that has just begun")
                .contains("case SUNDAY -> {")
                .contains("toPlan = week.next();")
                .contains("case MONDAY -> {")
                .contains("toPlan = week;");
        assertThat(service)
                .as("every other day, including the Saturday, says nothing")
                .contains("return WeekWrapUp.NONE;");
        assertThat(service)
                .as("and the day it reads is the waking day, not the date")
                .contains("clock.wakingDay(userId)");
    }

    /** The wordings themselves, because the whole report was about what the sentence said. */
    @Test
    @DisplayName("Sunday says the week ends tonight; Monday says it is over")
    void theSentencesSayTheRightThing() throws IOException {
        Properties italian = new Properties();
        try (var in = Files.newInputStream(Path.of("src/main/resources/messages_it.properties"))) {
            italian.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }

        assertThat(italian.getProperty("dashboard.weekWrap.ENDS_TONIGHT"))
                .isEqualTo("La tua settimana finisce stasera. Vuoi programmare la prossima?");
        assertThat(italian.getProperty("dashboard.weekWrap.IS_OVER"))
                .isEqualTo("La tua settimana è finita. Vuoi programmare la nuova settimana?");
        assertThat(italian.getProperty("dashboard.weekWrap.action")).isNotBlank();
        assertThat(italian.getProperty("dashboard.weekOver"))
                .as("the single sentence that could not be right on both days is gone")
                .isNull();
    }

    /**
     * Nothing is drawn when there is nothing to say.
     *
     * <p>The banner has no state of its own: it disappears because the week it offers stopped being
     * empty, which means accepting a plan is what dismisses it.
     */
    @Test
    @DisplayName("the banner is silent midweek and once the week ahead has something in it")
    void itGoesQuietByItself() throws IOException {
        assertThat(read("src/main/java/app/hybrx/service/PlannedSessionService.java"))
                .contains("sessions.between(userId, toPlan.monday(), toPlan.sunday()).isEmpty()");
        /*
         * L'avviso non si disegna piu' nella pagina: entra nella pila unica in cima, insieme a
         * quelli della configurazione, perche' per poterli piegare a "+2 espandi" bisogna contarli e
         * per contarli devono stare in un posto solo. Le due regole che questo test tiene non sono
         * cambiate - silenzio su NONE, e la chiave costruita dallo stato invece che scelta a mano -
         * si sono solo spostate dove l'avviso viene deciso adesso.
         */
        assertThat(read("src/main/java/app/hybrx/controller/DashboardController.java"))
                .contains("&& wrapUp != PlannedSessionService.WeekWrapUp.NONE")
                .as("the key is built from the state, so the service decides what is said")
                .contains("\"dashboard.weekWrap.\" + wrapUp.name()");
    }
}
