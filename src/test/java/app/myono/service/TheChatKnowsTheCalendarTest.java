package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.WeekAtAGlance;

/**
 * La chat sa quando è la gara e cosa c'è in programma, come i riquadri della home.
 *
 * <p><b>Il report, due schermate della stessa sera.</b> Sotto l'anello: <i>"Domani, la priorità è
 * arrivare fresco per la gara di 10 km."</i> In chat, cinque minuti dopo: <i>"Hai in programma di
 * fare un'altra corsa prima della gara di domenica?"</i> La gara era segnata a calendario per il 20
 * settembre — sette giorni dopo. Due coach, due date, la stessa ora. E poi la chat ha proposto
 * all'atleta di aggiungerla al calendario, dov'era già.
 *
 * <p><b>La causa era dove viveva il blocco.</b> Le date segnate erano un metodo privato del servizio
 * che scrive i riquadri della home, quindi le vedevano quei cinque e nessun altro coach. La chat non
 * le ha mai avute: non sapeva né quando fosse la gara né che esistesse, e ha fatto la cosa che fa un
 * coach senza calendario — ha chiesto. Lo stesso vale per il programma della settimana: senza, a
 * ogni domanda doveva indovinare cosa fosse previsto.
 *
 * <p>Adesso il testo sta in {@link MarkedDates}, che è una classe e non un metodo privato, e lo
 * leggono tutti e due. Questo test <b>rende</b> il blocco invece di leggerlo nel sorgente: una
 * chiamata che c'è ma passa una lista vuota supererebbe un controllo sul testo del file e
 * produrrebbe esattamente il prompt muto da cui siamo partiti.
 */
class TheChatKnowsTheCalendarTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Domenica 13 settembre 2026, le dieci di sera: l'ora del report. */
    private static final AthleteNow NOW =
            new AthleteNow(ROME, LocalDate.of(2026, 9, 13), LocalTime.of(22, 9));

    private final CoachPrompt prompt = new CoachPrompt();

    /** La riga che AthleteEventService scrive per una gara fra sette giorni. */
    private static final String THE_RACE =
            "- RACE (RUNNING) \"10k Manesseno\" on 2026-09-20 — UPCOMING, in 7 day(s)";

    private static WeekAtAGlance aWeek() {
        LocalDate monday = LocalDate.of(2026, 9, 7);
        List<WeekAtAGlance.Day> days = new java.util.ArrayList<>();
        days.add(new WeekAtAGlance.Day(monday,
                List.of(new WeekAtAGlance.Sport("running", false, true)),
                WeekAtAGlance.State.DONE));
        for (int i = 1; i < 6; i++) {
            days.add(new WeekAtAGlance.Day(monday.plusDays(i), List.of(),
                    WeekAtAGlance.State.REST));
        }
        days.add(new WeekAtAGlance.Day(monday.plusDays(6),
                List.of(new WeekAtAGlance.Sport("strength", false, false)),
                WeekAtAGlance.State.AHEAD));
        return new WeekAtAGlance(days);
    }

    private String chatPrompt() {
        return prompt.recentTraining(null, NOW, new MarkedDates.Window(List.of(THE_RACE), List.of(), NOW.today()), aWeek());
    }

    @Test
    @DisplayName("la data segnata arriva alla chat, con i giorni già contati")
    void theRaceReachesTheChat() {
        String block = chatPrompt();

        assertThat(block)
                .as("la riga, con il verso del tempo davanti")
                .contains("UPCOMING, in 7 day(s)")
                .contains("2026-09-20");
        assertThat(block)
                .as("e il divieto di chiamarla con una parola che non concorda col conto: è"
                        + " esattamente ciò che il coach ha fatto dicendo \"domani\"")
                .contains("is not tomorrow");
    }

    @Test
    @DisplayName("e la chat sa che è già a calendario, quindi non chiede di aggiungerla")
    void itIsAlreadyInTheirCalendar() {
        assertThat(chatPrompt())
                .as("\"chiede anche di aggiungere al calendario quando è GIÀ a calendario\"")
                .contains("Never ask them to add one that is listed above");
    }

    @Test
    @DisplayName("il programma della settimana arriva alla chat giorno per giorno")
    void thePlanReachesTheChat() {
        String block = chatPrompt();

        assertThat(block)
                .as("cosa è stato fatto e cosa no, come lo vede l'atleta sulla striscia")
                .contains("MONDAY 2026-09-07")
                .contains("-> DONE")
                .contains("planned: strength");
        assertThat(block)
                .as("e il divieto di chiedere all'atleta una cosa che ha davanti agli occhi")
                .contains("never ask the athlete");
    }

    /**
     * Senza niente segnato non si scrive niente, che è il contrario di un titolo vuoto.
     *
     * <p>Un'intestazione "LE DATE SEGNATE" senza righe sotto è un invito a inventarne una, ed è la
     * forma di difetto che questo blocco esiste per chiudere: il coach che parla di una gara letta
     * da una frase perché non ne aveva una scritta come dato.
     */
    @Test
    @DisplayName("con il calendario vuoto il blocco non compare affatto")
    void nothingMarkedSaysNothing() {
        String block = prompt.recentTraining(null, NOW, null, null);

        assertThat(block)
                .doesNotContain("THE DATES THIS ATHLETE HAS MARKED")
                .doesNotContain("THE WEEK AS PLANNED");
    }

    /**
     * E l'ora è quella dell'istante ricevuto, non quella dell'orologio della macchina che prova.
     *
     * <p>La proprietà che rende possibile tutto il resto: un prompt costruito da un valore e non da
     * venti letture dell'orologio si può interrogare a un'ora precisa. Prima, per sapere cosa diceva
     * il coach alle 22:09 di domenica, bisognava aspettare le 22:09 di domenica.
     */
    @Test
    @DisplayName("l'ora nel prompt è quella dell'istante passato, e si può scegliere")
    void theHourIsTheOneHandedIn() {
        assertThat(chatPrompt())
                .contains("local time is 22:09")
                .as("e domenica alle 22 la settimana è al suo ultimo giorno")
                .contains("THIS IS THE LAST DAY OF THE WEEK");
    }
}
