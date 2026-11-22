package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.ConfigurableEnvironment;

import app.myono.ProductionSettings;

/**
 * Il fusibile della produzione, detto in euro: il caso peggiore di una giornata sta sotto il tetto scritto in
 * {@code docs/prodotto/LIMITI.md} (14/11).
 *
 * <p>Il fusibile è in token ({@code app.ai.daily-platform-token-cap} in {@code application-prod.properties}), il conto in
 * euro, e fra i due c'è il prezzo del modello: cambiare modello, o alzare il fusibile, cambiava la bolletta possibile senza
 * che nessun numero lo dicesse. Il caso peggiore: tutti i token del fusibile al prezzo dell'uscita, il più caro, più le
 * chiamate che il fusibile non può fermare perché sono già in volo - le venti contemporanee, ognuna alla stima della corsia
 * più grande. Gli embedding stanno fuori dal fusibile e costano un cinquecentesimo di una domanda: non cambiano l'euro.
 *
 * <p>È un fatto del sorgente - due proprietà, una tabella di prezzi, una riga del documento - e si legge dal sorgente, come
 * {@code TheLimitsPageIsCurrentTest}. Rossa vuol dire: si è alzato il fusibile o si è cambiato modello, e il tetto in euro
 * del documento va deciso di nuovo, con Luca, non ritoccato per farla tornare verde.
 */
class TheFuseHasAPriceInEurosTest {

    private static final Path PAGE = Path.of("docs/prodotto/LIMITI.md");

    /** «**Il fusibile in euro** … al più **5 €** al giorno»: il numero in grassetto con l'euro, sulla riga del fusibile. */
    private static final Pattern CEILING = Pattern.compile("\\*\\*Il fusibile in euro\\*\\*[^*]*?\\*\\*(\\d+) €\\*\\*");

    @Test
    @DisplayName("il caso peggiore del fusibile di produzione, al prezzo del modello configurato, sta sotto il tetto in euro")
    void theWorstDayIsUnderTheCeiling() throws IOException {
        ConfigurableEnvironment production = ProductionSettings.environment();
        String model = production.getProperty("spring.ai.openai.chat.options.model");
        long fuse = Long.parseLong(production.getProperty("app.ai.daily-platform-token-cap", "0"));
        long inFlight = Long.parseLong(production.getProperty("app.ai.max-concurrent-calls", "20"));

        AiSpendMeter.Price price = AiSpendMeter.priceOf(model);
        assertThat(price).as("il modello di produzione %s non ha un prezzo in AiSpendMeter.PRICES: il fusibile non si sa "
                + "quanto costa", model).isNotNull();
        assertThat(fuse).as("senza fusibile in token il caso peggiore non ha fine").isPositive();

        // Le chiamate in volo alla stima più grande: una foto in chat è un turno intero (22/11, revisione completa).
        long worstTokens = fuse + inFlight * AiBudgetGuard.PHOTO_ESTIMATE * AiBudgetGuard.TOOL_TURN_COMPLETIONS;
        BigDecimal euros = price.output().multiply(BigDecimal.valueOf(worstTokens))
                .divide(BigDecimal.valueOf(1_000_000), 10, RoundingMode.HALF_UP)
                .divide(AiSpendMeter.USD_PER_EUR, 2, RoundingMode.HALF_UP);

        Matcher written = CEILING.matcher(Files.readString(PAGE, StandardCharsets.UTF_8).replace("\r\n", "\n"));
        assertThat(written.find()).as("docs/prodotto/LIMITI.md dice il tetto in euro del fusibile").isTrue();
        BigDecimal ceiling = new BigDecimal(written.group(1));
        assertThat(euros).as("%d token al giorno a %s $ per milione in uscita (%s): il tetto in euro di LIMITI.md è %s",
                worstTokens, price.output(), model, ceiling).isLessThanOrEqualTo(ceiling);
    }

    /** Lo stesso conto, che la prova sappia riconoscere un modello senza prezzo invece di prenderlo per gratis. */
    @Test
    @DisplayName("un modello che la tabella non ha non ha prezzo, e non costa zero")
    void aModelWithoutAPriceIsSeen() {
        assertThat(AiSpendMeter.priceOf("gpt-7-sole")).isNull();
        assertThat(AiSpendMeter.priceOf("gpt-6-luna-2026-09-22")).isNotNull();
    }
}
