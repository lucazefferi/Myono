package app.myono.controller;

import app.myono.dto.BodyWeightField;
import app.myono.dto.DisciplineChoice;
import app.myono.dto.GoalsForm;
import app.myono.dto.TextLimits;
import app.myono.model.AthleteGoal;
import app.myono.security.CurrentUserProvider;
import app.myono.service.UserService;
import app.myono.service.BodyComposition;
import app.myono.service.WeightGuardrail;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * What the athlete is training for.
 *
 * <p>No method takes a user id from the request. It comes from the security context every time, and
 * every read and write below is scoped by it — {@code UserGoalRepository} has no query that does not
 * carry the tenant id, so there is no path here that could return or change another athlete's goals
 * (spec §7.6). {@code GoalIsolationTest} holds that property.
 *
 * <p>A page rather than a modal. The section holds a dozen checkboxes, three numbers, a refusal that
 * has to be readable and a disclaimer that has to be read — that is a page, and a modal would put all
 * of it in a box the athlete has to dismiss to see anything else. It is reachable from the drawer, and
 * it has its own URL, which a modal would not.
 */
@Controller
public class GoalsController {

    private final UserService users;
    private final WeightGuardrail guardrail;
    private final BodyComposition body;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public GoalsController(UserService users, WeightGuardrail guardrail, BodyComposition body,
            CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.users = users;
        this.guardrail = guardrail;
        this.body = body;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /**
     * La pagina. Con {@code ?obiettivi} - qualunque valore - «Cosa alleni?» arriva aperta anche a chi ha già risposto: è
     * dove stanno gli obiettivi di ogni disciplina, e ci porta l'avviso «Scegli un obiettivo» della home (02/11).
     */
    @GetMapping("/goals")
    public String open(@RequestParam(name = "obiettivi", required = false) String goalsAsked, Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("form", users.getGoalsForm(userId));
        model.addAttribute("disciplinesAsked", goalsAsked != null);
        addContext(model, userId);
        return "user/goals";
    }

    /**
     * Il nome del campo dei km di una disciplina, con il suo indice nella lista del modulo: <b>qualunque
     * indice</b>, e senza gli zeri davanti. Il binder fa crescere la lista fino all'indice nominato e legge
     * {@code disciplines[001]} come la riga 1: con {@code \\d{1,2}} un «٦٢» scritto a mano all'indice 150
     * saltava la forma e si salvava come 62 (verifica del server, M1, 26/09).
     */
    private static final Pattern KM_FIELD = Pattern.compile("disciplines\\[0*(\\d+)]\\.weeklyKm");

    /**
     * Saves the selection.
     *
     * <p>A refusal re-renders the page with the athlete's own input still in the fields, rather than
     * redirecting: a guardrail that discards what you typed while telling you it was wrong makes the
     * correction harder than the mistake.
     *
     * <p><b>Prima si guarda la forma dei due numeri che si scrivono con la virgola</b> (26/09, taglio 6):
     * il peso target ({@link BodyWeightField}) e i km a settimana ({@link DisciplineChoice#unreadableKm}),
     * letti dal testo arrivato ({@code typed}) e non dal modulo, perché il convertitore dei decimali
     * legge anche quello che il campo non lascia partire («٦٢», «6.25e1», «+62»), e «abc» non entra in
     * un {@code BigDecimal}: prima era un 400. Quello che non si legge torna nel campo com'era scritto
     * ({@code goalsTyped}: il peso target per nome, i km per disciplina e non per indice, perché
     * {@link GoalsForm#complete} ricostruisce le righe), e un km sbagliato apre «Cosa alleni?», dove sta
     * il campo. E un modulo che non si è convertito ({@code binding}) non arriva mai a
     * {@code updateGoals}: è quello che scriverebbe discipline e obiettivi da un modulo a metà. I tipi
     * del modulo non cambiano: {@link GoalsForm} e {@link DisciplineChoice} sono anche dell'iscrizione.
     */
    @PostMapping("/goals")
    public String save(@ModelAttribute("form") GoalsForm form, BindingResult binding,
            @RequestParam Map<String, String> typed, Model model, RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        Map<String, String> unreadable = new LinkedHashMap<>();
        String refusal = null;
        String target = typed.get("targetWeightKg");
        if (BodyWeightField.unreadable(target)) {
            unreadable.put("targetWeightKg", BodyWeightField.forTheFlash(target));
            refusal = "goals.error.targetWeightInvalid";
        }
        boolean kmRefused = false;
        for (Map.Entry<String, String> field : typed.entrySet()) {
            Matcher km = KM_FIELD.matcher(field.getKey());
            if (km.matches() && DisciplineChoice.unreadableKm(field.getValue())) {
                // La disciplina della riga che il binder legge: l'indice senza gli zeri davanti.
                String sport = typed.getOrDefault("disciplines[" + km.group(1) + "].sport", "");
                String value = field.getValue();
                unreadable.put(sport, value.length() > TextLimits.WEEKLY_KM + 1
                        ? value.substring(0, TextLimits.WEEKLY_KM + 1) : value);
                kmRefused = true;
                refusal = refusal == null ? "goals.error.kmInvalid" : refusal;
            }
        }
        if (refusal == null && binding.hasErrors()) {
            refusal = "goals.error.unreadable";
        }
        if (refusal == null) {
            refusal = users.updateGoals(userId, form, app.myono.dto.AthleteDiscipline.Asked.NOTHING);
        }
        if (refusal != null) {
            // Rebuilt so the page has every goal in the vocabulary, whatever the request contained,
            // with the athlete's own ticks still on. Spring grows the posted list to reach whichever
            // indices it names, so re-rendering the object as it arrived can draw a form with holes
            // in it - which is exactly how this path first produced a 500 instead of a message.
            model.addAttribute("form", form.complete());
            model.addAttribute("errorKey", refusal);
            model.addAttribute("goalsTyped", unreadable);
            model.addAttribute("disciplinesRefused", kmRefused);
            addContext(model, userId);
            return "user/goals";
        }
        redirect.addFlashAttribute("successKey", "goals.saved");
        return "redirect:/goals";
    }

    /**
     * What the page needs besides the form.
     *
     * <p>The safe floor is computed here so a refusal can name a number: "that is too low" without one
     * is an argument the athlete cannot act on. It is null when the profile has no height, and the
     * page then says so and points at the profile instead.
     */
    private void addContext(Model model, UUID userId) {
        // From the per-request snapshot the layout already loaded. This page used to read the
        // athlete's row four times to render - the theme, the banners, the guardrail floor and the
        // current weight - which was every statement the page issued.
        var profile = athlete.profile().orElseGet(() -> users.getProfile(userId));
        model.addAttribute("minimumSafeWeightKg", guardrail.minimumSafeWeightKg(profile.heightCm()));
        // Da dove partono il − e il + del peso target quando il campo e' vuoto (24/10): il peso di adesso, scritto come si
        // legge («72,5»), o niente, e allora i due bottoni non fanno niente finche' non c'e' un numero.
        model.addAttribute("targetStepFrom", profile.weightKg() == null ? null
                : app.myono.dto.BodyWeightField.forInput(profile.weightKg(),
                        org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        // Drives the discreet reminder: the goals only mean something next to these three.
        model.addAttribute("profileIncomplete", profile.heightCm() == null
                || profile.weightKg() == null || profile.birthDate() == null);
        // Body recomposition is the one goal the scale cannot judge - the weight holds while the
        // composition moves - so it needs a body-fat figure to be reported on at all. When the
        // measurements for one are missing the page says which, rather than accepting the goal and
        // quietly having nothing to show against it.
        model.addAttribute("recompositionNeedsMeasurements",
                users.getGoals(userId).contains(AthleteGoal.BODY_RECOMPOSITION)
                        && body.bodyFatPercent(profile) == null);
        // "What do you train?" opens by itself for somebody who has not answered it yet, and stays
        // folded once they have.
        //
        // Asked for by Davide, and his reasoning is the whole rule: "deve essere la prima cosa che
        // utente seleziona quando inizia a usare app ma dopo non gli interessa se non quando andrà a
        // modificare qualcosa". It is the answer everything else on this page is measured against -
        // the weekly targets, the dashboard's percentage, the plan the coach writes - and it was at
        // the foot of a long page where he went looking for it and did not find it. So it is first,
        // and it is folded, and it is open exactly when it is empty.
        model.addAttribute("disciplinesUnset", users.getDisciplines(userId).isEmpty());
    }
}
