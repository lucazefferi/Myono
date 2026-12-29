package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.format.support.DefaultFormattingConversionService;

import app.myono.config.LocaleConfig;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.WeightEntryRepository;
import app.myono.service.AthleteClock;
import app.myono.service.WeightLogService;

/**
 * S-022: un numero dalla forma assurda si rifiuta prima di costare qualcosa.
 *
 * <p>{@code "1e-64000000"}: dodici caratteri, 46 secondi e 418 MB di calcolo al primo
 * {@code setScale}, misurati sul binding vero di Spring. Ogni prova ha un secondo di tempo: prima
 * della correzione il convertitore dei moduli lo lasciava passare e il peso lo arrotondava.
 */
class AHugeExponentCostsNothingTest {

    private static final String HOSTILE = "1e-64000000";
    private static final Duration FAST = Duration.ofSeconds(1);

    @Test
    @DisplayName("il parser rifiuta la forma assurda e legge la virgola italiana")
    void theParser() {
        assertTimeoutPreemptively(FAST, () ->
                assertThatThrownBy(() -> Decimals.parse(HOSTILE)).isInstanceOf(NumberFormatException.class));
        assertThatThrownBy(() -> Decimals.parse("1e+64000000")).isInstanceOf(NumberFormatException.class);
        assertThat(Decimals.parse("72,5")).isEqualByComparingTo("72.5");
        assertThat(Decimals.parse(" 100 ")).isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("ogni modulo: il convertitore dei decimali lo rifiuta prima del controller")
    void everyForm() {
        DefaultFormattingConversionService conversions = new DefaultFormattingConversionService();
        new LocaleConfig(null, null, null, null, null, null).addFormatters(conversions);

        assertTimeoutPreemptively(FAST, () -> assertThatThrownBy(
                () -> conversions.convert(HOSTILE, BigDecimal.class))
                .isInstanceOf(ConversionFailedException.class));
        assertThat(conversions.convert("62,5", BigDecimal.class)).isEqualByComparingTo("62.5");
    }

    @Test
    @DisplayName("il peso lo rifiuta senza arrotondarlo")
    void theWeight() {
        WeightLogService weights = new WeightLogService(mock(WeightEntryRepository.class),
                mock(UserAccountRepository.class), mock(AthleteClock.class));
        assertTimeoutPreemptively(FAST, () -> assertThat(
                weights.record(java.util.UUID.randomUUID(), new BigDecimal(HOSTILE)))
                .isEqualTo("weight.error.range"));
    }

    @Test
    @DisplayName("nessun new BigDecimal su un testo fuori da Decimals")
    void everyDecimalGoesThroughOneDoor() throws IOException {
        Pattern dynamic = Pattern.compile("new BigDecimal\\((?!\")");
        List<String> offenders;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.getFileName().toString().equals("Decimals.java"))
                    .filter(f -> {
                        try {
                            String code = Files.readString(f, StandardCharsets.UTF_8)
                                    .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
                            return dynamic.matcher(code).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .map(Path::toString).toList();
        }
        assertThat(offenders).as("usa Decimals.parse: il controllo sta prima del conto").isEmpty();
    }
}
