package app.myono.dto;

import java.util.List;

import app.myono.model.SportType;

/**
 * La carta del controllo del mattino sulla home (fase C della settimana adattiva, docs/lavoro/SETTIMANA-ADATTIVA.md §5.3; il
 * mock approvato da Luca il 29/10 con «Fai B e C»): cosa cambia oggi e perché, cosa è stato guardato, e i due comandi.
 *
 * @param condition   il numero dell'anello
 * @param heading     «Oggi alleggerisco una seduta», «Oggi è meglio saltare il lungo»
 * @param whyHtml     il perché, a parole: dal modello passato dai controlli di ogni sua risposta, o la frase fissa di Java,
 *                    tutte e due già in HTML sicuro
 * @param changes     le sedute di oggi che cambiano
 * @param looked      «Cosa ho guardato»: una riga per fonte, in un ordine fisso
 * @param fingerprint i fatti e i passi di questa proposta, in breve: «Approva» applica solo se ricalcolando è la stessa
 * @param conflict    «Il piano non torna», quando oggi salta il lungo o le ripetute del piano (fase B2); null se no
 */
public record MorningCard(int condition, String heading, String whyHtml, List<Change> changes, List<Looked> looked,
        String fingerprint, PlanConflict conflict) {

    /** Senza il riquadro. */
    public MorningCard(int condition, String heading, String whyHtml, List<Change> changes, List<Looked> looked,
            String fingerprint) {
        this(condition, heading, whyHtml, changes, looked, fingerprint, null);
    }

    public MorningCard {
        changes = List.copyOf(changes);
        looked = List.copyOf(looked);
    }

    /**
     * Una seduta che cambia.
     *
     * @param day    «Oggi · giovedì 29»
     * @param before com'era («8 km»), solo quando si alleggerisce
     * @param after  com'è («6 km»), o il nome della seduta quando salta
     * @param badge  «più corta», «salta»: a parole, mai la percentuale (02/11)
     * @param sub    perché, in corto: «Quadricipite lavorato ieri · condizione 42»
     */
    public record Change(SportType sport, String day, String before, String after, String badge, boolean skip,
            String sub) {

        public String icon() {
            return SportType.iconFor(sport == null ? null : sport.name());
        }
    }

    /** Se una fonte ha pesato sulla decisione, se era in ordine, o se mancava. */
    public enum State {
        WEIGHS, OK, MISSING
    }

    /**
     * Una riga di «Cosa ho guardato».
     *
     * @param key  la fonte: {@code load}, {@code sleep}, {@code condition}, {@code checkup}, {@code pain}, {@code meals},
     *             {@code steps}; il nome lo dà {@code morning.looked.<key>}
     * @param text cosa ha visto, a parole
     */
    public record Looked(String key, String text, State state) {

        public String stateClass() {
            return "is-" + state.name().toLowerCase(java.util.Locale.ROOT);
        }
    }
}
