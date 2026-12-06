package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WeekRequest;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * «Lunedì corsa» in «Riorganizza la settimana» (06/12, Luca con la cattura): l'atleta aveva scritto lunedì, mercoledì e venerdì
 * corsa, martedì e giovedì palestra, domenica riposo, e la proposta spostava la sola corsa da venerdì a lunedì, con un «Perché»
 * che diceva di aver tolto delle sedute. Il vocabolario non sapeva dire «questa disciplina in questo giorno», e il modello
 * l'aveva scritto come «off» - niente palestra lunedì, niente corsa martedì -, cioè al contrario. Ora si dice «want», e la
 * seduta da metterci la sceglie Java: quella già lì, se c'è, o la più vicina della stessa disciplina; quando non ce n'è una,
 * la richiesta lo porta, e l'anteprima lo dice.
 */
class AWantedDisciplineIsPinnedTest {

    /** Lunedì 7 dicembre: si cambia da oggi a domenica 13. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final UUID GYM_TUE = UUID.randomUUID();
    private static final UUID GYM_THU = UUID.randomUUID();
    private static final UUID RUN_FRI = UUID.randomUUID();
    private static final UUID GYM_SAT = UUID.randomUUID();
    /** La settimana della cattura: palestra martedì, giovedì e sabato, il lungo di 9 km venerdì. */
    private static final List<WeekRequestReader.Slot> SLOTS = List.of(
            new WeekRequestReader.Slot("S1", GYM_TUE, MONDAY.plusDays(1), SportType.STRENGTH, null, "60 min"),
            new WeekRequestReader.Slot("S2", GYM_THU, MONDAY.plusDays(3), SportType.STRENGTH, null, "60 min"),
            new WeekRequestReader.Slot("S3", RUN_FRI, MONDAY.plusDays(4), SportType.RUNNING, SessionKind.LONG_RUN, "9 km"),
            new WeekRequestReader.Slot("S4", GYM_SAT, MONDAY.plusDays(5), SportType.STRENGTH, null, "60 min"));

    private static final WeekRequestReader PARSER = new WeekRequestReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
            app.myono.TestJson.mapper());

    private static WeekRequest parse(String reply, List<WeekRequestReader.Slot> slots) {
        return PARSER.parse(reply, MONDAY, MONDAY.plusDays(6), slots, List.of());
    }

    @Test
    @DisplayName("la richiesta della cattura: le sedute già al loro giorno restano, e le due corse che mancano si dicono")
    void theRequestOfTheScreenshot() {
        WeekRequest request = parse("""
                {"want":[{"day":"2026-12-07","sport":"running"},{"day":"2026-12-09","sport":"running"},
                 {"day":"2026-12-11","sport":"running"},{"day":"2026-12-08","sport":"strength"},
                 {"day":"2026-12-10","sport":"strength"}],"cannot":["2026-12-13"]}
                """, SLOTS);

        assertThat(request.moves()).as("ognuna dove l'atleta la vuole, cioè dov'è già: la corsa resta venerdì")
                .containsOnly(Map.entry(GYM_TUE, MONDAY.plusDays(1)), Map.entry(GYM_THU, MONDAY.plusDays(3)),
                        Map.entry(RUN_FRI, MONDAY.plusDays(4)));
        assertThat(request.off()).as("niente «off»: è il contrario di quello che ha chiesto").isEmpty();
        assertThat(request.missing()).as("una corsa sola in settimana: lunedì e mercoledì non hanno una corsa da metterci")
                .containsExactly(new WeekRequest.Missing(MONDAY, SportType.RUNNING),
                        new WeekRequest.Missing(MONDAY.plusDays(2), SportType.RUNNING));
        assertThat(request.cannot()).containsExactly(MONDAY.plusDays(6));
    }

    @Test
    @DisplayName("una disciplina voluta in un giorno vuoto prende la seduta più vicina che non è già dove la vuole")
    void theNearestSessionMoves() {
        UUID runThu = UUID.randomUUID();
        UUID runSat = UUID.randomUUID();
        List<WeekRequestReader.Slot> slots = List.of(
                new WeekRequestReader.Slot("S1", runThu, MONDAY.plusDays(3), SportType.RUNNING, SessionKind.EASY_RUN, "8 km"),
                new WeekRequestReader.Slot("S2", runSat, MONDAY.plusDays(5), SportType.RUNNING, SessionKind.LONG_RUN, "16 km"));

        assertThat(parse("{\"want\":[{\"day\":\"2026-12-09\",\"sport\":\"running\"}]}", slots).moves())
                .as("mercoledì: giovedì è a un giorno, sabato a tre").containsOnly(Map.entry(runThu, MONDAY.plusDays(2)));
        assertThat(parse("{\"want\":[{\"day\":\"2026-12-09\",\"sport\":\"running\"},{\"day\":\"2026-12-10\","
                + "\"sport\":\"running\"}]}", slots).moves())
                .as("giovedì è voluto anche lui: la sua corsa resta, e a mercoledì va quella di sabato")
                .containsOnly(Map.entry(runThu, MONDAY.plusDays(3)), Map.entry(runSat, MONDAY.plusDays(2)));
        assertThat(parse("{\"moves\":[{\"session\":\"S2\",\"to\":\"2026-12-09\"}],"
                + "\"want\":[{\"day\":\"2026-12-09\",\"sport\":\"running\"}]}", slots).moves())
                .as("una seduta che il modello ha già messo lì conta").containsOnly(Map.entry(runSat, MONDAY.plusDays(2)));
    }

    @Test
    @DisplayName("si butta quello che non sta: un giorno in cui non può, fuori dalla settimana, uno sport che non c'è")
    void whatDoesNotFitIsDropped() {
        WeekRequest request = parse("""
                {"want":[{"day":"2026-12-13","sport":"running"},{"day":"2026-12-20","sport":"running"},
                 {"day":"2026-12-07","sport":"palestra"}],"cannot":["2026-12-13"]}
                """, SLOTS);

        assertThat(request.moves()).isEmpty();
        assertThat(request.missing()).isEmpty();
        assertThat(parse("{\"want\":[{\"day\":\"2026-12-07\",\"sport\":\"swimming\"}]}", SLOTS).asksAnything())
                .as("una disciplina voluta che non c'è è comunque una richiesta: l'anteprima dice che manca").isTrue();
    }

    @Test
    @DisplayName("il modello sa dire «want», e che «lunedì palestra» non è un «off»; il perché non racconta i cambi")
    void theModelKnowsTheWord() {
        String instructions = WeekRequestReader.instructions(java.util.Locale.ITALIAN);
        assertThat(instructions).contains("\"want\"", "\"Monday gym\" is a want", "never an off");
        assertThat(instructions).as("il perché dice la ragione: i cambi li mostra l'anteprima, calcolati da Java")
                .contains("never what moved");
    }
}
