package app.myono.controller;

import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

import org.springframework.web.multipart.MultipartFile;

import app.myono.util.RateLimiter;

/**
 * How often one athlete may hand this application a photograph.
 *
 * <p>Distinct from the AI budget, and the difference is <em>when</em> each one applies.
 * {@code AiBudgetGuard} counts completions: twenty-five a day per athlete, two thousand across the
 * platform, twenty concurrent slots. It is the thing that stops the bill running away, and it is
 * checked at the moment a model would be called — which is well after the file has been read.
 *
 * <p>By then the work is already done. Every one of these endpoints calls {@code getBytes()}, which
 * materialises the whole upload in the heap; the valid ones then Base64-encode it for the prompt,
 * which is another third on top. A load test measured three simultaneous requests of about 44 MiB
 * being read in full before the size limit rejected them. The budget was never going to catch that:
 * the file is in memory before the budget is consulted, and a refusal that arrives after the
 * allocation has cost exactly as much memory as an acceptance.
 *
 * <p>So this is the other half — a limit on the <em>request</em>, checked before the first byte is
 * read. It costs one map lookup and it bounds the one thing the budget cannot: how much of this
 * process's heap one account can be holding at once.
 *
 * <p>Generous on purpose. Twenty photographs an hour is far more than anybody reading a meal or a
 * schedule will use, and far less than a loop. A limit an honest athlete can reach is a limit that
 * teaches them to distrust the application, and this one is aimed at the loop.
 */
@Component
public class PhotoUploadLimit {

    private final RateLimiter limiter;
    private final long perHour;
    /** Il volume del database ({@link #blocks}); null nelle prove che costruiscono la classe senza. */
    private final app.myono.service.DiskSpace disk;

    @org.springframework.beans.factory.annotation.Autowired
    public PhotoUploadLimit(RateLimiter limiter,
            @Value("${app.ratelimit.photos-per-hour:20}") long perHour, app.myono.service.DiskSpace disk) {
        this.limiter = limiter;
        this.perHour = perHour;
        this.disk = disk;
    }

    /** Senza il disco: le prove che contano solo il secchio. */
    public PhotoUploadLimit(RateLimiter limiter, long perHour) {
        this(limiter, perHour, null);
    }

    /**
     * Whether this athlete may send another photograph now.
     *
     * <p>One bucket for all of them rather than one per endpoint, deliberately: the resource being
     * protected is the heap of a single process, and it does not care whether the megabytes arrived
     * as a meal, a schedule or a note.
     *
     * @return true when the upload may proceed; false when the athlete has to wait
     */
    public boolean allows(UUID userId) {
        return limiter.tryConsumeFor(userId, "photo", perHour, Duration.ofHours(1));
    }

    /**
     * Se l'atleta puo' mandare adesso {@code photos} foto, prese tutte insieme dal secchio: la prima foto di una raccolta
     * del «+» dei grafici le prenota tutte (14/11). Contata una per richiesta, una raccolta da dieci valeva una foto sola
     * nel tetto; contata una per foto, si fermava a meta' con il secchio vuoto e l'atleta leggeva «persa».
     *
     * @return true quando la raccolta puo' partire intera; false quando non c'e' posto per tutte, e nessuna e' presa
     */
    public boolean reserves(UUID userId, int photos) {
        return photos >= 1 && limiter.tryConsumeFor(userId, "photo", perHour, Duration.ofHours(1), photos);
    }

    /**
     * Whether this request has to be turned away before anything is read.
     *
     * <p>Only when a photograph is actually attached. Several of these endpoints take one optionally
     * — a chat message is usually only words — and charging a text-only message against a photograph
     * budget would be a limit on the wrong thing, hit by somebody who never uploaded anything.
     *
     * @param photos whatever arrived in the request, possibly null or all empty
     */
    public boolean blocks(UUID userId, List<MultipartFile> photos) {
        if (photos == null || photos.stream().allMatch(photo -> photo == null || photo.isEmpty())) {
            return false;
        }
        // Con il disco quasi pieno la foto non si legge comunque: la rifiuta PhotoIntake subito dopo, con la sua frase. Il
        // gettone dell'ora non si spende per un rifiuto, o chi ha insistito leggeva «troppe foto» per un'ora dopo che il
        // disco era stato liberato (revisione del 15/11).
        if (disk != null && disk.almostFull()) {
            return false;
        }
        return !allows(userId);
    }
}
