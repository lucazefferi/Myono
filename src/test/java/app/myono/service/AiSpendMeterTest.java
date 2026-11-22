package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.AiSpend;
import app.myono.dto.AthleteNow;
import app.myono.model.UserAccount;
import app.myono.repository.AiCallRepository;
import app.myono.repository.ChatTurnContextRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;

/**
 * <b>Il contatore del menu: token e euro, oggi e nel mese, solo per chi è admin ({@code ADMIN_ACCOUNTS})</b>
 * (04/10, Luca: «solo per Davide e Luca metterei un conteggio nel menu laterale di token giornalieri spesi e
 * token mensili spesi, ovviamente calcolando anche il costo»; «usa la stessa variabile»).
 */
class AiSpendMeterTest {

    private static final UUID LUCA = UUID.randomUUID();
    private static final UUID SOMEBODY = UUID.randomUUID();
    private static final AthleteNow SUNDAY_EVENING =
            new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 4), LocalTime.of(21, 30));

    record Row(String model, Long todayInput, Long todayCached, Long todayOutput, Long monthInput,
            Long monthCached, Long monthOutput) implements AiCallRepository.ModelSpend {

        public String getModel() {
            return model;
        }

        public Long getTodayInput() {
            return todayInput;
        }

        public Long getTodayCached() {
            return todayCached;
        }

        public Long getTodayOutput() {
            return todayOutput;
        }

        public Long getMonthInput() {
            return monthInput;
        }

        public Long getMonthCached() {
            return monthCached;
        }

        public Long getMonthOutput() {
            return monthOutput;
        }
    }

    private static ChatTurnContexts listing(String emails) {
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(LUCA)).thenReturn(Optional.of(
                app.myono.TestAccounts.active(new UserAccount(LUCA, "luca@example.com", "hash", "Luca", Instant.now()))));
        when(accounts.findById(SOMEBODY)).thenReturn(Optional.of(
                app.myono.TestAccounts.active(new UserAccount(SOMEBODY, "altro@example.com", "hash", "Altro", Instant.now()))));
        return new ChatTurnContexts(mock(ChatTurnContextRepository.class), app.myono.TestJson.mapper(), new AdminAccounts(accounts, emails));
    }

    @Test
    @DisplayName("il prezzo: entrata piena, entrata in cache, uscita, in dollari per milione e poi in euro")
    void thePriceOfAMillion() {
        // Un milione in entrata di cui mezzo in cache, centomila in uscita, su gpt-4.1-mini:
        // 0,5 × 0,40 + 0,5 × 0,10 + 0,1 × 1,60 = 0,41 dollari.
        BigDecimal dollars = AiSpendMeter.priceOf("gpt-4.1-mini-2025-04-14").dollars(1_000_000, 500_000, 100_000);
        assertThat(dollars).isEqualByComparingTo("0.41");
        // Lo stesso su gpt-6-luna, dal 05/10: 0,5 × 0,10 + 0,5 × 0,01 + 0,1 × 0,50 = 0,105, circa un quarto.
        assertThat(AiSpendMeter.priceOf("gpt-6-luna-2026-09-22").dollars(1_000_000, 500_000, 100_000))
                .isEqualByComparingTo("0.105");
        assertThat(AiSpendMeter.priceOf("gpt-4o-mini-2024-07-18").dollars(1_000_000, 0, 1_000_000))
                .isEqualByComparingTo("0.75");
        assertThat(AiSpendMeter.priceOf("gpt-5-mini")).as("un modello che la tabella non ha").isNull();
    }

    /**
     * Il prefisso vale solo per la versione datata (revisione del 22/11): «gpt-6-luna-pro» prendeva il prezzo di
     * «gpt-6-luna», e un modello che costa di più si contava come quello di prima.
     */
    @Test
    @DisplayName("un modello che comincia come uno della tabella non ne prende il prezzo; la sua versione datata sì")
    void onlyTheDatedVersionTakesThePrice() {
        assertThat(AiSpendMeter.priceOf("gpt-6-luna")).isNotNull();
        assertThat(AiSpendMeter.priceOf("gpt-6-luna-2026-10-05")).isNotNull();
        assertThat(AiSpendMeter.priceOf("gpt-6-luna-pro")).as("un altro modello").isNull();
        assertThat(AiSpendMeter.priceOf("gpt-6-luna-pro-2026-10-05")).isNull();
        assertThat(AiSpendMeter.priceOf("gpt-6-luna-2026-10")).as("una data a metà").isNull();
    }

    /**
     * Un modello della chat senza prezzo spegneva i tetti in euro in silenzio: le sue chiamate valevano zero. Ora
     * l'applicazione non parte, con un messaggio che dice il nome e cosa fare (revisione del 22/11).
     */
    @Test
    @DisplayName("con un modello della chat senza prezzo il mese in euro non si costruisce, e dice perché")
    void anUnpricedChatModelStopsTheStart() {
        AiCallRepository ledger = mock(AiCallRepository.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new MonthlySpend(ledger, "gpt-6-luna-pro"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("gpt-6-luna-pro").hasMessageContaining("AiSpendMeter.PRICES");
        new MonthlySpend(ledger, "gpt-6-luna");
    }

    @Test
    @DisplayName("oggi dalla mezzanotte di Roma, il mese dal primo; i token sommati, gli euro al cambio di oggi")
    void theDrawerSaysTodayAndTheMonth() {
        AiCallRepository calls = mock(AiCallRepository.class);
        Instant month = Instant.parse("2026-09-30T22:00:00Z");
        Instant day = Instant.parse("2026-10-03T22:00:00Z");
        when(calls.spendByModelFor(LUCA, month, day)).thenReturn(List.of(
                new Row("gpt-4.1-mini-2025-04-14", 1_000_000L, 500_000L, 100_000L, 2_000_000L, 1_000_000L, 200_000L),
                // Un turno interrotto fra i giri di strumenti non dice il modello: è quello della chat.
                new Row(null, 0L, 0L, 0L, 1_000_000L, 0L, 0L)));
        when(calls.spendByModelAcrossAllUsers(month, day)).thenReturn(List.of(
                new Row("gpt-4o-mini-2024-07-18", 0L, 0L, 0L, 1_000_000L, 0L, 1_000_000L),
                new Row("gpt-5-mini", 10L, 0L, 5L, 10L, 0L, 5L)));

        AiSpend spend = new AiSpendMeter(calls, listing("luca@example.com"), "gpt-4.1-mini")
                .forDrawer(LUCA, SUNDAY_EVENING);

        assertThat(spend.model()).isEqualTo("gpt-4.1-mini");
        assertThat(spend.mine().today().tokens()).isEqualTo(1_100_000);
        // 0,41 $ / 1,124 = 0,364769 €
        assertThat(spend.mine().today().euros()).isEqualByComparingTo("0.364769");
        assertThat(spend.mine().today().underAEuro()).isTrue();
        // Il mese: 0,82 $ del modello nominato e 0,40 $ della riga senza nome = 1,22 $ = 1,085409 €
        assertThat(spend.mine().month().tokens()).isEqualTo(3_200_000);
        assertThat(spend.mine().month().euros()).isEqualByComparingTo("1.085409");
        assertThat(spend.all().month().tokens()).as("i token di un modello senza prezzo contano")
                .isEqualTo(2_000_015);
        assertThat(spend.all().month().euros()).as("i suoi euro no: 0,75 $ di gpt-4o-mini")
                .isEqualByComparingTo("0.667260");
        assertThat(spend.unpriced()).containsExactly("gpt-5-mini");
        assertThat(spend.usdPerEur()).isEqualByComparingTo("1.124");
    }

    @Test
    @DisplayName("chi non è nell'elenco non ha il contatore, e non costa una query")
    void nobodyElseSeesIt() {
        AiCallRepository calls = mock(AiCallRepository.class);
        AiSpendMeter meter = new AiSpendMeter(calls, listing("luca@example.com"), "gpt-4.1-mini");

        assertThat(meter.forDrawer(SOMEBODY, SUNDAY_EVENING)).isNull();
        assertThat(new AiSpendMeter(calls, listing(""), "gpt-4.1-mini").forDrawer(LUCA, SUNDAY_EVENING)).isNull();
        verifyNoInteractions(calls);
    }

    @Test
    @DisplayName("niente speso: zero token e zero euro, non un contatore vuoto")
    void nothingSpentIsZero() {
        AiCallRepository calls = mock(AiCallRepository.class);
        when(calls.spendByModelFor(eq(LUCA), any(), any())).thenReturn(List.of());
        when(calls.spendByModelAcrossAllUsers(any(), any())).thenReturn(List.of());

        AiSpend spend = new AiSpendMeter(calls, listing("luca@example.com"), "gpt-4.1-mini")
                .forDrawer(LUCA, SUNDAY_EVENING);

        assertThat(spend.mine().today().tokens()).isZero();
        assertThat(spend.mine().today().euros()).isEqualByComparingTo("0");
        assertThat(spend.unpriced()).isEmpty();
    }
}
