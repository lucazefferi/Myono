package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AdminFigures;
import app.myono.dto.AdminUsersPage;
import app.myono.dto.AiSpend;
import app.myono.dto.LimitsSummary;
import app.myono.exception.NotFoundException;
import app.myono.model.AccountStatus;
import app.myono.model.AthletePlan;
import app.myono.model.PlanInForce;
import app.myono.repository.AdminUsersRepository;
import app.myono.security.AdminAccounts;
import app.myono.security.SessionTerminator;
import app.myono.util.AfterCommit;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * La pagina «Utenti» degli admin: chi c'è, quanto spende, quanto entra, e il piano e l'attivazione di ognuno
 * (DECISIONI 2026-11-21 (8), regola 9; 2026-11-22 (10), punti 4 e 7; lotto 2 di DA-FARE §97).
 *
 * <p><b>Chi può cosa.</b> Arriva qui solo un admin ({@code AdminGate}, a ogni richiesta). Un admin cambia il piano e lo
 * stato degli atleti e il proprio piano - anche «Senza limiti», che è solo suo -, **mai quello dell'altro admin**: il
 * rifiuto è qui, nel server, e non solo un bottone che manca, così un account admin rubato non toglie i poteri all'altro.
 * Il valore del piano si legge severo ({@link #planOf}): uno che non si riconosce si rifiuta ({@link Refused}, un 400), non
 * è un Gratuito.
 *
 * <p><b>Ogni cambio lascia una riga</b> in {@code account_changes} (chi, a chi, cosa, prima, dopo; per id) e una riga
 * {@code SECURITY} nel registro con i soli id, e vale subito: {@link AthletePlans#forget} dopo il commit.
 *
 * <p><b>Il mese di ogni riga è quello del piano di quell'atleta</b>, dal giorno del suo rinnovo (DECISIONI 2026-11-22 (10),
 * punto 1; {@link RenewalMonth} con il piano in vigore di {@link AthletePlans}), per la spesa e per le aperture: la cifra
 * «su» il tetto è quella che il tetto conta ({@link MonthlySpend}), e il tetto è quello del piano ({@link PlanCaps}), un
 * posto solo. Fino al lotto 4 era il mese di calendario e una tabella di tetti scritta qui. Gli inizi sono diversi per ogni
 * riga, ma le query restano per pagina: tre, l'elenco, le aperture del mese e la spesa, con gli inizi come array
 * ({@link AdminUsersRepository#monthOpens}, {@link AdminUsersRepository#spendFrom}). «Senza limiti» non ha un mese suo:
 * per lui il mese di calendario, dal primo.
 *
 * <p><b>Eliminare un account</b> (Luca, 22/11: «nel pannello admin devi mettere anche l'email e la possibilità di
 * eliminare account (droppa tutti i suoi dati)»): {@link #deleteAccount}, con l'email riscritta, per la strada sola di
 * {@link GdprService#erase}. Mai un altro admin, mai sé stessi.
 */
@Service
public class AdminUsers {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    /**
     * Venti righe sono una pagina, e non le dieci degli altri elenchi (src/main/resources/CLAUDE.md): Luca, 28/11,
     * <i>«Pagina da 20»</i>, con le tre barre di ogni riga che fanno la riga alta mezzo schermo. Dal 22/11 al 28/11 erano
     * cinquanta (<i>«Utenti 50 righe per pagina»</i>, quando la riga era una riga sola); chi non è in pagina si trova con
     * la ricerca.
     */
    public static final int A_PAGE = 20;

    /** Quante parole della ricerca contano: nome, cognome e qualcosa; le altre si lasciano, come i caratteri oltre il tetto. */
    static final int SEARCH_WORDS = 5;

    /**
     * Un cambio rifiutato, senza scrivere niente: l'altro admin ({@code forbidden}, che la pagina dice con un 403) o un
     * valore che non è un piano (un 400). Un'eccezione del servizio e non una del web: il controller la traduce.
     */
    public static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final boolean forbidden;

        Refused(boolean forbidden) {
            super(forbidden ? "Another admin cannot be changed" : "Not a plan");
            this.forbidden = forbidden;
        }

        /** Vero per l'altro admin (e per sé, nell'eliminazione), falso per un valore che non si legge. */
        public boolean forbidden() {
            return forbidden;
        }
    }

    /** Cosa cambia una riga del registro. */
    static final String PLAN = "PLAN";
    static final String STATUS = "STATUS";

    private final AdminUsersRepository rows;
    private final AdminAccounts admins;
    private final AthletePlans plans;
    private final PlanCaps caps;
    private final AiSpendMeter spend;
    private final IdGenerator ids;
    private final Clock clock;
    private final Erasure erasure;

    /**
     * Chi elimina un account, per {@link #deleteAccount}: la strada sola di {@link GdprService#erase}, le sessioni di chi se
     * ne va, e il limite delle eliminazioni di ogni admin. Tre collaboratori di una cosa sola, insieme.
     */
    record Erasure(GdprService gdpr, SessionTerminator sessions, RateLimiter limits) {
    }

    /** Le chiamate al minuto di un atleta, per il riquadro dei limiti; letto dalla configurazione ({@link #limits}). */
    private long perMinute = 10;
    /** I giorni della prova, per il riquadro dei limiti. */
    private int trialDays = 14;
    /** Le foto caricate all'ora di un atleta, per il riquadro dei limiti. */
    private long photosPerHour = 20;

    @Autowired
    void setPhotosPerHour(
            @Value("${app.ratelimit.photos-per-hour:20}") long photosPerHour) {
        this.photosPerHour = photosPerHour;
    }

    @Autowired
    void setPerMinute(@Value("${app.ratelimit.ai-per-minute:10}") long perMinute) {
        this.perMinute = perMinute;
    }

    @Autowired
    void setTrialDays(@Value("${app.plan.trial-days:14}") int trialDays) {
        this.trialDays = trialDays;
    }

    /**
     * Le regole dei limiti con i numeri di adesso, per il riquadro in cima alla pagina (28/11): dai tetti dei piani, mai
     * scritti nel template.
     */
    public LimitsSummary limits() {
        return new LimitsSummary(caps.of(PlanInForce.PRO).monthDollars(),
                caps.of(PlanInForce.FREE).monthDollars(), caps.of(PlanInForce.TRIAL).monthDollars(), trialDays,
                AiBudgetGuard.UNPROMPTED_SHARE_PERCENT, perMinute, photosPerHour,
                caps.of(PlanInForce.UNLIMITED).tokensPerDay(), AiSpendMeter.AVERAGE_DOLLARS_PER_MILLION);
    }

    /** Quante eliminazioni un admin fa in un'ora: abbastanza per pulire un elenco a mano, poche per un account rubato. */
    static final int DELETIONS_PER_HOUR = 10;

    @Autowired
    public AdminUsers(AdminUsersRepository rows, AdminAccounts admins, AthletePlans plans, PlanCaps caps,
            AiSpendMeter spend, IdGenerator ids, GdprService gdpr, SessionTerminator sessions, RateLimiter limits) {
        this(rows, admins, plans, caps, spend, ids, Clock.systemUTC().withZone(AppOpens.ZONE),
                new Erasure(gdpr, sessions, limits));
    }

    AdminUsers(AdminUsersRepository rows, AdminAccounts admins, AthletePlans plans, PlanCaps caps, AiSpendMeter spend,
            IdGenerator ids, Clock clock, Erasure erasure) {
        this.rows = rows;
        this.admins = admins;
        this.plans = plans;
        this.caps = caps;
        this.spend = spend;
        this.ids = ids;
        this.clock = clock;
        this.erasure = erasure;
    }

    /**
     * Una pagina dell'elenco per l'admin che guarda: quattro query, l'elenco, la spesa di oggi, della settimana e del mese
     * delle sue righe, e le aperture del mese e (dal 28/11) della settimana, ognuna dal piano di quell'atleta.
     *
     * @param query la ricerca scritta nel campo in cima (Luca, 22/11), o null: ogni parola nel nome o nell'email
     *              ({@link AdminUsersRepository#page}); si legge con {@link #searched}
     */
    @Transactional(readOnly = true)
    public AdminUsersPage page(UUID viewer, int page, String query) {
        int index = Math.max(0, page);
        String search = searched(query);
        List<String> words = search == null ? List.of()
                : java.util.Arrays.stream(search.split(" ")).limit(SEARCH_WORDS).map(AdminUsersRepository::containing)
                        .toList();
        LocalDate today = LocalDate.now(clock);
        // In long: il numero viene dall'indirizzo, e ?p=2147483647 per dieci traboccava in un OFFSET negativo, un 500
        // (revisione del 22/11). Una pagina oltre la fine torna alla prima, qui sotto.
        List<AdminUsersRepository.Row> found = rows.page(viewer, today, words, A_PAGE + 1,
                (long) index * A_PAGE);
        boolean more = found.size() > A_PAGE;
        List<AdminUsersRepository.Row> shown = more ? found.subList(0, A_PAGE) : found;
        if (shown.isEmpty() && index > 0) {
            // Una pagina oltre la fine (un indirizzo vecchio, o una ricerca che trova meno): i totali li dà la prima.
            return page(viewer, 0, search);
        }

        List<UUID> ids = new ArrayList<>(shown.size());
        List<Instant> monthFroms = new ArrayList<>(shown.size());
        List<Instant> weekFroms = new ArrayList<>(shown.size());
        List<BigDecimal> weekShares = new ArrayList<>(shown.size());
        List<LocalDate> monthDays = new ArrayList<>(shown.size());
        List<LocalDate> weekDays = new ArrayList<>(shown.size());
        List<AthletePlans.InForce> inForce = new ArrayList<>(shown.size());
        // Il mese vero di chi è stato resettato in questo mese (28/11), o null; per gli altri la query conta dal mese.
        List<RealMonth> realMonths = new ArrayList<>(shown.size());
        List<Instant> realFroms = new ArrayList<>(shown.size());
        for (AdminUsersRepository.Row row : shown) {
            AccountStatus status = AccountStatus.fromIdOrPending(row.status());
            AthletePlans.InForce plan = plans.inForce(new AthletePlans.Saved(AthletePlan.fromIdOrFree(row.plan()),
                    row.adminLivesPlan(), row.trialEndsAt(), row.planSince(), row.createdAt()),
                    admins.isAdmin(row.email(), status));
            Instant from = monthFrom(plan, today, clock.instant());
            ids.add(row.id());
            inForce.add(plan);
            monthFroms.add(from);
            weekFroms.add(weekFrom(plan, today, from));
            weekShares.add(weekShare(plan, today));
            monthDays.add(RenewalMonth.dayOf(from));
            weekDays.add(RenewalMonth.dayOf(weekFroms.getLast()));
            RealMonth real = realMonth(row, plan, today, admins.isAdmin(row.email(), status));
            realMonths.add(real);
            realFroms.add(real == null ? from : real.from());
        }
        List<AdminUsersRepository.Spend> spendRows = rows.spendFrom(ids, monthFroms, weekFroms, RenewalMonth.startOf(today),
                realFroms);
        Map<UUID, BigDecimal> realSpent = spend.realMonthForAthletes(spendRows);
        boolean anyReal = realMonths.stream().anyMatch(java.util.Objects::nonNull);
        // Le aperture del mese vero, solo se qualcuno della pagina ce l'ha: altrimenti una query per niente.
        Map<UUID, Long> realOpens = anyReal ? rows.monthOpens(ids, realFroms.stream().map(RenewalMonth::dayOf).toList())
                : Map.of();
        Map<UUID, Long> realTokens = new java.util.HashMap<>();
        for (AdminUsersRepository.Spend row : spendRows) {
            realTokens.merge(row.userId(), row.realIn() + row.realOut(), Long::sum);
        }
        Map<UUID, AiSpend.Spent> spent = spend.forAthletes(spendRows);
        Map<UUID, BigDecimal> weekSpent = spend.weekForAthletes(spendRows);
        Map<UUID, BigDecimal> todayUnprompted = spend.todayUnpromptedForAthletes(spendRows);
        Map<UUID, Long> monthOpens = rows.monthOpens(ids, monthDays);
        // Le aperture della settimana di ognuno (28/11, «Anche settimana»): la stessa query, dal primo giorno della sua settimana.
        Map<UUID, Long> weekOpens = rows.monthOpens(ids, weekDays);
        Map<UUID, Long> weekTokens = new java.util.HashMap<>();
        for (AdminUsersRepository.Spend row : spendRows) {
            weekTokens.merge(row.userId(), row.weekIn() + row.weekOut(), Long::sum);
        }

        List<AdminUsersPage.Line> arrivals = new ArrayList<>();
        List<AdminUsersPage.Line> waiting = new ArrayList<>();
        List<AdminUsersPage.Line> members = new ArrayList<>();
        long pending = shown.isEmpty() ? rows.totals().pending() : 0;
        long enrolled = shown.isEmpty() ? rows.totals().enrolled() : 0;
        long matches = 0;
        for (int i = 0; i < shown.size(); i++) {
            AdminUsersRepository.Row row = shown.get(i);
            pending = row.pending();
            enrolled = row.enrolled();
            matches = row.matches();
            AccountStatus status = AccountStatus.fromIdOrPending(row.status());
            boolean admin = admins.isAdmin(row.email(), status);
            PlanInForce plan = inForce.get(i).plan();
            AdminUsersPage.Who who = row.id().equals(viewer) ? AdminUsersPage.Who.ME
                    : admin ? AdminUsersPage.Who.OTHER_ADMIN : AdminUsersPage.Who.ATHLETE;
            AiSpend.Spent mine = spent.get(row.id());
            BigDecimal share = weekShares.get(i);
            long tokenCap = caps.of(plan).tokensPerDay();
            BigDecimal monthCap = share == null ? null : caps.of(plan).monthDollars();
            BigDecimal todaySpent = mine == null ? BigDecimal.ZERO : mine.today().dollars();
            BigDecimal monthSpent = mine == null ? BigDecimal.ZERO : mine.month().dollars();
            BigDecimal weekDollars = weekSpent.getOrDefault(row.id(), BigDecimal.ZERO);
            // Mai sotto zero: per prudenza, anche se dal 28/11 «oggi» parte dalla partenza del piano come la settimana e il
            // mese (AdminUsersRepository.spendFrom), e non può più averne di più.
            BigDecimal dayMax = share == null ? null : dayMax(inForce.get(i), today, share, monthCap,
                    weekDollars.subtract(todaySpent).max(BigDecimal.ZERO),
                    monthSpent.subtract(todaySpent).max(BigDecimal.ZERO));
            RenewalMonth renewal = plan == PlanInForce.UNLIMITED ? null : RenewalMonth.of(inForce.get(i), today);
            RenewalMonth.Week week = renewal == null ? null : renewal.weekOf(today);
            LocalDate monthStart = RenewalMonth.dayOf(monthFroms.get(i));
            LocalDate monthEnd = renewal == null ? today.withDayOfMonth(today.lengthOfMonth())
                    : renewal.renewal().minusDays(1);
            // Su quanti token: il tetto vero solo per l'admin «Senza limiti» (il suo giorno); per i piani i dollari tradotti al
            // prezzo medio, una stima.
            AdminFigures figures = new AdminFigures(
                    new AdminFigures.Period(todaySpent, dayMax, mine == null ? 0L : mine.today().tokens(),
                            share == null ? Math.max(0, tokenCap) : AiSpendMeter.tokensWorth(dayMax), share != null,
                            row.todayOpens(), today, today),
                    // «Senza limiti» non ha una settimana del piano: niente riga.
                    week == null ? null : new AdminFigures.Period(weekDollars, share,
                            weekTokens.getOrDefault(row.id(), 0L), AiSpendMeter.tokensWorth(share), true,
                            weekOpens.getOrDefault(row.id(), 0L), RenewalMonth.dayOf(weekFroms.get(i)),
                            week.end().minusDays(1)),
                    new AdminFigures.Period(monthSpent, monthCap, mine == null ? 0L : mine.month().tokens(),
                            AiSpendMeter.tokensWorth(monthCap), true, monthOpens.getOrDefault(row.id(), 0L), monthStart,
                            monthEnd),
                    realMonths.get(i) == null ? null : new AdminFigures.Period(
                            realSpent.getOrDefault(row.id(), BigDecimal.ZERO), monthCap,
                            realTokens.getOrDefault(row.id(), 0L), AiSpendMeter.tokensWorth(monthCap), true,
                            realOpens.getOrDefault(row.id(), 0L), RenewalMonth.dayOf(realMonths.get(i).from()),
                            realMonths.get(i).lastDay()),
                    // La parte automatica (30/11; del giorno dal 01/12): la regola del guardiano, sulla spesa automatica di
                    // oggi. Senza una parte della settimana (un piano con il tetto a zero) non c'è: il guardiano non la ferma.
                    week == null || share == null ? null : new AdminFigures.Automatic(new AdminFigures.Period(
                            todayUnprompted.getOrDefault(row.id(), BigDecimal.ZERO),
                            MonthlySpend.unpromptedDayMax(week, share), 0L, 0L, true, 0L, today, today)));
            java.time.ZonedDateTime seen = row.lastSeenAt() == null ? null : row.lastSeenAt().atZone(AppOpens.ZONE);
            AdminUsersPage.Line line = new AdminUsersPage.Line(row.id(), row.displayName(), row.email(), who, plan,
                    mine == null ? BigDecimal.ZERO : mine.today().dollars(),
                    mine == null ? BigDecimal.ZERO : mine.month().dollars(),
                    caps.of(plan).monthDollars(), figures,
                    row.todayOpens(),
                    monthOpens.getOrDefault(row.id(), 0L),
                    seen == null ? null : Math.max(0, ChronoUnit.DAYS.between(seen.toLocalDate(), today)),
                    seen == null ? null : SEEN_AT.format(seen), seen == null ? null : row.lastSeenOn(),
                    Math.max(0, ChronoUnit.DAYS.between(row.createdAt().atZone(AppOpens.ZONE).toLocalDate(), today)),
                    SEEN_AT.format(row.createdAt().atZone(AppOpens.ZONE)), row.signupPhone(),
                    status == AccountStatus.PENDING, status == AccountStatus.SUSPENDED,
                    status == AccountStatus.PENDING && admins.listed(row.email()));
            (row.isNew() ? arrivals : status == AccountStatus.PENDING ? waiting : members).add(line);
        }
        // «OK» dove i nuovi finiscono, mai con altri nuovi nella pagina dopo o con una ricerca: segnerebbe visti anche loro.
        boolean allShown = !arrivals.isEmpty() && search == null && !(more && found.get(A_PAGE).isNew());
        return new AdminUsersPage(pending, enrolled, matches, search, arrivals,
                allShown ? shown.getFirst().newestAt() : null, today(), waiting, members, index,
                index > 0 ? index - 1 : null, more && index < Integer.MAX_VALUE ? index + 1 : null);
    }

    private SelfActivation.Today today() {
        return selfActivation == null ? new SelfActivation.Today(0, 0) : selfActivation.today();
    }

    /** Today's self-activated accounts and their ceiling; null for the tests that build this class by hand. */
    private SelfActivation selfActivation;

    @Autowired
    void setSelfActivation(SelfActivation selfActivation) {
        this.selfActivation = selfActivation;
    }

    /** The sign-ups this admin has not said «OK» to yet: the dot of the menu and the notice in the chat. */
    @Transactional(readOnly = true)
    public app.myono.dto.NewUsers newUsers(UUID viewer) {
        return rows.newUsers(viewer);
    }

    /** «OK, li ho visti» (31/12): who signed up after {@code until}, while the page was open, stays new. */
    @Transactional
    public void sawNewUsers(UUID viewer, Instant until) {
        rows.sawNewUsers(viewer, until);
    }

    /**
     * La ricerca come la pagina la usa: senza gli spazi in più, fino a {@link app.myono.dto.TextLimits#ADMIN_SEARCH}
     * caratteri (il campo ha lo stesso tetto, e una richiesta scritta a mano si taglia qui), o null se non c'è niente.
     */
    public static String searched(String query) {
        if (query == null) {
            return null;
        }
        String clean = query.strip().replaceAll("\\s+", " ");
        if (clean.length() > app.myono.dto.TextLimits.ADMIN_SEARCH) {
            clean = clean.substring(0, app.myono.dto.TextLimits.ADMIN_SEARCH).strip();
        }
        return clean.isEmpty() ? null : clean;
    }

    /** L'ora dell'ultimo accesso, come la pagina la scrive: «18:42», a Roma. */
    private static final java.time.format.DateTimeFormatter SEEN_AT = java.time.format.DateTimeFormatter.ofPattern("HH:mm");

    /** Il mese vero di una riga: da quando conta, e il suo ultimo giorno. */
    record RealMonth(Instant from, LocalDate lastDay) {
    }

    /**
     * Il mese vero di un atleta (28/11, Luca: «se supera le 2,81 lo vedi graficamente o non lo puoi sapere?»), se in questo
     * mese è stato resettato: il mese che avrebbe avuto senza che nessuno gli riassegnasse lo stesso piano, dal giorno in cui
     * il piano è cambiato davvero ({@code plan_anchor}, V259). Null se il piano non è mai stato riassegnato uguale, se il
     * reset è di un mese vero già finito (da lì in poi il mese del piano è il solo che conta), per la prova, che ha i suoi
     * quattordici giorni, e per «Senza limiti», che un tetto al mese non ce l'ha.
     */
    RealMonth realMonth(AdminUsersRepository.Row row, AthletePlans.InForce plan, LocalDate today,
            boolean admin) {
        if (plan.plan() == PlanInForce.UNLIMITED || plan.plan() == PlanInForce.TRIAL || row.planSince() == null
                || row.planAnchor() == null || !row.planAnchor().isBefore(row.planSince())) {
            return null;
        }
        // Lo stesso piano in vigore, con il giorno vero al posto di quello del reset: il piano non dipende da quei giorni.
        AthletePlans.InForce real = plans.inForce(new AthletePlans.Saved(AthletePlan.fromIdOrFree(row.plan()),
                row.adminLivesPlan(), row.trialEndsAt(), row.planAnchor(), row.createdAt()), admin);
        RenewalMonth month = RenewalMonth.of(real, today);
        Instant from = month.countsFrom(real, clock.instant());
        // Il reset deve stare dentro al mese vero di adesso: un reset del mese vero di prima non ha più niente da dire.
        if (!row.planSince().isAfter(from)) {
            return null;
        }
        return new RealMonth(from, month.renewal().minusDays(1));
    }

    /**
     * L'inizio della settimana del piano di un atleta, mai prima del suo mese (28/11, la barra sotto la riga): la settimana
     * che conta {@link MonthlySpend}. Per «Senza limiti», che una settimana non ce l'ha, oggi.
     */
    static Instant weekFrom(AthletePlans.InForce plan, LocalDate today, Instant monthFrom) {
        if (plan.plan() == PlanInForce.UNLIMITED) {
            return RenewalMonth.startOf(today);
        }
        Instant week = RenewalMonth.startOf(RenewalMonth.of(plan, today).weekOf(today).start());
        return week.isBefore(monthFrom) ? monthFrom : week;
    }

    /**
     * Quanto un atleta può spendere oggi in tutto (28/11, «Soldi spesi oggi / massimo giorno»): la parte di oggi della
     * settimana - quota × i / L, la regola di {@link MonthlySpend} - meno quello che la settimana ha speso prima di oggi, e
     * mai oltre quello che resta del mese prima di oggi. Mai sotto zero.
     *
     * @param weekBefore  la spesa della settimana prima di oggi
     * @param monthBefore la spesa del mese prima di oggi
     */
    static BigDecimal dayMax(AthletePlans.InForce plan, LocalDate today, BigDecimal weekShare,
            BigDecimal monthCap, BigDecimal weekBefore, BigDecimal monthBefore) {
        RenewalMonth.Week week = RenewalMonth.of(plan, today).weekOf(today);
        BigDecimal todayShare = weekShare.multiply(BigDecimal.valueOf(week.dayNumber(today)))
                .divide(BigDecimal.valueOf(week.days()), 10, RoundingMode.HALF_UP);
        BigDecimal byTheWeek = todayShare.subtract(weekBefore);
        BigDecimal byTheMonth = monthCap == null ? byTheWeek : monthCap.subtract(monthBefore);
        return byTheWeek.min(byTheMonth).max(BigDecimal.ZERO);
    }

    /** La parte della settimana del tetto al mese, come la conta {@link MonthlySpend}; null senza un tetto in dollari. */
    BigDecimal weekShare(AthletePlans.InForce plan, LocalDate today) {
        BigDecimal cap = caps.of(plan.plan()).monthDollars();
        if (plan.plan() == PlanInForce.UNLIMITED || cap == null || cap.signum() <= 0) {
            return null;
        }
        return cap.divide(BigDecimal.valueOf(RenewalMonth.of(plan, today).weeks().size()), 10,
                RoundingMode.HALF_UP);
    }

    /**
     * Da quando conta il mese di una riga: quello del piano, dal suo rinnovo e mai prima dell'azzeramento del 01/12
     * ({@link RenewalMonth#countsFrom}), come lo conta il guardiano; per «Senza limiti», che un mese e un tetto in dollari non
     * li ha, il primo del mese di calendario. La settimana ({@link #weekFrom}) e oggi (in {@code spendFrom}, dal più tardi fra
     * mezzanotte e il mese) partono da qui, quindi l'azzeramento vale anche per loro.
     */
    static Instant monthFrom(AthletePlans.InForce plan, LocalDate today, Instant now) {
        if (plan.plan() == PlanInForce.UNLIMITED) {
            return RenewalMonth.startOf(today.withDayOfMonth(1));
        }
        return RenewalMonth.of(plan, today).countsFrom(plan, now);
    }

    /**
     * Il valore del piano scritto nel modulo, letto severo: {@code FREE}, {@code PRO} o {@code UNLIMITED}, e nient'altro
     * ({@code PREMIUM} non c'è più dal 24/11: un modulo di prima che lo manda si rifiuta). Non {@link AthletePlan#fromIdOrFree}, che di un valore sbagliato fa un Gratuito:
     * qui un valore sbagliato è un modulo che non abbiamo scritto noi, e si rifiuta senza scrivere niente.
     */
    static PlanInForce planOf(String value) {
        if (value != null) {
            for (PlanInForce plan : List.of(PlanInForce.FREE, PlanInForce.PRO, PlanInForce.UNLIMITED)) {
                if (plan.name().equals(value)) {
                    return plan;
                }
            }
        }
        throw new Refused(false);
    }

    /**
     * Cambia il piano di un account: per un atleta Gratuito o Pro; per sé anche «Senza limiti». Il piano scritto
     * vale da adesso, con il suo mese che parte oggi (DECISIONI 2026-11-22 (10), punto 4); per sé un piano vuol dire
     * viverlo com'è, «Senza limiti» tornare senza tetti con il piano salvato lasciato com'è. Un piano scritto consuma la
     * prova non ancora partita, e il Gratuito chiude quella in corso ({@link AdminUsersRepository#setPlan}, Luca 22/11):
     * la riga del registro dice il cambio che c'è stato davvero, dalla prova al Gratuito.
     *
     * @throws NotFoundException       per un account che non c'è
     * @throws Refused                 per l'altro admin; per un valore che non è un piano, o «Senza limiti» per un
     *                                 altro
     */
    @Transactional
    public void changePlan(UUID actor, UUID target, String value) {
        PlanInForce chosen = planOf(value);
        AdminUsersRepository.Account account = lockedForChange(actor, target);
        boolean self = target.equals(actor);
        if (chosen == PlanInForce.UNLIMITED && !self) {
            throw new Refused(false);
        }
        AccountStatus status = AccountStatus.fromIdOrPending(account.status());
        // Il piano soltanto, per la riga del registro: il suo mese qui non serve, e l'account non lo porta.
        PlanInForce before = plans.inForce(new AthletePlans.Saved(AthletePlan.fromIdOrFree(account.plan()),
                account.adminLivesPlan(), account.trialEndsAt(), null, null),
                admins.isAdmin(account.email(), status)).plan();
        if (chosen == PlanInForce.UNLIMITED) {
            rows.liveWithoutLimits(target);
        } else {
            rows.setPlan(target, chosen.name(), self, clock.instant(), before != chosen);
        }
        rows.recordChange(ids.newId(), actor, target, PLAN, before.name(), chosen.name());
        // Due valori e non quattro: gli id della riga e della sessione, il resto nel testo (src/main/java/CLAUDE.md, SpotBugs).
        securityLog.info("Plan changed by admin {} for user {}", actor, account.id() + ": " + before + " -> " + chosen);
        AfterCommit.run(() -> plans.forget(target));
    }

    /**
     * Attiva un account in attesa. Un account già attivo o sospeso non cambia, e non lascia righe.
     *
     * <p><b>Mai un account con l'email di un admin</b> ({@link AdminAccounts#listed}, Luca 22/11): la registrazione non
     * verifica l'email, e chi si registra con quella di un admin non ancora iscritto, attivato da qui, sarebbe admin. La
     * pagina lo dice sulla riga invece di «Attiva», e il server rifiuta lo stesso (un 403); quell'attivazione resta un
     * comando SQL, dopo aver chiesto all'admin se l'account è suo ({@code OPERAZIONI.md} §1.1).
     *
     * @throws NotFoundException       per un account che non c'è
     * @throws Refused                 per l'altro admin, e per un account con l'email di un admin
     */
    @Transactional
    public void activate(UUID actor, UUID target) {
        AdminUsersRepository.Account account = lockedForChange(actor, target);
        if (admins.listed(account.email())) {
            securityLog.warn("Admin {} refused the activation of an account with an admin email, user {}", actor,
                    account.id());
            throw new Refused(true);
        }
        if (!rows.activate(target)) {
            return;
        }
        rows.recordChange(ids.newId(), actor, target, STATUS, AccountStatus.PENDING.id(), AccountStatus.ACTIVE.id());
        securityLog.info("Account activated by admin {}: user {}", actor, account.id());
        // Le due risposte in memoria valgono da adesso: chi è admin (in attesa non lo era) e la prova, che parte alla prima
        // lettura del piano.
        AfterCommit.run(() -> {
            admins.forget(target);
            plans.forget(target);
        });
    }

    /** Com'è finita un'eliminazione chiesta dalla pagina, quando non è un rifiuto ({@link Refused}). */
    public enum Deletion {
        /** L'account e tutti i suoi dati non ci sono più, e le sue sessioni sono chiuse. */
        DELETED,
        /** L'email riscritta non è quella dell'account: niente è stato toccato. */
        WRONG_CONFIRMATION,
        /** Troppe eliminazioni di questo admin nell'ultima ora: niente è stato toccato. */
        TOO_MANY
    }

    /**
     * Elimina un account e tutti i suoi dati, dalla pagina «Utenti» (Luca, 22/11: «la possibilità di eliminare account
     * (droppa tutti i suoi dati)»).
     *
     * <p><b>La strada è quella dell'atleta</b>, {@link GdprService#erase}: i cancelli prima (un caricamento o un
     * {@code .FIT} in corso finisce e se ne va con lui), una {@code DELETE} che porta via ogni tabella per cascata e i
     * dispositivi ricordati, poi quello che è in memoria, e i file dopo il commit. Qui, in più, le sessioni dell'account
     * si chiudono subito ({@link SessionTerminator#endSessionsOf}): l'atleta che elimina sé stesso chiude la propria, un
     * admin no. Fuori da ogni transazione: la cancellazione ha la sua, e un lucchetto preso qui sulla riga, prima dei
     * cancelli, sarebbe il deadlock che quella strada ha chiuso.
     *
     * <p><b>Chi no</b>: un altro admin e sé stessi sono un {@link Refused} (403) - per il proprio account c'è «Elimina
     * l'account» in «I tuoi dati», con la password. Un account in attesa con l'email di un admin <i>si</i> elimina: non è
     * admin finché non è attivo, ed è proprio lo sconosciuto che si è registrato con quell'indirizzo.
     *
     * <p><b>La conferma</b> è l'email dell'account riscritta, come la password per l'atleta: senza, un tocco sulla riga
     * sbagliata basterebbe. Una conferma sbagliata non tocca niente e non consuma il limite; le eliminazioni sono al più
     * {@link #DELETIONS_PER_HOUR} all'ora per admin.
     *
     * <p><b>La traccia</b> è una riga {@code SECURITY} con i soli id, mai l'email o il nome. La riga di
     * {@code account_changes} non resta: è dell'atleta e se ne va con lui (V246), e una riga senza atleta sarebbe una tabella
     * con una terza risposta a «chi cancella, e quando» (DECISIONI 2026-11-22 (10), la nota della sera).
     *
     * @throws NotFoundException per un account che non c'è (anche il secondo tocco di un doppio tocco senza script)
     * @throws Refused           per sé stessi e per un altro admin
     */
    public Deletion deleteAccount(UUID actor, UUID target, String typedEmail) {
        if (target == null || target.equals(actor)) {
            securityLog.warn("Admin {} refused the deletion of their own account from the users page", actor);
            throw new Refused(true);
        }
        AdminUsersRepository.Account account = rows.find(target);
        if (account == null) {
            throw new NotFoundException("No account to delete");
        }
        if (admins.isAdmin(account.email(), AccountStatus.fromIdOrPending(account.status()))) {
            securityLog.warn("Admin {} refused the deletion of another admin, user {}", actor, account.id());
            throw new Refused(true);
        }
        if (!confirms(typedEmail, account.email())) {
            return Deletion.WRONG_CONFIRMATION;
        }
        if (!erasure.limits().tryConsumeFor(actor, "admin-delete", DELETIONS_PER_HOUR, java.time.Duration.ofHours(1))) {
            return Deletion.TOO_MANY;
        }
        // Un doppio tocco che arriva insieme: il secondo trova l'account già andato, e la pagina dopo è la stessa. L'id è
        // quello della riga letta, non quello dell'indirizzo: è lo stesso, ma solo il primo arriva da noi (SpotBugs, CRLF).
        GdprService.Deletion done = erasure.gdpr().erase(account.id());
        erasure.sessions().endSessionsOf(account.id());
        securityLog.warn("Account deleted by admin {}: user {} ({})", actor, account.id(), done);
        return Deletion.DELETED;
    }

    /**
     * Se l'email riscritta è quella dell'account: senza gli spazi ai lati e senza badare alle maiuscole, come l'accesso; più
     * lunga di un'email non è un'email, e non si confronta.
     */
    static boolean confirms(String typed, String email) {
        if (typed == null || email == null || typed.length() > app.myono.dto.TextLimits.EMAIL) {
            return false;
        }
        return typed.strip().equalsIgnoreCase(email.strip());
    }

    /** L'account da cambiare, con il lucchetto; mai l'altro admin. */
    private AdminUsersRepository.Account lockedForChange(UUID actor, UUID target) {
        AdminUsersRepository.Account account = target == null ? null : rows.lockForChange(target);
        if (account == null) {
            throw new NotFoundException("No account to change");
        }
        if (!target.equals(actor)
                && admins.isAdmin(account.email(), AccountStatus.fromIdOrPending(account.status()))) {
            securityLog.warn("Admin {} refused a change to another admin, user {}", actor, account.id());
            throw new Refused(true);
        }
        return account;
    }

    /** Per il foglio del piano: le scelte di una riga, nell'ordine della cattura. */
    public static List<PlanInForce> choicesFor(AdminUsersPage.Who who) {
        return who == AdminUsersPage.Who.ME
                ? List.of(PlanInForce.UNLIMITED, PlanInForce.FREE, PlanInForce.PRO)
                : List.of(PlanInForce.FREE, PlanInForce.PRO);
    }

    /** Il valore spuntato nel foglio: la prova non è una scelta, e chi è in prova parte dal suo Gratuito. */
    public static PlanInForce checkedFor(PlanInForce plan) {
        return plan == PlanInForce.TRIAL ? PlanInForce.FREE : plan;
    }
}
