package app.myono.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.myono.dto.ActivityLap;
import app.myono.dto.Cadence;
import app.myono.dto.HeartRateZone;
import app.myono.dto.RunningForm;
import app.myono.model.TelemetryMetric;
import app.myono.repository.TelemetryQueryRepository.Sample;

/**
 * Com'è andato un allenamento dall'inizio alla fine, per il coach: le zone del cuore, le tre misure della corsa, e
 * l'allenamento diviso in tratti uguali con passo, cuore, cadenza e forma di ognuno, più il confronto fra la prima e
 * la seconda metà. Una classe come {@link LapsForTheCoach}, e per lo stesso motivo: un blocco scritto dentro a un
 * coach raggiunge quel coach e basta.
 *
 * <p>Luca, 15/10, con la risposta di un altro assistente sulla stessa corsa di 4,02 km - il primo chilometro a 6:34
 * e l'ultimo a 5:24, il 61% in zona 4, 280 millisecondi a terra: <i>«Voglio capire perché non siamo in grado di
 * restituire un'esperienza come questa! Il coach deve andare nel dettaglio e analizzare i dati di corsa importati o
 * caricati»</i>. Il coach aveva le medie e i lap: niente zone, niente forma, niente andamento. E per il tempo di
 * contatto e l'oscillazione lo strumento gli diceva che nessuna fonte li portava, un giorno dopo che li avevamo.
 *
 * <p><b>I conti li fa Java</b> ({@code src/main/java/app/myono/service/CLAUDE.md}): il passo di un tratto è la sua velocità media in movimento, non
 * la media dei passi (che pesa i secondi lenti più di quelli veloci); la cadenza è quella che legge chi corre
 * ({@link Cadence}); il disaccoppiamento è il rapporto fra velocità e cuore della seconda metà contro la prima.
 */
public final class WorkoutStretches {

    /** Tratti al più: un'ora e mezza di lungo in otto pezzi da undici minuti. */
    static final int MOST_STRETCHES = 8;

    /** Un tratto ogni cinque minuti, quando ce ne stanno meno di {@link #MOST_STRETCHES}. */
    static final int SECONDS_PER_STRETCH = 300;

    /**
     * Sotto questa velocità si è fermi o si cammina a un semaforo (16:40 al chilometro): il secondo non entra nel
     * passo del tratto. È il tempo in movimento, come quello della pagina.
     */
    static final double STANDING_M_S = 1.0;

    /** Il passo più lento che entra nel conto quando c'è solo la serie del passo (uno screenshot): un'ora al km. */
    static final double SLOWEST_PACE_S_KM = 3600;

    private WorkoutStretches() {
    }

    /** Le serie di un allenamento e quello che la pagina ne dice; ogni campo può mancare. */
    public record Inside(String sport, Integer seconds, List<HeartRateZone> zones, RunningForm form,
            boolean fromScreenshot, Map<TelemetryMetric, List<Sample>> series) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Inside {
            series = series == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(series));
            zones = zones == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(zones));
        }
    }

    /** Le serie che servono ai tratti, in quest'ordine. */
    public static final List<TelemetryMetric> READ = List.of(TelemetryMetric.HEART_RATE, TelemetryMetric.SPEED,
            TelemetryMetric.PACE, TelemetryMetric.CADENCE, TelemetryMetric.GROUND_CONTACT,
            TelemetryMetric.VERTICAL_OSCILLATION, TelemetryMetric.VERTICAL_RATIO);

    /** La lettura in campi, per lo strumento della chat; vuota quando non c'è niente oltre al riepilogo. */
    public static Map<String, Object> toolShape(Inside inside) {
        Map<String, Object> shape = new LinkedHashMap<>();
        if (inside == null) {
            return shape;
        }
        List<Map<String, Object>> zones = zones(inside);
        if (!zones.isEmpty()) {
            shape.put("heartRateZones", zones);
        }
        Map<String, Object> form = formShape(inside.form());
        if (!form.isEmpty()) {
            shape.put("runningFormAverages", form);
        }
        int seconds = lastOffset(inside.series());
        if (seconds >= 2 * 60) {
            int count = Math.max(2, Math.min(MOST_STRETCHES, Math.round(seconds / (float) SECONDS_PER_STRETCH)));
            List<Map<String, Object>> stretches = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int from = seconds * i / count;
                int to = i == count - 1 ? seconds + 1 : seconds * (i + 1) / count;
                Map<String, Object> stretch = new LinkedHashMap<>();
                stretch.put("fromMinute", from / 60);
                stretch.put("toMinute", Math.min(seconds, to) / 60);
                stretch.putAll(figures(inside, from, to));
                if (stretch.size() > 2) {
                    stretches.add(stretch);
                }
            }
            if (!stretches.isEmpty()) {
                shape.put("stretches", stretches);
                Map<String, Object> first = figures(inside, 0, seconds / 2);
                Map<String, Object> second = figures(inside, seconds / 2, seconds + 1);
                shape.put("firstHalf", first);
                shape.put("secondHalf", second);
                Double decoupling = decoupling(inside, seconds);
                if (decoupling != null) {
                    shape.put("aerobicDecouplingPercent", decoupling);
                }
            }
        }
        if (inside.fromScreenshot() && !shape.isEmpty()) {
            shape.put("approximate", "The series were rebuilt from the charts of a screenshot: the shapes and the"
                    + " values are close, not exact. Say so when a conclusion rests on a small difference.");
        }
        if (!shape.isEmpty()) {
            shape.put("howToRead", "Every figure is already computed: quote it, never recompute it. Each stretch is"
                    + " an equal slice of the workout's time; pacePerKm is the moving pace of that slice."
                    + " aerobicDecouplingPercent is how much the heart rate rose for the same speed from the first"
                    + " half to the second (negative: it fell).");
        }
        return shape;
    }

    private static List<Map<String, Object>> zones(Inside inside) {
        List<Map<String, Object>> zones = new ArrayList<>();
        if (inside.zones() == null) {
            return zones;
        }
        for (HeartRateZone zone : inside.zones()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("zone", zone.number());
            row.put("fromBpm", zone.lowerBpm());
            row.put("percent", Math.round(zone.percentage()));
            if (inside.seconds() != null && inside.seconds() > 0) {
                row.put("minutes", Math.round(zone.percentage() * inside.seconds() / 100.0 / 6.0) / 10.0);
            }
            zones.add(row);
        }
        return zones;
    }

    /** Le tre medie della corsa come le legge il coach, in centimetri e non in millimetri; vuota senza nessuna. */
    static Map<String, Object> formShape(RunningForm form) {
        Map<String, Object> shape = new LinkedHashMap<>();
        if (form == null) {
            return shape;
        }
        if (form.groundContactMs() != null) {
            shape.put("groundContactMs", form.groundContactMs());
        }
        if (form.verticalOscillationMm() != null) {
            shape.put("verticalOscillationCm", form.verticalOscillationMm().movePointLeft(1).doubleValue());
        }
        if (form.verticalRatioPercent() != null) {
            shape.put("verticalRatioPercent", form.verticalRatioPercent().doubleValue());
        }
        return shape;
    }

    /** Le cifre di un pezzo di allenamento, da {@code from} compreso a {@code to} escluso, in secondi. */
    private static Map<String, Object> figures(Inside inside, int from, int to) {
        Map<String, Object> figures = new LinkedHashMap<>();
        Double pace = pace(inside.series(), from, to);
        if (pace != null) {
            figures.put("pacePerKm", ActivityLap.pace(pace));
        }
        Double heart = mean(inside.series().get(TelemetryMetric.HEART_RATE), from, to, 0, Double.MAX_VALUE);
        if (heart != null) {
            figures.put("avgHeartRateBpm", Math.round(heart));
        }
        Double cadence = mean(inside.series().get(TelemetryMetric.CADENCE), from, to, 1, Double.MAX_VALUE);
        if (cadence != null) {
            Double read = Cadence.asRead(inside.sport(), cadence);
            figures.put(switch (Cadence.unitFor(inside.sport())) {
                case STEPS -> "cadenceStepsPerMinute";
                case RPM -> "cadenceRpm";
                case PER_MINUTE -> "cadencePerMinute";
            }, Math.round(read));
        }
        Double contact = mean(inside.series().get(TelemetryMetric.GROUND_CONTACT), from, to, 1, Double.MAX_VALUE);
        if (contact != null) {
            figures.put("groundContactMs", Math.round(contact));
        }
        Double oscillation = mean(inside.series().get(TelemetryMetric.VERTICAL_OSCILLATION), from, to, 1,
                Double.MAX_VALUE);
        if (oscillation != null) {
            figures.put("verticalOscillationCm", Math.round(oscillation) / 10.0);
        }
        Double ratio = mean(inside.series().get(TelemetryMetric.VERTICAL_RATIO), from, to, 0.1, Double.MAX_VALUE);
        if (ratio != null) {
            figures.put("verticalRatioPercent", Math.round(ratio * 10) / 10.0);
        }
        return figures;
    }

    /**
     * Il passo in movimento di un pezzo, in secondi al chilometro: dalla velocità quando c'è (un .FIT, il telefono),
     * altrimenti dalla serie del passo (uno screenshot), sempre come velocità media - la media dei passi pesa di più i
     * secondi lenti.
     */
    private static Double pace(Map<TelemetryMetric, List<Sample>> series, int from, int to) {
        Double speed = mean(series.get(TelemetryMetric.SPEED), from, to, STANDING_M_S, Double.MAX_VALUE);
        if (speed == null) {
            List<Sample> paces = series.get(TelemetryMetric.PACE);
            if (paces == null) {
                return null;
            }
            double sum = 0;
            int count = 0;
            for (Sample sample : paces) {
                if (sample.offsetSeconds() >= from && sample.offsetSeconds() < to && sample.value() != null
                        && sample.value() > 0 && sample.value() <= SLOWEST_PACE_S_KM) {
                    sum += 1000.0 / sample.value();
                    count++;
                }
            }
            speed = count == 0 ? null : sum / count;
        }
        return speed == null || speed <= 0 ? null : 1000.0 / speed;
    }

    /**
     * Quanto è salito il cuore per la stessa velocità, dalla prima metà alla seconda, in percento con un decimale;
     * null senza cuore o senza velocità in una delle due.
     */
    static Double decoupling(Inside inside, int seconds) {
        Map<TelemetryMetric, List<Sample>> series = inside.series();
        Double firstPace = pace(series, 0, seconds / 2);
        Double secondPace = pace(series, seconds / 2, seconds + 1);
        Double firstHeart = mean(series.get(TelemetryMetric.HEART_RATE), 0, seconds / 2, 0, Double.MAX_VALUE);
        Double secondHeart = mean(series.get(TelemetryMetric.HEART_RATE), seconds / 2, seconds + 1, 0,
                Double.MAX_VALUE);
        if (firstPace == null || secondPace == null || firstHeart == null || secondHeart == null) {
            return null;
        }
        double firstEfficiency = (1000.0 / firstPace) / firstHeart;
        double secondEfficiency = (1000.0 / secondPace) / secondHeart;
        return Math.round((firstEfficiency - secondEfficiency) / firstEfficiency * 1000.0) / 10.0;
    }

    /** La media dei valori fra {@code least} e {@code most} nel pezzo; null senza nessuno. */
    private static Double mean(List<Sample> samples, int from, int to, double least, double most) {
        if (samples == null) {
            return null;
        }
        double sum = 0;
        int count = 0;
        for (Sample sample : samples) {
            if (sample.offsetSeconds() >= from && sample.offsetSeconds() < to && sample.value() != null
                    && sample.value() >= least && sample.value() <= most) {
                sum += sample.value();
                count++;
            }
        }
        return count == 0 ? null : sum / count;
    }

    private static int lastOffset(Map<TelemetryMetric, List<Sample>> series) {
        int last = 0;
        if (series == null) {
            return last;
        }
        for (List<Sample> samples : series.values()) {
            if (!samples.isEmpty()) {
                last = Math.max(last, samples.get(samples.size() - 1).offsetSeconds());
            }
        }
        return last;
    }
}
