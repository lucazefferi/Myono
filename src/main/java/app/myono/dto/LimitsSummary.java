package app.myono.dto;

import java.math.BigDecimal;

/**
 * Le regole dei limiti dell'AI, con i numeri di adesso, per il riquadro «Come funzionano i limiti» in cima alla pagina
 * «Utenti» (28/11: <i>«mi serve che in alto spiega come funzionano i limiti così l'admin sa bene»</i>). I numeri vengono
 * dalla configurazione ({@code PlanCaps}, {@code AiBudgetGuard}), mai scritti nella pagina: un tetto cambiato cambia anche la
 * frase che lo dice.
 *
 * @param proMonth          il tetto al mese del Pro, in dollari
 * @param freeMonth         il tetto al mese del Gratuito
 * @param trialMonth        il tetto della prova, per i suoi giorni
 * @param trialDays         i giorni della prova
 * @param unpromptedPercent la parte della settimana che l'app può spendere da sola
 * @param perMinute         le chiamate al minuto, per atleta: un freno contro i picchi, non un limite di soldi
 * @param photosPerHour     le foto caricate all'ora, per atleta, come sopra (i contatori per azione sono spenti dal 28/11)
 * @param unlimitedTokens   i token al giorno di un admin «Senza limiti»
 * @param averagePrice      il prezzo medio di un milione di token, in dollari
 */
public record LimitsSummary(BigDecimal proMonth, BigDecimal freeMonth, BigDecimal trialMonth, int trialDays,
        int unpromptedPercent, long perMinute, long photosPerHour, long unlimitedTokens, BigDecimal averagePrice) {

    private static final BigDecimal WEEKS = BigDecimal.valueOf(4);
    private static final BigDecimal DAYS = BigDecimal.valueOf(7);

    /** La settimana del Pro: un quarto del mese. */
    public BigDecimal proWeek() {
        return proMonth.divide(WEEKS, 4, java.math.RoundingMode.HALF_UP);
    }

    /** Quello che si sblocca ogni giorno per il Pro: un settimo della settimana. */
    public BigDecimal proDay() {
        return proWeek().divide(DAYS, 4, java.math.RoundingMode.HALF_UP);
    }

    /** La settimana del Gratuito. */
    public BigDecimal freeWeek() {
        return freeMonth.divide(WEEKS, 4, java.math.RoundingMode.HALF_UP);
    }

    /** Quello che si sblocca ogni giorno per il Gratuito. */
    public BigDecimal freeDay() {
        return freeWeek().divide(DAYS, 4, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Quanto l'app può spendere da sola in una settimana del Pro (30/11, la riga «Automatica»): la sua parte della settimana.
     * La regola è {@code MonthlySpend.unpromptedWeekMax}; {@code AdminUsersTest} tiene i due numeri uguali.
     */
    public BigDecimal proUnpromptedWeek() {
        return proWeek().multiply(BigDecimal.valueOf(unpromptedPercent)).divide(BigDecimal.valueOf(100), 4,
                java.math.RoundingMode.HALF_UP);
    }

    /**
     * Il massimo automatico del Pro il primo giorno della settimana, con il giorno di anticipo: due settimi della sua parte
     * ({@code MonthlySpend.unpromptedMax} al giorno 1 di sette).
     */
    public BigDecimal proUnpromptedFirstDay() {
        return proUnpromptedWeek().multiply(BigDecimal.valueOf(2)).divide(DAYS, 4, java.math.RoundingMode.HALF_UP);
    }

    /** I token al giorno di «Senza limiti», in milioni. */
    public BigDecimal unlimitedMillions() {
        return BigDecimal.valueOf(unlimitedTokens).divide(BigDecimal.valueOf(1_000_000), 1, java.math.RoundingMode.HALF_UP);
    }
}
