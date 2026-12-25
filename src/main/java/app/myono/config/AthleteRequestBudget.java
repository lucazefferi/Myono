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
 * (i riquadri del coach, le pagine preparate in sottofondo; misurate, al più 8 in volo), il tracker ne fa 150-300 in una seduta (salva a
 * ogni campo). Un tetto sbagliato rifiuta una serie a metà palestra, e oggi un rifiuto a una richiesta htmx non si vede
 * (DA-FARE §96, il secondo passo). Quindi prima si guarda: una riga quando un atleta passerebbe un tetto, una volta per
 * finestra, e un riepilogo ogni ora con i massimi visti. Dai registri si scelgono i numeri, e il rifiuto si accende con
 * la sua interfaccia.
 *
 * <p><b>Acceso il 22/11</b> (Luca: *«Ok metti quelli»*), con i tetti proposti e senza cambiarli (dal 25/12 quello in volo è 9, da 12): in una settimana di misura
 * (148 riepiloghi) il più attivo ha avuto al più 8 richieste in volo (4 in sottofondo), 22 in dieci secondi, 47 in un
 * minuto, 107 scritture in un'ora e 181 in un giorno, e nessuna richiesta sarebbe stata rifiutata. Un rifiuto è un 429 con
 * {@code Retry-After}: a una richiesta htmx lo mostra {@code app.js} («I rifiuti che si vedono», 15/11), e il tracker riprova
 * da solo; a una pagina aperta una pagina minima che si ricarica da sola finita l'attesa (revisione del 22/11: una riga di
 * testo nudo, nell'app nativa, era un vicolo cieco; e brutta). L'uscita ({@code POST /logout}) non arriva qui: la risponde il
 * {@code LogoutFilter} di Spring, prima nella catena, e chi ha esagerato esce comunque
 * ({@code TheRequestBudgetSitsAfterSignInIT}).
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

    /**
     * The requests of one athlete in flight together: under the ten connections of the database's pool, so slow pages of one
     * athlete leave one to the others. Twelve until 25/12 (audit V-08); the busiest ever measured is eight.
     */
    static final int IN_FLIGHT = 9;

    /**
     * Di quelle, le pagine preparate in sottofondo ({@code X-Myono-Ahead}): un tetto loro, più basso, così non prendono tutti
     * i posti di quello che l'atleta tocca (oggi lo script ne prepara al più due).
     */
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
        int places = 0;
        boolean ahead = false;
        long retryAfter = 0;
        // Una misura che solleva non tocca la richiesta (revisione del 15/11): un errore del conto non diventa un 500, e
        // nemmeno un rifiuto.
        try {
            UUID athlete = athleteOf();
            if (athlete != null && !staticFiles.matches(request)) {
                ahead = request.getHeader(app.myono.controller.ChatController.PREPARED_AHEAD) != null;
                places = aFace(request) ? 0 : 1;
                boolean write = !READS.contains(request.getMethod());
                // Il riferimento resta in mano alla richiesta: se la cache lo dimentica mentre è in volo, l'uscita torna su
                // di lui e non su uno nuovo, che andrebbe sotto zero.
                Usage entered = usage.get(athlete, id -> new Usage());
                Usage.Entry entry = entered.enter(millis.getAsLong(), places, ahead, write, peaks, refuse);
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
            refuse(request, response, retryAfter);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            if (mine != null) {
                mine.leave(places, ahead);
            }
        }
    }

    /**
     * Il rifiuto: 429 e quanti secondi aspettare. A una richiesta htmx o di uno script una riga di testo, perché la frase la
     * mette {@code app.js}; a una pagina aperta nel browser o nell'app una pagina con l'aspetto dell'accesso, che si ricarica da sola
     * finita l'attesa: la stessa pagina per una lettura, la Home dopo un invio, che ricaricato non si rimanda.
     */
    private static void refuse(HttpServletRequest request, HttpServletResponse response, long seconds) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(seconds));
        response.setHeader("Cache-Control", "no-store");
        if (!aPageOpened(request)) {
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write(REFUSAL);
            return;
        }
        // Una lettura si ricarica da sé finita l'attesa (sotto il minuto: le letture passano solo i tetti in volo, dei dieci
        // secondi e del minuto); un invio, che ricaricato non si rimanderebbe, torna alla Home dopo un momento, perché la sua
        // attesa può essere di un'ora. L'attesa sta nell'intestazione Refresh, che il browser rispetta come il <meta>: così la
        // pagina è solo testo fisso, e niente di variabile ci finisce dentro.
        boolean read = READS.contains(request.getMethod());
        boolean italian = request.getLocale() == null || !"en".equals(request.getLocale().getLanguage());
        response.setHeader("Refresh", read ? Long.toString(seconds) : "5;url=/dashboard");
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().write(italian ? (read ? PAGE_IT_READ : PAGE_IT_SENT) : (read ? PAGE_EN_READ : PAGE_EN_SENT));
    }

    /**
     * La pagina del rifiuto, con l'aspetto dell'accesso: il foglio di stile dell'app (già nella cache del browser), il
     * marchio, il titolo, la frase e il bottone, magenta e ciano come la porta d'ingresso (Luca, 22/11: *«Che brutta questa
     * pagina»*, sulla prima versione, testo nudo). Scritta qui e non con Thymeleaf: disegnare una pagina vera è il lavoro che
     * il tetto risparmia. Quattro, costanti di solo testo: la lingua, e se il bottone ricarica la pagina o porta alla Home.
     */
    private static final String HEAD = "<head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, viewport-fit=cover\">"
            + "<title>Myono</title>"
            + "<link rel=\"icon\" href=\"/img/favicon-myono-pink-32.png\" type=\"image/png\" sizes=\"32x32\">"
            + "<link rel=\"stylesheet\" href=\"/css/app.css\"></head><body class=\"no-chrome\">"
            + "<main class=\"app-shell auth\"><div class=\"brand auth-mark\"><span class=\"logo-mark\" role=\"img\" "
            + "aria-label=\"Myono\"></span></div><header class=\"page-top\"><h1 class=\"page-title\">";
    private static final String MIDDLE = "</h1><p class=\"muted\">";
    private static final String FOOT = "</a></main></body></html>";

    static final String PAGE_IT_READ = "<!DOCTYPE html><html lang=\"it\" data-accent=\"pink\">" + HEAD
            + "Un attimo di pausa" + MIDDLE
            + "Troppe richieste in questo momento. La pagina si ricarica da sola fra poco."
            + "</p></header><a class=\"btn btn-primary auth-go\" href=\"\">Riprova adesso" + FOOT;
    static final String PAGE_IT_SENT = "<!DOCTYPE html><html lang=\"it\" data-accent=\"pink\">" + HEAD
            + "Un attimo di pausa" + MIDDLE
            + "Troppe richieste in questo momento: questo invio non è passato. Fra poco torni alla Home."
            + "</p></header><a class=\"btn btn-primary auth-go\" href=\"/dashboard\">Torna alla Home" + FOOT;
    static final String PAGE_EN_READ = "<!DOCTYPE html><html lang=\"en\" data-accent=\"pink\">" + HEAD
            + "Just a moment" + MIDDLE
            + "Too many requests right now. The page reloads by itself shortly."
            + "</p></header><a class=\"btn btn-primary auth-go\" href=\"\">Try again now" + FOOT;
    static final String PAGE_EN_SENT = "<!DOCTYPE html><html lang=\"en\" data-accent=\"pink\">" + HEAD
            + "Just a moment" + MIDDLE
            + "Too many requests right now: this was not sent. You will be back on the Home shortly."
            + "</p></header><a class=\"btn btn-primary auth-go\" href=\"/dashboard\">Back to the Home" + FOOT;

    /**
     * Somebody's face in a list ({@code PeopleController#photo}): a page of «Seguiti» asks for thirty together, each one short
     * read, and a refused one stays a broken picture. It takes no place in flight; the time windows count it as any other.
     */
    private static boolean aFace(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "GET".equals(request.getMethod()) && path.startsWith("/persone/p/") && path.endsWith("/foto");
    }

    /** Una pagina aperta: chiede HTML e non è htmx. Uno script ({@code fetch}) e htmx leggono lo stato, non il corpo. */
    private static boolean aPageOpened(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return request.getHeader("HX-Request") == null && accept != null && accept.contains("text/html");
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
        Entry enter(long now, int places, boolean ahead, boolean write, Peaks peaks, boolean refuse) {
            List<String> passed = new ArrayList<>();
            lock.lock();
            try {
                inFlight += places;
                if (ahead) {
                    aheadInFlight++;
                }
                int inTen = tenSeconds.add(now);
                int inMinute = minute.add(now);
                int hour = write ? writesHour.add(now) : writesHour.count(now);
                int day = write ? writesDay.add(now) : writesDay.count(now);
                boolean crowded = places > 0 && inFlight > IN_FLIGHT || aheadInFlight > AHEAD_IN_FLIGHT;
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
                inFlight -= places;
                if (ahead) {
                    aheadInFlight--;
                }
                return new Entry(passed, Math.max(1, wait));
            } finally {
                lock.unlock();
            }
        }

        void leave(int places, boolean ahead) {
            lock.lock();
            try {
                inFlight -= places;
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
