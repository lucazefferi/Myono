package app.myono.controller;

import app.myono.dto.Pages;
import app.myono.dto.PlanWeekView;
import app.myono.exception.NotFoundException;
import app.myono.model.BesideChoice;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.HistoryAndRecordsService;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCalendar;
import app.myono.service.PlanOutcomes;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * «Piani di allenamento»: l'elenco, il piano, e la domanda «li colleghi?». Un piano nuovo nasce da due domande ({@link
 * NewPlanController}) e dalla sua proposta ({@link PlanProposalController}).
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«aggiungi nella voce I miei piani nel menu laterale una
 * voce che si chiama piani di allenamento che rimanda a tutti i piani creati»</i>, e poi: un piano
 * si crea da solo, un evento si crea da solo, e dopo ognuno dei due si chiede se collegarli. Il mock
 * approvato e' «Myono, eventi e piani» (03/10).
 *
 * <p>Ogni id che arriva dalla pagina - un piano, una data - vale solo se e' dell'atleta: lo decide la
 * query del servizio, che lo cerca con l'atleta dentro.
 */
@Controller
public class PlanBookController {

    private final PlanBookService book;
    private final ProgrammeService programme;
    private final AthleteEventService events;
    private final PlannedSessionService planned;
    /** Who writes a plan's outcome before it is deleted (26/12). */
    private final PlanOutcomes outcomes;
    private final CurrentUserProvider currentUser;

    public PlanBookController(PlanBookService book, ProgrammeService programme, AthleteEventService events,
            PlannedSessionService planned, PlanOutcomes outcomes, CurrentUserProvider currentUser) {
        this.book = book;
        this.programme = programme;
        this.events = events;
        this.planned = planned;
        this.outcomes = outcomes;
        this.currentUser = currentUser;
    }

    /** L'elenco: gli aperti in cima, i chiusi sotto a pagine di dieci. */
    @GetMapping("/piani")
    public String list(@RequestParam(required = false) String pagina, Locale locale, Model model) {
        int page = Pages.within(Pages.read(pagina));
        var mine = book.book(currentUser.get().id(), page, locale);
        model.addAttribute("openPlans", mine.open());
        model.addAttribute("closedPlans", mine.closed());
        model.addAttribute("closedPage", page);
        model.addAttribute("closedCount", mine.closedCount());
        model.addAttribute("closedHasNext",
                (long) (page + 1) * HistoryAndRecordsService.A_PAGE < mine.closedCount());
        model.addAttribute("mostOpen", PlanBookService.MOST_OPEN);
        // Le schede in calendario senza un piano, dalla creazione guidata di prima del 31/10: una carta per toglierle.
        model.addAttribute("looseCards", planned.looseCards(currentUser.get().id()));
        return "training/plans";
    }

    /**
     * L'interruttore «Accanto agli altri allenamenti» della pagina del piano (30/11, Luca: cambiare idea dopo, senza rifare
     * il piano): la scelta e le settimane riscritte da oggi ({@link PlanBookService#beside}), e la pagina dice com'è andata con
     * le righe di dopo il sì. {@code si} è una {@link BesideChoice}, il resto un 404; un piano che non è dell'atleta, chiuso,
     * in pausa o di schede, «Il piano non c'è più».
     */
    @PostMapping("/piani/{planId}/accanto")
    public String besideOnThePlan(@PathVariable UUID planId, @RequestParam("si") String yes, Locale locale,
            RedirectAttributes redirect) {
        BesideChoice choice = BesideChoice.of(yes).orElseThrow(() -> new NotFoundException("scelta"));
        var written = book.beside(currentUser.get().id(), planId, choice);
        if (written.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani/" + planId;
        }
        sayWhatWasWritten(written.get(), choice.beside(), locale, redirect);
        redirect.addFlashAttribute("besideSaved", true);
        return "redirect:/piani/" + planId;
    }

    /**
     * Quante sedute sono entrate, quante no e quante scritte a mano contano, per le righe della pagina del piano; e per un
     * piano accanto agli altri cosa c'è nei loro giorni (30/11), che prende il posto della riga «negli altri giorni hai già
     * altri allenamenti».
     */
    private static void sayWhatWasWritten(PlanCalendar.Written written, boolean beside, Locale locale,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("writtenCount", written.written());
        redirect.addFlashAttribute("droppedCount", written.dropped());
        redirect.addFlashAttribute("countedCount", written.counted());
        if (beside) {
            redirect.addFlashAttribute("beside", PlanProposals.Beside.of(true, true, written.alongside(), locale));
        }
    }

    /** Il piano: le sue date, la sua durata, le sue settimane una alla volta, e quello che si puo' fare. */
    @GetMapping("/piani/{planId}")
    public String plan(@PathVariable UUID planId, @RequestParam(required = false) String collega,
            @RequestParam(required = false) String elimina,
            @RequestParam(required = false) Integer settimana, @RequestParam(required = false) Integer mese,
            Locale locale, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        var card = book.card(userId, planId, locale);
        if (card.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        if (card.get().ofSchedules()) {
            // Un piano fatto di schede ha la sua pagina (mock 4 dell'08/10): la settimana e lo stato di ogni seduta.
            // Inoltrato e non rimandato: lo stesso indirizzo, e il flash di «Metti in calendario» arriva con lui.
            return "forward:/piani/" + planId + "/schede";
        }
        model.addAttribute("plan", card.get());
        // Accanto agli altri, con il sì (30/11, Luca: «il sì vale per sempre, ma si dice»): i giorni con due dure insieme,
        // letti dalle righe a ogni visita, con «Non metterle». Dopo il sì o l'interruttore li dice già il flash.
        if (card.get().beside() == BesideChoice.ON && model.getAttribute("beside") == null && card.get().open()) {
            List<String> hard = book.hardTogether(userId, planId, locale);
            if (!hard.isEmpty()) {
                model.addAttribute("besideNow",
                        new PlanProposals.Beside(true, true, 0, hard, List.of()));
            }
        }
        var candidates = book.candidatesFor(userId, planId, locale);
        model.addAttribute("candidates", candidates);
        // «Collega», senza script: il foglio si apre solo se c'e' qualcosa da collegare.
        model.addAttribute("linkOpen", collega != null && card.get().open() && !candidates.isEmpty());
        // Le date che se ne andrebbero con il piano (05/11): con almeno una, il cestino apre il foglio «Eliminare il piano?» che
        // chiede se toglierle o tenerle; senza, chiede come sempre. Con ?elimina il foglio arriva aperto, anche senza script.
        var going = events.goingWithThePlan(userId, planId);
        model.addAttribute("eraseEvents", going);
        model.addAttribute("eraseOpen", elimina != null && !going.isEmpty());
        // Le settimane scritte nel calendario, una alla volta (?settimana=N): una pagina con cinquantadue
        // settimane aperte e' una pagina che non si legge. A generatore spento resta «Proponi la settimana».
        model.addAttribute("generatorOn", programme.isAvailable());
        book.week(userId, planId, settimana, locale).ifPresent(week -> model.addAttribute("planWeek", week));
        // Il calendario del mese, quello delle attività (03/11, Luca: «Dopo aver confermato un piano di allenamento, la
        // schermata che si apre deve mostrarmi anche il calendario del mese»): lo stesso mese, con le date segnate sopra, e
        // senza ?mese quello di oggi, come il calendario.
        int centre = PlannedSessionController.centreMonth(mese);
        var month = planned.month(userId, centre);
        var marked = events.between(userId, month.cells().get(0).day(), month.cells().get(month.cells().size() - 1).day());
        model.addAttribute("month", month.withEvents(marked));
        model.addAttribute("monthOffset", centre);
        model.addAttribute("agendaWeekOffset", 0);
        // Le frecce del mese restano sul piano e sulla sua settimana.
        model.addAttribute("monthBase", "/piani/" + planId);
        model.addAttribute("monthWeek", model.getAttribute("planWeek") instanceof PlanWeekView week
                ? week.number() : 1);
        return "training/plan";
    }

    /** «Collega»: le date e i piani spuntati. Due piani collegati diventano uno. */
    @PostMapping("/piani/{planId}/collega")
    public String link(@PathVariable UUID planId,
            @RequestParam(required = false) List<String> eventi,
            @RequestParam(required = false) List<String> piani,
            RedirectAttributes redirect) {
        var survivor = book.link(currentUser.get().id(), planId, uuids(eventi), uuids(piani));
        if (survivor.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        redirect.addFlashAttribute("successKey",
                piani != null && !piani.isEmpty() ? "trainingPlan.merged" : "trainingPlan.linked");
        return "redirect:/piani/" + survivor.get();
    }

    /** Toglie una data dal piano: la data resta sul calendario. */
    @PostMapping("/piani/{planId}/scollega")
    public String unlink(@PathVariable UUID planId, @RequestParam(required = false) String evento,
            RedirectAttributes redirect) {
        book.unlink(currentUser.get().id(), planId, uuid(evento));
        redirect.addFlashAttribute("successKey", "trainingPlan.unlinked");
        return "redirect:/piani/" + planId;
    }

    /** Chiude il piano: le sedute che doveva ancora fare escono dal calendario ({@code PlanBookService.close}). */
    @PostMapping("/piani/{planId}/chiudi")
    public String close(@PathVariable UUID planId, RedirectAttributes redirect) {
        boolean closed = book.close(currentUser.get().id(), planId);
        redirect.addFlashAttribute(closed ? "successKey" : "planError",
                closed ? "trainingPlan.closed" : "trainingPlan.error.gone");
        return "redirect:/piani";
    }

    /**
     * «Togli dal calendario» delle schede senza un piano (31/10): le sedute ancora da fare se ne vanno, le altre restano.
     * Luca, con le palestre in calendario e nessun piano da chiudere: *«Il piano palestra non appare quindi non posso
     * cancellarlo»*.
     */
    @PostMapping("/piani/schede-sciolte/togli")
    public String forgetLooseCards(RedirectAttributes redirect) {
        planned.forgetLooseCards(currentUser.get().id());
        redirect.addFlashAttribute("successKey", "trainingPlan.loose.done");
        return "redirect:/piani";
    }

    /**
     * Elimina il piano e le sedute che aveva scritto, tranne quelle fatte: la regola di
     * {@link ProgrammeService#deletePlan}, che fino al 03/10 era la X della carta dei piani su «Gare, eventi e
     * obiettivi».
     *
     * <p>E le date collegate che l'atleta spunta (05/11, Luca: «eliminando un piano si deve chiedere se eliminare anche gli eventi
     * correlati o tenerli per integrarli in piani futuri», e poi: «deve sempre chiedere di selezionare eventi del piano da
     * eliminare. Diversamente devono rimanere»): gli {@code evento} spuntati se ne vanno prima ({@link
     * AthleteEventService#forgetWithThePlan}), perché i legami se ne vanno con il piano; quelli non spuntati, e tutti senza una
     * spunta, restano. Un valore che non è un id si ignora.
     *
     * <p>Prima di tutto l'esito del piano ({@link app.myono.service.PlanOutcomes#beforeDeleting}, 26/12): dopo, le date spuntate e
     * il legame delle sedute fatte non ci sono più.
     */
    @PostMapping("/piani/{planId}/elimina")
    public String delete(@PathVariable UUID planId, @RequestParam(required = false) List<String> evento,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        List<UUID> chosen = evento == null ? List.of() : evento.stream().map(PlanBookController::uuid)
                .filter(java.util.Objects::nonNull).distinct().toList();
        // The outcome first, while the plan still has its race, its tests and its done sessions (26/12).
        outcomes.beforeDeleting(userId, planId);
        int forgotten = chosen.isEmpty() ? 0 : events.forgetWithThePlan(userId, planId, chosen);
        int removed = programme.deletePlan(userId, planId);
        redirect.addFlashAttribute(removed < 0 ? "planError" : "successKey", removed < 0 ? "trainingPlan.error.gone"
                : forgotten > 0 ? "programme.plans.deletedWithEvents" : "programme.plans.deleted");
        return "redirect:/piani";
    }

    /**
     * La risposta al foglio «colleghi questa gara a un piano?» dopo una data nuova.
     *
     * <p>Tre risposte: un piano aperto (il suo id), {@code nuovo} - «Nuovo piano» con la data gia' scelta
     * ({@link NewPlanController}) - o {@code no}, che non scrive niente.
     */
    @PostMapping("/piani/collega-evento")
    public String linkEvent(@RequestParam(required = false) String evento,
            @RequestParam(required = false) String scelta, RedirectAttributes redirect) {
        UUID eventId = uuid(evento);
        if (eventId == null || scelta == null || "no".equals(scelta)) {
            return "redirect:/programma#gare";
        }
        if ("nuovo".equals(scelta)) {
            return "redirect:" + NewPlanController.WHY + "?evento=" + eventId;
        }
        UUID planId = uuid(scelta);
        var survivor = planId == null ? java.util.Optional.<UUID>empty()
                : book.link(currentUser.get().id(), planId, List.of(eventId), List.of());
        if (survivor.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        redirect.addFlashAttribute("successKey", "trainingPlan.linked");
        return "redirect:/piani/" + survivor.get();
    }

    // ---------- lettura dei campi ----------

    private static UUID uuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.strip());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /** Gli id riconosciuti, al piu' quanti il foglio ne offre: una richiesta scritta a mano non gonfia niente. */
    private static List<UUID> uuids(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<UUID> found = new ArrayList<>();
        for (String one : raw) {
            UUID id = uuid(one);
            if (id != null && !found.contains(id)) {
                found.add(id);
            }
            if (found.size() >= PlanBookService.MOST_CANDIDATES + PlanBookService.MOST_OPEN) {
                break;
            }
        }
        return found;
    }
}
