package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.PlannedDay;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.CyclePhase;
import app.myono.model.HyroxStation;
import app.myono.model.RaceGoal;
import app.myono.model.SessionKind;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Su Hyrox il programma è corsa <em>e</em> palestra, e la corsa compromessa dice quale stazione.
 *
 * <p><b>Chiesto controllando:</b> <i>"Per Hyrox fa un programma misto corsa e palestra o solo
 * corsa?"</i> — ed è una domanda a cui il codice deve poter rispondere da solo, perché la risposta
 * cambia da una settimana all'altra e nessuno la va a rileggere.
 *
 * <p>La seconda metà viene dalla richiesta iniziale: <i>"campi di testo specifici per gli ostacoli o
 * le stazioni (es. Wall Balls, Sled Pull) associati alla frazione di corsa"</i>. Associati alla
 * frazione: sei ripetute da mille metri sono un allenamento di corsa, sei ripetute ognuna seguita
 * dalla sua stazione sono un allenamento di Hyrox, e senza i nomi le due sono indistinguibili.
 */
class HyroxIsRunningAndStrengthTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);
    private static final LocalDate RACE = MONDAY.plusWeeks(11).plusDays(6);

    private static List<WeekProgramme> hyrox(int days) {
        return ProgrammeWriter.write(RaceGoal.HYROX,
                Periodisation.of(RaceGoal.HYROX, MONDAY, RACE), RACE,
                new ProgrammeSetup((short) days, new BigDecimal("28"), 270, BigDecimal.ONE,
                        Set.of()));
    }

    private static List<PlannedDay> working(WeekProgramme week) {
        return week.days().stream().filter(day -> !day.isRest()).toList();
    }

    @Test
    @DisplayName("ogni settimana ha sia della corsa sia della palestra")
    void everyWeekHasBoth() {
        for (int days = 2; days <= 7; days++) {
            for (WeekProgramme week : hyrox(days)) {
                if (week.week().isRaceWeek()) {
                    continue;  // la settimana della gara e' due sgambate e il giorno
                }
                List<SessionKind> kinds = working(week).stream().map(PlannedDay::kind).toList();

                // Si corre dove il giorno porta dei chilometri: e' quello che l'atleta legge.
                assertThat(working(week))
                        .as(days + " giorni, settimana " + week.week().number() + ": si corre")
                        .anyMatch(day -> day.km() != null);
                assertThat(kinds)
                        .as(days + " giorni, settimana " + week.week().number() + ": e si spinge")
                        .anyMatch(kind -> kind == SessionKind.STRENGTH
                                || kind == SessionKind.METCON);
            }
        }
    }

    /**
     * La seduta che decide la gara. Se sparisse, resterebbe un programma di corsa con dei pesi
     * accanto — che è il modo in cui si allenano due sport invece di questo.
     */
    @Test
    @DisplayName("la corsa compromessa c'è sempre, ed è la seduta chiave")
    void compromisedRunningIsAlwaysThere() {
        for (int days = 2; days <= 7; days++) {
            for (WeekProgramme week : hyrox(days)) {
                if (week.week().isRaceWeek()) {
                    continue;
                }
                assertThat(working(week))
                        .as(days + " giorni, settimana " + week.week().number())
                        .anyMatch(day -> day.kind() == SessionKind.COMPROMISED);
            }
        }
    }

    @Test
    @DisplayName("ogni frazione ha la sua stazione, nell'ordine di gara")
    void everyRepCarriesItsStation() {
        for (WeekProgramme week : hyrox(5)) {
            var compromised = working(week).stream()
                    .filter(day -> day.kind() == SessionKind.COMPROMISED)
                    .findFirst();
            if (compromised.isEmpty()) {
                continue;
            }
            PlannedDay session = compromised.get();

            assertThat(session.hasStations()).as("settimana " + week.week().number()).isTrue();
            assertThat(session.stations())
                    .as("una per frazione, non una per seduta")
                    .hasSize(session.reps());
            assertThat(session.stations().get(0))
                    .as("dalla partenza: una seduta corta prova la prima metà di gara")
                    .isEqualTo(HyroxStation.SKI_ERG);
            assertThat(session.stations())
                    .as("nell'ordine in cui si incontrano: gli affondi col sandbag fanno un altro"
                            + " effetto se sono i settimi invece che i secondi")
                    .isSortedAccordingTo((a, b) -> Integer.compare(a.ordinal(), b.ordinal()));
        }
    }

    /** Otto frazioni e otto stazioni: a quel punto la seduta non prepara la gara, è la gara. */
    @Test
    @DisplayName("nel picco la seduta è la gara intera: otto frazioni, otto stazioni")
    void thePeakSessionIsTheRace() {
        PlannedDay peak = hyrox(5).stream()
                .filter(week -> week.week().phase() == CyclePhase.PEAK && !week.week().deload())
                .flatMap(week -> working(week).stream())
                .filter(day -> day.kind() == SessionKind.COMPROMISED)
                .findFirst().orElseThrow();

        assertThat(peak.reps()).isEqualTo(8);
        assertThat(peak.stations())
                .hasSize(8)
                .containsExactly(HyroxStation.values());
    }

    @Test
    @DisplayName("solo la corsa compromessa porta le stazioni")
    void onlyCompromisedRunningCarriesStations() {
        for (RaceGoal goal : RaceGoal.values()) {
            var programme = ProgrammeWriter.write(goal, Periodisation.of(goal, MONDAY, RACE), RACE,
                    new ProgrammeSetup((short) 5, new BigDecimal("40"), 270, BigDecimal.ONE,
                            Set.of()));
            for (WeekProgramme week : programme) {
                for (PlannedDay day : week.days()) {
                    if (day.kind() == SessionKind.COMPROMISED) {
                        continue;
                    }
                    assertThat(day.hasStations())
                            .as(goal + " " + day.kind() + ": un lungo non ha stazioni")
                            .isFalse();
                }
            }
        }
    }

    @Test
    @DisplayName("e in maratona non c'è nessuna corsa compromessa: è un'altra gara")
    void thereIsNoCompromisedRunningInAMarathon() {
        var marathon = ProgrammeWriter.write(RaceGoal.MARATHON,
                Periodisation.of(RaceGoal.MARATHON, MONDAY, RACE), RACE,
                new ProgrammeSetup((short) 5, new BigDecimal("40"), 270, BigDecimal.ONE, Set.of()));

        assertThat(marathon.stream().flatMap(week -> week.days().stream()).map(PlannedDay::kind))
                .doesNotContain(SessionKind.COMPROMISED, SessionKind.METCON);
    }

    @Test
    @DisplayName("le otto stazioni hanno un nome, nei due bundle")
    void everyStationHasAName() {
        for (var locale : List.of(java.util.Locale.ENGLISH, java.util.Locale.ITALIAN)) {
            var bundle = java.util.ResourceBundle.getBundle("messages", locale);
            for (HyroxStation station : HyroxStation.values()) {
                assertThat(bundle.getString("programme.station." + station.messageSuffix()))
                        .as(station + " in " + locale)
                        .isNotBlank();
            }
        }
    }
}
