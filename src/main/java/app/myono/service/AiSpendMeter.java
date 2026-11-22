package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.myono.dto.AiSpend;
import app.myono.dto.AthleteNow;
import app.myono.repository.AiCallRepository;

/**
 * Quanto hanno speso le chiamate al modello, in token e in euro, per il menu laterale di chi è in
 * {@code ADMIN_ACCOUNTS}.
 *
 * <p><b>Perché esiste.</b> Luca, 04/10: <i>«solo per Davide e Luca metterei un conteggio nel menu laterale
 * di token giornalieri spesi e token mensili spesi, ovviamente calcolando anche il costo in centesimi o in
 * euro, specificando anche il modello»</i>, e poi <i>«l'unico punto dove poter vedere i token utilizzati e
 * il costo deve essere il menù laterale; usa la stessa variabile»</i>. Prima c'era un avviso dopo ogni
 * azione e un numero sotto ogni risposta, per tutti; sono stati tolti con questo.
 *
 * <p><b>Non sta in {@link AiBudgetGuard}</b>, che decide se una chiamata si può fare e non conosce un
 * prezzo: questa classe racconta cosa le chiamate fatte sono costate. Leggono lo stesso registro
 * ({@code ai_calls}), che ha di ogni chiamata i token e il modello che ha risposto.
 *
 * <p><b>È una stima.</b> I prezzi sono una tabella nostra, letta dalla pagina di OpenAI il giorno di
 * {@link #PRICES_OF}, e il cambio è quello medio di quel giorno, fisso: Luca, <i>«può fluttuare di qualche
 * centesimo, ma nel lungo periodo non fa molta differenza»</i>. La fattura vera è sulla dashboard di
 * OpenAI. Quando un prezzo cambia si cambiano la tabella e la data insieme.
 */
@Service
public class AiSpendMeter {

    /**
     * Il giorno dell'ultimo prezzo entrato in {@link #PRICES}: il 05/10, gpt-6-luna. Il cambio è del giorno
     * prima ({@link #USD_PER_EUR}), e la pagina li dice con questa data sola.
     */
    static final LocalDate PRICES_OF = LocalDate.of(2026, 10, 5);

    /**
     * Quanti dollari fa un euro: la media del 04/10/2026 fra il riferimento della BCE dell'ultimo giorno
     * lavorativo (1,1225, il 02/10) e il mercato del giorno (1,1258). Tenuto il 05/10, quando la tabella ha
     * preso gpt-6-luna: il riferimento del giorno non si è trovato, e il cambio si muove di qualche
     * millesimo (Luca: <i>«nel lungo periodo non fa molta differenza»</i>).
     */
    static final BigDecimal USD_PER_EUR = new BigDecimal("1.124");

    private static final BigDecimal A_MILLION = BigDecimal.valueOf(1_000_000);

    /**
     * Dollari per milione di token: in entrata, in entrata già in cache, in uscita.
     *
     * @param input  il prezzo pieno dell'entrata
     * @param cached l'entrata che OpenAI aveva in cache: un decimo su gpt-6-luna, un quarto su gpt-4.1-mini,
     *               metà su gpt-4o-mini
     * @param output l'uscita
     */
    record Price(BigDecimal input, BigDecimal cached, BigDecimal output) {

        /** Il costo in dollari: l'entrata senza la parte in cache, la cache, l'uscita. */
        BigDecimal dollars(long input, long cached, long output) {
            long full = Math.max(0, input - cached);
            return this.input.multiply(BigDecimal.valueOf(full))
                    .add(this.cached.multiply(BigDecimal.valueOf(Math.min(cached, input))))
                    .add(this.output.multiply(BigDecimal.valueOf(output)))
                    .divide(A_MILLION, 10, RoundingMode.HALF_UP);
        }
    }

    /**
     * I modelli che questa applicazione chiama, per prefisso: OpenAI risponde con il nome della versione
     * («gpt-4.1-mini-2025-04-14»). gpt-4o-mini e gpt-4.1-mini ci sono perché il mese di ottobre è cominciato
     * con loro: il modello è passato a gpt-4.1-mini il 04/10, e il 05/10 a gpt-6-luna. Il prezzo di
     * gpt-6-luna è quello dei listini pubblicati al lancio (22/09), letto il 05/10 senza la pagina di OpenAI,
     * che da dove si lavorava non si apriva: va confrontato con lei.
     */
    static final Map<String, Price> PRICES = new LinkedHashMap<>();

    static {
        PRICES.put("gpt-6-luna", new Price(new BigDecimal("0.10"), new BigDecimal("0.01"), new BigDecimal("0.50")));
        PRICES.put("gpt-4.1-mini", new Price(new BigDecimal("0.40"), new BigDecimal("0.10"), new BigDecimal("1.60")));
        PRICES.put("gpt-4o-mini", new Price(new BigDecimal("0.15"), new BigDecimal("0.075"), new BigDecimal("0.60")));
    }

    private final AiCallRepository calls;
    private final ChatTurnContexts viewers;
    private final String chatModel;

    public AiSpendMeter(AiCallRepository calls, ChatTurnContexts viewers,
            @Value("${spring.ai.openai.chat.options.model:gpt-6-luna}") String chatModel) {
        this.calls = calls;
        this.viewers = viewers;
        this.chatModel = chatModel;
    }

    /**
     * Il contatore del menu, o null per chi non è admin ({@code ADMIN_ACCOUNTS}): per loro nessuna query.
     *
     * @param now il momento della pagina: oggi comincia alla mezzanotte dell'atleta, il mese il primo
     */
    public AiSpend forDrawer(UUID userId, AthleteNow now) {
        if (!viewers.shownTo(userId)) {
            return null;
        }
        Instant day = now.today().atStartOfDay(now.zone()).toInstant();
        Instant month = now.today().withDayOfMonth(1).atStartOfDay(now.zone()).toInstant();
        TreeSet<String> unpriced = new TreeSet<>();
        AiSpend.Spent mine = spentOf(calls.spendByModelFor(userId, month, day), unpriced);
        AiSpend.Spent all = spentOf(calls.spendByModelAcrossAllUsers(month, day), unpriced);
        return new AiSpend(chatModel, mine, all, PRICES_OF, USD_PER_EUR, new ArrayList<>(unpriced));
    }

    /**
     * Quanto ha speso ogni atleta di un elenco, oggi e nel mese del suo piano: per la pagina «Utenti» degli admin (22/11,
     * DECISIONI 2026-11-21 (8), regola 9). Le righe le legge chi ha la pagina, una query per tutti gli atleti dell'elenco e
     * mai una per atleta ({@code AdminUsersRepository.spendFrom}, dal mese del rinnovo di ognuno); qui si mettono in euro,
     * con gli stessi prezzi del menu: due cifre diverse per la stessa spesa sarebbero una delle due falsa. Chi non ha speso
     * niente non è nella mappa. Un modello che la tabella non ha non si conta, come nel menu.
     */
    public Map<UUID, AiSpend.Spent> forAthletes(List<? extends AiCallRepository.UserModelSpend> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<AiCallRepository.ModelSpend>> byAthlete = new LinkedHashMap<>();
        for (AiCallRepository.UserModelSpend row : rows) {
            byAthlete.computeIfAbsent(row.getUserId(), id -> new ArrayList<>()).add(row);
        }
        Map<UUID, AiSpend.Spent> spent = new LinkedHashMap<>();
        byAthlete.forEach((id, mine) -> spent.put(id, spentOf(mine, new TreeSet<>())));
        return spent;
    }

    /** Le righe del registro, una per modello, sommate in una cifra per oggi e una per il mese. */
    private AiSpend.Spent spentOf(List<AiCallRepository.ModelSpend> rows, TreeSet<String> unpriced) {
        long todayTokens = 0;
        long monthTokens = 0;
        BigDecimal todayEuros = BigDecimal.ZERO;
        BigDecimal monthEuros = BigDecimal.ZERO;
        for (AiCallRepository.ModelSpend row : rows) {
            long todayIn = value(row.getTodayInput());
            long todayOut = value(row.getTodayOutput());
            long monthIn = value(row.getMonthInput());
            long monthOut = value(row.getMonthOutput());
            todayTokens += todayIn + todayOut;
            monthTokens += monthIn + monthOut;
            // Una riga senza modello è un turno della chat interrotto fra un giro di strumenti e l'altro
            // (AiBudgetGuard.recordRounds): ha risposto il modello della chat.
            String model = row.getModel() == null ? chatModel : row.getModel();
            BigDecimal today = euros(model, todayIn, value(row.getTodayCached()), todayOut);
            if (today == null) {
                if (monthIn + monthOut > 0) {
                    unpriced.add(model);
                }
                continue;
            }
            todayEuros = todayEuros.add(today);
            monthEuros = monthEuros.add(euros(model, monthIn, value(row.getMonthCached()), monthOut));
        }
        return new AiSpend.Spent(new AiSpend.Figure(todayTokens, todayEuros),
                new AiSpend.Figure(monthTokens, monthEuros));
    }

    /**
     * Quanto costa in euro una chiamata, o una somma di chiamate dello stesso modello: la tabella {@link #PRICES} e il
     * cambio {@link #USD_PER_EUR}, l'unico posto dove un prezzo diventa euro. Lo legge anche il tetto al mese dei piani
     * ({@link MonthlySpend}, lotto 4): un prezzo solo, perché il menu degli admin e il tetto non dicano due cifre per la
     * stessa spesa.
     *
     * @param input  i token in entrata, compresi quelli in cache
     * @param cached quanti dell'entrata erano in cache
     * @param output i token in uscita
     * @return gli euro, o null per un modello che la tabella non ha
     */
    public static BigDecimal euros(String model, long input, long cached, long output) {
        Price price = priceOf(model);
        return price == null ? null : euros(price.dollars(input, cached, output));
    }

    /** Il prezzo del modello, per prefisso del nome; null per un modello che la tabella non ha. */
    static Price priceOf(String model) {
        if (model == null) {
            return null;
        }
        return PRICES.entrySet().stream().filter(entry -> model.startsWith(entry.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    private static BigDecimal euros(BigDecimal dollars) {
        return dollars.divide(USD_PER_EUR, 6, RoundingMode.HALF_UP);
    }

    private static long value(Long sum) {
        return sum == null ? 0 : sum;
    }
}
