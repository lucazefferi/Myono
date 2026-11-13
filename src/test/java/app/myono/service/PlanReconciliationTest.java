package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.PlanReconciliation.Kind;
import app.myono.service.PlanReconciliation.Solution;
import app.myono.service.WeekRearranger.Session;

/**
 * Il piano lungo comanda (fase B2, seconda parte, docs/lavoro/SETTIMANA-ADATTIVA.md §3.8): il volume perso si riprende sui
 * lenti nei minuti dei loro giorni e mai nello scarico, e una seduta chiave che salta ha le sue soluzioni, nessuna che rompa
 * una regola.
 */
class PlanReconciliationTest {

    /** La settimana dal lunedì 2 novembre. */
    private static final LocalDate MON = LocalDate.of(2026, 11, 2);

    private static Session run(SessionKind kind, int day, String km, Integer minutes) {
        return new Session(UUID.randomUUID(), SportType.RUNNING, kind, MON.plusDays(day), new BigDecimal(km), true, null,
                minutes);
    }

    private static Session gym(int day) {
        return new Session(UUID.randomUUID(), SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(day), null, true, null,
                60);
    }

    private static Set<UUID> ids(Session... sessions) {
        return java.util.Arrays.stream(sessions).map(Session::id).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    @DisplayName("4 km persi: i lenti prendono al più un quinto ciascuno, al mezzo chilometro sotto, finché bastano")
    void theLostKmGoToTheEasyRuns() {
        Session tuesday = run(SessionKind.EASY_RUN, 1, "8", 48);
        Session thursday = run(SessionKind.EASY_RUN, 3, "8", 48);
        Session friday = run(SessionKind.EASY_RUN, 4, "8", 48);

        List<PlanReconciliation.Extension> extended = PlanReconciliation.recover(new BigDecimal("2"),
                List.of(tuesday, thursday, friday), ids(tuesday, thursday, friday), Map.of(), Set.of());

        assertThat(extended).extracting(e -> e.session().id(), PlanReconciliation.Extension::km)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(tuesday.id(), new BigDecimal("9.5")),
                        org.assertj.core.groups.Tuple.tuple(thursday.id(), new BigDecimal("8.5")));
        assertThat(extended.get(0).minutes()).as("i minuti in proporzione").isEqualTo(57);
    }

    @Test
    @DisplayName("non si allunga dove il giorno non ha il tempo, il giorno prima del lungo, né una seduta che non si può toccare")
    void theRulesStayKept() {
        Session tuesday = run(SessionKind.EASY_RUN, 1, "8", 48);
        Session friday = run(SessionKind.EASY_RUN, 4, "8", 48);
        Session longRun = run(SessionKind.LONG_RUN, 5, "18", 110);
        Session sunday = run(SessionKind.EASY_RUN, 6, "8", 48);
        Map<LocalDate, Integer> minutes = Map.of(MON.plusDays(1), 50);

        assertThat(PlanReconciliation.recover(new BigDecimal("4"), List.of(tuesday, friday, longRun, sunday),
                ids(tuesday, friday, longRun), minutes, Set.of()))
                .as("martedì ha 50 minuti, venerdì è la vigilia del lungo, domenica non si tocca").isEmpty();
    }

    @Test
    @DisplayName("nello scarico prima di una gara il volume perso non si riprende")
    void theTaperIsNotSpent() {
        Session tuesday = run(SessionKind.EASY_RUN, 1, "8", 48);

        assertThat(PlanReconciliation.recover(new BigDecimal("2"), List.of(tuesday), ids(tuesday), Map.of(),
                Set.of(MON.plusDays(15)))).isEmpty();
        assertThat(PlanReconciliation.recover(new BigDecimal("2"), List.of(tuesday), ids(tuesday), Map.of(),
                Set.of(MON.plusDays(30)))).hasSize(1);
    }

    @Test
    @DisplayName("il lungo che oggi salta: il giorno libero più vicino con il tempo, oggi a metà, la settimana leggera, e ripianificare")
    void theMorningSolutions() {
        Session longRun = run(SessionKind.LONG_RUN, 3, "18", 110);
        Session quality = run(SessionKind.QUALITY, 1, "8", 50);
        Map<LocalDate, Integer> minutes = new HashMap<>(Map.of(MON.plusDays(4), 60, MON.plusDays(5), 120,
                MON.plusDays(6), 0));

        List<Solution> found = PlanReconciliation.solutions(longRun, List.of(quality), minutes, MON.plusDays(4),
                MON.plusDays(6), true, true, Set.of());

        assertThat(found).extracting(Solution::kind).containsExactly(Kind.MOVE, Kind.SHORTEN, Kind.ACCEPT, Kind.REPLAN);
        assertThat(found.get(0).day()).as("venerdì ha un'ora, sabato due, domenica è riposo").isEqualTo(MON.plusDays(5));
        assertThat(found.get(0).room()).isEqualTo(120);
        assertThat(found.get(1).day()).isEqualTo(longRun.day());
        assertThat(found.get(1).km()).isEqualByComparingTo("9");
    }

    /**
     * «Due attività uguali di fila» anche il mattino (05/11, Luca: «La domanda, sì, di fila deve arrivare anche dal controllo
     * del mattino»). Il lungo di mercoledì salta; giovedì la palestra, venerdì un lento: sabato è il giorno più vicino, ed è
     * accanto alla corsa di venerdì.
     */
    @Test
    @DisplayName("il lungo che salta, con un lento venerdì: «Si può» sabato, «Mai» domenica, «Quando approvo io» tutti e due")
    void twoRunsInARowAsTheyChose() {
        Session longRun = run(SessionKind.LONG_RUN, 2, "18", 110);
        List<Session> after = List.of(gym(3), run(SessionKind.EASY_RUN, 4, "6", 40));
        LocalDate thu = MON.plusDays(3);
        LocalDate sat = MON.plusDays(5);
        LocalDate sun = MON.plusDays(6);

        List<Solution> free = PlanReconciliation.solutions(longRun, after, Map.of(), thu, sun, true, false, Set.of(),
                PlanReconciliation.Alike.FREE);
        List<Solution> apart = PlanReconciliation.solutions(longRun, after, Map.of(), thu, sun, true, false, Set.of(),
                PlanReconciliation.Alike.APART);
        List<Solution> asks = PlanReconciliation.solutions(longRun, after, Map.of(), thu, sun, true, false, Set.of(),
                PlanReconciliation.Alike.ASKS);

        assertThat(free).filteredOn(s -> s.kind() == Kind.MOVE).extracting(Solution::day).containsExactly(sat);
        assertThat(free).extracting(Solution::kind).doesNotContain(Kind.MOVE_IN_A_ROW);
        assertThat(apart).filteredOn(s -> s.kind() == Kind.MOVE).extracting(Solution::day).containsExactly(sun);
        assertThat(apart).extracting(Solution::kind).doesNotContain(Kind.MOVE_IN_A_ROW);
        assertThat(asks).extracting(Solution::kind).startsWith(Kind.MOVE, Kind.MOVE_IN_A_ROW);
        assertThat(asks.get(0).day()).isEqualTo(sun);
        assertThat(asks.get(1).day()).as("«Sì, di fila»").isEqualTo(sat);
        assertThat(asks.get(1).code()).isEqualTo("move_in_a_row");
        assertThat(PlanReconciliation.stepsOf(longRun, asks.get(1))).singleElement()
                .satisfies(step -> assertThat(step.toDay()).isEqualTo(sat.toString()));
        org.springframework.context.support.ResourceBundleMessageSource messages =
                new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        assertThat(PlanReconciliation.conflict(longRun, BigDecimal.ZERO, BigDecimal.ZERO, asks, messages,
                java.util.Locale.ITALIAN).options()).extracting(app.myono.dto.PlanConflict.Option::text)
                .startsWith("Spostarlo a domenica", "Sì, di fila: spostarlo a sabato, il giorno accanto a un’altra corsa");
    }

    @Test
    @DisplayName("una gara segnata sabato: il lungo non ci va, né intero né accorciato")
    void notOnARaceDay() {
        // Luca, 30/10: l'anteprima di «Ripianifica» proponeva «Spostarlo a domenica, che ha 2 h» con la 10k di domenica.
        Session longRun = run(SessionKind.LONG_RUN, 3, "18", 110);
        Map<LocalDate, Integer> minutes = new HashMap<>(Map.of(MON.plusDays(4), 60, MON.plusDays(5), 120,
                MON.plusDays(6), 0));

        List<Solution> found = PlanReconciliation.solutions(longRun, List.of(), minutes, MON.plusDays(4),
                MON.plusDays(6), false, false, Set.of(MON.plusDays(5)));

        assertThat(found).as("sabato è la gara: resta venerdì, un'ora, dove ci sta accorciato")
                .noneMatch(s -> MON.plusDays(5).equals(s.day()));
    }

    @Test
    @DisplayName("nessun giorno che rompa una regola: accanto alle ripetute, con un'altra seduta, senza il tempo")
    void noRuleIsBroken() {
        Session longRun = run(SessionKind.LONG_RUN, 0, "18", 110);
        Session quality = run(SessionKind.QUALITY, 3, "8", 50);
        Map<LocalDate, Integer> minutes = Map.of(MON.plusDays(1), 60, MON.plusDays(5), 90, MON.plusDays(6), 0);

        List<Solution> found = PlanReconciliation.solutions(longRun,
                List.of(quality, gym(5)), minutes, MON.plusDays(1), MON.plusDays(6), true, false, Set.of());

        assertThat(found).extracting(Solution::kind).as("martedì un'ora, mercoledì e venerdì accanto alle ripetute, "
                + "sabato c'è la palestra, domenica riposo; ripianificare non si può").doesNotContain(Kind.MOVE, Kind.REPLAN);
    }

    @Test
    @DisplayName("con il tempo dei giorni, il lungo che non sta in nessun giorno: accorciato quanto ci sta nel giorno libero con più tempo")
    void shorterWhereItFits() {
        Session longRun = run(SessionKind.LONG_RUN, 6, "18", 110);
        Map<LocalDate, Integer> minutes = Map.of(MON.plusDays(2), 60, MON.plusDays(4), 75, MON.plusDays(6), 0);

        List<Solution> found = PlanReconciliation.solutions(longRun, List.of(), minutes, MON, MON.plusDays(6), false,
                false, Set.of());

        Solution shorter = found.stream().filter(s -> s.kind() == Kind.SHORTEN).findFirst().orElseThrow();
        assertThat(shorter.day()).isEqualTo(MON.plusDays(4));
        assertThat(shorter.km()).as("18 km in 110 minuti, 75 minuti: 12,3, al mezzo chilometro sotto").isEqualByComparingTo("12");
        assertThat(PlanReconciliation.stepsOf(longRun, shorter)).extracting(WeekRearrangementService.Step::op)
                .containsExactly("MOVE", "SHORTEN");
        assertThat(PlanReconciliation.stepsOf(longRun, new Solution(Kind.ACCEPT, null, null, null, null)))
                .extracting(WeekRearrangementService.Step::op).containsExactly("DROP");
    }

    @Test
    @DisplayName("la pagina rimanda un nome dell'elenco: uno che non c'è più non vale")
    void onlyACodeFromTheList() {
        List<Solution> found = List.of(new Solution(Kind.ACCEPT, null, null, null, null));

        assertThat(PlanReconciliation.chosen(found, "accept")).isPresent();
        assertThat(PlanReconciliation.chosen(found, "move")).isEmpty();
        assertThat(PlanReconciliation.chosen(found, null)).isEmpty();
    }
}
