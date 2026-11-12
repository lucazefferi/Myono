package app.myono.model;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Per cosa e' un piano di allenamento. Il modulo ne fa scegliere uno.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): prima <i>«selezione multipla: gara, rientro da un
 * infortunio, rientro a un'attivita' [...] allenamento generico, voglio migliorare in una disciplina,
 * voglio migliorare in uno sport»</i>, e lo stesso giorno, visto il modulo: <i>«deve aprire un menu a
 * tendina dove poter selezionare una sola opzione [...] migliorare in una disciplina e migliorare in
 * uno sport sono la stessa cosa, lasciare solo migliorare in uno sport. Dopodiche' deve rimanere gara,
 * rientro da un infortunio, rientro a un'attivita' e basta»</i>. V130 ha riscritto le righe dei due
 * scopi tolti.
 *
 * <p>Separato da {@link RaceGoal}: quello dice quale gara il generatore sa contare in Java, questo
 * dice cosa vuole l'atleta. Un piano «Gara» verso un 10 km ha questo scopo e nessun RaceGoal, perche'
 * Periodisation conta maratona, mezza e Hyrox e basta.
 *
 * <p>Si salva come elenco separato da virgole ({@code macro_cycles.purposes}): il modulo ne manda uno,
 * ma un piano fuso in un altro porta gli scopi di tutti e due. Il {@code CHECK} di V130 accetta questi
 * quattro nomi e nessun altro: un quinto valore va anche li', in una migrazione nuova.
 */
public enum PlanPurpose {

    /** Una gara o un test: una data verso cui si arriva freschi. */
    RACE,

    /** Il rientro dopo un infortunio: il carico riparte dal basso. */
    INJURY_RETURN,

    /** Riprendere un'attivita' o una disciplina lasciata, senza un infortunio di mezzo. */
    ACTIVITY_RETURN,

    /**
     * Migliorare in uno sport: una disciplina di Hybrx (la corsa, il nuoto, la palestra) o uno sport che
     * non lo e' (il tennis, il padel), scritto dall'atleta.
     */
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

    /** Dalla colonna: {@code "RACE,IMPROVE_SPORT"}. */
    public static Set<PlanPurpose> fromColumn(String column) {
        return column == null ? EnumSet.noneOf(PlanPurpose.class)
                : parse(Arrays.asList(column.split(",")));
    }

    /** Alla colonna, nell'ordine dell'enum. Vuoto non si scrive: vedi {@code MacroCycle}. */
    public static String toColumn(Set<PlanPurpose> purposes) {
        return EnumSet.copyOf(purposes).stream().map(Enum::name).collect(Collectors.joining(","));
    }
}
