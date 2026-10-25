package app.hybrx.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.LabTrendView;
import app.hybrx.exception.NotFoundException;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.LabService;
import app.hybrx.service.LabVisionService;

/**
 * «Le tue analisi» (25/10): le voci - ogni referto con il nome che l'atleta gli ha dato e la data -, la pagina di una
 * voce con i suoi valori, e l'andamento di ogni esame.
 *
 * <p><b>Ogni referto è una voce</b> (25/10, Luca: <i>«Ogni analisi deve diventare una voce con data e nome scelto da
 * utente, se clicca aprire pagina a parte con le analisi registrate»</i>): la pagina è l'elenco delle voci, e una voce si
 * apre a pagina intera ({@code /analisi/referto/{id}}), non in un foglio. Il nome lo propone il foglio di controllo
 * («Analisi del» e la data) e l'atleta lo cambia lì o dopo, dalla pagina della voce ({@code ?rinomina}).
 *
 * <p>Il giro è in tre passi, e solo l'ultimo scrive. <b>Carica</b> ({@code ?carica}): le foto vanno al modello, con il
 * consenso chiesto alla prima volta; <b>controlla</b> ({@code ?controlla}): quello che è stato letto torna in un foglio,
 * campo per campo, e l'atleta corregge e toglie; <b>salva</b>. Fra il secondo e il terzo quello che è stato letto sta nel
 * flash e poi nel modulo, mai nel database: un valore letto male e salvato senza che nessuno lo guardasse sarebbe un
 * punto falso in un grafico per anni.
 *
 * <p>I fogli si aprono anche dall'indirizzo, come quelli dell'alimentazione: senza script il comando è un collegamento, e
 * il server manda il foglio aperto. Un rifiuto torna nel suo foglio, con quello che era stato scritto.
 *
 * <p>L'atleta viene dalla sessione, sempre; un referto si cerca con il suo id e l'atleta insieme
 * ({@code LabRepository.ofReport}), e un id non suo non apre niente.
 */
@Controller
public class LabController {

    private final LabService labs;
    private final LabVisionService reader;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final MessageSource messages;

    public LabController(LabService labs, LabVisionService reader, PhotoUploadLimit photoLimit, PhotoIntake intake,
            CurrentUserProvider currentUser, CurrentAthlete athlete, MessageSource messages) {
        this.messages = messages;
        this.labs = labs;
        this.reader = reader;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/analisi")
    public String page(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        LabService.Overview overview = labs.overview(userId);
        model.addAttribute("overview", overview);
        model.addAttribute("labScanAvailable", reader.isAvailable());
        model.addAttribute("labToday", athlete.now().today().toString());
        model.addAttribute("labMaxPages", LabVisionService.MAX_PAGES);
        model.addAttribute("openSheet", sheetToOpen(model, asked));
        return "labs/index";
    }

    /**
     * Quale foglio arriva aperto: quello che è stato letto o rifiutato al salvataggio, poi un rifiuto della lettura o
     * l'indirizzo. Uno solo.
     */
    private static String sheetToOpen(Model model, Map<String, String> asked) {
        if (model.getAttribute("labSheet") != null) {
            return "controlla";
        }
        return model.getAttribute("labScanError") != null || asked.containsKey("carica") ? "carica" : null;
    }

    /**
     * La pagina di una voce: il nome, la data, il laboratorio e i valori per gruppo, ognuno con minimo e massimo. Un id
     * che non è di questo atleta, o non è un id, è un 404. {@code ?rinomina} apre il foglio del nome.
     */
    @GetMapping("/analisi/referto/{id}")
    public String report(@PathVariable("id") String id, @RequestParam Map<String, String> asked, Model model) {
        UUID reportId = idOf(id);
        LabService.Report report = (reportId == null ? java.util.Optional.<LabService.Report>empty()
                : labs.report(currentUser.get().id(), reportId)).orElseThrow(() -> new NotFoundException("referto"));
        model.addAttribute("report", report);
        model.addAttribute("openSheet",
                model.getAttribute("labRenameError") != null || asked.containsKey("rinomina") ? "rinomina" : null);
        return "labs/report";
    }

    /** Il nome nuovo di una voce. Vuoto torna nel foglio con la frase; un id non suo non cambia niente. */
    @PostMapping("/analisi/referto/{id}/nome")
    public String rename(@PathVariable("id") String id, @RequestParam(value = "name", required = false) String name,
            RedirectAttributes redirect) {
        UUID reportId = idOf(id);
        if (reportId == null) {
            throw new NotFoundException("referto");
        }
        String errorKey = labs.rename(currentUser.get().id(), reportId, name);
        if (errorKey != null) {
            redirect.addFlashAttribute("labRenameError", errorKey);
            return "redirect:/analisi/referto/" + reportId + "?rinomina#rinomina";
        }
        redirect.addFlashAttribute("labRenamed", true);
        return "redirect:/analisi/referto/" + reportId;
    }

    /**
     * Legge le foto di un referto, e manda quello che ha letto al foglio «Controlla i valori». Il consenso prima della
     * lettura: la foto va al fornitore del modello, e alla prima volta lo dice la casella del foglio
     * ({@code consenso}), che il server scrive con il suo momento.
     */
    @PostMapping("/analisi/leggi")
    public String read(@RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(value = "consenso", required = false) String consent,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        return HtmxRedirect.answer(readAndHandOver(photos, "true".equals(consent), redirect), redirect, request,
                response);
    }

    private String readAndHandOver(List<MultipartFile> photos, boolean ticked, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if (!labs.consentToRead(userId, ticked, Instant.now())) {
            return refusedScan("labs.consent.needed", redirect);
        }
        if (photoLimit.blocks(userId, photos)) {
            return refusedScan("photo.error.tooMany", redirect);
        }
        PhotoIntake.Taken taken = intake.from(photos);
        if (taken.refused()) {
            return refusedScan(taken.errorKey(), redirect);
        }
        LabVisionService.Read read = reader.read(userId, taken.images());
        if (read.errorKey() != null) {
            return refusedScan(read.errorKey(), redirect);
        }
        LocalDate today = athlete.now().today();
        LocalDate day = read.draft().takenOn() == null ? today : read.draft().takenOn();
        String proposed = messages.getMessage("labs.report.defaultName",
                new Object[] {day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))},
                LocaleContextHolder.getLocale());
        redirect.addFlashAttribute("labSheet",
                LabService.Sheet.of(read.draft(), proposed, today, LocaleContextHolder.getLocale()));
        return "redirect:/analisi?controlla#controlla";
    }

    /**
     * Salva quello che l'atleta ha confermato. Il modulo arriva come mappa di elenchi: un campo ripetuto con un valore
     * solo («14,2») Spring lo spezzerebbe sulla virgola, se letto come {@code List<String>}.
     */
    @PostMapping("/analisi")
    public String save(@RequestParam MultiValueMap<String, String> form, RedirectAttributes redirect) {
        List<LabService.Row> rows = rowsOf(form);
        String name = form.getFirst("reportName");
        String takenOn = form.getFirst("takenOn");
        String lab = form.getFirst("lab");
        LocalDate today = athlete.now().today();
        LabService.Saved saved = labs.save(currentUser.get().id(), name, takenOn, lab, rows, today, Instant.now());
        if (saved.errorKey() != null) {
            redirect.addFlashAttribute("labSaveError", saved.errorKey());
            redirect.addFlashAttribute("labSheet", new LabService.Sheet(name == null ? "" : name,
                    takenOn == null ? "" : takenOn, lab == null ? "" : lab, rows, readCount(form)));
            return "redirect:/analisi?controlla#controlla";
        }
        // Si arriva sulla voce appena nata: è lì che si vede quello che è stato salvato.
        redirect.addFlashAttribute("labSaved", rows.stream().filter(row -> !row.dropped()).count());
        return "redirect:/analisi/referto/" + saved.reportId();
    }

    /** L'andamento di un esame. Una chiave che questo atleta non ha è un 404, come un indirizzo scritto male. */
    @GetMapping("/analisi/{key}")
    public String analyte(@PathVariable("key") String key, Model model) {
        LabTrendView trend = labs.trend(currentUser.get().id(), key);
        if (trend.readings().isEmpty()) {
            throw new NotFoundException("esame");
        }
        model.addAttribute("trend", trend);
        return "labs/analyte";
    }

    /** Toglie un referto, con i suoi valori. Un id che non è suo non toglie niente, e si torna alla pagina lo stesso. */
    @PostMapping("/analisi/referto/{id}/elimina")
    public String deleteReport(@PathVariable("id") String id, RedirectAttributes redirect) {
        UUID reportId = idOf(id);
        if (reportId != null && labs.deleteReport(currentUser.get().id(), reportId)) {
            redirect.addFlashAttribute("labDeleted", true);
        }
        return "redirect:/analisi";
    }

    /** «Analisi al coach», da «I tuoi consensi»: {@code acceso} è {@code true} o {@code false}, il resto un 404. */
    @PostMapping("/analisi/coach")
    public String coach(@RequestParam("acceso") String on, RedirectAttributes redirect) {
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new NotFoundException("interruttore");
        }
        labs.coach(currentUser.get().id(), Boolean.parseBoolean(on), Instant.now());
        redirect.addFlashAttribute("labCoachChanged", true);
        return "redirect:/consensi#consensi-analisi";
    }

    /** Ritira il consenso alle analisi, e cancella tutto quello che era stato salvato. */
    @PostMapping("/analisi/ritira")
    public String withdraw(RedirectAttributes redirect) {
        labs.withdraw(currentUser.get().id());
        redirect.addFlashAttribute("labWithdrawn", true);
        return "redirect:/consensi#consensi-analisi";
    }

    /**
     * Le righe del foglio, dai campi ripetuti: la i-esima di ogni elenco è la i-esima riga, e {@code drop} porta gli
     * indici delle righe tolte. Al più {@link LabService#MAX_VALUES} più una: una in più basta al servizio per dire «troppi».
     */
    static List<LabService.Row> rowsOf(MultiValueMap<String, String> form) {
        List<String> names = form.getOrDefault("name", List.of());
        Set<String> dropped = Set.copyOf(form.getOrDefault("drop", List.of()));
        int count = Math.min(names.size(), LabService.MAX_VALUES + 1);
        List<LabService.Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rows.add(new LabService.Row(at(form, "key", i), at(form, "read", i), names.get(i), at(form, "value", i),
                    at(form, "unit", i), at(form, "low", i), at(form, "high", i), dropped.contains(String.valueOf(i))));
        }
        return rows;
    }

    private static String at(MultiValueMap<String, String> form, String field, int index) {
        List<String> values = form.getOrDefault(field, List.of());
        return index < values.size() ? values.get(index) : "";
    }

    private static int readCount(MultiValueMap<String, String> form) {
        try {
            return Math.max(0, Integer.parseInt(form.getFirst("letti") == null ? "0" : form.getFirst("letti")));
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }

    private static UUID idOf(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /** Una lettura che non è andata torna nel suo foglio, aperto, con la frase dentro: le foto vanno scelte di nuovo. */
    private static String refusedScan(String errorKey, RedirectAttributes redirect) {
        redirect.addFlashAttribute("labScanError", errorKey);
        return "redirect:/analisi?carica#carica";
    }
}
