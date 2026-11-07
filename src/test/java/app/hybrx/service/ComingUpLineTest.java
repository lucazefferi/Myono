package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.ComingUp;
import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.ResultPrompt;
import app.hybrx.model.EventKind;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * La riga sotto «In programma» (Luca, 02/11, mock B: «Oggi la corsa · la gara fra 3 giorni»), con i pacchetti veri: le
 * regole scritte nel javadoc di {@link ComingUpLine}, caso per caso, in italiano e in inglese. E i fatti che la decidono,
 * dagli stessi valori delle carte ({@link ComingUp#of}): la testata c'e' solo quando sotto c'e' una carta.
 */
class ComingUpLineTest {

    /** Lunedi' 2 novembre 2026. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 2);

    private final ComingUpLine line = new ComingUpLine(messages());

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static AthleteEventView raceIn(long days) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(days), EventKind.RACE, "Mezza di Genova", null,
                SportType.RUNNING, days, null, null, null, false);
    }

    private static ComingUp up(boolean checkUp, int results, AthleteEventView race, long inDays, String... sports) {
        LocalDate day = sports.length == 0 ? null : TODAY.plusDays(inDays);
        return new ComingUp(TODAY, checkUp, results, race, day, sports.length > 0, List.of(sports));
    }

    private String it(ComingUp up) {
        return line.of(up, Locale.ITALIAN);
    }

    @Test
    @DisplayName("niente sotto, niente testata: la riga e' nulla")
    void nothingBelow() {
        assertThat(it(up(false, 0, null, 0))).isNull();
    }

    @Test
    @DisplayName("il mock: oggi la corsa e la gara fra tre giorni, con check-up e risultato dietro i due pezzi")
    void theMock() {
        assertThat(it(up(true, 1, raceIn(3), 0, "running"))).isEqualTo("Oggi la corsa · la gara fra 3 giorni");
    }

    @Test
    @DisplayName("quando: oggi, domani, il nome del giorno fino a sei giorni, poi fra N giorni")
    void when() {
        assertThat(it(up(false, 0, null, 1, "strength"))).isEqualTo("Domani la palestra");
        assertThat(it(up(false, 0, null, 3, "swimming"))).isEqualTo("Giovedì il nuoto");
        assertThat(it(up(false, 0, null, 6, "running"))).isEqualTo("Domenica la corsa");
        assertThat(it(up(false, 0, null, 9, "hyrox"))).isEqualTo("Fra 9 giorni l'Hyrox");
    }

    @Test
    @DisplayName("cosa: una col suo articolo, due diverse unite da «e», altrimenti il numero")
    void what() {
        assertThat(it(up(false, 0, null, 0, "running", "strength"))).isEqualTo("Oggi la corsa e la palestra");
        assertThat(it(up(false, 0, null, 0, "running", "running"))).isEqualTo("Oggi 2 sedute");
        assertThat(it(up(false, 0, null, 0, "running", "strength", "swimming"))).isEqualTo("Oggi 3 sedute");
    }

    @Test
    @DisplayName("la gara di oggi viene prima, e le sedute di oggi non si nominano")
    void raceToday() {
        assertThat(it(up(true, 0, raceIn(0), 0, "running"))).isEqualTo("Oggi la gara · il check-up da fare");
        assertThat(it(up(false, 0, raceIn(0), 1, "walking"))).isEqualTo("Oggi la gara · domani la camminata");
    }

    /** Il test come la gara (03/11): la sua carta c'è, e la riga lo dice. */
    @Test
    @DisplayName("il test: «Oggi il test», o «il test giovedì», e la testata c'è anche con il test solo")
    void theTest() {
        AthleteEventView today = new AthleteEventView(UUID.randomUUID(), TODAY, EventKind.TEST, "Test dei 5 km", null,
                SportType.RUNNING, 0, null, null, null, false);
        AthleteEventView thursday = new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(3), EventKind.TEST,
                "Test dei 5 km", null, SportType.RUNNING, 3, null, null, null, false);
        assertThat(it(new ComingUp(TODAY, false, 0, raceIn(2), null, false, List.of(), today)))
                .isEqualTo("Oggi il test · la gara fra 2 giorni");
        assertThat(it(new ComingUp(TODAY, false, 0, null, null, false, List.of(), thursday))).isEqualTo("Il test giovedì");
        assertThat(it(new ComingUp(TODAY, false, 0, null, TODAY, true, List.of("strength"), today)))
                .as("«oggi» una volta sola").isEqualTo("Oggi il test · la palestra");
    }

    /**
     * Due test nella settimana (06/11, Luca: «Test di corsa domani sta nella settimana rapida ma non nelle card delle prossime
     * sedute, perché? Risolvere»): il test di forza oggi e quello di corsa domani. Ogni test ha la sua carta, e la riga li dice.
     */
    @Test
    @DisplayName("due test vicini: «Oggi il test · il test domani»")
    void twoTests() {
        AthleteEventView today = new AthleteEventView(UUID.randomUUID(), TODAY, EventKind.TEST, "Test di forza", null,
                SportType.STRENGTH, 0, null, null, null, false);
        AthleteEventView tomorrow = new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(1), EventKind.TEST,
                "Test dei 5 km", null, SportType.RUNNING, 1, null, null, null, false);
        assertThat(it(new ComingUp(TODAY, false, 0, null, TODAY.plusDays(3), true, List.of("running"), today,
                List.of(tomorrow)))).isEqualTo("Oggi il test · il test domani");
        assertThat(AthleteEventView.testCardsOf(List.of(today, tomorrow))).containsExactly(today, tomorrow);
    }

    /**
     * I test valgono come un allenamento (Luca, 07/11: «Se oggi c'è un test, mi dice oggi c'è il test, prossima seduta, o
     * l'allenamento che c'è dopo, o l'eventuale test che c'è dopo»): in cima la cosa più vicina, sotto la cosa dopo, e basta.
     */
    @Test
    @DisplayName("la fila: il test di oggi, poi la seduta o il test che viene dopo, e niente altro")
    void testsAreSessionsInTheQueue() {
        AthleteEventView today = new AthleteEventView(UUID.randomUUID(), TODAY, EventKind.TEST, "Test dei 5 km", null,
                SportType.RUNNING, 0, null, null, null, false);
        AthleteEventView inThree = new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(3), EventKind.TEST,
                "Test dei 5 km", null, SportType.RUNNING, 3, null, null, null, false);
        AthleteEventView inFive = new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(5), EventKind.TEST,
                "Test di forza", null, SportType.STRENGTH, 5, null, null, null, false);
        LocalDate gym = TODAY.plusDays(2);
        LocalDate run = TODAY.plusDays(4);
        List<DayPlan> days = List.of(new DayPlan(gym, List.of(session(gym, SportType.STRENGTH, PlannedStatus.PLANNED))),
                new DayPlan(run, List.of(session(run, SportType.RUNNING, PlannedStatus.PLANNED))));

        ComingUp.Order order = ComingUp.order(List.of(inFive, today, inThree), days, gym);
        assertThat(order.leadTest()).isEqualTo(today);
        assertThat(order.leadDay()).isNull();
        assertThat(order.nextDay()).as("la palestra fra due giorni viene prima del test fra tre").isEqualTo(gym);
        assertThat(order.nextTest()).isNull();
        assertThat(order.tests()).as("gli altri test non hanno una carta").containsExactly(today);

        ComingUp.Order fromTheGym = ComingUp.order(List.of(inThree, inFive), days, gym);
        assertThat(fromTheGym.leadDay()).isEqualTo(gym);
        assertThat(fromTheGym.nextTest()).as("dopo la palestra, il test").isEqualTo(inThree);
        assertThat(fromTheGym.nextDay()).isNull();

        ComingUp.Order sameDay = ComingUp.order(List.of(inThree), List.of(new DayPlan(inThree.eventOn(),
                List.of(session(inThree.eventOn(), SportType.STRENGTH, PlannedStatus.PLANNED)))), inThree.eventOn());
        assertThat(sameDay.leadTest()).isEqualTo(inThree);
        assertThat(sameDay.leadDay()).as("lo stesso giorno, in cima tutti e due").isEqualTo(inThree.eventOn());
    }

    @Test
    @DisplayName("la gara domani, i risultati contati, il check-up: al piu' due pezzi, nell'ordine")
    void theRest() {
        assertThat(it(up(false, 0, raceIn(1), 0))).isEqualTo("La gara domani");
        assertThat(it(up(true, 2, null, 0))).isEqualTo("2 risultati da scrivere · il check-up da fare");
        assertThat(it(up(true, 1, null, 0))).isEqualTo("Il risultato da scrivere · il check-up da fare");
        assertThat(it(up(true, 0, null, 0))).isEqualTo("Il check-up da fare");
    }

    @Test
    @DisplayName("in inglese, con il suo ordine delle parole")
    void inEnglish() {
        assertThat(line.of(up(true, 0, raceIn(3), 0, "running"), Locale.ENGLISH)).isEqualTo("A run today · the race in 3 days");
        assertThat(line.of(up(false, 1, null, 1, "strength", "swimming"), Locale.ENGLISH))
                .isEqualTo("The gym and a swim tomorrow · a result to write");
    }

    @Test
    @DisplayName("ogni disciplina ha il suo articolo nelle due lingue")
    void everySport() {
        for (SportType sport : SportType.values()) {
            String key = sport.name().toLowerCase(Locale.ROOT);
            assertThat(it(up(false, 0, null, 0, key))).as(key).startsWith("Oggi ").doesNotContain("home.comingUp");
            assertThat(line.of(up(false, 0, null, 0, key), Locale.ENGLISH)).as(key).endsWith(" today");
        }
    }

    private static PlannedSessionView session(LocalDate day, SportType sport, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, null, null, null, null, null, null, status, null,
                null);
    }

    @Test
    @DisplayName("i fatti dalle carte: il giorno aperto nella finestra, senza le sedute fatte; senza carte niente testata")
    void theFactsAreTheCards() {
        LocalDate tomorrow = TODAY.plusDays(1);
        List<DayPlan> window = List.of(new DayPlan(TODAY, List.of(session(TODAY, SportType.RUNNING, PlannedStatus.DONE))),
                new DayPlan(tomorrow, List.of(session(tomorrow, SportType.RUNNING, PlannedStatus.DONE),
                        session(tomorrow, SportType.STRENGTH, PlannedStatus.PLANNED))));

        ComingUp facts = ComingUp.of(TODAY, false, List.of(), null, tomorrow, window);
        assertThat(facts.shows()).isTrue();
        assertThat(facts.sports()).containsExactly("strength");
        assertThat(it(facts)).isEqualTo("Domani la palestra");

        assertThat(ComingUp.of(TODAY, false, List.of(), null, TODAY, window).shows())
                .as("un giorno con le sole sedute fatte non ha carte in alto").isFalse();
        assertThat(ComingUp.of(TODAY, false, List.of(), null, TODAY.plusDays(40), window).shows())
                .as("un giorno fuori dalla finestra non ha carte").isFalse();
        assertThat(ComingUp.of(TODAY, false, List.of(new ResultPrompt(UUID.randomUUID(), "10k")), null, null, window)
                .shows()).as("un risultato da scrivere e' una carta").isTrue();
        assertThat(ComingUp.of(TODAY, false, null, null, null, null).shows()).isFalse();
    }
}
