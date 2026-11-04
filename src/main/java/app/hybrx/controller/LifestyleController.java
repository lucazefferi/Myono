package app.hybrx.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.EventKind;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AdaptedWeekService;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.WeekAvailabilityService;

/**
 * «Stile di vita e orari», a sette giorni (Luca, 29/10; il mock approvato lo stesso giorno, docs/lavoro/SETTIMANA-ADATTIVA.md
 * §4): la settimana in alto, un giorno si tocca e si apre il suo foglio, e «Conferma e riformula la settimana». Con le sedute
 * di un piano, sotto c'è il piano messo nei giorni, e la conferma è «Applica» o «Lascia com'è» (29/10, fase B2; i due verbi di ogni proposta dal 01/11, F5b;
 * {@link #adapt}).
 *
 * <p>Fino al 29/10 era la griglia a fasce di due ore (V126). Un foglio per giorno, scritto dal server con la pagina; senza
 * script il giorno è un collegamento a {@code ?giorno=}, e il foglio arriva aperto.
 */
@Controller
public class LifestyleController {

    private final WeekAvailabilityService weeks;
    private final AthleteEventService events;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    /** Il piano della settimana messo nei suoi giorni (29/10, fase B2). */
    private final AdaptedWeekService adaptedWeeks;

    public LifestyleController(WeekAvailabilityService weeks, AthleteEventService events, CurrentUserProvider currentUser,
            CurrentAthlete athlete, AdaptedWeekService adaptedWeeks) {
        this.adaptedWeeks = adaptedWeeks;
        this.weeks = weeks;
        this.events = events;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /**
     * @param settimana il lunedì da mostrare; senza, quello da impostare ({@link WeekAvailabilityService#weekToSet})
     * @param giorno    il giorno il cui foglio arriva aperto
     */
    @GetMapping("/orari")
    public String page(@RequestParam(required = false) String settimana, @RequestParam(required = false) String giorno,
            Model model, Locale locale) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = Optional.ofNullable(date(settimana)).filter(m -> WeekAvailabilityService.settable(m, today))
                .orElse(WeekAvailabilityService.weekToSet(today));
        AvailableWeek week = weeks.week(userId, monday);
        LocalDate thisMonday = today.with(DayOfWeek.MONDAY);
        model.addAttribute("week", week);
        model.addAttribute("weekIsNext", monday.isAfter(thisMonday));
        model.addAttribute("weekBefore", WeekAvailabilityService.settable(monday.minusWeeks(1), today) ? monday.minusWeeks(1) : null);
        model.addAttribute("weekAfter", WeekAvailabilityService.settable(monday.plusWeeks(1), today) ? monday.plusWeeks(1) : null);
        model.addAttribute("weekRaces", events.between(userId, monday, monday.plusDays(6)).stream()
                .filter(event -> event.kind() == EventKind.RACE || event.kind() == EventKind.TEST).toList());
        model.addAttribute("openDay", day(giorno) == null ? null : day(giorno).name());
        model.addAttribute("chosenDay", day(giorno) == null ? null : week.day(day(giorno)));
        model.addAttribute("minuteChoices", DayAvailability.choices());
        model.addAttribute("sportChoices", app.hybrx.model.SportType.selectable());
        // Il piano messo nei giorni degli orari, finché la settimana non è confermata: confermata, l'atleta ha già scelto.
        model.addAttribute("adapted", week.isConfirmed() ? null : adaptedWeeks.of(userId, monday, locale).orElse(null));
        // «Sistema la settimana» (31/10, F4): questa settimana o la prossima, le due che «Riorganizza» sa calcolare, passano dal
        // passo 2 (/settimana) invece che dall'anteprima qui sotto. Il numero è quello di WeekRequestController.mondayFor.
        model.addAttribute("setupWeek", monday.equals(thisMonday) ? Integer.valueOf(0)
                : monday.equals(thisMonday.plusWeeks(1)) ? Integer.valueOf(1) : null);
        return "user/lifestyle";
    }

    /**
     * Un giorno degli orari, a ogni tocco (30/10, «Gli orari a un tocco»): le ore e la disciplina. La casella sotto il
     * giorno dice «mi alleno»: tolta ({@code spunta} senza {@code allena}), il giorno è di riposo; messa senza le ore non c'è
     * ancora niente da salvare. Si torna sempre sullo stesso giorno, e un rifiuto lo dice sopra le ore.
     */
    @PostMapping("/orari/giorno")
    public String saveDay(@RequestParam String settimana, @RequestParam String giorno,
            @RequestParam(required = false) String minuti,
            @RequestParam(required = false) String sport, @RequestParam(required = false) String allena,
            @RequestParam(required = false) String spunta, @RequestParam(required = false) String da,
            @RequestParam(required = false) String tocco, @RequestParam(required = false) String anteprima,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = date(settimana);
        DayOfWeek day = day(giorno);
        // Dal foglio «Riorganizza la settimana» (02/11): i giorni e le ore stanno anche lì, e si torna lì, con l'anteprima
        // ricalcolata sugli orari appena salvati. La settimana dopo è settimana=1, come le sue pastiglie.
        boolean fromTheSheet = "ripianifica".equals(da);
        UriComponentsBuilder back = UriComponentsBuilder.fromPath(fromTheSheet ? "/planned" : "/orari");
        if (fromTheSheet) {
            back.queryParam("ripianifica", "");
            if (monday != null && monday.equals(WeekRequestController.mondayFor(today, 1))) {
                back.queryParam("settimana", 1);
            }
            // Dopo «Riorganizza» l'anteprima resta, e segue i giorni toccati (Luca, 04/11: «Dopo che ho fatto riorganizza mi
            // deve mostrare sempre l'anteprima»).
            if (anteprima != null) {
                back.queryParam("anteprima", "");
            }
        } else if (monday != null) {
            back.queryParam("settimana", monday);
        }
        if (day != null) {
            back.queryParam("giorno", day.name());
        }
        String there = "redirect:" + back.build().toUriString() + (fromTheSheet ? "#ripianifica-giorni" : "#orari-giorni");
        // Il tocco sul giorno del foglio (04/11): seleziona o deseleziona, con le ore ricordate. Il server legge lo stato di
        // adesso, non quello che la pagina credeva.
        if (tocco != null) {
            if (monday == null || day == null || !weeks.touch(userId, today, monday, day)) {
                redirect.addFlashAttribute("dayErrorKey", "availability.error.refused");
            }
            return there;
        }
        boolean rest = spunta != null && allena == null;
        if (!rest && allena != null && (minuti == null || minuti.isBlank())) {
            return there;
        }
        Optional<DayAvailability> read = day == null ? Optional.empty()
                : DayAvailability.read(day, rest ? null : minuti, sport);
        boolean saved = monday != null && read.isPresent() && weeks.saveDay(userId, today, monday, read.get());
        if (!saved) {
            redirect.addFlashAttribute("dayErrorKey", "availability.error.refused");
        }
        return there;
    }

    /**
     * «Conferma e riformula la settimana», per una settimana senza sedute di un piano (con, la conferma è {@link #adapt}): la
     * settimana com'è diventa confermata, e si torna all'agenda di quella settimana. Senza un piano non c'è niente da
     * adattare: le sedute scritte a mano restano dove l'atleta le ha messe (docs/lavoro/SETTIMANA-ADATTIVA.md §3.3), e per
     * spostarle c'è «Riorganizza la settimana». Fino al 30/10 si apriva la chat con la richiesta già scritta, e il coach
     * riorganizzava con un calcolo suo: lo stesso bottone faceva due cose (F1, docs/lavoro/DA-FARE.md §49).
     */
    @PostMapping("/orari/conferma")
    public String confirm(@RequestParam String settimana, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = date(settimana);
        Optional<AvailableWeek> confirmed = monday == null ? Optional.empty() : weeks.confirm(userId, today, monday);
        if (confirmed.isEmpty()) {
            redirect.addFlashAttribute("availabilityError", "availability.error.confirm");
            return "redirect:/orari" + (monday == null ? "" : "?settimana=" + monday);
        }
        redirect.addFlashAttribute("successKey", "availability.confirmed");
        long weeksAhead = java.time.temporal.ChronoUnit.WEEKS.between(today.with(java.time.DayOfWeek.MONDAY), monday);
        return "redirect:/planned" + (weeksAhead == 0 ? "" : "?settimana=" + weeksAhead);
    }

    /**
     * «Applica» ({@code scelta=adatta}: i cambiamenti si applicano, tutti o nessuno) o «Lascia com'è»: la
     * settimana diventa confermata. {@code visto} è l'impronta dei cambiamenti che la pagina mostrava: se la settimana è
     * cambiata nel frattempo, si torna alla pagina con la settimana com'è adesso, e niente si scrive. {@code soluzione} è la
     * scelta di «Il piano non torna», quando la pagina lo mostrava: un codice dell'elenco chiuso, che il server ricalcola.
     */
    @PostMapping("/orari/adatta")
    public String adapt(@RequestParam String settimana, @RequestParam(required = false) String scelta,
            @RequestParam(required = false) String visto, @RequestParam(required = false) String soluzione,
            Locale locale, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate monday = date(settimana);
        boolean adapt = "adatta".equals(scelta);
        String problem = monday == null ? "availability.error.confirm"
                : adaptedWeeks.confirm(userId, athlete.now().today(), monday, adapt, visto == null ? "" : visto,
                        soluzione, locale);
        if (problem != null) {
            redirect.addFlashAttribute("availabilityError", problem);
        } else {
            redirect.addFlashAttribute("successKey", adapt ? "adapted.saved.adapted" : "adapted.saved.kept");
        }
        return "redirect:/orari" + (monday == null ? "" : "?settimana=" + monday);
    }

    private static LocalDate date(String value) {
        try {
            return value == null || value.isBlank() ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static DayOfWeek day(String value) {
        try {
            return value == null || value.isBlank() ? null : DayOfWeek.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
