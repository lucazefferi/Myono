package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.repository.AiCallMoment;
import app.myono.repository.AiCallRepository;

/**
 * Dove sta un atleta nel mese del suo piano: quanto ha speso in dollari nel mese, nella settimana e oggi, e quante domande e
 * foto ha usato dove il piano le conta al giorno o a settimana - una domanda è un messaggio in chat
 * ({@link AiBudgetGuard#CHAT_FEATURE}, Luca 22/11: <i>«Solo i messaggi in chat»</i>), una foto una riga {@code photo:} (lotto 4 di DA-FARE §97; DECISIONI 2026-11-21 (7) e (8),
 * 2026-11-22 (10)). Decide {@link AiBudgetGuard}: questa classe misura e dice che cosa è finito, e quando torna.
 *
 * <p><b>Le regole.</b> Il tetto al mese del piano ({@link PlanCaps.Caps#monthDollars}) si divide in parti uguali fra le
 * settimane del mese ({@link RenewalMonth}: un quarto ciascuna, metà nella prova); <b>il giorno i di una settimana di L
 * giorni si ferma quando la spesa della settimana arriva a quota × i / L</b>, quindi quello che lunedì e martedì non usano
 * resta a mercoledì (il riporto nella settimana, 2026-11-21 (7): «il giorno non usato passa ai giorni dopo della stessa
 * settimana»), e l'ultimo giorno ha la settimana intera. Quello che la settimana non usa <b>non</b> passa alla settimana
 * dopo: la sua spesa non entra nella settimana nuova. Il mese si ferma comunque al suo tetto.
 *
 * <p><b>La parte che l'app spende da sola</b> (27/11): i commenti della Home, i messaggi della giornata e la domanda su una
 * nota ({@link AiBudgetGuard#isUnprompted}) si fermano anche al {@link AiBudgetGuard#UNPROMPTED_SHARE_PERCENT}% della
 * quota della settimana, con la regola del giorno i e un giorno di vantaggio ({@link Standing#unprompted}); le domande
 * dell'atleta no.
 *
 * <p><b>Da dove viene la spesa, senza una query in più per chiamata.</b> In dollari dai token del registro {@code ai_calls}
 * con i prezzi di {@link AiSpendMeter#dollars} (un prezzo solo). Due parti:
 * <ul>
 *   <li><b>oggi</b>, dalle chiamate delle ultime ventiquattro ore che il guardiano ha già letto per i secchi
 *       ({@link AiCallRepository#momentsFor}): nessuna lettura in più. Una chiamata ancora senza token, finché può essere in
 *       volo ({@link AiBudgetGuard#IN_FLIGHT}), vale la stima della sua corsia al prezzo dell'uscita, il più alto: la
 *       prenotazione del 14/11 detta in dollari; un commento della home, dal 28/11, quello che costa di solito
 *       ({@link AiBudgetGuard#ADVICE_ESTIMATE_OUTPUT});</li>
 *   <li><b>prima di oggi</b>, da una query sola per atleta ({@link AiCallRepository#spentInTheMonthBefore}), che una volta
 *       letta non cambia più fino a mezzanotte: si tiene in memoria con la chiave dell'atleta, dell'inizio del mese, della
 *       settimana e di oggi (al più {@link #REMEMBERED} atleti, per {@link #REMEMBERED_FOR}). Con mille atleti è una query
 *       al giorno ciascuno, non una per chiamata. Nei primi minuti dopo mezzanotte non si tiene: una chiamata partita alle
 *       23:59 scrive i suoi token dopo, e la somma di ieri letta prima non li avrebbe.</li>
 * </ul>
 * Il registro tiene novanta giorni: il mese più lungo ci sta.
 *
 * <p><b>Tutto nel fuso {@link RenewalMonth#ZONE}</b>, e da quando parte il piano ({@link AthletePlans.InForce#monthFrom}):
 * nel giorno in cui un admin assegna il Pro, quello che si è speso prima da Gratuito non conta nel mese del Pro, e quello
 * che si spende in prova non conta nei 0,34 $ del Gratuito. <b>E così le foto ripartono piene al cambio di piano</b> (DA-FARE
 * §107, punto 4): il giorno e la settimana si contano dal più tardi fra il loro inizio e la partenza del piano, e le foto
 * usate da Gratuito non tolgono niente alle 15 del Pro.
 * <p><b>Le foto si contano qui, non in un secchio</b> (dal 24/11, punto 6): le 15 del giorno del Pro e le 3 della settimana del
 * Gratuito si usano anche tutte di fila, e tornano con il giorno o la settimana dopo. Una foto non letta non conta (la sua
 * riga è passata a {@code unread:}, {@link AiBudgetGuard#photoUnread}): conta la sua spesa.
 *
 * <p><b>Il modello della chat ha un prezzo, o l'applicazione non parte</b> ({@link AiSpendMeter#requirePrice}, revisione
 * del 22/11): qui una chiamata di un modello senza prezzo si conta al prezzo del modello della chat, e se nemmeno quello
 * ce l'ha vale zero, e i tetti in dollari di tutti si spengono senza dirlo. {@code final} perché il costruttore rifiuta una
 * configurazione sbagliata (SpotBugs, {@code CT_CONSTRUCTOR_THROW}, come {@link AthletePlans}).
 */
@Service
public final class MonthlySpend {

    /** Quanti atleti si ricordano. */
    static final int REMEMBERED = 10_000;

    /** Per quanto si ricorda la spesa prima di oggi: la chiave cambia comunque a mezzanotte. */
    static final Duration REMEMBERED_FOR = Duration.ofHours(6);

    /** Dalla soglia di questa percentuale della settimana l'atleta va avvisato (regola 5 della 2026-11-21 (8)). */
    static final int WARN_PERCENT = 80;

    private final AiCallRepository calls;
    private final Clock clock;
    private final String chatModel;
    private final Cache<Key, Before> before = Caffeine.newBuilder()
            .maximumSize(REMEMBERED).expireAfterWrite(REMEMBERED_FOR).build();

    @Autowired
    public MonthlySpend(AiCallRepository calls,
            @Value("${spring.ai.openai.chat.options.model:gpt-6-luna}") String chatModel) {
        this(calls, chatModel, Clock.systemUTC());
    }

    /** Con l'orologio che si vuole: per le prove, che fissano il giorno del mese. */
    MonthlySpend(AiCallRepository calls, String chatModel, Clock clock) {
        AiSpendMeter.requirePrice(chatModel);
        this.calls = calls;
        this.chatModel = chatModel;
        this.clock = clock;
    }

    /**
     * Che cosa si è fermato: la spesa del giorno, della settimana o del mese, le domande della settimana, le foto del giorno
     * (il Pro) o della settimana (il Gratuito).
     */
    public enum Stop {
        SPEND_DAY_REACHED(Period.DAY),
        SPEND_WEEK_REACHED(Period.WEEK),
        SPEND_MONTH_REACHED(Period.MONTH),
        QUESTIONS_WEEK_REACHED(Period.WEEK),
        PHOTOS_DAY_REACHED(Period.DAY),
        PHOTOS_WEEK_REACHED(Period.WEEK);

        private final Period period;

        Stop(Period period) {
            this.period = period;
        }

        /** Quando torna: domani, con la settimana dopo, o con il rinnovo. */
        public Period period() {
            return period;
        }
    }

    /** Quando torna quello che si è fermato. */
    public enum Period {
        DAY, WEEK, MONTH
    }

    /**
     * Dove sta l'atleta adesso, per il guardiano che decide e per le pagine che lo dicono (lotto 5, attraverso
     * {@link AiBudgetGuard.Allowance}: il limite con il giorno, l'avviso all'80%).
     *
     * @param month          il mese del piano
     * @param today          oggi, nel fuso dei confini
     * @param spend          la spesa che si è fermata, o null
     * @param questions      le domande della settimana finite (il Gratuito: i messaggi in chat), o null
     * @param photos         le foto finite, del giorno (il Pro) o della settimana (il Gratuito), o null
     * @param weekNearlySpent la spesa della settimana è almeno all'{@link #WARN_PERCENT}% della sua parte
     * @param questionsThisWeek i messaggi in chat della settimana
     * @param photosToday    le foto di oggi, dalla partenza del piano se è di oggi
     * @param photosThisWeek le foto della settimana
     * @param unprompted     la parte della spesa che l'app fa da sola, finita per oggi o per la settimana (27/11), o null
     * @param weekSpent      i dollari spesi nella settimana, oggi compreso, o null se il piano non ha un tetto al mese
     * @param weekShare      la parte del tetto al mese che tocca alla settimana, o null come sopra: la barra di consumo
     *                       (28/11) è {@code weekSpent} su lei
     * @param spendBackDay   con la spesa del giorno finita, il primo giorno della settimana in cui c'è di nuovo posto: di
     *                       solito domani, ma più in là per chi in un giorno ha speso la parte di più giorni (28/11); null
     *                       altrimenti
     * @param unpromptedBackDay con la parte automatica del giorno finita, il primo giorno in cui ha di nuovo posto
     *                       ({@link #firstDayWithUnpromptedRoom}); null altrimenti
     */
    public record Standing(RenewalMonth month, LocalDate today, Stop spend, Stop questions, Stop photos,
            boolean weekNearlySpent, long questionsThisWeek, long photosToday, long photosThisWeek, Stop unprompted,
            BigDecimal weekSpent, BigDecimal weekShare, LocalDate spendBackDay, LocalDate unpromptedBackDay) {

        /** Senza la parte automatica e la settimana in dollari: per le prove che costruiscono una posizione a mano. */
        public Standing(RenewalMonth month, LocalDate today, Stop spend, Stop questions, Stop photos,
                boolean weekNearlySpent, long questionsThisWeek, long photosToday, long photosThisWeek) {
            this(month, today, spend, questions, photos, weekNearlySpent, questionsThisWeek, photosToday, photosThisWeek,
                    null, null, null, null, null);
        }

        /**
         * Il giorno in cui torna quello che l'app fa da sola (28/11, Luca sul «Il coach torna domani» di Davide: *«è
         * sbagliato»*): per la parte automatica del giorno il primo giorno con posto ({@code unpromptedBackDay}), non domani
         * per forza; e se anche la spesa è ferma, il più tardi dei due.
         */
        public LocalDate unpromptedBackOn() {
            LocalDate own = unprompted == null ? null
                    : unprompted == Stop.SPEND_DAY_REACHED && unpromptedBackDay != null ? unpromptedBackDay
                    : backOn(unprompted);
            LocalDate total = spend == null ? null : backOn(spend);
            if (own == null || total == null) {
                return own == null ? total : own;
            }
            return total.isAfter(own) ? total : own;
        }

        /**
         * Quanto della settimana è speso, in percento da 0 a 100 (28/11, la barra di consumo): la spesa della settimana
         * sulla sua parte del tetto al mese; 0 senza un tetto.
         */
        public int weekUsedPercent() {
            return percentOf(weekSpent, weekShare);
        }

        /**
         * Cosa ferma quello che l'app fa da sola - la corsia dei commenti, il bottone del cibo compreso, i messaggi della
         * giornata, la domanda su una nota ({@link AiBudgetGuard#isUnprompted}): la sua parte o la spesa, quello che torna più
         * tardi; null se niente (27/11).
         */
        public Stop forUnprompted() {
            return later(unprompted, spend);
        }

        /** Cosa ferma le domande: le domande della settimana o la spesa, quello che torna più tardi; null se niente. */
        public Stop forQuestions() {
            return later(questions, spend);
        }

        /** Cosa ferma le foto: le foto del giorno o della settimana, o la spesa, quello che torna più tardi; null se niente. */
        public Stop forPhotos() {
            return later(photos, spend);
        }

        /**
         * Il giorno in cui torna quello che si è fermato: domani, il primo della settimana dopo, il rinnovo. Per la spesa
         * del giorno, il giorno vero ({@code spendBackDay}): chi ha speso oggi la parte di tre giorni non torna domani.
         */
        public LocalDate backOn(Stop stop) {
            return switch (stop.period()) {
                case DAY -> stop == Stop.SPEND_DAY_REACHED && spendBackDay != null ? spendBackDay : today.plusDays(1);
                case WEEK -> month.weekOf(today).end();
                case MONTH -> month.renewal();
            };
        }

        private Stop later(Stop one, Stop other) {
            if (one == null || other == null) {
                return one == null ? other : one;
            }
            return backOn(other).isAfter(backOn(one)) ? other : one;
        }
    }

    /**
     * Dove sta l'atleta nel mese del suo piano.
     *
     * @param plan    il piano in vigore, con da quando parte il suo mese
     * @param caps    i tetti di quel piano
     * @param moments le chiamate dell'atleta da almeno l'inizio di oggi ({@link AiCallRepository#momentsFor}): la spesa di
     *                oggi si conta da qui
     */
    public Standing standing(UUID userId, AthletePlans.InForce plan, PlanCaps.Caps caps, List<AiCallMoment> moments) {
        Instant now = clock.instant();
        LocalDate today = RenewalMonth.dayOf(now);
        RenewalMonth month = RenewalMonth.of(plan, today);
        RenewalMonth.Week week = month.weekOf(today);
        Instant from = plan.monthFrom();
        Instant dayStart = RenewalMonth.startOf(today);
        Instant todayFrom = later(dayStart, from);
        Before earlier = before(userId, month.countsFrom(plan), later(RenewalMonth.startOf(week.start()), from),
                dayStart, now);

        BigDecimal todayDollars = BigDecimal.ZERO;
        long todayQuestions = 0;
        long todayPhotos = 0;
        BigDecimal todayUnprompted = BigDecimal.ZERO;
        for (AiCallMoment call : moments) {
            if (call.at() == null || call.at().isBefore(todayFrom)) {
                continue;
            }
            BigDecimal dollars = dollarsOf(call, now);
            todayDollars = todayDollars.add(dollars);
            if (AiBudgetGuard.isUnprompted(call.feature())) {
                todayUnprompted = todayUnprompted.add(dollars);
            }
            todayQuestions += AiBudgetGuard.CHAT_FEATURE.equals(call.feature()) ? 1 : 0;
            todayPhotos += call.isOf(AiBudgetGuard.PHOTO_PREFIX) ? 1 : 0;
        }
        long questions = earlier.weekQuestions() + todayQuestions;
        long weekPhotos = earlier.weekPhotos() + todayPhotos;

        Stop spend = null;
        Stop unprompted = null;
        LocalDate spendBackDay = null;
        LocalDate unpromptedBackDay = null;
        boolean nearly = false;
        BigDecimal weekSpent = null;
        BigDecimal weekShare = null;
        BigDecimal cap = caps.monthDollars();
        if (cap != null && cap.signum() > 0) {
            BigDecimal monthSpent = earlier.monthDollars().add(todayDollars);
            weekSpent = earlier.weekDollars().add(todayDollars);
            weekShare = cap.divide(BigDecimal.valueOf(month.weeks().size()), 10, RoundingMode.HALF_UP);
            BigDecimal todayShare = weekShare.multiply(BigDecimal.valueOf(week.dayNumber(today)))
                    .divide(BigDecimal.valueOf(week.days()), 10, RoundingMode.HALF_UP);
            if (monthSpent.compareTo(cap) >= 0) {
                spend = Stop.SPEND_MONTH_REACHED;
            } else if (weekSpent.compareTo(weekShare) >= 0) {
                spend = Stop.SPEND_WEEK_REACHED;
            } else if (weekSpent.compareTo(todayShare) >= 0) {
                spend = Stop.SPEND_DAY_REACHED;
                spendBackDay = firstDayWithRoom(week, today, weekSpent, weekShare);
            }
            // Con un giorno di vantaggio (revisione del 27/11): il 25% del solo primo giorno di un Pro è 2,5 centesimi, e
            // una Home con quattro riquadri da riscrivere dopo il buongiorno, pesati alla stima finché sono in volo, lo
            // passava in un giorno qualunque.
            BigDecimal unpromptedSpent = earlier.weekUnpromptedDollars().add(todayUnprompted);
            unprompted = unpromptedStop(unpromptedSpent, unpromptedWeekMax(weekShare),
                    unpromptedMax(week, today, weekShare));
            if (unprompted == Stop.SPEND_DAY_REACHED) {
                unpromptedBackDay = firstDayWithUnpromptedRoom(week, today, unpromptedSpent, weekShare);
            }
            nearly = weekSpent.multiply(BigDecimal.valueOf(100))
                    .compareTo(weekShare.multiply(BigDecimal.valueOf(WARN_PERCENT))) >= 0;
        }
        Stop questionsStop = caps.questionsPerWeek() > 0 && questions >= caps.questionsPerWeek()
                ? Stop.QUESTIONS_WEEK_REACHED : null;
        Stop photosStop = caps.photosPerWeek() > 0 && weekPhotos >= caps.photosPerWeek() ? Stop.PHOTOS_WEEK_REACHED
                : caps.photosPerDay() > 0 && todayPhotos >= caps.photosPerDay() ? Stop.PHOTOS_DAY_REACHED : null;
        return new Standing(month, today, spend, questionsStop, photosStop, nearly, questions, todayPhotos, weekPhotos,
                unprompted, weekSpent, weekShare, spendBackDay, unpromptedBackDay);
    }

    /**
     * Il primo giorno dopo oggi in cui la parte automatica ha di nuovo posto: quello in cui il suo
     * {@link AiBudgetGuard#UNPROMPTED_SHARE_PERCENT}% della quota, con il giorno di vantaggio di {@link #unpromptedStop}
     * (il giorno k vale k + 1 giorni, mai più della settimana), supera la spesa automatica. Chi l'ha finita per oggi è
     * sotto la parte della settimana, e con il giorno di vantaggio il penultimo giorno vale già la settimana intera: al più
     * tardi è quello.
     */
    static LocalDate firstDayWithUnpromptedRoom(RenewalMonth.Week week, LocalDate today, BigDecimal spent,
            BigDecimal weekShare) {
        for (int day = week.dayNumber(today) + 1; day <= week.days(); day++) {
            LocalDate date = week.start().plusDays(day - 1L);
            if (spent.compareTo(unpromptedMax(week, date, weekShare)) < 0) {
                return date;
            }
        }
        return today.plusDays(1);
    }

    /**
     * Il primo giorno dopo oggi in cui la settimana ha di nuovo posto: quello in cui la sua parte, quota × k / L, supera la
     * spesa. Domani per chi ha passato di poco la parte di oggi; più in là per chi ha speso in un giorno la parte di più
     * giorni - e allora «torna domani» sarebbe falso, e la barra del menu ricomincerebbe il conto a ogni mezzanotte
     * (revisione del 28/11: senza i contatori per azione succede a ogni domanda lunga di un Gratuito). La spesa è sotto la
     * quota della settimana, quindi al più tardi è l'ultimo giorno.
     */
    static LocalDate firstDayWithRoom(RenewalMonth.Week week, LocalDate today, BigDecimal weekSpent, BigDecimal weekShare) {
        int days = week.days();
        for (int day = week.dayNumber(today) + 1; day <= days; day++) {
            BigDecimal share = weekShare.multiply(BigDecimal.valueOf(day)).divide(BigDecimal.valueOf(days), 10,
                    RoundingMode.HALF_UP);
            if (weekSpent.compareTo(share) < 0) {
                return week.start().plusDays(day - 1L);
            }
        }
        return today.plusDays(1);
    }

    /**
     * Quanto di una parte è speso, in percento da 0 a 100: 0 senza una parte. La barra del menu e quella della pagina «Utenti»
     * (28/11) contano così, una regola sola.
     */
    public static int percentOf(BigDecimal spent, BigDecimal share) {
        if (spent == null || share == null || share.signum() <= 0) {
            return 0;
        }
        int percent = spent.multiply(BigDecimal.valueOf(100)).divide(share, 0, RoundingMode.HALF_UP).intValue();
        return Math.max(0, Math.min(100, percent));
    }

    /**
     * La parte automatica (27/11): finita per la settimana quando arriva al suo massimo della settimana, per oggi quando
     * arriva a quello di oggi ({@link #unpromptedMax}); null se c'è posto.
     */
    private static Stop unpromptedStop(BigDecimal spent, BigDecimal weekMax, BigDecimal todayMax) {
        if (spent.compareTo(weekMax) >= 0) {
            return Stop.SPEND_WEEK_REACHED;
        }
        return spent.compareTo(todayMax) >= 0 ? Stop.SPEND_DAY_REACHED : null;
    }

    /**
     * Quanto l'app può spendere da sola nella settimana fino a oggi compreso: il {@link AiBudgetGuard#UNPROMPTED_SHARE_PERCENT}%
     * della parte della settimana con un giorno di vantaggio, quota × min(L, i + 1) / L (27/11: il 25% del solo primo giorno
     * di un Pro è 2,5 centesimi, e una Home con quattro riquadri da riscrivere lo passava in un giorno qualunque). Una regola
     * sola per il guardiano e per la riga «Automatica» della pagina «Utenti» (30/11, Luca: «prima ragiona bene il calcolo»),
     * che la confronta con la spesa automatica della settimana, oggi compreso.
     */
    public static BigDecimal unpromptedMax(RenewalMonth.Week week, LocalDate today, BigDecimal weekShare) {
        BigDecimal ahead = weekShare.multiply(BigDecimal.valueOf(Math.min(week.days(), week.dayNumber(today) + 1)))
                .divide(BigDecimal.valueOf(week.days()), 10, RoundingMode.HALF_UP);
        return unpromptedWeekMax(ahead);
    }

    /** Il {@link AiBudgetGuard#UNPROMPTED_SHARE_PERCENT}% di una parte: della settimana intera, il massimo della settimana. */
    public static BigDecimal unpromptedWeekMax(BigDecimal share) {
        return share.multiply(BigDecimal.valueOf(AiBudgetGuard.UNPROMPTED_SHARE_PERCENT))
                .divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP);
    }

    /**
     * Quanto costa in dollari una chiamata di oggi: i suoi token al prezzo del suo modello; una senza token, finché può essere
     * in volo o se ha risposto senza dire quanto è costata, la stima della sua corsia al prezzo dell'uscita
     * ({@link AiBudgetGuard#weighsItsEstimate}) - un commento della home, dal 28/11, quello che costa di solito
     * ({@link AiBudgetGuard#ADVICE_ESTIMATE_OUTPUT}); altrimenti niente (una chiamata fallita). Un modello che la tabella
     * non ha si conta al prezzo del modello della chat, come una riga senza modello: il tetto non lascia passare gratis
     * quello che non sa prezzare.
     */
    BigDecimal dollarsOf(AiCallMoment call, Instant now) {
        if (call.tokens() == null) {
            if (!AiBudgetGuard.weighsItsEstimate(call, now)) {
                return BigDecimal.ZERO;
            }
            if (call.isOf(AiBudgetGuard.ADVICE_PREFIX)) {
                // Un commento della home in volo pesa quanto costa di solito, non il suo tetto (28/11, ADVICE_ESTIMATE_OUTPUT).
                return priced(chatModel, AiBudgetGuard.ADVICE_ESTIMATE_INPUT, 0, AiBudgetGuard.ADVICE_ESTIMATE_OUTPUT);
            }
            long estimate = AiBudgetGuard.estimateOf(call.feature());
            return estimate == 0 ? BigDecimal.ZERO : priced(chatModel, 0, 0, estimate);
        }
        long cached = call.cachedTokens() == null ? 0 : call.cachedTokens();
        long output = call.outputTokens() == null ? 0 : call.outputTokens();
        BigDecimal dollars = call.model() == null ? null
                : AiSpendMeter.dollars(call.model(), call.inputTokens(), cached, output);
        return dollars != null ? dollars : priced(chatModel, call.inputTokens(), cached, output);
    }

    private static BigDecimal priced(String model, long input, long cached, long output) {
        BigDecimal dollars = AiSpendMeter.dollars(model, input, cached, output);
        return dollars == null ? BigDecimal.ZERO : dollars;
    }

    /** La spesa e i contatori prima di oggi, dalla memoria o da una lettura sola. */
    private Before before(UUID userId, Instant monthFrom, Instant weekFrom, Instant dayStart, Instant now) {
        if (!monthFrom.isBefore(dayStart)) {
            // Il piano è partito oggi: prima di oggi non c'è niente del suo mese, e niente da leggere.
            return Before.NOTHING;
        }
        Key key = new Key(userId, monthFrom, weekFrom, dayStart);
        Before remembered = before.getIfPresent(key);
        if (remembered != null) {
            return remembered;
        }
        Before read = read(userId, monthFrom, weekFrom, dayStart);
        if (now.isAfter(dayStart.plus(AiBudgetGuard.IN_FLIGHT))) {
            before.put(key, read);
        }
        return read;
    }

    private Before read(UUID userId, Instant monthFrom, Instant weekFrom, Instant dayStart) {
        BigDecimal month = BigDecimal.ZERO;
        BigDecimal week = BigDecimal.ZERO;
        BigDecimal unprompted = BigDecimal.ZERO;
        long questions = 0;
        long photos = 0;
        for (AiCallRepository.MonthSpend row : calls.spentInTheMonthBefore(userId, monthFrom, weekFrom, dayStart,
                AiBudgetGuard.CHAT_FEATURE)) {
            String model = row.getModel() == null || AiSpendMeter.priceOf(row.getModel()) == null ? chatModel
                    : row.getModel();
            month = month.add(priced(model, value(row.getMonthInput()), value(row.getMonthCached()),
                    value(row.getMonthOutput())));
            week = week.add(priced(model, value(row.getWeekInput()), value(row.getWeekCached()),
                    value(row.getWeekOutput())));
            unprompted = unprompted.add(priced(model, value(row.getWeekUnpromptedInput()),
                    value(row.getWeekUnpromptedCached()), value(row.getWeekUnpromptedOutput())));
            questions += value(row.getWeekQuestions());
            photos += value(row.getWeekPhotos());
        }
        return new Before(month, week, questions, photos, unprompted);
    }

    private static Instant later(Instant boundary, Instant planFrom) {
        return planFrom != null && planFrom.isAfter(boundary) ? planFrom : boundary;
    }

    private static long value(Long sum) {
        return sum == null ? 0 : sum;
    }

    /** Quante voci ricorda: per le prove, che vedono una lettura tenuta o non tenuta. */
    long remembered() {
        before.cleanUp();
        return before.estimatedSize();
    }

    /** La chiave della memoria: l'atleta, e i tre confini che decidono la somma. */
    private record Key(UUID userId, Instant monthFrom, Instant weekFrom, Instant dayStart) {
    }

    /** La spesa e i contatori prima di oggi. */
    private record Before(BigDecimal monthDollars, BigDecimal weekDollars, long weekQuestions, long weekPhotos,
            BigDecimal weekUnpromptedDollars) {

        static final Before NOTHING = new Before(BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, BigDecimal.ZERO);
    }
}
