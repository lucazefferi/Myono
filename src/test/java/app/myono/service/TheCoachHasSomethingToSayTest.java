package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il coach ha di che dire qualcosa di specifico, e il permesso di dirla.
 *
 * <p><b>Il report.</b> <i>"Le interazioni col coach AI sono troppo generiche… vogliamo più
 * profondità, sennò è inutile se dà consigli generici tipo «valuta di andare da un medico»."</i>
 * Accanto, la risposta di un modello piccolo che diceva <i>"correre a 4:47/km dopo soli tre mesi a
 * 36 anni… scendere sotto i 24 minuti sui 5 km è un traguardo che molti impiegano un anno o più"</i>.
 *
 * <p>La domanda posta era: riscrivere i prompt o alzare il limite di caratteri? La risposta è che il
 * limite c'era — 700 token globali, mai sovrascritti — ma <b>non era quello a produrre il
 * generico</b>. Erano tre righe delle regole condivise:
 *
 * <ul>
 *   <li>«Exactly one recommendation»
 *   <li>«Three sentences at most, and no lists»
 *   <li>«never from ones you assume are typical» — cioè il divieto di sapere cosa è normale
 * </ul>
 *
 * <p>La terza è quella che conta. Un coach che può confrontare l'atleta soltanto con se stesso non
 * ha modo di dire se un risultato è notevole, e quel che gli resta è «ascolta il tuo corpo».
 */
class TheCoachHasSomethingToSayTest {

    private static final Path RULES =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");
    private static final Path COACH =
            Path.of("src/main/java/app/myono/service/OneShotCoach.java");

    private static String rules() throws IOException {
        return Files.readString(RULES, StandardCharsets.UTF_8);
    }

    /**
     * Le due fonti, e la seconda è quella che prima mancava.
     *
     * <p>Chiesta così: <i>"il coach dovrà sempre commentare e consigliare basandosi su due cose: i
     * dati dell'utente e tutto ciò che può apprendere dalla conoscenza pubblica"</i>.
     */
    @Test
    @DisplayName("la regola delle due fonti c'è, e il vecchio divieto non c'è più")
    void twoSourcesAndTheOldBanIsGone() throws IOException {
        String rules = rules();

        assertThat(rules).contains("YOU HAVE TWO SOURCES AND YOU USE BOTH, ALWAYS");
        assertThat(rules)
                .as("il divieto che impediva il confronto è stato tolto, non affiancato:"
                        + " lasciarlo avrebbe prodotto la contraddizione che ha gia' fatto"
                        + " scavalcare tre regole in due giorni")
                .doesNotContain("never from ones you\n               assume are typical");
        assertThat(rules)
                .as("e resta il limite che non doveva cadere: nessun FATTO su questo atleta"
                        + " che non sia stato dato")
                .contains("every FIGURE about this athlete comes from what you");
    }

    /**
     * Il perché, che è la differenza fra un consiglio e uno slogan: a parole, la causa dell'atleta, mai una regola di Myono
     * (Luca, 02/11: «segreti industriali»). Era «EXPLAIN THE MECHANISM».
     */
    @Test
    @DisplayName("gli si chiede il perché a parole, non solo l'istruzione, e mai una regola di Myono")
    void theMechanismIsAsked() throws IOException {
        assertThat(rules())
                .contains("SAY WHY IN WORDS, not just the instruction")
                .contains("and never one of Myono's own rules")
                .doesNotContain("EXPLAIN THE MECHANISM")
                .as("con l'esempio esatto uscito nel report, così la regola non è astratta")
                .contains("consider seeing a doctor");
    }

    /**
     * La forma la decide la scheda, ed è la terza volta che questa correzione serve.
     *
     * <p>La regola 3 diceva «tre frasi al massimo, niente elenchi» a <em>tutte</em> le schede, mentre
     * quella sotto l'anello ne chiedeva cinque con i punti. Stessa identica forma della regola 8c
     * sulla domanda finale: una regola condivisa che decide al posto della sezione, e la sezione che
     * perde.
     */
    @Test
    @DisplayName("la regola condivisa sulla forma cede il passo alla scheda")
    void theSharedShapeRuleDefers() throws IOException {
        String rules = rules();

        assertThat(rules).contains("THE SHAPE IS DECIDED BY THE SECTION, NOT HERE");
        assertThat(rules)
                .as("e la scheda sotto l'anello dichiara la sua, dicendo che la 3 le cede il passo")
                .contains("SHAPE, and rule 3 defers to this")
                .contains("NAMED points");
    }

    /**
     * Luca, 06/12: «Il commento sotto Myono dice è davvero troppo lungo e prolisso, rendilo più sintetico». Erano da tre a
     * sei punti in 200-250 parole: sul telefono, aperto, era una pagina intera.
     */
    @Test
    @DisplayName("il consiglio in testa è corto: due o tre punti, al più centoventi parole")
    void theHeadlineIsShort() {
        assertThat(DashboardCommentService.HEADLINE_SECTION)
                .contains("two or three short NAMED points")
                .contains("one hundred and twenty words")
                .doesNotContain("three to six")
                .doesNotContain("Two hundred");
    }

    /**
     * Lo spazio e la temperatura, che erano il default per i lettori di JSON.
     *
     * <p>700 token e 0,3 sono giusti per il pianificatore e per i parser delle foto, che devono
     * essere fedeli a un numero. Per una lettura che deve spiegare un meccanismo non lo sono, e
     * questo metodo non li sovrascriveva.
     */
    @Test
    @DisplayName("i commenti hanno spazio e temperatura propri, non quelli dei parser")
    void theCommentsGetTheirOwnRoom() throws IOException {
        String coach = Files.readString(COACH, StandardCharsets.UTF_8);

        assertThat(coach)
                .contains("maxTokens(ROOM_TO_EXPLAIN)")
                .contains("temperature(ENOUGH_TO_COMMIT)")
                .contains("ROOM_TO_EXPLAIN = 1500")
                .contains("ENOUGH_TO_COMMIT = 0.6");

        assertThat(Files.readString(
                Path.of("src/main/resources/application.properties"), StandardCharsets.UTF_8))
                .as("il default globale resta stretto: lo usano i lettori di JSON, che devono"
                        + " essere fedeli a un numero e non creativi")
                .contains("max-tokens=700")
                .contains("temperature=0.3");
    }

    /** E i fatti senza cui nessuna delle regole di sopra avrebbe qualcosa su cui lavorare. */
    @Test
    @DisplayName("al coach arrivano l'età di allenamento osservata e la progressione sulle distanze")
    void theFactsThatMakeAVerdictPossible() throws IOException {
        String rules = rules();

        assertThat(rules).contains("appendHowFarTheyHaveCome(text, userId, now)");
        assertThat(rules)
                .as("osservata e non dichiarata, e il prompt lo dice all'atleta per bocca del coach")
                .contains("OBSERVED training history")
                .contains("OBSERVED, not declared");
        assertThat(rules)
                .as("e la progressione, che e' cio' che un record da solo non dice")
                .contains("second(s) faster than their first");
    }
}
