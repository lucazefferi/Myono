package app.hybrx.controller;

import app.hybrx.dto.WorkoutStart;
import app.hybrx.dto.PlanDraftView;
import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.ScannedSchedule;
import app.hybrx.dto.TypedSheet;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.dto.AthleteIntakeForm;
import app.hybrx.dto.GymBrief;
import app.hybrx.dto.GymBriefForm;
import app.hybrx.model.GymExperience;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymPlace;
import app.hybrx.model.GymSplit;
import app.hybrx.service.GymBuilder;
import app.hybrx.service.GymPlanWriter;
import app.hybrx.service.UserService;
import app.hybrx.service.ScheduleVisionService;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.WorkoutSessionService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The gym schedules: the library, the three ways to create one, the builder, and every edit to a
 * template.
 *
 * <p>Every edit answers in two ways, and the reason is the athlete's place on the page. A plain
 * form post replies with a redirect, which reloads the whole builder and jumps back to the top —
 * fine for a page with one form, wrong for a schedule where removing the third set of the fifth
 * exercise threw the athlete back to the plan's title. When the request comes from HTMX the
 * builder fragment alone comes back and is swapped in place, so the page does not move. Without
 * JavaScript the redirect is still the only sane answer to a form post: the sheet's commands come
 * back to the sheet, open, on the exercise just worked on ({@code ?modifica=true}, taglio 4a, 26/09);
 * the save comes back to the schedule to read. One thing does not survive it: without a script a
 * "+" or an "×" of the sheet sends only its own form, so what was typed and not saved is lost -
 * written down as not done (DECISIONI 2026-09-26 (4)).
 *
 * <p>A save the server refuses writes nothing and comes back as it was typed, with the sentence in
 * the sheet ({@link #handBack}): a value out of bounds used to be read as "nothing" and written over
 * what the set had (26/09).
 *
 * <p>No method takes a user id from the request. It always comes from the security context, and
 * the service reaches exercises and sets through the caller's own plan, so an id from somebody
 * else's schedule is simply not found (spec §7.6).
 *
 * <p>Running a schedule (Tracker) is a different aggregate with its own controller: once "Esegui"
 * copies the template into a session, this controller has nothing left to do with it.
 */
@Controller
public class TrainingPlanController {

    /**
     * The fragment every in-place edit answers with. Package-visible so that a test resolves the very
     * name the server returns ({@code ThePlanEditOpensWithoutAScriptTest}).
     */
    static final String BUILDER = "fragments/plan-builder :: builder";

    /**
     * The one line of error of the builder, above it and inside the edit sheet: in the model for
     * HTMX, as a flash attribute across the redirect for a plain form post. One name for both roads,
     * because the fragment reads one - and when the fragment's name changed for the full schedule
     * (scan S-109), the scan kept sending the old one without a script, and the page came back
     * without saying why.
     */
    private static final String BUILDER_ERROR = "builderError";

    /**
     * Il modulo del foglio respinto, in flash fino alla pagina che lo ridisegna com'era scritto
     * ({@link TypedSheet}). Nel modello, per il frammento HTMX, c'è gia' il foglio.
     */
    private static final String TYPED = "planTyped";

    /**
     * I due passi della creazione guidata, che una proposta di Hybrx rimpiazza in blocco: il
     * blocco, come nome di vista.
     *
     * <p><b>Senza parametri, e non e' un dettaglio di stile.</b> Era {@code steps(${draft})}, che
     * dentro una pagina funziona e come nome di vista no: li' Thymeleaf pretende parametri con il
     * nome — <i>"parameters in a view specification must be named"</i> — e su uno posizionale
     * solleva, cioe' questa risposta era un 500. HTMX su un 500 non scambia niente, quindi dopo
     * l'attesa la pagina restava identica: segnalato come <i>"parte l'animazione ma poi rimango
     * sulla stessa pagina"</i>. Il modello porta gia' {@code draft}, che e' come fanno gli altri
     * tredici frammenti restituiti dai controller qui dentro.
     */
    static final String PLAN_CREATE_STEPS = "fragments/plan-create :: steps";

    /** Dove torna una foto respinta: la sua carta di {@code /plans/new}, scelta, e il suo pannello. */
    private static final String PHOTO_REFUSED = "redirect:/plans/new?strada=foto#foto";

    /**
     * La proposta di più schede del builder, fra «Proponimi le schede» e «Crea le N schede» (04/10).
     *
     * <p>In sessione e non nel modulo: le schede da creare sono quelle che Hybrx ha scritto e la pagina ha
     * mostrato, non quelle che un modulo rimandato dice. Una sola per sessione, l'ultima: una proposta
     * nuova prende il posto della vecchia.
     */
    static final String BUILDER_PROPOSAL = "gymBuilderProposal";

    /** Quello che sta in sessione: le schede proposte e il brief da cui sono nate. */
    record BuilderProposal(List<GymPlanWriter.Day> days, GymBrief brief) {
    }

    private final TrainingPlanService plans;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final WorkoutSessionService sessions;
    private final ScheduleVisionService vision;
    private final GymPlanWriter writer;
    private final UserService users;
    private final GymBuilder builder;
    private final CurrentUserProvider currentUser;

    public TrainingPlanController(
            TrainingPlanService plans, WorkoutSessionService sessions,
            ScheduleVisionService vision, GymPlanWriter writer, UserService users,
            CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake,
            GymBuilder builder) {
        this.builder = builder;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.plans = plans;
        this.sessions = sessions;
        this.vision = vision;
        this.writer = writer;
        this.users = users;
        this.currentUser = currentUser;
    }

    /**
     * The library: one row per schedule, and the row «Me la scrive Hybrx» when the model is there.
     *
     * <p>The photo is not read from here any more: it is the third way of {@code /plans/new}, and
     * this page has no row for it (decisions of 26/09, D3: the mock does not have one, and at 360
     * points it did not fit).
     */
    @GetMapping("/plans")
    public String list(Model model) {
        model.addAttribute("plans", plans.all(currentUser.get().id()));
        // Without the model the row would lead to a card that is not drawn.
        model.addAttribute("writeAvailable", writer.isAvailable());
        return "plan/list";
    }

    /**
     * One schedule.
     *
     * <p>A schedule that is not the caller's produces the same redirect as one that never existed:
     * telling the two apart would confirm that somebody else's id is real.
     *
     * @param modifica {@code "true"} to send the edit sheet already open: that is where «Modifica
     *                 scheda» leads without a script, and where the sheet's commands come back to.
     *                 Anything else - absent, {@code false}, garbage - leaves it closed.
     */
    @GetMapping("/plans/{planId}")
    public String open(@PathVariable UUID planId,
            @RequestParam(required = false) String modifica,
            @RequestParam(name = "sostituisci", required = false) UUID sostituisci,
            @RequestParam(name = "collega", required = false) UUID collega, Model model) {
        UUID userId = currentUser.get().id();
        return plans.find(userId, planId)
                .map(plan -> {
                    model.addAttribute("plan", plan);
                    // Il foglio di modifica arriva aperto solo se lo si e' chiesto: "true" e
                    // nient'altro, cosi' ?modifica=false non apre (e un null non e' un 500).
                    model.addAttribute("editOpen", "true".equals(modifica));
                    // «Sostituisci» senza script: il collegamento porta qui, e il foglio arriva aperto. Con lo script
                    // lo stesso foglio arriva da similar(), dentro #trend-slot.
                    if (sostituisci != null && !"true".equals(modifica)) {
                        plans.swapsFor(userId, planId, sostituisci).ifPresent(swap -> model.addAttribute("swap",
                                new SwapSheet(planId, sostituisci, swap, language(), true)));
                    } else if (collega != null && !"true".equals(modifica)) {
                        // «Collega al catalogo» senza script, come «Sostituisci»: un foglio per volta.
                        plans.linkChoice(userId, planId, collega).ifPresent(choice -> model.addAttribute("linking",
                                new LinkSheet(planId, collega, choice, language(), true)));
                    }
                    // «collegato a: …» sotto gli esercizi che portano un nome loro (lotto 5).
                    model.addAttribute("catalogLinks", plans.linkLabels(plan, language()));
                    typedBack(plan, model);
                    // Gli andamenti dei carichi, per voce di scheda: "devo poter vedere il trend
                    // anche in modifica scheda". Una lettura sola per tutta la pagina, la stessa
                    // che fa la schermata dell'allenamento.
                    model.addAttribute("trends", sessions.loadTrendsOfPlan(userId, planId,
                            plan.exercises().stream().collect(java.util.stream.Collectors.toMap(
                                    app.hybrx.dto.PlanExerciseView::id,
                                    app.hybrx.dto.PlanExerciseView::name))));
                    /*
                      NIENTE "FATTELA SCRIVERE DA HYBRX" QUI. Stava in cima a questa pagina, chiusa,
                      su OGNI scheda - anche su quella che l'atleta apre da mesi per allenarsi, dove
                      l'unica cosa che serve e' il nome e gli esercizi. E per trovarla chi non aveva
                      ancora una scheda doveva prima crearne una vuota: la porta per chi parte da
                      zero era dietro alla cosa che non sapeva fare.

                      Adesso e' il primo passo della creazione guidata, dove la domanda "come la vuoi
                      fare" si pone davvero. Vedi plan/new.html.
                    */
                    return "plan/index";
                })
                .orElse("redirect:/plans");
    }

    /**
     * La creazione guidata, al primo passo.
     *
     * <p>Il modulo nasce vuoto: {@link PlanDraftView#blank()} e' un esercizio con una serie, cioe'
     * esattamente come si disegnava prima che Hybrx potesse proporre qualcosa. Il ripiego sta qui e
     * non nel template perche' cosi' il frammento dei due passi non ha nessun ramo fra "proposta" e
     * "vuoto" - cicla e basta.
     *
     * @param strada la carta scelta all'arrivo: {@code hybrx} dalla riga «Me la scrive Hybrx» di
     *               {@code /plans}, {@code foto} dal ritorno di una foto respinta. Scegliere la carta
     *               non chiama il modello: lo chiama «Scrivimela».
     */
    @GetMapping("/plans/new")
    public String newPlan(@RequestParam(required = false) String strada, Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("draft", PlanDraftView.blank());
        firstStep(userId, wayOf(strada), model);
        return "plan/new";
    }

    /**
     * Quello che serve al primo passo: le carte che ci sono, quella scelta, le tre domande.
     *
     * <p>Una carta che non puo' funzionare non si disegna - senza modello niente «Me la scrive
     * Hybrx», senza la lettura delle foto niente «Fotografa una scheda» - e quindi non si sceglie:
     * un radio scelto che non c'e' e' nessun radio scelto. Un'opzione che non puo' funzionare e'
     * peggio di un'opzione che non c'e'.
     */
    private void firstStep(UUID userId, String how, Model model) {
        boolean writeAvailable = writer.isAvailable();
        boolean scanAvailable = vision.isAvailable();
        model.addAttribute("writeAvailable", writeAvailable);
        model.addAttribute("scanAvailable", scanAvailable);
        boolean offered = ("hybrx".equals(how) && writeAvailable) || ("photo".equals(how) && scanAvailable);
        model.addAttribute("how", offered ? how : "own");
        // Le tre domande, gia' compilate con quello che era stato risposto l'ultima volta.
        model.addAttribute("intake", users.getIntake(userId));
        // Il builder (04/10): i giorni della settimana dopo con le finestre di «Stile di vita e orari» e
        // le altre sedute, gli avvisi, cosa sa gia' Hybrx, e le scelte. Solo dove la strada di Hybrx
        // c'e': senza modello sono letture per una carta che non si disegna.
        if (writeAvailable) {
            model.addAttribute("gymPage", builder.page(userId, LocaleContextHolder.getLocale()));
            model.addAttribute("gymSplits", GymSplit.values());
            model.addAttribute("gymFocuses", GymFocus.values());
            model.addAttribute("gymExperiences", GymExperience.values());
            model.addAttribute("gymPlaces", GymPlace.values());
            model.addAttribute("gymMinutes", GymBrief.MINUTES);
            if (!model.containsAttribute("gymForm")) {
                model.addAttribute("gymForm", new GymBriefForm());
            }
        }
    }

    /**
     * La strada che l'indirizzo chiede, in una delle tre parole del modulo ({@code own},
     * {@code hybrx}, {@code photo}).
     *
     * <p>Con {@code equals} su una costante, e non {@code List.of(...).contains(strada)} ne' uno
     * {@code switch}: tutti e due lanciano su un valore nullo, cioe' un 500 su {@code /plans/new}
     * senza parametri ({@code src/main/java/CLAUDE.md}). Nullo, vuoto o sconosciuto e' «la scrivo io».
     */
    private static String wayOf(String strada) {
        if ("hybrx".equals(strada)) {
            return "hybrx";
        }
        return "foto".equals(strada) ? "photo" : "own";
    }

    /**
     * "Scrivimela tu": Hybrx propone le schede del brief, e non ne scrive nessuna.
     *
     * <p>La differenza con il vecchio {@code /plans/{id}/write}, che scriveva la scheda e che non
     * c'e' piu', e' tutta qui: <b>non tocca il database</b>. Chiama {@link GymBuilder#propose} - la stessa
     * fase di proposta del coach in chat, con quello che l'atleta ha detto al builder - e rimanda la
     * proposta alla pagina: finche' non preme in fondo non esiste nessuna scheda.
     *
     * <p><b>Una o piu' schede</b> (04/10, Luca: <i>«il builder deve permettere di creare o una singola scheda
     * o piu' schede in base ai giorni selezionati»</i>). Una scheda arriva dentro ai campi dell'editor, come
     * prima, e si corregge prima di crearla. Piu' schede arrivano in linguette, una per giorno, e si creano
     * insieme ({@link #createProposed}); si correggono dopo, una per una, come ogni scheda. Fino al 04/10
     * questo modulo chiedeva un giorno solo, perche' gli altri non avrebbero avuto dove andare se non in
     * schede create alla cieca: adesso vanno nelle linguette, e l'atleta le vede prima.
     *
     * <p>Un brief senza giorni non chiama il modello: con lo script la frase torna nel passo dei giorni
     * ({@code HX-Retarget}), senza la pagina intera la ridisegna con la frase li'.
     *
     * <p>Risponde in due modi, come ogni altra cosa qui dentro: il frammento dei passi per HTMX,
     * la pagina intera per un invio normale - che e' quello che fa il {@code formaction} del bottone
     * quando JavaScript e' spento.
     */
    @PostMapping("/plans/new/draft")
    public String draftPlan(@ModelAttribute AthleteIntakeForm intake, @ModelAttribute("gymForm") GymBriefForm gym,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            HttpSession session, HttpServletResponse response) {

        UUID userId = currentUser.get().id();
        // Salvate prima di chiedere la scheda, non dopo: quello che l'atleta ha appena dichiarato e'
        // cio' attorno a cui la scheda va scritta, e deve sopravvivere alla richiesta comunque - un
        // provider che va in timeout non deve anche perdere l'infortunio che ha appena scritto.
        users.saveIntake(userId, intake);

        GymBriefForm.Read read = gym.read();
        if (read.errorKey() != null) {
            model.addAttribute("briefError", read.errorKey());
            if (htmx != null) {
                response.setHeader("HX-Retarget", "#plan-create-days-error");
                response.setHeader("HX-Reswap", "innerHTML");
                return "fragments/plan-create :: daysError";
            }
            model.addAttribute("draft", PlanDraftView.blank());
            firstStep(userId, "hybrx", model);
            return "plan/new";
        }

        GymBrief brief = read.brief();
        GymPlanWriter.Draft proposal = builder.propose(userId, brief);
        session.removeAttribute(BUILDER_PROPOSAL);
        // Le schede scritte senza il modello (il ripiego del catalogo) lo dicono in una riga: il perche' e' quello fisso.
        model.addAttribute("draftNotice", proposal.noticeKey());
        if (proposal.failed() || proposal.days().isEmpty()) {
            model.addAttribute("draft", PlanDraftView.blank());
            model.addAttribute("draftError", proposal.failed() ? proposal.errorKey() : null);
        } else if (proposal.days().size() == 1) {
            model.addAttribute("draft", firstDayOf(proposal));
            model.addAttribute("brief", brief);
        } else {
            session.setAttribute(BUILDER_PROPOSAL, new BuilderProposal(proposal.days(), brief));
            model.addAttribute("draft", PlanDraftView.blank());
            model.addAttribute("proposal", proposal.days());
            model.addAttribute("brief", brief);
        }
        if (brief.fitsTheDays(proposal.days().size())) {
            // La casella del calendario, e il giorno di ogni linguetta, corto e nella lingua di chi guarda: la
            // prima scheda è del primo giorno scelto, e così via (GymPlanWriter.briefBlock lo dice al modello
            // nello stesso ordine). Solo quando le schede sono quante chieste: GymBrief.fitsTheDays.
            model.addAttribute("calendarDays", dayNames(brief));
            model.addAttribute("calendarWeeks", GymBuilder.CALENDAR_WEEKS);
            model.addAttribute("cardDays", brief.days().stream()
                    .map(day -> day.getDisplayName(java.time.format.TextStyle.SHORT, LocaleContextHolder.getLocale()))
                    .toList());
        }
        if (htmx != null) {
            return PLAN_CREATE_STEPS;
        }
        // Senza script torna la pagina intera, quindi le servono anche le cose del primo passo: le
        // tre carte, e scelta quella di Hybrx, da cui la proposta e' partita.
        firstStep(userId, "hybrx", model);
        return "plan/new";
    }

    /** «martedì, giovedì e sabato»: i giorni del brief in una frase, nella lingua di chi guarda. */
    private static String dayNames(GymBrief brief) {
        java.util.Locale locale = LocaleContextHolder.getLocale();
        List<String> names = brief.days().stream()
                .map(day -> day.getDisplayName(java.time.format.TextStyle.FULL, locale))
                .toList();
        if (names.size() == 1) {
            return names.get(0);
        }
        String and = "it".equals(locale.getLanguage()) ? " e " : " and ";
        return String.join(", ", names.subList(0, names.size() - 1)) + and + names.get(names.size() - 1);
    }

    /** Il primo giorno proposto, che e' l'unico chiesto. */
    private static PlanDraftView firstDayOf(GymPlanWriter.Draft proposal) {
        GymPlanWriter.Day day = proposal.days().get(0);
        return new PlanDraftView(day.name(), day.summary(), day.exercises());
    }

    /**
     * Crea tutte le schede proposte dal builder, quelle che la pagina ha mostrato, e se l'atleta l'ha chiesto
     * le mette in calendario (04/10, Luca: «calendario sì»).
     *
     * <p>Le schede vengono dalla sessione, non dal modulo. Una proposta che non c'e' piu' - la sessione
     * scaduta, un'altra scheda gia' creata - riporta al builder con la frase, e non crea niente.
     */
    @PostMapping("/plans/new/all")
    public String createProposed(@ModelAttribute("gymForm") GymBriefForm gym, HttpSession session,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        Object stored = session.getAttribute(BUILDER_PROPOSAL);
        if (!(stored instanceof BuilderProposal proposal)) {
            redirect.addFlashAttribute("draftError", "plan.brief.error.expired");
            return "redirect:/plans/new?strada=hybrx";
        }
        GymBuilder.Created created = builder.createAll(userId, proposal.days(), proposal.brief(),
                gym.isGymCalendar());
        if (created.failed()) {
            redirect.addFlashAttribute("draftError", created.errorKey());
            return "redirect:/plans/new?strada=hybrx";
        }
        session.removeAttribute(BUILDER_PROPOSAL);
        redirect.addFlashAttribute("savedKey", created.sessions() > 0 ? "saved.plans.calendar" : "saved.plans");
        return "redirect:/plans";
    }

    /**
     * Crea la scheda dell'editor: scritta dall'atleta, o una sola proposta da Hybrx e corretta qui.
     *
     * <p>Dal builder (04/10) puo' anche metterla in calendario, nei giorni scelti: la casella c'e' solo
     * sotto una proposta di Hybrx, e i giorni sono quelli dei passi prima, che stanno nello stesso modulo.
     */
    @PostMapping("/plans/new")
    public String createStarted(
            @ModelAttribute PlanSaveForm form,
            @ModelAttribute("gymForm") GymBriefForm gym,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        return plans.createStarted(userId, form)
                .map(id -> {
                    GymBrief brief = gym.isGymCalendar() ? gym.read().brief() : null;
                    int sessions = brief == null ? 0 : builder.putOnTheCalendar(userId, List.of(id), brief);
                    redirect.addFlashAttribute("savedKey", sessions > 0 ? "saved.plan.calendar" : "saved.plan");
                    return "redirect:/plans/" + id;
                })
                .orElse("redirect:/plans");
    }

    @PostMapping("/plans")
    public String create(@RequestParam(required = false) String name) {
        return plans.create(currentUser.get().id(), name)
                .map(id -> "redirect:/plans/" + id)
                .orElse("redirect:/plans");
    }

    /**
     * The one Save on the page: the schedule's name, every exercise and every set at once.
     *
     * <p>It replaces a Save per row. A session of five exercises with four sets each was
     * twenty-six buttons, and the athlete had to remember which of them they had pressed - so the
     * complaint was always the same, that edits had not saved. The rename endpoint is gone with
     * them; there is nothing left that changes one field on its own.
     *
     * <p>The fields are not inside this form in the markup. They sit in the rows where they are
     * read, each carrying {@code form="plan-save"}, which is what lets the add and remove buttons
     * keep their own forms - a form inside a form is not valid HTML and the browser silently drops
     * the inner one.
     */
    @PostMapping("/plans/{planId}/save")
    public String save(@PathVariable UUID planId, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<TrainingPlanService.Refusal> refused =
                plans.saveAll(currentUser.get().id(), planId, form);
        if (refused.isPresent()) {
            return handBack(planId, form, refused.get(), htmx, model, redirect, response);
        }
        // "Scheda salvata", next to the button that was pressed. Asked for because the page comes
        // back looking exactly as it went - the fields already held what was typed - so there was
        // nothing on screen to tell the athlete the press had landed. Both routes are covered: the
        // model for the fragment HTMX swaps in, the flash for the redirect a browser without
        // scripting follows.
        model.addAttribute("savedKey", "saved.plan");
        redirect.addFlashAttribute("savedKey", "saved.plan");
        // Saved, the sheet closes: back to the schedule to read, without ?modifica.
        if (htmx == null) {
            return "redirect:/plans/" + planId;
        }
        return answer(planId, null, null, htmx, model, response);
    }

    /**
     * Salva quello che l'atleta ha scritto, prima di fare qualsiasi altra cosa al costruttore.
     *
     * <p>Con lo script «+ Aggiungi esercizio» risponde rimpiazzando il costruttore intero (il «+» e
     * le crocette delle serie e degli esercizi sono bozze nella pagina); senza, ogni comando risponde
     * con un redirect al foglio. Finche' non c'era questo, premerne uno buttava via tutto quello che
     * era stato digitato e non ancora salvato: <i>"risolvi il problema dei +, frecce ecc"</i>. Da
     * quando le serie nascono gia' compilabili il gesto naturale e' "scrivo, premo +, scrivo", che e'
     * esattamente la sequenza che perdeva.
     *
     * <p>I campi arrivano perche' il markup li allega con {@code hx-include}: il browser onora
     * l'attributo {@code form} e HTMX no, quindi senza quel selettore non partirebbero. Senza script
     * non partono comunque: il comando manda solo il suo modulo.
     *
     * <p>Tollerante per costruzione. Un comando arrivato senza campi — un browser senza script, una
     * richiesta a mano — non deve cancellare niente: senza il nome non si salva niente, e
     * {@code saveAll} lascia stare le righe che il modulo non nomina. Un modulo con un valore fuori
     * limite invece non si salva, e il comando non si fa: il foglio torna com'era scritto con la
     * frase ({@link #handBack}), invece di perdere il valore sotto un comando riuscito.
     *
     * @return perche' non si e' salvato, o vuoto (salvato, o niente da salvare)
     */
    private Optional<TrainingPlanService.Refusal> keepWhatWasTyped(UUID planId, PlanSaveForm form) {
        if (form == null || form.getName() == null) {
            return Optional.empty();
        }
        return plans.saveAll(currentUser.get().id(), planId, form);
    }

    /**
     * Un foglio respinto torna com'era scritto, e la frase si vede.
     *
     * <p>Niente e' stato scritto. La frase va in cima al costruttore e in cima al foglio
     * ({@code builderError}), l'esercizio del campo sbagliato arriva aperto, e il foglio si ridisegna
     * con i valori del modulo ({@link TypedSheet}). Il salva - con e senza script un invio vero - passa
     * dal flash e torna al foglio aperto ({@code ?modifica=true#plan-edit}); «+ Aggiungi esercizio»
     * con lo script torna nella risposta HTMX, e {@code riapri()} riapre il foglio. Era «Scheda
     * salvata» con il carico cancellato (verifica nel browser del taglio 4a, 26/09, D1).
     */
    private String handBack(UUID planId, PlanSaveForm form, TrainingPlanService.Refusal refusal,
            String htmx, Model model, RedirectAttributes redirect, HttpServletResponse response) {
        model.addAttribute(TYPED, form);
        model.addAttribute("openExerciseId", refusal.exerciseId());
        if (htmx == null) {
            redirect.addFlashAttribute(BUILDER_ERROR, refusal.messageKey());
            redirect.addFlashAttribute(TYPED, form);
            if (refusal.exerciseId() != null) {
                redirect.addFlashAttribute("openExerciseId", refusal.exerciseId());
            }
        }
        // L'ancora e' il foglio e non l'esercizio: la frase sta in cima al foglio, e un'ancora
        // sull'esercizio la lasciava sopra lo schermo (misurato a 360 e 390, 26/09). L'esercizio
        // arriva aperto dal flash.
        return answer(planId, null, refusal.messageKey(), htmx, model, response);
    }

    /** Il foglio com'era scritto, se il modello porta un modulo respinto ({@link #handBack}). */
    private static void typedBack(app.hybrx.dto.TrainingPlanView plan, Model model) {
        if (model.getAttribute(TYPED) instanceof PlanSaveForm typed) {
            model.addAttribute("typedSheet", TypedSheet.of(plan, typed));
        }
    }

    @PostMapping("/plans/{planId}/delete")
    public String delete(@PathVariable UUID planId) {
        plans.delete(currentUser.get().id(), planId);
        return "redirect:/plans";
    }

    /**
     * Imports a photographed schedule as a brand-new plan: the third way of {@code /plans/new}.
     *
     * <p>The slow vision request happens before the short database transaction that stores the
     * imported plan, so reading a photo never holds a connection from the application pool.
     *
     * <p>A refusal comes back where it was written: to the photo's card, chosen, with the sentence in
     * its panel ({@code #foto}). It used to come back to a fold of the library, which the redesign of
     * 26/09 took away.
     */
    @PostMapping("/plans/import")
    public String importPlan(
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        if (photoLimit.blocks(userId, photos)) {
            redirect.addFlashAttribute("scanError", "photo.error.tooMany");
            return PHOTO_REFUSED;
        }

        ScannedSchedule scanned = read(userId, photos);
        if (!scanned.isRead()) {
            if (scanned.messageKey() != null) {
                redirect.addFlashAttribute("scanError", scanned.messageKey());
            }
            return PHOTO_REFUSED;
        }

        return plans.createScanned(userId, scanned.exercises())
                .map(id -> "redirect:/plans/" + id)
                .orElseGet(() -> {
                    redirect.addFlashAttribute("scanError", "plan.scan.error.couldNotCreate");
                    return PHOTO_REFUSED;
                });
    }

    /*
      QUI C'ERA "SCRIVILA TU", e se n'e' andato con la carta che lo chiamava.

      Scriveva sulla scheda aperta: il primo giorno in fondo a quello che c'era gia' - da cui la
      spunta di conferma - e gli altri giorni come schede nuove. Adesso la proposta si chiede mentre
      la scheda si crea, non dopo averne creata una vuota, e non scrive niente finche' l'atleta non
      preme "Crea scheda": vedi draftPlan() qui sopra.

      GymPlanWriter.write resta, e non e' avanzo: la usa l'onboarding, che di schede ne crea davvero
      piu' di una in un colpo solo.
    */

    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     */
    private ScannedSchedule read(UUID userId, List<MultipartFile> photos) {
        PhotoIntake.Taken taken = intake.from(photos);
        if (taken.refused()) {
            return ScannedSchedule.unavailable(taken.errorKey());
        }
        if (taken.images().isEmpty()) {
            return ScannedSchedule.unavailable("plan.scan.error.noPhoto");
        }
        return vision.read(userId, taken.images());
    }

    /**
     * Crea un esercizio nuovo nella scheda: «Nuovo esercizio», con dentro una serie vuota.
     *
     * <p><b>Nessun campo</b>, ed e' tutta la richiesta: <i>"aggiungi esercizio deve creare
     * direttamente una nuova card con nome Nuovo esercizio con una serie vuota, se la apri puoi
     * modificarla"</i>. C'era un modulo - nome, note, un elenco di serie da comporre - cioe' un
     * secondo posto in cui si scrive un esercizio, diverso da quello in cui lo si modifica dieci
     * secondi dopo.
     *
     * <p>{@code keepWhatWasTyped} prima di tutto, come ogni comando di questa pagina: con lo script la
     * risposta rimpiazza il costruttore intero, quindi senza quella riga premere qui butterebbe via i
     * numeri scritti e non ancora salvati. Senza script i campi non partono con il comando, e quello
     * che era scritto e non salvato si perde comunque (la classe lo dice).
     */
    @PostMapping("/plans/{planId}/exercises")
    public String addExercise(@PathVariable UUID planId, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<TrainingPlanService.Refusal> refused = keepWhatWasTyped(planId, form);
        if (refused.isPresent()) {
            return handBack(planId, form, refused.get(), htmx, model, redirect, response);
        }
        UUID added = plans.addExercise(currentUser.get().id(), planId).orElse(null);
        if (added == null) {
            // A full schedule (scan S-109): nothing was added, and "saved" would say otherwise.
            if (htmx == null) {
                redirect.addFlashAttribute(BUILDER_ERROR, "plan.exercise.full");
            }
            return answer(planId, null, "plan.exercise.full", htmx, model, response);
        }
        model.addAttribute("savedKey", "saved.exercise");
        // La carta appena creata arriva APERTA - "e la card deve essere aperta" - e senza script la
        // risposta e' un redirect con l'ancora su di lei, e la stessa marca nel flash: l'ancora
        // porta alla piega, ma e' la marca che la apre. Deciso qui e non dallo script, cosi' la
        // regola e' una sola e vale su tutte e due le strade.
        model.addAttribute("openExerciseId", added);
        redirect.addFlashAttribute("openExerciseId", added);
        return answer(planId, added, null, htmx, model, response);
    }

    /**
     * Quello che il foglio «Sostituisci» mostra, con la lingua dei nomi e se l'ha aperto il server.
     *
     * @param pageOpen vero quando arriva con la pagina ({@code ?sostituisci=}): aperto, e la X è un collegamento
     */
    public record SwapSheet(UUID planId, UUID exerciseId, TrainingPlanService.Swap swap, String language,
            boolean pageOpen) {
    }

    /**
     * Quello che il foglio «Collega al catalogo» mostra.
     *
     * @param pageOpen vero quando arriva con la pagina ({@code ?collega=}): aperto, e la X è un collegamento
     */
    public record LinkSheet(UUID planId, UUID exerciseId, TrainingPlanService.LinkChoice choice, String language,
            boolean pageOpen) {
    }

    /**
     * Il foglio «Collega al catalogo» di un esercizio della scheda (05/10, lotto 5 del catalogo): gli esercizi del
     * catalogo più vicini al suo nome, calcolati da Java, e «Scollega» quando è collegato. Il nome resta quello
     * dell'atleta; il collegamento dice di quale esercizio si tratta, per lo storico e i record. Arriva dentro
     * {@code #trend-slot}, come «Sostituisci».
     */
    @GetMapping("/plans/{planId}/exercises/{exerciseId}/link")
    public String linkSheet(@PathVariable UUID planId, @PathVariable UUID exerciseId, Model model) {
        return plans.linkChoice(currentUser.get().id(), planId, exerciseId)
                .map(choice -> {
                    model.addAttribute("linking", new LinkSheet(planId, exerciseId, choice, language(), false));
                    return "fragments/link-exercise :: sheet";
                })
                .orElse("fragments/load-trend :: nothing");
    }

    /** Collega l'esercizio a quello scelto nel foglio, e torna alla scheda; un id che non si può scegliere, niente. */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/link")
    public String link(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @RequestParam(name = "catalogId", required = false) String catalogId, RedirectAttributes redirect) {
        boolean linked = plans.linkTo(currentUser.get().id(), planId, exerciseId, catalogId);
        redirect.addFlashAttribute(linked ? "savedKey" : "builderError",
                linked ? "saved.exercise.linked" : "plan.link.error");
        return "redirect:/plans/" + planId;
    }

    /** «Nessuno di questi»: l'esercizio resta libero, e torna alla scheda. */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/unlink")
    public String unlink(@PathVariable UUID planId, @PathVariable UUID exerciseId, RedirectAttributes redirect) {
        if (plans.unlink(currentUser.get().id(), planId, exerciseId)) {
            redirect.addFlashAttribute("savedKey", "saved.exercise.unlinked");
        }
        return "redirect:/plans/" + planId;
    }

    /** «it» o «en», la lingua della pagina: i nomi del catalogo si scrivono in quella. */
    private static String language() {
        return "en".equals(LocaleContextHolder.getLocale().getLanguage()) ? "en" : "it";
    }

    /**
     * Il foglio «Sostituisci» di un esercizio della scheda (05/10, lotto 4 del catalogo): fino a quattro esercizi dello
     * stesso movimento, calcolati da Java ({@code GymCandidates.similarTo}), nessuna chiamata al modello. Luca: <i>«al
     * massimo lo user poi può sostituirli con dei consigliati mostrati sotto, ovviamente simili»</i>. Arriva dentro
     * {@code #trend-slot}, come il trend; un esercizio senza collegamento al catalogo non ha il comando, e qui non ha
     * niente.
     */
    @GetMapping("/plans/{planId}/exercises/{exerciseId}/similar")
    public String similar(@PathVariable UUID planId, @PathVariable UUID exerciseId, Model model) {
        return plans.swapsFor(currentUser.get().id(), planId, exerciseId)
                .map(swap -> {
                    model.addAttribute("swap", new SwapSheet(planId, exerciseId, swap, language(), false));
                    return "fragments/replace-exercise :: sheet";
                })
                .orElse("fragments/load-trend :: nothing");
    }

    /**
     * Sostituisce l'esercizio con quello scelto nel foglio, e torna alla scheda. L'id lo controlla il servizio contro
     * i simili che il foglio ha proposto; un id che non lo è non scrive niente, e la pagina lo dice.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/replace")
    public String replace(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @RequestParam(name = "catalogId", required = false) String catalogId, RedirectAttributes redirect) {
        boolean replaced = plans.replace(currentUser.get().id(), planId, exerciseId, catalogId, language());
        redirect.addFlashAttribute(replaced ? "savedKey" : "builderError",
                replaced ? "saved.exercise.replaced" : "plan.replace.error");
        return "redirect:/plans/" + planId;
    }

    /**
     * Il foglio con l'andamento dei carichi di un esercizio della scheda.
     *
     * <p><i>"Devo poter vedere il trend anche in modifica scheda."</i> È lo stesso foglio che si
     * apre dalla schermata dell'allenamento, sullo stesso esercizio — a identificarlo è la voce di
     * scheda in tutti e due i casi — quindi il conto sta in un posto solo e le due pagine non
     * possono dire due cose diverse.
     */
    @GetMapping("/plans/{planId}/exercises/{exerciseId}/trend")
    public String loadTrend(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            Model model) {
        return sessions.loadTrendOfPlanExercise(currentUser.get().id(), planId, exerciseId)
                .map(trend -> {
                    model.addAttribute("trend", trend);
                    return "fragments/load-trend :: sheet";
                })
                .orElse("fragments/load-trend :: nothing");
    }

    /**
     * Saves a whole rearrangement of the library at once.
     *
     * <p>What the grip posts, and the same wire shape as the week's: one {@code place-<id>} field per
     * schedule, renumbered by the drag from the order they ended up in on the page. One post carries
     * the lot, so dragging three schedules is one save rather than three page loads.
     */
    @PostMapping("/plans/order")
    public String reorder(@RequestParam java.util.Map<String, String> fields) {
        plans.reorder(currentUser.get().id(), placesIn(fields));
        return "redirect:/plans";
    }

    /**
     * The place each schedule was dragged to, read out of the form.
     *
     * <p>A field that is not a schedule and a place that is not a number are both skipped rather than
     * refused: the schedule then keeps the place it has, and losing the athlete's whole rearrangement
     * because one field was malformed would be the wrong trade.
     */
    private static java.util.Map<UUID, Integer> placesIn(java.util.Map<String, String> fields) {
        java.util.Map<UUID, Integer> places = new java.util.HashMap<>();
        fields.forEach((name, value) -> {
            if (!name.startsWith("place-")) {
                return;
            }
            try {
                places.put(UUID.fromString(name.substring(6)), Integer.parseInt(value.strip()));
            } catch (RuntimeException unreadable) {
                // Not an id, or not a number. Nothing to do: the place it has stands.
            }
        });
        return places;
    }

    /**
     * Moves a whole schedule one place up or down the library.
     *
     * <p><i>"Metti tasto per spostare le schede anche qua, mi urta avere ordine sballato delle
     * lettere."</i> The list was ordered by the last edit, so A-Forza, B-Metabolico and C-Ipertrofia
     * came out C, A, B.
     *
     * <p>A plain post and a redirect rather than a swap: the library is the whole page, so there is
     * no fragment smaller than it to put back, and this way it works with scripts blocked.
     */
    @PostMapping("/plans/{planId}/move")
    public String movePlan(@PathVariable UUID planId, @RequestParam String direction) {
        plans.movePlan(currentUser.get().id(), planId, "up".equals(direction));
        return "redirect:/plans";
    }

    @PostMapping("/plans/{planId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<TrainingPlanService.Refusal> refused = keepWhatWasTyped(planId, form);
        if (refused.isPresent()) {
            return handBack(planId, form, refused.get(), htmx, model, redirect, response);
        }
        plans.removeExercise(currentUser.get().id(), planId, exerciseId);
        return answer(planId, null, null, htmx, model, response);
    }

    /**
     * The "+" under an exercise: one more blank set to fill in.
     *
     * <p>No fields left to take. The row of fields is the set itself now, so this only has to open
     * another one — the athlete types into the row that appears. With a script the "+" is a draft in
     * the page and never reaches here; this is the road without one, and it comes back with the
     * exercise open (the flash mark), or the new set would sit inside a closed fold.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/sets")
    public String addSet(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<TrainingPlanService.Refusal> refused = keepWhatWasTyped(planId, form);
        if (refused.isPresent()) {
            return handBack(planId, form, refused.get(), htmx, model, redirect, response);
        }
        boolean added = plans.addSet(currentUser.get().id(), planId, exerciseId);
        redirect.addFlashAttribute("openExerciseId", exerciseId);
        if (!added && htmx == null) {
            // Al tetto delle serie niente nasce, e il ritorno lo dice invece di tacere.
            redirect.addFlashAttribute(BUILDER_ERROR, "plan.set.full");
        }
        // Al tetto l'ancora e' il foglio, dove la frase sta in cima: sull'esercizio, venti serie piu'
        // giu', non si vedeva.
        return answer(planId, added ? exerciseId : null, added ? null : "plan.set.full", htmx, model, response);
    }

    /**
     * The "×" of a set. With a script it is a draft in the page too; without one it comes back to
     * its exercise, open (the flash mark), like the "+": landing on a closed fold would hide the
     * very list the athlete was editing.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/sets/{setId}/delete")
    public String removeSet(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<TrainingPlanService.Refusal> refused = keepWhatWasTyped(planId, form);
        if (refused.isPresent()) {
            return handBack(planId, form, refused.get(), htmx, model, redirect, response);
        }
        plans.removeSet(currentUser.get().id(), planId, exerciseId, setId);
        redirect.addFlashAttribute("openExerciseId", exerciseId);
        return answer(planId, exerciseId, null, htmx, model, response);
    }

    /**
     * "Esegui Scheda": copies the template into a fresh session and opens the Tracker on it.
     *
     * <p>Always a full navigation, even from HTMX: this one leaves the builder for a different
     * page, which is a redirect's job and not a swap's.
     *
     * <p>A schedule that is not the caller's sends the athlete back to the library rather than into
     * a broken tracker page. One without exercises goes back to itself, saying so: «Esegui» is off
     * there, and only a page opened before it was emptied, or a request by hand, gets here (26/09).
     *
     * <p>One workout at a time. Pressing "Esegui" with one already open is refused and says so, by
     * name, with the way back into it — a second tracker would be two sets of figures for one
     * afternoon, and the athlete would have to guess which one their notes belong to. The alert
     * carries the open workout itself rather than a message key, because "termina l'allenamento già
     * avviato" is only useful if it also says which one and how to reach it.
     */
    @PostMapping("/plans/{planId}/execute")
    public String execute(@PathVariable UUID planId, RedirectAttributes redirect) {
        WorkoutStart start = sessions.start(currentUser.get().id(), planId);
        if (start.started()) {
            return "redirect:/sessions/" + start.sessionId();
        }
        if (start.wasBlocked()) {
            redirect.addFlashAttribute("workoutAlreadyRunning", start.blockedBy());
        }
        if (start.planWasEmpty()) {
            // Alla scheda, dove si aggiunge il primo esercizio, con la frase in cima.
            redirect.addFlashAttribute(BUILDER_ERROR, "plan.run.empty");
            return "redirect:/plans/" + planId;
        }
        return "redirect:/plans";
    }

    /**
     * The builder in place for HTMX, a redirect for everyone else - and for HTMX on a plan that is not
     * there any more, {@code HX-Redirect} to the library, never a {@code redirect:}.
     *
     * <p>The redirect is for the commands of the edit sheet, and it comes back to the sheet, open
     * ({@code ?modifica=true}): without a script the sheet is a panel in the page, and landing on
     * the schedule to read with the panel gone would be the command undoing the reason it was
     * pressed. The query goes before the anchor, or it would be part of the anchor. The fragment for
     * HTMX comes back closed - with {@code open} it would be open and not modal, which
     * {@code checkin.css} hides with a script - and {@code riapri()} in app.js reopens it.
     *
     * @param exerciseId the exercise just worked on, so the redirect lands there rather than at
     *                   the top of a long schedule; null when the edit was not about one, and then
     *                   it lands on the sheet ({@code #plan-edit})
     * @param errorKey   i18n key to show above the builder and inside the sheet, or null
     * @param htmx       set by HTMX on requests it makes; absent for a plain form post
     * @return the view, or null when the answer is the {@code HX-Redirect} header alone
     */
    private String answer(UUID planId, UUID exerciseId, String errorKey, String htmx, Model model,
            HttpServletResponse response) {
        if (htmx != null) {
            // A plan that has just been deleted - in another tab, or on the phone - or was never the
            // caller's has no fragment to render. The browser is told to go to the library with
            // HX-Redirect and a 204: a redirect: was followed by the XHR, and the whole library, bar
            // and scripts included, landed inside #plan-builder (scan S-257).
            return plans.find(currentUser.get().id(), planId).map(plan -> {
                model.addAttribute("plan", plan);
                model.addAttribute(BUILDER_ERROR, errorKey);
                // «collegato a: …» resta sotto gli esercizi anche dopo uno scambio: senza, «Aggiungi esercizio» lo
                // toglieva da tutta la scheda (scan del ramo, 05/10). In memoria, nessuna query.
                model.addAttribute("catalogLinks", plans.linkLabels(plan, language()));
                typedBack(plan, model);
                return BUILDER;
            }).orElseGet(() -> {
                response.setHeader("HX-Redirect", "/plans");
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return null;
            });
        }
        String anchor = exerciseId == null ? "#plan-edit" : "#exercise-" + exerciseId;
        return "redirect:/plans/" + planId + "?modifica=true" + anchor;
    }
}
