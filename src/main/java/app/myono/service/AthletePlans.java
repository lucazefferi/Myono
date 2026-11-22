package app.myono.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.model.AccountStatus;
import app.myono.model.AthletePlan;
import app.myono.model.PlanInForce;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;

/**
 * Il piano in vigore di un atleta ({@link PlanInForce}), e il solo posto che lo calcola.
 *
 * <p><b>Perché una classe.</b> Il piano salvato ({@code users.plan}) non basta più a dire cosa vale: dal 22/11 ci sono
 * la prova di 14 giorni di Premium e l'admin che sceglie fra «Senza limiti» e un piano vero (DECISIONI 2026-11-21 (6) «I piani» e
 * (8), regola 9; 2026-11-22 (10), punto 3). Chi decide un tetto ({@link AiBudgetGuard}) e chi mostra il piano (la pagina
 * «I tuoi consensi») chiedono qui, così le due risposte non possono differire.
 *
 * <p><b>La regola, nell'ordine.</b>
 * <ol>
 *   <li>un account che manca è {@link PlanInForce#FREE}, il lato chiuso;</li>
 *   <li>un admin ({@link AdminAccounts}) con {@code admin_lives_plan} falso è {@link PlanInForce#UNLIMITED}; con il vero
 *       vive il suo piano salvato come un atleta qualunque, prova compresa se ce l'ha;</li>
 *   <li>una prova in corso ({@code trial_ends_at} nel futuro) è {@link PlanInForce#TRIAL};</li>
 *   <li>altrimenti il piano salvato.</li>
 * </ol>
 *
 * <p><b>La prova parte qui, alla prima lettura del piano di un account attivo che la aspetta</b>
 * ({@link UserAccountRepository#startTrial}): «dall'attivazione», senza che chi attiva - oggi un comando SQL, domani il
 * link di conferma - debba saperlo. In pratica parte al primo accesso dopo l'attivazione: ogni pagina chiede il piano per
 * le funzioni che mostra ({@code PlanFeaturesAdvice}; fino al lotto 5 era il cassetto con «Uso di oggi», che ora è solo
 * degli admin). **È solo di chi è sul Gratuito e non è admin** (revisione del 22/11): un piano
 * assegnato a mano vince sulla prova, e un admin che vive un piano lo vive com'è.
 *
 * <p><b>La cache.</b> Una risposta per atleta, con un tetto e una scadenza breve come ogni cache (dieci minuti): la
 * chiede ogni chiamata al modello, e una lettura della riga a ogni chiamata non serve. Una prova finita non resta in
 * vigore fino alla scadenza della voce: la risposta porta la fine della prova, e passata quella si ricalcola. Chi cambia
 * il piano (la pagina «Utenti», lotto 2) chiama {@link #forget}; un piano cambiato a mano con SQL vale entro dieci
 * minuti, o al riavvio.
 *
 * <p>Dipende dal repository degli account, da {@link AdminAccounts} e da un orologio, e da niente che porti al modello:
 * {@link AiBudgetGuard} dipende da lei (il cerchio fra bean di {@code TheBeansHaveNoCycleTest}).
 *
 * <p>{@code final} perché il costruttore rifiuta una configurazione sbagliata, e una sottoclasse potrebbe tenere l'oggetto
 * a metà (SpotBugs, {@code CT_CONSTRUCTOR_THROW}); Spring non la avvolge in un proxy, e Mockito la finge lo stesso.
 */
@Service
public final class AthletePlans {

    private static final Logger log = LoggerFactory.getLogger(AthletePlans.class);

    /** Quanto resta in memoria una risposta. Breve: un piano cambiato a mano vale entro questo tempo. */
    static final Duration REMEMBERED_FOR = Duration.ofMinutes(10);

    private final UserAccountRepository accounts;
    private final AdminAccounts admins;
    private final Clock clock;
    private final Duration trialLength;
    private final Cache<UUID, InForce> inForceById = Caffeine.newBuilder()
            .maximumSize(10_000).expireAfterWrite(REMEMBERED_FOR).build();

    /**
     * Il piano in vigore, per una prova quando finisce, e da quando parte il suo mese.
     *
     * @param plan        il piano che vale adesso
     * @param trialEndsAt la fine della prova se {@code plan} è {@link PlanInForce#TRIAL}, altrimenti null
     * @param monthFrom   l'istante da cui parte il mese del piano ({@link RenewalMonth}, lotto 4): per Pro e Premium
     *                    {@code plan_since}, o l'iscrizione se è vuoto; per il Gratuito il più tardi fra
     *                    {@code plan_since}, la fine di una prova passata e l'iscrizione; per la prova il suo inizio. Null
     *                    per {@link PlanInForce#UNLIMITED}, che non ha un mese, e per un account che non c'è
     */
    public record InForce(PlanInForce plan, Instant trialEndsAt, Instant monthFrom) {
    }

    @Autowired
    public AthletePlans(UserAccountRepository accounts, AdminAccounts admins,
            @Value("${app.plan.trial-days:14}") int trialDays) {
        this(accounts, admins, trialDays, Clock.systemUTC());
    }

    /** Con l'orologio che si vuole: per le prove, che fanno passare i giorni della prova. */
    AthletePlans(UserAccountRepository accounts, AdminAccounts admins, int trialDays, Clock clock) {
        if (trialDays < 1) {
            // Una prova da zero giorni partirebbe finita: meglio non partire che dire «prova» a chi non l'ha.
            throw new IllegalStateException("app.plan.trial-days must be at least 1");
        }
        this.accounts = accounts;
        this.admins = admins;
        this.trialLength = Duration.ofDays(trialDays);
        this.clock = clock;
    }

    /** Quanti giorni dura la prova di Premium ({@code app.plan.trial-days}): la pagina «I piani» lo dice (lotto 5). */
    public int trialDays() {
        return (int) trialLength.toDays();
    }

    /** Il piano in vigore di questo atleta; {@link PlanInForce#FREE} per un id che manca o un account che non c'è. */
    public PlanInForce of(UUID userId) {
        return inForce(userId).plan();
    }

    /** Il piano in vigore con la fine della prova, per chi la mostra («I tuoi consensi»). */
    public InForce inForce(UUID userId) {
        if (userId == null) {
            return new InForce(PlanInForce.FREE, null, null);
        }
        InForce remembered = inForceById.getIfPresent(userId);
        if (remembered != null && !over(remembered)) {
            return remembered;
        }
        InForce now = read(userId);
        inForceById.put(userId, now);
        return now;
    }

    /** Dimentica la risposta di questo atleta: la chiama chi cambia il suo piano, perché valga subito. */
    public void forget(UUID userId) {
        if (userId != null) {
            inForceById.invalidate(userId);
        }
    }

    private boolean over(InForce remembered) {
        return remembered.trialEndsAt() != null && !remembered.trialEndsAt().isAfter(clock.instant());
    }

    private InForce read(UUID userId) {
        Optional<UserAccount> found = accounts.findById(userId);
        if (found.isEmpty()) {
            return new InForce(PlanInForce.FREE, null, null);
        }
        UserAccount account = found.get();
        boolean admin = admins.isAdmin(userId);
        Instant trialEnds = account.getTrialEndsAt();
        if (!admin && account.getPlan() == AthletePlan.FREE && trialEnds == null && account.isTrialOwed()
                && account.getAccountStatus() == AccountStatus.ACTIVE) {
            trialEnds = startTrial(userId, clock.instant());
        }
        return inForce(new Saved(account.getPlan(), account.isAdminLivesPlan(), trialEnds, account.getPlanSince(),
                account.getCreatedAt()), admin);
    }

    /**
     * Un account com'è salvato, con quello che decide il piano in vigore e il suo mese: per chi ha già le righe in mano.
     *
     * @param plan           il piano salvato
     * @param adminLivesPlan se un admin vive il piano salvato invece di «Senza limiti»
     * @param trialEndsAt    la fine della prova, o null
     * @param planSince      il giorno in cui un admin ha assegnato il piano, o null
     * @param createdAt      l'iscrizione
     */
    public record Saved(AthletePlan plan, boolean adminLivesPlan, Instant trialEndsAt, Instant planSince,
            Instant createdAt) {
    }

    /**
     * La regola del piano in vigore, senza leggere e senza scrivere niente: per {@link #read}, e per chi ha già le righe
     * in mano - la pagina «Utenti», che ne ha una per atleta e non chiede il piano riga per riga. Una prova che spetta e
     * non è ancora partita qui non c'è: parte solo dalla lettura del piano dell'atleta.
     *
     * @param admin se l'account è admin ({@link AdminAccounts})
     */
    public InForce inForce(Saved saved, boolean admin) {
        if (admin && !saved.adminLivesPlan()) {
            return new InForce(PlanInForce.UNLIMITED, null, null);
        }
        // La prova è di chi è sul Gratuito e non è admin (revisione del 22/11): un piano assegnato a mano - Pro o
        // Premium a un tester - vince sulla prova, e un admin che sceglie un piano per provarlo lo vive com'è (regola
        // 9 della 2026-11-21 (8)), senza quattordici giorni di Premium sopra.
        Instant now = clock.instant();
        Instant trialEnds = saved.trialEndsAt();
        if (!admin && saved.plan() == AthletePlan.FREE && trialEnds != null && trialEnds.isAfter(now)) {
            return new InForce(PlanInForce.TRIAL, trialEnds, trialEnds.minus(trialLength));
        }
        PlanInForce plan = PlanInForce.of(saved.plan());
        return new InForce(plan, null, monthFrom(saved, plan, now));
    }

    /**
     * Da quando parte il mese di un piano salvato (DECISIONI 2026-11-22 (10), punti 3 e 4): Pro e Premium dal giorno in cui
     * un admin l'ha assegnato, o dall'iscrizione se non c'è.
     *
     * <p><b>Il Gratuito dall'istante più tardi</b> fra il giorno in cui il piano è stato scritto ({@code plan_since}), la
     * fine di una prova già passata e l'iscrizione: quello che si spende in prova o su un altro piano non conta nei suoi
     * 0,20 €. Fino alla revisione del 22/11 era la fine della prova o l'iscrizione, e {@code plan_since} non contava: chi
     * passava da Pro a Gratuito restava nel mese del Pro, contro il punto 4 («un cambio di piano lo fa ripartire»), e un
     * Gratuito di prima dei piani aveva il mese dall'iscrizione, con la spesa di prima del deploy dentro (V245 scrive
     * {@code plan_since} al giorno del deploy per gli account che c'erano: la [22/11, dopo] di Luca). Una prova ancora in
     * corso qui non arriva (sopra è {@link PlanInForce#TRIAL}), tranne per l'admin che vive il Gratuito, che la prova non
     * ce l'ha: per lui non conta.
     */
    private static Instant monthFrom(Saved saved, PlanInForce plan, Instant now) {
        if (plan == PlanInForce.FREE) {
            Instant from = saved.createdAt();
            Instant trialEnds = saved.trialEndsAt();
            if (trialEnds != null && !trialEnds.isAfter(now)) {
                from = later(from, trialEnds);
            }
            return later(from, saved.planSince());
        }
        return saved.planSince() != null ? saved.planSince() : saved.createdAt();
    }

    /** Il più tardi dei due istanti, quello che c'è se l'altro manca. */
    private static Instant later(Instant one, Instant other) {
        if (one == null || other == null) {
            return one == null ? other : one;
        }
        return other.isAfter(one) ? other : one;
    }

    /** La fine della prova appena partita, o di quella che un'altra richiesta ha fatto partire un istante prima. */
    private Instant startTrial(UUID userId, Instant now) {
        Instant until = now.plus(trialLength);
        try {
            if (accounts.startTrial(userId, until) == 1) {
                // L'id e la fine, mai l'email: una riga che dice quando è partita, per chi chiede «da quando sono in prova?».
                log.info("Trial started for user {} until {}", userId, until);
                return until;
            }
            return accounts.findTrialEndsAt(userId).orElse(null);
        } catch (DataAccessException e) {
            // Degrada, non rompe (revisione del 22/11): il database che inciampa non diventa un 500 su ogni pagina, e la
            // prova partirà alla prossima lettura. L'UPDATE ha una transazione sua (REQUIRES_NEW), così il suo errore non
            // segna da annullare quella di chi chiama, anche in sola lettura.
            log.warn("Trial not started for user {}: {}", userId, e.getClass().getSimpleName());
            return null;
        }
    }
}
