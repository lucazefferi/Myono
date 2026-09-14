package app.hybrx.controller;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.model.CycleStatus;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.RaceGoal;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.ProgrammeService;

/**
 * Il programma di preparazione: chiederlo, sfogliarlo, correggerlo.
 *
 * <p><b>Chiesto così:</b> <i>"Aggiungi collegamenti qua nominati «chiedi un programma di
 * allenamento» e deve generare un programma di 12 settimane, visionabili una ad una e chiedere
 * feedback all'utente per poter fare modifiche."</i>
 *
 * <p>UNA PAGINA SOLA PER TUTTE E TRE, e l'indirizzo non cambia mai. Chi non ha un blocco aperto trova
 * il modulo; chi ce l'ha trova una settimana; chi manda un feedback torna sulla settimana che stava
 * guardando. Tre pagine separate vorrebbero dire tre posti in cui ricordarsi di passare il numero
 * della settimana, e il numero della settimana è l'unica cosa che l'atleta non deve mai perdere
 * mentre sfoglia.
 *
 * <p>NESSUNA INTERAZIONE CON IL MODELLO, in nessuno dei tre casi. Il programma è un conto: si apre e
 * c'è, si corregge e cambia, gratis e all'istante. È anche la ragione per cui il feedback può essere
 * premuto quattro volte di fila senza che nessuno debba pensare a un budget.
 */
@Controller
public class ProgrammeController {

    private final ProgrammeService programme;
    private final MacroCycleService cycles;
    private final CurrentAthlete athlete;
    private final CurrentUserProvider currentUser;

    public ProgrammeController(ProgrammeService programme, MacroCycleService cycles,
            CurrentAthlete athlete, CurrentUserProvider currentUser) {
        this.programme = programme;
        this.cycles = cycles;
        this.athlete = athlete;
        this.currentUser = currentUser;
    }

    /**
     * La pagina.
     *
     * <p>Si apre sulla settimana di oggi e non sulla prima: chi arriva alla settima settimana vuole
     * vedere la settima, e farlo ripartire dalla prima ogni volta è il modo più rapido di rendere
     * inutile un programma di dodici.
     */
    @GetMapping("/programma")
    public String page(@RequestParam(required = false) Integer settimana, Model model) {
        var user = currentUser.get();
        model.addAttribute("generatorOn", programme.isAvailable());

        var locale = org.springframework.context.i18n.LocaleContextHolder.getLocale();
        var open = programme.view(user.id(), locale);
        model.addAttribute("cycle", open.orElse(null));

        if (open.isEmpty()) {
            model.addAttribute("goals", RaceGoal.values());
            // Dodici settimane da lunedì prossimo: è la durata che l'atleta ha nominato, e serve
            // solo a riempire il campo - la data resta sua, e con lei tutta la periodizzazione.
            model.addAttribute("suggestedRace",
                    athlete.now().today().plusWeeks(12).with(DayOfWeek.SUNDAY));
            return "training/programme";
        }

        List<app.hybrx.dto.WeekProgramme> weeks = programme.programme(user.id());
        int today = programme.weekNumberOn(user.id(), athlete.now().today());
        int wanted = settimana == null ? today : settimana;
        int shown = Math.max(1, Math.min(weeks.size(), wanted));

        model.addAttribute("weeks", weeks);
        model.addAttribute("week", weeks.isEmpty() ? null : weeks.get(shown - 1));
        model.addAttribute("shown", shown);
        model.addAttribute("todayWeek", today);
        model.addAttribute("adjustments", ProgrammeAdjustment.values());
        model.addAttribute("unavailable", open.get().unavailable());
        model.addAttribute("weekdays", DayOfWeek.values());
        return "training/programme";
    }

    /** Apre il blocco. La periodizzazione esce da qui e da due date. */
    @PostMapping("/programma/apri")
    public String open(
            @RequestParam(required = false) String goal,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate raceOn,
            @RequestParam(required = false) Short daysPerWeek,
            @RequestParam(required = false) String baselineKm,
            @RequestParam(required = false) String flatKmPace,
            RedirectAttributes redirect) {

        var chosen = RaceGoal.fromId(goal);
        if (chosen.isEmpty() || raceOn == null) {
            redirect.addFlashAttribute("programmeError", "programme.error.incomplete");
            return "redirect:/programma";
        }

        var opened = cycles.open(currentUser.get().id(), chosen.get(), raceOn, null,
                daysPerWeek, null, number(baselineKm), pace(flatKmPace));

        if (opened.isEmpty()) {
            redirect.addFlashAttribute("programmeError", "programme.error.notopened");
        } else {
            redirect.addFlashAttribute("successKey", "programme.opened");
        }
        return "redirect:/programma";
    }

    /**
     * Il feedback.
     *
     * <p>Torna sulla settimana da cui è partito, non in cima: l'atleta ha appena chiesto "meno
     * volume" guardando la settimana sette, e la cosa che vuole vedere è la settimana sette con meno
     * volume. Riportarlo alla prima renderebbe invisibile proprio l'effetto che ha chiesto.
     */
    @PostMapping("/programma/feedback")
    public String feedback(
            @RequestParam(required = false) Integer settimana,
            @RequestParam(required = false) String adjustment,
            @RequestParam(required = false) String note,
            RedirectAttributes redirect) {

        int week = settimana == null ? 1 : settimana;
        var what = ProgrammeAdjustment.fromId(adjustment).orElse(ProgrammeAdjustment.NOTE_ONLY);
        boolean moved = programme.applyFeedback(currentUser.get().id(), week, what, note);

        redirect.addFlashAttribute("successKey",
                moved ? "programme.feedback.applied" : "programme.feedback.noted");
        redirect.addAttribute("settimana", week);
        return "redirect:/programma";
    }

    /** I giorni in cui non si può. Tutte le settimane si ridisegnano intorno a loro. */
    @PostMapping("/programma/giorni")
    public String unavailable(
            @RequestParam(required = false) List<String> off,
            @RequestParam(required = false) Integer settimana,
            RedirectAttributes redirect) {

        Set<DayOfWeek> days = off == null ? Set.of()
                : off.stream().map(ProgrammeController::weekday).filter(day -> day != null)
                        .collect(Collectors.toUnmodifiableSet());

        programme.setUnavailable(currentUser.get().id(), days);
        redirect.addFlashAttribute("successKey", "programme.days.saved");
        redirect.addAttribute("settimana", settimana == null ? 1 : settimana);
        return "redirect:/programma";
    }

    /** Chiude il blocco. Abbandonato e non cancellato: resta uno storico, non una gara corsa. */
    @PostMapping("/programma/chiudi")
    public String close(RedirectAttributes redirect) {
        cycles.close(currentUser.get().id(), CycleStatus.ABANDONED);
        redirect.addFlashAttribute("successKey", "programme.closed");
        return "redirect:/programma";
    }

    /**
     * Un giorno della settimana, da una casella spuntata.
     *
     * <p>Nullo invece di un'eccezione quando non si riconosce: il valore arriva da un modulo, e la
     * regola di questa applicazione per i valori che arrivano da un modulo è che uno inatteso si
     * ignora - mai salvato e mai rimandato indietro. Una casella manomessa non può far fallire il
     * salvataggio delle altre sei.
     */
    private static DayOfWeek weekday(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return DayOfWeek.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException notADay) {
            return null;
        }
    }

    /**
     * I chilometri, da quello che l'atleta ha battuto.
     *
     * <p>La virgola vale come il punto: su un telefono italiano la tastiera numerica offre la virgola,
     * e rifiutare "28,5" vorrebbe dire rifiutare il modo in cui metà delle persone scrive un numero.
     */
    private static BigDecimal number(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(typed.trim().replace(',', '.'));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /**
     * Il passo sul chilometro secco, da {@code 4:45} a 285 secondi.
     *
     * <p>Accetta anche i secondi scritti da soli, perché è come lo manderebbe un modulo di prova, e
     * perché un campo che accetta una sola forma di una cosa che si scrive in due modi è un campo che
     * respinge metà di chi ci prova.
     */
    private static Short pace(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        String trimmed = typed.trim();
        try {
            if (trimmed.contains(":")) {
                String[] parts = trimmed.split(":", 2);
                int seconds = Integer.parseInt(parts[0].trim()) * 60
                        + Integer.parseInt(parts[1].trim());
                return seconds > 0 && seconds < 1200 ? (short) seconds : null;
            }
            int seconds = Integer.parseInt(trimmed);
            return seconds > 0 && seconds < 1200 ? (short) seconds : null;
        } catch (NumberFormatException notAPace) {
            return null;
        }
    }
}
