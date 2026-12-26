package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Il test conferma, alza o abbassa il passo, del 2% al più</b> (Luca, 03/11: *«dopo i risultati dei test si confermano o
 * migliorano o abbassano»*, e il 2% *«solamente [...] sul passo»*; `docs/lavoro/SCHEDE-A-BLOCCHI.md` §3.1). Entro il 2% dal
 * passo di riferimento conferma, e non propone niente; meglio propone di alzare; peggio di oltre il 3% propone di rifare il
 * test, e abbassa solo se un test nei dieci giorni prima era venuto peggio anche lui.
 */
class ATestCalibratesThePaceTest {

    @Test
    @DisplayName("corsa: dal tempo dei 5 km il chilometro secco equivalente (Riegel), 23:41 → circa 4:18")
    void theFlatKilometreFromTheTest() {
        assertThat(TestCalibration.flatKilometre(23 * 60 + 41, 5000)).isBetween(256, 260);
        assertThat(TestCalibration.flatKilometre(4 * 60 + 30, 1000)).as("un test sul chilometro è lui").isEqualTo(270);
    }

    @Test
    @DisplayName("nuoto: la velocità critica dai due tempi, (T400 − T200) / 2 sui 100 m")
    void theCriticalSwimSpeed() {
        assertThat(TestCalibration.criticalSpeed(7 * 60, 3 * 60 + 20)).isEqualTo(110);
    }

    @Test
    @DisplayName("meglio: alza, del 2% al più; entro il 2%: niente; peggio: rifai il test, poi abbassa del 2% al più")
    void confirmRaiseLower() {
        assertThat(TestCalibration.judge(270, 258, false)).hasValue(
                new TestCalibration.Judged(TestCalibration.Verdict.UP, 265));
        assertThat(TestCalibration.judge(270, 267, false)).as("entro il 2%").isEmpty();
        assertThat(TestCalibration.judge(270, 277, false)).as("tra il 2 e il 3% peggio: conferma").isEmpty();
        assertThat(TestCalibration.judge(270, 283, false)).hasValue(
                new TestCalibration.Judged(TestCalibration.Verdict.RETEST, 270));
        assertThat(TestCalibration.judge(270, 283, true)).hasValue(
                new TestCalibration.Judged(TestCalibration.Verdict.DOWN, 275));
        assertThat(TestCalibration.judge(270, 266, false)).as("poco meglio: il passo del test, non oltre")
                .isEqualTo(Optional.empty());
    }

    @Test
    @DisplayName("«Applica»: il passo nuovo va anche al piano del test, che si riscrive con lui")
    void applyRecalibratesTheLinkedPlan() throws Exception {
        java.util.UUID athlete = java.util.UUID.randomUUID();
        java.util.UUID event = java.util.UUID.randomUUID();
        java.util.UUID plan = java.util.UUID.randomUUID();
        java.time.LocalDate today = java.time.LocalDate.of(2026, 11, 3);
        var constructor = app.myono.model.AthleteResult.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        app.myono.model.AthleteResult result = constructor.newInstance();
        org.springframework.test.util.ReflectionTestUtils.setField(result, "id", java.util.UUID.randomUUID());
        org.springframework.test.util.ReflectionTestUtils.setField(result, "eventId", event);
        org.springframework.test.util.ReflectionTestUtils.setField(result, "happenedOn", today.minusDays(1));
        org.springframework.test.util.ReflectionTestUtils.setField(result, "sport", app.myono.model.SportType.RUNNING);
        result.record(23 * 60 + 41, new java.math.BigDecimal("5000"), null, null, null);

        var results = org.mockito.Mockito.mock(app.myono.repository.AthleteResultRepository.class);
        var links = org.mockito.Mockito.mock(app.myono.repository.PlanEventRepository.class);
        var calendar = org.mockito.Mockito.mock(PlanCalendar.class);
        org.mockito.Mockito.when(results.testsSince(org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.any())).thenReturn(java.util.List.of(result));
        org.mockito.Mockito.when(results.findByIdAndUserId(result.getId(), athlete)).thenReturn(Optional.of(result));
        org.mockito.Mockito.when(links.findByUserIdAndEventId(athlete, event))
                .thenReturn(java.util.List.of(new app.myono.model.PlanEvent(athlete, plan, event)));
        TestCalibration calibration = new TestCalibration(results,
                org.mockito.Mockito.mock(app.myono.repository.AthleteEventRepository.class),
                org.mockito.Mockito.mock(app.myono.repository.UserDisciplineRepository.class), links, calendar,
                org.mockito.Mockito.mock(TestPlacement.class), org.mockito.Mockito.mock(AthleteEventService.class));

        assertThat(calibration.apply(athlete, result.getId(), today, java.util.Locale.ITALIAN)).isPresent();

        org.mockito.Mockito.verify(calendar).recalibrate(athlete, plan, 294, java.util.Locale.ITALIAN);
    }

    @Test
    @DisplayName("più lento: «Applica» mette il test al posto della seduta dura scelta, nello stesso piano, e i passi restano")
    void aSlowerTestGoesBackInPlaceOfAHardSession() throws Exception {
        java.util.UUID athlete = java.util.UUID.randomUUID();
        java.util.UUID event = java.util.UUID.randomUUID();
        java.util.UUID plan = java.util.UUID.randomUUID();
        java.util.UUID hard = java.util.UUID.randomUUID();
        java.util.UUID added = java.util.UUID.randomUUID();
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 26);
        var constructor = app.myono.model.AthleteResult.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        app.myono.model.AthleteResult result = constructor.newInstance();
        org.springframework.test.util.ReflectionTestUtils.setField(result, "id", java.util.UUID.randomUUID());
        org.springframework.test.util.ReflectionTestUtils.setField(result, "eventId", event);
        org.springframework.test.util.ReflectionTestUtils.setField(result, "happenedOn", today);
        org.springframework.test.util.ReflectionTestUtils.setField(result, "sport", app.myono.model.SportType.RUNNING);
        // 30:00 on 5 km against the 5:00 of an athlete who declared none: more than 3% slower, and no slower test before.
        result.record(30 * 60, new java.math.BigDecimal("5000"), null, null, null);

        var results = org.mockito.Mockito.mock(app.myono.repository.AthleteResultRepository.class);
        var links = org.mockito.Mockito.mock(app.myono.repository.PlanEventRepository.class);
        var placement = org.mockito.Mockito.mock(TestPlacement.class);
        var dates = org.mockito.Mockito.mock(AthleteEventService.class);
        var disciplines = org.mockito.Mockito.mock(app.myono.repository.UserDisciplineRepository.class);
        org.mockito.Mockito.when(results.testsSince(org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.any())).thenReturn(java.util.List.of(result));
        org.mockito.Mockito.when(results.findByIdAndUserId(result.getId(), athlete)).thenReturn(Optional.of(result));
        org.mockito.Mockito.when(links.findByUserIdAndEventId(athlete, event))
                .thenReturn(java.util.List.of(new app.myono.model.PlanEvent(athlete, plan, event)));
        TestPlacement.Placement thursday = new TestPlacement.Placement(today.plusDays(5), hard,
                app.myono.model.SessionKind.QUALITY);
        org.mockito.Mockito.when(placement.placeFor(athlete, app.myono.model.SportType.RUNNING, java.util.List.of(plan),
                today.plusDays(3))).thenReturn(Optional.of(thursday));
        org.mockito.Mockito.when(dates.addInPlaceOf(org.mockito.ArgumentMatchers.eq(athlete), org.mockito.ArgumentMatchers.eq(hard),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.myono.model.SportType.RUNNING))).thenReturn(Optional.of(added));
        TestCalibration calibration = new TestCalibration(results,
                org.mockito.Mockito.mock(app.myono.repository.AthleteEventRepository.class), disciplines, links,
                org.mockito.Mockito.mock(PlanCalendar.class), placement, dates);

        TestCalibration.Proposal proposal = calibration.pending(athlete, today).orElseThrow();
        assertThat(proposal.verdict()).isEqualTo(TestCalibration.Verdict.RETEST);
        assertThat(proposal.retest()).as("tre giorni dopo il test, la prima seduta dura senza conflitti").isEqualTo(thursday);

        assertThat(calibration.apply(athlete, result.getId(), today, java.util.Locale.ITALIAN))
                .hasValue(TestCalibration.Verdict.RETEST);
        org.mockito.Mockito.verify(links).save(org.mockito.ArgumentMatchers.argThat(link ->
                plan.equals(link.getCycleId()) && added.equals(link.getEventId())));
        org.mockito.Mockito.verify(disciplines, org.mockito.Mockito.never()).setPace(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("più lento e nessuna seduta dura dove metterlo: nessuna proposta")
    void nowhereToPutItProposesNothing() throws Exception {
        java.util.UUID athlete = java.util.UUID.randomUUID();
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 26);
        var constructor = app.myono.model.AthleteResult.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        app.myono.model.AthleteResult result = constructor.newInstance();
        org.springframework.test.util.ReflectionTestUtils.setField(result, "id", java.util.UUID.randomUUID());
        org.springframework.test.util.ReflectionTestUtils.setField(result, "eventId", java.util.UUID.randomUUID());
        org.springframework.test.util.ReflectionTestUtils.setField(result, "happenedOn", today);
        org.springframework.test.util.ReflectionTestUtils.setField(result, "sport", app.myono.model.SportType.RUNNING);
        result.record(30 * 60, new java.math.BigDecimal("5000"), null, null, null);
        var results = org.mockito.Mockito.mock(app.myono.repository.AthleteResultRepository.class);
        org.mockito.Mockito.when(results.testsSince(org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.any())).thenReturn(java.util.List.of(result));
        var placement = org.mockito.Mockito.mock(TestPlacement.class);
        org.mockito.Mockito.when(placement.placeFor(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(Optional.empty());
        TestCalibration calibration = new TestCalibration(results,
                org.mockito.Mockito.mock(app.myono.repository.AthleteEventRepository.class),
                org.mockito.Mockito.mock(app.myono.repository.UserDisciplineRepository.class),
                org.mockito.Mockito.mock(app.myono.repository.PlanEventRepository.class),
                org.mockito.Mockito.mock(PlanCalendar.class), placement, org.mockito.Mockito.mock(AthleteEventService.class));

        assertThat(calibration.pending(athlete, today)).isEmpty();
    }
}
