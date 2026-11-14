package app.myono.service;

import java.time.Duration;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import app.myono.repository.DatabaseSizeRepository;

/**
 * Se il volume del database è quasi pieno, e quindi se una scrittura che fa crescere i dati può partire (S-008, 14/11).
 *
 * <p>Il volume su Railway è di 500 MB e ne restavano circa 370 liberi: un account che carica senza sosta - file
 * {@code .FIT}, lotti di allenamenti dal telefono, sedute avviate e chiuse - lo riempie, e un PostgreSQL con il disco
 * pieno non scrive più niente, nemmeno l'accesso degli altri. Il volume si allarga, ma il codice deve <b>degradare</b>
 * invece di morire: sopra l'{@value #FULL_FROM_PERCENT}% le scritture che fanno crescere i dati si rifiutano con
 * {@value #FULL} («Lo spazio per i dati è quasi pieno: riprova più tardi»), e l'accesso, le letture e i salvataggi
 * piccoli - una serie spuntata, il peso, il profilo - continuano.
 *
 * <p>La misura è {@code pg_database_size}, letta al più una volta al minuto e tenuta in memoria: una richiesta non paga
 * una query in più, e un minuto di ritardo su un disco che si riempie in ore non cambia niente. La legge anche un giro
 * ogni minuto, così la riga del registro c'è anche quando nessuno scrive: una riga {@code WARN} all'ora finché si sta
 * sopra, non una per richiesta. Una lettura che non riesce lascia la misura di prima: con il database irraggiungibile
 * le scritture falliscono comunque, e questo non deve essere un secondo motivo per un 500.
 */
@Component
public class DiskSpace {

    private static final Logger log = LoggerFactory.getLogger(DiskSpace.class);

    /** La frase del rifiuto, una per tutte le superfici. */
    public static final String FULL = "storage.full";

    /**
     * Da quanto pieno si rifiuta. L'85% di 500 MB lascia 75 MB: il WAL, che {@code pg_database_size} non conta, il
     * vacuum, e le scritture piccole che restano aperte, per qualche giorno di uso normale mentre il volume si allarga.
     */
    static final int FULL_FROM_PERCENT = 85;

    /** Ogni quanto si rilegge la misura. */
    static final Duration READ_EVERY = Duration.ofMinutes(1);

    /** Ogni quanto si ripete la riga nel registro, finché si sta sopra. */
    static final Duration WARN_EVERY = Duration.ofHours(1);

    /** Una misura e quando è stata presa, in nanosecondi dell'orologio della classe. */
    private record Reading(long bytes, long at, boolean full) {
    }

    private final DatabaseSizeRepository sizes;
    private final long volumeBytes;
    private final LongSupplier nanos;
    private volatile Reading last;
    private long warnedAt;
    private boolean warned;

    @Autowired
    public DiskSpace(DatabaseSizeRepository sizes, @Value("${app.db.volume-bytes:524288000}") long volumeBytes) {
        this(sizes, volumeBytes, System::nanoTime);
    }

    /** Con l'orologio in mano alla prova. */
    DiskSpace(DatabaseSizeRepository sizes, long volumeBytes, LongSupplier nanos) {
        this.sizes = sizes;
        this.volumeBytes = volumeBytes;
        this.nanos = nanos;
    }

    /**
     * Se le scritture che fanno crescere i dati vanno rifiutate adesso. Un volume non detto (zero o meno) non blocca
     * niente.
     */
    public boolean almostFull() {
        Reading reading = last;
        if (reading == null || nanos.getAsLong() - reading.at() >= READ_EVERY.toNanos()) {
            reading = read();
        }
        return reading.full();
    }

    /** Il giro di ogni minuto: la misura fresca, e la riga del registro anche senza scritture. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void refresh() {
        read();
    }

    /**
     * Un lucchetto e non {@code synchronized}: un thread virtuale fermo su un monitor blocca il suo portante
     * ({@code TheBudgetLockDoesNotPinTest}).
     */
    private final java.util.concurrent.locks.ReentrantLock reading = new java.util.concurrent.locks.ReentrantLock();

    private Reading read() {
        reading.lock();
        try {
            return readHeld();
        } finally {
            reading.unlock();
        }
    }

    private Reading readHeld() {
        long now = nanos.getAsLong();
        Reading previous = last;
        // Chi aspettava il lucchetto trova la misura appena presa da un altro: una query sola per minuto.
        if (previous != null && now - previous.at() < READ_EVERY.toNanos() / 2) {
            return previous;
        }
        long bytes;
        try {
            bytes = sizes.bytes();
        } catch (DataAccessException unreachable) {
            log.warn("Database size not read: {}", unreachable.getClass().getSimpleName());
            Reading kept = previous == null ? new Reading(0, now, false)
                    : new Reading(previous.bytes(), now, previous.full());
            last = kept;
            return kept;
        }
        boolean full = volumeBytes > 0 && bytes * 100 >= volumeBytes * FULL_FROM_PERCENT;
        if (full && (!warned || now - warnedAt >= WARN_EVERY.toNanos())) {
            log.warn("Database almost full: {} MB of a {} MB volume, writes that grow the data are refused",
                    bytes / (1024 * 1024), volumeBytes / (1024 * 1024));
            warned = true;
            warnedAt = now;
        } else if (!full) {
            warned = false;
        }
        Reading reading = new Reading(bytes, now, full);
        last = reading;
        return reading;
    }
}
