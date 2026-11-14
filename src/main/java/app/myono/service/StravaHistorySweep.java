package app.myono.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import app.myono.repository.ActivitySourceRepository;

/**
 * Cancella gli allenamenti importati da Strava, all'avvio (Luca, 13/11, alla domanda su cosa fare degli allenamenti
 * importati prima del 19/10: «Cancelliamoli»; docs/DECISIONI.md 2026-11-13 (26)). Il 19/10 erano rimasti apposta, come
 * storia degli atleti; ora se ne vanno, con i giri e i grafici, e una seduta che chiudevano torna da fare. È la strada di
 * ogni fonte tolta ({@link ActivityService#deleteAllFromSource}), la stessa del consenso ritirato: uno che anche un'altra
 * fonte ha visto resta, ricostruito da quella, con i grafici e i giri che aveva (Luca: lasciarli). Uno in cui un {@code .FIT}
 * o una seduta dell'app erano stati fusi prima della V88 (21/09) ha una sola osservazione, quella di Strava, e se ne va
 * intero: deciso così, sapendolo (<i>«Cancella anche quelli»</i>).
 *
 * <p>Gira a ogni avvio, ma dopo il primo non trova niente. Prima che la versione nuova riceva traffico: Spring dichiara
 * l'applicazione pronta dopo gli ascoltatori di {@code ApplicationReadyEvent}. Niente qui ferma l'avvio: un atleta che non
 * riesce si scrive e si riprova al prossimo. **È una classe di passaggio**: con il deploy successivo, letto nel registro
 * che non resta niente, se ne va insieme alla targhetta «Strava» (docs/lavoro/DA-FARE.md §93).
 */
@Component
public class StravaHistorySweep {

    private static final Logger log = LoggerFactory.getLogger(StravaHistorySweep.class);
    static final String STRAVA = "STRAVA";

    private final ActivitySourceRepository sources;
    private final ActivityService activities;

    public StravaHistorySweep(ActivitySourceRepository sources, ActivityService activities) {
        this.sources = sources;
        this.activities = activities;
    }

    /** Toglie quello che resta di Strava a ogni atleta che ne ha; il conto va nel registro. */
    @EventListener(ApplicationReadyEvent.class)
    public void sweep() {
        List<UUID> athletes;
        try {
            athletes = sources.athletesWith(STRAVA);
        } catch (RuntimeException e) {
            // Nemmeno la ricerca ferma l'avvio: si riprova al prossimo.
            log.warn("Strava history sweep could not start: {}", e.getClass().getSimpleName());
            return;
        }
        if (athletes.isEmpty()) {
            log.info("Strava history sweep: nothing left");
            return;
        }
        long removed = 0;
        int failed = 0;
        for (UUID athlete : athletes) {
            try {
                removed += activities.deleteAllFromSource(athlete, STRAVA);
            } catch (RuntimeException e) {
                failed++;
                log.warn("Strava history sweep failed for user {}: {}", athlete, e.getClass().getSimpleName());
            }
        }
        log.info("Strava history sweep: {} athlete(s), {} observation(s) removed, {} failed", athletes.size(), removed,
                failed);
    }
}
