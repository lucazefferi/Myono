package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import app.myono.repository.MacroCycleRepository;
import app.myono.util.SlicedPurge;

/**
 * <b>La finestra mobile dei piani di schede, di notte</b> (DA-FARE §37 L4, decisione 6 dell'08/10: «le successive
 * aggiunte all'apertura dell'app e di notte, a fette, senza modello»).
 *
 * <p>Ogni notte allunga i piani di schede in corso scritti fino a meno di tre settimane davanti
 * ({@link PlanCalendar#TOP_UP_BELOW_DAYS}): li legge a fette in ordine di id, e ogni piano e' una transazione sua
 * ({@link SchedulePlanService#topUp}, sotto il lucchetto della riga, lo stesso dell'apertura della home). Un errore su un
 * piano si scrive nel registro e si passa al prossimo, come le altre notti; il lavoro si ferma al budget di tempo dei
 * lavori notturni ({@link SlicedPurge#BUDGET}), e la notte dopo riprende. Niente modello: costo zero.
 *
 * <p>Il giorno di riferimento della query e' quello di Roma, il fuso del lavoro; quello di ogni atleta lo rilegge
 * {@code topUp}, che decide per lui. Va bene anche per un atleta all'estero (22/11): alle 3:10 di Roma nessun fuso del mondo e'
 * gia' al giorno dopo, quindi la data di Roma e' la piu' avanti e i piani che sceglie comprendono quelli di tutti. Spostato
 * di sera non sarebbe piu' cosi' ({@code TheNightWindowSeesEveryZoneTest}).
 */
@Component
public class SchedulePlanWindow {

    private static final Logger log = LoggerFactory.getLogger(SchedulePlanWindow.class);

    /** Quanti piani per fetta. */
    static final int SLICE = 500;

    private final MacroCycleRepository plans;
    private final SchedulePlanService schedulePlans;
    /** Il fuso del lavoro, come i suoi {@code @Scheduled}. */
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    public SchedulePlanWindow(MacroCycleRepository plans, SchedulePlanService schedulePlans) {
        this.plans = plans;
        this.schedulePlans = schedulePlans;
    }

    /** Ogni notte alle 03:10, prima dei lavori che leggono la settimana. */
    @Scheduled(cron = "${app.plan.window-cron:0 10 3 * * *}", zone = "Europe/Rome")
    public void topUpTheWindows() {
        Instant stopAt = Instant.now().plus(SlicedPurge.BUDGET);
        LocalDate horizon = LocalDate.now(ROME).plusDays(PlanCalendar.TOP_UP_BELOW_DAYS);
        // Il piu' piccolo per PostgreSQL, che confronta gli uuid byte per byte senza segno: non quello di Java.
        UUID after = new UUID(0L, 0L);
        int plansSeen = 0;
        int written = 0;
        while (Instant.now().isBefore(stopAt)) {
            List<MacroCycleRepository.DueWindow> slice = plans.dueForTheWindow(horizon, after,
                    PageRequest.of(0, SLICE));
            if (slice.isEmpty()) {
                break;
            }
            for (MacroCycleRepository.DueWindow due : slice) {
                plansSeen++;
                try {
                    written += schedulePlans.topUp(due.getUserId(), due.getId());
                } catch (RuntimeException failed) {
                    // Un piano che non si allunga non ferma gli altri; domani si riprova.
                    log.warn("Schedule plan window failed for plan {}: {}", due.getId(), failed.toString());
                }
                after = due.getId();
            }
            if (slice.size() < SLICE) {
                break;
            }
        }
        if (plansSeen > 0) {
            log.info("Schedule plan windows: {} plan(s) looked at, {} session(s) written", plansSeen, written);
        }
    }
}
