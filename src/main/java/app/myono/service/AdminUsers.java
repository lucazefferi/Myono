package app.myono.service;

import java.math.BigDecimal;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import app.myono.dto.AdminUsersPage;
import app.myono.dto.AiSpend;
import app.myono.exception.NotFoundException;
import app.myono.model.AccountStatus;
import app.myono.model.AthletePlan;
import app.myono.model.PlanInForce;
import app.myono.repository.AdminUsersRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;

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
 */
@Service
public class AdminUsers {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    /** Dieci righe sono una pagina, come ogni elenco (src/main/resources/CLAUDE.md). */
    public static final int A_PAGE = HistoryAndRecordsService.A_PAGE;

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

        /** Vero per l'altro admin, falso per un valore che non si legge. */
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

    @Autowired
    public AdminUsers(AdminUsersRepository rows, AdminAccounts admins, AthletePlans plans, PlanCaps caps,
            AiSpendMeter spend, IdGenerator ids) {
        this(rows, admins, plans, caps, spend, ids, Clock.systemUTC().withZone(AppOpens.ZONE));
    }

    AdminUsers(AdminUsersRepository rows, AdminAccounts admins, AthletePlans plans, PlanCaps caps, AiSpendMeter spend,
            IdGenerator ids, Clock clock) {
        this.rows = rows;
        this.admins = admins;
        this.plans = plans;
        this.caps = caps;
        this.spend = spend;
        this.ids = ids;
        this.clock = clock;
    }

    /**
     * Una pagina dell'elenco per l'admin che guarda: tre query, l'elenco, le aperture e la spesa del mese delle sue righe,
     * ognuna dal mese del piano di quell'atleta.
     */
    @Transactional(readOnly = true)
    public AdminUsersPage page(UUID viewer, int page) {
        int index = Math.max(0, page);
        LocalDate today = LocalDate.now(clock);
        // In long: il numero viene dall'indirizzo, e ?p=2147483647 per dieci traboccava in un OFFSET negativo, un 500
        // (revisione del 22/11). Una pagina oltre la fine torna alla prima, qui sotto.
        List<AdminUsersRepository.Row> found = rows.page(viewer, admins.emails(), today, A_PAGE + 1,
                (long) index * A_PAGE);
        boolean more = found.size() > A_PAGE;
        List<AdminUsersRepository.Row> shown = more ? found.subList(0, A_PAGE) : found;
        if (shown.isEmpty() && index > 0) {
            // Una pagina oltre la fine (un indirizzo vecchio): i totali li dà la prima.
            return page(viewer, 0);
        }

        List<UUID> ids = new ArrayList<>(shown.size());
        List<Instant> monthFroms = new ArrayList<>(shown.size());
        List<LocalDate> monthDays = new ArrayList<>(shown.size());
        List<AthletePlans.InForce> inForce = new ArrayList<>(shown.size());
        for (AdminUsersRepository.Row row : shown) {
            AccountStatus status = AccountStatus.fromIdOrPending(row.status());
            AthletePlans.InForce plan = plans.inForce(new AthletePlans.Saved(AthletePlan.fromIdOrFree(row.plan()),
                    row.adminLivesPlan(), row.trialEndsAt(), row.planSince(), row.createdAt()),
                    admins.isAdmin(row.email(), status));
            Instant from = monthFrom(plan, today);
            ids.add(row.id());
            inForce.add(plan);
            monthFroms.add(from);
            monthDays.add(RenewalMonth.dayOf(from));
        }
        Map<UUID, AiSpend.Spent> spent = spend.forAthletes(
                rows.spendFrom(ids, monthFroms, RenewalMonth.startOf(today)));
        Map<UUID, Long> monthOpens = rows.monthOpens(ids, monthDays);

        List<AdminUsersPage.Line> waiting = new ArrayList<>();
        List<AdminUsersPage.Line> members = new ArrayList<>();
        long pending = 0;
        long enrolled = 0;
        for (int i = 0; i < shown.size(); i++) {
            AdminUsersRepository.Row row = shown.get(i);
            pending = row.pending();
            enrolled = row.enrolled();
            AccountStatus status = AccountStatus.fromIdOrPending(row.status());
            boolean admin = admins.isAdmin(row.email(), status);
            PlanInForce plan = inForce.get(i).plan();
            AdminUsersPage.Who who = row.id().equals(viewer) ? AdminUsersPage.Who.ME
                    : admin ? AdminUsersPage.Who.OTHER_ADMIN : AdminUsersPage.Who.ATHLETE;
            AiSpend.Spent mine = spent.get(row.id());
            AdminUsersPage.Line line = new AdminUsersPage.Line(row.id(), row.displayName(), who, plan,
                    mine == null ? BigDecimal.ZERO : mine.today().euros(),
                    mine == null ? BigDecimal.ZERO : mine.month().euros(),
                    caps.of(plan).monthEuros(), row.todayOpens(), monthOpens.getOrDefault(row.id(), 0L),
                    row.lastDay() == null ? null : ChronoUnit.DAYS.between(row.lastDay(), today),
                    Math.max(0, ChronoUnit.DAYS.between(row.createdAt().atZone(AppOpens.ZONE).toLocalDate(), today)),
                    status == AccountStatus.SUSPENDED,
                    status == AccountStatus.PENDING && admins.listed(row.email()));
            (status == AccountStatus.PENDING ? waiting : members).add(line);
        }
        return new AdminUsersPage(pending, enrolled, waiting, members, index, index > 0 ? index - 1 : null,
                more && index < Integer.MAX_VALUE ? index + 1 : null);
    }

    /**
     * Da quando conta il mese di una riga: quello del piano, dal suo rinnovo ({@link RenewalMonth#countsFrom}), come lo
     * conta il guardiano; per «Senza limiti», che un mese non ce l'ha, il primo del mese di calendario.
     */
    static Instant monthFrom(AthletePlans.InForce plan, LocalDate today) {
        if (plan.plan() == PlanInForce.UNLIMITED) {
            return RenewalMonth.startOf(today.withDayOfMonth(1));
        }
        return RenewalMonth.of(plan, today).countsFrom(plan);
    }

    /**
     * Il valore del piano scritto nel modulo, letto severo: {@code FREE}, {@code PRO}, {@code PREMIUM} o
     * {@code UNLIMITED}, e nient'altro. Non {@link AthletePlan#fromIdOrFree}, che di un valore sbagliato fa un Gratuito:
     * qui un valore sbagliato è un modulo che non abbiamo scritto noi, e si rifiuta senza scrivere niente.
     */
    static PlanInForce planOf(String value) {
        if (value != null) {
            for (PlanInForce plan : List.of(PlanInForce.FREE, PlanInForce.PRO, PlanInForce.PREMIUM,
                    PlanInForce.UNLIMITED)) {
                if (plan.name().equals(value)) {
                    return plan;
                }
            }
        }
        throw new Refused(false);
    }

    /**
     * Cambia il piano di un account: per un atleta Gratuito, Pro o Premium; per sé anche «Senza limiti». Il piano scritto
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
            rows.setPlan(target, chosen.name(), self, clock.instant());
        }
        rows.recordChange(ids.newId(), actor, target, PLAN, before.name(), chosen.name());
        // Due valori e non quattro: gli id della riga e della sessione, il resto nel testo (src/main/java/CLAUDE.md, SpotBugs).
        securityLog.info("Plan changed by admin {} for user {}", actor, account.id() + ": " + before + " -> " + chosen);
        afterCommit(() -> plans.forget(target));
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
        afterCommit(() -> {
            admins.forget(target);
            plans.forget(target);
        });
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

    /** Dopo il commit, o subito senza una transazione (le prove che chiamano a mano). */
    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    /** Per il foglio del piano: le scelte di una riga, nell'ordine della cattura. */
    public static List<PlanInForce> choicesFor(AdminUsersPage.Who who) {
        return who == AdminUsersPage.Who.ME
                ? List.of(PlanInForce.UNLIMITED, PlanInForce.FREE, PlanInForce.PRO, PlanInForce.PREMIUM)
                : List.of(PlanInForce.FREE, PlanInForce.PRO, PlanInForce.PREMIUM);
    }

    /** Il valore spuntato nel foglio: la prova non è una scelta, e chi è in prova parte dal suo Gratuito. */
    public static PlanInForce checkedFor(PlanInForce plan) {
        return plan == PlanInForce.TRIAL ? PlanInForce.FREE : plan;
    }
}
