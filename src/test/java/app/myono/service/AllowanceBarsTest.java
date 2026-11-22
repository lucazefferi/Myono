package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.AiBudgetGuard.Allowance;

/**
 * I due misuratori della riserva giornaliera.
 *
 * <p><i>"Invece di un contatore mettine due, con una barra di progresso percentuale"</i>, e poi, con
 * la schermata d'uso a fianco, <i>"graficamente come e' su Claude"</i>: il nome a sinistra, "N%
 * utilizzato" a destra, e sotto una barra larga quanto il pannello.
 *
 * <p><b>La barra si riempie con quello che e' stato speso</b>, e per una revisione faceva il
 * contrario. Una barra che si svuota legge come una batteria, che e' una cosa che si possiede; una
 * che si riempie legge come un contatore, che e' una cosa che si consuma. Qui e' la seconda.
 *
 * <p>La percentuale e' anche l'<b>unica</b> cifra sul pannello. I conteggi c'erano - "25 domande
 * tue" - e contraddicevano l'istruzione che ha prodotto il resto: il "?" e' stato svuotato dei tetti
 * perche' l'atleta non sappia quante ne ha, e un titolo che diceva 25 lo rivelava in corpo piu'
 * grande della frase che lo stava nascondendo.
 */
class AllowanceBarsTest {

    private static Allowance allowance(long left, long cap, long adviceLeft, long adviceCap) {
        return new Allowance(left, cap, adviceLeft, adviceCap, false, null, null, true, true);
    }

    @Test
    @DisplayName("la barra segue quello che e' stato speso, non quello che resta")
    void theBarFollowsWhatWasSpent() {
        assertThat(allowance(25, 25, 16, 16).usedPercent())
                .as("giornata intatta: vuota")
                .isZero();
        assertThat(allowance(0, 25, 0, 16).usedPercent())
                .as("giornata finita: piena")
                .isEqualTo(100);
        assertThat(allowance(12, 25, 8, 16).usedPercent())
                .as("tredici spese su venticinque e' il 52%, arrotondato ai cinque")
                .isEqualTo(50);
        assertThat(allowance(12, 25, 8, 16).adviceUsedPercent())
                .as("e le due riserve si misurano ognuna sul proprio tetto")
                .isEqualTo(50);
    }

    /**
     * Il colore avvisa, in tre gradini.
     *
     * <p>Non una sfumatura: il punto di un colore qui e' che si noti senza essere letto, e una tinta
     * che scivola dell'uno per cento alla volta e' una tinta che nessuno nota.
     */
    @Test
    @DisplayName("il colore cambia a settanta e a novanta, e non prima")
    void theColourWarnsInThreeSteps() {
        assertThat(allowance(25, 25, 16, 16).usedLevel()).as("intatta").isEmpty();
        assertThat(allowance(10, 25, 16, 16).usedLevel()).as("60% speso: ancora quieta").isEmpty();
        assertThat(allowance(7, 25, 16, 16).usedLevel())
                .as("70% speso: comincia ad avvisare")
                .isEqualTo("ai-left-fill--low");
        assertThat(allowance(1, 25, 16, 16).usedLevel())
                .as("96% speso: rossa")
                .isEqualTo("ai-left-fill--spent");
        assertThat(allowance(25, 25, 0, 16).adviceUsedLevel())
                .as("e ogni riserva ha il suo colore, non quello dell'altra")
                .isEqualTo("ai-left-fill--spent");
    }

    /**
     * Ai cinque, perche' la larghezza arriva come classe.
     *
     * <p>La Content-Security-Policy non ammette stili in linea, quindi il foglio di stile tiene
     * ventuno larghezze e il server ne sceglie una: un valore fuori da quella scala sarebbe una
     * classe che non esiste, cioe' una barra a zero. E' lo stesso espediente delle barre dei macro -
     * da oggi letteralmente le stesse classi.
     */
    @Test
    @DisplayName("la percentuale cade sempre su una delle ventuno larghezze del foglio di stile")
    void everyPercentIsAClassThatExists() {
        for (long left = 0; left <= 25; left++) {
            int percent = allowance(left, 25, 0, 16).usedPercent();
            assertThat(percent % 5).as(left + " su 25").isZero();
            assertThat(percent).isBetween(0, 100);
        }
    }

    /**
     * E i casi che manderebbero una barra fuori dalla scala.
     *
     * <p>Il conteggio puo' superare il tetto di uno - la chiamata si registra quando parte e il
     * controllo era passato un istante prima - e un account senza tetto ha cap zero. Nessuno dei due
     * deve produrre una larghezza che il foglio di stile non conosce.
     */
    @Test
    @DisplayName("nessun tetto, o piu' di quanto ne restino: la barra resta nella scala")
    void theOddCasesStayInRange() {
        assertThat(allowance(30, 25, 0, 16).usedPercent())
                .as("piu' di quanto ne restino vuol dire che non se n'e' spesa nessuna")
                .isZero();
        assertThat(allowance(-1, 25, 0, 16).usedPercent())
                .as("e sotto zero e' tutto speso, non oltre")
                .isEqualTo(100);
        assertThat(allowance(5, 0, 5, 0).usedPercent())
                .as("senza tetto non c'e' nessuna frazione da disegnare")
                .isZero();
    }
}
