package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.BodyArea;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PainReportRepository.PainReport;
import app.myono.repository.PlannedSessionEaseRepository;
import app.myono.service.WeekAdaptation.Action;
import app.myono.service.WeekAdaptation.Decision;
import app.myono.service.WeekAdaptation.Worked;

/**
 * La stanchezza di una zona vale come un dolore (fase B, docs/lavoro/SETTIMANA-ADATTIVA.md §3.2): la tabella di Luca del
 * 29/10, una riga per prova, e quello che resta fuori apposta.
 */
class WeekAdaptationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);
    private static final Worked QUADS_YESTERDAY = new Worked(Set.of(BodyArea.QUADS), Set.of());
    private static final Worked QUADS_DAY_BEFORE = new Worked(Set.of(), Set.of(BodyArea.QUADS));

    private static PainAdaptation.Planned run(LocalDate day, String km, int minutes) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, SessionKind.EASY_RUN, day,
                new BigDecimal(km), (short) minutes, null);
    }

    private static List<Decision> today(int condition, Worked worked, PainAdaptation.Planned... sessions) {
        return WeekAdaptation.today(TODAY, condition, worked, List.of(), List.of(sessions), Map.of());
    }

    @Test
    @DisplayName("quadricipiti allenati ieri e condizione 34: la corsa di oggi salta")
    void yesterdayAndVeryLowSkips() {
        assertThat(today(34, QUADS_YESTERDAY, run(TODAY, "8", 50))).singleElement().satisfies(d -> {
            assertThat(d.action()).isEqualTo(Action.SKIP);
            assertThat(d.step().op()).isEqualTo("DROP");
            assertThat(d.intensity()).isEqualTo(6);
            assertThat(d.zones()).contains(BodyArea.QUADS);
        });
    }

    @Test
    @DisplayName("ieri e condizione 42: il 20% in meno, 8 km diventano 6 (in giù al mezzo chilometro, come per un dolore)")
    void yesterdayAndLowEases() {
        assertThat(today(42, QUADS_YESTERDAY, run(TODAY, "8", 50))).singleElement().satisfies(d -> {
            assertThat(d.action()).isEqualTo(Action.EASE);
            assertThat(d.step().op()).isEqualTo("SHORTEN");
            assertThat(d.step().km()).isEqualByComparingTo("6");
            assertThat(d.intensity()).isEqualTo(5);
        });
    }

    @Test
    @DisplayName("ieri e condizione 70: niente, vale un dolore da 2 (fino al 02/12 era 5, e il 20% in meno)")
    void yesterdayAndHighLeavesItBe() {
        assertThat(today(70, QUADS_YESTERDAY, run(TODAY, "8", 50))).isEmpty();
    }

    @Test
    @DisplayName("l'altro ieri e condizione 45: il 20% in meno; l'altro ieri e 70: niente")
    void theDayBeforeDependsOnTheCondition() {
        assertThat(today(45, QUADS_DAY_BEFORE, run(TODAY, "8", 50))).singleElement()
                .satisfies(d -> assertThat(d.action()).isEqualTo(Action.EASE));
        assertThat(today(70, QUADS_DAY_BEFORE, run(TODAY, "8", 50))).isEmpty();
    }

    /**
     * I DOMS del check-up pesano con il loro numero anche con l'anello alto (Luca, 02/12: «io posso avere condizione alta ma
     * comunque dolore muscolare»): fino al 02/12 stavano fra i muscoli di ieri, e con la tabella invertita un anello a 91 li
     * avrebbe portati a 2.
     */
    @Test
    @DisplayName("anello a 91 e DOMS alle gambe da 4: la corsa di oggi è il 20% più corta, e la carta dice il DOMS")
    void sorenessWeighsWithAHighCondition() {
        Worked sore = new Worked(Set.of(), Set.of(), Map.of(BodyArea.QUADS, 4));
        assertThat(today(91, sore, run(TODAY, "8", 50))).singleElement().satisfies(d -> {
            assertThat(d.action()).isEqualTo(Action.EASE);
            assertThat(d.intensity()).isEqualTo(4);
            assertThat(d.fromSoreness()).isTrue();
            assertThat(d.fromPain()).isFalse();
        });
    }

    @Test
    @DisplayName("a pari numero fra un DOMS e una zona allenata ieri la carta dice «allenate ieri», in ogni ordine")
    void aTieIsSaidAsYesterday() {
        // Revisione del 02/12: il segno «indolenzite» seguiva l'ordine delle zone.
        Worked quadsSore = new Worked(Set.of(BodyArea.CALF), Set.of(), Map.of(BodyArea.QUADS, 5));
        Worked calvesSore = new Worked(Set.of(BodyArea.QUADS), Set.of(), Map.of(BodyArea.CALF, 5));
        for (Worked worked : List.of(quadsSore, calvesSore)) {
            assertThat(today(40, worked, run(TODAY, "8", 50))).singleElement().satisfies(d -> {
                assertThat(d.intensity()).isEqualTo(5);
                assertThat(d.zones()).contains(BodyArea.QUADS, BodyArea.CALF);
                assertThat(d.fromSoreness()).as(worked.toString()).isFalse();
            });
        }
    }

    @Test
    @DisplayName("le soglie sono quelle di Luca: 35 e 50, e un 35 o un 50 esatti stanno sopra")
    void theThresholdsAreExact() {
        assertThat(WeekAdaptation.equivalent(BodyArea.QUADS, QUADS_YESTERDAY, 35)).isEqualTo(5);
        assertThat(WeekAdaptation.equivalent(BodyArea.QUADS, QUADS_YESTERDAY, 34)).isEqualTo(6);
        assertThat(WeekAdaptation.equivalent(BodyArea.QUADS, QUADS_YESTERDAY, 50)).isEqualTo(2);
        assertThat(WeekAdaptation.equivalent(BodyArea.QUADS, QUADS_DAY_BEFORE, 34)).isEqualTo(3);
        assertThat(WeekAdaptation.equivalent(BodyArea.QUADS, QUADS_DAY_BEFORE, 49)).isEqualTo(3);
        assertThat(WeekAdaptation.equivalent(BodyArea.QUADS, QUADS_DAY_BEFORE, 50)).isEqualTo(1);
        assertThat(WeekAdaptation.equivalent(BodyArea.SHOULDER, QUADS_YESTERDAY, 10)).isZero();
    }

    /**
     * La tabella invertita (Luca, 02/12: «Inverti logica allora, condizione alta uguale meno penalizzazione, condizione bassa
     * più penalizzazione»; DA-FARE §118): con l'anello alto un muscolo di ieri non cambia niente, perché il recupero c'è; fra 35
     * e 49 pesa più dell'altro ieri. Fino al 02/12 era il contrario - 5 sopra 50 e 3 sotto - e un anello a 91 faceva alleggerire
     * squat e stacco per una palestra di braccia.
     */
    @Test
    @DisplayName("condizione alta, meno penalità: un muscolo di ieri con l'anello a 91 non cambia la seduta")
    void aHighConditionForgivesYesterday() {
        assertThat(today(91, QUADS_YESTERDAY, run(TODAY, "8", 50))).isEmpty();
        assertThat(today(45, QUADS_YESTERDAY, run(TODAY, "8", 50))).singleElement()
                .satisfies(d -> assertThat(d.action()).isEqualTo(Action.EASE));
    }

    @Test
    @DisplayName("un dolore segnalato a 6 vince su una stanchezza da 3: la seduta salta, e si sa che è il dolore")
    void aReportedPainWinsOverTiredness() {
        List<PainReport> knee = List.of(new PainReport(BodyArea.QUADS, BodyArea.Side.RIGHT, 6, TODAY.minusDays(1),
                java.time.Instant.parse("2026-10-28T18:00:00Z")));
        assertThat(WeekAdaptation.today(TODAY, 42, QUADS_YESTERDAY, knee, List.of(run(TODAY, "8", 50)), Map.of()))
                .singleElement().satisfies(d -> {
                    assertThat(d.action()).isEqualTo(Action.SKIP);
                    assertThat(d.fromPain()).isTrue();
                });
    }

    @Test
    @DisplayName("un dolore senza stanchezza qui non entra: lo propone già la sua strada")
    void aPainAloneIsNotProposedTwice() {
        List<PainReport> calf = List.of(new PainReport(BodyArea.CALF, BodyArea.Side.LEFT, 6, TODAY,
                java.time.Instant.parse("2026-10-29T07:00:00Z")));
        assertThat(WeekAdaptation.today(TODAY, 90, Worked.none(), calf, List.of(run(TODAY, "8", 50)), Map.of()))
                .isEmpty();
    }

    @Test
    @DisplayName("solo le sedute di oggi, mai la gara, mai un aumento")
    void onlyTodayNeverTheRace() {
        PainAdaptation.Planned tomorrow = run(TODAY.plusDays(1), "8", 50);
        PainAdaptation.Planned race = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, SessionKind.RACE,
                TODAY, new BigDecimal("10"), (short) 45, null);
        assertThat(today(20, QUADS_YESTERDAY, tomorrow, race)).isEmpty();
    }

    @Test
    @DisplayName("la palestra: con una scheda di gambe e la condizione sotto 35 salta; con il 20% in meno no, quello si fa nella seduta")
    void theGym() {
        UUID legs = UUID.randomUUID();
        PainAdaptation.Planned gym = new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH,
                SessionKind.STRENGTH, TODAY, null, (short) 60, legs);
        Map<UUID, Set<BodyArea>> zones = Map.of(legs, Set.of(BodyArea.QUADS, BodyArea.GLUTES));

        assertThat(WeekAdaptation.today(TODAY, 30, QUADS_YESTERDAY, List.of(), List.of(gym), zones)).singleElement()
                .satisfies(d -> assertThat(d.action()).isEqualTo(Action.SKIP));
        assertThat(WeekAdaptation.today(TODAY, 42, QUADS_YESTERDAY, List.of(), List.of(gym), zones)).isEmpty();
        assertThat(WeekAdaptation.today(TODAY, 30, QUADS_YESTERDAY, List.of(), List.of(gym), Map.of()))
                .as("una scheda di cui non si sa cosa carica non si tocca").isEmpty();
    }

    /**
     * 01/12, Davide: «Polpaccio, lato destro: 8 su 10», la chat tiene le palestre alleggerite sulla zona (DA-FARE §115 B), e
     * la carta del mattino diceva «Oggi è meglio saltare la palestra». In palestra il dolore lo legge la seduta; la
     * stanchezza sotto 35 la fa saltare come prima.
     */
    @Test
    @DisplayName("la palestra con un dolore forte sulla zona: non salta, la seduta si alleggerisce da sé; la stanchezza sotto 35 sì")
    void aStrongPainKeepsTheGym() {
        UUID legs = UUID.randomUUID();
        PainAdaptation.Planned gym = new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH,
                SessionKind.STRENGTH, TODAY, null, (short) 60, legs);
        Map<UUID, Set<BodyArea>> zones = Map.of(legs, Set.of(BodyArea.CALF));
        Worked calves = new Worked(Set.of(BodyArea.CALF), Set.of());
        List<PainReport> calf = List.of(new PainReport(BodyArea.CALF, BodyArea.Side.RIGHT, 8, TODAY,
                java.time.Instant.parse("2026-10-29T07:00:00Z")));

        assertThat(WeekAdaptation.today(TODAY, 83, calves, calf, List.of(gym), zones)).isEmpty();
        assertThat(WeekAdaptation.today(TODAY, 30, calves, calf, List.of(gym), zones)).singleElement()
                .satisfies(d -> assertThat(d.fromPain()).as("salta per la stanchezza, non per il dolore").isFalse());
    }

    /**
     * 01/12: la chat aveva già alleggerito la corsa per il polpaccio destro, e la carta del mattino la proponeva da saltare
     * per lo stesso dolore. La seduta già cambiata per quel dolore non si ripropone; per un altro dolore sì.
     */
    @Test
    @DisplayName("una corsa già alleggerita per lo stesso dolore: niente proposta; per un altro dolore sì")
    void aSessionEasedForThePainIsNotProposedAgain() {
        PainAdaptation.Planned eased = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.EASY_RUN, TODAY, new BigDecimal("8"), (short) 50, null, new BigDecimal("10"), null);
        Worked calves = new Worked(Set.of(BodyArea.CALF), Set.of());
        List<PainReport> calf = List.of(new PainReport(BodyArea.CALF, BodyArea.Side.RIGHT, 8, TODAY,
                java.time.Instant.parse("2026-10-29T07:00:00Z")));

        java.time.Instant afterTheRating = java.time.Instant.parse("2026-10-29T08:00:00Z");
        assertThat(WeekAdaptation.today(TODAY, 83, calves, calf, List.of(eased), Map.of(), Map.of(eased.id(),
                easeFor(BodyArea.Side.RIGHT, afterTheRating)))).isEmpty();
        assertThat(WeekAdaptation.today(TODAY, 83, calves, calf, List.of(eased), Map.of(), Map.of(eased.id(),
                easeFor(BodyArea.Side.LEFT, afterTheRating)))).singleElement()
                .satisfies(d -> assertThat(d.action()).isEqualTo(Action.SKIP));
        // Revisione del 01/12: alleggerita per un 4 e poi detto 8, il dolore rivalutato dopo la decide di nuovo.
        assertThat(WeekAdaptation.today(TODAY, 83, calves, calf, List.of(eased), Map.of(), Map.of(eased.id(),
                easeFor(BodyArea.Side.RIGHT, java.time.Instant.parse("2026-10-29T06:00:00Z"))))).singleElement()
                .satisfies(d -> assertThat(d.action()).isEqualTo(Action.SKIP));
    }

    private static PlannedSessionEaseRepository.Ease easeFor(BodyArea.Side side, java.time.Instant at) {
        return new PlannedSessionEaseRepository.Ease(new BigDecimal("10"), null, new BigDecimal("8"), null,
                new PlannedSessionEaseRepository.ForPain(BodyArea.CALF, side), at);
    }

    @Test
    @DisplayName("niente allenato ieri né l'altro ieri: niente da cambiare, a qualunque condizione")
    void nothingWorkedNothingChanges() {
        assertThat(today(15, Worked.none(), run(TODAY, "8", 50))).isEmpty();
    }
}
