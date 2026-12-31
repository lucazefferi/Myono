package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteNow;
import app.myono.model.BodyArea;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * «Come va?» sulla home (lotto 3, 06/10): la home richiede un dolore due giorni dopo l'ultimo numero, uno alla volta, e
 * al settimo giorno da 3 in su propone di segnarlo fra gli infortuni. Decisioni di Luca del 05/10, mock del 06/10.
 */
class PainFollowUpTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Martedì 06/10/2026, alle 9. */
    private static final AthleteNow NOW = new AthleteNow(ROME, LocalDate.of(2026, 10, 6), LocalTime.of(9, 0));

    private final PainReportRepository pains = mock(PainReportRepository.class);
    private final WeekRearrangementService rearrangements = mock(WeekRearrangementService.class);
    private final PainFollowUp followUp = new PainFollowUp(pains, messages(), rearrangements);

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        return messages;
    }

    private static PainReport pain(BodyArea area, BodyArea.Side side, int intensity, LocalDate started,
            LocalDate rated) {
        Instant at = rated.atTime(20, 30).atZone(ROME).toInstant();
        return new PainReport(area, side, intensity, started, at);
    }

    @Test
    @DisplayName("l'ultimo numero di domenica 04/10: martedì la home chiede come va, con il giorno e il numero")
    void aDayAfterTheHomeAsks() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5,
                LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 4))));

        PainFollowUp.Ask ask = followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN).orElseThrow();

        assertThat(ask.where()).isEqualTo("Ginocchio, lato destro");
        assertThat(ask.zoneShown()).as("il nome della zona da solo, che la home scrive nell'accento (14/10)")
                .isEqualTo("Ginocchio");
        assertThat(ask.afterZone()).isEqualTo(", lato destro");
        assertThat(followUp.askDue(ATHLETE, NOW)).as("e i consigli della home aspettano").isTrue();
        assertThat(ask.lastTime()).isEqualTo("Domenica 04/10");
        assertThat(ask.intensity()).isEqualTo(5);
        assertThat(ask.injuryDue()).as("cominciato tre giorni fa").isFalse();
    }

    @Test
    @DisplayName("ogni giornata nuova (14/10): un numero di oggi non si richiede, uno di ieri sì; fra due dovuti, il più vecchio")
    void notBeforeAndTheOldestFirst() {
        PainReport today = pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5, LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 6));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(today));
        assertThat(followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN)).as("detto oggi").isEmpty();
        assertThat(followUp.askDue(ATHLETE, NOW)).as("detto oggi: i consigli si scrivono").isFalse();

        PainReport yesterday = pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5, LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 5));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(yesterday));
        assertThat(followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN)).as("detto ieri: oggi si richiede")
                .isPresent();

        PainReport older = pain(BodyArea.SHOULDER, BodyArea.Side.NONE, 4, LocalDate.of(2026, 9, 30),
                LocalDate.of(2026, 10, 2));
        PainReport newer = pain(BodyArea.CALF, BodyArea.Side.LEFT, 3, LocalDate.of(2026, 10, 3),
                LocalDate.of(2026, 10, 4));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(today, newer, older));
        assertThat(followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN)).get().extracting(PainFollowUp.Ask::area)
                .isEqualTo(BodyArea.SHOULDER);
    }

    @Test
    @DisplayName("al settimo giorno da 3 in su si propone l'infortunio, con il giorno in cui è cominciato; da 2 no")
    void theSeventhDay() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 4,
                LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 3))));
        PainFollowUp.Ask ask = followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN).orElseThrow();
        assertThat(ask.injuryDue()).isTrue();
        assertThat(ask.since()).isEqualTo("martedì 29/09");

        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 2,
                LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 3))));
        assertThat(followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN).orElseThrow().injuryDue()).isFalse();
    }

    @Test
    @DisplayName("i DOMS della home: una seduta «carica», due «caricano», senza il livello né la regola; niente da alleggerire, niente riga")
    void theDomsLine() {
        PainAdaptation.Sore sore = new PainAdaptation.Sore(java.util.Set.of(app.myono.model.SorenessArea.LEGS), 4,
                NOW.today());
        PainAdaptation.Planned run = new PainAdaptation.Planned(UUID.randomUUID(), app.myono.model.SportType.RUNNING,
                app.myono.model.SessionKind.EASY_RUN, NOW.today(), new java.math.BigDecimal("10"), null, null);
        PainAdaptation.Row row = PainAdaptation.domsRows(sore, NOW.today(), List.of(run)).get(0);
        org.mockito.Mockito.when(rearrangements.forDoms(org.mockito.ArgumentMatchers.eq(ATHLETE),
                org.mockito.ArgumentMatchers.eq(NOW.today()), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(java.util.Optional.of(new WeekRearrangementService.DomsWeek(sore, List.of(row), List.of(), List.of())));

        assertThat(followUp.domsLine(ATHLETE, NOW, Locale.ITALIAN)).contains("Mi hai detto martedì 06/10 che hai i muscoli"
                + " indolenziti (gambe), e una seduta in arrivo li carica: te la propongo un po\u2019 più leggera.");

        org.mockito.Mockito.when(rearrangements.forDoms(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Optional.of(new WeekRearrangementService.DomsWeek(sore, List.of(row, row), List.of(), List.of())));
        assertThat(followUp.domsLine(ATHLETE, NOW, Locale.ITALIAN)).hasValueSatisfying(line -> assertThat(line)
                .contains("2 sedute in arrivo li caricano: te le propongo un po\u2019 più leggere"));

        org.mockito.Mockito.when(rearrangements.forDoms(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(java.util.Optional.of(new WeekRearrangementService.DomsWeek(sore, List.of(), List.of(), List.of())));
        assertThat(followUp.domsLine(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();
    }

    /**
     * Le sedute aggiunte dopo un dolore (06/10): la home guarda i dolori da 3 in su che non sono nei giorni di «Come
     * va?» - lì il numero nuovo le propone già tutte - e ne nomina uno, il più forte.
     */
    @Test
    @DisplayName("sedute aggiunte: un dolore da 3, non dovuto; fra due, il più forte; «una seduta», «2 sedute»")
    void theAddedLine() {
        // Dal 14/10 la home richiede ogni giorno: «non dovuto» vuol dire detto oggi, e uno di ieri è un giorno di «Come va?».
        PainReport knee = pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5, LocalDate.of(2026, 10, 3),
                LocalDate.of(2026, 10, 6));
        PainReport calf = pain(BodyArea.CALF, BodyArea.Side.LEFT, 2, LocalDate.of(2026, 10, 4),
                LocalDate.of(2026, 10, 6));
        PainReport shoulder = pain(BodyArea.SHOULDER, BodyArea.Side.NONE, 6, LocalDate.of(2026, 9, 30),
                LocalDate.of(2026, 10, 5));
        PainReport back = pain(BodyArea.LOWER_BACK, BodyArea.Side.NONE, 7, LocalDate.of(2026, 10, 5),
                LocalDate.of(2026, 10, 6));
        org.mockito.Mockito.when(rearrangements.addedAfter(ATHLETE, List.of(knee), NOW.today()))
                .thenReturn(List.of(new WeekRearrangementService.Added(knee, 2)));

        PainFollowUp.Added added = followUp.addedFor(ATHLETE, List.of(knee, calf, shoulder), NOW, Locale.ITALIAN)
                .orElseThrow();
        assertThat(added.area()).isEqualTo(BodyArea.KNEE);
        assertThat(added.side()).isEqualTo(BodyArea.Side.RIGHT);
        assertThat(added.line()).isEqualTo("Ginocchio, lato destro, 5 su 10: da quando l'hai segnato hai aggiunto 2"
                + " sedute che caricano la zona. Con questo dolore si fanno più leggere.");

        org.mockito.Mockito.when(rearrangements.addedAfter(ATHLETE, List.of(knee, back), NOW.today()))
                .thenReturn(List.of(new WeekRearrangementService.Added(knee, 2),
                        new WeekRearrangementService.Added(back, 1)));
        assertThat(followUp.addedFor(ATHLETE, List.of(knee, back), NOW, Locale.ITALIAN)).get()
                .extracting(PainFollowUp.Added::line).isEqualTo("Zona lombare, 7 su 10: da quando l'hai segnato hai"
                        + " aggiunto una seduta che carica la zona. Con questo dolore si fa più leggera.");
    }

    @Test
    @DisplayName("Gratuito (22/11, lotto 6): nessuna riga dei DOMS né delle sedute nuove sotto un dolore, e niente si calcola")
    void theFreePlanProposesNothingForAPain() {
        followUp.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));

        assertThat(followUp.domsLine(ATHLETE, NOW, Locale.ITALIAN)).isEmpty();
        assertThat(followUp.addedFor(ATHLETE, List.of(), NOW, Locale.ITALIAN)).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(rearrangements);

        for (app.myono.model.PlanInForce plan : TestPlans.FROM_PRO) {
            followUp.setPlanFeatures(TestPlans.on(plan));
            followUp.domsLine(ATHLETE, NOW, Locale.ITALIAN);
        }
        org.mockito.Mockito.verify(rearrangements, org.mockito.Mockito.times(TestPlans.FROM_PRO.size()))
                .forDoms(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("di notte il dolore del giorno dopo non si chiede: si aspettano le 04:00 (31/12)")
    void theNextDayStartsAtFour() {
        LocalDate day = LocalDate.of(2026, 10, 6);
        AthleteNow night = new AthleteNow(ROME, day, LocalTime.of(1, 28));
        AthleteNow four = new AthleteNow(ROME, day, LocalTime.of(4, 0));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(pain(BodyArea.CALF, BodyArea.Side.RIGHT, 3,
                LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 5))));

        assertThat(followUp.dueFor(followUp.open(ATHLETE), night, Locale.ITALIAN)).as("01:28, told yesterday").isEmpty();
        assertThat(followUp.askDue(ATHLETE, night)).as("the coach waits for the morning, and is not paid twice").isTrue();
        assertThat(followUp.dueFor(followUp.open(ATHLETE), four, Locale.ITALIAN)).as("from 04:00").isPresent();

        PainReport atNight = new PainReport(BodyArea.CALF, BodyArea.Side.RIGHT, 3, LocalDate.of(2026, 10, 3),
                night.moment().toInstant());
        when(pains.openFor(ATHLETE)).thenReturn(List.of(atNight));
        assertThat(followUp.dueFor(followUp.open(ATHLETE), night, Locale.ITALIAN)).as("just told").isEmpty();
        assertThat(followUp.dueFor(followUp.open(ATHLETE), NOW, Locale.ITALIAN))
                .as("a number of the night is yesterday's: asked again after sleeping on it").isPresent();
    }
}
