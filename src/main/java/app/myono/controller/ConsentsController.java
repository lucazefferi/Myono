package app.myono.controller;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.model.PhoneRead;
import app.myono.model.UserAccount;
import app.myono.security.CurrentUserProvider;
import app.myono.service.HealthConsentService;
import app.myono.service.LabService;
import app.myono.service.UserService;

/**
 * «I tuoi consensi»: cosa Myono legge dal telefono, con un interruttore per ognuna, e cosa l'atleta ha accettato
 * iscrivendosi (23/10).
 *
 * <p>Era stata disegnata il 20/10 e approvata, e poi persa: al «Push su main» era partito un altro ramo. Rifatta dal mock
 * approvato, con le risposte di Luca: spegnere ferma solo la lettura (i dati arrivati restano, li cancella «Elimina
 * i dati importati»), e la pagina si apre da Sincronizzazioni («Gli switch solo su sincronizzazioni non da i tuoi
 * dati») e, dal 09/12, dal pop-up della novità sulla Home.
 */
@Controller
public class ConsentsController {

    private final HealthConsentService consents;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final LabService labs;
    /** I referti medici (20/11): il consenso e il ritiro; nullo nelle prove che costruiscono il controller a mano. */
    private app.myono.service.MedicalReportService medicalReports;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setMedicalReports(app.myono.service.MedicalReportService medicalReports) {
        this.medicalReports = medicalReports;
    }

    /** L'interruttore delle notifiche (27/11); nullo nelle prove che costruiscono il controller a mano. */
    private app.myono.service.push.PushDevices pushDevices;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPushDevices(app.myono.service.push.PushDevices pushDevices) {
        this.pushDevices = pushDevices;
    }

    public ConsentsController(HealthConsentService consents, UserService users, CurrentUserProvider currentUser,
            LabService labs) {
        this.labs = labs;
        this.consents = consents;
        this.users = users;
        this.currentUser = currentUser;
    }

    /**
     * The page. Back goes to the Salute card of Sincronizzazioni; opened with the Home's news pending, it marks the news
     * seen, says it this once and goes back to the Home (09/12). Opened from the first Home's «Scegli» it is the answer to
     * «Collega il telefono», with what is on when they leave.
     *
     * <p>{@code ?consenso=passi} la disegna con il pop-up di quella lettura aperto: è dove porta l'interruttore di una
     * lettura mai concessa senza script (25/10); con lo script il tocco lo apre sulla pagina. Così anche {@code analisi} e
     * {@code referti} senza consenso (29/11), e {@code ricerca} spenta (25/12). Una parola che non è un consenso mai dato non
     * apre niente.
     */
    @GetMapping("/consensi")
    public String page(@RequestParam(value = "consenso", required = false) String asking,
            @RequestParam(value = "da", required = false) String from, Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("back", "/connections#salute");
        putRows(userId, model);
        model.addAttribute("asking", asking);
        model.addAttribute("account", users.accountConsentOf(userId).orElse(null));
        model.addAttribute("policyVersion", UserAccount.POLICY_VERSION);
        // Le analisi (25/10) e i referti (20/11): un interruttore ciascuno, che è il consenso (29/11); si dà alla prima
        // lettura o dall'interruttore, e spento quello che è salvato resta.
        model.addAttribute("labConsent", labs.consent(userId).orElse(null));
        model.addAttribute("reportConsent", medicalReports == null ? null : medicalReports.consent(userId).orElse(null));
        // Le notifiche dei messaggi del coach (27/11): l'interruttore, acceso di default.
        model.addAttribute("pushOn", pushDevices == null || pushDevices.switchedOn(userId));
        boolean first = from != null && from.equals("home");
        if (first) {
            users.choosePhoneReads(userId);
        }
        boolean news = users.seeThePhoneReads(userId);
        model.addAttribute("phoneReadsNews", news);
        if (news || first) {
            model.addAttribute("back", "/dashboard");
        }
        return "user/consents";
    }

    /**
     * Accende ({@code acceso=true}) o spegne una lettura. Con lo script la risposta è la carta «Dal telefono», con la riga
     * toccata che dice «Spento ora ✓»: le calorie dipendono dai passi, e la carta intera porta anche la loro riga.
     * Senza, si torna alla pagina, con la stessa frase.
     *
     * <p>Una parola che non è una lettura è un 404, e {@code acceso} che non è {@code true} o {@code false} un 400: un
     * interruttore non si indovina.
     */
    @PostMapping("/consensi/{read}")
    public String switchTo(@PathVariable("read") String slug, @RequestParam("acceso") String on,
            HttpServletRequest request, Model model, RedirectAttributes redirect) {
        PhoneRead read = PhoneRead.ofSlug(slug).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        UUID userId = currentUser.get().id();
        consents.switchTo(userId, read, Boolean.parseBoolean(on), Instant.now());
        answeredFor(userId, read);
        if (request.getHeader("HX-Request") == null) {
            redirect.addFlashAttribute("changed", read);
            return "redirect:/consensi";
        }
        putRows(userId, model);
        model.addAttribute("changed", read);
        return "user/consents :: phone";
    }

    /**
     * «Collega il telefono» on the first Home (28/12): {@code si} agrees to every reading at once, {@code no} to none - the ones
     * agreed to before stop - and both are an answer, given once; «I tuoi consensi» changes it. After a yes the Home asks the
     * phone for its own permission.
     */
    @PostMapping("/consensi/tutti")
    public String all(@RequestParam("risposta") String answer, RedirectAttributes redirect) {
        if (!"si".equals(answer) && !"no".equals(answer)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        UUID userId = currentUser.get().id();
        if ("si".equals(answer)) {
            consents.grantAll(userId, Instant.now());
            redirect.addFlashAttribute("askPhone", Boolean.TRUE);
        } else {
            consents.switchAllOff(userId, Instant.now());
        }
        users.choosePhoneReads(userId);
        return "redirect:/dashboard";
    }

    /**
     * The research consent (25/12): {@code acceso=true} lets the Myono team study the athlete's plans without their name,
     * {@code false} takes it back. From the home's pop-up ({@code da=home}) the answer goes back to the home; from the switch,
     * to the row. Anything but {@code true} or {@code false} is a 400.
     */
    @PostMapping("/consensi/ricerca")
    public String research(@RequestParam("acceso") String on, @RequestParam(value = "da", required = false) String from,
            RedirectAttributes redirect) {
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        users.answerResearch(currentUser.get().id(), Boolean.parseBoolean(on));
        if ("home".equals(from)) {
            return "redirect:/dashboard";
        }
        redirect.addFlashAttribute("researchChanged", Boolean.TRUE);
        return "redirect:/consensi#consensi-ricerca";
    }

    /** The news of the beta (31/12), on or off. Anything but {@code true} or {@code false} is a 400. */
    @PostMapping("/consensi/novita")
    public String news(@RequestParam("acceso") String on, RedirectAttributes redirect) {
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        users.answerNews(currentUser.get().id(), Boolean.parseBoolean(on));
        redirect.addFlashAttribute("newsChanged", Boolean.TRUE);
        return "redirect:/consensi#consensi-novita";
    }

    /**
     * Le righe di «Dal telefono», e se i passi sono ancora da concedere: allora il pop-up delle calorie chiede anche loro,
     * perché viaggiano insieme ({@code consents.ask.energyWithSteps}).
     */
    private void putRows(UUID userId, Model model) {
        var rows = consents.phoneRows(userId);
        model.addAttribute("rows", rows);
        model.addAttribute("stepsNotGiven", rows.stream().anyMatch(row -> row.read() == PhoneRead.STEPS
                && row.state() == app.myono.dto.ConsentRow.State.NOT_GIVEN));
    }

    /**
     * Il sì del pop-up che si apre accendendo una lettura mai concessa (25/10): il consenso a quella lettura sola, e
     * accesa ({@link HealthConsentService#grantFrom}); per le calorie anche i passi. Si torna alla pagina, con la riga che
     * dice «Acceso ora ✓». Il GPS, che un consenso di Myono non ce l'ha, e il pilota spento sono un 404.
     */
    @PostMapping("/consensi/{read}/consenso")
    public String grantFrom(@PathVariable("read") String slug, RedirectAttributes redirect) {
        PhoneRead read = PhoneRead.ofSlug(slug).orElseThrow(() -> new app.myono.exception.NotFoundException("lettura"));
        UUID userId = currentUser.get().id();
        if (!consents.grantFrom(userId, read, Instant.now())) {
            throw new app.myono.exception.NotFoundException("lettura senza consenso");
        }
        answeredFor(userId, read);
        redirect.addFlashAttribute("changed", read);
        return "redirect:/consensi";
    }

    /** A reading of the phone chosen on this page is the answer to «Collega il telefono» too: the Home does not ask it again. */
    private void answeredFor(UUID userId, PhoneRead read) {
        if (read.consentScope() != null) {
            users.choosePhoneReads(userId);
        }
    }
}
