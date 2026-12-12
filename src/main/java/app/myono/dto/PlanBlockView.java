package app.myono.dto;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import app.myono.model.HyroxStation;
import app.myono.model.TrainingPlanBlock;

/**
 * Un blocco di una scheda a blocchi, come la pagina lo legge e lo riscrive nei campi (V149, DA-FARE §37 L1): il tipo, il
 * modo delle serie ({@code mode}, le pastiglie «Distanza | Tempo»), la stazione di Hyrox, le serie (V157), ognuna con il
 * suo recupero e come si fa, la misura dei recuperi ({@code recoveryMeasure}, «Il recupero si misura a», V179), e
 * l'esercizio del catalogo che nomina ({@code catalogId}, V251), di cui la pagina chiede il nome al catalogo nella lingua
 * di chi legge; {@code exerciseEn} è il suo nome inglese, per il coach, che legge i blocchi in inglese.
 *
 * <p>I numeri come sono salvati - metri e secondi - e le forme per i campi accanto, scritte come si leggono («1000»,
 * «45:00», «1:30»), perche' salvare senza toccare niente non cambi niente: la regola del carico con la virgola, sui
 * blocchi.
 */
public record PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode,
        HyroxStation station, List<SetView> sets, TrainingPlanBlock.Measure recoveryMeasure, String catalogId,
        String exerciseEn, TrainingPlanBlock.Timing timing, String title, String how) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PlanBlockView {
        sets = sets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sets));
    }

    /** A block without words (V285): every sport but another one. */
    public PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode, HyroxStation station,
            List<SetView> sets, TrainingPlanBlock.Measure recoveryMeasure, String catalogId, String exerciseEn,
            TrainingPlanBlock.Timing timing) {
        this(id, kind, mode, station, sets, recoveryMeasure, catalogId, exerciseEn, timing, null, null);
    }

    /** Un blocco senza il segno del tempo (V273): quelli di prima, e le prove. */
    public PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode, HyroxStation station,
            List<SetView> sets, TrainingPlanBlock.Measure recoveryMeasure, String catalogId, String exerciseEn) {
        this(id, kind, mode, station, sets, recoveryMeasure, catalogId, exerciseEn, null);
    }

    /** Un blocco con i recuperi a tempo: le schede di prima della V179, e le prove. */
    public PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode, HyroxStation station,
            List<SetView> sets) {
        this(id, kind, mode, station, sets, TrainingPlanBlock.Measure.TIME, null, null);
    }

    /** Un blocco che non nomina un esercizio del catalogo: quelli di prima della V251, e le prove. */
    public PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode, HyroxStation station,
            List<SetView> sets, TrainingPlanBlock.Measure recoveryMeasure) {
        this(id, kind, mode, station, sets, recoveryMeasure, null, null);
    }

    /**
     * Una serie del blocco: i metri o i secondi, il passo, e il recupero dopo - i secondi o i metri (V179) - con come si
     * fa.
     */
    public record SetView(Integer distanceM, Integer durationS, String target, Integer recoveryS, Integer recoveryM,
            TrainingPlanBlock.Recovery recoveryMode, Integer reps, java.math.BigDecimal weightKg) {

        /** Una serie con il recupero a tempo e senza il modo. */
        public SetView(Integer distanceM, Integer durationS, String target, Integer recoveryS) {
            this(distanceM, durationS, target, recoveryS, null, null);
        }

        /** Una serie senza ripetizioni né chili (V272). */
        public SetView(Integer distanceM, Integer durationS, String target, Integer recoveryS, Integer recoveryM,
                TrainingPlanBlock.Recovery recoveryMode) {
            this(distanceM, durationS, target, recoveryS, recoveryM, recoveryMode, null, null);
        }

        /** Le ripetizioni come si scrivono nella loro casella: «50», o vuoto. */
        public String repsForInput() {
            return reps == null ? null : String.valueOf(reps);
        }

        /** I chili come si scrivono nella loro casella, con la virgola: «22,5», o vuoto. */
        public String kgForInput() {
            return weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString().replace('.', ',');
        }

        /** «50 × 6 kg», «25 m · 152 kg», «12 rip.»: le ripetizioni e i chili come si leggono, o null senza nessuno dei due. */
        public String load() {
            return BlockFields.load(reps, weightKg);
        }

        /** La misura come si scrive nella sua colonna: «1000» metri, «3:00». */
        public String amountForInput() {
            return distanceM != null ? String.valueOf(distanceM) : BlockFields.clock(durationS);
        }

        /** Il recupero come si scrive nella sua riga: «1:30», «0:45», o i metri, «200». */
        public String recoveryForInput() {
            return recoveryM != null ? String.valueOf(recoveryM) : BlockFields.clock(recoveryS);
        }
    }

    /** Quante serie: le ripetute che «Esegui» scrive nel tracker. */
    public int count() {
        return sets.size();
    }

    /**
     * Se le serie sono tutte uguali - la stessa misura e lo stesso passo - e si dicono con «6 × 1000 m». Il recupero non
     * conta: dopo l'ultima di solito non c'e'.
     */
    public boolean uniform() {
        SetView first = sets.isEmpty() ? null : sets.get(0);
        return first == null || sets.stream().allMatch(set -> Objects.equals(set.distanceM(), first.distanceM())
                && Objects.equals(set.durationS(), first.durationS()) && Objects.equals(set.target(), first.target()));
    }

    /** La chiave del nome del blocco, per «Riordina»: la regola del tracker ({@link BlockFields#titleKey}). */
    public String titleKey(app.myono.model.SportType sport) {
        return BlockFields.titleKey(kind, sets.size(), station, sport);
    }

    /**
     * La misura del blocco, per «Riordina»: «6 × 1000 m», «2 km», «10:00» quando le serie sono uguali; quando non lo sono
     * il totale, «5 km», e la pagina ci mette davanti quante serie ({@link BlockFields#measure}).
     */
    public String measure() {
        if (sets.isEmpty()) {
            return "";
        }
        if (uniform()) {
            return BlockFields.measure(sets.get(0).distanceM(), sets.get(0).durationS(), sets.size());
        }
        return BlockFields.measure(sum(SetView::distanceM), sum(SetView::durationS), 1);
    }

    private Integer sum(java.util.function.Function<SetView, Integer> of) {
        int total = 0;
        for (SetView set : sets) {
            total += of.apply(set) == null ? 0 : of.apply(set);
        }
        return total == 0 ? null : total;
    }
}
