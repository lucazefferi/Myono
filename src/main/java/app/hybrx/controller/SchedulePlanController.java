package app.hybrx.controller;

import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpSession;

import app.hybrx.dto.TextLimits;
import app.hybrx.dto.WeekdayChoice;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.SchedulePlanService;
import app.hybrx.service.SchedulePlanService.Entry;

/**
 * «Nuovo piano» fatto di schede (DA-FARE §37 L2, mock 3 dell'08/10, «Il piano: schede × settimane»): la settimana tipo
 * scheda per scheda, la durata, la gara facoltativa, e «Metti in calendario».
 *
 * <p><b>Funziona senza script.</b> La settimana che si sta componendo viaggia nel modulo (un campo nascosto per scheda,
 * {@code MONDAY:id}) e dopo ogni comando - «Aggiungi», «togli», un rifiuto - torna nel flash ({@link Draft}), con ogni
 * campo tagliato alla sua misura: il PRG di «Nuovo piano». Lo script apre il foglio e aggiorna la riga «Dal … al …»,
 * e basta.
 *
 * <p>Ogni id che arriva dalla pagina - una scheda, una gara - vale solo se e' dell'atleta: lo decide il servizio, che
 * li cerca con l'atleta dentro. «Metti in calendario» conta nel secchio di {@code /events}, come ogni piano nuovo
 * ({@code PlanBookController.save}).
 */
@Controller
public class SchedulePlanController {

    private final SchedulePlanService plans;
    private final CurrentUserProvider currentUser;
    private final app.hybrx.util.RateLimiter rateLimiter;
    private final long eventsPerHour;

    public SchedulePlanController(SchedulePlanService plans, CurrentUserProvider currentUser,
            app.hybrx.util.RateLimiter rateLimiter,
            @Value("${app.ratelimit.events-per-hour:30}") long eventsPerHour) {
        this.plans = plans;
        this.currentUser = currentUser;
        this.rateLimiter = rateLimiter;
        this.eventsPerHour = eventsPerHour;
    }

    /** Dove sta la pagina che compone un piano nuovo. */
    static final String NEW = "/piani/schede/nuovo";

    /**
     * La bozza messa da parte da «+ Segna una gara o un test» (24/10), nella sessione: la pagina tiene quello che si sta
     * scrivendo solo nel modulo, e il foglio della gara salva su {@code /events}, un altro modulo. Si riprende tornando
     * con {@code ?gara=} (la gara appena segnata, che diventa l'obiettivo) o {@code ?bozza} (un rifiuto del foglio).
     */
    static final String RACE_DRAFT = "schedulePlan.draftWhileMarkingARace";

    /**
     * Da dove parte il foglio della gara di questa pagina ({@code from} di {@code POST /events}): {@code piano}, o
     * {@code piano:<id>} da «Modifica il piano». Un valore noto e non un indirizzo: lo traduce {@link #returnFrom}.
     */
    static final String EVENT_FROM = "piano";

    /**
     * Dove torna il foglio della gara partito da questa pagina, dal suo {@code from}: «Nuovo piano», o «Modifica il piano»
     * di quel piano; vuoto per ogni altro valore. L'id si rilegge come id, e un piano che non e' dell'atleta lo dice la
     * pagina del piano, con l'atleta dentro.
     */
    static java.util.Optional<String> returnFrom(String from) {
        if (EVENT_FROM.equals(from)) {
            return java.util.Optional.of(NEW);
        }
        if (from != null && from.startsWith(EVENT_FROM + ":")) {
            UUID plan = uuid(from.substring(EVENT_FROM.length() + 1));
            return plan == null ? java.util.Optional.empty() : java.util.Optional.of("/piani/" + plan + "/modifica");
        }
        return java.util.Optional.empty();
    }

    /**
     * La pagina, con quello che si stava scrivendo se si torna da un comando; {@code ?aggiungi} apre il foglio delle
     * schede, {@code ?gara=} e {@code ?bozza} riprendono la bozza messa da parte per segnare una gara.
     */
    @GetMapping(NEW)
    public String compose(@RequestParam(required = false) String aggiungi,
            @RequestParam(required = false) String gara, @RequestParam(required = false) String bozza,
            HttpSession session, Locale locale, Model model) {
        Draft draft = model.getAttribute("draft") instanceof Draft typed ? typed
                : back(session, gara, bozza).orElse(Draft.fresh());
        return page(draft, null, aggiungi, locale, model);
    }

    /**
     * La bozza messa da parte per segnare una gara, ripresa (24/10, Luca: dopo aver segnato la gara si torna al piano,
     * con la gara gia' scelta). Con {@code gara=} la gara diventa l'obiettivo, e la bozza esce dalla sessione; con
     * {@code bozza} (il foglio ha rifiutato) resta, per il prossimo tentativo. Una gara che non e' dell'atleta non si
     * vede fra le scelte: la sceglie il servizio, con l'atleta dentro.
     */
    private static java.util.Optional<Draft> back(HttpSession session, String gara, String bozza) {
        if (gara == null && bozza == null) {
            return java.util.Optional.empty();
        }
        Draft kept = session.getAttribute(RACE_DRAFT) instanceof Draft stored ? stored : null;
        if (gara == null) {
            return java.util.Optional.ofNullable(kept);
        }
        session.removeAttribute(RACE_DRAFT);
        UUID race = uuid(gara);
        Draft base = kept != null ? kept : Draft.fresh();
        return java.util.Optional.of(race == null ? base
                : new Draft(base.title(), base.entries(), base.weeks(), race.toString(), base.grows()));
    }

    /**
     * «Modifica il piano» (L4, decisione 8): la stessa pagina, riempita con il piano com'e'. Le date di «Per quanto»
     * partono dall'inizio del piano, che non si sposta. Salvando cambia solo il futuro.
     */
    @GetMapping("/piani/{planId}/modifica")
    public String edit(@PathVariable UUID planId, @RequestParam(required = false) String aggiungi,
            @RequestParam(required = false) String gara, @RequestParam(required = false) String bozza,
            HttpSession session, Locale locale, Model model, RedirectAttributes redirect) {
        var found = plans.edited(currentUser.get().id(), planId);
        if (found.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        var plan = found.get();
        Draft draft = model.getAttribute("draft") instanceof Draft typed ? typed
                : back(session, gara, bozza).orElseGet(() -> Draft.of(plan.title(), plan.entries(),
                        plan.forever() ? Draft.FOREVER : plan.weeks() == null ? null : String.valueOf(plan.weeks()),
                        plan.eventId() == null ? null : plan.eventId().toString(), plan.grows()));
        return page(draft, planId, plan.startedOn(), plan.pausedWeeks(), aggiungi, locale, model);
    }

    private String page(Draft draft, UUID editing, String aggiungi, Locale locale, Model model) {
        return page(draft, editing, null, 0, aggiungi, locale, model);
    }

    private String page(Draft draft, UUID editing, java.time.LocalDate startedOn, int pausedWeeks, String aggiungi,
            Locale locale, Model model) {
        model.addAttribute("draft", draft);
        model.addAttribute("editing", editing);
        model.addAttribute("formAction", editing == null ? NEW : "/piani/" + editing + "/modifica");
        var composer = plans.composer(currentUser.get().id(), draft.entriesRead(),
                draft.weeksAsNumber(), draft.isForever(), uuid(draft.event()), startedOn, pausedWeeks, locale);
        model.addAttribute("composer", composer);
        model.addAttribute("weekdays", WeekdayChoice.week(locale));
        model.addAttribute("mostEntries", SchedulePlanService.MOST_ENTRIES);
        boolean raceOpen = Boolean.TRUE.equals(model.getAttribute("raceOpen"));
        model.addAttribute("addOpen", !raceOpen && (aggiungi != null || model.containsAttribute("addError")
                || Boolean.TRUE.equals(model.getAttribute("addOpen"))));
        // Il foglio «Fissa una gara» di questa pagina (24/10): si apre dopo «+ Segna una gara o un test», o con il suo
        // rifiuto (eventError, dal flash); il modulo dice da dove parte, e la X senza script torna alla pagina con la bozza
        // (?bozza), che altrimenti ripartirebbe vuota.
        String base = editing == null ? NEW : "/piani/" + editing + "/modifica";
        model.addAttribute("eventAdding", raceOpen ? Boolean.TRUE : null);
        model.addAttribute("eventFrom", editing == null ? EVENT_FROM : EVENT_FROM + ":" + editing);
        model.addAttribute("eventSheetClose", base + "?bozza=1");
        // Le discipline delle schede, in pastiglie sopra all'elenco del foglio (24/10, Luca: «deve avere le pillole come per
        // "le mie schede"»), nell'ordine di «Scegli la scheda». Si apre sulla prima, con la sua prima scheda scelta: lo
        // scrive il server, e senza script le pastiglie non ci sono e le schede si vedono tutte.
        java.util.Map<app.hybrx.model.SportType, Long> counts = new java.util.EnumMap<>(app.hybrx.model.SportType.class);
        composer.library().forEach(schedule -> counts.merge(schedule.sport(), 1L, Long::sum));
        HistoryFilter sheet = HistoryFilter.of(counts, null);
        var sheetSport = sheet.chips().isEmpty() ? null : sheet.chips().get(0).sport();
        model.addAttribute("sheetFilter", sheet);
        model.addAttribute("sheetSport", sheetSport);
        model.addAttribute("sheetPick", composer.library().stream().filter(one -> one.sport() == sheetSport)
                .map(app.hybrx.dto.TrainingPlanView::id).findFirst().orElse(null));
        return "training/plan-schedules-new";
    }

    /**
     * La pagina di un piano di schede (mock 4 dell'08/10): la settimana di oggi su quelle del piano, quanto manca alla
     * gara, e le sedute di questa settimana con il loro stato. Ci arriva {@code /piani/{id}}, inoltrato; un piano che
     * non e' dell'atleta o non e' fatto di schede torna alla sua strada.
     */
    @GetMapping("/piani/{planId}/schede")
    public String plan(@PathVariable UUID planId, Locale locale, Model model, RedirectAttributes redirect) {
        var page = plans.page(currentUser.get().id(), planId, locale);
        if (page.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        model.addAttribute("plan", page.get());
        return "training/plan-schedules";
    }

    /** «Metti in pausa» (decisione 8): le sedute da fare escono dal calendario, quelle fatte restano. */
    @PostMapping("/piani/{planId}/pausa")
    public String pause(@PathVariable UUID planId, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        // Tolgono e riscrivono sedute: contano nel secchio dei piani, come «Metti in calendario».
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, Duration.ofHours(1))) {
            redirect.addFlashAttribute("planError", "event.error.tooFast");
            return "redirect:/piani/" + planId;
        }
        boolean paused = plans.pause(userId, planId);
        redirect.addFlashAttribute(paused ? "successKey" : "planError",
                paused ? "schedulePlan.paused" : "trainingPlan.error.gone");
        return "redirect:/piani/" + planId;
    }

    /** «Riprendi»: le sedute si riscrivono da oggi, le settimane ferme non contano. */
    @PostMapping("/piani/{planId}/riprendi")
    public String resume(@PathVariable UUID planId, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, Duration.ofHours(1))) {
            redirect.addFlashAttribute("planError", "event.error.tooFast");
            return "redirect:/piani/" + planId;
        }
        boolean resumed = plans.resume(userId, planId);
        redirect.addFlashAttribute(resumed ? "successKey" : "planError",
                resumed ? "schedulePlan.resumed" : "trainingPlan.error.gone");
        return "redirect:/piani/" + planId;
    }

    /**
     * I comandi della pagina: {@code aggiungi} mette la scheda scelta nel giorno scelto, {@code togli-N} toglie la
     * N-esima, {@code apri} riapre la pagina con il foglio (senza script), {@code gara} con il foglio «Fissa una gara»
     * (mettendo da parte la bozza), {@code crea} mette il piano in calendario e
     * porta alla sua pagina. Ogni altro comando - il «resta» di Invio in un campo - rimanda la pagina com'era: solo
     * {@code crea} scrive.
     */
    @PostMapping(NEW)
    public String command(@RequestParam(required = false) String comando,
            @RequestParam(required = false) String titolo,
            @RequestParam(required = false) List<String> voce,
            @RequestParam(required = false) String settimane,
            @RequestParam(required = false) String evento,
            @RequestParam(required = false) String cresce,
            @RequestParam(required = false) String giorno,
            @RequestParam(required = false) String scheda,
            HttpSession session, RedirectAttributes redirect) {
        return handle(null, comando, titolo, voce, settimane, evento, cresce, giorno, scheda, session, redirect);
    }

    /** I comandi di «Modifica il piano»: gli stessi, con la durata e la gara, e {@code salva} al posto di {@code crea}. */
    @PostMapping("/piani/{planId}/modifica")
    public String editCommand(@PathVariable UUID planId,
            @RequestParam(required = false) String comando,
            @RequestParam(required = false) String titolo,
            @RequestParam(required = false) List<String> voce,
            @RequestParam(required = false) String settimane,
            @RequestParam(required = false) String evento,
            @RequestParam(required = false) String cresce,
            @RequestParam(required = false) String giorno,
            @RequestParam(required = false) String scheda,
            HttpSession session, RedirectAttributes redirect) {
        return handle(planId, comando, titolo, voce, settimane, evento, cresce, giorno, scheda, session, redirect);
    }

    private String handle(UUID editing, String comando, String titolo, List<String> voce, String settimane,
            String evento, String cresce, String giorno, String scheda, HttpSession session,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        String base = editing == null ? NEW : "/piani/" + editing + "/modifica";
        List<Entry> entries = new ArrayList<>();
        if (voce != null) {
            voce.stream().limit(SchedulePlanService.MOST_ENTRIES).map(Entry::parse)
                    .filter(java.util.Objects::nonNull).forEach(entries::add);
        }
        String command = comando == null ? "" : comando.strip();
        String title = TextLimits.clip(titolo, TextLimits.TRAINING_PLAN_TITLE);
        boolean grows = cresce != null;

        if ("aggiungi".equals(command)) {
            Entry added = Entry.parse(shortField(giorno) + ":" + shortField(scheda));
            List<Entry> more = new ArrayList<>(entries);
            if (added != null) {
                more.add(added);
            }
            String refusal = added == null ? "schedulePlan.error.pick" : SchedulePlanService.refusalOf(more);
            if (refusal != null) {
                redirect.addFlashAttribute("addError", refusal);
                redirect.addFlashAttribute("draft", Draft.of(title, entries, settimane, evento, grows));
                return "redirect:" + base + "#aggiungi";
            }
            redirect.addFlashAttribute("draft", Draft.of(title, more, settimane, evento, grows));
            return "redirect:" + base + "#settimana";
        }
        if (command.startsWith("togli-")) {
            Integer index = whole(command.substring("togli-".length()));
            if (index != null && index < entries.size()) {
                entries.remove((int) index);
            }
            redirect.addFlashAttribute("draft", Draft.of(title, entries, settimane, evento, grows));
            return "redirect:" + base + "#settimana";
        }

        Draft draft = Draft.of(title, entries, settimane, evento, grows);
        if ("gara".equals(command)) {
            // «+ Segna una gara o un test» (24/10): la bozza nella sessione, perche' il foglio della gara salva su
            // /events e il ritorno (?gara=) la riprende; la pagina torna com'era, con il foglio aperto.
            session.setAttribute(RACE_DRAFT, draft);
            redirect.addFlashAttribute("draft", draft);
            redirect.addFlashAttribute("raceOpen", true);
            return "redirect:" + base + "#event-sheet";
        }
        if ("apri".equals(command)) {
            // «+ Aggiungi una scheda a un giorno» senza script: la pagina torna com'era, con il foglio aperto.
            redirect.addFlashAttribute("draft", draft);
            redirect.addFlashAttribute("addOpen", true);
            return "redirect:" + base + "#aggiungi";
        }
        if (!(editing == null ? "crea" : "salva").equals(command)) {
            // Invio in un campo («resta») o un comando che non c'e': niente in calendario, la pagina com'era.
            redirect.addFlashAttribute("draft", draft);
            return "redirect:" + base;
        }
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, Duration.ofHours(1))) {
            return refused("event.error.tooFast", draft, base, redirect);
        }
        if (editing != null) {
            var outcome = plans.edit(userId, editing, new SchedulePlanService.Edit(title, entries, grows,
                    draft.weeksAsNumber(), draft.isForever(), uuid(evento)));
            if (!outcome.created()) {
                return refused(outcome.error(), draft, base, redirect);
            }
            redirect.addFlashAttribute("successKey", "schedulePlan.edited");
            return "redirect:/piani/" + editing;
        }
        Integer weeks = draft.weeksAsNumber();
        if (weeks == null && !draft.isForever() && settimane != null && !settimane.isBlank()) {
            return refused("schedulePlan.error.weeks", draft, base, redirect);
        }
        var outcome = plans.create(userId, new SchedulePlanService.Request(title, entries, weeks, uuid(evento), grows,
                draft.isForever()));
        if (!outcome.created()) {
            return refused(outcome.error(), draft, base, redirect);
        }
        redirect.addFlashAttribute("writtenCount", outcome.written());
        redirect.addFlashAttribute("droppedCount", outcome.busy() + outcome.capped());
        return "redirect:/piani/" + outcome.planId();
    }

    private static String refused(String why, Draft draft, String base, RedirectAttributes redirect) {
        redirect.addFlashAttribute("planError", why);
        redirect.addFlashAttribute("draft", draft);
        return "redirect:" + base;
    }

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

    /** Un numero piccolo scritto in un comando o in una scelta: al piu' due cifre, illeggibile e' null. */
    private static Integer whole(String raw) {
        return raw != null && raw.strip().matches("[0-9]{1,2}") ? Integer.valueOf(raw.strip()) : null;
    }

    /** Un campo corto rimandato nel modulo: un giorno, un id, una scelta. Viaggia nella sessione. */
    private static String shortField(String raw) {
        return raw == null ? null : TextLimits.clip(raw, 40);
    }

    /**
     * La pagina com'era scritta: il titolo, le schede nei giorni, la durata, la gara. Testi gia' tagliati: sta nella
     * sessione fino alla pagina dopo.
     *
     * @param entries le schede, come {@code MONDAY:id}
     * @param grows   «Carico che cresce»
     */
    public record Draft(String title, List<String> entries, String weeks, String event, boolean grows)
            implements Serializable {

        /** Il valore della pastiglia «Sempre». */
        public static final String FOREVER = "sempre";

        static Draft fresh() {
            return new Draft(null, List.of(), String.valueOf(SchedulePlanService.WEEKS_IF_UNSAID), null, false);
        }

        static Draft of(String title, List<Entry> entries, String weeks, String event, boolean grows) {
            return new Draft(title, entries.stream().map(Entry::value).toList(), shortField(weeks), shortField(event),
                    grows);
        }

        /** Le schede del modulo, lette di nuovo: una riga illeggibile non c'e'. */
        public List<Entry> entriesRead() {
            return entries.stream().map(Entry::parse).filter(java.util.Objects::nonNull).toList();
        }

        public Integer weeksAsNumber() {
            Integer read = whole(weeks);
            return read != null && SchedulePlanService.WEEK_CHOICES.contains(read) ? read : null;
        }

        /** Se questa durata e' quella scelta. */
        public boolean isWeeks(int count) {
            Integer read = weeksAsNumber();
            return read == null ? !isForever() && count == SchedulePlanService.WEEKS_IF_UNSAID : read == count;
        }

        /** «Sempre» (L4): il valore della quarta pastiglia. */
        public boolean isForever() {
            return FOREVER.equals(weeks);
        }

        /** Se questa gara e' quella scelta; {@code null} e' «nessuna gara». */
        public boolean isEvent(UUID id) {
            return id == null ? event == null || event.isBlank() : id.toString().equals(event);
        }

        /** Il giorno di una riga, per il foglio: quello dell'ultima scheda aggiunta, o lunedi'. */
        public String lastDay() {
            List<Entry> read = entriesRead();
            return read.isEmpty() ? DayOfWeek.MONDAY.name() : read.get(read.size() - 1).day().name();
        }
    }
}
