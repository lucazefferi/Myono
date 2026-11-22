package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import app.myono.util.SmoothPath;

/**
 * L'andamento dei carichi di un esercizio, seduta per seduta.
 *
 * <p><b>Chiesto così:</b> <i>"aggiungi per ogni esercizio una voce «trend carichi» che apre un
 * grafico con l'andamento dei carichi nelle sedute, per vedere incrementi nel tempo"</i>.
 *
 * <p><b>Il punto di ogni seduta è la serie più pesante</b>, con le sue ripetizioni accanto. È un
 * numero che l'atleta ha davvero sollevato — la regola della casa è che ogni cifra mostrata sia una
 * cifra misurata — mentre un massimale stimato sarebbe un numero calcolato, e il volume totale
 * risponderebbe a un'altra domanda. Le ripetizioni non sono decorazione: sono ciò che impedisce al
 * grafico di raccontare una salita che non c'è stata, perché 70 kg per 3 dopo 65 kg per 8 è un
 * punto più in alto e quasi mai un progresso.
 *
 * <p>La geometria si calcola qui e non nel template: una vista che fa i conti con
 * {@code #numbers} è una vista che fa il lavoro del controller, e i numeri sbagliati lì dentro non
 * li vede nessuno finché non si guarda il disegno.
 */
public record LoadTrendView(String exerciseName, List<Session> sessions) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public LoadTrendView {
        sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
    }

    /** Il riquadro del disegno, in coordinate SVG. Gli stessi numeri del template. */
    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 18;
    private static final double BOTTOM = 92;

    /**
     * Una seduta: quando, il carico più alto e le ripetizioni di quella serie.
     *
     * <p>{@code withTime} lo decide chi costruisce l'elenco, non chi lo legge: è vero solo quando
     * un'altra seduta dello stesso elenco cade nello stesso giorno, e allora la data da sola non le
     * distingue più. Fuori da quel caso l'ora non aggiunge niente e toglie spazio a un'etichetta che
     * sta sotto a un pallino.
     */
    public record Session(LocalDateTime when, BigDecimal kg, String reps, boolean withTime) {

        /** «62,5» e non «62.5» né «62,50»: il numero come lo scrive l'atleta. */
        public String kgLabel(Locale locale) {
            return SetDescription.kg(kg, locale);
        }

        public String dayLabel(Locale locale) {
            return DateTimeFormatter.ofPattern(withTime ? "d MMM, HH:mm" : "d MMM", locale)
                    .format(when);
        }
    }

    /**
     * L'andamento costruito dalle serie spuntate, una per seduta: la serie più pesante di ognuna.
     *
     * <p><b>Per seduta, e non per giorno.</b> Raggruppava per data solare, e due sedute nello
     * stesso giorno diventavano un punto solo: chi ne faceva due — <i>"ho fatto due sedute, nella
     * seconda ho aumentato i carichi ma non vedo nulla in trend carichi"</i> — si sentiva dire che
     * ne servono almeno due. Due le aveva fatte; era il conto a vederne una. E le altre due viste
     * sullo stesso dato, la miniatura nella carta e il grafico della scheda, raggruppano
     * {@code BY s.startedAt} nel database, cioè per seduta: il foglio era l'unico che contava in un
     * altro modo, e i tre non potevano che dire cose diverse.
     *
     * <p>Il giorno resta l'etichetta, perché è quello che si legge su un asse. Due sedute dello
     * stesso giorno portano la stessa data due volte, e va bene: quello che le distingue è il
     * carico, che è la cosa di cui parla il foglio.
     *
     * @param keep quante sedute tenere, dalla più recente all'indietro
     */
    public static LoadTrendView fromSets(String exerciseName, List<LoadSet> rows,
            ZoneId zone, int keep) {
        java.util.Map<UUID, LoadSet> heaviest =
                new java.util.LinkedHashMap<>();
        for (LoadSet row : rows) {
            LoadSet held = heaviest.get(row.sessionId());
            if (held == null || row.kg().compareTo(held.kg()) > 0) {
                heaviest.put(row.sessionId(), row);
            }
        }
        return fromMoments(exerciseName, heaviest.values().stream()
                // Dal database arrivano dalla più recente: il grafico legge dall'inizio, e la
                // finestra si taglia dalla parte vecchia.
                .sorted(java.util.Comparator.comparing(LoadSet::when))
                .skip(Math.max(0, heaviest.size() - keep))
                .map(row -> new Moment(LocalDateTime.ofInstant(row.when(), zone),
                        row.kg(), row.reps()))
                .toList());
    }

    /** Una seduta prima di sapere se la sua data basta a distinguerla. */
    public record Moment(LocalDateTime when, BigDecimal kg, String reps) {
    }

    /**
     * L'elenco definitivo, con l'ora sulle sedute che condividono il giorno con un'altra.
     *
     * <p>*«Metti anche l'ora quando è lo stesso giorno.»* Due allenamenti dello stesso giorno
     * portavano la stessa etichetta due volte, e due righe identiche in un elenco di date si
     * leggono come una ripetizione, non come due sedute. L'ora compare **solo lì**: su un elenco di
     * date distinte sarebbe rumore sotto a ogni pallino.
     *
     * <p>Decisa una volta qui e non nel template, perché è una proprietà dell'<i>elenco</i> e non
     * della singola seduta: una riga non può sapere da sola se un'altra le sta accanto.
     */
    public static LoadTrendView fromMoments(String exerciseName, List<Moment> moments) {
        java.util.Map<LocalDate, Long> perGiorno = moments.stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        moment -> moment.when().toLocalDate(),
                        java.util.stream.Collectors.counting()));
        return new LoadTrendView(exerciseName, moments.stream()
                .map(moment -> new Session(moment.when(), moment.kg(), moment.reps(),
                        perGiorno.get(moment.when().toLocalDate()) > 1))
                .toList());
    }

    /** Una riga dell'asse: dove cade e che carico segna. */
    public record Rule(double y, String kgLabel) {
    }

    private static char decimalSeparator(Locale locale) {
        return new java.text.DecimalFormatSymbols(locale).getDecimalSeparator();
    }

    /**
     * Sotto due sedute non c'è un andamento da disegnare: una linea tirata attraverso un punto solo
     * racconterebbe una stabilità che nessuno ha misurato. Lo stesso ragionamento del grafico del
     * peso, e la stessa soglia.
     */
    public boolean hasTrend() {
        return sessions.size() >= 2;
    }

    /** L'ultima seduta, che è il numero grande in cima al foglio. */
    public Session latest() {
        return sessions.get(sessions.size() - 1);
    }

    public Session first() {
        return sessions.get(0);
    }

    /** Le sedute dalla più recente, che è l'ordine in cui si legge un elenco di date. */
    public List<Session> newestFirst() {
        List<Session> rovescio = new java.util.ArrayList<>(sessions);
        java.util.Collections.reverse(rovescio);
        return rovescio;
    }

    /** Quanto è cambiato il carico da quando l'esercizio è nella scheda. Può essere negativo. */
    public BigDecimal delta() {
        return latest().kg().subtract(first().kg());
    }

    public boolean isUp() {
        return delta().signum() > 0;
    }

    public boolean isDown() {
        return delta().signum() < 0;
    }

    /** «+10» o «−2,5», senza unità: l'unità la scrive il template una volta sola. */
    public String deltaLabel(Locale locale) {
        BigDecimal d = delta().stripTrailingZeros();
        String segno = d.signum() > 0 ? "+" : "";
        return (segno + d.toPlainString()).replace('.', decimalSeparator(locale));
    }

    /**
     * Le tre righe dell'asse: il carico più basso, quello più alto, e la metà fra i due.
     *
     * <p><b>I carichi veri, non gli estremi della scala.</b> La scala ha un margine sopra e sotto —
     * serve a non schiacciare la linea contro il bordo — e scriverlo sull'asse darebbe numeri che
     * l'atleta non ha mai sollevato: «71» e «59» accanto a una serie fatta di 60 e 70. Le righe
     * cadono dove cadono i suoi carichi, e la metà è la metà di quelli.
     */
    public List<Rule> grid(Locale locale) {
        BigDecimal basso = lowest();
        BigDecimal alto = highest();
        BigDecimal mezzo = basso.add(alto).divide(new BigDecimal("2"), 2, RoundingMode.HALF_UP);
        return List.of(
                new Rule(y(alto), label(alto, locale)),
                new Rule(y(mezzo), label(mezzo, locale)),
                new Rule(y(basso), label(basso, locale)));
    }

    /** La curva del grafico grande. */
    public String path() {
        return SmoothPath.through(points(LEFT, RIGHT, TOP, BOTTOM));
    }

    /** I pallini del grafico grande, nello stesso ordine delle sedute. */
    public List<SmoothPath.Point> dots() {
        return points(LEFT, RIGHT, TOP, BOTTOM);
    }

    public SmoothPath.Point lastDot() {
        List<SmoothPath.Point> tutti = dots();
        return tutti.get(tutti.size() - 1);
    }

    private List<SmoothPath.Point> points(double left, double right, double top, double bottom) {
        int n = sessions.size();
        List<SmoothPath.Point> out = new java.util.ArrayList<>(n);
        // Ogni seduta al suo giorno (22/11, la regola dei grafici): una accanto all'altra, tre settimane di pausa erano un
        // passo come gli altri. Sedute tutte nello stesso istante: a passi uguali.
        long span = n < 2 ? 0 : java.time.Duration.between(sessions.get(0).when(), sessions.get(n - 1).when()).getSeconds();
        for (int i = 0; i < n; i++) {
            double share = n == 1 ? 0.5 : span <= 0 ? i / (n - 1.0)
                    : java.time.Duration.between(sessions.get(0).when(), sessions.get(i).when()).getSeconds() / (double) span;
            double x = left + (right - left) * share;
            out.add(new SmoothPath.Point(x, y(sessions.get(i).kg(), top, bottom)));
        }
        return out;
    }

    private double y(BigDecimal kg) {
        return y(kg, TOP, BOTTOM);
    }

    /**
     * Dove cade un carico nel riquadro.
     *
     * <p>La scala ha un margine sopra e sotto invece di appoggiarsi al minimo e al massimo: con
     * dieci sedute allo stesso carico la linea starebbe schiacciata contro un bordo, e un andamento
     * piatto si legge meglio in mezzo. Quando tutti i carichi sono uguali la scala si apre di un
     * chilo per parte — dividere per zero darebbe una linea che non c'è.
     */
    private double y(BigDecimal kg, double top, double bottom) {
        BigDecimal basso = min();
        BigDecimal alto = max();
        double intervallo = alto.subtract(basso).doubleValue();
        if (intervallo <= 0) {
            return (top + bottom) / 2;
        }
        double quota = kg.subtract(basso).doubleValue() / intervallo;
        return bottom - (bottom - top) * quota;
    }

    /** Il carico più basso fra quelli fatti. */
    private BigDecimal lowest() {
        return sessions.stream().map(Session::kg).min(BigDecimal::compareTo).orElseThrow();
    }

    /** Il carico più alto fra quelli fatti. */
    private BigDecimal highest() {
        return sessions.stream().map(Session::kg).max(BigDecimal::compareTo).orElseThrow();
    }

    /** Il minimo della scala: il carico più basso meno un margine. */
    private BigDecimal min() {
        return lowest().subtract(margin());
    }

    private BigDecimal max() {
        return highest().add(margin());
    }

    /** Un decimo dell'escursione, e mai meno di mezzo chilo. */
    private BigDecimal margin() {
        BigDecimal decimo = highest().subtract(lowest())
                .divide(new BigDecimal("10"), 2, RoundingMode.HALF_UP);
        return decimo.compareTo(new BigDecimal("0.5")) < 0 ? new BigDecimal("0.5") : decimo;
    }

    private static String label(BigDecimal kg, Locale locale) {
        return kg.setScale(kg.stripTrailingZeros().scale() > 0 ? 1 : 0, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString().replace('.', decimalSeparator(locale));
    }
}
