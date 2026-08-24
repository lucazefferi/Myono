package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.service.AiBudgetGuard.Allowance;

/**
 * Le due barre della riserva giornaliera.
 *
 * <p><i>"Invece di un contatore mettine due, con una barra di progresso percentuale."</i> La barra
 * dice quello che la cifra da sola non puo' dire: ventidue puo' essere quasi tutto o quasi niente, e
 * da quando il "?" non scrive piu' i totali e' l'unica cosa che lo racconta.
 *
 * <p>Si riempie con quello che <b>resta</b>, non con quello che e' stato speso, perche' sta sotto la
 * cifra che dice quanto resta: una barra che si svuota mentre il numero accanto scende e' la stessa
 * frase detta due volte, una che si riempie mentre il numero scende sono due frasi che sembrano
 * contraddirsi.
 */
class AllowanceBarsTest {

    private static Allowance allowance(long left, long cap, long adviceLeft, long adviceCap) {
        return new Allowance(left, cap, adviceLeft, adviceCap, false);
    }

    @Test
    @DisplayName("la barra segue quello che resta, non quello che e' stato speso")
    void theBarFollowsWhatIsLeft() {
        assertThat(allowance(25, 25, 16, 16).leftPercent())
                .as("giornata intatta: piena")
                .isEqualTo(100);
        assertThat(allowance(0, 25, 0, 16).leftPercent())
                .as("giornata finita: vuota")
                .isZero();
        assertThat(allowance(12, 25, 8, 16).leftPercent())
                .as("dodici su venticinque e' il 48%, arrotondato ai cinque")
                .isEqualTo(50);
        assertThat(allowance(12, 25, 8, 16).advicePercent())
                .as("e le due riserve si misurano ognuna sul proprio tetto")
                .isEqualTo(50);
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
            int percent = allowance(left, 25, 0, 16).leftPercent();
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
        assertThat(allowance(30, 25, 0, 16).leftPercent())
                .as("piu' del tetto e' comunque pieno, non oltre")
                .isEqualTo(100);
        assertThat(allowance(-1, 25, 0, 16).leftPercent())
                .as("e sotto zero e' vuoto")
                .isZero();
        assertThat(allowance(5, 0, 5, 0).leftPercent())
                .as("senza tetto non c'e' nessuna frazione da disegnare")
                .isZero();
    }
}
