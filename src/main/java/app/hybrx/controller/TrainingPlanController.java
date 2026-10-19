package app.hybrx.controller;

import jakarta.servlet.http.HttpServletRequest;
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
import app.hybrx.model.SportType;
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
 * form post replies with a redirect, which reloads the whole page and jumps back to the top —
 * fine for a page with one form, wrong for a schedule where removing the third set of the fifth
 * exercise threw the athlete back to the plan's title. When the request comes from HTMX only what
 * changed comes back: nothing but the server's own corrections after a save, the card after a
 * command of the card, the schedule after adding, removing or moving an exercise. Without
 * JavaScript the redirect is still the only sane answer to a form post, and it lands on the card
 * just worked on ({@code #exercise-…}). Since 05/10 the schedule is edited where it is read (Luca:
 * «L'anteprima della scheda deve essere direttamente modificabile»): every card is a form of its
 * own, and a command of the card ("+ Aggiungi serie", the × of a set) is a submit of that form, so
 * what was typed is saved first, with or without a script.
 *
 * <p>A save the server refuses writes nothing and comes back as it was typed, with the sentence in
 * the card ({@link #handBack}): a value out of bounds used to be read as "nothing" and written over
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
     * The fragment the commands that change the whole page answer with. Package-visible so that a test
     * resolves the very name the server returns ({@code ThePlanIsEditedWhereItIsReadTest}).
     */
    static final String BUILDER = "fragments/plan-builder :: builder";

    /** La carta di un esercizio, dopo un suo comando, con il conto fuori banda. */
    static final String CARD_ANSWER = "fragments/plan-builder :: cardAnswer";

    /** Quello che un salvataggio riuscito porta indietro, fuori banda. */
    static final String SAVED_ANSWER = "fragments/plan-builder :: savedAnswer";

    /** La frase di un rifiuto, sola: va nel suo posto dentro alla carta. */
    static final String REFUSAL = "fragments/plan-builder :: refusal";

    /**
     * The one line of error of the builder: in the model for HTMX, as a flash attribute across the
     * redirect for a plain form post. One name for both roads, because the fragment reads one - and
     * when the fragment's name changed for the full schedule (scan S-109), the scan kept sending the
     * old one without a script, and the page came back without saying why.
     */
    private static final String BUILDER_ERROR = "builderError";
    /** La scheda letta da una foto, nel flash verso l'editor della creazione (19/10): non e' ancora salvata. */
    static final String SCANNED_DRAFT = "scannedDraft";
    /** Dove una scheda a blocchi e' stata rifiutata (19/10): il blocco, la sessione e quello che c'era scritto. */
    private static final String BUILDER_ERROR_WHERE = "builderErrorWhere";

    /**
     * La carta di cui e' il rifiuto, perche' la frase si legga li' e non in cima: nel modello e nel flash,
     * con {@link #BUILDER_ERROR}. Null quando il rifiuto e' del titolo o della scheda intera.
     */
    private static final String REFUSED_EXERCISE = "refusedExerciseId";

    /**
     * Il modulo respinto, in flash fino alla pagina che ridisegna la sua carta com'era scritta
     * ({@link TypedSheet}).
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
     * nuova prende il posto della vecchia. Dal 14/10 l'atleta ne cambia una alla volta con «Modifica o integra questa
     * scheda»: l'editor la rimanda, il server la rilegge ({@link TrainingPlanService#editedCard}) e la rimette qui al
     * suo posto.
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

    private final app.hybrx.service.ScheduleTemplates templates;

    public TrainingPlanController(
            TrainingPlanService plans, WorkoutSessionService sessions,
            ScheduleVisionService vision, GymPlanWriter writer, UserService users,
            CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake,
            GymBuilder builder,
            app.hybrx.service.ScheduleTemplates templates) {
        this.builder = builder;
        this.templates = templates;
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
     *
     * @param sport il filtro di uno sport; uno sport delle schede che la libreria non ha porta alla scheda nuova di
     *              quello sport (10/10), uno che non e' delle schede e' «Tutte»
     */
    @GetMapping("/plans")
    public String list(@RequestParam(name = "sport", required = false) String sport, Model model) {
        List<app.hybrx.dto.TrainingPlanView> library = plans.library(currentUser.get().id());
        // Il filtro degli sport (V149, mock A dell'08/10): le pastiglie degli sport che la libreria ha, quando sono
        // piu' di uno - un filtro con una scelta sola non filtra niente. Uno sport che non c'e' e' «Tutte».
        List<SportType> present = SportType.forSchedules().stream()
                .filter(choice -> library.stream().anyMatch(plan -> plan.sport() == choice)).toList();
        SportType chosen = present.stream().filter(choice -> choice.id().equals(sport)).findFirst().orElse(null);
        // Uno sport delle schede che la libreria non ha, da «Che allenamento fai?» (Ripetute, Hyrox, CrossFit): la scheda
        // nuova di quello sport. «Tutte» in silenzio mostrava la palestra a chi cercava un Hyrox (scan del lotto 1).
        Optional<SportType> missing = chosen != null ? Optional.empty()
                : SportType.forSchedules().stream().filter(choice -> choice.id().equals(sport)).findFirst();
        if (missing.isPresent()) {
            return "redirect:/plans/new?sport=" + missing.get().id();
        }
        model.addAttribute("sportFilter", chosen);
        model.addAttribute("plans", chosen == null ? library
                : library.stream().filter(plan -> plan.sport() == chosen).toList());
        model.addAttribute("groups", chosen == null ? groupsOf(library) : List.of());
        return "plan/list";
    }

    /**
     * Una carta per disciplina, con i suoi allenamenti e «Nuovo …» di quella disciplina (Luca, 12/10: «crea card con tutte
     * le discipline - palestra, corsa, Hyrox e poi tutte le altre sotto - e in ognuna metti le schede fatte per ogni
     * disciplina, e aggiungi la voce crea un nuovo allenamento per ogni disciplina»). Tutte le discipline delle schede,
     * anche quelle che non ne hanno ancora una: la carta vuota e' il posto dove si crea la prima.
     */
    static List<PlanGroup> groupsOf(List<app.hybrx.dto.TrainingPlanView> library) {
        return LIBRARY_ORDER.stream()
                .map(sport -> new PlanGroup(sport, library.stream().filter(plan -> plan.sport() == sport).toList()))
                .toList();
    }

    /** Palestra, corsa e Hyrox in cima (12/10), poi le altre nell'ordine di «Nuovo allenamento» ({@link SportType#forSchedules}). */
    static final List<SportType> LIBRARY_ORDER = libraryOrder();

    private static List<SportType> libraryOrder() {
        List<SportType> first = List.of(SportType.STRENGTH, SportType.RUNNING, SportType.HYROX);
        List<SportType> order = new java.util.ArrayList<>(first);
        SportType.forSchedules().stream().filter(sport -> !first.contains(sport)).forEach(order::add);
        return List.copyOf(order);
    }

    /** Una disciplina della libreria e i suoi allenamenti, nell'ordine della libreria. */
    public record PlanGroup(SportType sport, List<app.hybrx.dto.TrainingPlanView> plans) {
    }

    /**
     * One schedule.
     *
     * <p>A schedule that is not the caller's produces the same redirect as one that never existed:
     * telling the two apart would confirm that somebody else's id is real.
     *
     * <p>Since 05/10 the page is edited where it is read: there is no edit sheet, and a {@code ?modifica}
     * left in an old bookmark is simply ignored.
     *
     * @param riordina {@code "1"} for the order of the exercises - or of the blocks, on a schedule of another sport
     *                 (09/10) - with the grip and the arrows; anything else - absent, garbage - is the schedule
     */
    @GetMapping("/plans/{planId}")
    public String open(@PathVariable UUID planId,
            @RequestParam(required = false) String riordina,
            @RequestParam(name = "sostituisci", required = false) UUID sostituisci, Model model) {
        UUID userId = currentUser.get().id();
        return plans.find(userId, planId)
                .map(plan -> {
                    model.addAttribute("plan", plan);
                    model.addAttribute("reordering", "1".equals(riordina));
                    if (plan.usesBlocks()) {
                        return blocksPage(plan, model);
                    }
                    // «Sostituisci» senza script: il collegamento porta qui, e il foglio arriva aperto. Con lo script
                    // lo stesso foglio arriva da similar(), dentro #trend-slot.
                    if (sostituisci != null) {
                        plans.swapsFor(userId, planId, sostituisci).ifPresent(swap -> model.addAttribute("swap",
                                new SwapSheet(planId, sostituisci, swap, language(), true)));
                    }
                    typedBack(plan, model);
                    builderReads(userId, plan, model);
                    return "plan/index";
                })
                .orElse("redirect:/plans");
    }

    /**
     * «Nuova scheda», il primo passo: lo sport (09/10). Con una strada chiesta e' invece il passo «Come» della palestra,
     * la creazione guidata ({@link #newPlan(String, String, String, Model)}).
     *
     * @param strada la carta scelta all'arrivo: {@code hybrx} dalla riga «Me la scrive Hybrx» di
     *               {@code /plans}, {@code foto} dal ritorno di una foto respinta. Scegliere la carta
     *               non chiama il modello: lo chiama «Scrivimela».
     * @param scelto lo sport gia' scelto, quando si torna con «Indietro»
     */
    @GetMapping("/plans/new")
    public String newPlan(@RequestParam(required = false) String strada,
            @RequestParam(name = "scelto", required = false) String scelto, Model model) {
        // Una strada chiesta e' della palestra: «Me la scrive Hybrx» dalla libreria, il ritorno di una foto respinta.
        if (strada != null && !strada.isBlank()) {
            return newPlan(strada, SportType.STRENGTH.id(), null, model);
        }
        // Il primo passo (09/10, Luca: «la selezione dello sport deve essere lo step 1»): lo sport, e «Avanti» porta
        // al passo «Come» di quello sport. «Indietro» da li' torna qui con lo sport scelto (scelto=).
        model.addAttribute("sportStep", true);
        // L'ordine della libreria (12/10): palestra, corsa e Hyrox in cima, poi le altre.
        model.addAttribute("scheduleSports", LIBRARY_ORDER);
        model.addAttribute("scheduleSport", scheduleSport(scelto));
        // Lo sport da segnare tornando con «Indietro»; nessuno la prima volta (i collegamenti non hanno una scelta di partenza).
        model.addAttribute("chosenSport", scelto == null ? null : scheduleSport(scelto));
        return "plan/new";
    }

    /** Lo sport di una scheda dal suo id; uno che non e' di una scheda, o nessuno, e' la palestra. */
    private static SportType scheduleSport(String id) {
        return SportType.forSchedules().stream().filter(choice -> choice.id().equals(id))
                .findFirst().orElse(SportType.STRENGTH);
    }

    /**
     * Il secondo passo, «Come vuoi farla?», di uno sport (09/10), e per gli sport a blocchi anche il terzo. La palestra
     * e' la creazione guidata di sempre, con le tre strade; ogni altro sport ha «La scrivo io», che porta al passo
     * «Scheda» con le carte dei blocchi come quelle degli esercizi (Luca: «stessa grafica»), e «Fotografa una scheda»,
     * che lo riempie da una foto ({@link #importBlocks}). «Me la scrive Hybrx» c'e', spenta e «A breve»: per gli sport a
     * blocchi il modello non scrive ancora schede.
     *
     * <p>Un modello di Hybrx ({@code &modello=}), una foto letta o un rifiuto di {@link #createBlocks} (nel flash)
     * riaprono la pagina sul passo «Scheda» gia' riempito.
     *
     * @param sport l'id di {@link SportType} ({@code RUNNING}), dal primo passo
     */
    @GetMapping(value = "/plans/new", params = "sport")
    public String newPlan(@RequestParam(required = false) String strada, @RequestParam String sport,
            @RequestParam(name = "modello", required = false) String modello, Model model) {
        SportType chosen = scheduleSport(sport);
        UUID userId = currentUser.get().id();
        if (chosen.usesBlocks()) {
            model.addAttribute("scheduleSport", chosen);
            boolean scanAvailable = vision.isAvailable();
            model.addAttribute("scanAvailable", scanAvailable);
            model.addAttribute("how", scanAvailable && "photo".equals(wayOf(strada)) ? "photo" : "own");
            blocksStep(userId, chosen, modello, model);
            return "plan/new";
        }
        // Il modulo nasce vuoto: un esercizio con una serie, com'era prima che Hybrx potesse proporre qualcosa. Qui e
        // non nel template, cosi' il frammento dei due passi non ha un ramo fra "proposta" e "vuoto". Una foto letta
        // (19/10, nel flash) lo riempie, e la pagina si apre sul passo «Nome ed esercizi», con il nome da scrivere.
        if (model.getAttribute(SCANNED_DRAFT) instanceof PlanDraftView scanned) {
            model.addAttribute("draft", scanned);
            model.addAttribute("gymStart", 2);
        } else {
            model.addAttribute("draft", PlanDraftView.blank());
        }
        firstStep(userId, wayOf(strada), model);
        return "plan/new";
    }

    /**
     * L'indirizzo della pagina dei blocchi di una scheda nuova, che c'e' stata dalla mattina al pomeriggio del 09/10: una
     * pagina aperta allora porta al passo «Scheda» della creazione guidata, con il modello se l'aveva.
     */
    @GetMapping("/plans/new/blocks")
    public String newBlocks(@RequestParam(required = false) String sport,
            @RequestParam(name = "modello", required = false) String modello) {
        SportType chosen = scheduleSport(sport);
        return "redirect:/plans/new?sport=" + chosen.id()
                + (chosen.usesBlocks() && modello != null && !modello.isBlank() ? "&modello=" + modello.strip() : "");
    }

    /**
     * Il passo «Scheda» di uno sport a blocchi: le righe da scrivere - quelle del flash (una foto letta, un rifiuto), o
     * quelle di un modello di Hybrx (L6, riempite con i passi dell'atleta), o un blocco di lavoro vuoto - e se la pagina
     * si apre gia' su di lui. Niente si salva: la scheda nasce con «Crea scheda» ({@link #createBlocks}).
     */
    private void blocksStep(UUID userId, SportType sport, String modello, Model model) {
        app.hybrx.service.ScheduleTemplates.Template template = app.hybrx.service.ScheduleTemplates.find(sport, modello);
        boolean filled = model.containsAttribute("blocksTyped");
        if (!filled && template != null) {
            model.addAttribute("blocksTyped", templates.fill(userId, template, LocaleContextHolder.getLocale()));
            filled = true;
        }
        if (!filled) {
            app.hybrx.dto.PlanBlocksForm blank = new app.hybrx.dto.PlanBlocksForm();
            blank.setSport(sport.id());
            blank.getBlocks().add(app.hybrx.dto.PlanBlocksForm.BlockRow.uniform(
                    app.hybrx.model.TrainingPlanBlock.Kind.WORK, 1, null, null, null, null, null));
            model.addAttribute("blocksTyped", blank);
        }
        model.addAttribute("blocksStart", filled);
        model.addAttribute("scheduleTemplates", app.hybrx.service.ScheduleTemplates.Template.of(sport));
        model.addAttribute("scheduleTemplate", template);
        model.addAttribute("blockKinds", app.hybrx.model.TrainingPlanBlock.Kind.values());
        model.addAttribute("hyroxStations", app.hybrx.model.HyroxStation.values());
        model.addAttribute("mostBlocks", app.hybrx.model.TrainingPlan.MOST_BLOCKS);
        model.addAttribute("mostSets", app.hybrx.model.TrainingPlanBlock.MOST_SETS);
    }

    /**
     * Quello che serve al passo «Come» della palestra: le carte che ci sono, quella scelta, le tre domande.
     *
     * <p>Una carta che non puo' funzionare non si disegna - senza modello niente «Me la scrive
     * Hybrx», senza la lettura delle foto niente «Fotografa una scheda» - e quindi non si sceglie:
     * un radio scelto che non c'e' e' nessun radio scelto. Un'opzione che non puo' funzionare e'
     * peggio di un'opzione che non c'e'.
     */
    private void firstStep(UUID userId, String how, Model model) {
        // Lo sport scelto al primo passo: la creazione guidata e' della palestra.
        model.addAttribute("scheduleSport", SportType.STRENGTH);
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

        GymBriefForm.Read read = gym.read(times -> builder.chooseDays(userId, times));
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
            BuilderProposal stored = new BuilderProposal(proposal.days(), brief);
            session.setAttribute(BUILDER_PROPOSAL, stored);
            showProposal(stored, 0, model);
        }
        if (proposal.days().size() == 1) {
            calendarOf(brief, 1, model);
        }
        if (htmx != null) {
            return PLAN_CREATE_STEPS;
        }
        // Senza script torna la pagina intera, quindi le servono anche le cose del primo passo: le
        // tre carte, e scelta quella di Hybrx, da cui la proposta e' partita.
        firstStep(userId, "hybrx", model);
        return "plan/new";
    }

    /** Le schede proposte in linguette, con quella accesa: dopo la proposta, e tornando da «Modifica o integra». */
    private static void showProposal(BuilderProposal proposal, int tab, Model model) {
        model.addAttribute("draft", PlanDraftView.blank());
        model.addAttribute("proposal", proposal.days());
        model.addAttribute("proposalTab", tab);
        model.addAttribute("brief", proposal.brief());
        calendarOf(proposal.brief(), proposal.days().size(), model);
    }

    /**
     * La casella del calendario, e il giorno di ogni linguetta, corto e nella lingua di chi guarda: la prima scheda è del
     * primo giorno scelto, e così via (GymPlanWriter.briefBlock lo dice al modello nello stesso ordine). Solo quando le
     * schede sono quante chieste: GymBrief.fitsTheDays.
     */
    private static void calendarOf(GymBrief brief, int written, Model model) {
        if (!brief.fitsTheDays(written)) {
            return;
        }
        model.addAttribute("calendarDays", dayNames(brief));
        model.addAttribute("calendarWeeks", GymBuilder.CALENDAR_WEEKS);
        model.addAttribute("cardDays", brief.days().stream()
                .map(day -> day.getDisplayName(java.time.format.TextStyle.SHORT, LocaleContextHolder.getLocale()))
                .toList());
    }

    // ---------- «Modifica o integra questa scheda» (14/10) ----------

    /**
     * Apre una scheda della proposta nell'editor della creazione, quello con le serie RIP, KG e SEC come nell'esecuzione
     * (Luca, 14/10: <i>«comando per ogni scheda con scritto "modifica o integra questa scheda" che apre form uguale a
     * quello durante esecuzione per aggiungere esercizi rep e rest»</i>). La proposta resta in sessione: da qui si salva la
     * scheda o si torna alle linguette, e niente si crea finché non si premono tutte insieme.
     */
    @PostMapping("/plans/new/proposal/{index}/edit")
    public String editProposed(@PathVariable int index,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, HttpSession session,
            RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        if (!(session.getAttribute(BUILDER_PROPOSAL) instanceof BuilderProposal proposal)
                || index < 0 || index >= proposal.days().size()) {
            return expired(redirect, request, response);
        }
        editing(proposal, index, null, model);
        return answer(userId, htmx, model);
    }

    /**
     * Rimette nella proposta la scheda dell'editor, letta dal server ({@link TrainingPlanService#editedCard}), e torna alle
     * linguette su di lei. Un carico o un recupero che non si legge la lascia nell'editor com'era scritta, con la frase.
     */
    @PostMapping("/plans/new/proposal/{index}")
    public String saveProposed(@PathVariable int index, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, HttpSession session,
            RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        if (!(session.getAttribute(BUILDER_PROPOSAL) instanceof BuilderProposal proposal)
                || index < 0 || index >= proposal.days().size()) {
            return expired(redirect, request, response);
        }
        TrainingPlanService.EditedCard edited = TrainingPlanService.editedCard(form);
        GymPlanWriter.Day before = proposal.days().get(index);
        if (edited.refused()) {
            // Con lo script il carico e il recupero hanno la forma del server, e il browser non manda un valore che non
            // si legge: questo è l'invio senza script, o uno fatto a mano. La scheda torna com'era, con la frase.
            editing(proposal, index, edited.errorKey(), model);
            return answer(userId, htmx, model);
        }
        List<GymPlanWriter.Day> days = new java.util.ArrayList<>(proposal.days());
        days.set(index, new GymPlanWriter.Day(edited.name() == null ? before.name() : edited.name(), before.summary(),
                edited.exercises()));
        BuilderProposal changed = new BuilderProposal(List.copyOf(days), proposal.brief());
        session.setAttribute(BUILDER_PROPOSAL, changed);
        showProposal(changed, index, model);
        return answer(userId, htmx, model);
    }

    /** Torna alle linguette senza cambiare niente. */
    @PostMapping("/plans/new/proposal")
    public String backToProposal(@RequestParam(name = "proposalTab", required = false) Integer tab,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, HttpSession session,
            RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        if (!(session.getAttribute(BUILDER_PROPOSAL) instanceof BuilderProposal proposal)) {
            return expired(redirect, request, response);
        }
        int at = tab == null || tab < 0 || tab >= proposal.days().size() ? 0 : tab;
        showProposal(proposal, at, model);
        return answer(userId, htmx, model);
    }

    /** L'editor su una scheda della proposta, con la frase di un rifiuto se c'è. */
    private static void editing(BuilderProposal proposal, int index, String errorKey, Model model) {
        GymPlanWriter.Day day = proposal.days().get(index);
        model.addAttribute("draft", new PlanDraftView(day.name(), day.summary(), day.exercises()));
        model.addAttribute("editingCard", index);
        model.addAttribute("brief", proposal.brief());
        model.addAttribute("proposalError", errorKey);
    }

    /** I passi per HTMX, la pagina intera senza script, sulla strada di Hybrx. */
    private String answer(UUID userId, String htmx, Model model) {
        if (htmx != null) {
            return PLAN_CREATE_STEPS;
        }
        firstStep(userId, "hybrx", model);
        return "plan/new";
    }

    /**
     * Una proposta che non c'è più - la sessione scaduta, le schede già create: si torna al builder con la frase. A HTMX con
     * {@code HX-Redirect}, mai con un {@code redirect:} che l'XHR seguirebbe dentro ai passi.
     */
    private static String expired(RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request,
            HttpServletResponse response) {
        redirect.addFlashAttribute("draftError", "plan.brief.error.expired");
        return HtmxRedirect.answer("redirect:/plans/new?strada=hybrx", redirect, request, response);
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
                    GymBrief brief = gym.isGymCalendar()
                            ? gym.read(times -> builder.chooseDays(userId, times)).brief() : null;
                    int sessions = brief == null ? 0 : builder.putOnTheCalendar(userId, List.of(id), brief);
                    redirect.addFlashAttribute("savedKey", sessions > 0 ? "saved.plan.calendar" : "saved.plan");
                    return "redirect:/plans/" + id;
                })
                .orElse("redirect:/plans");
    }

    @PostMapping("/plans")
    public String create(@RequestParam(required = false) String name) {
        return plans.create(currentUser.get().id(), name, SportType.STRENGTH)
                .map(id -> "redirect:/plans/" + id)
                .orElse("redirect:/plans");
    }

    /**
     * Il salva di una scheda a blocchi: il nome, tutti i blocchi e il comando premuto, in un modulo solo (V149).
     *
     * <p>Con lo script (dal 09/10, come la scheda della palestra) la pagina si salva da sola uscendo da un campo, con
     * HTMX: risponde il conto fuori banda, o un 422 con la frase sotto al nome. Senza, il salva in fondo; e ogni comando -
     * «+ Aggiungi blocco», la X, le frecce - e' un bottone dello stesso modulo che parte con i campi, cosi' quello che
     * si era scritto non si perde, e ricarica la pagina. Un rifiuto senza HTMX torna com'era scritto, con la frase
     * ({@code blocksTyped}); niente e' scritto.
     */
    @PostMapping("/plans/{planId}/blocks")
    public String saveBlocks(@PathVariable UUID planId, @ModelAttribute app.hybrx.dto.PlanBlocksForm form,
            @RequestParam(name = "command", required = false) String command,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        Optional<String> refused = plans.saveBlocks(userId, planId, form, command);
        // Il salvataggio da solo, uscendo da un campo (09/10, come la carta della palestra): niente si ridisegna. Un
        // rifiuto e' la frase sola, sotto al nome (#plan-blocks-error); un salvataggio riuscito il conto fuori banda.
        if (htmx != null && (command == null || command.isBlank())) {
            if (refused.isPresent()) {
                response.setStatus(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY.value());
                response.setHeader("HX-Retarget", "#plan-blocks-error");
                response.setHeader("HX-Reswap", "innerHTML");
                model.addAttribute(BUILDER_ERROR, refused.get());
                model.addAttribute(BUILDER_ERROR_WHERE, form.getRefusedAt());
                return REFUSAL;
            }
            Optional<app.hybrx.dto.TrainingPlanView> saved = plans.find(userId, planId);
            if (saved.isEmpty()) {
                response.setHeader("HX-Redirect", "/plans");
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return null;
            }
            model.addAttribute("plan", saved.get());
            return "fragments/plan-blocks :: savedCount";
        }
        if (refused.isPresent()) {
            redirect.addFlashAttribute("blocksTyped", form);
            redirect.addFlashAttribute(BUILDER_ERROR, refused.get());
            redirect.addFlashAttribute(BUILDER_ERROR_WHERE, form.getRefusedAt());
            return "redirect:/plans/" + planId + "#blocchi";
        }
        if (command == null || command.isBlank()) {
            redirect.addFlashAttribute("blocksSaved", true);
        }
        return "redirect:/plans/" + planId + "#blocchi";
    }

    /**
     * «Crea scheda» di uno sport a blocchi: la scheda nasce con i blocchi scritti. Un rifiuto torna al passo «Scheda»
     * com'era scritto, con la frase, e niente e' creato. Il comando ({@code command}) lo mandava la pagina dei blocchi
     * di una scheda nuova, fino al 09/10: una pagina aperta allora lo manda ancora, e si applica dopo.
     */
    @PostMapping("/plans/new/blocks")
    public String createBlocks(@ModelAttribute app.hybrx.dto.PlanBlocksForm form,
            @RequestParam(name = "command", required = false) String command, RedirectAttributes redirect) {
        TrainingPlanService.BlocksCreated created = plans.createBlocks(currentUser.get().id(), form, command);
        if (created.refusal() != null) {
            redirect.addFlashAttribute("blocksTyped", form);
            redirect.addFlashAttribute(BUILDER_ERROR, created.refusal());
            redirect.addFlashAttribute(BUILDER_ERROR_WHERE, form.getRefusedAt());
            return "redirect:/plans/new?sport=" + scheduleSport(form.getSport()).id() + "#blocchi";
        }
        if (created.planId() == null) {
            return "redirect:/plans";
        }
        if (command == null || command.isBlank()) {
            redirect.addFlashAttribute("blocksSaved", true);
        }
        return "redirect:/plans/" + created.planId() + "#blocchi";
    }

    /**
     * La pagina di una scheda a blocchi salvata: le righe da scrivere sono quelle del rifiuto, se torna da un rifiuto, o
     * i blocchi salvati scritti come si leggono ({@code PlanBlockView}); una scheda senza blocchi ne ha uno di lavoro
     * vuoto, con una serie. Una scheda nuova non passa
     * di qui dal 09/10: e' il passo «Scheda» della creazione guidata ({@link #blocksStep}).
     */
    private String blocksPage(app.hybrx.dto.TrainingPlanView plan, Model model) {
        model.addAttribute("plan", plan);
        if (!model.containsAttribute("blocksTyped")) {
            app.hybrx.dto.PlanBlocksForm typed = new app.hybrx.dto.PlanBlocksForm();
            typed.setName(plan.name());
            typed.setSport(plan.sport().id());
            if (plan.blocks().isEmpty()) {
                typed.getBlocks().add(app.hybrx.dto.PlanBlocksForm.BlockRow.uniform(
                        app.hybrx.model.TrainingPlanBlock.Kind.WORK, 1, null, null, null, null, null));
            }
            for (app.hybrx.dto.PlanBlockView block : plan.blocks()) {
                app.hybrx.dto.PlanBlocksForm.BlockRow row = new app.hybrx.dto.PlanBlocksForm.BlockRow();
                row.setId(block.id());
                row.setKind(block.kind().name());
                row.setMeasure(block.mode().name());
                row.setStation(block.station() == null ? null : block.station().name());
                row.setRecovery(block.recovery() == null ? null : block.recovery().name());
                for (app.hybrx.dto.PlanBlockView.SetView set : block.sets()) {
                    app.hybrx.dto.PlanBlocksForm.SetRow typedSet = new app.hybrx.dto.PlanBlocksForm.SetRow();
                    typedSet.setAmount(set.amountForInput());
                    typedSet.setTarget(set.target());
                    typedSet.setRecovery(set.recoveryForInput());
                    row.getSets().add(typedSet);
                }
                typed.getBlocks().add(row);
            }
            model.addAttribute("blocksTyped", typed);
        }
        model.addAttribute("blockKinds", app.hybrx.model.TrainingPlanBlock.Kind.values());
        model.addAttribute("hyroxStations", app.hybrx.model.HyroxStation.values());
        model.addAttribute("mostBlocks", app.hybrx.model.TrainingPlan.MOST_BLOCKS);
        model.addAttribute("mostSets", app.hybrx.model.TrainingPlanBlock.MOST_SETS);
        return "plan/blocks";
    }

    /**
     * Il salvataggio di un modulo della scheda: una carta - un esercizio e le sue serie - o il titolo.
     *
     * <p>Dal 05/10 la scheda si modifica dove si legge (Luca: <i>«l'anteprima della scheda deve essere direttamente
     * modificabile»</i>), e ogni carta si salva da sola uscendo da un campo, come nel tracker: con lo script la
     * risposta non ridisegna niente, e porta fuori banda solo quello che il server ha cambiato e lo schermo non sa
     * ({@link #savedAnswer}).
     *
     * <p><b>Un comando della carta arriva qui</b>, con i campi: «+ Aggiungi serie» ({@code command=addSet}) e la X di
     * una serie ({@code command=removeSet:<id>}). Un endpoint solo, come lo «+» del tracker: se il browser perde il
     * bottone premuto la richiesta e' un salvataggio, mai un'altra azione (critica dell'architetto, 05/10). Prima si
     * salvano i campi - senza script partono con il comando - poi il comando; la riga della serie tolta non si legge
     * nemmeno, cosi' un carico sbagliato proprio li' non ferma la X.
     *
     * <p>Un valore che il server non prende rifiuta la carta intera, e niente e' scritto ({@link #handBack}).
     */
    @PostMapping("/plans/{planId}/save")
    public String save(@PathVariable UUID planId, @ModelAttribute PlanSaveForm form,
            @RequestParam(name = "command", required = false) String command,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        PlanSaveForm.ExerciseRow row = form.getExercises().isEmpty() ? null : form.getExercises().get(0);
        UUID exerciseId = row == null ? null : row.getId();
        boolean addSet = "addSet".equals(command) && exerciseId != null;
        UUID removeSet = exerciseId == null ? null : setToRemove(command);
        if (removeSet != null && row.getSets() != null) {
            row.getSets().removeIf(set -> set != null && removeSet.equals(set.getId()));
        }
        Optional<TrainingPlanService.Refusal> refused = plans.saveAll(userId, planId, form);
        if (refused.isPresent()) {
            return handBack(planId, form, refused.get(), htmx, model, redirect, response);
        }
        // Al tetto delle serie niente nasce, e la carta lo dice invece di tacere.
        String full = addSet && !plans.addSet(userId, planId, exerciseId) ? "plan.set.full" : null;
        if (removeSet != null) {
            plans.removeSet(userId, planId, exerciseId, removeSet);
        }
        boolean commanded = addSet || removeSet != null;
        if (htmx == null) {
            if (full != null) {
                redirect.addFlashAttribute(BUILDER_ERROR, full);
                redirect.addFlashAttribute(REFUSED_EXERCISE, exerciseId);
            } else {
                redirect.addFlashAttribute("savedKey", "saved.plan");
            }
            return "redirect:/plans/" + planId + anchorOf(exerciseId);
        }
        return plans.find(userId, planId).map(plan -> {
            model.addAttribute("plan", plan);
            if (exerciseId == null || plan.exercises().stream().noneMatch(one -> one.id().equals(exerciseId))) {
                // Il titolo, o un esercizio tolto da un'altra scheda aperta: niente da dire fuori dalla frase vuota.
                return savedAnswer(model, null, false, java.util.Set.of(), java.util.Set.of());
            }
            int at = 0;
            while (!plan.exercises().get(at).id().equals(exerciseId)) {
                at++;
            }
            app.hybrx.dto.PlanExerciseView exercise = plan.exercises().get(at);
            if (!commanded) {
                return savedAnswer(model, exercise, !exercise.name().equals(row.getName()), filledRests(row, exercise),
                        filledWeights(row, exercise));
            }
            model.addAttribute("exercise", exercise);
            model.addAttribute("number", at + 1);
            model.addAttribute("trends", sessions.loadTrendsOfPlan(userId, plan));
            if (full != null) {
                model.addAttribute(BUILDER_ERROR, full);
                model.addAttribute(REFUSED_EXERCISE, exerciseId);
            }
            // La carta sola, al posto di se stessa: le altre non si toccano, e in una si puo' star scrivendo.
            response.setHeader("HX-Retarget", "#exercise-" + exerciseId);
            response.setHeader("HX-Reswap", "outerHTML");
            return CARD_ANSWER;
        }).orElseGet(() -> goneToTheLibrary(response));
    }

    /** La serie della X premuta, o null: un comando che non lo e', o un id storto, non toglie niente. */
    private static UUID setToRemove(String command) {
        if (command == null || !command.startsWith("removeSet:")) {
            return null;
        }
        try {
            return UUID.fromString(command.substring("removeSet:".length()));
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * Quello che un salvataggio riuscito porta indietro: la frase di rifiuto svuotata, e fuori banda il nome se il
     * server l'ha portato al nome standard, i recuperi e i carichi che ha riempito, e la porta di «Sostituisci», che
     * segue il nome.
     */
    private String savedAnswer(Model model, app.hybrx.dto.PlanExerciseView exercise, boolean nameChanged,
            java.util.Set<UUID> filledRests, java.util.Set<UUID> filledWeights) {
        model.addAttribute("exercise", exercise);
        model.addAttribute("nameChanged", nameChanged);
        model.addAttribute("filledRests", filledRests);
        model.addAttribute("filledWeights", filledWeights);
        return SAVED_ANSWER;
    }

    /**
     * Le serie mandate senza carico che ne hanno uno salvato: i chili dell'ultima volta, messi dal server quando la carta
     * «Nuovo esercizio» ha preso il nome di un esercizio gia' fatto. Si confronta il numero e non il testo: «62.5»
     * mandato e «62,5» salvato sono lo stesso carico, e riscriverlo nella scatola sarebbe una sorpresa.
     */
    private static java.util.Set<UUID> filledWeights(PlanSaveForm.ExerciseRow row, app.hybrx.dto.PlanExerciseView saved) {
        java.util.Set<UUID> sentEmpty = new java.util.HashSet<>();
        for (PlanSaveForm.SetRow set : row.getSets() == null ? List.<PlanSaveForm.SetRow>of() : row.getSets()) {
            if (set != null && set.getId() != null && app.hybrx.dto.SetFields.weightKg(set.getWeightKg()) == null) {
                sentEmpty.add(set.getId());
            }
        }
        java.util.Set<UUID> filled = new java.util.HashSet<>();
        for (app.hybrx.dto.PlanSetView set : saved.sets()) {
            if (sentEmpty.contains(set.id()) && set.weightKg() != null) {
                filled.add(set.id());
            }
        }
        return filled;
    }

    /** Le serie il cui recupero salvato non e' quello mandato: lo ha riempito il server dalle ripetizioni. */
    private static java.util.Set<UUID> filledRests(PlanSaveForm.ExerciseRow row, app.hybrx.dto.PlanExerciseView saved) {
        java.util.Map<UUID, String> sent = new java.util.HashMap<>();
        for (PlanSaveForm.SetRow set : row.getSets() == null ? List.<PlanSaveForm.SetRow>of() : row.getSets()) {
            if (set != null && set.getId() != null) {
                sent.put(set.getId(), set.getRestSeconds() == null ? "" : set.getRestSeconds().strip());
            }
        }
        java.util.Set<UUID> filled = new java.util.HashSet<>();
        for (app.hybrx.dto.PlanSetView set : saved.sets()) {
            String now = set.restForInput() == null ? "" : set.restForInput();
            if (sent.containsKey(set.id()) && !now.equals(sent.get(set.id()))) {
                filled.add(set.id());
            }
        }
        return filled;
    }

    /**
     * Una carta respinta torna com'era scritta, e la frase si vede nella carta.
     *
     * <p>Niente e' stato scritto. Con lo script la risposta e' la frase sola, 422, ritargata nel suo posto dentro alla
     * carta (o sotto il titolo): i campi restano come sono, con il valore da correggere (src/main/resources/CLAUDE.md,
     * «un rifiuto di un foglio, con lo script, non scambia il foglio»); app.js la lascia scambiare. Senza script il
     * modulo va in flash e la pagina torna sulla carta, disegnata con i valori scritti ({@link TypedSheet}).
     */
    private String handBack(UUID planId, PlanSaveForm form, TrainingPlanService.Refusal refusal,
            String htmx, Model model, RedirectAttributes redirect, HttpServletResponse response) {
        if (htmx != null) {
            response.setStatus(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY.value());
            response.setHeader("HX-Retarget", refusal.exerciseId() == null
                    ? "#plan-title-error" : "#exercise-" + refusal.exerciseId() + "-error");
            response.setHeader("HX-Reswap", "innerHTML");
            model.addAttribute(BUILDER_ERROR, refusal.messageKey());
            return REFUSAL;
        }
        redirect.addFlashAttribute(BUILDER_ERROR, refusal.messageKey());
        redirect.addFlashAttribute(TYPED, form);
        redirect.addFlashAttribute(REFUSED_EXERCISE, refusal.exerciseId());
        return "redirect:/plans/" + planId + anchorOf(refusal.exerciseId());
    }

    /** Dove torna un modulo senza script: sulla sua carta, o in cima per il titolo. */
    private static String anchorOf(UUID exerciseId) {
        return exerciseId == null ? "" : "#exercise-" + exerciseId;
    }

    /** La scheda com'era scritta, se il modello porta un modulo respinto ({@link #handBack}). */
    private static void typedBack(app.hybrx.dto.TrainingPlanView plan, Model model) {
        if (model.getAttribute(TYPED) instanceof PlanSaveForm typed) {
            model.addAttribute("typedSheet", TypedSheet.of(plan, typed));
        }
    }

    /**
     * Elimina la scheda. Una scheda di un piano di schede aperto resta, e la sua pagina dice perche' (decisione 2
     * dell'08/10): toglierla prima dal piano.
     */
    @PostMapping("/plans/{planId}/delete")
    public String delete(@PathVariable UUID planId, RedirectAttributes redirect) {
        if (!plans.delete(currentUser.get().id(), planId)) {
            redirect.addFlashAttribute(BUILDER_ERROR, "plan.error.inAPlan");
            return "redirect:/plans/" + planId;
        }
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
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        // Con lo script il modulo parte con HTMX, perché l'invio si veda (DA-FARE §35): a lui HX-Redirect.
        return HtmxRedirect.answer(imported(photos, redirect), redirect, request, response);
    }

    /**
     * «Fotografa una scheda» di uno sport a blocchi (09/10): la foto riempie la pagina della scheda nuova, che non e'
     * salvata - la scheda nasce con «Salva», controllata come se l'avesse scritta l'atleta. Un rifiuto torna al pannello
     * della foto del suo sport, scelto, con la frase.
     */
    @PostMapping("/plans/import/blocks")
    public String importBlocks(@RequestParam(required = false) String sport,
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        return HtmxRedirect.answer(importedBlocks(scheduleSport(sport), photos, redirect), redirect, request, response);
    }

    private String importedBlocks(SportType sport, List<MultipartFile> photos, RedirectAttributes redirect) {
        if (!sport.usesBlocks()) {
            return PHOTO_REFUSED;
        }
        String refused = "redirect:/plans/new?sport=" + sport.id() + "&strada=foto#foto";
        UUID userId = currentUser.get().id();
        if (photoLimit.blocks(userId, photos)) {
            redirect.addFlashAttribute("scanError", "photo.error.tooMany");
            return refused;
        }
        PhotoIntake.Taken taken = intake.from(photos);
        app.hybrx.dto.ScannedBlocks scanned = taken.refused() ? app.hybrx.dto.ScannedBlocks.unavailable(taken.errorKey())
                : taken.images().isEmpty() ? app.hybrx.dto.ScannedBlocks.unavailable("plan.scan.error.noPhoto")
                : vision.readBlocks(userId, sport, taken.images());
        if (!scanned.isRead()) {
            if (scanned.messageKey() != null) {
                redirect.addFlashAttribute("scanError", scanned.messageKey());
            }
            return refused;
        }
        redirect.addFlashAttribute("blocksTyped", scanned.form());
        redirect.addFlashAttribute("blocksScanned", true);
        return "redirect:/plans/new?sport=" + sport.id() + "#blocchi";
    }

    private String imported(List<MultipartFile> photos, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if (photoLimit.blocks(userId, photos)) {
            redirect.addFlashAttribute("scanError", "photo.error.tooMany");
            return PHOTO_REFUSED;
        }
        // Una scheda che non potrebbe nascere non si legge: la lettura e' una chiamata al modello.
        if (plans.isFull(userId)) {
            redirect.addFlashAttribute("scanError", "plan.scan.error.full");
            return PHOTO_REFUSED;
        }

        ScannedSchedule scanned = read(userId, photos);
        if (!scanned.isRead()) {
            if (scanned.messageKey() != null) {
                redirect.addFlashAttribute("scanError", scanned.messageKey());
            }
            return PHOTO_REFUSED;
        }

        // Non si crea niente (19/10): la foto riempie il passo «Nome ed esercizi» di «La scrivo io», con il nome da
        // scrivere, e la scheda nasce con «Crea scheda» (TrainingPlanService.scannedDraft).
        return plans.scannedDraft(userId, scanned.exercises())
                .map(draft -> {
                    redirect.addFlashAttribute(SCANNED_DRAFT, draft);
                    return "redirect:/plans/new?sport=" + SportType.STRENGTH.id() + "#plan-create-steps";
                })
                .orElseGet(() -> {
                    redirect.addFlashAttribute("scanError", "plan.scan.error.noExercises");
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
     * <p>Nessun campo da portarsi dietro: con lo script i campi delle carte si salvano da soli, e la richiesta di
     * questo comando parte in fila dopo di loro (hx-sync), quindi la scheda che torna li ha gia'.
     */
    @PostMapping("/plans/{planId}/exercises")
    public String addExercise(@PathVariable UUID planId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID added = plans.addExercise(currentUser.get().id(), planId).orElse(null);
        if (added == null) {
            // A full schedule (scan S-109): nothing was added, and "saved" would say otherwise.
            if (htmx == null) {
                redirect.addFlashAttribute(BUILDER_ERROR, "plan.exercise.full");
            }
            return answer(planId, null, "plan.exercise.full", htmx, model, response);
        }
        model.addAttribute("savedKey", "saved.exercise");
        // Senza script la risposta e' un redirect con l'ancora sulla carta nuova; con lo script la pagina ci scorre
        // sopra (app.js, «Aggiunto un esercizio: la pagina va a vedere dov'e' finito»).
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

    /** La X di un esercizio, dopo la conferma: torna la scheda, perche' i numeri delle carte dopo cambiano. */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            HttpServletResponse response) {
        plans.removeExercise(currentUser.get().id(), planId, exerciseId);
        return answer(planId, null, null, htmx, model, response);
    }

    /**
     * «Salva modifiche» di «Riordina»: l'ordine lasciato trascinando la presa, con gli id nell'ordine delle righe. Come
     * la libreria (Luca, 05/10: «stessa logica e stile che c'e' qui»): trascinare non spedisce niente, la barra in
     * sovraimpressione manda il modulo, e si torna alla vista con «Scheda salvata». Un id che non si legge si salta -
     * l'ordine degli altri vale lo stesso - e un elenco vuoto non sposta niente.
     */
    @PostMapping("/plans/{planId}/exercises/order")
    public String orderExercises(@PathVariable UUID planId,
            @RequestParam(name = "ids", required = false) List<String> ids, RedirectAttributes redirect) {
        List<UUID> order = new java.util.ArrayList<>();
        for (String id : ids == null ? List.<String>of() : ids) {
            try {
                order.add(UUID.fromString(id.strip()));
            } catch (IllegalArgumentException notAnId) {
                // Non e' un id: si salta, come un id di un'altra scheda.
            }
        }
        plans.orderExercises(currentUser.get().id(), planId, order);
        redirect.addFlashAttribute("savedKey", "saved.plan");
        return "redirect:/plans/" + planId + "?riordina=1#plan-read";
    }

    /**
     * Il salva di «Riordina» sui blocchi di una scheda degli altri sport (09/10, come gli esercizi della palestra): l'ordine
     * intero delle righe; un valore che non è un id si salta.
     */
    @PostMapping("/plans/{planId}/blocks/order")
    public String orderBlocks(@PathVariable UUID planId,
            @RequestParam(name = "ids", required = false) List<String> ids, RedirectAttributes redirect) {
        List<UUID> order = new java.util.ArrayList<>();
        for (String id : ids == null ? List.<String>of() : ids) {
            try {
                order.add(UUID.fromString(id.strip()));
            } catch (IllegalArgumentException notAnId) {
                // Non e' un id: si salta, come un id di un'altra scheda.
            }
        }
        plans.orderBlocks(currentUser.get().id(), planId, order);
        redirect.addFlashAttribute("savedKey", "saved.plan");
        return "redirect:/plans/" + planId + "?riordina=1#plan-read";
    }

    /** Le frecce di «Riordina» sui blocchi, per chi non ha lo script e quindi non trascina. */
    @PostMapping("/plans/{planId}/blocks/{blockId}/move")
    public String moveBlock(@PathVariable UUID planId, @PathVariable UUID blockId,
            @RequestParam(required = false) String direction) {
        plans.moveBlock(currentUser.get().id(), planId, blockId, "up".equals(direction));
        return "redirect:/plans/" + planId + "?riordina=1#order-" + blockId;
    }

    /**
     * Una freccia di «Riordina», per chi non ha lo script e quindi non trascina: l'esercizio un posto su o giu', e
     * si torna alla vista con l'ancora sulla riga, che e' dove era il dito. Come le frecce della libreria, un invio
     * vero e un redirect: con lo script le frecce non ci sono.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/move")
    public String moveExercise(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @RequestParam(required = false) String direction) {
        plans.moveExercise(currentUser.get().id(), planId, exerciseId, "up".equals(direction));
        return "redirect:/plans/" + planId + "?riordina=1#order-" + exerciseId;
    }

    /**
     * "Esegui Scheda": copies the template into a fresh session and opens the Tracker on it - or, for an activity of
     * running or trail in blocks, opens the live intervals ({@code LiveWorkoutController.intervals}), unless
     * {@code tracker=1} asks for the tracker (the treadmill, without GPS).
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
    public String execute(@PathVariable UUID planId,
            @RequestParam(name = "tracker", required = false) String tracker,
            @RequestParam(name = "da", required = false) String da, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        // Un'attivita' di corsa o di trail si corre dal vivo, col GPS (lotto 2, 12/10: le ripetute aprivano il tracker della
        // palestra). Il tracker resta per chi corre senza GPS, sul tapis roulant: «Senza GPS» sulla pagina dal vivo manda
        // tracker=1. Niente si scrive qui: la seduta nasce con «Salva allenamento».
        if (!"1".equals(tracker) && plans.liveIntervals(userId, planId).isPresent()) {
            // Dalla carta di oggi si torna alla home (da=home, un valore chiuso, mai un indirizzo).
            return "redirect:/allenamento/ripetute?scheda=" + planId + ("home".equals(da) ? "&da=home" : "");
        }
        // Anche una scheda a blocchi si esegue, dal 09/10: il tracker suo, una riga per ripetuta (V154).
        WorkoutStart start = sessions.start(userId, planId);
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
     * <p>For the commands that change the whole page: an exercise added or removed, an exercise moved.
     * The commands of a single card answer with the card alone ({@link #save}).
     *
     * @param exerciseId the exercise just worked on, so the redirect lands there rather than at
     *                   the top of a long schedule; null to land on the list of exercises
     * @param errorKey   i18n key to show above the builder, or null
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
                builderReads(currentUser.get().id(), plan, model);
                return BUILDER;
            }).orElseGet(() -> goneToTheLibrary(response));
        }
        return "redirect:/plans/" + planId + (exerciseId == null ? "#plan-read" : "#exercise-" + exerciseId);
    }

    /**
     * Quello che il costruttore legge oltre alla scheda, nei due posti che lo disegnano intero (la pagina e la risposta
     * a un comando): uno solo, perché una lettura dimenticata nel secondo fa sparire il suo pezzo al primo comando.
     * Gli andamenti dei carichi, per voce di scheda, una lettura sola per tutta la pagina come nell'allenamento; e dove
     * fa male, con gli esercizi che lo caricano (lotto 2, 06/10), per la riga sotto «Esegui».
     */
    private void builderReads(UUID userId, app.hybrx.dto.TrainingPlanView plan, Model model) {
        model.addAttribute("trends", sessions.loadTrendsOfPlan(userId, plan));
        model.addAttribute("planPain", sessions.painOfPlan(userId, plan.id(), LocaleContextHolder.getLocale())
                .orElse(null));
    }

    /** Una scheda che non c'e' piu', a una richiesta HTMX: alla libreria con HX-Redirect, mai un redirect:. */
    private static String goneToTheLibrary(HttpServletResponse response) {
        response.setHeader("HX-Redirect", "/plans");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }
}
