package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import app.myono.util.SmoothPath;

/**
 * L'andamento di un blocco di una scheda a blocchi, seduta per seduta (09/10): «Trend tempi», il gemello di
 * {@link LoadTrendView} per corsa, nuoto, Hyrox e gli altri sport. Chiesto con i mock del tracker, e poi, alla domanda
 * se farlo subito: Luca, <i>«Tutti e due subito»</i>.
 *
 * <p><b>Il punto di ogni seduta e' la media delle ripetute spuntate</b>, con la piu' veloce accanto: sei mille in 4:27,
 * 4:31, 4:29 si leggono come 4:29 di media, e la migliore dice se c'e' stato un picco. Su un blocco a tempo («10:00
 * lento») il numero e' la distanza fatta, perche' il tempo e' quello della scheda.
 *
 * <p><b>Per un tempo, piu' in alto e' piu' veloce</b>: la curva sale quando l'atleta migliora, come quella dei carichi.
 * La geometria si calcola qui e non nel template, come per i carichi.
 */
public record BlockTrendView(Metric metric, List<Session> sessions) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public BlockTrendView {
        sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
    }

    /** Cosa misura il trend: il tempo di una ripetuta (meno e' meglio) o la distanza fatta (piu' e' meglio). */
    public enum Metric { TIME, DISTANCE }

    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 18;
    private static final double BOTTOM = 92;

    /** Una seduta: quando, la media, la migliore, quante ripetute. */
    public record Session(LocalDateTime when, int value, int best, int reps, boolean withTime) {

        public String dayLabel(Locale locale) {
            return DateTimeFormatter.ofPattern(withTime ? "d MMM, HH:mm" : "d MMM", locale).format(when);
        }
    }

    /** Una riga dal database, prima di sapere se la sua data basta a distinguerla. */
    public record Row(Instant when, int value, int best, int reps) {

        /**
         * Una riga di {@code timesOfBlock} o {@code distancesOfBlock}, per il trend del blocco. L'istante il driver lo da'
         * in una delle tre forme.
         */
        public static Row of(Object[] row) {
            Instant when = row[0] instanceof Instant instant ? instant
                    : row[0] instanceof java.time.OffsetDateTime offset ? offset.toInstant()
                    : ((java.sql.Timestamp) row[0]).toInstant();
            return new Row(when, ((Number) row[1]).intValue(), ((Number) row[2]).intValue(),
                    ((Number) row[3]).intValue());
        }
    }

    /** Una riga dell'asse: dove cade e cosa segna. */
    public record Rule(double y, String label) {
    }

    /**
     * Il trend dalle righe del database (dalla piu' recente), tenendo le ultime {@code keep} sedute, con l'ora dove due
     * cadono nello stesso giorno - la regola del trend dei carichi.
     */
    public static BlockTrendView of(Metric metric, List<Row> newestFirst, ZoneId zone, int keep) {
        List<Row> oldestFirst = new ArrayList<>(newestFirst.subList(0, Math.min(keep, newestFirst.size())));
        Collections.reverse(oldestFirst);
        Map<LocalDate, Long> perDay = oldestFirst.stream().collect(Collectors.groupingBy(
                row -> LocalDateTime.ofInstant(row.when(), zone).toLocalDate(), Collectors.counting()));
        return new BlockTrendView(metric, oldestFirst.stream().map(row -> {
            LocalDateTime when = LocalDateTime.ofInstant(row.when(), zone);
            return new Session(when, row.value(), row.best(), row.reps(), perDay.get(when.toLocalDate()) > 1);
        }).toList());
    }

    /** Un trend senza sedute: un blocco senza misura, o aggiunto in seduta, non ha niente con cui confrontarsi. */
    public static BlockTrendView none(Metric metric) {
        return new BlockTrendView(metric, List.of());
    }

    /** Sotto due sedute non c'e' un andamento da disegnare, come per i carichi. */
    public boolean hasTrend() {
        return sessions.size() >= 2;
    }

    public Session latest() {
        return sessions.get(sessions.size() - 1);
    }

    public Session first() {
        return sessions.get(0);
    }

    public List<Session> newestFirst() {
        List<Session> reversed = new ArrayList<>(sessions);
        Collections.reverse(reversed);
        return reversed;
    }

    /** Se e' andata meglio dalla prima seduta: piu' veloce, o piu' lontano. */
    public boolean isBetter() {
        int delta = latest().value() - first().value();
        return metric == Metric.TIME ? delta < 0 : delta > 0;
    }

    /** Se e' andata peggio dalla prima seduta. */
    public boolean isWorse() {
        int delta = latest().value() - first().value();
        return metric == Metric.TIME ? delta > 0 : delta < 0;
    }

    /** «−0:09» o «+0,2 km»: la differenza fra l'ultima seduta e la prima, con il segno. */
    public String deltaLabel(Locale locale) {
        int delta = latest().value() - first().value();
        String sign = delta > 0 ? "+" : delta < 0 ? "−" : "";
        return sign + label(Math.abs(delta), locale);
    }

    /** Il numero come si legge: «4:29» per un tempo, «1,6 km» o «400 m» per una distanza. */
    public String label(int value, Locale locale) {
        if (metric == Metric.TIME) {
            return BlockFields.clock(value);
        }
        if (value < 1000) {
            return value + " m";
        }
        char comma = new java.text.DecimalFormatSymbols(locale).getDecimalSeparator();
        return BigDecimal.valueOf(value).divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString().replace('.', comma) + " km";
    }

    /** Le tre righe dell'asse: il valore piu' basso, il piu' alto e la meta', dove cadono. */
    public List<Rule> grid(Locale locale) {
        int low = lowest();
        int high = highest();
        int middle = (low + high) / 2;
        return List.of(new Rule(y(high), label(high, locale)), new Rule(y(middle), label(middle, locale)),
                new Rule(y(low), label(low, locale)));
    }

    public String path() {
        return SmoothPath.through(dots());
    }

    public List<SmoothPath.Point> dots() {
        int n = sessions.size();
        List<SmoothPath.Point> out = new ArrayList<>(n);
        // Ogni seduta al suo giorno (22/11, la regola dei grafici), come il trend carichi.
        long span = n < 2 ? 0 : java.time.Duration.between(sessions.get(0).when(), sessions.get(n - 1).when()).getSeconds();
        for (int i = 0; i < n; i++) {
            double share = n == 1 ? 0.5 : span <= 0 ? i / (n - 1.0)
                    : java.time.Duration.between(sessions.get(0).when(), sessions.get(i).when()).getSeconds() / (double) span;
            double x = LEFT + (RIGHT - LEFT) * share;
            out.add(new SmoothPath.Point(x, y(sessions.get(i).value())));
        }
        return out;
    }

    public SmoothPath.Point lastDot() {
        List<SmoothPath.Point> all = dots();
        return all.get(all.size() - 1);
    }

    /**
     * Dove cade un valore: con un margine sopra e sotto, come i carichi. Per un tempo la scala si rovescia - il piu'
     * veloce in alto - cosi' la curva che sale e' sempre un miglioramento.
     */
    private double y(int value) {
        double margin = Math.max(1, (highest() - lowest()) / 10.0);
        double low = lowest() - margin;
        double high = highest() + margin;
        double share = (value - low) / (high - low);
        if (metric == Metric.TIME) {
            share = 1 - share;
        }
        return BOTTOM - (BOTTOM - TOP) * share;
    }

    private int lowest() {
        return sessions.stream().mapToInt(Session::value).min().orElse(0);
    }

    private int highest() {
        return sessions.stream().mapToInt(Session::value).max().orElse(0);
    }
}
