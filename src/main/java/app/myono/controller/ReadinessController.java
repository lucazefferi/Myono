package app.myono.controller;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.locks.ReentrantLock;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * «Sono pronto a ricevere traffico?», per chi fa il deploy.
 *
 * <p><b>S-004.</b> Il servizio non aveva un healthcheck: Railway mandava traffico al contenitore nuovo
 * appena partiva, prima che Spring ascoltasse (un 502 a ogni deploy), e soprattutto considerava buono
 * un deploy che non si avviava affatto, spegnendo il vecchio. È quello che è successo il 23/09 con il
 * cerchio fra i bean: il sito è rimasto giù finché non è arrivata la correzione. Con questo percorso
 * come healthcheck un deploy che non risponde non passa, e il vecchio continua a servire.
 *
 * <p>Sulla porta del servizio, perché è l'unica che Railway interroga; Actuator sta sulla porta di
 * gestione e resta lì. Pronto vuol dire che l'applicazione è partita <b>e</b> il database risponde:
 * un {@code SELECT 1} con un secondo di tempo.
 *
 * <p><b>Pubblico, quindi non dice niente e costa poco.</b> Risponde «ok» o «unavailable», mai il
 * motivo: un errore del database in una pagina pubblica è un'informazione per chi attacca. E la
 * risposta si ricorda per un secondo, così chiunque lo chiami in un ciclo arriva al database al più
 * una volta al secondo, non una volta per richiesta.
 *
 * <p><b>E la domanda la fa uno solo, senza fermare gli altri</b> (scan S-098). Era un metodo
 * {@code synchronized} con la query dentro: su JDK 21 un thread virtuale che aspetta un monitor
 * blocca il suo thread portante, e con il database lento bastavano sei chiamate anonime per fermare
 * ogni altra richiesta per secondi. Ora chi arriva mentre la domanda è in corso riceve l'ultima
 * risposta, e l'istante della risposta si segna quando la risposta c'è, non prima.
 */
@RestController
public class ReadinessController {

    private static final Logger log = LoggerFactory.getLogger(ReadinessController.class);

    /** Quanto vale una risposta: oltre, si richiede al database. */
    static final Duration REMEMBERED_FOR = Duration.ofSeconds(1);

    private final JdbcTemplate jdbc;
    private final Clock clock;

    /** Held only by the one caller asking the database; everybody else takes the last answer. */
    private final ReentrantLock asking = new ReentrantLock();

    private volatile Instant checkedAt = Instant.EPOCH;
    private volatile boolean ready;

    @Autowired
    public ReadinessController(DataSource dataSource) {
        this(dataSource, Clock.systemUTC());
    }

    ReadinessController(DataSource dataSource, Clock clock) {
        this.jdbc = new JdbcTemplate(dataSource);
        // Un secondo: un database che ci mette di più non è pronto, e Railway riprova da solo.
        this.jdbc.setQueryTimeout(1);
        this.clock = clock;
    }

    @GetMapping(value = "/healthz", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> ready() {
        boolean answer = isReady();
        return ResponseEntity.status(answer ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(answer ? "ok" : "unavailable");
    }

    /**
     * Il risultato dell'ultimo secondo, o una domanda nuova al database - fatta da un chiamante solo.
     *
     * <p>{@code tryLock} e non {@code lock}: chi non ottiene il permesso non aspetta, risponde con
     * l'ultimo esito. Un controllo di salute che fa la fila dietro a un database lento è un controllo
     * che moltiplica il rallentamento invece di dirlo.
     */
    private boolean isReady() {
        if (clock.instant().isBefore(checkedAt.plus(REMEMBERED_FOR)) || !asking.tryLock()) {
            return ready;
        }
        try {
            ready = databaseAnswers();
            checkedAt = clock.instant();
            return ready;
        } finally {
            asking.unlock();
        }
    }

    private boolean databaseAnswers() {
        try {
            Integer one = jdbc.queryForObject("SELECT 1", Integer.class);
            return one != null && one == 1;
        } catch (RuntimeException e) {
            // Il motivo va nel log, dove lo legge l'operatore; alla pagina basta «no».
            log.warn("Readiness check failed: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
