package app.myono.dto;

import java.math.BigDecimal;

/**
 * Le cifre di un atleta nella pagina «Utenti», per oggi, la settimana e il mese (28/11): la spesa in dollari sul suo massimo,
 * i token sul loro, le aperture dell'app. Chiesto così: <i>«Token spesi nel mese / totale, Token spesi oggi / massimo giorno,
 * Soldi spese nel mese / totale, Soldi spesi oggi / massimo giorno, Aperture oggi e mese»</i>, e <i>«Anche settimana»</i>.
 *
 * @param today oggi, nel giorno di Roma
 * @param week  la settimana del piano ({@code RenewalMonth}), o null per «Senza limiti», che non ne ha una
 * @param month il mese del piano, dal suo rinnovo
 */
public record AdminFigures(Period today, Period week, Period month) {

    /**
     * Un periodo.
     *
     * @param dollars      la spesa
     * @param dollarsMax   il massimo in dollari: oggi quello che può ancora spendere in tutto (la parte del giorno con il
     *                     riporto della settimana, mai oltre il mese), la settimana la sua parte, il mese il tetto; null
     *                     senza un tetto in dollari («Senza limiti»)
     * @param tokens       i token, tutti (in entrata, dalla cache, in uscita)
     * @param tokensMax    il massimo in token: i dollari del periodo tradotti al prezzo medio, perché un tetto in token non c'è
     *                     (dal 28/11 nemmeno al giorno, tranne che per l'admin «Senza limiti», che ha il suo); zero senza
     * @param estimated    se il massimo in token è una stima, da scrivere con «≈»
     * @param opens        le aperture dell'app
     * @param from         il primo giorno del periodo, scritto sotto il suo nome (28/11: «la riga settimana e mese come la
     *                     leggo? Negli ultimi 7 giorni?» - no: la settimana e il mese del piano dell'atleta)
     * @param to           l'ultimo giorno del periodo (oggi per oggi; la vigilia del rinnovo per il mese)
     */
    public record Period(BigDecimal dollars, BigDecimal dollarsMax, long tokens, long tokensMax, boolean estimated,
            long opens, java.time.LocalDate from, java.time.LocalDate to) {

        /** Se il periodo è un giorno solo, che si scrive con una data. */
        public boolean oneDay() {
            return from != null && from.equals(to);
        }

        /** La misura dei token: {@code few} sotto mille, {@code thousands}, {@code millions}. */
        public String tokensScale() {
            return scaleOf(tokens);
        }

        /** I token nella loro misura: 640, 412 (mila), 1,2 (milioni). */
        public Number tokensFigure() {
            return figureOf(tokens);
        }

        /** La misura del massimo in token. */
        public String tokensMaxScale() {
            return scaleOf(tokensMax);
        }

        /** Il massimo in token nella sua misura. */
        public Number tokensMaxFigure() {
            return figureOf(tokensMax);
        }

        /** La misura di un numero di token, per la frase che lo scrive. */
        public static String scaleOf(long tokens) {
            return tokens < 1_000 ? "few" : tokens < 1_000_000 ? "thousands" : "millions";
        }

        /** Un numero di token nella sua misura. */
        public static Number figureOf(long tokens) {
            if (tokens < 1_000) {
                return tokens;
            }
            if (tokens < 1_000_000) {
                return Math.round(tokens / 1_000.0);
            }
            return BigDecimal.valueOf(tokens).divide(BigDecimal.valueOf(1_000_000), 1, java.math.RoundingMode.HALF_UP);
        }
    }
}
