package app.hybrx.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.TextLimits;
import app.hybrx.dto.WeekRequest;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AdaptedWeekService;
import app.hybrx.service.WeekRearrangementService;
import app.hybrx.service.WeekRequestReader;

/**
 * «Ripianifica la settimana» in Attività programmate (Luca, 30/10: <i>«un box di testo in attività programmate in cui utente
 * scrive perché e come vuole ripianificare la settimana e app lo fa con anteprima cambio attività con frecce»</i>).
 *
 * <p>Due passi, tutti e due con un ritorno alla pagina ({@code /planned?ripianifica}, il foglio aperto): le parole si leggono
 * una volta ({@link WeekRequestReader}, il modello) in un elenco chiuso, che torna alla pagina in flash e diventa l'anteprima
 * con le frecce; «Applica» rimanda lo stesso elenco nei campi nascosti, e il server ricalcola tutto da lì - senza il modello,
 * e solo se l'anteprima è ancora quella vista. Un elenco nei campi lo scrive il mittente, e per questo ogni data si ricontrolla
 * dentro la settimana e ogni seduta si legge con l'atleta nella query: al più ripianifica la sua settimana in un altro modo.
 */
@Controller
public class WeekRequestController {

    private final WeekRequestReader reader;
    private final WeekRearrangementService rearrangement;
    private final AdaptedWeekService adaptedWeeks;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public WeekRequestController(WeekRequestReader reader, WeekRearrangementService rearrangement,
            AdaptedWeekService adaptedWeeks, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.reader = reader;
        this.rearrangement = rearrangement;
        this.adaptedWeeks = adaptedWeeks;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /** Il lunedì della settimana di oggi. */
    static LocalDate mondayOf(LocalDate today) {
        return today.with(DayOfWeek.MONDAY);
    }

    /**
     * Il lunedì della settimana che si ripianifica: questa, o con {@code settimana} 1 la prossima (Luca, 30/10: «ripianifica
     * anche settimana dopo»). Il numero lo scrive il mittente: un altro valore è questa settimana.
     */
    static LocalDate mondayFor(LocalDate today, Integer settimana) {
        return mondayOf(today).plusWeeks(isNext(settimana) ? 1 : 0);
    }

    static boolean isNext(Integer settimana) {
        return settimana != null && settimana == 1;
    }

    /** Le parole: lette una volta, e la pagina torna con l'anteprima o con la frase di cosa non va. */
    @PostMapping("/planned/ripianifica")
    public String read(@RequestParam(required = false) String testo, @RequestParam(required = false) Integer settimana,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        String words = testo == null ? "" : testo.strip();
        redirect.addFlashAttribute("replanText", words.length() > TextLimits.WEEK_REQUEST
                ? words.substring(0, TextLimits.WEEK_REQUEST) : words);
        if (words.length() > TextLimits.WEEK_REQUEST) {
            redirect.addFlashAttribute("replanError", "replan.error.long");
            return back(settimana);
        }
        LocalDate monday = mondayFor(now.today(), settimana);
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheWeek(userId, monday);
        WeekRequestReader.Read read = reader.read(userId, now.today(), week.firstDay(), monday,
                WeekRequestReader.slotsOf(week), words);
        if (read.failed()) {
            redirect.addFlashAttribute("replanError", read.errorKey());
        } else {
            redirect.addFlashAttribute("replanRequest", read.request());
        }
        return back(settimana);
    }

    /**
     * «Applica»: la stessa richiesta, ricalcolata, applicata solo se l'anteprima è ancora quella vista.
     *
     * <p>Quando tocca sedute spostate a mano, la prima volta non scrive niente e il foglio chiede (Luca, 30/10: «hai spostato
     * manualmente delle sedute, vuoi spostarle o preferisci lasciarle così?»). I due bottoni mandano {@code risposta}:
     * «Spostale» applica quello che si è visto; «Lasciale così» torna all'anteprima ricalcolata con quelle sedute ferme, e la
     * scelta viaggia nel campo nascosto {@code amano} fino all'«Applica» dopo, che allora scrive.
     */
    @PostMapping("/planned/ripianifica/applica")
    public String apply(@RequestParam(required = false) List<String> cannot,
            @RequestParam(required = false) List<String> sposta, @RequestParam(required = false) List<String> minuti,
            @RequestParam(required = false) String visto, @RequestParam(required = false) String soluzione,
            @RequestParam(required = false) String testo, @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String risposta, @RequestParam(required = false) String amano,
            Locale locale, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate monday = mondayFor(athlete.now().today(), settimana);
        Boolean moveThem = "sposta".equals(risposta) ? Boolean.TRUE
                : "lascia".equals(risposta) || "lascia".equals(amano) ? Boolean.FALSE : null;
        WeekRequest request = requestOf(monday, cannot, sposta, minuti).answering(moveThem);
        String words = testo == null ? "" : testo;
        if ("lascia".equals(risposta) && request.asksAnything()) {
            // Niente si scrive: l'anteprima di prima le spostava, e quella nuova si guarda prima di applicarla.
            redirect.addFlashAttribute("replanRequest", request);
            redirect.addFlashAttribute("replanText", words);
            return back(settimana);
        }
        String problem = request.asksAnything()
                ? adaptedWeeks.applyRequest(userId, monday, request, visto == null ? "" : visto, soluzione, locale)
                : "replan.error.changed";
        if (problem != null) {
            boolean asks = AdaptedWeekService.HAND_MOVED.equals(problem);
            redirect.addFlashAttribute(asks ? "replanAskHand" : "replanError", asks ? Boolean.TRUE : problem);
            if (asks && soluzione != null) {
                // La stessa anteprima torna con la domanda: la soluzione di «Il piano non torna» scelta prima resta scelta, o
                // «Spostale» applicherebbe la prima.
                redirect.addFlashAttribute("conflictChoice", soluzione);
            }
            redirect.addFlashAttribute("replanRequest", request);
            redirect.addFlashAttribute("replanText", words);
            return back(settimana);
        }
        redirect.addFlashAttribute("successKey", "replan.done");
        return isNext(settimana) ? "redirect:/planned?settimana=1" : "redirect:/planned";
    }

    /**
     * Al foglio, con la settimana in cima: si arriva ai giorni, non al foglio, perche' si scrive guardandoli (30/10). La
     * settimana dopo torna sulla settimana dopo, che l'agenda mostra con {@code settimana=1}.
     */
    private static String back(Integer settimana) {
        return isNext(settimana) ? "redirect:/planned?ripianifica&settimana=1#settimana"
                : "redirect:/planned?ripianifica#settimana";
    }

    /**
     * L'elenco dai campi nascosti, tenuto nella settimana: una data fuori, un id storto, dei minuti fuori misura si buttano.
     * Ogni seduta da mettere in un giorno arriva come «id:giorno», i minuti come «giorno:minuti».
     */
    static WeekRequest requestOf(LocalDate monday, List<String> cannot, List<String> moves, List<String> minutes) {
        LocalDate sunday = monday.plusDays(6);
        Set<LocalDate> days = new HashSet<>();
        for (String raw : cannot == null ? List.<String>of() : cannot) {
            LocalDate day = within(raw, monday, sunday);
            if (day != null) {
                days.add(day);
            }
        }
        Map<LocalDate, Integer> room = new HashMap<>();
        for (String raw : minutes == null ? List.<String>of() : minutes) {
            int colon = raw == null ? -1 : raw.indexOf(':');
            if (colon < 0) {
                continue;
            }
            LocalDate day = within(raw.substring(0, colon), monday, sunday);
            try {
                int value = Integer.parseInt(raw.substring(colon + 1));
                if (day != null && value >= WeekRequest.LEAST_MINUTES && value <= WeekRequest.MOST_MINUTES) {
                    room.put(day, value);
                }
            } catch (NumberFormatException unreadable) {
                // Un numero storto non chiede niente.
            }
        }
        Map<UUID, LocalDate> pins = new HashMap<>();
        for (String raw : moves == null ? List.<String>of() : moves) {
            int colon = raw == null ? -1 : raw.indexOf(':');
            if (colon < 0) {
                continue;
            }
            LocalDate day = within(raw.substring(colon + 1), monday, sunday);
            try {
                UUID id = UUID.fromString(raw.substring(0, colon));
                if (day != null && !days.contains(day)) {
                    pins.putIfAbsent(id, day);
                }
            } catch (IllegalArgumentException unreadable) {
                // Un id storto non chiede niente.
            }
        }
        return new WeekRequest(days, pins, room);
    }

    private static LocalDate within(String iso, LocalDate monday, LocalDate sunday) {
        try {
            LocalDate day = iso == null ? null : LocalDate.parse(iso);
            return day == null || day.isBefore(monday) || day.isAfter(sunday) ? null : day;
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }
}
