package app.myono.service;

import java.math.BigDecimal;
import java.time.Clock;

import app.myono.repository.AiCallRepository;

/**
 * I tetti dei piani per le prove che costruiscono {@link AiBudgetGuard} a mano (22/11, lotto 4).
 *
 * <p>Fino al lotto 4 il guardiano prendeva i numeri al giorno dal costruttore, due gruppi uguali; ora li prende da
 * {@link PlanCaps}. Le prove che parlano di un secchio, di un posto o del fusibile danno a ogni piano gli stessi numeri e
 * nessun mese da contare ({@link #same}): il mese del piano non entra, e non legge niente.
 */
final class TestCaps {

    private TestCaps() {
    }

    /** Gli stessi tetti al giorno per ogni piano, senza il mese: l'admin «Senza limiti» con i token per quattro. */
    static PlanCaps same(long questions, long advice, long photos, long tokens) {
        PlanCaps.Caps caps = daily(questions, advice, photos, tokens);
        return new PlanCaps(caps, caps, caps, caps,
                daily(questions, advice, photos, tokens * AiBudgetGuard.UNLIMITED_TOKEN_MULTIPLE));
    }

    /** I tetti al giorno di un piano, senza settimana, mese né euro. */
    static PlanCaps.Caps daily(long questions, long advice, long photos, long tokens) {
        return new PlanCaps.Caps(questions, 0, advice, photos, 0, tokens, null);
    }

    /** Un piano con il suo tetto al mese in euro, oltre ai numeri al giorno. */
    static PlanCaps.Caps withMonth(PlanCaps.Caps caps, String euros) {
        return new PlanCaps.Caps(caps.questionsPerDay(), caps.questionsPerWeek(), caps.advicePerDay(),
                caps.photosPerDay(), caps.photosPerMonth(), caps.tokensPerDay(), new BigDecimal(euros));
    }

    /** Il mese del piano sul registro finto, con l'orologio di sistema: per le prove dove il mese non conta niente. */
    static MonthlySpend monthly(AiCallRepository calls) {
        return new MonthlySpend(calls, "gpt-6-luna", Clock.systemUTC());
    }
}
