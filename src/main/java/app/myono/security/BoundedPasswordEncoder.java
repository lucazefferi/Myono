package app.myono.security;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.exception.ServerBusyException;
import app.myono.util.RateLimiter;

/**
 * Il BCrypt, uno alla volta: un posto solo, un'attesa di al più due secondi, e una rete sola in fila (14/11, «fai come
 * Fedelix»).
 *
 * <p><b>Prima</b> ogni accesso, ogni registrazione, ogni cambio di password calcolava il suo BCrypt a costo 12 - circa
 * 0,3 secondi di un core - quanti ne arrivavano insieme. Con due vCPU, una manciata di richieste di accesso in parallelo
 * teneva occupati tutti e due i core, e l'applicazione intera rispondeva a fatica a chi era già dentro: il limite per
 * rete del filtro dell'accesso conta i tentativi al minuto, non quanti sono in corso nello stesso istante.
 *
 * <ul>
 *   <li><b>Un posto</b> ({@link #PERMITS}): un core resta sempre libero per tutto il resto. Fifo ({@code fair}), così chi
 *       aspetta da più tempo passa per primo.
 *   <li><b>Due secondi di attesa</b> ({@link #MAX_WAIT}), poi {@link ServerBusyException}: 503 e «riprova fra qualche
 *       secondo», invece di una fila che cresce con i thread di Tomcat. Con 0,3 secondi a calcolo, in due secondi passano
 *       sei persone.
 *   <li><b>Una rete, uno in fila</b>: il posto unico apre un'altra porta - chi lo tiene occupato di continuo fa aspettare
 *       tutti, e da una rete sola bastavano sette richieste in parallelo. Ora una rete ({@code ClientIpResolver.networkOf})
 *       ha al più un calcolo in attesa o in corso; il secondo è rifiutato subito, senza aspettare. Per occupare il posto
 *       servono molte reti, e su ognuna il limite al minuto del filtro dell'accesso.
 * </ul>
 *
 * <p>Il calcolo non sta mai dentro una transazione ({@code RegistrationService.register},
 * {@code UserService.changePassword}): due secondi di attesa con una delle dieci connessioni del database in mano
 * sarebbero un altro modo di fermare tutti.
 */
public final class BoundedPasswordEncoder implements PasswordEncoder {

    private static final Logger log = LoggerFactory.getLogger(BoundedPasswordEncoder.class);

    /** Calcoli insieme: uno, su due vCPU. */
    public static final int PERMITS = 1;

    /** Quanto si aspetta il posto prima del 503. */
    public static final Duration MAX_WAIT = Duration.ofSeconds(2);

    private final PasswordEncoder delegate;
    private final Semaphore permits;
    private final Duration maxWait;
    /** La rete di chi chiede, o null fuori da una richiesta (un lavoro di sottofondo, una prova). */
    private final Supplier<String> network;
    /** Le reti che hanno un calcolo in attesa o in corso: al più tante quanti sono i thread che calcolano. */
    private final Set<String> inLine = ConcurrentHashMap.newKeySet();
    /** Il tetto delle righe di registro dei rifiuti ({@link #LINES_PER_MINUTE}). */
    private final RateLimiter lines;

    /**
     * Righe di registro dei rifiuti al minuto, per tutta l'applicazione: un rifiuto non costa niente a chi lo manda, e
     * una riga per ognuno era un modo di riempire il registro. Una al minuto dice che il posto è conteso, e da quando.
     */
    static final int LINES_PER_MINUTE = 1;

    public BoundedPasswordEncoder(PasswordEncoder delegate, Supplier<String> network, RateLimiter lines) {
        this(delegate, new Semaphore(PERMITS, true), MAX_WAIT, network, lines);
    }

    /** Con il posto, l'attesa e la rete della prova. */
    BoundedPasswordEncoder(PasswordEncoder delegate, Semaphore permits, Duration maxWait, Supplier<String> network,
            RateLimiter lines) {
        this.delegate = delegate;
        this.permits = permits;
        this.maxWait = maxWait;
        this.network = network;
        this.lines = lines;
    }

    @Override
    public String encode(CharSequence rawPassword) {
        return bounded(() -> delegate.encode(rawPassword));
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return bounded(() -> delegate.matches(rawPassword, encodedPassword));
    }

    /** Legge i parametri dell'impronta, senza calcolare niente: fuori dal posto. */
    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return delegate.upgradeEncoding(encodedPassword);
    }

    private <T> T bounded(Supplier<T> computation) {
        String who = network.get();
        if (who != null && !inLine.add(who)) {
            throw busy("another computation from the same network is in line");
        }
        try {
            if (!acquire()) {
                throw busy("no free slot within " + maxWait.toMillis() + " ms");
            }
            try {
                return computation.get();
            } finally {
                permits.release();
            }
        } finally {
            if (who != null) {
                inLine.remove(who);
            }
        }
    }

    private boolean acquire() {
        try {
            return permits.tryAcquire(maxWait.toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** L'eccezione, e una riga al più al minuto: niente di chi chiede, solo il perché. */
    private ServerBusyException busy(String why) {
        if (lines.tryConsume("log:password-busy", LINES_PER_MINUTE, Duration.ofMinutes(1))) {
            log.warn("BCrypt slot refused a request: {}", why);
        }
        return new ServerBusyException(why);
    }
}
