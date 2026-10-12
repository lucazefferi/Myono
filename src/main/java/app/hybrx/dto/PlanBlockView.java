package app.hybrx.dto;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import app.hybrx.model.HyroxStation;
import app.hybrx.model.TrainingPlanBlock;

/**
 * Un blocco di una scheda a blocchi, come la pagina lo legge e lo riscrive nei campi (V149, DA-FARE §37 L1): il tipo, il
 * modo delle serie ({@code mode}, le pastiglie «Distanza | Tempo»), la stazione di Hyrox, le serie (V157) e come si fa il
 * recupero (V165).
 *
 * <p>I numeri come sono salvati - metri e secondi - e le forme per i campi accanto, scritte come si leggono («1000»,
 * «45:00», «1:30»), perche' salvare senza toccare niente non cambi niente: la regola del carico con la virgola, sui
 * blocchi.
 */
public record PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode,
        HyroxStation station, List<SetView> sets, TrainingPlanBlock.Recovery recovery) {

    /** Un blocco senza il modo del recupero (V165): ogni sport tranne corsa e trail, e le schede di prima. */
    public PlanBlockView(UUID id, TrainingPlanBlock.Kind kind, TrainingPlanBlock.Measure mode, HyroxStation station,
            List<SetView> sets) {
        this(id, kind, mode, station, sets, null);
    }

    /** Una serie del blocco: i metri o i secondi, il passo, il recupero dopo. */
    public record SetView(Integer distanceM, Integer durationS, String target, Integer recoveryS) {

        /** La misura come si scrive nella sua colonna: «1000» metri, «3:00». */
        public String amountForInput() {
            return distanceM != null ? String.valueOf(distanceM) : BlockFields.clock(durationS);
        }

        /** Il recupero come si scrive: «1:30», «0:45». */
        public String recoveryForInput() {
            return BlockFields.clock(recoveryS);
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
    public String titleKey(app.hybrx.model.SportType sport) {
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
