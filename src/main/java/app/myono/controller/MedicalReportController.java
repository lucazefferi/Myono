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
import app.myono.exception.NotFoundException;
import app.myono.model.BodyArea;
import app.myono.security.CurrentUserProvider;
import app.myono.service.MedicalReportService;
import app.myono.service.ReportVisionService;

/**
 * «Referti» (20/11): i referti medici divisi per zona, la pagina di uno, e il giro per caricarne uno.
 *
 * <p>Il giro è in tre passi, e solo l'ultimo scrive, come le analisi ({@link LabController}): <b>carica</b> ({@code ?carica}: le
 * foto o gli screenshot vanno al modello, con il consenso chiesto alla prima volta), <b>controlla</b> ({@code ?controlla}: il
 * testo letto torna in un foglio, e l'atleta corregge), <b>salva</b>. Quello che è stato letto sta nel flash e poi nel
 * modulo, mai nel database.
 *
 * <p>L'atleta viene dalla sessione, sempre; un referto si cerca con il suo id e l'atleta insieme, e un id non suo non apre
 * niente. Il coach li conosce tutti, senza un interruttore ({@code ReportFacts}).
 */
@Controller
public class MedicalReportController {

    private final MedicalReportService reports;
    private final ReportVisionService reader;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public MedicalReportController(MedicalReportService reports, ReportVisionService reader, PhotoUploadLimit photoLimit,
            PhotoIntake intake, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.reports = reports;
        this.reader = reader;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/referti")
    public String page(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("overview", reports.overview(userId, LocaleContextHolder.getLocale()));
        model.addAttribute("reportScanAvailable", reader.isAvailable());
        model.addAttribute("reportMaxPages", ReportVisionService.MAX_PAGES);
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
     * Legge le foto di un referto, e manda il testo al foglio «Controlla». Il consenso prima della lettura: la foto va al
     * fornitore del modello, e alla prima volta lo dice la casella del foglio ({@code consenso}), che il server scrive con il suo
     * momento.
     */
    @PostMapping("/referti/leggi")
    public String read(@RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(value = "consenso", required = false) String consent,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        return HtmxRedirect.answer(readAndHandOver(photos, "true".equals(consent), redirect), redirect, request, response);
    }

    private String readAndHandOver(List<MultipartFile> photos, boolean ticked, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if (!reports.consentToRead(userId, ticked, Instant.now())) {
            return refusedScan("reports.consent.needed", redirect);
        }
        if (photoLimit.blocks(userId, photos)) {
            return refusedScan("photo.error.tooMany", redirect);
        }
        PhotoIntake.Taken taken = intake.from(photos);
        if (taken.refused()) {
            return refusedScan(taken.errorKey(), redirect);
        }
        ReportVisionService.Read read = reader.read(userId, taken.images());
        if (read.errorKey() != null) {
            return refusedScan(read.errorKey(), redirect);
        }
        redirect.addFlashAttribute("reportSheet", reports.withTheLikelyInjury(userId, read.draft()));
        return "redirect:/referti?controlla#controlla";
    }

    /** Salva quello che l'atleta ha confermato, e si arriva sul referto appena nato. */
    @PostMapping("/referti")
    public String save(@RequestParam Map<String, String> form, RedirectAttributes redirect) {
        ReportDraft typed = draftOf(form);
        MedicalReportService.Saved saved = reports.save(currentUser.get().id(), typed, athlete.now().today(),
                LocaleContextHolder.getLocale());
        if (saved.errorKey() != null) {
            redirect.addFlashAttribute("reportSaveError", saved.errorKey());
            redirect.addFlashAttribute("reportSheet", typed);
            return "redirect:/referti?controlla#controlla";
        }
        redirect.addFlashAttribute("reportSaved", true);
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
        String errorKey = reports.edit(currentUser.get().id(), reportId, typed, athlete.now().today(),
                LocaleContextHolder.getLocale());
        if (errorKey != null) {
            redirect.addFlashAttribute("reportSaveError", errorKey);
            redirect.addFlashAttribute("reportSheet", typed);
            return "redirect:/referti/" + reportId + "?modifica#controlla";
        }
        redirect.addFlashAttribute("reportEdited", true);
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

    /** Ritira il consenso ai referti, e cancella tutto quello che era stato salvato. */
    @PostMapping("/referti/ritira")
    public String withdraw(RedirectAttributes redirect) {
        reports.withdraw(currentUser.get().id());
        redirect.addFlashAttribute("reportsWithdrawn", true);
        return "redirect:/consensi#consensi-referti";
    }

    /** Il modulo come bozza: ogni campo che non si legge diventa vuoto, e il servizio dice cosa manca. */
    static ReportDraft draftOf(Map<String, String> form) {
        BodyArea area = BodyArea.from(form.get("area")).orElse(null);
        return new ReportDraft(form.get("name"), MedicalReport.Kind.of(form.get("kind")), area,
                BodyArea.Side.from(form.get("side")).orElse(BodyArea.Side.NONE), dateOf(form.get("takenOn")),
                dateOf(form.get("reportedOn")), form.get("center"), form.get("body"), idOf(form.get("injury")));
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

    /** Una lettura che non è andata torna nel suo foglio, aperto, con la frase dentro: le foto vanno scelte di nuovo. */
    private static String refusedScan(String errorKey, RedirectAttributes redirect) {
        redirect.addFlashAttribute("reportScanError", errorKey);
        return "redirect:/referti?carica#carica";
    }
}
