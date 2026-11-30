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
 * @param realMonth il mese vero (28/11), dal giorno in cui il piano è cambiato davvero, che riassegnare lo stesso piano non
 *                  sposta: solo per chi è stato resettato in quel mese, null per tutti gli altri, per cui è uguale a
 *                  {@code month}
 * @param automatic la parte che l'app spende da sola nella settimana (30/11), o null per «Senza limiti», che non ce l'ha
 */
public record AdminFigures(Period today, Period week, Period month, Period realMonth, Automatic automatic) {

    /** Senza il mese vero: chi non è stato resettato. */
    public AdminFigures(Period today, Period week, Period month) {
        this(today, week, month, null, null);
    }

    /** Senza la parte automatica. */
    public AdminFigures(Period today, Period week, Period month, Period realMonth) {
        this(today, week, month, realMonth, null);
    }

    /**
     * La parte automatica della settimana (30/11, Luca: Davide al 34% della settimana e i commenti della Home fermi, senza
     * che la pagina dicesse perché): quello che l'app ha speso da sola - i commenti della Home, i messaggi della giornata,
     * la domanda su una nota - sul massimo fino a oggi che il guardiano usa ({@code MonthlySpend.unpromptedMax}), e il
     * massimo della settimana intera accanto. Arrivata al massimo di oggi, i commenti si fermano fino al primo giorno con
     * posto ({@code MonthlySpend.firstDayWithUnpromptedRoom}), che può essere più in là di domani.
     *
     * @param today   la spesa automatica della settimana, oggi compreso, sul massimo fino a oggi, con le date della settimana
     * @param weekMax il massimo della settimana intera
     */
    public record Automatic(Period today, BigDecimal weekMax) {
    }

    /**
     * Un periodo.
     *
     * @param dollars      la spesa
     * @param dollarsMax   il massimo in dollari: oggi quello che può spendere in tutto (la parte del giorno con il riporto
     *                     della settimana, mai oltre il mese; zero se è già oltre), la settimana la sua parte, il mese il
     *                     tetto; null senza un tetto in dollari («Senza limiti»)
     * @param tokens       i token, tutti (in entrata, dalla cache, in uscita)
     * @param tokensMax    su quanti token: per l'admin «Senza limiti» il tetto vero del suo giorno; per i piani, che un tetto
     *                     in token non l'hanno, il massimo in dollari tradotto al prezzo medio; zero senza un massimo
     * @param estimated    se {@code tokensMax} è la traduzione dei dollari, da scrivere con «≈»
     * @param opens        le aperture dell'app
     * @param from         il primo giorno del periodo, scritto accanto al suo nome (28/11: «la riga settimana e mese come la
     *                     leggo? Negli ultimi 7 giorni?» - no: la settimana e il mese del piano dell'atleta)
     * @param to           l'ultimo giorno del periodo (oggi per oggi; la vigilia del rinnovo per il mese)
     */
    public record Period(BigDecimal dollars, BigDecimal dollarsMax, long tokens, long tokensMax, boolean estimated,
            long opens, java.time.LocalDate from, java.time.LocalDate to) {

        /**
         * Quanto del periodo è speso, per la sua barra (28/11, il mock approvato): i dollari sul loro massimo, e piena
         * quando il massimo è zero (oggi non resta niente: la settimana è già oltre la parte di oggi); per «Senza limiti»,
         * che i dollari non li ha, i token di oggi sul suo tetto; null senza un massimo, e allora niente barra.
         */
        public Integer percent() {
            if (dollarsMax != null) {
                return dollarsMax.signum() <= 0 ? 100 : UsageBar.rounded(percentOf(dollars, dollarsMax));
            }
            if (tokensMax > 0 && !estimated) {
                return UsageBar.rounded(percentOf(BigDecimal.valueOf(tokens), BigDecimal.valueOf(tokensMax)));
            }
            return null;
        }

        /** Il colore della barra, lo stesso del menu ({@link UsageBar#levelFor}). */
        public String level() {
            Integer used = percent();
            return used == null ? "" : UsageBar.levelFor(used);
        }

        /**
         * Se la spesa ha passato il massimo: per il mese vero, che dopo un reset può andare oltre il tetto (la barra si ferma
         * piena, e la cifra lo dice).
         */
        public boolean over() {
            return dollarsMax != null && dollars != null && dollars.compareTo(dollarsMax) > 0;
        }

        /** Se la barra è sui dollari (e non sui token di «Senza limiti»). */
        public boolean barOnDollars() {
            return dollarsMax != null;
        }

        /** Quanti decimali per i dollari: tre sotto i dieci centesimi di massimo («0,012» del Gratuito), due sopra. */
        public int moneyDigits() {
            return dollarsMax != null && dollarsMax.compareTo(new BigDecimal("0.10")) < 0 ? 3 : 2;
        }

        private static int percentOf(BigDecimal spent, BigDecimal most) {
            int percent = spent.multiply(BigDecimal.valueOf(100)).divide(most, 0, java.math.RoundingMode.HALF_UP)
                    .intValue();
            return Math.max(0, Math.min(100, percent));
        }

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
