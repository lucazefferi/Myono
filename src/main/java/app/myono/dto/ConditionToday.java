package app.myono.dto;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Quello che il carico non vede, e che la condizione toglie: il sonno, il check-up, i passi, i dolori e gli infortuni.
 *
 * <p>Luca, 29/10: <i>«Condizione deve sempre considerare anche sonno, check-up, trend passi e macro assunti»</i>. Fino ad
 * allora l'anello era il carico da solo (la settimana e la fatica degli ultimi tre giorni), e una notte da cinque ore non
 * lo muoveva di un punto. I numeri li ha proposti Claude e li ha approvati Luca lo stesso giorno
 * ({@code docs/lavoro/SETTIMANA-ADATTIVA.md} §3.0); li può rivedere Davide, e stanno qui, uno per motivo.
 *
 * <p><b>Dal 07/11 senza i pasti, e con i dolori e gli infortuni</b> (Luca, sulla condizione nuova: <i>«In assenza di
 * dolori, infortuni [...] No, le calorie lasciamole fuori»</i>): i pasti di ieri non tolgono più niente, un dolore aperto
 * di fascia media o forte e un infortunio aperto sì.
 *
 * <p><b>Dal 30/12 anche i pasti, ma solo come «Energia istantanea»</b> (Davide: <i>«Energia verde -0 condizione, arancione -5,
 * rossa -10. Grigia -0»</i>): quello che si è mangiato fra ieri e oggi contro quello che si è bruciato, dentro al tetto.
 *
 * <p>Li calcola {@code Condition}; li sottrae {@link DashboardSummary#readiness()}, così l'anello, la frase sotto, la «?»
 * e i coach dicono la stessa cifra.
 *
 * @param reasons i motivi di oggi, ognuno con i suoi punti
 * @param missing le fonti che oggi non dicono niente: non tolgono niente, e la «?» lo dice invece di nasconderlo
 * @param checkUp quando è stato salvato il check-up che la condizione ha letto, o null senza: lo legge l'impronta dei
 *                consigli della home ({@link DashboardSummary#factsFingerprint()}), perché ogni check-up li faccia
 *                riscrivere subito (04/11)
 * @param checkUpToday se quel check-up è di oggi (01/12): quello di ieri vale ancora per la fatica e l'indolenzimento, non
 *                per il sonno, e «Cosa ho guardato» non lo dice «in ordine» come se fosse fatto
 * @param pain    il numero del dolore aperto più forte, da 0 (nessuno) a 10: toglie {@link #PER_PAIN_POINT} punti per punto,
 *                fuori da {@link #MOST} (01/12)
 * @param energy  «Energia istantanea», per la sua tessera, o null dove non c'è: senza peso e senza dispositivo. Non è fra le
 *                {@link Source}: i pasti non scritti la portano a «In attesa», e l'impronta dei consigli della home, che legge
 *                le fonti mancanti, li farebbe riscrivere al modello ogni volta
 */
public record ConditionToday(List<Reason> reasons, Set<Source> missing, java.time.Instant checkUp,
        boolean checkUpToday, int pain, InstantEnergy.State energy) {

    /**
     * Le sottrazioni del sonno, del check-up, dei passi, dell'energia e dell'infortunio non vanno oltre questo, tutte insieme: il carico resta
     * la base. Il dolore no (01/12): ha la sua regola, {@link #PER_PAIN_POINT}.
     */
    public static final int MOST = 30;

    /**
     * Quanto toglie ogni punto del dolore aperto più forte (01/12, Luca: <i>«ogni punto di dolore toglie 5 punti dalla
     * condizione totale»</i>, poi <i>«3 punti per ogni grado di dolore e infortunio deve rimanere come prima»</i>: un dolore a 10
     * toglie 30, a 8 ne toglie 24). Fino ad allora un dolore da 3 a 5
     * toglieva 5 punti e uno da 6 a 10 ne toglieva 10, dentro al tetto di trenta: Davide con il polpaccio a 8 era a 83,
     * «Pronto a spingere» (oggi «Ottima»). Non guarda né il tipo né la zona del dolore: deciso così, semplice. L'infortunio
     * resta com'era.
     */
    public static final int PER_PAIN_POINT = 3;

    /**
     * What a fever takes off, outside {@link #MOST} (02/01): with one nobody trains, so even who is at 100 goes down to «Bassa».
     * Inside the cap a short night and an injury would have hidden it.
     */
    public static final int FEVER_POINTS = 70;

    public ConditionToday {
        reasons = List.copyOf(reasons);
        missing = missing.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(missing));
    }

    /**
     * Le fonti che possono mancare. La motivazione del check-up non c'è: non è un dato del corpo (§3.0). I dolori e gli
     * infortuni non mancano mai: o ci sono, o no.
     */
    public enum Source { SLEEP, CHECK_UP, STEPS }

    /** Un motivo e quanto toglie. Di una fonte vale un motivo solo, il più grave: cinque ore sono «sotto le 5», non tre righe. */
    public enum Reason {
        SLEEP_UNDER_7(5), SLEEP_UNDER_6(10), SLEEP_UNDER_5(15),
        /** Senza il telefono, la qualità del sonno del check-up: 2 su 5, e 1 su 5. */
        SLEEP_QUALITY_2(5), SLEEP_QUALITY_1(10),
        FATIGUE_4(5), FATIGUE_5(10),
        /** L'indolenzimento generale, 4 o 5 su 5. Le zone vanno nel dolore equivalente della settimana adattiva. */
        SORENESS(5),
        /** Tre giorni oltre il 150% dei passi soliti e sopra i 15.000: carico che l'allenamento non registra. */
        STEPS_SPIKE(5),
        /**
         * Il dolore aperto più forte, nella fascia lieve (1-2), media (3-5) e forte (6-10) di {@code PainAdaptation.Band}: dicono
         * quale, e i punti li toglie il numero ({@link ConditionToday#pain}), fuori dal tetto. Per questo qui valgono zero.
         */
        PAIN_MILD(0), PAIN_MODERATE(0), PAIN_STRONG(0),
        /** Un infortunio aperto: com'era, dentro al tetto (01/12, Luca: «infortunio deve rimanere come prima»). */
        INJURY(10),
        /** «Energia istantanea» gialla e rossa (30/12, Davide); verde e grigia non tolgono niente. */
        ENERGY_LOW(5), ENERGY_EMPTY(10),
        /** A fever written in the check-up (02/01, Davide): {@link ConditionToday#FEVER_POINTS}, outside the cap, so zero here. */
        FEVER(0);

        private final int points;

        Reason(int points) {
            this.points = points;
        }

        public int points() {
            return points;
        }
    }

    /** Niente da togliere e niente detto mancante: chi non ha letto le fonti, come le prove del solo carico. */
    public static ConditionToday none() {
        return new ConditionToday(List.of(), Set.of());
    }

    /**
     * Senza il momento del check-up: chi non l'ha letto, come le prove. Un check-up che non manca si prende per quello di
     * oggi, come prima del 01/12.
     */
    public ConditionToday(List<Reason> reasons, Set<Source> missing) {
        this(reasons, missing, null, !missing.contains(Source.CHECK_UP), 0);
    }

    /** Without the energy: who did not read it. */
    public ConditionToday(List<Reason> reasons, Set<Source> missing, java.time.Instant checkUp, boolean checkUpToday,
            int pain) {
        this(reasons, missing, checkUp, checkUpToday, pain, null);
    }

    /**
     * Se il check-up di oggi c'è: uno salvato, e di oggi. Una regola sola per il commento in testa che lo aspetta e per il posto
     * del commento sulla Home (26/12), che fino ad allora diceva «Compila il check-up» anche a check-up fatto.
     */
    public boolean checkedInToday() {
        return checkUp != null && checkUpToday;
    }

    /** Quanto toglie oggi: il resto al più {@link #MOST}, più il dolore, {@link #PER_PAIN_POINT} per punto, e la febbre. */
    public int points() {
        return Math.min(MOST, reasons.stream().mapToInt(Reason::points).sum()) + painPoints()
                + (fever() ? FEVER_POINTS : 0);
    }

    /** Whether the check-up says the athlete has a fever. */
    public boolean fever() {
        return has(Reason.FEVER);
    }

    /** Quanto toglie il dolore aperto più forte. */
    public int painPoints() {
        return PER_PAIN_POINT * Math.max(0, Math.min(10, pain));
    }

    /** Se manca qualcosa, per la riga della «?». */
    public boolean misses(Source source) {
        return missing.contains(source);
    }

    /**
     * One instrument of the condition sheet (30/12; a tile until then): what it is, its icon, how it stands and the word that
     * says so, all without points.
     *
     * @param part  SLEEP, CHECK_UP, ENERGY, PAIN or STEPS: the suffix of its name
     * @param icon  the icon it wears
     * @param state fine, halfway, weighing on today, or saying nothing
     * @param word  the suffix of the word under the name
     * @param share how much of it is in order, the part of its ring that is lit: a rough step for each reason, never its points
     */
    public record Tile(String part, String icon, State state, String word, double share) {

        public enum State { FINE, HALFWAY, WEIGHS, MISSING }

        private static Tile fine(String part, String icon, String word) {
            return new Tile(part, icon, State.FINE, word, 1);
        }

        private static Tile missing(String part, String icon, String word) {
            return new Tile(part, icon, State.MISSING, word, 0);
        }

        /** The ticks of its ring: see {@link RingTicks}. */
        public String lit() {
            return RingTicks.lit(share);
        }
    }

    private static final double MOST_OF_IT = .7;
    private static final double HALF_OF_IT = .45;
    private static final double LITTLE_OF_IT = .2;

    /**
     * Sleep, check-up, energy and pains: what weighs wins over what is missing, and each part names what weighs. The steps
     * have a tile only on the days they take something off, or the sheet would hide it (30/12, Davide: «Togli passi»).
     */
    public List<Tile> tiles() {
        return java.util.stream.Stream.concat(leftTiles().stream(), rightTiles().stream()).toList();
    }

    /** The instruments on the left of the body: the sleep, the energy, and the steps on the days they weigh. */
    public List<Tile> leftTiles() {
        List<Tile> tiles = new java.util.ArrayList<>(List.of(sleepTile()));
        if (energy != null) {
            tiles.add(energyTile());
        }
        if (has(Reason.STEPS_SPIKE)) {
            tiles.add(new Tile("STEPS", "steps", Tile.State.WEIGHS, "STEPS_SPIKE", HALF_OF_IT));
        }
        return List.copyOf(tiles);
    }

    /** The instruments on its right: the check-up and the pains. */
    public List<Tile> rightTiles() {
        return List.of(checkUpTile(), painTile());
    }

    private Tile energyTile() {
        String word = "ENERGY_" + energy.name();
        return switch (energy) {
            case READY -> Tile.fine("ENERGY", "bolt", word);
            case LOW -> new Tile("ENERGY", "bolt", Tile.State.HALFWAY, word, MOST_OF_IT);
            case EMPTY -> new Tile("ENERGY", "bolt", Tile.State.WEIGHS, word, LITTLE_OF_IT);
            case UNKNOWN -> Tile.missing("ENERGY", "bolt", word);
        };
    }

    private Tile sleepTile() {
        for (Reason reason : List.of(Reason.SLEEP_UNDER_5, Reason.SLEEP_UNDER_6, Reason.SLEEP_UNDER_7)) {
            if (has(reason)) {
                return new Tile("SLEEP", "moon", Tile.State.WEIGHS, "SLEEP_SHORT", reason == Reason.SLEEP_UNDER_5 ? LITTLE_OF_IT
                        : reason == Reason.SLEEP_UNDER_6 ? HALF_OF_IT : MOST_OF_IT);
            }
        }
        if (has(Reason.SLEEP_QUALITY_1, Reason.SLEEP_QUALITY_2)) {
            return new Tile("SLEEP", "moon", Tile.State.WEIGHS, "SLEEP_POOR", has(Reason.SLEEP_QUALITY_1) ? LITTLE_OF_IT : HALF_OF_IT);
        }
        return misses(Source.SLEEP) ? Tile.missing("SLEEP", "moon", "MISSING") : Tile.fine("SLEEP", "moon", "FINE");
    }

    private Tile checkUpTile() {
        if (fever()) {
            return new Tile("CHECK_UP", "pulse", Tile.State.WEIGHS, "FEVER", LITTLE_OF_IT);
        }
        if (has(Reason.FATIGUE_4, Reason.FATIGUE_5)) {
            return new Tile("CHECK_UP", "pulse", Tile.State.WEIGHS, "FATIGUE", has(Reason.FATIGUE_5) ? LITTLE_OF_IT : HALF_OF_IT);
        }
        if (has(Reason.SORENESS)) {
            return new Tile("CHECK_UP", "pulse", Tile.State.WEIGHS, "SORENESS", HALF_OF_IT);
        }
        if (misses(Source.CHECK_UP)) {
            return Tile.missing("CHECK_UP", "pulse", "MISSING");
        }
        return checkUpToday ? Tile.fine("CHECK_UP", "pulse", "DONE") : Tile.missing("CHECK_UP", "pulse", "YESTERDAY");
    }

    private Tile painTile() {
        for (Reason reason : List.of(Reason.INJURY, Reason.PAIN_STRONG, Reason.PAIN_MODERATE, Reason.PAIN_MILD)) {
            if (has(reason)) {
                return new Tile("PAIN", "heart", Tile.State.WEIGHS, reason.name(), reason == Reason.PAIN_MILD ? MOST_OF_IT
                        : reason == Reason.PAIN_MODERATE ? HALF_OF_IT : LITTLE_OF_IT);
            }
        }
        return Tile.fine("PAIN", "heart", "NONE");
    }

    private boolean has(Reason... any) {
        return java.util.Arrays.stream(any).anyMatch(reasons::contains);
    }

    /** Le fonti mancanti nell'ordine in cui la «?» le nomina. */
    public List<Source> missingInOrder() {
        return List.of(Source.values()).stream().filter(missing::contains).toList();
    }
}
