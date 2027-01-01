package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.repository.PlanNudgeRepository;

/**
 * L'avviso grande «Imposta il tuo piano» in cima alla home: quando si vede, e il tocco che lo spegne.
 *
 * <p><b>Chiesto così</b> (Luca, 02/11): <i>«un avviso grosso in home page a tutti i nuovi iscritti o comunque a chiunque
 * sia iscritto all'applicazione e non abbia messo un piano di allenamento [...] Una volta toccato questo messaggio, rimanda
 * direttamente all'editor del piano di allenamento e quando l'utente lo tocca sparisce, anche se l'utente non crea un piano
 * di allenamento. Se l'utente continua a non aver creato il piano di allenamento, dopo 7 giorni esatti da quando lui l'ha
 * toccato, glielo fai riapparire.»</i>
 *
 * <p>Una classe sua perché nessuna ha questa responsabilità: i piani sono di {@link PlanBookService}, gli avvisi piccoli
 * della pila in cima sono del controller della home, e questo è una carta della sola home con uno stato suo sul server.
 * Niente qui chiama il modello.
 */
@Service
public class PlanNudge {

    /**
     * Dopo quanto torna la carta toccata, se il piano non c'è ancora: sette giorni esatti, cioè 168 ore dall'istante del
     * tocco (al minuto, come {@link AthleteNow}), non «da lunedì prossimo» né sette giorni di calendario.
     */
    public static final Duration COMES_BACK_AFTER = Duration.ofDays(7);

    private final PlanNudgeRepository nudges;

    public PlanNudge(PlanNudgeRepository nudges) {
        this.nudges = nudges;
    }

    /**
     * La regola, senza database: si vede a chi non ha un piano (aperto, o di sedute scritte a mano ancora davanti: lo dice
     * {@link PlanNudgeRepository#of}), se non l'ha mai toccata o se dal tocco sono passati {@link #COMES_BACK_AFTER}. Con un
     * piano non si vede mai, toccata o no.
     */
    static boolean shows(boolean hasPlan, Instant tappedAt, Instant now) {
        if (hasPlan) {
            return false;
        }
        return tappedAt == null || !now.isBefore(tappedAt.plus(COMES_BACK_AFTER));
    }

    /**
     * Se la home di questo atleta disegna la carta, adesso. Una query (la riga dell'account e un {@code EXISTS} sui piani e
     * uno sulle sedute scritte a mano);
     * un account che non c'è non la vede.
     */
    public Ask asksFor(UUID userId, AthleteNow now) {
        if (userId == null) {
            return Ask.NOTHING;
        }
        return nudges.of(userId, now.today())
                .filter(seen -> shows(seen.hasPlan(), seen.tappedAt(), now.moment().toInstant()))
                .map(seen -> new Ask(true, seen.finished(), seen.weeks())).orElse(Ask.NOTHING);
    }

    /**
     * What the card of the home asks: a first plan, or the new cards after the weeks of a plan (01/01, Davide: «Ogni 12 settimane
     * le schede vanno rifatte anche in base ai progressi dell'utente»).
     *
     * @param finished the plan just finished, or null
     */
    public record Ask(boolean shown, UUID finished, int weeks) {

        public static final Ask NOTHING = new Ask(false, null, 0);
        public static final Ask A_PLAN = new Ask(true, null, 0);
    }

    /** Whether the athlete has a plan open, or sessions written by hand still ahead: the first Home's guide stops there (28/12). */
    public boolean hasAPlan(UUID userId, AthleteNow now) {
        return nudges.of(userId, now.today()).map(PlanNudgeRepository.Seen::hasPlan).orElse(false);
    }

    /** Il tocco sulla carta: la spegne per {@link #COMES_BACK_AFTER}, che il piano venga creato o no. */
    public void tapped(UUID userId, AthleteNow now) {
        if (userId == null) {
            return;
        }
        nudges.tapped(userId, now.moment().toInstant());
    }
}
