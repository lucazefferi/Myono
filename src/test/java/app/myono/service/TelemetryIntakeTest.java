package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import app.myono.dto.ParsedSample;
import app.myono.repository.TelemetryBatchWriter;
import app.myono.repository.TelemetryQueryRepository;

/**
 * La porta da cui entrano le serie secondo per secondo, qualunque cosa le porti.
 *
 * <p>Chiesto il 25/09: i grafici da una fonte esterna, <i>«quanti più dati possibili»</i>, e <i>«predisponi il
 * codice in modo che in futuro [...] importeremo quanti più dati possibili anche tramite Apple e
 * Google, dati esclusivamente relativi alla dinamica degli allenamenti»</i>. Le regole che il
 * {@code .FIT} aveva per conto suo valgono adesso per tutte le fonti, e una in più: le serie di un
 * allenamento si scrivono una volta sola.
 */
class TelemetryIntakeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-09-25T09:35:00Z");

    private final TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
    private final TelemetryBatchWriter writer = mock(TelemetryBatchWriter.class);
    private final TelemetryQueryService charts = mock(TelemetryQueryService.class);
    private final TelemetryIntake intake = new TelemetryIntake(telemetry, writer, charts);

    private static ParsedSample at(long second, Integer heartRate) {
        return new ParsedSample(START.plusSeconds(second), heartRate, 3.4f, 1000f / 3.4f, 250, 88,
                120f, second * 3.4f);
    }

    private static List<ParsedSample> run(int seconds) {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second < seconds; second++) {
            samples.add(at(second, 150));
        }
        return samples;
    }

    @Test
    @DisplayName("un allenamento che ha gia' le sue serie non ne riceve una seconda")
    void theFirstSeriesWins() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);

        TelemetryIntake.Result result = intake.accept(ATHLETE, WORKOUT, START, 1739, run(1739));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
        verify(writer, never()).write(any(), any(), anyList());
    }

    @Test
    @DisplayName("una serie nuova si scrive, dopo il lucchetto, e i grafici in cache si dimenticano")
    void aNewSeriesIsWrittenOnce() {
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(1739);

        TelemetryIntake.Result result = intake.accept(ATHLETE, WORKOUT, START, 1739, run(1739));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(result.written()).isEqualTo(1739);
        // Il lucchetto prima della domanda: due fonti nello stesso istante - il .FIT caricato mentre
        // arrivano i flussi di un'altra fonte - vedrebbero tutte e due «nessuna serie», e scriverebbero tutte
        // e due.
        InOrder order = inOrder(writer, telemetry);
        order.verify(writer).lock(WORKOUT);
        order.verify(telemetry).hasSamples(WORKOUT, ATHLETE);
        order.verify(writer).write(eq(WORKOUT), eq(ATHLETE), anyList());
        verify(charts).forget(ATHLETE, WORKOUT);
    }

    @Test
    @DisplayName("un valore impossibile si toglie, la lettura resta; una lettura vuota se ne va")
    void implausibleValuesAreDropped() {
        List<ParsedSample> samples = new ArrayList<>(run(3));
        // 255 e' il segnaposto di una fascia che ha perso il contatto, non un battito.
        samples.set(1, at(1, 255));
        samples.add(new ParsedSample(START.plusSeconds(3), 0, -2f, null, -40, 900, 12_000f, -1f));
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(3);

        intake.accept(ATHLETE, WORKOUT, START, 600, samples);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ParsedSample>> written = ArgumentCaptor.forClass(List.class);
        verify(writer).write(eq(WORKOUT), eq(ATHLETE), written.capture());
        assertThat(written.getValue()).hasSize(3);
        assertThat(written.getValue().get(1).heartRate()).isNull();
        assertThat(written.getValue().get(1).speedMs()).isEqualTo(3.4f);
    }

    @Test
    @DisplayName("letture fuori dall'allenamento non sono sue; se non ne resta nessuna non si scrive")
    void nothingInsideTheWorkoutIsNothing() {
        List<ParsedSample> elsewhere = List.of(
                new ParsedSample(START.minusSeconds(3600), 150, null, null, null, null, null, null),
                new ParsedSample(START.plusSeconds(10L * 365 * 24 * 3600), 150, null, null, null, null,
                        null, null));

        TelemetryIntake.Result result = intake.accept(ATHLETE, WORKOUT, START, 1739, elsewhere);

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);
        verify(writer, never()).write(any(), any(), anyList());
    }

    @Test
    @DisplayName("una serie lunga si dirada, e una arrivata in disordine si mette in ordine")
    void longSeriesAreThinnedAndOrdered() {
        List<ParsedSample> long_ = run(20_000);
        List<ParsedSample> kept = TelemetryIntake.samplesToKeep(START, 20_000, long_);
        assertThat(kept).hasSizeLessThanOrEqualTo(TelemetryIntake.MOST_SAMPLES_KEPT)
                .hasSizeGreaterThan(TelemetryIntake.MOST_SAMPLES_KEPT / 2);
        assertThat(kept.get(0).time()).isEqualTo(START);
        assertThat(kept.get(kept.size() - 1).time()).isEqualTo(START.plusSeconds(19_999));

        List<ParsedSample> shuffled = new ArrayList<>(run(5));
        java.util.Collections.reverse(shuffled);
        assertThat(TelemetryIntake.samplesToKeep(START, 5, shuffled))
                .extracting(ParsedSample::time)
                .isSorted();
    }

    // ---------- il passo della corsa registrata in Myono (13/12) ----------

    /** Un punto della registrazione: i metri e il passo, niente battito. */
    private static ParsedSample paced(long second, float meters, float speed) {
        return new ParsedSample(START.plusSeconds(second), null, speed, 1000f / speed, null, null, null, meters, null,
                null, null);
    }

    /** Una lettura di un orologio attraverso Salute: il battito, rado, senza passo. */
    private static ParsedSample beat(long second, int heartRate) {
        return new ParsedSample(START.plusSeconds(second), heartRate, null, null, null, null, null, null, null, null,
                null);
    }

    @Test
    @DisplayName("il battito dell'orologio arriva su una corsa di Myono: si uniscono, il passo resta quello della corsa")
    void aDeviceJoinsTheRunsPace() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isLive(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.samplesOf(WORKOUT, ATHLETE)).thenReturn(List.of(paced(0, 0, 3f), paced(10, 30, 3f),
                paced(20, 60, 3f)));
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenAnswer(call -> call.<List<?>>getArgument(2).size());

        TelemetryIntake.Result result = intake.accept(ATHLETE, WORKOUT, START, 1739, List.of(beat(5, 140), beat(20, 150)));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        org.mockito.ArgumentCaptor<List<ParsedSample>> written = org.mockito.ArgumentCaptor.forClass(List.class);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(writer);
        order.verify(writer).forget(WORKOUT, ATHLETE);
        order.verify(writer).write(eq(WORKOUT), eq(ATHLETE), written.capture());
        order.verify(writer).markLive(WORKOUT, ATHLETE, false);
        assertThat(written.getValue()).extracting(ParsedSample::time)
                .containsExactly(START, START.plusSeconds(5), START.plusSeconds(10), START.plusSeconds(20));
        ParsedSample five = written.getValue().get(1);
        assertThat(five.heartRate()).isEqualTo(140);
        assertThat(five.distanceM()).as("between the two points around it").isEqualTo(15f);
        assertThat(five.speedMs()).isEqualTo(3f);
        assertThat(written.getValue().get(3).heartRate()).isEqualTo(150);
    }

    @Test
    @DisplayName("la corsa di Myono arriva dopo il battito dell'orologio: si uniscono lo stesso")
    void theRunJoinsADevice() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.samplesOf(WORKOUT, ATHLETE)).thenReturn(List.of(beat(5, 140)));
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(3);

        TelemetryIntake.Result result = intake.acceptFromTheRun(ATHLETE, WORKOUT, START, 1739,
                List.of(paced(0, 0, 3f), paced(10, 30, 3f)));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        verify(writer).forget(WORKOUT, ATHLETE);
        verify(writer).markLive(WORKOUT, ATHLETE, false);
    }

    @Test
    @DisplayName("due serie della stessa parte non si uniscono: la prima resta")
    void twoOfTheSameSideKeepTheFirst() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isLive(WORKOUT, ATHLETE)).thenReturn(true);

        assertThat(intake.acceptFromTheRun(ATHLETE, WORKOUT, START, 1739, List.of(paced(0, 0, 3f), paced(10, 30, 3f)))
                .outcome()).isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
        verify(writer, never()).forget(any(), any());
    }

    @Test
    @DisplayName("un dispositivo che misura il passo da se' (un .FIT) resta solo: il passo e' quello dell'orologio")
    void aDeviceWithItsOwnPaceStaysAlone() {
        List<ParsedSample> fit = run(30);
        assertThat(TelemetryIntake.joined(List.of(paced(0, 0, 3f), paced(10, 30, 3f)), fit)).isSameAs(fit);
    }

    // ---------- le stime dagli screenshot (14/10) ----------

    @Test
    @DisplayName("una serie ricostruita da uno screenshot lascia il posto a quella del primo dispositivo")
    void aDeviceReplacesAnEstimate() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isEstimate(WORKOUT, ATHLETE)).thenReturn(true);
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(1739);

        TelemetryIntake.Result result = intake.accept(ATHLETE, WORKOUT, START, 1739, run(1739));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(writer);
        order.verify(writer).lock(WORKOUT);
        order.verify(writer).forget(WORKOUT, ATHLETE);
        order.verify(writer).write(eq(WORKOUT), eq(ATHLETE), anyList());
        order.verify(writer).markEstimate(WORKOUT, ATHLETE, false);
    }

    @Test
    @DisplayName("la serie di un dispositivo non lascia mai il posto a una stima")
    void anEstimateNeverReplacesADevice() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);

        TelemetryIntake.Result result = intake.acceptEstimate(ATHLETE, WORKOUT, START, 1739, run(1739));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
        verify(writer, never()).forget(any(), any());
        verify(writer, never()).write(any(), any(), anyList());
    }

    // ---------- il battito del telefono (17/12) ----------

    private static List<ParsedSample> heartOnly(int seconds, int every) {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second < seconds; second += every) {
            samples.add(new ParsedSample(START.plusSeconds(second), 140, null, null, null, null, null, null));
        }
        return samples;
    }

    private List<ParsedSample> written() {
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<ParsedSample>> rows = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(writer).write(eq(WORKOUT), eq(ATHLETE), rows.capture());
        return rows.getValue();
    }

    /**
     * Luca, 16/12, su una corsa con il battito di Salute: «Perché di nuovo non mostra i grafici importati?». Il battito del
     * telefono prendeva il posto intero, e lo screen dei grafici dell'orologio rispondeva «c'è già».
     */
    @Test
    @DisplayName("sul battito del telefono uno screen aggiunge le sue linee, e il battito resta quello misurato")
    void aScreenshotAddsItsLinesToThePhonesHeartRate() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isPhoneHeart(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isPhoneAlone(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.samplesOf(WORKOUT, ATHLETE)).thenReturn(heartOnly(1739, 5));
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(348);

        assertThat(intake.hasSeries(ATHLETE, WORKOUT)).as("lo screen legge anche i grafici").isFalse();
        TelemetryIntake.Result result = intake.acceptEstimate(ATHLETE, WORKOUT, START, 1739, run(1739));

        assertThat(result.outcome()).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(written()).as("una riga per lettura del telefono").hasSize(348)
                .allSatisfy(row -> assertThat(row.heartRate()).isEqualTo(140))
                .allSatisfy(row -> assertThat(row.paceSecKm()).isNotNull());
        verify(writer).forget(WORKOUT, ATHLETE);
        verify(writer).markEstimate(WORKOUT, ATHLETE, true);
        verify(writer).markPhoneHeart(WORKOUT, ATHLETE, true);
    }

    @Test
    @DisplayName("un .FIT prende il posto del battito del telefono")
    void aFitReplacesThePhonesHeartRate() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isPhoneHeart(WORKOUT, ATHLETE)).thenReturn(true);
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(1739);

        assertThat(intake.accept(ATHLETE, WORKOUT, START, 1739, run(1739)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        verify(writer).forget(WORKOUT, ATHLETE);
        verify(writer).markPhoneHeart(WORKOUT, ATHLETE, false);
    }

    @Test
    @DisplayName("il battito del telefono entra in una stima che non l'ha, e mai nella serie di un dispositivo")
    void thePhonesHeartRateGoesIntoAnEstimateOnly() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        assertThat(intake.acceptFromThePhone(ATHLETE, WORKOUT, START, 1739, heartOnly(1739, 5)).outcome())
                .as("un dispositivo").isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
        verify(writer, never()).write(any(), any(), anyList());

        when(telemetry.isEstimate(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.samplesOf(WORKOUT, ATHLETE)).thenReturn(run(1739).stream()
                .filter(sample -> sample.time().getEpochSecond() % 30 == 0).toList());
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(348);
        assertThat(intake.acceptFromThePhone(ATHLETE, WORKOUT, START, 1739, heartOnly(1739, 5)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(written()).allSatisfy(row -> assertThat(row.speedMs()).isNotNull());
        verify(writer).markEstimate(WORKOUT, ATHLETE, true);
        verify(writer).markPhoneHeart(WORKOUT, ATHLETE, true);
    }

    /** V296, 17/12: a phone's series read before the rule of the blocks is read again, once, and then stays. */
    @Test
    @DisplayName("il telefono riletto con i blocchi prende il posto della sua serie di prima, una volta")
    void thePhoneReadAgainTakesItsPlaceOnce() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isPhoneHeart(WORKOUT, ATHLETE)).thenReturn(true);
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(348);

        assertThat(intake.acceptFromThePhone(ATHLETE, WORKOUT, START, 1739, heartOnly(1739, 5)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        verify(writer).forget(WORKOUT, ATHLETE);
        verify(writer).markPhoneHeart(WORKOUT, ATHLETE, true);

        when(telemetry.isPhoneInBlocks(WORKOUT, ATHLETE)).thenReturn(true);
        assertThat(intake.acceptFromThePhone(ATHLETE, WORKOUT, START, 1739, heartOnly(1739, 5)).outcome())
                .as("già riletta").isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
    }

    @Test
    @DisplayName("il battito del telefono e la corsa registrata in Myono si uniscono come prima")
    void thePhoneStillJoinsTheRun() {
        when(telemetry.hasSamples(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.isLive(WORKOUT, ATHLETE)).thenReturn(true);
        when(telemetry.samplesOf(WORKOUT, ATHLETE)).thenReturn(run(1739));
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(1739);

        assertThat(intake.acceptFromThePhone(ATHLETE, WORKOUT, START, 1739, heartOnly(1739, 5)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        verify(writer).markLive(WORKOUT, ATHLETE, false);
        verify(writer).markPhoneHeart(WORKOUT, ATHLETE, false);
    }

    @Test
    @DisplayName("una stima si scrive dove non c'e' niente, e lo dice")
    void anEstimateIsMarked() {
        when(writer.write(eq(WORKOUT), eq(ATHLETE), anyList())).thenReturn(10);

        intake.acceptEstimate(ATHLETE, WORKOUT, START, 1739, run(1739));

        verify(writer).markEstimate(WORKOUT, ATHLETE, true);
        verify(writer, never()).forget(any(), any());
    }

    @Test
    @DisplayName("la dinamica di corsa passa, un valore impossibile no")
    void theRunningDynamicsAreChecked() {
        ParsedSample good = new ParsedSample(START, null, null, null, null, null, null, null, 84f, 7.8f, 245);
        ParsedSample bad = new ParsedSample(START, null, null, null, null, null, null, null, 400f, 60f, 5);

        assertThat(TelemetryIntake.plausible(good)).isEqualTo(good);
        assertThat(TelemetryIntake.plausible(bad)).as("un sensore che ha perso il petto").isNull();
    }
}
