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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteNow;
import app.myono.dto.TextLimits;
import app.myono.dto.WeekRequest;
import app.myono.security.CurrentUserProvider;
import app.myono.model.DashboardBox;
import app.myono.service.AdaptedWeekService;
import app.myono.service.DashboardCommentService;
import app.myono.service.WeekAvailabilityService;
import app.myono.service.WeekRearrangementService;
import app.myono.service.WeekRequestReader;

/**
 * «Ripianifica la settimana» in Attività programmate (Luca, 30/10: <i>«un box di testo in attività programmate in cui utente
 * scrive perché e come vuole ripianificare la settimana e app lo fa con anteprima cambio attività con frecce»</i>).
 *
 * <p>Due passi, tutti e due con un ritorno alla pagina ({@code /planned?ripianifica}, il foglio aperto): le parole si leggono
 * una volta ({@link WeekRequestReader}, il modello) in un elenco chiuso, che torna alla pagina in flash e diventa l'anteprima
 * con le frecce; «Conferma» rimanda lo stesso elenco nei campi nascosti, e il server ricalcola tutto da lì - senza il modello,
 * e solo se l'anteprima è ancora quella vista. Un elenco nei campi lo scrive il mittente, e per questo ogni data si ricontrolla
 * dentro la settimana e ogni seduta si legge con l'atleta nella query: al più ripianifica la sua settimana in un altro modo.
 *
 * <p><b>E la sola strada per riorganizzare la settimana</b> (13/11, Luca: <i>«la riorganizzazione settimanale passa solo dalla
 * pagina riorganizza [...] Stile di vita e orari è una copia di riorganizza settimana: non ha più senso di esistere»</i>). Qui si
 * toccano i giorni in cui ci si allena, per quella settimana ({@link #touchDay}), e «Conferma» sistema anche la settimana che la
 * carta «Sistema la settimana» della Home chiede la domenica e il lunedì. Fino ad allora c'erano anche i due passi di «Sistema
 * la settimana» (31/10, F4 di DA-FARE §49): gli orari con «Qualcosa da dire?», poi la pagina {@code /settimana} con la stessa
 * anteprima; ne resta l'indirizzo, che porta qui.
 */
@Controller
public class WeekRequestController {

    private final WeekRequestReader reader;
    private final WeekRearrangementService rearrangement;
    private final AdaptedWeekService adaptedWeeks;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final WeekAvailabilityService weeks;
    private final DashboardCommentService advice;

    public WeekRequestController(WeekRequestReader reader, WeekRearrangementService rearrangement,
            AdaptedWeekService adaptedWeeks, CurrentUserProvider currentUser, CurrentAthlete athlete,
            WeekAvailabilityService weeks, DashboardCommentService advice) {
        this.reader = reader;
        this.rearrangement = rearrangement;
        this.adaptedWeeks = adaptedWeeks;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.weeks = weeks;
        this.advice = advice;
    }

    /** Nessuna richiesta: la settimana com'è nei suoi giorni, senza parole da leggere. */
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

    /**
     * Le parole: lette una volta, e la pagina torna con l'anteprima o con la frase di cosa non va.
     *
     * <p>{@code prima} viene dalla seconda casella del passo 2 (Luca, 06/12: <i>«sotto un secondo box di testo per scrivere nel
     * caso il primo non andasse bene»</i>): le parole che hanno dato la proposta di adesso. Le nuove si leggono insieme a loro,
     * perché «il lungo mettilo venerdì» senza «sabato sono via» chiede un'altra settimana ({@link #together}).
     */
    @PostMapping("/planned/ripianifica")
    public String read(@RequestParam(required = false) String testo, @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String prima, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        String words = together(prima, testo);
        redirect.addFlashAttribute("replanText", words.length() > TextLimits.WEEK_REQUEST
                ? words.substring(0, TextLimits.WEEK_REQUEST) : words);
        if (words.length() > TextLimits.WEEK_REQUEST) {
            redirect.addFlashAttribute("replanError", "replan.error.long");
            return back(settimana);
        }
        if (words.isEmpty()) {
            // Senza parole la settimana è quella dei suoi giorni (Luca, 02/11: «Il campo di selezione dei giorni e delle ore
            // disponibili deve sempre essere prioritario»): niente da leggere, e niente chiamata al modello.
            redirect.addFlashAttribute("replanRequest", NOTHING_ASKED);
            return back(settimana);
        }
        readInto(userId, now, mondayFor(now.today(), settimana), words, redirect);
        return back(settimana);
    }

    /**
     * Le parole di prima e le nuove, su due righe. Una casella vuota vale le parole di prima: si chiede un'altra lettura delle
     * stesse. E se insieme passano il tetto ({@link TextLimits#WEEK_REQUEST}) restano le nuove, che sono la correzione: chi ha
     * scritto tanto la prima volta non si ferma alla seconda su «troppo lungo».
     */
    static String together(String before, String words) {
        String old = before == null ? "" : before.strip();
        String now = words == null ? "" : words.strip();
        if (old.isEmpty() || now.isEmpty()) {
            return now.isEmpty() ? old : now;
        }
        String both = old + "\n" + now;
        return both.length() > TextLimits.WEEK_REQUEST ? now : both;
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
     * Un tocco su un giorno del foglio (Luca, 04/11: <i>«Tocco, seleziona, lo ritocco, lo deseleziono»</i>): il giorno passa
     * da allenamento a riposo o al contrario, per questa settimana sola, e si torna al foglio sullo stesso giorno, con
     * l'anteprima se c'era. Il server legge lo stato di adesso ({@link WeekAvailabilityService#touch}); un giorno o una
     * settimana storti non cambiano niente, e il foglio lo dice.
     *
     * <p>Stava in «Stile di vita e orari» ({@code POST /orari/giorno}, con le ore) fino al 13/11: la riorganizzazione passa
     * solo da qui (Luca: <i>«la riorganizzazione settimanale passa solo dalla pagina riorganizza»</i>).
     */
    @PostMapping("/planned/ripianifica/giorno")
    public String touchDay(@RequestParam(required = false) String giorno, @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String anteprima, RedirectAttributes redirect) {
        LocalDate today = athlete.now().today();
        DayOfWeek day = dayOf(giorno);
        if (day == null || !weeks.touch(currentUser.get().id(), today, mondayFor(today, settimana), day)) {
            redirect.addFlashAttribute("replanError", "replan.error.day");
        }
        return toTheDays(isNext(settimana), anteprima != null, day);
    }

    /**
     * Il passo 2 di «Sistema la settimana» c'era fino al 13/11: la carta della Home, la nota in chat e questo indirizzo portano
     * al foglio «Riorganizza la settimana», con la stessa settimana.
     */
    @GetMapping("/settimana")
    public String setup(@RequestParam(required = false) Integer settimana) {
        return isNext(settimana) ? "redirect:/planned?ripianifica&settimana=1#settimana" : "redirect:/planned?ripianifica#settimana";
    }

    /** Al foglio, sui giorni, con il giorno toccato acceso e l'anteprima se c'era. */
    private static String toTheDays(boolean next, boolean shown, DayOfWeek day) {
        return "redirect:/planned?ripianifica" + (next ? "&settimana=1" : "") + (shown ? "&anteprima" : "")
                + (day == null ? "" : "&giorno=" + day.name()) + "#ripianifica-giorni";
    }

    private static DayOfWeek dayOf(String name) {
        try {
            return name == null || name.isBlank() ? null : DayOfWeek.valueOf(name.strip());
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    /**
     * «Conferma»: la stessa richiesta, ricalcolata, applicata solo se l'anteprima è ancora quella vista.
     *
     * <p>Quando tocca sedute spostate a mano, la prima volta non scrive niente e il foglio chiede (Luca, 30/10: «hai spostato
     * manualmente delle sedute, vuoi spostarle o preferisci lasciarle così?»). I due bottoni mandano {@code risposta}:
     * «Spostale» applica quello che si è visto; «Lasciale così» torna all'anteprima ricalcolata con quelle sedute ferme, e la
     * scelta viaggia nel campo nascosto {@code amano} fino al «Conferma» dopo, che allora scrive.
     */
    @PostMapping("/planned/ripianifica/applica")
    public String apply(@RequestParam(required = false) List<String> cannot,
            @RequestParam(required = false) List<String> sposta, @RequestParam(required = false) List<String> minuti,
            @RequestParam(required = false) String visto, @RequestParam(required = false) String soluzione,
            @RequestParam(required = false) String testo, @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String risposta, @RequestParam(required = false) String amano,
            @RequestParam(required = false) String doppie, @RequestParam(required = false) String difila,
            @RequestParam(required = false) List<String> test, @RequestParam(required = false) List<String> senza,
            @RequestParam(required = false) List<String> togli, @RequestParam(required = false) List<String> leggero,
            @RequestParam(required = false) String perche, @RequestParam(required = false) List<String> manca,
            Locale locale, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = mondayFor(today, settimana);
        Boolean moveThem = "sposta".equals(risposta) ? Boolean.TRUE
                : "lascia".equals(risposta) || "lascia".equals(amano) ? Boolean.FALSE : null;
        // La domanda sulle due sedute nello stesso giorno (Luca, 02/11): i bottoni mandano risposta, e la scelta viaggia poi nel
        // campo nascosto doppie fino a «Conferma».
        Boolean together = DOUBLES_YES.equals(risposta) || "si".equals(doppie) ? Boolean.TRUE
                : DOUBLES_NO.equals(risposta) || "no".equals(doppie) ? Boolean.FALSE : null;
        // E la domanda di «Quando approvo io» sulle due attività uguali di fila (05/11), allo stesso modo: risposta, poi il campo
        // nascosto difila.
        Boolean inARow = ALIKE_YES.equals(risposta) || "si".equals(difila) ? Boolean.TRUE
                : ALIKE_NO.equals(risposta) || "no".equals(difila) ? Boolean.FALSE : null;
        WeekRequest request = withTheCoachsChoices(requestOf(monday, cannot, sposta, minuti, test, senza), monday, togli,
                leggero, reader.screenedWhy(perche)).lacking(missingOf(monday, manca)).answering(moveThem)
                .doubling(together).allowingAlike(inARow);
        String words = testo == null ? "" : testo;
        if (DOUBLES_YES.equals(risposta) || DOUBLES_NO.equals(risposta) || ALIKE_YES.equals(risposta)
                || ALIKE_NO.equals(risposta)) {
            // Niente si scrive: la settimana con la risposta si guarda prima di applicarla.
            redirect.addFlashAttribute("replanRequest", request);
            redirect.addFlashAttribute("replanText", words);
            return back(settimana);
        }
        if ("lascia".equals(risposta)) {
            // Niente si scrive: l'anteprima di prima le spostava, e quella nuova si guarda prima di applicarla.
            redirect.addFlashAttribute("replanRequest", request);
            redirect.addFlashAttribute("replanText", words);
            return back(settimana);
        }
        // Anche senza parole: i giorni della settimana hanno i loro passi (02/11), e l'impronta vista li ricontrolla.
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
            return back(settimana);
        }
        // Un sì solo: le sedute sistemate, e la settimana sistemata - la carta «Sistema la settimana» della domenica e del
        // lunedì se ne va (dal 13/11 la porta qui; fino ad allora lo faceva il passo 2, /settimana).
        weeks.confirm(userId, today, monday);
        // E il consiglio in testa alla Home si riscrive alla prossima apertura (Luca, 06/12: «ho spostato le sedute, lui però il
        // consiglio ce lo ferma come avevo le sedute prima di riorganizzare [...] ogni volta che il cliente preme riorganizza, si
        // aggiorna»). Una seduta spostata da sola aspetta le 13 o le 20 (DashboardCommentService.loadDue); una settimana
        // riorganizzata no: si fa una o due volte a settimana, e il consiglio di prima parla di sedute che non ci sono più.
        advice.markStale(userId, DashboardBox.LOAD);
        redirect.addFlashAttribute("successKey", "replan.done");
        return isNext(settimana) ? "redirect:/planned?settimana=1" : "redirect:/planned";
    }

    /**
     * «Lascia così» (Luca, 06/12: <i>«un bottone "lascia così" se utente non vuole cambiare nulla»</i>; e <i>«deve essere prima
     * ancora dell'anteprima»</i>): il bottone sotto la casella finché non c'è una proposta, poi «Conferma» al suo posto. Le
     * sedute restano dove sono, niente si ricalcola e il modello non si chiama. La settimana però è sistemata, come dopo
     * «Conferma»: la carta «Sistema la settimana» della Home non la chiede più.
     */
    @PostMapping("/planned/ripianifica/lascia")
    public String keep(@RequestParam(required = false) Integer settimana, RedirectAttributes redirect) {
        LocalDate today = athlete.now().today();
        weeks.confirm(currentUser.get().id(), today, mondayFor(today, settimana));
        redirect.addFlashAttribute("successKey", "replan.kept");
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

    /**
     * Le sedute da togliere, i giorni leggeri e il perché (29/11), dai campi nascosti dell'anteprima: un id storto, un giorno
     * fuori dalla settimana o in cui non si può si buttano. Il perché torna com'era stato mostrato, alla stessa persona e nella
     * sua misura, dopo il controllo del server ({@link WeekRequestReader#screenedWhy}, chi lo chiama): l'anteprima dopo una
     * risposta lo rimostra, e «Conferma» non lo legge.
     */
    static WeekRequest withTheCoachsChoices(WeekRequest request, LocalDate monday, List<String> togli, List<String> leggero,
            String perche) {
        LocalDate sunday = monday.plusDays(6);
        Set<UUID> drops = new java.util.LinkedHashSet<>();
        for (String raw : togli == null ? List.<String>of() : togli) {
            try {
                drops.add(UUID.fromString(raw == null ? "" : raw.strip()));
            } catch (IllegalArgumentException unreadable) {
                // Un id storto non toglie niente.
            }
        }
        Set<LocalDate> easy = new java.util.LinkedHashSet<>();
        for (String raw : leggero == null ? List.<String>of() : leggero) {
            LocalDate day = within(raw, monday, sunday);
            if (day != null && !request.cannot().contains(day)) {
                easy.add(day);
            }
        }
        return request.dropping(drops, easy, perche);
    }

    /**
     * Le discipline volute senza una seduta da metterci (06/12), dal campo nascosto dell'anteprima, «giorno:SPORT»: tornano
     * all'anteprima dopo una risposta, e «Conferma» non le legge - dicono solo cosa manca. Un giorno fuori dalla settimana o uno
     * sport che non c'è si buttano.
     */
    static List<WeekRequest.Missing> missingOf(LocalDate monday, List<String> manca) {
        LocalDate sunday = monday.plusDays(6);
        List<WeekRequest.Missing> missing = new java.util.ArrayList<>();
        for (String raw : manca == null ? List.<String>of() : manca) {
            int colon = raw == null ? -1 : raw.indexOf(':');
            if (colon < 0) {
                continue;
            }
            LocalDate day = within(raw.substring(0, colon), monday, sunday);
            try {
                app.myono.model.SportType sport = app.myono.model.SportType.valueOf(raw.substring(colon + 1));
                WeekRequest.Missing one = new WeekRequest.Missing(day, sport);
                if (day != null && !missing.contains(one)) {
                    missing.add(one);
                }
            } catch (IllegalArgumentException unknown) {
                // Uno sport che non c'è non manca.
            }
        }
        return missing;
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
