package app.myono.dto;

import java.time.DayOfWeek;

/**
 * Un giorno di una settimana: se l'atleta si allena, e chi l'ha detto.
 *
 * <p>Dal 13/11 (Luca: <i>«Togliamo la gestione degli orari [...] le regole sui giorni in cui non mettere allenamenti li prende
 * dalla fase di creazione allenamenti»</i>) un giorno è sì o no, e basta. Il no viene dai giorni «no» dei piani dell'atleta
 * ({@code macro_cycles.unavailable_days}), o da un tocco in «Riorganizza la settimana», che vale solo per quella settimana.
 * Fino ad allora un giorno aveva anche le ore, la disciplina preferita e le ore ricordate da un riposo (V180, V201), scritte in
 * «Stile di vita e orari»: la pagina non c'è più, e le ore non le chiede più nessuno.
 *
 * @param trains  se quel giorno si allena
 * @param touched se l'ha deciso lui in «Riorganizza la settimana», per questa settimana; altrimenti lo dicono i suoi piani
 */
public record DayAvailability(DayOfWeek day, boolean trains, boolean touched) {
}
