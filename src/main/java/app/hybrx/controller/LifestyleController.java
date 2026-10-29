package app.hybrx.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.MessageSource;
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
 * di un piano, sotto c'è il piano messo nei giorni, e la conferma è «Va bene così» o «Tieni il piano com'era» (29/10, fase B2,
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
    private final MessageSource messages;
    /** Il piano della settimana messo nei suoi giorni (29/10, fase B2). */
    private final AdaptedWeekService adaptedWeeks;

    public LifestyleController(WeekAvailabilityService weeks, AthleteEventService events, CurrentUserProvider currentUser,
            CurrentAthlete athlete, MessageSource messages, AdaptedWeekService adaptedWeeks) {
        this.adaptedWeeks = adaptedWeeks;
        this.weeks = weeks;
        this.events = events;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.messages = messages;
    }

    /**
     * Quello che un giorno rifiutato aveva scelto, per rimetterlo nel suo foglio: un foglio che torna vuoto dopo un rifiuto
     * fa rifare le scelte (src/main/resources/CLAUDE.md, «Un invio respinto torna com'era scritto»).
     */
    public record DayTyped(String day, String minutes, List<String> moments, String sport) {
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
        model.addAttribute("minuteChoices", DayAvailability.choices());
        model.addAttribute("sportChoices", app.hybrx.model.SportType.selectable());
        model.addAttribute("momentChoices", List.of(app.hybrx.model.DayMoment.values()));
        // Il piano messo nei giorni degli orari, finché la settimana non è confermata: confermata, l'atleta ha già scelto.
        model.addAttribute("adapted", week.isConfirmed() ? null : adaptedWeeks.of(userId, monday, locale).orElse(null));
        return "user/lifestyle";
    }

    /** Un giorno del foglio. Rifiutato, torna aperto con quello che era scelto e la frase. */
    @PostMapping("/orari/giorno")
    public String saveDay(@RequestParam String settimana, @RequestParam String giorno,
            @RequestParam(required = false) String minuti, @RequestParam(name = "momento", required = false) List<String> momenti,
            @RequestParam(required = false) String sport, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = date(settimana);
        DayOfWeek day = day(giorno);
        Optional<DayAvailability> read = day == null ? Optional.empty() : DayAvailability.read(day, minuti, momenti, sport);
        boolean saved = monday != null && read.isPresent() && weeks.saveDay(userId, today, monday, read.get());
        UriComponentsBuilder back = UriComponentsBuilder.fromPath("/orari");
        if (monday != null) {
            back.queryParam("settimana", monday);
        }
        if (!saved) {
            redirect.addFlashAttribute("dayTyped", new DayTyped(giorno, minuti, momenti == null ? List.of() : momenti, sport));
            redirect.addFlashAttribute("dayErrorKey", day != null && minuti != null && !minuti.isBlank()
                    && (momenti == null || momenti.isEmpty()) ? "availability.error.moment" : "availability.error.refused");
            if (day != null) {
                back.queryParam("giorno", day.name());
            }
            return "redirect:" + back.build().toUriString() + "#giorno-" + giorno;
        }
        redirect.addFlashAttribute("successKey", "availability.saved");
        return "redirect:" + back.build().toUriString();
    }

    /**
     * «Conferma e riformula la settimana», per una settimana senza sedute di un piano (con, la conferma è {@link #adapt}): la
     * settimana com'è diventa confermata, e la chat si apre con la richiesta già
     * scritta. La riformulazione la fa il coach, che propone la settimana nuova con i minuti di ogni giorno e l'atleta la
     * approva (proposeWeekRearrangement); niente si chiede al modello finché l'atleta non manda la domanda.
     */
    @PostMapping("/orari/conferma")
    public String confirm(@RequestParam String settimana, RedirectAttributes redirect, Locale locale) {
        UUID userId = currentUser.get().id();
        LocalDate today = athlete.now().today();
        LocalDate monday = date(settimana);
        Optional<AvailableWeek> confirmed = monday == null ? Optional.empty() : weeks.confirm(userId, today, monday);
        if (confirmed.isEmpty()) {
            redirect.addFlashAttribute("availabilityError", "availability.error.confirm");
            return "redirect:/orari" + (monday == null ? "" : "?settimana=" + monday);
        }
        // «dal 2 all'8 novembre», o «dal 26 ottobre al 1 novembre» quando il mese cambia a metà.
        LocalDate sunday = monday.plusDays(6);
        java.time.format.DateTimeFormatter dayAndMonth = java.time.format.DateTimeFormatter.ofPattern("d MMMM", locale);
        redirect.addFlashAttribute("chatDraft", messages.getMessage("availability.confirm.ask",
                new Object[] {monday.getMonth() == sunday.getMonth() ? String.valueOf(monday.getDayOfMonth())
                        : dayAndMonth.format(monday), dayAndMonth.format(sunday)}, locale));
        return "redirect:/chat";
    }

    /**
     * «Va bene così» ({@code scelta=adatta}: i cambiamenti si applicano, tutti o nessuno) o «Tieni il piano com'era»: la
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
