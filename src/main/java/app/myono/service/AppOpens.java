package app.myono.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.model.UsedFeature;
import app.myono.repository.AppUsageRepository;
import app.myono.util.SlicedPurge;

/**
 * Le aperture dell'app ({@code app_opens}, V246): quante volte al giorno ogni atleta apre Myono, per la pagina «Utenti»
 * degli admin («Oggi, 2 volte · 41 nel mese») e per «chi torna» della pagina «App» (DECISIONI 2026-11-21 (8), regole 9 e
 * 10).
 *
 * <p><b>Che cos'è un'apertura.</b> La prima pagina intera dopo almeno {@link #SILENCE} senza richieste dello stesso atleta
 * <b>dallo stesso dispositivo</b> - non ogni pagina, che direbbe quanto si naviga e non quante volte si entra. Il silenzio
 * si ricorda in memoria, in una cache con un tetto e una scadenza come ogni cache (src/main/java/CLAUDE.md): una voce per
 * atleta e dispositivo ({@link Visit}) che scade dopo {@link #SILENCE} dall'ultima richiesta. Quindi il database si scrive
 * una volta per apertura, mai una per richiesta. Chi guarda e chi no lo decide {@code AppOpenInterceptor}, che chiama
 * {@link #heard} per ogni richiesta dell'atleta e dice se è una pagina intera; e il ritorno in primo piano dell'app, che non
 * ricarica la pagina, arriva da {@code AppOpenController} (lo script, {@code POST /api/apertura}), con la stessa regola.
 *
 * <p><b>Per dispositivo, dal 22/11 sera</b> (Luca: «Davide accede da iPhone», e la pagina «App» diceva iPhone 0, sito 2):
 * lo stesso iPhone alternava Safari e l'app, e con il silenzio per atleta la prima pagina dopo la mezz'ora decideva il
 * dispositivo - l'app aperta cinque minuti dopo Safari non contava. E fino ad allora il ritorno all'app dal multitasking
 * non contava mai: WKWebView non ricarica la pagina.
 *
 * <p><b>L'ora dell'ultimo accesso</b> ({@code users.last_seen_at}, V247) la scrive ogni apertura contata, nella stessa
 * istruzione, e ogni accesso con la password ({@link #signedIn}); e con l'ora il dispositivo di quell'accesso
 * ({@code users.last_seen_on}, V255: iPhone, Android o il sito), che la pagina «Utenti» scrive sotto l'ora (Luca, 26/11).
 *
 * <p><b>Il giorno è quello di Roma</b> ({@link #ZONE}), non quello dell'atleta: la pagina «Utenti» mette insieme le righe
 * di tutti, e «oggi» deve essere lo stesso giorno per ogni riga e per l'admin che guarda. Per un atleta all'estero
 * un'apertura vicino alla mezzanotte finisce sul giorno di Roma.
 *
 * <p><b>Best effort.</b> Una scrittura che fallisce lascia una riga nel registro e non rompe la pagina: un'apertura persa è
 * un numero più basso di uno, una pagina d'errore sarebbe l'app che non si apre. E un riavvio dimentica i silenzi: la prima
 * pagina dopo un riavvio conta come un'apertura, per chi era già dentro.
 *
 * <p>Ogni apertura conta anche il suo dispositivo, senza chi ({@link FeatureUses}): iPhone, Android o il sito. Con chi, c'è
 * solo quello dell'ultimo accesso, sulla riga dell'account.
 */
@Service
public class AppOpens {

    private static final Logger log = LoggerFactory.getLogger(AppOpens.class);

    /** Il fuso dei giorni delle aperture e dei contatori. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    /** Quanto silenzio fa di una pagina un'apertura nuova. */
    public static final Duration SILENCE = Duration.ofMinutes(30);

    /** Quanto si tengono le aperture: come il registro delle chiamate al modello. */
    public static final int KEPT_DAYS = 90;

    /** Da dove arriva una richiesta: l'app su iPhone, l'app su Android, il sito. */
    public enum Device {
        IPHONE(UsedFeature.OPEN_IPHONE), ANDROID(UsedFeature.OPEN_ANDROID), WEB(UsedFeature.OPEN_WEB);

        private final UsedFeature counter;

        Device(UsedFeature counter) {
            this.counter = counter;
        }
    }

    private final AppUsageRepository usage;
    private final FeatureUses uses;
    private final Clock clock;
    /** L'ultimo segno di vita di ogni atleta su ogni dispositivo: la voce che manca vuol dire silenzio. */
    private final Cache<Visit, Boolean> heardLately;

    /** La chiave del silenzio: un atleta su un dispositivo. */
    record Visit(UUID userId, Device device) {
    }

    @Autowired
    public AppOpens(AppUsageRepository usage, FeatureUses uses) {
        this(usage, uses, Clock.systemUTC().withZone(ZONE), Caffeine.newBuilder()
                .maximumSize(20_000).expireAfterWrite(SILENCE).build());
    }

    /** Con l'orologio e la cache che si vogliono, per le prove (una cache con il tempo finto fa passare la mezz'ora). */
    AppOpens(AppUsageRepository usage, FeatureUses uses, Clock clock, Cache<Visit, Boolean> heardLately) {
        this.usage = usage;
        this.uses = uses;
        this.clock = clock;
        this.heardLately = heardLately;
    }

    /**
     * Una richiesta di questo atleta da questo dispositivo. Ogni richiesta rinnova il segno di vita del dispositivo; una
     * pagina intera dopo il suo silenzio è un'apertura, e si scrive con l'ora dell'ultimo accesso.
     *
     * @param page   se è una pagina intera (un GET di una pagina, non uno scambio, non lo script, non una pagina preparata)
     * @param device da dove arriva
     * @return se questa richiesta è stata contata come un'apertura
     */
    public boolean heard(UUID userId, boolean page, Device device) {
        if (userId == null) {
            return false;
        }
        Device from = device == null ? Device.WEB : device;
        Visit visit = new Visit(userId, from);
        boolean silent = heardLately.asMap().put(visit, Boolean.TRUE) == null;
        if (!silent || !page) {
            if (silent) {
                // Una richiesta che non è una pagina non apre niente, e non deve nemmeno chiudere il silenzio: la pagina
                // intera che arriva subito dopo (lo script che carica, una sincronizzazione) è l'apertura vera.
                heardLately.invalidate(visit);
            }
            return false;
        }
        try {
            usage.countAnOpening(userId, LocalDate.now(clock), clock.instant(), from.name());
        } catch (DataAccessException e) {
            log.warn("App opening not counted for user {}: {}", userId, e.getClass().getSimpleName());
            return false;
        }
        uses.count(userId, from.counter);
        return true;
    }

    /**
     * Un accesso con la password riuscito: l'ora dell'ultimo accesso diventa adesso, e il dispositivo quello da cui è
     * arrivato. Non è un'apertura - la pagina che segue lo è, se il silenzio c'era -, e come un'apertura non rompe mai
     * l'accesso.
     *
     * @param device da dove arriva; null vale il sito, come per {@link #heard}
     */
    public void signedIn(UUID userId, Device device) {
        if (userId == null) {
            return;
        }
        try {
            usage.markSeen(userId, clock.instant(), (device == null ? Device.WEB : device).name());
        } catch (DataAccessException e) {
            log.warn("Last sign-in not written for user {}: {}", userId, e.getClass().getSimpleName());
        }
    }

    /** Toglie le aperture più vecchie di {@link #KEPT_DAYS} giorni, a fette, ogni notte. */
    @Scheduled(cron = "${app.usage.opens-purge-cron:0 25 4 * * *}", zone = "Europe/Rome")
    public void purgeAtNight() {
        LocalDate before = LocalDate.now(clock).minusDays(KEPT_DAYS);
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> usage.deleteOpensBefore(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} app-open days older than {} days", outcome.removed(), KEPT_DAYS);
        }
        if (outcome.backlogLeft()) {
            log.warn("App-open purge stopped with days older than {} days still there; it resumes tomorrow", KEPT_DAYS);
        }
    }
}
