package app.myono.dto;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * I sette giorni di una settimana, com'è in vigore: in quali l'atleta si allena, e se l'ha già riorganizzata.
 *
 * <p>Dal 13/11 un giorno lo decide, nell'ordine, il tocco in «Riorganizza la settimana» per quella settimana, poi i giorni «no»
 * dei suoi piani (Luca: <i>«le regole sui giorni in cui non mettere allenamenti li prende dalla fase di creazione
 * allenamenti»</i>). Non c'è più una settimana tipo copiata in avanti dalla pagina degli orari (V180, 29/10): un tocco vale per
 * la sua settimana, e la settimana dopo riparte dai piani.
 *
 * @param monday    il lunedì di questa settimana
 * @param days      i sette giorni, da lunedì
 * @param confirmed se l'atleta l'ha già sistemata con «Applica» in «Riorganizza la settimana»: la carta della Home della domenica
 *                  e del lunedì non la chiede più
 */
public record AvailableWeek(LocalDate monday, List<DayAvailability> days, boolean confirmed) {

    public AvailableWeek {
        days = List.copyOf(days);
    }

    public DayAvailability day(DayOfWeek day) {
        return days.get(day.getValue() - 1);
    }

    /**
     * I giorni in cui non si allena: per il riorganizzatore, per la chat e per i riquadri. Fino al 29/10 c'era anche una scelta
     * fissa in «Come organizzi la settimana», e Luca le ha volute una cosa sola (<i>«unifica i giorni in cui non mi
     * alleno»</i>); dal 13/11 sono i giorni «no» dei piani e i tocchi di «Riorganizza».
     */
    public Set<DayOfWeek> restDays() {
        Set<DayOfWeek> rest = EnumSet.noneOf(DayOfWeek.class);
        days.stream().filter(day -> !day.trains()).map(DayAvailability::day).forEach(rest::add);
        return rest;
    }
}
