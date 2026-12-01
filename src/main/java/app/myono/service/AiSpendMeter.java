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
 * Quanto hanno speso le chiamate al modello, in token e in dollari, per il menu laterale di chi è in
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
 * {@link #PRICES_OF}. <b>In dollari, come la fattura</b> (Davide, 27/11: <i>«mostra le cifre di costo in dollari ovunque, tara
 * limite mensile di conseguenza»</i>): fino ad allora le cifre erano in euro a un cambio fisso del 05/10, e confrontate con la
 * dashboard di OpenAI sembravano un'altra spesa. La fattura vera è lì. Quando un prezzo cambia si cambiano la tabella e la
 * data insieme.
 */
@Service
public class AiSpendMeter {

    /**
     * Il giorno dell'ultimo prezzo entrato in {@link #PRICES}: il 05/10, gpt-6-luna. La pagina lo dice sotto le cifre.
     */
    static final LocalDate PRICES_OF = LocalDate.of(2026, 10, 5);

    private static final BigDecimal A_MILLION = BigDecimal.valueOf(1_000_000);

    /**
     * Il prezzo medio misurato di un milione di token, cache e uscita comprese: 0,119 $ (22/11). È quello da cui sono
     * tarati i tetti in token del giorno ({@code app.ai.<piano>.daily-athlete-token-cap}, il commento in
     * {@code application.properties}), e dal 28/11 quello che il riquadro «Come funzionano i limiti» della pagina «Utenti»
     * dice all'admin, e con cui la pagina traduce in token i massimi in dollari ({@link #tokensWorth}).
     */
    public static final BigDecimal AVERAGE_DOLLARS_PER_MILLION = new BigDecimal("0.119");

    /**
     * Quanti token valgono dei dollari al prezzo medio ({@link #AVERAGE_DOLLARS_PER_MILLION}); zero senza dollari. Una stima,
     * che la pagina «Utenti» scrive con «≈» accanto ai token spesi (28/11: «dicono solo token consumati ma non su quanti»).
     */
    public static long tokensWorth(BigDecimal dollars) {
        if (dollars == null || dollars.signum() <= 0) {
            return 0;
        }
        return dollars.multiply(A_MILLION).divide(AVERAGE_DOLLARS_PER_MILLION, 0, java.math.RoundingMode.HALF_UP)
                .longValue();
    }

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
     * I modelli che questa applicazione chiama, per nome: OpenAI risponde con il nome della versione
     * («gpt-4.1-mini-2025-04-14»), che prende il prezzo del suo nome ({@link #priceOf}). gpt-4o-mini e gpt-4.1-mini ci sono perché il mese di ottobre è cominciato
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
        return new AiSpend(chatModel, mine, all, PRICES_OF, new ArrayList<>(unpriced));
    }

    /**
     * Quanto ha speso ogni atleta di un elenco, oggi e nel mese del suo piano: per la pagina «Utenti» degli admin (22/11,
     * DECISIONI 2026-11-21 (8), regola 9). Le righe le legge chi ha la pagina, una query per tutti gli atleti dell'elenco e
     * mai una per atleta ({@code AdminUsersRepository.spendFrom}, dal mese del rinnovo di ognuno); qui si mettono in dollari,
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

    /**
     * La spesa della settimana di ogni atleta di una pagina, in dollari (28/11, la barra della pagina «Utenti»), dalle
     * stesse righe di {@link #forAthletes}: una riga senza modello al prezzo del modello della chat, come lì.
     */
    public Map<UUID, BigDecimal> weekForAthletes(List<app.myono.repository.AdminUsersRepository.Spend> rows) {
        return perAthlete(rows, row -> dollars(modelOf(row), row.weekIn(), row.weekCached(), row.weekOut()));
    }

    /**
     * La spesa del mese vero di ogni atleta di una pagina, in dollari (28/11, «Utenti»: il mese dal giorno in cui il piano è
     * cambiato davvero, che un reset non sposta), dalle stesse righe e con la stessa regola di {@link #weekForAthletes}.
     */
    public Map<UUID, BigDecimal> realMonthForAthletes(List<app.myono.repository.AdminUsersRepository.Spend> rows) {
        return perAthlete(rows, row -> dollars(modelOf(row), row.realIn(), row.realCached(), row.realOut()));
    }

    /**
     * La spesa automatica di oggi di ogni atleta di una pagina, in dollari (la riga «Automatica» di «Utenti»: della settimana
     * dal 30/11, di oggi dal 01/12 come la conta il guardiano): le corsie che l'app usa da sola, con la stessa regola di
     * {@link #weekForAthletes}.
     */
    public Map<UUID, BigDecimal> todayUnpromptedForAthletes(List<app.myono.repository.AdminUsersRepository.Spend> rows) {
        return perAthlete(rows, row -> dollars(modelOf(row), row.todayUnpromptedIn(), row.todayUnpromptedCached(),
                row.todayUnpromptedOut()));
    }

    /**
     * Quanto costano in dollari delle righe del registro di un modello, con le regole del menu e della pagina «Utenti»: una
     * riga senza modello al prezzo della chat, un modello che la tabella non ha vale zero. Per la pagina «Costi» e il suo
     * lavoro di notte (01/12, {@link AiCostDays}): un prezzo solo, o la storia direbbe un'altra cifra del menu per lo
     * stesso giorno.
     */
    public BigDecimal ledgerDollars(String model, long input, long cached, long output) {
        BigDecimal priced = dollars(model == null ? chatModel : model, input, cached, output);
        return priced == null ? BigDecimal.ZERO : priced;
    }

    private String modelOf(app.myono.repository.AdminUsersRepository.Spend row) {
        return row.model() == null ? chatModel : row.model();
    }

    /** Le righe di una pagina, una per atleta e modello, sommate in dollari per atleta; un modello senza prezzo vale zero. */
    private static Map<UUID, BigDecimal> perAthlete(List<app.myono.repository.AdminUsersRepository.Spend> rows,
            java.util.function.Function<app.myono.repository.AdminUsersRepository.Spend, BigDecimal> priced) {
        Map<UUID, BigDecimal> spent = new LinkedHashMap<>();
        if (rows == null) {
            return spent;
        }
        for (app.myono.repository.AdminUsersRepository.Spend row : rows) {
            BigDecimal dollars = priced.apply(row);
            spent.merge(row.userId(), dollars == null ? BigDecimal.ZERO : dollars, BigDecimal::add);
        }
        return spent;
    }

    /** Le righe del registro, una per modello, sommate in una cifra per oggi e una per il mese. */
    private AiSpend.Spent spentOf(List<AiCallRepository.ModelSpend> rows, TreeSet<String> unpriced) {
        long todayTokens = 0;
        long monthTokens = 0;
        BigDecimal todayDollars = BigDecimal.ZERO;
        BigDecimal monthDollars = BigDecimal.ZERO;
        for (AiCallRepository.ModelSpend row : rows) {
            long todayIn = value(row.getTodayInput());
            long todayOut = value(row.getTodayOutput());
            long monthIn = value(row.getMonthInput());
            long monthOut = value(row.getMonthOutput());
            todayTokens += todayIn + todayOut;
            monthTokens += monthIn + monthOut;
            // Una riga senza modello è un turno della chat interrotto fra un giro di strumenti e l'altro
            // (AiBudgetGuard.recordRounds): ha risposto il modello della chat. O una nota corretta, il suo embedding
            // (AiBudgetGuard.recordInputTokens): contato al prezzo della chat, per eccesso, su poche centinaia di token.
            String model = row.getModel() == null ? chatModel : row.getModel();
            BigDecimal today = dollars(model, todayIn, value(row.getTodayCached()), todayOut);
            if (today == null) {
                if (monthIn + monthOut > 0) {
                    unpriced.add(model);
                }
                continue;
            }
            todayDollars = todayDollars.add(today);
            monthDollars = monthDollars.add(dollars(model, monthIn, value(row.getMonthCached()), monthOut));
        }
        return new AiSpend.Spent(new AiSpend.Figure(todayTokens, todayDollars),
                new AiSpend.Figure(monthTokens, monthDollars));
    }

    /**
     * Quanto costa in dollari una chiamata, o una somma di chiamate dello stesso modello: la tabella {@link #PRICES}, l'unico
     * posto dove dei token diventano una spesa. Lo legge anche il tetto al mese dei piani
     * ({@link MonthlySpend}, lotto 4): un prezzo solo, perché il menu degli admin e il tetto non dicano due cifre per la
     * stessa spesa.
     *
     * @param input  i token in entrata, compresi quelli in cache
     * @param cached quanti dell'entrata erano in cache
     * @param output i token in uscita
     * @return i dollari, o null per un modello che la tabella non ha
     */
    public static BigDecimal dollars(String model, long input, long cached, long output) {
        Price price = priceOf(model);
        return price == null ? null : price.dollars(input, cached, output);
    }

    /**
     * Una versione datata di un modello della tabella: il nome, un trattino e la data, come OpenAI risponde
     * («gpt-4.1-mini-2025-04-14»).
     */
    private static final java.util.regex.Pattern DATED = java.util.regex.Pattern.compile("-\\d{4}-\\d{2}-\\d{2}");

    /**
     * Il prezzo del modello: il nome della tabella, o lo stesso nome con la data della versione; null per un modello che
     * la tabella non ha.
     *
     * <p><b>Non un prefisso qualunque</b> (revisione del 22/11): «gpt-6-luna-pro» prendeva il prezzo di «gpt-6-luna», e un
     * modello nuovo che costa dieci volte tanto si contava come quello vecchio, senza che niente lo dicesse. Il prefisso
     * serve solo alle versioni datate, e vale solo per quella forma.
     */
    static Price priceOf(String model) {
        if (model == null) {
            return null;
        }
        Price exact = PRICES.get(model);
        if (exact != null) {
            return exact;
        }
        return PRICES.entrySet().stream()
                .filter(entry -> model.startsWith(entry.getKey())
                        && DATED.matcher(model.substring(entry.getKey().length())).matches())
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    /**
     * Il modello della chat deve avere un prezzo, o l'applicazione non parte (revisione del 22/11). Il tetto al mese dei
     * piani è in dollari ({@link MonthlySpend}), e una chiamata di un modello senza prezzo valeva zero: un modello nuovo
     * scritto in {@code spring.ai.openai.chat.options.model} prima della sua riga in {@link #PRICES} spegneva i tetti
     * in dollari di tutti, in silenzio.
     *
     * @throws IllegalStateException per un modello che la tabella non ha, con il nome e cosa fare
     */
    static void requirePrice(String chatModel) {
        if (priceOf(chatModel) == null) {
            throw new IllegalStateException("spring.ai.openai.chat.options.model is '" + chatModel
                    + "', which has no price in AiSpendMeter.PRICES: the monthly caps in dollars would count its calls as"
                    + " free. Add its price (and PRICES_OF) before switching to it.");
        }
    }

    private static long value(Long sum) {
        return sum == null ? 0 : sum;
    }
}
