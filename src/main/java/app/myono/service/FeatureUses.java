package app.myono.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.model.UsedFeature;
import app.myono.security.AdminAccounts;
import app.myono.repository.AppUsageRepository;
import app.myono.util.SlicedPurge;
import jakarta.annotation.PreDestroy;

/**
 * I contatori anonimi della pagina «App» ({@code feature_uses}, V246): quante volte al giorno, senza chi.
 *
 * <p><b>Perché esiste.</b> La pagina conta le persone dalle tabelle che hanno già l'atleta (DECISIONI 2026-11-22 (10),
 * punto 8); quello che non lascia una riga - aprire «Riorganizza la settimana», aprire «Nuovo piano», una scheda letta da
 * una foto, il dispositivo di un'apertura, un limite toccato - si conta qui, con una chiave di {@link UsedFeature} e il
 * giorno. Nessun id e nessuna email, né qui né in memoria.
 *
 * <p><b>In memoria, e scritti una volta al minuto.</b> Una scrittura per ogni uso vorrebbe dire una scrittura per ogni
 * rifiuto di un limite, e un rifiuto non costa niente a chi lo manda (src/main/java/CLAUDE.md): un ciclo di richieste
 * rifiutate diventerebbe un ciclo di scritture. Qui un uso è un incremento in una mappa che ha al più una voce per chiave e
 * per giorno, e {@link #flush} le scrive in un'istruzione sola. Il prezzo, detto: un riavvio brusco perde al più l'ultimo
 * minuto di conti; uno ordinato li scrive prima di spegnersi ({@link #flushAtShutdown}). Sono numeri per capire l'uso, non
 * soldi.
 *
 * <p>Il giorno è quello di Roma ({@link AppOpens#ZONE}), come le aperture: la pagina li legge insieme.
 *
 * <p><b>Gli admin non si contano</b> (25/11, Luca: «Vogliamo vedere cosa fanno gli utenti non i founder e creatori»): un
 * contatore anonimo non sa più di chi è una volta scritto, quindi la scelta si fa qui, quando l'uso succede, con
 * {@link AdminAccounts#isAdmin}. I giorni contati prima del 25/11 hanno dentro anche loro.
 */
@Service
public class FeatureUses {

    private static final Logger log = LoggerFactory.getLogger(FeatureUses.class);

    /** Quanto si tengono i contatori: come le aperture e il registro delle chiamate al modello. */
    public static final int KEPT_DAYS = 90;

    private record Key(LocalDate day, UsedFeature feature) {
    }

    private final AppUsageRepository usage;
    private final AdminAccounts admins;
    private final Clock clock;
    private final Map<Key, LongAdder> pending = new ConcurrentHashMap<>();

    @Autowired
    public FeatureUses(AppUsageRepository usage, AdminAccounts admins) {
        this(usage, admins, Clock.systemUTC().withZone(AppOpens.ZONE));
    }

    /** Con l'orologio che si vuole, per le prove. */
    FeatureUses(AppUsageRepository usage, AdminAccounts admins, Clock clock) {
        this.usage = usage;
        this.admins = admins;
        this.clock = clock;
    }

    /**
     * Un uso di questa funzione, oggi, di questo atleta: un admin non conta. Non scrive il database; chiede ad
     * {@link AdminAccounts}, che tiene la risposta dieci minuti e alla prima volta legge l'account. Se quella lettura non
     * riesce l'uso si conta: un numero di troppo su una pagina degli admin, invece di un errore su un'apertura dell'app
     * ({@code AppOpens} conta mentre una pagina si apre). Una chiave nulla non conta niente.
     */
    public void count(UUID userId, UsedFeature feature) {
        if (feature == null || anAdmin(userId)) {
            return;
        }
        pending.computeIfAbsent(new Key(LocalDate.now(clock), feature), key -> new LongAdder()).increment();
    }

    private boolean anAdmin(UUID userId) {
        try {
            return admins.isAdmin(userId);
        } catch (org.springframework.dao.DataAccessException unreadable) {
            return false;
        }
    }

    /**
     * Scrive i conti in memoria e li toglie. Best effort: se il database non risponde, i conti tornano nella mappa e
     * partono al giro dopo, senza un errore per nessuno.
     */
    @Scheduled(fixedDelayString = "${app.usage.flush-ms:60000}", initialDelayString = "${app.usage.flush-ms:60000}")
    public void flush() {
        List<LocalDate> days = new ArrayList<>();
        List<String> features = new ArrayList<>();
        List<Integer> uses = new ArrayList<>();
        Map<Key, Long> taken = new java.util.HashMap<>();
        for (Key key : List.copyOf(pending.keySet())) {
            LongAdder adder = pending.remove(key);
            long n = adder == null ? 0 : adder.sumThenReset();
            if (n > 0) {
                taken.put(key, n);
                days.add(key.day());
                features.add(key.feature().name());
                uses.add((int) Math.min(n, Integer.MAX_VALUE));
            }
        }
        if (days.isEmpty()) {
            return;
        }
        try {
            usage.addUses(days, features, uses);
        } catch (DataAccessException e) {
            taken.forEach((key, n) -> pending.computeIfAbsent(key, k -> new LongAdder()).add(n));
            log.warn("Feature uses not written, kept for the next round: {}", e.getClass().getSimpleName());
        }
    }

    /** Un'uscita ordinata scrive quello che ha in memoria. */
    @PreDestroy
    public void flushAtShutdown() {
        flush();
    }

    /** Toglie i contatori più vecchi di {@link #KEPT_DAYS} giorni, a fette, ogni notte. */
    @Scheduled(cron = "${app.usage.purge-cron:0 20 4 * * *}", zone = "Europe/Rome")
    public void purgeAtNight() {
        LocalDate before = LocalDate.now(clock).minusDays(KEPT_DAYS);
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> usage.deleteUsesBefore(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} feature-use counters older than {} days", outcome.removed(), KEPT_DAYS);
        }
        if (outcome.backlogLeft()) {
            log.warn("Feature-use purge stopped with counters older than {} days still there; it resumes tomorrow",
                    KEPT_DAYS);
        }
    }
}
