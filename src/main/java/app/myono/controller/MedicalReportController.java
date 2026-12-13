package app.myono.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.MedicalReport;
import app.myono.dto.ReportDraft;
import app.myono.dto.TextLimits;
import app.myono.exception.NotFoundException;
import app.myono.model.BodyArea;
import app.myono.security.CurrentUserProvider;
import app.myono.service.MedicalReportService;
import app.myono.service.MedicalPaperReader;

/**
 * «Referti» (20/11): i referti medici divisi per zona, la pagina di uno, e il giro per caricarne uno.
 *
 * <p>Il giro è in tre passi, e solo l'ultimo scrive, come le analisi ({@link LabController}): <b>carica</b> ({@code ?carica}: le
 * foto o gli screenshot vanno al modello, con il consenso chiesto alla prima volta), <b>controlla</b> ({@code ?controlla}: il
 * testo letto torna in un foglio, e l'atleta corregge), <b>salva</b>. Quello che è stato letto sta nel flash e poi nel
 * modulo, mai nel database.
 *
 * <p>L'atleta viene dalla sessione, sempre; un referto si cerca con il suo id e l'atleta insieme, e un id non suo non apre
 * niente. Il coach li conosce quando il consenso ai referti è acceso, in «I tuoi consensi» ({@code ReportFacts}).
 */
@Controller
public class MedicalReportController {

    private final MedicalReportService reports;
    private final PaperUpload paper;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public MedicalReportController(MedicalReportService reports, PaperUpload paper, CurrentUserProvider currentUser,
            CurrentAthlete athlete) {
        this.reports = reports;
        this.paper = paper;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/referti")
    public String page(@RequestParam Map<String, String> asked, Model model, jakarta.servlet.http.HttpSession session) {
        UUID userId = currentUser.get().id();
        // Tornato qui senza un foglio da controllare: la parte di un caricamento che aspettava non salta fuori dopo.
        if (model.getAttribute("reportSheet") == null) {
            paper.forget(session);
        }
        model.addAttribute("overview", reports.overview(userId, LocaleContextHolder.getLocale()));
        model.addAttribute("reportScanAvailable", paper.isAvailable());
        model.addAttribute("reportMaxPages", MedicalPaperReader.MAX_PAGES);
        fillSheet(model, null);
        model.addAttribute("openSheet", model.getAttribute("reportSheet") != null ? "controlla"
                : model.getAttribute("reportScanError") != null || asked.containsKey("carica") ? "carica" : null);
        return "reports/index";
    }

    /** La pagina di un referto. Un id che non è di questo atleta, o non è un id, è un 404. */
    @GetMapping("/referti/{id}")
    public String report(@PathVariable("id") String id, @RequestParam Map<String, String> asked, Model model) {
        UUID reportId = idOf(id);
        MedicalReport report = (reportId == null ? java.util.Optional.<MedicalReport>empty()
                : reports.report(currentUser.get().id(), reportId)).orElseThrow(() -> new NotFoundException("referto"));
        model.addAttribute("report", report);
        // Il consenso acceso o spento (29/11): spento, la pagina lo dice e «Spiegamelo» non c'è.
        model.addAttribute("reportConsentOn", reports.consentOn(currentUser.get().id()));
        model.addAttribute("zone", reports.zoneLabel(report.area(), report.side(), LocaleContextHolder.getLocale()));
        // «Modifica»: il foglio con il referto com'è, o com'era scritto dopo un rifiuto (dal flash).
        if (model.getAttribute("reportSheet") == null && (asked.containsKey("modifica") || model.getAttribute("reportSaveError") != null)) {
            model.addAttribute("reportSheet", new ReportDraft(report.name(), report.kind(), report.area(), report.side(),
                    report.takenOn(), report.reportedOn(), report.center(), report.body(), report.injuryId()));
        }
        fillSheet(model, report.id());
        model.addAttribute("openSheet", model.getAttribute("reportSheet") != null ? "modifica" : null);
        return "reports/report";
    }

    /** Quello che il foglio «Controlla» legge: dove si salva, dove si torna, le zone da scegliere e il giorno di oggi. */
    private void fillSheet(Model model, UUID reportId) {
        model.addAttribute("reportToday", athlete.now().today().toString());
        model.addAttribute("reportSheetId", reportId);
        model.addAttribute("reportSheetAction", reportId == null ? "/referti" : "/referti/" + reportId + "/modifica");
        model.addAttribute("reportSheetBack", reportId == null ? "/referti" : "/referti/" + reportId);
        model.addAttribute("reportAreas", reports.areaOptions(LocaleContextHolder.getLocale()));
        model.addAttribute("reportInjuries", reports.injuryChoices(currentUser.get().id()));
    }

    /**
     * Legge le foto caricate da qui - un referto scritto, delle analisi, o tutti e due: il giro è uno per le due pagine
     * ({@link PaperUpload}, 24/11) - e manda ogni parte al suo foglio «Controlla». Il consenso prima della lettura: la
     * foto va al fornitore del modello, e alla prima volta lo dice la casella del foglio ({@code consenso}), che il
     * server scrive con il suo momento.
     */
    @PostMapping("/referti/leggi")
    public String read(@RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(value = "consenso", required = false) String consent,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        return HtmxRedirect.answer(paper.handOver(PaperUpload.From.REPORTS, currentUser.get().id(), photos,
                "true".equals(consent), redirect, request.getSession()), redirect, request, response);
    }

    /** Salva quello che l'atleta ha confermato, e si arriva sul referto appena nato. */
    @PostMapping("/referti")
    public String save(@RequestParam Map<String, String> form, RedirectAttributes redirect,
            jakarta.servlet.http.HttpSession session) {
        ReportDraft typed = draftOf(form);
        MedicalReportService.Saved saved = reports.save(currentUser.get().id(), typed, athlete.now().today(),
                LocaleContextHolder.getLocale());
        if (saved.errorKey() != null) {
            redirect.addFlashAttribute("reportSaveError", saved.errorKey());
            redirect.addFlashAttribute("reportSheet", typed);
            return "redirect:/referti?controlla#controlla";
        }
        // Nelle stesse foto c'erano anche dei valori di analisi: adesso il loro foglio (PaperUpload, 24/11).
        String next = paper.next(PaperUpload.From.REPORTS, currentUser.get().id(), redirect, session);
        if (next != null) {
            return next;
        }
        redirect.addFlashAttribute("reportSaved", true);
        redirect.addFlashAttribute("reportInjury", saved.injuryKey());
        return "redirect:/referti/" + saved.reportId();
    }

    /** «Modifica» di un referto: un rifiuto torna nel foglio con quello che era scritto; un id non suo non cambia niente. */
    @PostMapping("/referti/{id}/modifica")
    public String edit(@PathVariable("id") String id, @RequestParam Map<String, String> form, RedirectAttributes redirect) {
        UUID reportId = idOf(id);
        if (reportId == null) {
            throw new NotFoundException("referto");
        }
        ReportDraft typed = draftOf(form);
        MedicalReportService.Saved saved = reports.edit(currentUser.get().id(), reportId, typed, athlete.now().today(),
                LocaleContextHolder.getLocale());
        if (saved.errorKey() != null) {
            redirect.addFlashAttribute("reportSaveError", saved.errorKey());
            redirect.addFlashAttribute("reportSheet", typed);
            return "redirect:/referti/" + reportId + "?modifica#controlla";
        }
        redirect.addFlashAttribute("reportEdited", true);
        redirect.addFlashAttribute("reportInjury", saved.injuryKey());
        return "redirect:/referti/" + reportId;
    }

    /** «Spiegamelo in parole semplici»: una richiesta, una chiamata. Un id non suo è un 404. */
    @PostMapping("/referti/{id}/spiega")
    public String explain(@PathVariable("id") String id, RedirectAttributes redirect) {
        UUID reportId = idOf(id);
        if (reportId == null || reports.report(currentUser.get().id(), reportId).isEmpty()) {
            throw new NotFoundException("referto");
        }
        String errorKey = reports.explain(currentUser.get().id(), reportId, Instant.now());
        if (errorKey != null) {
            redirect.addFlashAttribute("reportExplainError", errorKey);
        }
        return "redirect:/referti/" + reportId;
    }

    /** Toglie un referto. Un id che non è suo non toglie niente, e si torna alla pagina lo stesso. */
    @PostMapping("/referti/{id}/elimina")
    public String delete(@PathVariable("id") String id, RedirectAttributes redirect) {
        UUID reportId = idOf(id);
        if (reportId != null && reports.delete(currentUser.get().id(), reportId)) {
            redirect.addFlashAttribute("reportDeleted", true);
        }
        return "redirect:/referti";
    }

    /**
     * La risposta alla carta «Novità» della Home (V238): {@code risposta} è «carica» (accetta e va a caricare), «dopo»
     * (accetta e torna alla Home) o «no» (non ora). L'accettazione vuole la casella spuntata; senza, la carta resta e la
     * Home dice perché. L'atleta è quello della sessione.
     */
    @PostMapping("/referti/novita")
    public String notice(@RequestParam(name = "risposta", required = false) String answer,
                         @RequestParam(name = "consenso", required = false) String ticked, RedirectAttributes redirect) {
        boolean accept = "carica".equals(answer) || "dopo".equals(answer);
        if (!accept && !"no".equals(answer)) {
            return "redirect:/dashboard";
        }
        if (!reports.answerNotice(currentUser.get().id(), accept, "true".equals(ticked), java.time.Instant.now())) {
            redirect.addFlashAttribute("reportNoticeError", "reports.notice.needed");
            return "redirect:/dashboard";
        }
        return "carica".equals(answer) ? "redirect:/referti?carica" : "redirect:/dashboard";
    }

    /**
     * Il consenso ai referti acceso o spento, da «I tuoi consensi»: {@code acceso} è {@code true} o {@code false}, il resto
     * un 404. Spento, quelli salvati restano (29/11).
     */
    @PostMapping("/referti/coach")
    public String coach(@RequestParam("acceso") String on, RedirectAttributes redirect) {
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new NotFoundException("interruttore");
        }
        reports.coach(currentUser.get().id(), Boolean.parseBoolean(on), Instant.now());
        redirect.addFlashAttribute("reportCoachChanged", true);
        return "redirect:/consensi#consenso-referti";
    }

    /**
     * Il sì del pop-up dei referti mai concessi (29/11, come le letture del telefono): il consenso con il testo
     * della casella del foglio ({@code reports.consent.ask}), acceso ({@link MedicalReportService#consentToRead} riaccende
     * anche uno spento, se il modulo arriva da una pagina rimasta aperta: è comunque il sì dell'atleta). Si torna alla
     * pagina, con la riga che dice «Acceso ora ✓».
     */
    @PostMapping("/referti/consenso")
    public String grantFromTheSwitch(RedirectAttributes redirect) {
        reports.consentToRead(currentUser.get().id(), true, Instant.now());
        redirect.addFlashAttribute("reportCoachChanged", true);
        return "redirect:/consensi#consenso-referti";
    }

    /** Il modulo come bozza: ogni campo che non si legge diventa vuoto, e il servizio dice cosa manca. */
    static ReportDraft draftOf(Map<String, String> form) {
        BodyArea area = BodyArea.from(form.get("area")).orElse(null);
        return new ReportDraft(form.get("name"), MedicalReport.Kind.of(form.get("kind")), area,
                BodyArea.Side.from(form.get("side")).orElse(BodyArea.Side.NONE), dateOf(form.get("takenOn")),
                dateOf(form.get("reportedOn")), form.get("center"), form.get("body"), idOf(form.get("injury")),
                newInjuryOf(form));
    }

    /** The injury to open (13/12): its name when the box is ticked, "" for the zone's, null when it is not ticked. */
    static String newInjuryOf(Map<String, String> form) {
        if (!"true".equals(form.get("newInjury"))) {
            return null;
        }
        String name = form.get("newInjuryName");
        return name == null ? "" : TextLimits.clip(TextLimits.oneLine(name), TextLimits.INJURY_NAME);
    }

    private static LocalDate dateOf(String iso) {
        if (iso == null || iso.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(iso.strip());
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }

    private static UUID idOf(String id) {
        if (id == null) {
            return null;
        }
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

}
