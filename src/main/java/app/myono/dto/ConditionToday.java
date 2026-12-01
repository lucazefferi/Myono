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
 */
public record ConditionToday(List<Reason> reasons, Set<Source> missing, java.time.Instant checkUp,
        boolean checkUpToday) {

    /** Le sottrazioni non vanno oltre questo, tutte insieme: il carico resta la base. */
    public static final int MOST = 30;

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
        /** Il dolore aperto più forte, nella fascia media (3-5) e in quella forte (6-10) di {@code PainAdaptation.Band}. */
        PAIN_MODERATE(5), PAIN_STRONG(10),
        /** Un infortunio aperto. */
        INJURY(10);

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
        this(reasons, missing, null, !missing.contains(Source.CHECK_UP));
    }

    /** Quanto toglie oggi, al più {@link #MOST}. */
    public int points() {
        return Math.min(MOST, reasons.stream().mapToInt(Reason::points).sum());
    }

    /** Se manca qualcosa, per la riga della «?». */
    public boolean misses(Source source) {
        return missing.contains(source);
    }

    /** Le fonti mancanti nell'ordine in cui la «?» le nomina. */
    public List<Source> missingInOrder() {
        return List.of(Source.values()).stream().filter(missing::contains).toList();
    }
}
