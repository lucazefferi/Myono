package app.myono.config;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.security.CurrentUserPrincipal;

/**
 * Quante richieste fa un atleta, insieme e nel tempo: misurate dal 15/11, e dal 22/11 quelle oltre un tetto rifiutate con
 * 429 e {@code Retry-After} (DA-FARE §96).
 *
 * <p><b>Perché.</b> I tetti di oggi sono per funzione: il modello, i caricamenti, le sedute, il telefono. Nessuno conta
 * le pagine e i salvataggi di un atleta tutti insieme, e un account solo con molte richieste in volo può tenere le dieci
 * connessioni del database e rallentare tutti. Cloudflare non lo vede: è traffico con la sessione.
 *
 * <p><b>Perché solo misura.</b> I numeri devono reggere l'uso vero, e l'uso vero è largo: la Home fa 9-10 richieste
 * insieme (i riquadri del coach, le pagine preparate in sottofondo), il tracker ne fa 150-300 in una seduta (salva a
 * ogni campo). Un tetto sbagliato rifiuta una serie a metà palestra, e oggi un rifiuto a una richiesta htmx non si vede
 * (DA-FARE §96, il secondo passo). Quindi prima si guarda: una riga quando un atleta passerebbe un tetto, una volta per
 * finestra, e un riepilogo ogni ora con i massimi visti. Dai registri si scelgono i numeri, e il rifiuto si accende con
 * la sua interfaccia.
 *
 * <p><b>Acceso il 22/11</b> (Luca: *«Ok metti quelli»*), con i tetti proposti e senza cambiarli: in una settimana di misura
 * (148 riepiloghi) il più attivo ha avuto al più 8 richieste in volo (4 in sottofondo), 22 in dieci secondi, 47 in un
 * minuto, 107 scritture in un'ora e 181 in un giorno, e nessuna richiesta sarebbe stata rifiutata. Un rifiuto è un 429 con
 * {@code Retry-After} e una riga di testo: a una richiesta htmx lo mostra {@code app.js} («I rifiuti che si vedono», 15/11),
 * e il tracker riprova da solo. Non conta né rifiuta l'uscita ({@code POST /logout}): chi ha esagerato deve poter uscire.
 * {@code app.request-budget.refuse=false} (su Railway {@code APP_REQUEST_BUDGET_REFUSE}) torna alla sola misura senza un
 * rilascio.
 *
 * <p>I tetti proposti dal team di revisione: {@value #IN_FLIGHT} richieste in volo ({@value #AHEAD_IN_FLIGHT} per le
 * pagine preparate in sottofondo, {@code X-Myono-Ahead}), {@value #PER_MINUTE} al minuto e {@value #PER_TEN_SECONDS}
 * ogni dieci secondi, {@value #WRITES_PER_HOUR} scritture all'ora e {@value #WRITES_PER_DAY} al giorno. Finestre fisse,
 * che partono dalla prima richiesta: per misurare bastano, e il rifiuto, quando arriva, usa le stesse.
 *
 * <p>Nella catena della sicurezza dopo l'accesso (anche quello dal cookie di «Mantieni l'accesso»), registrato una volta
 * ({@code SecurityConfig.disableRequestBudgetRegistration}). Chi non è entrato e i file statici non contano: i primi li
 * contano i limiti per rete, i secondi non toccano il database.
 */
@Component
public class AthleteRequestBudget extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AthleteRequestBudget.class);

    /** Le richieste in volo di un atleta, insieme. */
    static final int IN_FLIGHT = 12;

    /** Di quelle, le pagine preparate in sottofondo ({@code X-Myono-Ahead}): cedono il posto a quello che l'atleta tocca. */
    static final int AHEAD_IN_FLIGHT = 6;

    /** Le richieste in un minuto. */
    static final int PER_MINUTE = 240;

    /** Le richieste in dieci secondi: una raffica, che il minuto da solo diluisce. */
    static final int PER_TEN_SECONDS = 60;

    /** Le scritture ({@code POST}, {@code PUT}, {@code PATCH}, {@code DELETE}) in un'ora. */
    static final int WRITES_PER_HOUR = 900;

    /** Le scritture in un giorno. */
    static final int WRITES_PER_DAY = 3_000;

    /** Quanti atleti ricorda, e per quanto dall'ultima richiesta: una cache ha sempre un tetto e una scadenza. */
    static final int MOST_ATHLETES = 10_000;
    static final Duration FORGET_AFTER = Duration.ofDays(1);

    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");

    private static final long TEN_SECONDS = Duration.ofSeconds(10).toMillis();
    private static final long MINUTE = Duration.ofMinutes(1).toMillis();
    private static final long HOUR = Duration.ofHours(1).toMillis();
    private static final long DAY = Duration.ofDays(1).toMillis();

    private final Cache<UUID, Usage> usage = Caffeine.newBuilder()
            .maximumSize(MOST_ATHLETES)
            .expireAfterAccess(FORGET_AFTER)
            .build();
    private final RequestMatcher staticFiles = SecurityConfig.matching(SecurityConfig.staticFiles());
    private final LongSupplier millis;
    private final Peaks peaks = new Peaks();
    /** Rifiuta oltre un tetto; spento, misura soltanto, come dal 15/11 al 22/11. */
    private final boolean refuse;

    /** La riga di un rifiuto a chi non è htmx (una pagina aperta, un'API): {@code app.js} ha le sue frasi. */
    static final String REFUSAL = "Troppe richieste in questo momento, riprova fra poco. / Too many requests right now, "
            + "try again shortly.";

    /**
     * L'orologio monotono, in millisecondi: quello di parete può tornare indietro (NTP), e le finestre non ripartirebbero
     * per tutto il salto, con righe «past» false (revisione del 15/11).
     */
    @Autowired
    public AthleteRequestBudget(@org.springframework.beans.factory.annotation.Value("${app.request-budget.refuse:true}")
            boolean refuse) {
        this(() -> System.nanoTime() / 1_000_000, refuse);
    }

    /** Con l'orologio in mano alla prova. */
    AthleteRequestBudget(LongSupplier millis, boolean refuse) {
        this.millis = millis;
        this.refuse = refuse;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Usage mine = null;
        boolean ahead = false;
        long retryAfter = 0;
        // Una misura che solleva non tocca la richiesta (revisione del 15/11): un errore del conto non diventa un 500, e
        // nemmeno un rifiuto.
        try {
            UUID athlete = athleteOf();
            if (athlete != null && !staticFiles.matches(request) && !leaving(request)) {
                ahead = request.getHeader(app.myono.controller.ChatController.PREPARED_AHEAD) != null;
                boolean write = !READS.contains(request.getMethod());
                // Il riferimento resta in mano alla richiesta: se la cache lo dimentica mentre è in volo, l'uscita torna su
                // di lui e non su uno nuovo, che andrebbe sotto zero.
                Usage entered = usage.get(athlete, id -> new Usage());
                Usage.Entry entry = entered.enter(millis.getAsLong(), ahead, write, peaks, refuse);
                for (String limit : entry.passed()) {
                    log.info(refuse ? "Request budget: athlete {} refused, past {}"
                            : "Request budget (measuring, nothing refused): athlete {} past {}", athlete, limit);
                }
                if (entry.refusedFor() > 0) {
                    retryAfter = entry.refusedFor();
                } else {
                    mine = entered;
                }
            }
        } catch (RuntimeException measuring) {
            log.warn("Request budget not measured: {}", measuring.getClass().getSimpleName());
        }
        if (retryAfter > 0) {
            refuse(response, retryAfter);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            if (mine != null) {
                mine.leave(ahead);
            }
        }
    }

    /** L'uscita passa sempre: chi ha esagerato deve poter chiudere la sessione. */
    private static boolean leaving(HttpServletRequest request) {
        return "POST".equals(request.getMethod())
                && "/logout".equals(request.getRequestURI().substring(request.getContextPath().length()));
    }

    /**
     * Il rifiuto: 429, quanti secondi aspettare, e una riga di testo. Niente pagina: disegnarla è il lavoro che il tetto
     * risparmia, e a una richiesta htmx la frase la mette {@code app.js}.
     */
    private static void refuse(HttpServletResponse response, long seconds) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(seconds));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(REFUSAL);
    }

    /**
     * Il riepilogo dell'ora: i massimi visti fra tutti gli atleti, senza dire chi, quante volte un tetto è stato passato
     * (una per finestra, come le righe) e quante richieste sono state rifiutate (o lo sarebbero, in sola misura).
     */
    @Scheduled(fixedRate = 3_600_000, initialDelay = 3_600_000)
    public void summarise() {
        Peaks.Seen seen = peaks.takeAndReset();
        log.info("Request budget ({}), last hour: most in flight {} (prepared ahead {}), most in ten seconds {}, "
                        + "in a minute {}, most writes in an hour {}, in a day {}; limits passed {} times, "
                        + "{} requests {}",
                refuse ? "refusing" : "measuring", seen.inFlight(), seen.aheadInFlight(), seen.tenSeconds(),
                seen.minute(), seen.writesHour(), seen.writesDay(), seen.passed(), seen.wouldRefuse(),
                refuse ? "refused" : "would have been refused");
    }

    /** Le richieste in volo dell'atleta adesso: per le prove. */
    int inFlight(UUID athlete) {
        Usage mine = usage.getIfPresent(athlete);
        return mine == null ? 0 : mine.inFlight();
    }

    private static UUID athleteOf() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof CurrentUserPrincipal principal) {
            return principal.userId();
        }
        return null;
    }

    /**
     * I conti di un atleta. Un lucchetto e non {@code synchronized}: un thread virtuale fermo su un monitor blocca il
     * suo portante ({@code TheBudgetLockDoesNotPinTest}).
     */
    private static final class Usage {
        private final ReentrantLock lock = new ReentrantLock();
        private int inFlight;
        private int aheadInFlight;
        private final Window tenSeconds = new Window(TEN_SECONDS);
        private final Window minute = new Window(MINUTE);
        private final Window writesHour = new Window(HOUR);
        private final Window writesDay = new Window(DAY);
        /** Se e quando la riga delle richieste in volo è stata scritta: una al minuto al più. */
        private boolean inFlightTold;
        private long inFlightToldAt;

        /**
         * Com'è andata l'entrata: i tetti passati da dire (uno per finestra), e se rifiutata, fra quanti secondi riprovare
         * (zero: entrata).
         */
        record Entry(List<String> passed, long refusedFor) {
            Entry {
                passed = List.copyOf(passed);
            }
        }

        /**
         * Entra una richiesta: i tetti che passa, ognuno detto una volta per finestra. Oltre un tetto e con il rifiuto
         * acceso non resta in volo, e dice fra quanto riprovare: due secondi per le richieste in volo (il minimo che
         * {@code app.js} aspetta), il resto della finestra piena per le altre. Le finestre la contano lo stesso: chi insiste
         * aspetta la fine della finestra, non riparte con lei.
         */
        Entry enter(long now, boolean ahead, boolean write, Peaks peaks, boolean refuse) {
            List<String> passed = new ArrayList<>();
            lock.lock();
            try {
                inFlight++;
                if (ahead) {
                    aheadInFlight++;
                }
                int inTen = tenSeconds.add(now);
                int inMinute = minute.add(now);
                int hour = write ? writesHour.add(now) : writesHour.count(now);
                int day = write ? writesDay.add(now) : writesDay.count(now);
                boolean crowded = inFlight > IN_FLIGHT || aheadInFlight > AHEAD_IN_FLIGHT;
                if (crowded && (!inFlightTold || now - inFlightToldAt >= MINUTE)) {
                    inFlightTold = true;
                    inFlightToldAt = now;
                    passed.add(inFlight > IN_FLIGHT ? "in flight: " + inFlight + " of " + IN_FLIGHT
                            : "prepared ahead in flight: " + aheadInFlight + " of " + AHEAD_IN_FLIGHT);
                }
                if (inTen == PER_TEN_SECONDS + 1) {
                    passed.add("ten seconds: " + inTen + " of " + PER_TEN_SECONDS);
                }
                if (inMinute == PER_MINUTE + 1) {
                    passed.add("minute: " + inMinute + " of " + PER_MINUTE);
                }
                if (write && hour == WRITES_PER_HOUR + 1) {
                    passed.add("writes in an hour: " + hour + " of " + WRITES_PER_HOUR);
                }
                if (write && day == WRITES_PER_DAY + 1) {
                    passed.add("writes in a day: " + day + " of " + WRITES_PER_DAY);
                }
                boolean over = crowded || inTen > PER_TEN_SECONDS || inMinute > PER_MINUTE
                        || write && (hour > WRITES_PER_HOUR || day > WRITES_PER_DAY);
                peaks.saw(inFlight, aheadInFlight, inTen, inMinute, hour, day, passed.size(), over);
                if (!over || !refuse) {
                    return new Entry(passed, 0);
                }
                long wait = crowded ? 2 : 0;
                if (inTen > PER_TEN_SECONDS) {
                    wait = Math.max(wait, tenSeconds.secondsLeft(now));
                }
                if (inMinute > PER_MINUTE) {
                    wait = Math.max(wait, minute.secondsLeft(now));
                }
                if (write && hour > WRITES_PER_HOUR) {
                    wait = Math.max(wait, writesHour.secondsLeft(now));
                }
                if (write && day > WRITES_PER_DAY) {
                    wait = Math.max(wait, writesDay.secondsLeft(now));
                }
                // Rifiutata, non resta in volo: l'uscita non passerà da qui.
                inFlight--;
                if (ahead) {
                    aheadInFlight--;
                }
                return new Entry(passed, Math.max(1, wait));
            } finally {
                lock.unlock();
            }
        }

        void leave(boolean ahead) {
            lock.lock();
            try {
                inFlight--;
                if (ahead) {
                    aheadInFlight--;
                }
            } finally {
                lock.unlock();
            }
        }

        int inFlight() {
            lock.lock();
            try {
                return inFlight;
            } finally {
                lock.unlock();
            }
        }
    }

    /** Una finestra fissa: parte dalla prima richiesta, e dopo la sua durata ricomincia da zero. Sotto il lucchetto. */
    private static final class Window {
        private final long length;
        private boolean started;
        private long start;
        private int count;

        Window(long length) {
            this.length = length;
        }

        int add(long now) {
            roll(now);
            return ++count;
        }

        int count(long now) {
            roll(now);
            return count;
        }

        /** I secondi che restano alla finestra, arrotondati in su: almeno uno. */
        long secondsLeft(long now) {
            long left = start + length - now;
            return Math.max(1, (left + 999) / 1000);
        }

        private void roll(long now) {
            if (!started || now - start >= length) {
                started = true;
                start = now;
                count = 0;
            }
        }
    }

    /** I massimi dell'ora fra tutti gli atleti, senza nomi. */
    static final class Peaks {
        record Seen(int inFlight, int aheadInFlight, int tenSeconds, int minute, int writesHour, int writesDay,
                int passed, int wouldRefuse) {
        }

        private final AtomicInteger inFlight = new AtomicInteger();
        private final AtomicInteger aheadInFlight = new AtomicInteger();
        private final AtomicInteger tenSeconds = new AtomicInteger();
        private final AtomicInteger minute = new AtomicInteger();
        private final AtomicInteger writesHour = new AtomicInteger();
        private final AtomicInteger writesDay = new AtomicInteger();
        private final AtomicInteger passed = new AtomicInteger();
        private final AtomicInteger wouldRefuse = new AtomicInteger();

        void saw(int nowInFlight, int nowAhead, int inTen, int inMinute, int hour, int day, int newlyPassed,
                boolean over) {
            inFlight.accumulateAndGet(nowInFlight, Math::max);
            aheadInFlight.accumulateAndGet(nowAhead, Math::max);
            tenSeconds.accumulateAndGet(inTen, Math::max);
            minute.accumulateAndGet(inMinute, Math::max);
            writesHour.accumulateAndGet(hour, Math::max);
            writesDay.accumulateAndGet(day, Math::max);
            passed.addAndGet(newlyPassed);
            if (over) {
                wouldRefuse.incrementAndGet();
            }
        }

        Seen takeAndReset() {
            return new Seen(inFlight.getAndSet(0), aheadInFlight.getAndSet(0), tenSeconds.getAndSet(0),
                    minute.getAndSet(0), writesHour.getAndSet(0), writesDay.getAndSet(0), passed.getAndSet(0),
                    wouldRefuse.getAndSet(0));
        }
    }
}
