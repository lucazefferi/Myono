package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import app.myono.model.PlanInForce;

/**
 * I tetti dell'AI di ogni piano, come li scrive la configurazione (DECISIONI 2026-11-21 (8), la tabella; 2026-11-22 (10),
 * punto 2; lotto 4 di DA-FARE §97; dal 24/11 i numeri di DA-FARE §107, DECISIONI 2026-11-24 (6)).
 *
 * <p><b>Perché una classe.</b> Sono una dozzina di numeri in tre gruppi, e {@link AiBudgetGuard} - che decide - ne
 * prendeva già sette dal costruttore; e la domanda non è mai «quante foto al giorno» ma «quali tetti ha questo piano»: un
 * gruppo solo per piano, scelto in un punto solo ({@link #of}), invece di un campo per numero che si può leggere per il
 * piano sbagliato.
 *
 * <p><b>Un numero zero vuol dire «questo periodo non conta questa corsia»</b>, non «nessuna»: il Gratuito non ha domande al
 * giorno ma 5 a settimana, né foto al giorno ma 3 a settimana. Uno zero passato a {@link AllowanceBucket#daily} darebbe un
 * secchio da uno (il secchio non scende sotto uno), cioè un tetto al giorno che nessuno ha deciso: per questo chi legge un
 * numero zero non chiama il secchio. Una corsia che deve essere chiusa del tutto non si scrive come zero qui: non si chiama.
 *
 * <p><b>Le foto non sono un secchio</b> (dal 24/11, DA-FARE §107 punto 6): le 15 del Pro e le 3 del Gratuito si usano anche
 * tutte di fila, contate nel giorno o nella settimana del mese del piano da {@link MonthlySpend}. Le altre corsie restano a
 * secchio.
 *
 * <p><b>La prova vale come il Pro</b> nei contatori e nei token, e il suo tetto in dollari è quello del Pro in proporzione ai
 * suoi giorni ({@code app.plan.trial-days} su trenta, al centesimo): 2,81 $ per 14 giorni fanno 1,31 $. Calcolato e non
 * scritto, così un tetto del Pro cambiato non lascia indietro quello della prova. <b>L'admin «Senza limiti»</b> salta i
 * contatori e il mese, e ha un tetto in token suo, la base di {@code app.ai.daily-athlete-token-cap} per
 * {@link AiBudgetGuard#UNLIMITED_TOKEN_MULTIPLE} (14/11, com'era).
 *
 * <p>{@code final} perché il costruttore rifiuta una configurazione sbagliata, e una sottoclasse potrebbe tenere l'oggetto
 * a metà (SpotBugs, {@code CT_CONSTRUCTOR_THROW}); Spring non la avvolge in un proxy, e Mockito la finge lo stesso.
 */
@Component
public final class PlanCaps {

    /** I giorni di un mese, per il tetto della prova in proporzione: un mese del piano ne ha da 28 a 31. */
    static final int MONTH_DAYS = 30;

    /**
     * I tetti di un piano.
     *
     * @param questionsPerDay le domande al giorno, come secchio ({@link AllowanceBucket}); zero: non contate al giorno
     * @param questionsPerWeek i messaggi in chat nella settimana del mese del piano ({@link RenewalMonth}; le altre righe
     *                         senza corsia no, Luca 22/11); zero: non contati
     * @param advicePerDay   i commenti della home al giorno, come secchio
     * @param photosPerDay   le foto nel giorno del piano, tutte usabili subito ({@link MonthlySpend}); zero: non contate al
     *                       giorno
     * @param photosPerWeek  le foto nella settimana del mese del piano; zero: non contate
     * @param tokensPerDay   i token al giorno di tutte le corsie, come secchio; zero lo spegne
     * @param monthDollars  il tetto di spesa in dollari del mese del piano, diviso per settimane e per giorni ({@link MonthlySpend});
     *                       null o zero: nessun tetto al mese
     */
    public record Caps(long questionsPerDay, long questionsPerWeek, long advicePerDay, long photosPerDay,
            long photosPerWeek, long tokensPerDay, BigDecimal monthDollars) {

        /** Se c'è qualcosa da contare nel mese del piano: la spesa, le domande della settimana o le foto. */
        public boolean countsTheMonth() {
            return (monthDollars != null && monthDollars.signum() > 0) || questionsPerWeek > 0 || photosPerDay > 0
                    || photosPerWeek > 0;
        }
    }

    private final Caps free;
    private final Caps pro;
    private final Caps trial;
    private final Caps unlimited;

    @Autowired
    public PlanCaps(
            @Value("${app.ai.free.weekly-question-cap:5}") long freeQuestionsPerWeek,
            @Value("${app.ai.free.daily-box-advice-cap:16}") long freeAdvicePerDay,
            @Value("${app.ai.free.weekly-photo-cap:3}") long freePhotosPerWeek,
            @Value("${app.ai.free.daily-athlete-token-cap:300000}") long freeTokensPerDay,
            @Value("${app.ai.month-usd.free:0.34}") BigDecimal freeMonthDollars,
            @Value("${app.ai.pro.daily-user-call-cap:25}") long proQuestionsPerDay,
            @Value("${app.ai.pro.daily-box-advice-cap:16}") long proAdvicePerDay,
            @Value("${app.ai.pro.daily-photo-cap:15}") long proPhotosPerDay,
            @Value("${app.ai.pro.daily-athlete-token-cap:2500000}") long proTokensPerDay,
            @Value("${app.ai.month-usd.pro:2.81}") BigDecimal proMonthDollars,
            @Value("${app.plan.trial-days:14}") int trialDays,
            @Value("${app.ai.daily-athlete-token-cap:500000}") long unlimitedTokenBase) {
        this(new Caps(0, freeQuestionsPerWeek, freeAdvicePerDay, 0, freePhotosPerWeek, freeTokensPerDay,
                        freeMonthDollars),
                new Caps(proQuestionsPerDay, 0, proAdvicePerDay, proPhotosPerDay, 0, proTokensPerDay, proMonthDollars),
                new Caps(proQuestionsPerDay, 0, proAdvicePerDay, proPhotosPerDay, 0, proTokensPerDay,
                        trialDollars(proMonthDollars, trialDays)),
                new Caps(proQuestionsPerDay, 0, proAdvicePerDay, proPhotosPerDay, 0,
                        unlimitedTokenBase * AiBudgetGuard.UNLIMITED_TOKEN_MULTIPLE, null));
    }

    /** Con i gruppi che si vogliono: per le prove, che danno a ogni piano i numeri della loro domanda. */
    PlanCaps(Caps free, Caps pro, Caps trial, Caps unlimited) {
        for (Caps caps : new Caps[] {free, pro, trial, unlimited}) {
            if (caps.monthDollars() != null && caps.monthDollars().signum() < 0) {
                throw new IllegalStateException("app.ai.month-usd.* cannot be negative");
            }
        }
        this.free = free;
        this.pro = pro;
        this.trial = trial;
        this.unlimited = unlimited;
    }

    /**
     * Il tetto in dollari della prova: quello del Pro per i giorni della prova su {@link #MONTH_DAYS}, al centesimo. Null se il
     * Pro non ne ha uno.
     */
    static BigDecimal trialDollars(BigDecimal proMonthDollars, int trialDays) {
        if (proMonthDollars == null) {
            return null;
        }
        return proMonthDollars.multiply(BigDecimal.valueOf(Math.max(1, trialDays)))
                .divide(BigDecimal.valueOf(MONTH_DAYS), 2, RoundingMode.HALF_UP);
    }

    /** I tetti del piano in vigore; il Gratuito per un piano che non si sa, il lato chiuso. */
    public Caps of(PlanInForce plan) {
        if (plan == null) {
            return free;
        }
        return switch (plan) {
            case FREE -> free;
            case PRO -> pro;
            case TRIAL -> trial;
            case UNLIMITED -> unlimited;
        };
    }
}
