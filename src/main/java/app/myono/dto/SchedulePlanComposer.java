package app.myono.dto;

import java.util.List;
import java.util.UUID;

/**
 * La pagina «Nuovo piano» fatto di schede (DA-FARE §37 L2, mock 3 dell'08/10, «Il piano: schede × settimane»): le schede
 * gia' messe nei giorni, la libreria da cui sceglierne altre, le durate con le loro date e le gare che possono esserne
 * la fine. Le date le compone Java; lo script le scambia soltanto, leggendole dal markup.
 *
 * @param entries  le schede della settimana, nell'ordine dei giorni
 * @param library  le schede dell'atleta, per il foglio «Aggiungi una scheda a un giorno»
 * @param weeks    le durate, con le loro date
 * @param races    le gare e i test davanti, con le date che il piano avrebbe finendo li'
 * @param from     l'inizio, per la riga «Da … a …» resa dal server
 * @param to       la fine, per la stessa riga; null per «Sempre», che non ha fine
 * @param foreverFrom l'inizio di un piano «Sempre» (L4), per la sua pastiglia
 */
public record SchedulePlanComposer(List<Entry> entries, List<TrainingPlanView> library, List<WeekOption> weeks,
        List<RaceOption> races, String from, String to, String foreverFrom) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public SchedulePlanComposer {
        entries = entries == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entries));
        library = library == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(library));
        races = races == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(races));
        weeks = weeks == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(weeks));
    }

    /**
     * Una scheda in un giorno.
     *
     * @param index la posizione nell'elenco, per «togli»
     * @param value come torna nel modulo: {@code MONDAY:id}
     */
    public record Entry(int index, String day, String value, TrainingPlanView schedule) {
    }

    /** Una durata: quante settimane, e le date che darebbe senza una gara. */
    public record WeekOption(int weeks, String from, String to) {
    }

    /**
     * Una gara che puo' essere la fine del piano.
     *
     * @param fromByWeeks l'inizio per ogni durata, nell'ordine di {@code weeks}, e per ultimo quello di «Sempre», che
     *                    con una gara vuol dire «da subito fino alla gara»: il piano finisce alla gara e dura quanto
     *                    scelto, o meno se la gara e' piu' vicina
     */
    public record RaceOption(UUID id, String title, String dayLabel, String to, List<String> fromByWeeks) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public RaceOption {
            fromByWeeks = fromByWeeks == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(fromByWeeks));
        }
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }
}
