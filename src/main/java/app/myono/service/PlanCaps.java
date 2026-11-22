package app.myono.service;

import java.math.BigDecimal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import app.myono.model.PlanInForce;

/**
 * I tetti dell'AI di ogni piano, come li scrive la configurazione (DECISIONI 2026-11-21 (8), la tabella; 2026-11-22 (10),
 * punto 2; lotto 4 di DA-FARE §97).
 *
 * <p><b>Perché una classe.</b> Sono diciassette numeri in quattro gruppi, e {@link AiBudgetGuard} - che decide - ne
 * prendeva già sette dal costruttore; e la domanda non è mai «quante foto al giorno» ma «quali tetti ha questo piano»: un
 * gruppo solo per piano, scelto in un punto solo ({@link #of}), invece di un campo per numero che si può leggere per il
 * piano sbagliato.
 *
 * <p><b>Un numero zero vuol dire «questo periodo non conta questa corsia»</b>, non «nessuna»: il Gratuito non ha domande al
 * giorno ma 5 a settimana, né foto al giorno ma 3 al mese. Uno zero passato a {@link AllowanceBucket#daily} darebbe un secchio
 * da uno (il secchio non scende sotto uno), cioè un tetto al giorno che nessuno ha deciso: per questo chi legge un numero
 * zero non chiama il secchio. Una corsia che deve essere chiusa del tutto non si scrive come zero qui: non si chiama.
 *
 * <p><b>La prova vale come il Premium</b> nei contatori e nei token, con il suo tetto al mese (1,50 € per i suoi 14 giorni).
 * <b>L'admin «Senza limiti»</b> salta i contatori e il mese, e ha un tetto in token suo, la base di
 * {@code app.ai.daily-athlete-token-cap} per {@link AiBudgetGuard#UNLIMITED_TOKEN_MULTIPLE} (14/11, com'era).
 *
 * <p>{@code final} perché il costruttore rifiuta una configurazione sbagliata, e una sottoclasse potrebbe tenere l'oggetto
 * a metà (SpotBugs, {@code CT_CONSTRUCTOR_THROW}); Spring non la avvolge in un proxy, e Mockito la finge lo stesso.
 */
@Component
public final class PlanCaps {

    /**
     * I tetti di un piano.
     *
     * @param questionsPerDay le domande al giorno, come secchio ({@link AllowanceBucket}); zero: non contate al giorno
     * @param questionsPerWeek i messaggi in chat nella settimana del mese del piano ({@link RenewalMonth}; le altre righe
     *                         senza corsia no, Luca 22/11); zero: non contati
     * @param advicePerDay   i commenti della home al giorno, come secchio
     * @param photosPerDay   le foto al giorno, come secchio; zero: non contate al giorno
     * @param photosPerMonth le foto nel mese del piano; zero: non contate
     * @param tokensPerDay   i token al giorno di tutte le corsie, come secchio; zero lo spegne
     * @param monthEuros     il tetto di spesa del mese del piano, diviso per settimane e per giorni ({@link MonthlySpend});
     *                       null o zero: nessun tetto al mese
     */
    public record Caps(long questionsPerDay, long questionsPerWeek, long advicePerDay, long photosPerDay,
            long photosPerMonth, long tokensPerDay, BigDecimal monthEuros) {

        /** Se c'è qualcosa da contare nel mese del piano: la spesa, le domande della settimana o le foto del mese. */
        public boolean countsTheMonth() {
            return (monthEuros != null && monthEuros.signum() > 0) || questionsPerWeek > 0 || photosPerMonth > 0;
        }
    }

    private final Caps free;
    private final Caps pro;
    private final Caps premium;
    private final Caps trial;
    private final Caps unlimited;

    @Autowired
    public PlanCaps(
            @Value("${app.ai.free.weekly-question-cap:5}") long freeQuestionsPerWeek,
            @Value("${app.ai.free.daily-box-advice-cap:16}") long freeAdvicePerDay,
            @Value("${app.ai.free.monthly-photo-cap:3}") long freePhotosPerMonth,
            @Value("${app.ai.free.daily-athlete-token-cap:200000}") long freeTokensPerDay,
            @Value("${app.ai.month-euro.free:0.20}") BigDecimal freeMonthEuros,
            @Value("${app.ai.pro.daily-user-call-cap:15}") long proQuestionsPerDay,
            @Value("${app.ai.pro.daily-box-advice-cap:16}") long proAdvicePerDay,
            @Value("${app.ai.pro.daily-photo-cap:3}") long proPhotosPerDay,
            @Value("${app.ai.pro.daily-athlete-token-cap:1000000}") long proTokensPerDay,
            @Value("${app.ai.month-euro.pro:1.00}") BigDecimal proMonthEuros,
            @Value("${app.ai.premium.daily-user-call-cap:50}") long premiumQuestionsPerDay,
            @Value("${app.ai.premium.daily-box-advice-cap:16}") long premiumAdvicePerDay,
            @Value("${app.ai.premium.daily-photo-cap:15}") long premiumPhotosPerDay,
            @Value("${app.ai.premium.daily-athlete-token-cap:3000000}") long premiumTokensPerDay,
            @Value("${app.ai.month-euro.premium:3.00}") BigDecimal premiumMonthEuros,
            @Value("${app.ai.month-euro.trial:1.50}") BigDecimal trialMonthEuros,
            @Value("${app.ai.daily-athlete-token-cap:500000}") long unlimitedTokenBase) {
        this(new Caps(0, freeQuestionsPerWeek, freeAdvicePerDay, 0, freePhotosPerMonth, freeTokensPerDay,
                        freeMonthEuros),
                new Caps(proQuestionsPerDay, 0, proAdvicePerDay, proPhotosPerDay, 0, proTokensPerDay, proMonthEuros),
                new Caps(premiumQuestionsPerDay, 0, premiumAdvicePerDay, premiumPhotosPerDay, 0, premiumTokensPerDay,
                        premiumMonthEuros),
                new Caps(premiumQuestionsPerDay, 0, premiumAdvicePerDay, premiumPhotosPerDay, 0, premiumTokensPerDay,
                        trialMonthEuros),
                new Caps(premiumQuestionsPerDay, 0, premiumAdvicePerDay, premiumPhotosPerDay, 0,
                        unlimitedTokenBase * AiBudgetGuard.UNLIMITED_TOKEN_MULTIPLE, null));
    }

    /** Con i gruppi che si vogliono: per le prove, che danno a ogni piano i numeri della loro domanda. */
    PlanCaps(Caps free, Caps pro, Caps premium, Caps trial, Caps unlimited) {
        for (Caps caps : new Caps[] {free, pro, premium, trial, unlimited}) {
            if (caps.monthEuros() != null && caps.monthEuros().signum() < 0) {
                throw new IllegalStateException("app.ai.month-euro.* cannot be negative");
            }
        }
        this.free = free;
        this.pro = pro;
        this.premium = premium;
        this.trial = trial;
        this.unlimited = unlimited;
    }

    /** I tetti del piano in vigore; il Gratuito per un piano che non si sa, il lato chiuso. */
    public Caps of(PlanInForce plan) {
        if (plan == null) {
            return free;
        }
        return switch (plan) {
            case FREE -> free;
            case PRO -> pro;
            case PREMIUM -> premium;
            case TRIAL -> trial;
            case UNLIMITED -> unlimited;
        };
    }
}
