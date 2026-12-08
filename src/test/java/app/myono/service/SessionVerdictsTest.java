package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlannedSessionView;
import app.myono.model.BodyArea;
import app.myono.model.MorningCheckState;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.CoachNudgeRepository;
import app.myono.repository.MorningCheckRepository;
import app.myono.repository.PainReportRepository;
import app.myono.service.SessionVerdicts.Verdict;

/**
 * Cosa dicono le regole di Java delle sedute di oggi e di domani, per i messaggi della giornata e per la chat (27/11): le regole
 * della carta della Home e del dolore, una seduta tenuta con «No» che resta tenuta finché i dati non salgono, e la carta del
 * mattino con la scelta dell'atleta.
 */
class SessionVerdictsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 27);
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), FRIDAY, LocalTime.of(8, 5));
    private static final UUID QUALITY = UUID.randomUUID();
    private static final UUID GYM = UUID.randomUUID();

    private PlannedSessionService planned;
    private MorningCheck morning;
    private MorningCheckRepository cards;
    private PainReportRepository pains;
    private WeekRearrangementService rearrangements;
    private CoachNudgeRepository claims;
    private SessionVerdicts verdicts;

    @BeforeEach
    void setUp() {
        planned = mock(PlannedSessionService.class);
        morning = mock(MorningCheck.class);
        cards = mock(MorningCheckRepository.class);
        pains = mock(PainReportRepository.class);
        rearrangements = mock(WeekRearrangementService.class);
        claims = mock(CoachNudgeRepository.class);
        when(claims.takenAmong(any(), anyString(), any())).thenReturn(Set.of());
        when(cards.of(ATHLETE, FRIDAY)).thenReturn(Optional.empty());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(NOW);
        verdicts = new SessionVerdicts(planned, morning, cards, pains, rearrangements, claims, clock);
        when(planned.plannedBetween(ATHLETE, FRIDAY, FRIDAY.plusDays(1))).thenReturn(List.of(
                new PlannedSessionView(QUALITY, SportType.RUNNING, FRIDAY, null, new BigDecimal("10"), null, null, null,
                        null, PlannedStatus.PLANNED, null, null, SessionKind.QUALITY),
                new PlannedSessionView(GYM, SportType.STRENGTH, FRIDAY.plusDays(1), null, null, null, null, null, null,
                        PlannedStatus.PLANNED, null, null, SessionKind.STRENGTH)));
    }

    private void theMorningCheckSkipsTheQuality() {
        PainAdaptation.Planned quality = new PainAdaptation.Planned(QUALITY, SportType.RUNNING, SessionKind.QUALITY, FRIDAY,
                new BigDecimal("10"), null, null);
        WeekAdaptation.Decision skip = new WeekAdaptation.Decision(quality, WeekAdaptation.Action.SKIP,
                new WeekRearrangementService.Step("DROP", QUALITY, FRIDAY.toString(), new BigDecimal("10"), null, null),
                EnumSet.of(BodyArea.CALF), 6, false);
        when(morning.facts(ATHLETE, NOW)).thenReturn(Optional.of(new MorningCheck.Facts(FRIDAY, 30, null,
                WeekAdaptation.Worked.none(), null, null, List.of(), List.of(skip))));
    }

    @Test
    @DisplayName("la carta della Home salta le ripetute di oggi: annullare; la palestra di domani: tenere")
    void theRulesOfTheHomeDecide() {
        theMorningCheckSkipsTheQuality();

        List<SessionVerdicts.One> all = verdicts.of(ATHLETE, NOW);

        assertThat(all).extracting(SessionVerdicts.One::verdict).containsExactly(Verdict.CANCEL, Verdict.KEEP);
        assertThat(all.get(0).mayCancel()).isTrue();
        assertThat(all.get(1).mayCancel()).isFalse();
    }

    @Test
    @DisplayName("un dolore forte con il numero: la palestra di domani che lo carica si toglie, come la proposta del dolore")
    void aPainWithItsNumberDecidesTomorrow() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(BodyArea.KNEE,
                BodyArea.Side.RIGHT, 7, FRIDAY, null, null)));
        PainAdaptation.Planned gym = new PainAdaptation.Planned(GYM, SportType.STRENGTH, SessionKind.STRENGTH,
                FRIDAY.plusDays(1), null, (short) 60, null);
        when(rearrangements.forPain(ATHLETE, BodyArea.KNEE, 7, FRIDAY)).thenReturn(new PainAdaptation.Week(List.of(
                new PainAdaptation.Row(gym, null, new WeekRearrangementService.Step("DROP", GYM, FRIDAY.plusDays(1).toString(),
                        null, null, null), false)), List.of(), List.of(), List.of(), List.of(), List.of()));

        List<SessionVerdicts.One> all = verdicts.of(ATHLETE, NOW);

        assertThat(all).extracting(SessionVerdicts.One::verdict).containsExactly(Verdict.KEEP, Verdict.CANCEL);
        assertThat(all.get(1).intensity()).isEqualTo(7);
    }

    @Test
    @DisplayName("«No» tiene la seduta con il numero di allora: resta tenuta finché le regole non leggono un numero più alto")
    void aNoKeepsTheSessionUntilSomethingChanges() {
        theMorningCheckSkipsTheQuality();

        verdicts.onCancelRefused(new CoachOperations.CancelRefused(ATHLETE, List.of(QUALITY)));
        verify(claims).claim(ATHLETE, "DAY_OPEN", SessionVerdicts.KEPT + QUALITY);
        verify(claims).claim(ATHLETE, "DAY_OPEN", SessionVerdicts.KEPT_AT + QUALITY + ":6");

        when(claims.takenAmong(eq(ATHLETE), eq("DAY_OPEN"), any())).thenReturn(Set.of(SessionVerdicts.KEPT + QUALITY,
                SessionVerdicts.KEPT_AT + QUALITY + ":6"));
        SessionVerdicts.One kept = verdicts.of(ATHLETE, NOW).get(0);
        assertThat(kept.verdict()).isEqualTo(Verdict.CANCEL);
        assertThat(kept.keptAndUnchanged()).isTrue();
        assertThat(kept.mayCancel()).as("tenuta con gli stessi dati").isFalse();

        when(claims.takenAmong(eq(ATHLETE), eq("DAY_OPEN"), any())).thenReturn(Set.of(SessionVerdicts.KEPT + QUALITY,
                SessionVerdicts.KEPT_AT + QUALITY + ":4"));
        assertThat(verdicts.of(ATHLETE, NOW).get(0).mayCancel()).as("il numero è salito dopo il No").isTrue();
    }

    @Test
    @DisplayName("«Lascia com'è» sulla carta tiene la seduta; la carta per la chat dice cosa propone e cosa ha scelto l'atleta")
    void theCardAndItsAnswer() {
        theMorningCheckSkipsTheQuality();
        String fingerprint = new MorningCheck.Facts(FRIDAY, 30, null, WeekAdaptation.Worked.none(), null, null, List.of(),
                morning.facts(ATHLETE, NOW).orElseThrow().decisions()).fingerprint();
        when(cards.of(ATHLETE, FRIDAY)).thenReturn(Optional.of(
                new MorningCheckRepository.Stored(fingerprint, "perché", MorningCheckState.KEPT)));

        assertThat(verdicts.of(ATHLETE, NOW).get(0).mayCancel()).isFalse();

        SessionVerdicts.MorningCard card = verdicts.morningCard(ATHLETE, NOW).orElseThrow();
        assertThat(card.changes()).containsExactly("today, RUNNING, QUALITY: skip it");
        assertThat(card.state()).isEqualTo(MorningCheckState.KEPT);
        assertThat(new CoachPrompt().morningCheck(card)).contains("THE APP'S MORNING CHECK TODAY")
                .contains("It proposes: today, RUNNING, QUALITY: skip it")
                .contains("The athlete: chose to keep the day as planned").contains("Never contradict it");
        assertThat(new CoachPrompt().morningCheck(null)).isEmpty();
    }
}
