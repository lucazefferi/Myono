package app.myono.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Una settimana del programma: dove sta nel viaggio, quanto pesa, e cosa c'è dentro.
 *
 * <p><i>"Deve generare un programma di 12 settimane, visionabili una ad una."</i> Questa è una
 * delle dodici.
 *
 * <p>Porta il totale dei chilometri già sommato e non lascia che lo sommi la pagina: è il numero che
 * il maratoneta guarda per primo — <i>"l'ansia numero uno del maratoneta è infortunarsi per
 * sovraccarico"</i> — e un totale calcolato nel template è un totale che la settimana accanto
 * calcola con un arrotondamento diverso.
 */
public record WeekProgramme(CycleWeek week, BigDecimal totalKm, List<PlannedDay> days) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WeekProgramme {
        days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
    }

    /** Quante giornate hanno qualcosa dentro. Il resto è riposo, e il riposo si scrive. */
    public long sessions() {
        return days.stream().filter(day -> !day.isRest()).count();
    }

    public boolean hasKm() {
        return totalKm != null && totalKm.signum() > 0;
    }
}
