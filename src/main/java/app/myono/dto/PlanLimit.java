package app.myono.dto;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Un limite del piano che l'atleta ha toccato, detto come lo legge: che cosa si è fermato e il giorno in cui torna (lotto 5
 * di DA-FARE §97; DECISIONI 2026-11-21 (8), regole 5 e 8, e 2026-11-22 (10), punto 5).
 *
 * <p><b>Perché un valore e non una chiave.</b> Fino al lotto 4 un tetto del piano era una frase provvisoria uguale su ogni
 * superficie ({@code ai.plan.*}), che diceva «torna con la settimana nuova» senza il giorno: il motivo del rifiuto sa solo
 * quando torna, non che cosa si è fermato - le domande della settimana e la spesa della settimana sono lo stesso motivo e
 * due frasi diverse. Questo lo dice, con il giorno vero ({@code AiBudgetGuard.Allowance}, che lo legge da
 * {@code MonthlySpend.Standing#backOn}), e la pagina lo scrive nella lingua dell'atleta: il giorno lo formatta
 * Thymeleaf con il suo locale ({@link #dayPattern}), mai Java con una lingua scelta qui.
 *
 * <p>{@link Serializable} perché senza script la chat torna con un rimando, e il limite viaggia nel flash.
 *
 * @param reason      che cosa si è fermato: il nome di {@code MonthlySpend.Stop}, o {@link #AI_FOR_NOW} (il tetto in token
 *                    del giorno)
 * @param period      quando torna: {@code DAY}, {@code WEEK}, {@code MONTH}, o null per il tetto in token, che si riempie da solo
 * @param backOn      il giorno in cui torna, o null per il tetto in token
 * @param offersPlans se sotto la frase va «Vedi i piani»: non al Pro, che dal 24/11 non ha un piano sopra (regola 8, che
 *                    lo diceva del Premium: «vede solo quando torna»)
 */
public record PlanLimit(String reason, String period, LocalDate backOn, boolean offersPlans) implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * La spesa del giorno finita per più giorni (28/11): chi ha speso oggi la parte di tre giorni torna fra tre giorni, e la
     * frase dice quale, non «domani».
     */
    public static final String SPEND_DAYS_REACHED = "SPEND_DAYS_REACHED";

    /** Il periodo di {@link #SPEND_DAYS_REACHED}: un giorno di questa settimana, scritto come quello di una settimana. */
    public static final String DAYS = "DAYS";

    /** Il tetto in token del giorno: l'AI torna fra qualche ora. */
    public static final String AI_FOR_NOW = "AI_FOR_NOW";

    /** La frase della chat e delle foto: {@code ai.plan.limit.<reason>}, con il giorno come argomento. */
    public String messageKey() {
        return "ai.plan.limit." + reason;
    }

    /** La riga sotto un commento della home: «Il coach torna domani», {@code ai.plan.coachBack.<period>}. */
    public String coachBackKey() {
        return "ai.plan.coachBack." + (period == null ? "SOON" : period);
    }

    /**
     * La riga sotto un commento della Home quando si sono fermati solo i commenti e la chat risponde (28/11): «I commenti della
     * Home tornano domani», {@code ai.plan.homeBack.<period>}.
     */
    public String homeBackKey() {
        return "ai.plan.homeBack." + (period == null ? "SOON" : period);
    }

    /**
     * Come si scrive il giorno: il giorno della settimana e il numero per una settimana («lunedì 24»), il numero e il mese
     * per un mese («10 dicembre»); per domani o un secchio non si scrive, e la frase non ha il posto.
     */
    public String dayPattern() {
        if ("WEEK".equals(period) || DAYS.equals(period)) {
            return "EEEE d";
        }
        return "MONTH".equals(period) ? "d MMMM" : null;
    }

    /** Se la frase ha un giorno da scrivere. */
    public boolean saysTheDay() {
        return backOn != null && dayPattern() != null;
    }
}
