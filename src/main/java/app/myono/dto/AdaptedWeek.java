package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import app.myono.model.SportType;

/**
 * Una settimana del piano a lungo termine e la stessa messa nei giorni dell'atleta, per l'anteprima di «Riorganizza la
 * settimana» e per la chat (Luca, 29/10: «La settimana deve di default [essere] caricata con le attività previste dal piano a
 * lungo termine, modificata in base alle disponibilità dell'utente [...] Deve essere evidente all'utente l'adattività dei
 * piani»). Nata sotto la pagina «Stile di vita e orari», che se n'è andata il 13/11.
 *
 * <p>Due file, come il mock B approvato lo stesso giorno: il piano sopra, la settimana adattata sotto, e un collegamento per
 * ogni seduta spostata. Ogni spostamento ha un aspetto suo ({@link #LOOKS}: una tinta dell'accento dalla più chiara alla più
 * scura, e un tratto - pieno, tratteggiato, a punti, tratto e punto), nell'ordine dei giorni di partenza; il giorno lasciato
 * nel piano e quello d'arrivo portano la sua tinta. Toccando un giorno si accendono i suoi cambiamenti e si legge il perché,
 * scritto a parole da Java.
 *
 * @param plan        i sette giorni del piano, da lunedì
 * @param adapted     i sette giorni come diventano
 * @param changes     i cambiamenti, nell'ordine in cui la pagina li disegna
 * @param fingerprint i passi che la pagina mostra, in breve: la conferma ricalcola e applica solo se sono ancora quelli
 * @param conflict    «Il piano non torna», quando una seduta chiave salta (fase B2, seconda parte); null se no
 * @param compromises le regole che anche la settimana migliore non rispetta, come chiavi della frase (M5, 01/11): dette sotto i
 *                    perché, come in chat; vuoto quando le rispetta tutte
 * @param advice      i consigli per un giorno con meno tempo di quanto chiede la palestra che ci resta, già a parole (13/11, Luca:
 *                    «le schede che hai in programma sono più lunghe, fai solo gli esercizi principali»): la palestra non cambia
 *                    nel calendario, quindi non è un cambiamento, ed è detta sotto i perché; vuoto senza minuti detti
 */
public record AdaptedWeek(LocalDate monday, List<Day> plan, List<Day> adapted, List<Change> changes,
        String fingerprint, PlanConflict conflict, List<String> compromises, List<String> advice) {

    /** Senza i consigli dei giorni con meno tempo: com'era fino al 13/11. */
    public AdaptedWeek(LocalDate monday, List<Day> plan, List<Day> adapted, List<Change> changes, String fingerprint,
            PlanConflict conflict, List<String> compromises) {
        this(monday, plan, adapted, changes, fingerprint, conflict, compromises, List.of());
    }

    /** Senza i compromessi: com'era fino al 01/11. */
    public AdaptedWeek(LocalDate monday, List<Day> plan, List<Day> adapted, List<Change> changes, String fingerprint,
            PlanConflict conflict) {
        this(monday, plan, adapted, changes, fingerprint, conflict, List.of());
    }

    /** Senza il riquadro: la settimana che il piano tiene intera. */
    public AdaptedWeek(LocalDate monday, List<Day> plan, List<Day> adapted, List<Change> changes, String fingerprint) {
        this(monday, plan, adapted, changes, fingerprint, null);
    }

    /**
     * Una durata nelle frasi dell'anteprima: «1 h 30′», e sotto l'ora i minuti soli («45′»), perché un giorno stretto a parole
     * lo è («giovedì ho mezz'ora»). Stava sui giorni degli orari fino al 13/11, quando le ore erano le loro.
     */
    public static String longLabel(int minutes) {
        if (minutes < 60) {
            return minutes + "′";
        }
        return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + "′");
    }

    /**
     * Gli aspetti delle linee: {@code c0} quello di base, gli altri per le linee che si incrociano ({@link #looksFor}).
     */
    public static final List<String> LOOKS = List.of("c0", "c1", "c2", "c3");

    /**
     * L'aspetto di ogni linea (07/11, Luca: <i>«Quando le linee non si intersecano devono essere uguali, solo quelle che
     * incrociano cambiano colore e pattern»</i>). Fino ad allora ogni spostamento prendeva il suo in ordine, e mercoledì →
     * sabato e sabato → domenica, che non si toccano, avevano tinta e tratto diversi.
     *
     * <p>Una linea che non incrocia nessuna ha {@code c0}. Una che ne incrocia prende il primo fra {@code c1}..{@code c3} che
     * nessuna delle linee che incrocia ha già; oltre tre incroci a vicenda si ricomincia, e il tocco distingue. Due linee si
     * incrociano quando partono e arrivano in ordine opposto; due che partono o arrivano nello stesso giorno si toccano lì, e
     * non si incrociano.
     *
     * @param lines da quale colonna a quale, nell'ordine in cui la pagina le disegna
     * @return gli aspetti, nello stesso ordine
     */
    public static List<String> looksFor(List<int[]> lines) {
        int n = lines.size();
        String[] looks = new String[n];
        for (int i = 0; i < n; i++) {
            java.util.Set<String> taken = new java.util.HashSet<>();
            boolean crosses = false;
            for (int j = 0; j < n; j++) {
                if (j != i && crossing(lines.get(i), lines.get(j))) {
                    crosses = true;
                    if (looks[j] != null) {
                        taken.add(looks[j]);
                    }
                }
            }
            if (!crosses) {
                looks[i] = LOOKS.get(0);
                continue;
            }
            String free = LOOKS.subList(1, LOOKS.size()).stream().filter(look -> !taken.contains(look)).findFirst()
                    .orElse(LOOKS.get(1 + i % (LOOKS.size() - 1)));
            looks[i] = free;
        }
        return List.of(looks);
    }

    private static boolean crossing(int[] a, int[] b) {
        return (long) (a[0] - b[0]) * (a[1] - b[1]) < 0;
    }

    public AdaptedWeek {
        plan = List.copyOf(plan);
        adapted = List.copyOf(adapted);
        changes = List.copyOf(changes);
        compromises = compromises == null ? List.of() : List.copyOf(compromises);
        advice = advice == null ? List.of() : List.copyOf(advice);
    }

    /** Che cambiamento è. */
    public enum Op {
        /** Un altro giorno della settimana. */
        MOVE,
        /** Più corta. */
        SHORTEN,
        /** Salta: nessun giorno ha il tempo o il posto. */
        DROP,
        /** Più lunga: un lento che riprende i chilometri persi altrove nella settimana (fase B2, seconda parte). */
        EXTEND,
        /**
         * Torna: una seduta tolta oggi per un dolore che non la carica più, rimessa nel suo giorno o in un altro (07/11). Nel
         * piano si vede barrata, nella settimana dove torna; con un altro giorno ha la sua linea, come uno spostamento.
         */
        BACK
    }

    /**
     * Una seduta in un giorno.
     *
     * @param km      i chilometri, o null
     * @param minutes i minuti, o null
     * @param look    l'aspetto dello spostamento che la tocca, o null
     * @param eased   accorciata: la freccia in basso accanto alla sagoma
     * @param dropped salta: nel piano si vede barrata, nella settimana adattata non c'è
     * @param longer  allungata per recuperare il volume: la freccia in alto
     */
    public record Item(SportType sport, BigDecimal km, Integer minutes, String look, boolean eased, boolean dropped,
            boolean longer) {

        /** Una seduta che non si allunga. */
        public Item(SportType sport, BigDecimal km, Integer minutes, String look, boolean eased, boolean dropped) {
            this(sport, km, minutes, look, eased, dropped, false);
        }

        public String icon() {
            return SportType.iconFor(sport == null ? null : sport.name());
        }

        /**
         * «8 km», «45′», «1h30», «1h05», o niente: la riga corta sotto la sagoma. I minuti dopo l'ora con due cifre: fino al
         * 16/11 una palestra di 65 minuti era «1h5» (Luca: «Correggi le colonne della settimana»).
         */
        public String label(Locale locale) {
            if (km != null && km.signum() > 0) {
                return PlannedSessionView.kilometres(km, locale) + " km";
            }
            if (minutes != null && minutes > 0) {
                return minutes < 60 ? minutes + "′"
                        : minutes / 60 + "h" + (minutes % 60 == 0 ? "" : String.format(Locale.ROOT, "%02d", minutes % 60));
            }
            return "";
        }
    }

    /**
     * Un giorno di una delle due file.
     *
     * @param col     la colonna, da 0 (lunedì) a 6
     * @param items   le sedute, al più due
     * @param look    la tinta del bordo: quella dello spostamento che parte (nel piano) o arriva (nella settimana adattata)
     * @param touches i cambiamenti che il tocco su questo giorno accende, separati da spazi; vuoto se nessuno
     * @param rest    un giorno in cui non si allena (un giorno «no» di un piano, uno tolto in «Riorganizza», o uno che
     *                l'atleta ha detto a parole di non poter usare): solo lui, vuoto, si scrive «riposo». Fino al 30/10 lo
     *                diceva ogni giorno vuoto
     * @param race    una gara segnata quel giorno
     * @param test    un test segnato quel giorno (04/11): come la gara, una data e non una seduta, e si disegna in tutte e
     *                due le file; spostato da una richiesta, nel piano resta dov'era e nella settimana arriva dove va
     */
    public record Day(int col, LocalDate date, List<Item> items, String look, String touches, boolean rest,
            boolean race, boolean test) {

        public Day {
            items = List.copyOf(items);
        }

        /** Un giorno di cui non si sa se è un riposo. */
        public Day(int col, LocalDate date, List<Item> items, String look, String touches) {
            this(col, date, items, look, touches, false);
        }

        /** Un giorno senza una gara. */
        public Day(int col, LocalDate date, List<Item> items, String look, String touches, boolean rest) {
            this(col, date, items, look, touches, rest, false);
        }

        /** Un giorno senza un test. */
        public Day(int col, LocalDate date, List<Item> items, String look, String touches, boolean rest, boolean race) {
            this(col, date, items, look, touches, rest, race, false);
        }

        public boolean hasItems() {
            return !items.isEmpty();
        }

        public boolean hasDropped() {
            return items.stream().anyMatch(Item::dropped);
        }

        public boolean isEased() {
            return items.stream().anyMatch(Item::eased);
        }

        public boolean isLonger() {
            return items.stream().anyMatch(Item::longer);
        }

        public boolean isTouched() {
            return !touches.isEmpty();
        }
    }

    /**
     * Un cambiamento, con il suo perché.
     *
     * @param k     il numero del cambiamento, quello che il tocco accende
     * @param from  la colonna da cui parte
     * @param to    la colonna dove arriva; per {@link Op#SHORTEN} quella dove la seduta finisce (un lento accorciato è
     *              sempre uno spostato), per {@link Op#DROP} la stessa
     * @param look  l'aspetto, per {@link Op#MOVE}; null per gli altri
     * @param title «Il lungo · 18 km»
     * @param why   il perché, a parole
     */
    public record Change(int k, Op op, int from, int to, String look, String title, String why) {

        /**
         * Il tracciato del collegamento, in una scatola larga 700 e alta {@link #LINK_HEIGHT}: da una colonna all'altra, fino in
         * fondo alla scatola, dove comincia la seduta sotto (04/11: senza punta, la linea la tocca).
         */
        public String path() {
            int x1 = from * 100 + 50;
            int x2 = to * 100 + 50;
            return "M" + x1 + " 2 C " + x1 + " 30, " + x2 + " 18, " + x2 + " " + LINK_HEIGHT;
        }
    }

    /** L'altezza della banda dei collegamenti, in punti: quella della scatola del tracciato, e quella del foglio di stile. */
    public static final int LINK_HEIGHT = 48;

    /** I cambiamenti con una linea: gli spostamenti, e le sedute che tornano in un altro giorno. */
    public List<Change> moves() {
        return changes.stream().filter(c -> c.op() == Op.MOVE || (c.op() == Op.BACK && c.from() != c.to())).toList();
    }

    /** Quante sedute spostate, accorciate, saltate: la riga sotto le due file. */
    public long moved() {
        return count(Op.MOVE);
    }

    public long shortened() {
        return count(Op.SHORTEN);
    }

    public long dropped() {
        return count(Op.DROP);
    }

    public long longer() {
        return count(Op.EXTEND);
    }

    /** Quante sedute tolte oggi per un dolore tornano (07/11). */
    public long back() {
        return count(Op.BACK);
    }

    private long count(Op op) {
        return changes.stream().filter(c -> c.op() == op).count();
    }

    public boolean changesNothing() {
        return changes.isEmpty();
    }
}
