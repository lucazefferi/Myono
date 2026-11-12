package app.myono.controller;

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
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteNow;
import app.myono.dto.TextLimits;
import app.myono.dto.WeekRequest;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AdaptedWeekService;
import app.myono.service.WeekAvailabilityService;
import app.myono.service.WeekRearrangementService;
import app.myono.service.WeekRequestReader;

/**
 * «Ripianifica la settimana» in Attività programmate (Luca, 30/10: <i>«un box di testo in attività programmate in cui utente
 * scrive perché e come vuole ripianificare la settimana e app lo fa con anteprima cambio attività con frecce»</i>).
 *
 * <p>Due passi, tutti e due con un ritorno alla pagina ({@code /planned?ripianifica}, il foglio aperto): le parole si leggono
 * una volta ({@link WeekRequestReader}, il modello) in un elenco chiuso, che torna alla pagina in flash e diventa l'anteprima
 * con le frecce; «Applica» rimanda lo stesso elenco nei campi nascosti, e il server ricalcola tutto da lì - senza il modello,
 * e solo se l'anteprima è ancora quella vista. Un elenco nei campi lo scrive il mittente, e per questo ogni data si ricontrolla
 * dentro la settimana e ogni seduta si legge con l'atleta nella query: al più ripianifica la sua settimana in un altro modo.
 *
 * <p><b>E il passo 2 di «Sistema la settimana»</b> (31/10, F4 di DA-FARE §49). Luca: <i>«L'idea è che il piano crei lo scheletro
 * a lungo termine e ogni settimana l'utente in base ai suoi impegni e disponibilità [...] faccia smistare gli allenamenti nel
 * modo più efficace possibile»</i>, e ai mock: <i>«C'è già la schermata con le frecce [...] riutilizza quella»</i>,
 * <i>«riorganizza la settimana lascialo in quanto serve per le variazioni impreviste durante la settimana»</i>. Il passo 1 sono
 * gli orari della settimana con «Qualcosa da dire?»; «Mostra la settimana» legge le parole come qui (o nessuna) e porta alla
 * pagina {@code /settimana}, con la stessa anteprima e lo stesso «Applica» ({@code da=settimana}), che alla fine conferma anche
 * la settimana degli orari: un sì solo, dove prima erano «Conferma e riformula» e «Va bene così».
 */
@Controller
public class WeekRequestController {

    private final WeekRequestReader reader;
    private final WeekRearrangementService rearrangement;
    private final AdaptedWeekService adaptedWeeks;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final WeekAvailabilityService weeks;

    public WeekRequestController(WeekRequestReader reader, WeekRearrangementService rearrangement,
            AdaptedWeekService adaptedWeeks, CurrentUserProvider currentUser, CurrentAthlete athlete,
            WeekAvailabilityService weeks) {
        this.reader = reader;
        this.rearrangement = rearrangement;
        this.adaptedWeeks = adaptedWeeks;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.weeks = weeks;
    }

    /** Il valore di {@code da} che dice «da Sistema la settimana»: i ritorni vanno a {@code /settimana}, non al foglio. */
    static final String FROM_THE_SETUP = "settimana";

    /** Nessuna richiesta: la settimana com'è negli orari, senza parole da leggere. */
    static final WeekRequest NOTHING_ASKED = new WeekRequest(Set.of(), Map.of(), Map.of(), null);

    /** «Due nello stesso giorno», alla domanda dell'anteprima (02/11). */
    static final String DOUBLES_YES = "doppie-si";

    /** «Lascia saltare», alla stessa domanda. */
    static final String DOUBLES_NO = "doppie-no";

    /** «Sì, di fila», alla domanda di «Quando approvo io» sulle due attività uguali di fila (05/11). */
    static final String ALIKE_YES = "difila-si";

    /** «Lascia saltare», alla stessa domanda. */
    static final String ALIKE_NO = "difila-no";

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
        if (words.isEmpty()) {
            // Senza parole la settimana è quella degli orari (Luca, 02/11: «Il campo di selezione dei giorni e delle ore
            // disponibili deve sempre essere prioritario»): niente da leggere, e niente chiamata al modello.
            redirect.addFlashAttribute("replanRequest", NOTHING_ASKED);
            return back(settimana);
        }
        readInto(userId, now, mondayFor(now.today(), settimana), words, redirect);
        return back(settimana);
    }

    /** Le parole lette una volta, in flash: l'elenco chiuso, o la chiave di cosa non va. */
    private void readInto(UUID userId, AthleteNow now, LocalDate monday, String words, RedirectAttributes redirect) {
        WeekRearrangementService.ForTheWeek week = rearrangement.forTheWeek(userId, monday);
        WeekRequestReader.Read read = reader.read(userId, now.today(), week.firstDay(), monday,
                WeekRequestReader.slotsOf(week), WeekRequestReader.testsOf(week), words);
        if (read.failed()) {
            redirect.addFlashAttribute("replanError", read.errorKey());
        } else {
            redirect.addFlashAttribute("replanRequest", read.request());
        }
    }

    /**
     * «Mostra la settimana», il passo 1 di «Sistema la settimana» (F4): le parole di «Qualcosa da dire?», lette come in
     * «Riorganizza»; senza parole niente da leggere, e niente chiamata al modello - la settimana è quella degli orari. Si va al
     * passo 2, con la richiesta in flash.
     */
    @PostMapping("/settimana/mostra")
    public String show(@RequestParam(required = false) String testo, @RequestParam(required = false) Integer settimana,
            RedirectAttributes redirect) {
        AthleteNow now = athlete.now();
        String words = testo == null ? "" : testo.strip();
        redirect.addFlashAttribute("replanText", words.length() > TextLimits.WEEK_REQUEST
                ? words.substring(0, TextLimits.WEEK_REQUEST) : words);
        if (words.length() > TextLimits.WEEK_REQUEST) {
            redirect.addFlashAttribute("replanError", "replan.error.long");
        } else if (words.isEmpty()) {
            redirect.addFlashAttribute("replanRequest", NOTHING_ASKED);
        } else {
            readInto(currentUser.get().id(), now, mondayFor(now.today(), settimana), words, redirect);
        }
        return toTheSetup(settimana);
    }

    /**
     * Il passo 2 di «Sistema la settimana»: la settimana degli orari con quello che l'atleta ha detto, nelle due file con le
     * frecce, e «Conferma la settimana». Si calcola a ogni apertura dalla richiesta in flash, o da nessuna (ricaricando, o
     * arrivando senza il passo 1): il modello non si richiama.
     */
    @GetMapping("/settimana")
    public String setup(@RequestParam(required = false) Integer settimana, Model model, Locale locale) {
        UUID userId = currentUser.get().id();
        LocalDate monday = mondayFor(athlete.now().today(), settimana);
        WeekRequest request = model.getAttribute("replanRequest") instanceof WeekRequest asked ? asked : NOTHING_ASKED;
        model.addAttribute("replanRequest", request);
        model.addAttribute("setupMonday", monday);
        model.addAttribute("setupNext", isNext(settimana));
        if (!model.containsAttribute("replanError")) {
            model.addAttribute("anteprima", adaptedWeeks.ofRequest(userId, monday, request, locale).orElse(null));
        }
        return "training/week-setup";
    }

    private static String toTheSetup(Integer settimana) {
        return isNext(settimana) ? "redirect:/settimana?settimana=1" : "redirect:/settimana";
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
            @RequestParam(required = false) String doppie, @RequestParam(required = false) String difila,
            @RequestParam(required = false) List<String> test, @RequestParam(required = false) List<String> senza,
            @RequestParam(required = false) String da, @RequestParam(required = false) String nulla,
            Locale locale, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = mondayFor(today, settimana);
        boolean fromTheSetup = FROM_THE_SETUP.equals(da);
        if (fromTheSetup && "1".equals(nulla)) {
            // La settimana degli orari va già bene: niente da spostare, si conferma e basta.
            weeks.confirm(userId, today, monday);
            redirect.addFlashAttribute("successKey", "setup.done");
            return isNext(settimana) ? "redirect:/planned?settimana=1" : "redirect:/planned";
        }
        Boolean moveThem = "sposta".equals(risposta) ? Boolean.TRUE
                : "lascia".equals(risposta) || "lascia".equals(amano) ? Boolean.FALSE : null;
        // La domanda sulle due sedute nello stesso giorno (Luca, 02/11): i bottoni mandano risposta, e la scelta viaggia poi nel
        // campo nascosto doppie fino ad «Applica».
        Boolean together = DOUBLES_YES.equals(risposta) || "si".equals(doppie) ? Boolean.TRUE
                : DOUBLES_NO.equals(risposta) || "no".equals(doppie) ? Boolean.FALSE : null;
        // E la domanda di «Quando approvo io» sulle due attività uguali di fila (05/11), allo stesso modo: risposta, poi il campo
        // nascosto difila.
        Boolean inARow = ALIKE_YES.equals(risposta) || "si".equals(difila) ? Boolean.TRUE
                : ALIKE_NO.equals(risposta) || "no".equals(difila) ? Boolean.FALSE : null;
        WeekRequest request = requestOf(monday, cannot, sposta, minuti, test, senza).answering(moveThem).doubling(together)
                .allowingAlike(inARow);
        String words = testo == null ? "" : testo;
        if (DOUBLES_YES.equals(risposta) || DOUBLES_NO.equals(risposta) || ALIKE_YES.equals(risposta)
                || ALIKE_NO.equals(risposta)) {
            // Niente si scrive: la settimana con la risposta si guarda prima di applicarla.
            redirect.addFlashAttribute("replanRequest", request);
            redirect.addFlashAttribute("replanText", words);
            return fromTheSetup ? toTheSetup(settimana) : back(settimana);
        }
        if ("lascia".equals(risposta)) {
            // Niente si scrive: l'anteprima di prima le spostava, e quella nuova si guarda prima di applicarla.
            redirect.addFlashAttribute("replanRequest", request);
            redirect.addFlashAttribute("replanText", words);
            return fromTheSetup ? toTheSetup(settimana) : back(settimana);
        }
        // Anche senza parole: la settimana degli orari ha i suoi passi (02/11), e l'impronta vista li ricontrolla.
        String problem = adaptedWeeks.applyRequest(userId, monday, request, visto == null ? "" : visto, soluzione, locale);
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
            return fromTheSetup ? toTheSetup(settimana) : back(settimana);
        }
        if (fromTheSetup) {
            // Un sì solo: le sedute sistemate, e la settimana degli orari confermata - la carta della domenica se ne va.
            weeks.confirm(userId, today, monday);
        }
        redirect.addFlashAttribute("successKey", fromTheSetup ? "setup.done" : "replan.done");
        return isNext(settimana) ? "redirect:/planned?settimana=1" : "redirect:/planned";
    }

    /**
     * Al foglio, con la settimana in cima: si arriva ai giorni, non al foglio, perche' si scrive guardandoli (30/10). La
     * settimana dopo torna sulla settimana dopo, che l'agenda mostra con {@code settimana=1}. E con {@code anteprima}: dopo
     * «Riorganizza» il foglio mostra sempre l'anteprima, anche quando poi si toccano i giorni (04/11).
     */
    private static String back(Integer settimana) {
        return isNext(settimana) ? "redirect:/planned?ripianifica&settimana=1&anteprima#settimana"
                : "redirect:/planned?ripianifica&anteprima#settimana";
    }

    /**
     * L'elenco dai campi nascosti, tenuto nella settimana: una data fuori, un id storto, dei minuti fuori misura si buttano.
     * Ogni seduta da mettere in un giorno arriva come «id:giorno», i minuti come «giorno:minuti», e ogni test segnato da
     * spostare come «id:giorno» (04/11). Che il test sia dell'atleta, della settimana e ancora da fare lo ricontrolla il servizio.
     * E ogni giorno senza una disciplina come «giorno:SPORT» (08/11): uno sport che non c'è non chiede niente.
     */
    static WeekRequest requestOf(LocalDate monday, List<String> cannot, List<String> moves, List<String> minutes,
            List<String> tests, List<String> off) {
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
        Map<LocalDate, Set<app.myono.model.SportType>> without = new HashMap<>();
        for (String raw : off == null ? List.<String>of() : off) {
            int colon = raw == null ? -1 : raw.indexOf(':');
            if (colon < 0) {
                continue;
            }
            LocalDate day = within(raw.substring(0, colon), monday, sunday);
            try {
                app.myono.model.SportType sport = app.myono.model.SportType.valueOf(raw.substring(colon + 1));
                if (day != null && !days.contains(day)) {
                    without.computeIfAbsent(day, d -> new HashSet<>()).add(sport);
                }
            } catch (IllegalArgumentException unknown) {
                // Uno sport che non c'è non chiede niente.
            }
        }
        return new WeekRequest(days, idsToDays(moves, monday, sunday, days), room)
                .movingTests(idsToDays(tests, monday, sunday, days)).keepingOff(without);
    }

    /** «id:giorno», uno per voce: un id storto, un giorno fuori dalla settimana o in cui non si può si buttano. */
    private static Map<UUID, LocalDate> idsToDays(List<String> raws, LocalDate monday, LocalDate sunday, Set<LocalDate> cannot) {
        Map<UUID, LocalDate> pins = new HashMap<>();
        for (String raw : raws == null ? List.<String>of() : raws) {
            int colon = raw == null ? -1 : raw.indexOf(':');
            if (colon < 0) {
                continue;
            }
            LocalDate day = within(raw.substring(colon + 1), monday, sunday);
            try {
                UUID id = UUID.fromString(raw.substring(0, colon));
                if (day != null && !cannot.contains(day)) {
                    pins.putIfAbsent(id, day);
                }
            } catch (IllegalArgumentException unreadable) {
                // Un id storto non chiede niente.
            }
        }
        return pins;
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
