package app.myono.dto;

import java.util.List;

/**
 * One metric over the course of a workout, already thinned for display (spec §8.6).
 *
 * <p>Sent as two parallel arrays rather than a list of objects: for 1,200 points that roughly
 * halves the JSON, and it is the shape Chart.js consumes directly.
 *
 * @param metric   metric name, e.g. {@code hr}
 * @param unit     unit of the values, e.g. {@code bpm}
 * @param offsets  seconds elapsed since the start of the activity
 * @param values   the readings; a null entry means the device recorded nothing at that moment,
 *                 which Chart.js renders as a gap instead of a line through zero
 */
public record TelemetrySeries(String metric, String unit, List<Integer> offsets, List<Double> values) {

    /** Le collezioni copiate: vedi il commento dentro. */
    public TelemetrySeries {
        // Copiate (13/11, SpotBugs EI_EXPOSE_REP): questo record esce dalla richiesta che lo crea - in sessione o in
        // una cache - e chi gli ha passato una collezione non deve poterla cambiare sotto a chi la legge dopo. Un
        // null resta null e un elemento null resta: i null dei valori sono i buchi del grafico.
        offsets = offsets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(offsets));
        values = values == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(values));
    }
}
