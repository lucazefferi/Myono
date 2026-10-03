package app.hybrx.model;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Per cosa e' un piano di allenamento. Se ne sceglie piu' d'uno.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«gli viene chiesto immediatamente per cosa e' quel piano
 * di allenamento, quindi selezione multipla: gara, rientro da un infortunio, rientro a un'attivita',
 * rientro in una disciplina, allenamento generico, voglio migliorare in una disciplina, voglio
 * migliorare in uno sport»</i>. Il rientro a un'attivita' e quello in una disciplina sono un valore
 * solo: e' la stessa domanda - riprendere una cosa lasciata - e due caselle quasi uguali sono una
 * scelta che nessuno sa fare.
 *
 * <p>Separato da {@link RaceGoal}: quello dice quale gara il generatore sa contare in Java, questo
 * dice cosa vuole l'atleta. Un piano «Gara» verso un 10 km ha questo scopo e nessun RaceGoal, perche'
 * Periodisation conta maratona, mezza e Hyrox e basta.
 *
 * <p>Si salva come elenco separato da virgole ({@code macro_cycles.purposes}), e il {@code CHECK} di
 * V128 accetta questi sei nomi e nessun altro: un settimo valore va anche li', nella stessa migrazione.
 */
public enum PlanPurpose {

    /** Una gara o un test: una data verso cui si arriva freschi. */
    RACE,

    /** Il rientro dopo un infortunio: il carico riparte dal basso. */
    INJURY_RETURN,

    /** Riprendere un'attivita' o una disciplina lasciata, senza un infortunio di mezzo. */
    ACTIVITY_RETURN,

    /** Allenarsi bene, senza una data e senza una disciplina da spingere. */
    GENERAL,

    /** Migliorare in una disciplina che si allena gia': la corsa, il nuoto, la palestra. */
    IMPROVE_DISCIPLINE,

    /** Migliorare in uno sport che non e' una disciplina di Hybrx: il tennis, il calcio, il padel. */
    IMPROVE_SPORT;

    /** Il suffisso della chiave nei messaggi: {@code trainingPlan.purpose.race} e i suoi fratelli. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Dalla colonna o dal modulo all'insieme, ignorando quello che non si riconosce.
     *
     * <p>Un valore inatteso si ignora, mai salvato e mai rimandato indietro: e' la regola di questa
     * applicazione per quello che arriva da un modulo. L'ordine e' quello dell'enum, non quello
     * scritto, cosi' la colonna dice la stessa cosa nello stesso modo.
     */
    public static Set<PlanPurpose> parse(Iterable<String> raw) {
        EnumSet<PlanPurpose> found = EnumSet.noneOf(PlanPurpose.class);
        if (raw == null) {
            return found;
        }
        for (String one : raw) {
            if (one == null || one.isBlank()) {
                continue;
            }
            String wanted = one.trim().toUpperCase(Locale.ROOT);
            Arrays.stream(values()).filter(purpose -> purpose.name().equals(wanted))
                    .findFirst().ifPresent(found::add);
        }
        return found;
    }

    /** Dalla colonna: {@code "RACE,GENERAL"}. */
    public static Set<PlanPurpose> fromColumn(String column) {
        return column == null ? EnumSet.noneOf(PlanPurpose.class)
                : parse(Arrays.asList(column.split(",")));
    }

    /** Alla colonna, nell'ordine dell'enum. Vuoto non si scrive: vedi {@code MacroCycle}. */
    public static String toColumn(Set<PlanPurpose> purposes) {
        return EnumSet.copyOf(purposes).stream().map(Enum::name).collect(Collectors.joining(","));
    }
}
