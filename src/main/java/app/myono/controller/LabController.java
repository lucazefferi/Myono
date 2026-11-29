package app.myono.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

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

import app.myono.dto.LabReading;
import app.myono.dto.LabTrendView;
import app.myono.exception.NotFoundException;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LabService;
import app.myono.service.MedicalPaperReader;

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
    private final MedicalPaperReader reader;
    private final PaperUpload paper;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public LabController(LabService labs, MedicalPaperReader reader, PaperUpload paper, PhotoUploadLimit photoLimit,
            PhotoIntake intake, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.paper = paper;
        this.labs = labs;
        this.reader = reader;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/analisi")
    public String page(@RequestParam Map<String, String> asked, Model model, jakarta.servlet.http.HttpSession session) {
        UUID userId = currentUser.get().id();
        // Tornato qui senza un foglio da controllare: la parte di un caricamento che aspettava non salta fuori dopo.
        if (model.getAttribute("labSheet") == null) {
            paper.forget(session);
        }
        LabService.Overview overview = labs.overview(userId);
        model.addAttribute("overview", overview);
        model.addAttribute("labScanAvailable", reader.isAvailable());
        model.addAttribute("labToday", athlete.now().today().toString());
        model.addAttribute("labMaxPages", MedicalPaperReader.MAX_PAGES);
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
     * che non è di questo atleta, o non è un id, è un 404.
     *
     * <p>I fogli, uno alla volta: quello dei valori da aggiungere (letti o rifiutati, dal flash), poi {@code ?amano}
     * (lo stesso foglio con tre righe vuote), poi «+ Integra referto» ({@code ?integra}, o una lettura rifiutata), poi
     * «Modifica» ({@code ?modifica}, e {@code ?rinomina} dei collegamenti di prima), poi la penna di un valore
     * ({@code ?valore=id}).
     */
    @GetMapping("/analisi/referto/{id}")
    public String report(@PathVariable("id") String id, @RequestParam Map<String, String> asked, Model model) {
        UUID reportId = idOf(id);
        LabService.Report report = (reportId == null ? java.util.Optional.<LabService.Report>empty()
                : labs.report(currentUser.get().id(), reportId)).orElseThrow(() -> new NotFoundException("referto"));
        model.addAttribute("report", report);
        model.addAttribute("labScanAvailable", reader.isAvailable());
        model.addAttribute("labMaxPages", MedicalPaperReader.MAX_PAGES);
        // Un foglio arrivato dal flash è di questa voce solo se lo dice: uno di un'altra pagina non si apre qui.
        Object sheet = model.getAttribute("labSheet");
        if (sheet instanceof LabService.Sheet carried && !reportId.equals(carried.reportId())) {
            model.addAttribute("labSheet", null);
        }
        if (model.getAttribute("labSheet") == null && asked.containsKey("amano")) {
            model.addAttribute("labSheet", LabService.Sheet.blank(reportId));
        }
        String open = null;
        if (model.getAttribute("labSheet") != null) {
            open = "controlla";
        } else if (model.getAttribute("labScanError") != null || asked.containsKey("integra")) {
            open = "integra";
        } else if (model.getAttribute("labEditError") != null || asked.containsKey("modifica")
                || asked.containsKey("rinomina")) {
            open = "modifica";
        } else if (report.value(idOf(asked.get("valore"))) != null) {
            // La penna di un valore: il foglio di quel valore, solo se è di questa voce; dopo un rifiuto, com'era scritto.
            LabReading value = report.value(idOf(asked.get("valore")));
            model.addAttribute("labValue", value);
            if (model.getAttribute("labValueTyped") == null) {
                model.addAttribute("labValueRow", LabService.Row.of(value.line(), LocaleContextHolder.getLocale()));
            } else {
                model.addAttribute("labValueRow", model.getAttribute("labValueTyped"));
            }
            open = "valore";
        }
        model.addAttribute("labToday", athlete.now().today().toString());
        model.addAttribute("openSheet", open);
        return "labs/report";
    }

    /**
     * «+ Integra referto» con le foto (25/10): la lettura di sempre, e quello che ha letto torna nel foglio di controllo
     * di questa voce. La voce c'è, quindi il consenso c'è (ritirarlo cancella le voci): senza, non si legge.
     */
    @PostMapping("/analisi/referto/{id}/leggi")
    public String readMore(@PathVariable("id") String id,
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        UUID reportId = mineOrNotFound(id);
        String back = "/analisi/referto/" + reportId;
        UUID userId = currentUser.get().id();
        String view;
        String tooMany = PhotoIntake.overTheMost(photos, PhotoIntake.PAPER);
        if (tooMany != null) {
            // Prima del consenso e del tetto delle foto: più pagine di quelle che una lettura prende non si aprono (25/11).
            view = refusedMore(tooMany, back, redirect);
        } else if (!labs.consentToRead(userId, false, Instant.now())) {
            view = refusedMore("labs.consent.missing", back, redirect);
        } else if (photoLimit.blocks(userId, photos)) {
            view = refusedMore("photo.error.tooMany", back, redirect);
        } else {
            PhotoIntake.Taken taken = intake.from(photos, PhotoIntake.PAPER);
            MedicalPaperReader.Read read = taken.refused() ? null : reader.read(userId, taken.images());
            if (taken.refused()) {
                view = refusedMore(taken.errorKey(), back, redirect);
            } else if (read.errorKey() != null) {
                view = refusedMore(read.errorKey(), back, redirect);
            } else if (read.labs() == null) {
                // La lettura è una per analisi e referti (24/11): qui si aggiungono valori a una voce, e un referto
                // scritto non ne ha. Lo si dice, con dove caricarlo.
                reader.giveBack(read);
                view = refusedMore("paper.scan.error.notLabs", back, redirect);
            } else {
                redirect.addFlashAttribute("labSheet",
                        LabService.Sheet.adding(read.labs(), reportId, LocaleContextHolder.getLocale()));
                redirect.addFlashAttribute("labLeftOut", read.labs().leftOut());
                view = "redirect:" + back + "?controlla#controlla";
            }
        }
        return HtmxRedirect.answer(view, redirect, request, response);
    }

    /** Aggiunge alla voce i valori confermati, letti o scritti a mano; un esame che c'era è sostituito. */
    @PostMapping("/analisi/referto/{id}/integra")
    public String add(@PathVariable("id") String id, @RequestParam MultiValueMap<String, String> form,
            RedirectAttributes redirect) {
        UUID reportId = mineOrNotFound(id);
        List<LabService.Row> rows = rowsOf(form);
        LabService.Sheet sheet = new LabService.Sheet("", "", "", rows, readCount(form), reportId);
        LabService.Saved saved = labs.add(currentUser.get().id(), reportId, rows, Instant.now());
        if (saved.errorKey() != null) {
            redirect.addFlashAttribute("labSaveError", saved.errorKey());
            redirect.addFlashAttribute("labSheet", sheet);
            return "redirect:/analisi/referto/" + reportId + "?controlla#controlla";
        }
        redirect.addFlashAttribute("labAdded", sheet.kept());
        return "redirect:/analisi/referto/" + reportId;
    }

    /**
     * «+ Un altro esame» nel foglio scritto a mano: il foglio torna con quello che era stato scritto e una riga vuota in
     * più. Senza script: è un bottone del modulo stesso, e niente si salva.
     */
    @PostMapping("/analisi/referto/{id}/riga")
    public String oneMoreRow(@PathVariable("id") String id, @RequestParam MultiValueMap<String, String> form,
            RedirectAttributes redirect) {
        UUID reportId = mineOrNotFound(id);
        redirect.addFlashAttribute("labSheet",
                new LabService.Sheet("", "", "", rowsOf(form), readCount(form), reportId).withOneMoreRow());
        return "redirect:/analisi/referto/" + reportId + "?controlla#controlla";
    }

    /** Una voce di questo atleta, o un 404: un id non suo non apre, non legge e non scrive niente. */
    private UUID mineOrNotFound(String id) {
        UUID reportId = idOf(id);
        if (reportId == null || labs.report(currentUser.get().id(), reportId).isEmpty()) {
            throw new NotFoundException("referto");
        }
        return reportId;
    }

    /** Una lettura per «+ Integra referto» che non è andata: torna nel suo foglio, con la frase. */
    private static String refusedMore(String errorKey, String back, RedirectAttributes redirect) {
        redirect.addFlashAttribute("labScanError", errorKey);
        return "redirect:" + back + "?integra#integra";
    }

    /**
     * «Modifica» di una voce: il nome, la data dal calendario e il laboratorio (25/10). Un rifiuto torna nel foglio con
     * quello che era scritto e la frase; un id non suo non cambia niente. Risponde anche all'indirizzo di prima
     * ({@code /nome}), che una pagina aperta prima del rilascio manda ancora con il solo nome: la data e il laboratorio
     * che il modulo non manda arrivano nulli, e restano com'erano.
     */
    @PostMapping({"/analisi/referto/{id}/modifica", "/analisi/referto/{id}/nome"})
    public String edit(@PathVariable("id") String id, @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "takenOn", required = false) String takenOn,
            @RequestParam(value = "lab", required = false) String lab,
            @RequestParam(value = "notes", required = false) String notes, RedirectAttributes redirect) {
        UUID reportId = idOf(id);
        if (reportId == null) {
            throw new NotFoundException("referto");
        }
        String errorKey = labs.edit(currentUser.get().id(), reportId, name, takenOn, lab, notes, athlete.now().today());
        if (errorKey != null) {
            redirect.addFlashAttribute("labEditError", errorKey);
            redirect.addFlashAttribute("labEditTyped", new String[] {name, takenOn, lab, notes});
            return "redirect:/analisi/referto/" + reportId + "?modifica#modifica";
        }
        redirect.addFlashAttribute("labEdited", true);
        return "redirect:/analisi/referto/" + reportId;
    }

    /**
     * Un valore corretto dalla sua penna (25/10). La chiave e il nome letti la prima volta vengono dal database, non dal
     * modulo; un valore che non è di questa voce e di questo atleta è un 404.
     */
    @PostMapping("/analisi/referto/{id}/valore/{value}")
    public String editValue(@PathVariable("id") String id, @PathVariable("value") String value,
            @RequestParam MultiValueMap<String, String> form, RedirectAttributes redirect) {
        UUID reportId = mineOrNotFound(id);
        LabReading saved = valueOrNotFound(reportId, value);
        LabService.Row typed = new LabService.Row("", "", form.getFirst("name"), form.getFirst("value"),
                form.getFirst("unit"), form.getFirst("low"), form.getFirst("high"), false);
        String errorKey = labs.editValue(currentUser.get().id(), reportId, saved, typed);
        if (errorKey != null) {
            redirect.addFlashAttribute("labValueError", errorKey);
            redirect.addFlashAttribute("labValueTyped", typed);
            return "redirect:/analisi/referto/" + reportId + "?valore=" + saved.id() + "#valore";
        }
        redirect.addFlashAttribute("labValueSaved", true);
        return "redirect:/analisi/referto/" + reportId;
    }

    /** Toglie un valore solo dalla voce, dal suo foglio, con la conferma. */
    @PostMapping("/analisi/referto/{id}/valore/{value}/elimina")
    public String deleteValue(@PathVariable("id") String id, @PathVariable("value") String value,
            RedirectAttributes redirect) {
        UUID reportId = mineOrNotFound(id);
        LabReading saved = valueOrNotFound(reportId, value);
        if (labs.deleteValue(currentUser.get().id(), reportId, saved.id())) {
            redirect.addFlashAttribute("labValueDeleted", true);
        }
        return "redirect:/analisi/referto/" + reportId;
    }

    /** Un valore di questa voce, o un 404: la penna di un'altra voce, o di un altro atleta, non apre niente. */
    private LabReading valueOrNotFound(UUID reportId, String value) {
        UUID valueId = idOf(value);
        return labs.report(currentUser.get().id(), reportId).map(report -> report.value(valueId))
                .orElseThrow(() -> new NotFoundException("valore"));
    }

    /**
     * Legge le foto caricate da qui - analisi, un referto scritto, o tutti e due: il giro è uno per le due pagine
     * ({@link PaperUpload}, 24/11) - e manda ogni parte al suo foglio «Controlla». Il consenso prima della lettura: la
     * foto va al fornitore del modello, e alla prima volta lo dice la casella del foglio ({@code consenso}), che il
     * server scrive con il suo momento.
     */
    @PostMapping("/analisi/leggi")
    public String read(@RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(value = "consenso", required = false) String consent,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        return HtmxRedirect.answer(paper.handOver(PaperUpload.From.LABS, currentUser.get().id(), photos,
                "true".equals(consent), redirect, request.getSession()), redirect, request, response);
    }

    /**
     * Salva quello che l'atleta ha confermato. Il modulo arriva come mappa di elenchi: un campo ripetuto con un valore
     * solo («14,2») Spring lo spezzerebbe sulla virgola, se letto come {@code List<String>}.
     */
    @PostMapping("/analisi")
    public String save(@RequestParam MultiValueMap<String, String> form, RedirectAttributes redirect,
            jakarta.servlet.http.HttpSession session) {
        List<LabService.Row> rows = rowsOf(form);
        String name = form.getFirst("reportName");
        String takenOn = form.getFirst("takenOn");
        String lab = form.getFirst("lab");
        LocalDate today = athlete.now().today();
        LabService.Saved saved = labs.save(currentUser.get().id(), name, takenOn, lab, rows, today, Instant.now());
        if (saved.errorKey() != null) {
            redirect.addFlashAttribute("labSaveError", saved.errorKey());
            redirect.addFlashAttribute("labSheet", new LabService.Sheet(name == null ? "" : name,
                    takenOn == null ? "" : takenOn, lab == null ? "" : lab, rows, readCount(form), null));
            return "redirect:/analisi?controlla#controlla";
        }
        // Nelle stesse foto c'era anche un referto scritto: adesso il suo foglio (PaperUpload, 24/11).
        String next = paper.next(PaperUpload.From.LABS, currentUser.get().id(), redirect, session);
        if (next != null) {
            return next;
        }
        // Si arriva sulla voce appena nata: è lì che si vede quello che è stato salvato.
        redirect.addFlashAttribute("labSaved", rows.stream().filter(row -> !row.dropped() && !row.untouched()).count());
        return "redirect:/analisi/referto/" + saved.reportId();
    }

    /** L'andamento di un esame. Una chiave che questo atleta non ha è un 404, come un indirizzo scritto male. */
    @GetMapping("/analisi/{key}")
    public String analyte(@PathVariable("key") String key, Model model) {
        LabTrendView trend = labs.trend(currentUser.get().id(), key);
        if (trend.rows().isEmpty()) {
            throw new NotFoundException("esame");
        }
        model.addAttribute("trend", trend);
        model.addAttribute("labSteps", labs.steps(currentUser.get().id(), key));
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

    /**
     * Il sì del pop-up di «Analisi al coach» mai concesso (29/11, come le letture del telefono): il consenso con il testo
     * della casella del foglio ({@code labs.consent.ask}), e l'interruttore acceso, perché è quello che il tocco chiedeva.
     * Si torna alla pagina, con la riga che dice «Acceso ora ✓».
     */
    @PostMapping("/analisi/consenso")
    public String grantFromTheSwitch(RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        Instant now = Instant.now();
        labs.consentToRead(userId, true, now);
        labs.coach(userId, true, now);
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
