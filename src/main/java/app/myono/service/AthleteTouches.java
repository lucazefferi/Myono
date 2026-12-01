package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

/**
 * Quando l'atleta ha toccato l'ultima volta qualcosa che salva: i consigli della home aspettano che abbia smesso.
 *
 * <p>Luca, 04/11, sul consiglio della home riscritto cinque volte in sei minuti mentre compilava il check-up, applicava
 * «Riorganizza» e cambiava le ore dei giorni: ogni riscrittura era giusta per la regola dell'impronta (i fatti cambiati) e
 * pagata per una frase che il gesto dopo superava. Poi: <i>«aspettare che smetti di toccare, lo porterei a 5 minuti»</i>.
 * Quindi un consiglio che c'è già, dello stesso giorno, si riscrive solo {@link #QUIET} dopo l'ultimo tocco
 * ({@code DashboardCommentService}); fino ad allora resta quello di prima, segnato «si aggiorna fra poco».
 *
 * <p>Chi tocca: ogni richiesta che salva ({@code TouchInterceptor}), e dal 01/12 anche i passi e il sonno che il telefono
 * carica ({@code HealthSyncController}), che la mattina arrivano a pezzi e riscrivevano il consiglio a ogni pezzo: quattro
 * volte fra le 9:52 e le 9:59. Gli allenamenti caricati no.
 *
 * <p>In memoria, e lo si può perdere: dopo un riavvio non si sa quando l'atleta ha toccato, e il consiglio si riscrive
 * subito, come prima di questa regola. Un tetto e una scadenza, come ogni cache (la regola di {@code CacheConfig}): dopo
 * {@link #QUIET} un tocco non decide più niente, e la riga se ne va da sola.
 */
@Component
public class AthleteTouches {

    /** Quanto aspettare dopo l'ultimo tocco prima di riscrivere un consiglio (Luca, 04/11: cinque minuti, non dieci). */
    public static final Duration QUIET = Duration.ofMinutes(5);

    /** Quanti atleti al più si ricordano: uno per atleta che ha toccato qualcosa negli ultimi minuti. */
    static final int MOST_ATHLETES = 20_000;

    private final Cache<UUID, Instant> lastTouch = Caffeine.newBuilder()
            .maximumSize(MOST_ATHLETES)
            .expireAfterWrite(QUIET)
            .build();

    /** L'atleta ha appena salvato qualcosa. */
    public void touched(UUID userId, Instant at) {
        if (userId != null && at != null) {
            lastTouch.put(userId, at);
        }
    }

    /**
     * Un gesto dopo il quale il consiglio non aspetta più: il check-up (Luca, 04/11: <i>«Dopo check-up deve sempre
     * aggiornarsi immediatamente il consiglio in testa»</i>). I tocchi di prima non contano: l'atleta ha appena detto come
     * sta, e il consiglio che lo legge è quello che vuole vedere tornando sulla home.
     */
    public void settled(UUID userId) {
        if (userId != null) {
            lastTouch.invalidate(userId);
        }
    }

    /**
     * Quanto manca perché l'atleta sia fermo da {@link #QUIET}: zero quando lo è già, o quando non si sa.
     */
    public Duration stillTouching(UUID userId, Instant now) {
        Instant last = userId == null ? null : lastTouch.getIfPresent(userId);
        if (last == null) {
            return Duration.ZERO;
        }
        Duration left = Duration.between(now, last.plus(QUIET));
        return left.isNegative() ? Duration.ZERO : left;
    }

    /**
     * Il primo arrivo di oggi di una fonte del telefono (i passi, il sonno) è un tocco; i successivi no (revisione del 01/12).
     * Con la Home aperta il telefono rilegge ogni cinque minuti, quanto {@link #QUIET}: se ogni lettura fosse un tocco l'attesa
     * ripartirebbe a ogni lettura, e un allenamento arrivato non entrerebbe mai nel consiglio. Quello che fa riscrivere il
     * consiglio è il primo arrivo della fonte nel giorno (l'impronta lo conta una volta per fonte); i passi che salgono dopo
     * non lo cambiano e non devono farlo aspettare.
     *
     * @param source il nome della fonte, «steps» o «sleep»
     * @param day    il giorno dell'atleta
     */
    public void dataArrived(UUID userId, String source, java.time.LocalDate day, Instant at) {
        if (userId == null || source == null || day == null || at == null) {
            return;
        }
        if (firstArrivals.asMap().putIfAbsent(userId + "/" + source + "/" + day, Boolean.TRUE) == null) {
            touched(userId, at);
        }
    }

    /** I primi arrivi di oggi già visti: una riga per atleta, fonte e giorno, per un giorno e qualche ora. */
    private final Cache<String, Boolean> firstArrivals = Caffeine.newBuilder()
            .maximumSize(MOST_ATHLETES * 2L)
            .expireAfterWrite(Duration.ofHours(26))
            .build();
}
