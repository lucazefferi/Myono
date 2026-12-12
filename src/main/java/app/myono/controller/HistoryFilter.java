package app.myono.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import app.myono.model.SportType;

/**
 * Le pastiglie dello «Storico allenamenti» (24/10, Luca: «deve essere come la pagina schede, quindi pillole in alto per
 * filtrare»): «Tutti» e una pastiglia per ogni disciplina che lo storico ha, col suo numero, nell'ordine di «Scegli la
 * scheda» ({@link StartChoice#ORDER}) e poi le altre, «Altro allenamento» e «Altro». Una disciplina senza allenamenti non ha la
 * pastiglia: qui non c'e' niente da creare, e un filtro che risponde vuoto e' un tocco perso.
 *
 * @param chips  le discipline, nell'ordine in cui si disegnano
 * @param chosen quella scelta, o {@code null} per «Tutti»
 * @param all    quanti allenamenti in tutto
 */
public record HistoryFilter(List<Chip> chips, SportType chosen, long all) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public HistoryFilter {
        chips = chips == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(chips));
    }

    /** Una pastiglia: la disciplina e quanti allenamenti ha. */
    public record Chip(SportType sport, long count) {

        public String id() {
            return sport.id();
        }

        /** Il nome della chiave della sagoma e della parola ({@code running}). */
        public String key() {
            return sport.name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Le pastiglie da quanti allenamenti ha ogni disciplina.
     *
     * @param asked la disciplina dell'indirizzo; una che non e' una pastiglia - scritta a mano, o la cui ultima riga e'
     *              appena stata cancellata - e' «Tutti», non una pagina vuota
     */
    static HistoryFilter of(Map<SportType, Long> counts, String asked) {
        // Dopo quelle di «Scegli la scheda», le altre nell'ordine dell'enum (oggi «Altro allenamento» e «Altro»): una
        // disciplina che nessun elenco nomina conta lo stesso, o «Tutti» direbbe meno di quello che c'e'.
        // «Altro» resta in fondo anche dopo il 12/12, quando nuoto e bici sono usciti dalle scelte ma restano nello storico.
        List<SportType> order = new ArrayList<>(StartChoice.ORDER);
        order.remove(SportType.OTHER);
        for (SportType sport : SportType.values()) {
            if (!order.contains(sport) && sport != SportType.OTHER) {
                order.add(sport);
            }
        }
        order.add(SportType.OTHER);
        List<Chip> chips = new ArrayList<>();
        SportType chosen = null;
        long all = 0;
        for (SportType sport : order) {
            long count = counts.getOrDefault(sport, 0L);
            all += count;
            if (count > 0) {
                chips.add(new Chip(sport, count));
                if (sport.id().equals(asked)) {
                    chosen = sport;
                }
            }
        }
        return new HistoryFilter(List.copyOf(chips), chosen, all);
    }

    /**
     * Le pastiglie si disegnano da due discipline in su: con una sola «Tutti» e la sua pastiglia direbbero la stessa
     * cosa due volte.
     */
    public boolean shown() {
        return chips.size() > 1;
    }

    /** Quante righe ha l'elenco che si vede: quelle della disciplina scelta, o tutte. */
    public long total() {
        return chosen == null ? all : chips.stream().filter(chip -> chip.sport() == chosen).mapToLong(Chip::count)
                .sum();
    }

    /** L'id della disciplina scelta, per gli indirizzi del pager e della X; {@code null} con «Tutti». */
    public String chosenId() {
        return chosen == null ? null : chosen.id();
    }
}
