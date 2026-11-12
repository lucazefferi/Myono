package app.myono.dto;

import java.util.List;

/**
 * Le sedute ancora aperte, già divise per settimana.
 *
 * <p><b>Perché questo tipo esiste.</b> Prima era una {@code List<PlannedSessionView>} che copriva da
 * oggi alla domenica della settimana <em>prossima</em> — un orizzonte lungo di proposito, così un
 * piano accettato di sabato si vede il giorno stesso — e il javadoc del metodo dichiarava
 * l'ambiguità per iscritto: <i>"Which week each of these sessions belongs to is decided by whoever
 * reads the list"</i>. Nominava anche il lettore che filtrava.
 *
 * <p>I lettori però erano quattro, e il javadoc ne nominava uno. Quello sotto l'anello non filtrava,
 * e l'atleta si è sentito dire che le sedute di lunedì prossimo erano <i>"da coprire entro oggi per
 * completare la settimana"</i>. Riferito così: <i>"continua a conteggiare le sedute previste che è
 * settimana prossima come dovute in questa"</i>.
 *
 * <p><b>La correzione non è un altro filtro, è togliere la scelta.</b> Da qui non esce nessuna lista
 * che contenga tutte e due le settimane senza che chi la prende lo abbia chiesto: ci sono
 * {@link #thisWeek()} e {@link #nextWeek()}, e dimenticarsi di dividere non compila più. Chi ha
 * davvero bisogno di entrambe chiama {@link #all()}, che è un gesto deliberato e si vede nel diff.
 *
 * <p>È la prima delle tre mosse proposte nell'audit del 13 settembre — <i>"le finestre temporali nel
 * tipo, non nel nome del metodo"</i> — ed è stata scelta per prima perché chiude una classe di
 * difetto che si era ripresentata quattro volte senza chiedere di decidere niente sul resto.
 *
 * @param thisWeek le sedute aperte da oggi alla domenica di questa settimana: quello che la
 *     settimana in corso ancora deve
 * @param nextWeek quelle già prenotate dopo quella domenica: un impegno preso, mai un arretrato
 */
public record OpenSessions(List<PlannedSessionView> thisWeek, List<PlannedSessionView> nextWeek) {

    public OpenSessions {
        thisWeek = List.copyOf(thisWeek);
        nextWeek = List.copyOf(nextWeek);
    }

    /** Nessuna seduta aperta, in nessuna delle due settimane. */
    public static OpenSessions none() {
        return new OpenSessions(List.of(), List.of());
    }

    /**
     * Tutte e due le settimane insieme.
     *
     * <p>Esiste perché qualche lettore le vuole davvero entrambe — il pianificatore, che deve sapere
     * cosa c'è già in calendario per non riproporlo, qualunque settimana sia. Ha un nome suo perché
     * chiamarlo sia una decisione: era la mancanza di questa decisione il difetto.
     */
    public List<PlannedSessionView> all() {
        return java.util.stream.Stream.concat(thisWeek.stream(), nextWeek.stream()).toList();
    }

    public boolean isEmpty() {
        return thisWeek.isEmpty() && nextWeek.isEmpty();
    }
}
