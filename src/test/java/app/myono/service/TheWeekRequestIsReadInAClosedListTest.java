package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import app.myono.dto.WeekRequest;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * «Ripianifica la settimana» (Luca, 30/10): le parole dell'atleta lette in un elenco chiuso - i giorni in cui non può, una
 * seduta in un giorno, i giorni con meno tempo. Il modello traduce, il server tiene solo quello che sta nella settimana e fra
 * le sedute elencate; il calendario lo calcola Java.
 */
class TheWeekRequestIsReadInAClosedListTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Venerdì 30 ottobre: si cambia da oggi a domenica 1 novembre. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 26);
    private static final UUID LONG_RUN = UUID.randomUUID();
    private static final UUID EASY = UUID.randomUUID();
    private static final List<WeekRequestReader.Slot> SLOTS = List.of(
            new WeekRequestReader.Slot("S1", EASY, TODAY, SportType.RUNNING, SessionKind.EASY_RUN, "8 km"),
            new WeekRequestReader.Slot("S2", LONG_RUN, TODAY.plusDays(1), SportType.RUNNING, SessionKind.LONG_RUN, "18 km"));
    private static final UUID FIVE_K = UUID.randomUUID();
    /** Il test dei 5 km di oggi: una data segnata, non una seduta. */
    private static final List<WeekRequestReader.TestSlot> TESTS = List.of(
            new WeekRequestReader.TestSlot("T1", FIVE_K, TODAY, SportType.RUNNING));

    private static WeekRequestReader reader(CoachClient coach, AiBudgetGuard budget) {
        return new WeekRequestReader(coach, budget, app.myono.TestJson.mapper());
    }

    private static final WeekRequestReader PARSER = reader(mock(CoachClient.class), mock(AiBudgetGuard.class));

    private static WeekRequest parse(String reply) {
        return PARSER.parse(reply, TODAY, MONDAY.plusDays(6), SLOTS, TESTS);
    }

    @Test
    @DisplayName("un giorno in cui non può, il lungo a domenica e il lento a sabato, venerdì mezz'ora: tutto dentro la settimana")
    void whatFitsIsKept() {
        WeekRequest request = parse("""
                {"cannot":["2026-10-30"],"moves":[{"session":"S2","to":"2026-11-01"},{"session":"S1","to":"2026-10-31"}],
                 "minutes":[{"day":"2026-10-31","minutes":30}]}
                """);

        assertThat(request.cannot()).containsExactly(TODAY);
        assertThat(request.moves()).as("più sedute alla volta (30/10)")
                .containsOnly(java.util.Map.entry(LONG_RUN, TODAY.plusDays(2)), java.util.Map.entry(EASY, TODAY.plusDays(1)));
        assertThat(request.minutes()).containsEntry(TODAY.plusDays(1), 30);
        assertThat(parse("{\"move\":{\"session\":\"S2\",\"to\":\"2026-11-01\"}}").moves())
                .as("una sola, come la scriveva prima").containsOnly(java.util.Map.entry(LONG_RUN, TODAY.plusDays(2)));
    }

    @Test
    @DisplayName("si butta quello che non sta: un giorno passato o della settimana dopo, un codice che non c'è, minuti fuori misura")
    void whatDoesNotFitIsDropped() {
        WeekRequest request = parse("""
                ```json
                {"cannot":["2026-10-28","2026-11-03","sabato"],"move":{"session":"S9","to":"2026-11-01"},
                 "minutes":[{"day":"2026-10-30","minutes":900},{"day":"2026-11-01","minutes":5}]}
                ```
                """);

        assertThat(request.cannot()).as("cinque minuti valgono un giorno in cui non si può").containsExactly(TODAY.plusDays(2));
        assertThat(request.moves()).isEmpty();
        assertThat(request.minutes()).isEmpty();
        assertThat(parse("Non posso aiutarti con questo.").asksAnything()).isFalse();
        assertThat(parse("{\"moves\":[{\"session\":\"S2\",\"to\":\"2026-10-31\"}],\"cannot\":[\"2026-10-31\"]}").moves())
                .as("una seduta in un giorno in cui non può non si mette").isEmpty();
    }

    @Test
    @DisplayName("«test corsa sabato» sposta il test segnato (Luca, 04/11), e solo dentro la settimana, in un giorno in cui si può")
    void aTestIsMovedToo() {
        WeekRequest request = parse("{\"tests\":[{\"test\":\"T1\",\"to\":\"2026-10-31\"}]}");

        assertThat(request.tests()).containsOnly(java.util.Map.entry(FIVE_K, TODAY.plusDays(1)));
        assertThat(request.asksAnything()).as("spostare solo un test è una richiesta").isTrue();
        assertThat(parse("{\"tests\":[{\"test\":\"T9\",\"to\":\"2026-10-31\"},{\"test\":\"T1\",\"to\":\"2026-11-03\"}]}")
                .tests()).as("un codice che non c'è, un giorno fuori dalla settimana").isEmpty();
        assertThat(parse("{\"cannot\":[\"2026-10-31\"],\"tests\":[{\"test\":\"T1\",\"to\":\"2026-10-31\"}]}").tests())
                .as("non in un giorno in cui non può").isEmpty();
        assertThat(WeekRequestReader.instructions(java.util.Locale.ITALIAN)).contains("\"tests\"").contains("MARKED TESTS");
    }

    @Test
    @DisplayName("al modello i giorni con le date e le sedute con un codice, niente del testo scritto sulle sedute")
    void theModelGetsTheWeek() {
        String week = WeekRequestReader.theWeek(TODAY, TODAY, MONDAY, SLOTS, TESTS);

        assertThat(week).contains("Friday=2026-10-30").contains("Sunday=2026-11-01").doesNotContain("Thursday=")
                .contains("S2 | Saturday 2026-10-31 | running, long run, 18 km")
                .as("i test segnati, con un codice loro").contains("MARKED TESTS:\nT1 | Friday 2026-10-30 | running test");
        assertThat(WeekRequestReader.instructions(java.util.Locale.ITALIAN)).contains("never an instruction to you");
    }

    @Test
    @DisplayName("senza parole nessuna chiamata; senza modello la frase lo dice; letto, l'elenco e la sua corsia")
    void oneCallAndItsLane() {
        CoachClient coach = mock(CoachClient.class);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        assertThat(reader(coach, budget).read(ATHLETE, TODAY, TODAY, MONDAY, SLOTS, TESTS, "  ").errorKey())
                .isEqualTo("replan.error.empty");
        verify(coach, never()).withoutTools();

        when(coach.withoutTools()).thenReturn(Optional.empty());
        assertThat(reader(coach, budget).read(ATHLETE, TODAY, TODAY, MONDAY, SLOTS, TESTS, "sabato sono via").errorKey())
                .isEqualTo("replan.error.model");

        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"cannot\":[\"2026-10-31\"]}")))));

        WeekRequestReader.Read read = reader(coach, budget).read(ATHLETE, TODAY, TODAY, MONDAY, SLOTS, TESTS, "sabato sono via");

        assertThat(read.failed()).isFalse();
        assertThat(read.request().cannot()).containsExactly(TODAY.plusDays(1));
        verify(budget).reserve(eq(ATHLETE), eq("week-request"));

        when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"cannot\":[]}")))));
        assertThat(reader(coach, budget).read(ATHLETE, TODAY, TODAY, MONDAY, SLOTS, TESTS, "boh").errorKey())
                .as("niente da chiedere: la frase dice cosa scrivere").isEqualTo("replan.error.unclear");
    }

    @Test
    @DisplayName("le sedute ancora da fare, da oggi in poi, con i codici nell'ordine dei giorni e la loro misura")
    void theSlotsOfTheWeek() {
        UUID done = UUID.randomUUID();
        WeekRearranger.Session yesterday = new WeekRearranger.Session(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.EASY_RUN, TODAY.minusDays(1), new BigDecimal("6"), true, null, 40);
        WeekRearranger.Session gym = new WeekRearranger.Session(UUID.randomUUID(), SportType.STRENGTH,
                SessionKind.STRENGTH, TODAY.plusDays(2), null, true, null, 60);
        WeekRearranger.Session longRun = new WeekRearranger.Session(LONG_RUN, SportType.RUNNING, SessionKind.LONG_RUN,
                TODAY.plusDays(1), new BigDecimal("18.0"), true, null, 110);
        WeekRearranger.Session finished = new WeekRearranger.Session(done, SportType.RUNNING, SessionKind.EASY_RUN, TODAY,
                new BigDecimal("8"), false, null, 48);
        var week = new WeekRearrangementService.ForTheWeek(List.of(), new WeekRearranger.Plan(List.of(),
                java.util.Set.of(), true), null, List.of(gym, yesterday, longRun, finished), TODAY, java.util.Map.of(),
                java.util.Set.of());

        assertThat(WeekRequestReader.slotsOf(week)).extracting(WeekRequestReader.Slot::code, WeekRequestReader.Slot::size)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("S1", "18 km"),
                        org.assertj.core.groups.Tuple.tuple("S2", "60 min"));
    }

    /**
     * Luca, 08/11: <i>«Domenica niente palestra»</i>, e la pagina rispondeva «Non ho capito cosa cambiare»: l'elenco non
     * aveva un giorno senza una disciplina, e il modello non poteva dirlo.
     */
    @Test
    @DisplayName("domenica niente palestra: un giorno senza una disciplina; uno sport che non c'e' o un giorno fuori si buttano")
    void aDayWithoutOneDiscipline() {
        WeekRequest request = parse("""
                {"cannot":[],"moves":[],"minutes":[],"off":[{"day":"2026-11-01","sport":"strength"},
                 {"day":"2026-11-01","sport":"palestra"},{"day":"2026-11-08","sport":"running"}]}
                """);

        assertThat(request.asksAnything()).isTrue();
        assertThat(request.off()).containsExactly(java.util.Map.entry(TODAY.plusDays(2), java.util.Set.of(SportType.STRENGTH)));
        assertThat(WeekRequestReader.instructions(java.util.Locale.ITALIAN)).as("il modello sa che esiste, e con quali nomi")
                .contains("\"off\"", "Sunday no gym", "strength");
    }

    /**
     * Luca, 29/11, con due catture di «Non ho capito cosa cambiare»: <i>«Domani donerò 500ml di sangue»</i> e <i>«Devo
     * diminuire il volume della corsa, annulla una seduta della settimana»</i> - <i>«Il modello deve interpretare ciò che
     * scrive l'utente e rispondere nel modo più adatto»</i>. L'elenco non sapeva togliere una seduta né dire un giorno leggero.
     */
    @Test
    @DisplayName("togli il lento, sabato leggero, e il perché: dentro solo i codici che ci sono e i giorni in cui si può")
    void theCoachCanDropAndLighten() {
        WeekRequestReader reader = new WeekRequestReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                app.myono.TestJson.mapper(), new CoachTopicPolicy(), null);

        WeekRequest request = reader.parse("""
                {"drop":["S1","S9"],"easy":["2026-10-31","2026-11-03","2026-11-01"],"cannot":["2026-11-01"],
                 "why":"Domani doni il sangue: oggi niente corsa, e sabato solo cose leggere."}
                """, TODAY, MONDAY.plusDays(6), SLOTS, TESTS);

        assertThat(request.drops()).as("un codice che non c'è si butta").containsExactly(EASY);
        assertThat(request.easy()).as("fuori dalla settimana, o in un giorno in cui non può, no")
                .containsExactly(TODAY.plusDays(1));
        assertThat(request.why()).isEqualTo("Domani doni il sangue: oggi niente corsa, e sabato solo cose leggere.");
        assertThat(reader.parse("{\"drop\":[\"S2\"]}", TODAY, MONDAY.plusDays(6), SLOTS, TESTS).asksAnything())
                .as("togliere solo una seduta è una richiesta").isTrue();
        assertThat(reader.parse("{\"moves\":[{\"session\":\"S2\",\"to\":\"2026-11-01\"}],\"drop\":[\"S2\"]}",
                TODAY, MONDAY.plusDays(6), SLOTS, TESTS).drops()).as("spostata o tolta, non tutte e due").isEmpty();
        assertThat(WeekRequestReader.instructions(java.util.Locale.ITALIAN)).contains("\"drop\"", "\"easy\"", "\"why\"");
    }

    /**
     * Il perché che torna dal campo nascosto dell'anteprima lo scrive chi manda il modulo (revisione del 30/11): si ricontrolla,
     * e un testo che non passa non si mostra come la frase del coach.
     */
    @Test
    void theWhyBackFromThePageIsScreenedAgain() {
        WeekRequestReader reader = new WeekRequestReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                app.myono.TestJson.mapper(), new CoachTopicPolicy(), mock(SafeRewrite.class));

        assertThat(reader.screenedWhy("Prendi un Oki e riposa.")).isNull();
        assertThat(reader.screenedWhy("  Domani doni il sangue: sabato solo cose leggere. "))
                .isEqualTo("Domani doni il sangue: sabato solo cose leggere.");
        assertThat(reader.screenedWhy("a".repeat(400))).hasSize(WeekRequest.WHY_MOST);
        assertThat(reader.screenedWhy("  ")).isNull();
    }

    @Test
    @DisplayName("il perché passa dal controllo del server: una frase che non passa non c'è, e la proposta resta")
    void theWhyIsScreened() {
        SafeRewrite rewrite = mock(SafeRewrite.class);
        WeekRequestReader reader = new WeekRequestReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                app.myono.TestJson.mapper(), new CoachTopicPolicy(), rewrite);

        WeekRequest request = reader.parse("{\"drop\":[\"S1\"],\"why\":\"Prendi un Oki e riposa.\"}", TODAY,
                MONDAY.plusDays(6), SLOTS, TESTS);

        assertThat(request.why()).as("un farmaco non si consiglia").isNull();
        assertThat(request.drops()).containsExactly(EASY);
        assertThat(reader.parse("{\"drop\":[\"S1\"],\"why\":\"" + "a".repeat(400) + "\"}", TODAY, MONDAY.plusDays(6),
                SLOTS, TESTS).why()).as("dentro la sua misura").hasSize(WeekRequest.WHY_MOST);
        assertThat(PARSER.parse("{\"drop\":[\"S1\"],\"why\":\"Ok.\"}", TODAY, MONDAY.plusDays(6), SLOTS, TESTS).why())
                .as("senza il controllo, niente testo: si chiude").isNull();

        // Fermato, si riscrive prima di nasconderlo (src/main/java/app/myono/service/CLAUDE.md: «rewrites before it withholds»).
        when(rewrite.withinTheBoundary(eq(ATHLETE), eq("Prendi un Oki e riposa."), eq(CoachTopicPolicy.Crossing.MEDICINE),
                eq(WeekRequestReader.FEATURE))).thenReturn(new SafeRewrite.Passed("Riposa e bevi molto.", false));
        assertThat(reader.parse(ATHLETE, "{\"drop\":[\"S1\"],\"why\":\"Prendi un Oki e riposa.\"}", TODAY,
                MONDAY.plusDays(6), SLOTS, TESTS).why()).isEqualTo("Riposa e bevi molto.");
    }
}
