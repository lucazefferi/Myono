package app.myono.dto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.model.AppSection;

/**
 * Una proposta del coach in chat, disegnata come la carta della vetrina (16/11, Luca: <i>«deve mostrare sempre così
 * graficamente pulito [...] le sedute che sposta e che modifica [...] e sempre con un rimando link alla sezione
 * apposita»</i>): un titolo breve, una riga per seduta toccata, la settimana con le linee quando le sedute si spostano, e il
 * collegamento alla pagina dove la cosa si vede. Tutto scritto da Java dai passi salvati della proposta, mai dal modello.
 *
 * @param title  il titolo, già nella lingua dell'atleta («Per il dolore cambio così:»)
 * @param rows   le sedute toccate, nell'ordine della proposta
 * @param week   le due file con le frecce di «Riorganizza», solo quando la proposta sposta sedute; null altrimenti
 * @param link   la sezione dove si vede quello che cambia
 * @param linkText le parole del collegamento, nella lingua dell'atleta («Apri il calendario»)
 * @param lead   l'HTML del messaggio prima del riepilogo (già passato dal sanitizer), o vuoto
 * @param tail   l'HTML del messaggio dopo la prima parte del riepilogo, senza la domanda finale: il resto della prosa
 *               di Java (quello che non cambia, le regole, il medico), o vuoto
 * @param inBubble se la carta prende il posto del testo nel fumetto della proposta; falso quando il riepilogo non si è
 *               trovato nel messaggio, o la carta non dice tutto ({@code complete}): allora il fumetto resta com'è e la
 *               carta viene sotto
 * @param complete se le righe dicono tutto quello che l'atleta conferma (revisione del 16/11): falso quando una seduta che
 *               la proposta nomina non c'è più, o un valore cambiato non ha un posto nella riga. Una carta così non prende
 *               il posto del paragrafo, che lo dice per intero
 */
public record ProposalCard(String title, List<Row> rows, AdaptedWeek week, AppSection link, String linkText,
        String lead, String tail, boolean inBubble, boolean complete) {

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ProposalCard {
        rows = rows == null ? null : Collections.unmodifiableList(new ArrayList<>(rows));
    }

    /** Una carta che dice tutto quello che si conferma. */
    public ProposalCard(String title, List<Row> rows, AdaptedWeek week, AppSection link, String linkText, String lead,
            String tail, boolean inBubble) {
        this(title, rows, week, link, linkText, lead, tail, inBubble, true);
    }

    /** La stessa carta, con il messaggio intorno diviso in quello che viene prima e quello che viene dopo. */
    public ProposalCard around(String before, String after, boolean replaces) {
        return new ProposalCard(title, rows, week, link, linkText, before, after, replaces, complete);
    }

    /** La stessa carta, che non dice tutto: resta sotto al paragrafo, e non al suo posto. */
    public ProposalCard partial() {
        return new ProposalCard(title, rows, week, link, linkText, lead, tail, inBubble, false);
    }

    /**
     * Una seduta toccata.
     *
     * @param icon   la sagoma (il nome in {@code fragments/icons})
     * @param name   «Ripetute», «Fondo lento», «Palestra», il nome scritto di un «Altro»
     * @param when   la riga piccola: il giorno, e una nota breve («lunedì · ritmo facile»); il foglio la scrive maiuscola
     * @param before il valore di prima, barrato, o null
     * @param after  il valore nuovo, nell'accento, o null
     * @param word   la parola al posto del valore nuovo («tolta», «spostata a giovedì», «più leggera»), o null
     */
    public record Row(String icon, String name, String when, String before, String after, String word) {
    }
}
