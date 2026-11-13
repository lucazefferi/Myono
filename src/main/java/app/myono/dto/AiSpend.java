package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Quanto hanno speso le chiamate al modello, in token e in euro: il contatore del menu laterale per gli
 * account di {@code AI_CONTEXT_ACCOUNTS} (04/10, Luca: «un conteggio nel menu laterale di token giornalieri
 * spesi e token mensili spesi, ovviamente calcolando anche il costo»).
 *
 * @param model     il modello che risponde in chat adesso ({@code spring.ai.openai.chat.options.model})
 * @param mine      le chiamate di chi guarda
 * @param all       quelle di tutti gli utenti, cioè quello che finisce in fattura
 * @param pricesOf  il giorno in cui i prezzi e il cambio sono stati letti
 * @param usdPerEur il cambio usato: quanti dollari fa un euro
 * @param unpriced  i modelli del registro di questo mese senza un prezzo nostro: i loro token contano, i
 *                  loro euro no, e la pagina lo dice invece di sbagliare in silenzio
 */
public record AiSpend(String model, Spent mine, Spent all, LocalDate pricesOf, BigDecimal usdPerEur,
        List<String> unpriced) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public AiSpend {
        unpriced = unpriced == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(unpriced));
    }

    /** Oggi, dalla mezzanotte dell'atleta, e il mese, dal primo del mese. */
    public record Spent(Figure today, Figure month) {
    }

    /**
     * Token e quanto costano.
     *
     * @param tokens tutti: in entrata, con quelli presi dalla cache, e in uscita
     * @param euros  la stima in euro
     */
    public record Figure(long tokens, BigDecimal euros) {

        /** Sotto l'euro la cifra si dice in centesimi: «0,014 €» non si legge. */
        public boolean underAEuro() {
            return euros.compareTo(BigDecimal.ONE) < 0;
        }

        public BigDecimal cents() {
            return euros.movePointRight(2);
        }
    }
}
