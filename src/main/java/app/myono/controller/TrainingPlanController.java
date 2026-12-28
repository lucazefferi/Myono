package app.myono.controller;

import jakarta.servlet.http.HttpServletRequest;
import app.myono.dto.WorkoutStart;
import app.myono.dto.PlanDraftView;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.ScannedSchedule;
import app.myono.dto.TypedSheet;
import app.myono.security.CurrentUserProvider;
import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBrief;
import app.myono.dto.GymBriefForm;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.model.SportType;
import app.myono.service.GymBuilder;
import app.myono.service.UserService;
import app.myono.service.ScheduleVisionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.WorkoutSessionService;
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
 * The gym schedules: the three ways to create one, the builder, and every edit to a template. The library that listed
 * them is gone since 24/10: they are listed, chosen and opened in «Scegli la scheda» ({@code LiveWorkoutController}).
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
     * I due passi della creazione guidata, che una proposta di Myono rimpiazza in blocco: il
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

    /** L'id del poller della proposta che gira sul server (fragments/plan-create :: draftPoll), come lo manda HX-Target. */
    static final String DRAFT_POLL_ID = "plan-create-poll";

    /** Dove torna una foto respinta: la sua carta di {@code /plans/new}, scelta, e il suo pannello. */
    private static final String PHOTO_REFUSED = "redirect:/plans/new?strada=foto#foto";

    /**
     * I giorni della scheda chiesti dalla configurazione, quando le foto arrivano da lì (31/10, la sezione «Il tuo
     * allenamento», la scheda divisa per giorni): nel flash fino all'editor, e da lì nel modulo che crea la scheda, così che «Crea
     * scheda» riporti a quella sezione e non alla pagina della scheda.
     */
    static final String WELCOME_RETURN = "welcomeReturn";

    /**
     * La proposta di più schede del builder, fra «Proponimi le schede» e «Crea le N schede» (04/10).
     *
     * <p>In sessione e non nel modulo: le schede da creare sono quelle che Myono ha scritto e la pagina ha
     * mostrato, non quelle che un modulo rimandato dice. Una sola per sessione, l'ultima: una proposta
     * nuova prende il posto della vecchia. Dal 14/10 l'atleta ne cambia una alla volta con «Modifica o integra questa
     * scheda»: l'editor la rimanda, il server la rilegge ({@link TrainingPlanService#editedCard}) e la rimette qui al
     * suo posto.
     */
    static final String BUILDER_PROPOSAL = "gymBuilderProposal";

    /** «Me la scrive Myono» of the gym, at the address where its answers are kept ({@code steps.js}). */
    private static final String GYM_WITH_MYONO = "redirect:/plans/new?sport=" + SportType.STRENGTH.id() + "&strada=coach";

    /** Quello che sta in sessione: le schede proposte e il brief da cui sono nate. */
    record BuilderProposal(List<GymCard> cards, GymBrief brief) implements java.io.Serializable {
    }

    private final TrainingPlanService plans;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final WorkoutSessionService sessions;
    private final ScheduleVisionService vision;
    private final UserService users;
    private app.myono.service.MuscleWork muscles;
    private final GymBuilder builder;
    private final CurrentUserProvider currentUser;

    private final app.myono.service.ScheduleTemplates templates;
    /** Il piano dell'atleta che prende le schede della creazione guidata (03/11, «Mettila anche in calendario»). */
    private final app.myono.service.PlanBookService book;
    /** Il Cestino (20/11): una scheda eliminata ci passa, e si ripristina per trenta giorni. */
    private final app.myono.service.TrashService trash;
    /**
     * Le proposte come lavoro sul server (05/12, DA-FARE §123): con lo script la richiesta avvia la proposta e la pagina la
     * riprende ({@link #draftReady}). Senza, la proposta si aspetta nella richiesta, come prima.
     */
    private app.myono.service.GymProposals proposals;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setProposals(app.myono.service.GymProposals proposals) {
        this.proposals = proposals;
    }

    /** The coach that writes run and trail cards (12/12): without one, «Me la scrive Myono» stays «Soon» for them. */
    private org.springframework.beans.factory.ObjectProvider<app.myono.service.RunDesigner> runDesigners;

    /** Through a provider, like DailyCheckInService.setDoms: the bean itself in a setter is EI_EXPOSE_REP2 for SpotBugs. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRunDesigner(
            org.springframework.beans.factory.ObjectProvider<app.myono.service.RunDesigner> runDesigners) {
        this.runDesigners = runDesigners;
    }

    /** The coach that writes a card of another sport (12/12): without one, «Me la scrive Myono» is not drawn for it. */
    private org.springframework.beans.factory.ObjectProvider<app.myono.service.SportCardDesigner> sportCardDesigners;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSportCardDesigner(
            org.springframework.beans.factory.ObjectProvider<app.myono.service.SportCardDesigner> sportCardDesigners) {
        this.sportCardDesigners = sportCardDesigners;
    }

    /** The muscles of the open card (21/12); without it (the tests that build the controller by hand) the card shows none. */
    @org.springframework.beans.factory.annotation.Autowired
    void setMuscles(app.myono.service.MuscleWork muscles) {
        this.muscles = muscles;
    }

    public TrainingPlanController(
            TrainingPlanService plans, WorkoutSessionService sessions,
            ScheduleVisionService vision, UserService users,
            CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake,
            GymBuilder builder,
            app.myono.service.ScheduleTemplates templates,
            app.myono.service.PlanBookService book, app.myono.service.TrashService trash) {
        this.trash = trash;
        this.book = book;
        this.builder = builder;
        this.templates = templates;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.plans = plans;
        this.sessions = sessions;
        this.vision = vision;
        this.users = users;
        this.currentUser = currentUser;
    }

    /**
     * La libreria non c'e' piu' (24/10, Luca: «Toglierla, senza riordino»): «Le mie schede» del menu apre «Scegli la
     * scheda», dove ogni scheda si sceglie, si apre con la penna accanto a INIZIA e se ne crea una nuova; e la libreria si
     * apriva ormai solo dall'«Indietro» di una scheda. Un indirizzo di prima - un segnalibro, una pagina aperta prima del
     * rilascio - porta li'.
     *
     * @param sport il filtro di uno sport (fino al 23/10): porta a «Scegli la scheda» su quello sport se e' uno degli sport
     *              delle schede; mai un valore ricopiato cosi' com'e'
     */
    @GetMapping("/plans")
    public String list(@RequestParam(name = "sport", required = false) String sport) {
        return toTheChoice(sport == null ? null
                : SportType.forSchedules().stream().filter(choice -> choice.id().equals(sport)).findFirst().orElse(null));
    }

    /** «Scegli la scheda», aperta su uno sport quando lo si sa (dove la libreria portava, prima del 24/10). */
    static String toTheChoice(SportType sport) {
        return sport == null ? "redirect:/allenamento" : "redirect:/allenamento?sport=" + sport.id();
    }

    /** Palestra, corsa e Hyrox in cima (12/10), poi le altre nell'ordine di «Nuovo allenamento» ({@link SportType#forSchedules}). */
    static final List<SportType> LIBRARY_ORDER = libraryOrder();

    private static List<SportType> libraryOrder() {
        List<SportType> first = List.of(SportType.STRENGTH, SportType.RUNNING, SportType.HYROX);
        List<SportType> order = new java.util.ArrayList<>(first);
        SportType.forSchedules().stream().filter(sport -> !first.contains(sport)).forEach(order::add);
        return List.copyOf(order);
    }

    /**
     * One schedule.
     *
     * <p>A schedule that is not the caller's produces the same redirect as one that never existed:
     * telling the two apart would confirm that somebody else's id is real.
     *
     * <p>Since 05/10 the page is edited where it is read: there is no edit sheet. Since 11/12 a gym schedule opens to
     * read, and {@code ?modifica=1} - the «Modifica» command over its exercises - opens the same editor to write (Davide:
     * «non si capisce come attivare la modifica, mettere evidente comando di modifica da abilitare, se non cliccato è solo
     * lettura»).
     *
     * @param modifica {@code "1"} for the exercises open to editing; anything else reads them
     * @param riordina {@code "1"} for the order of the exercises - or of the blocks, on a schedule of another sport
     *                 (09/10) - with the grip and the arrows; anything else - absent, garbage - is the schedule
     */
    @GetMapping("/plans/{planId}")
    public String open(@PathVariable UUID planId,
            @RequestParam(required = false) String riordina,
            @RequestParam(required = false) String modifica,
            @RequestParam(name = "sostituisci", required = false) UUID sostituisci, Model model) {
        UUID userId = currentUser.get().id();
        return plans.find(userId, planId)
                .map(plan -> {
                    model.addAttribute("plan", plan);
                    model.addAttribute("reordering", "1".equals(riordina));
                    model.addAttribute("editing", "1".equals(modifica));
                    if (plan.usesBlocks()) {
                        return blocksPage(plan, model);
                    }
                    // «Sostituisci» senza script: il collegamento porta qui, e il foglio arriva aperto. Con lo script
                    // lo stesso foglio arriva da similar(), dentro #trend-slot.
                    if (sostituisci != null) {
                        plans.swapsFor(userId, planId, sostituisci).ifPresent(swap -> model.addAttribute("swap",
                                swapSheet(userId, planId, sostituisci, swap, true)));
                    }
                    typedBack(plan, model);
                    builderReads(userId, plan, model);
                    return "plan/index";
                })
                .orElse("redirect:/allenamento");
    }

    /**
     * {@code /plans/new} senza sport. Il passo «Che sport è?» non c'e' piu' (24/10, Luca: «Deve sparire anche questo»,
     * «Si centralizza tutto su schede»): le discipline le sceglie «Scegli la scheda», dove ognuna ha la sua «+ Nuova
     * scheda», e qui si arriva solo da un collegamento rimasto vecchio. Con una strada chiesta e' invece il passo «Come»
     * della palestra, la creazione guidata ({@link #newPlan(String, String, String, Model)}).
     *
     * @param strada la carta scelta all'arrivo: {@code coach} dalla riga «Me la scrive Myono» di
     *               {@code /plans}, {@code foto} dal ritorno di una foto respinta. Scegliere la carta
     *               non chiama il modello: lo chiama «Scrivimela».
     */
    @GetMapping("/plans/new")
    public String newPlan(@RequestParam(required = false) String strada, Model model) {
        // Una strada chiesta e' della palestra: il ritorno a «Me la scrive Myono» o di una foto respinta.
        if (strada != null && !strada.isBlank()) {
            return newPlan(strada, SportType.STRENGTH.id(), null, model);
        }
        return "redirect:/allenamento";
    }

    /**
     * «Crea nuova scheda» del menu (03/12, Luca: «un comando "crea nuova scheda" che permette di creare nuove schede di
     * qualsiasi disciplina»): una riga per ogni sport che ha schede, nell'ordine di {@link SportType#forSchedules}, verso la
     * sua creazione. Non chiama niente e non scrive niente.
     */
    @GetMapping("/plans/crea")
    public String createAnySport(Model model) {
        List<CreateChoice> choices = new java.util.ArrayList<>(SportType.forSchedules().stream()
                .map(sport -> new CreateChoice(sport, SportType.iconFor(sport.id()),
                        sport.name().toLowerCase(java.util.Locale.ROOT)))
                .toList());
        // Calisthenics (12/12): una scheda di palestra con il suo luogo, subito dopo la palestra.
        choices.add(1, new CreateChoice(SportType.STRENGTH, "goal-calisthenics", CALISTHENICS));
        // «Altro» (12/12, Luca: «deve esserci anche tessera "altro"»): the sport is written by hand, on the next page.
        choices.add(new CreateChoice(SportType.OTHER, SportType.iconFor(SportType.OTHER.id()), "other"));
        model.addAttribute("createChoices", choices);
        return "training/plan-create";
    }

    /** Una riga di «Crea nuova scheda»: lo sport, la sua sagoma, e il suffisso della sua frase ({@code live.choice.new.*}). */
    public record CreateChoice(SportType sport, String icon, String key) {

        /** Il calisthenics apre la palestra con il suo luogo ({@code luogo=calisthenics}). */
        public String place() {
            return CALISTHENICS.equals(key) ? GymPlace.CALISTHENICS.id() : null;
        }
    }

    /** La chiave della tessera del calisthenics in «Crea nuova scheda». */
    static final String CALISTHENICS = "calisthenics";

    /** Lo sport di una scheda dal suo id; uno che non e' di una scheda, o nessuno, e' la palestra. */
    private static SportType scheduleSport(String id) {
        return SportType.forSchedules().stream().filter(choice -> choice.id().equals(id))
                .findFirst().orElse(SportType.STRENGTH);
    }

    /**
     * Il secondo passo, «Come vuoi farla?», di uno sport (09/10), e per gli sport a blocchi anche il terzo. La palestra
     * e' la creazione guidata di sempre, con le tre strade; ogni altro sport ha «La scrivo io», che porta al passo
     * «Scheda» con le carte dei blocchi come quelle degli esercizi (Luca: «stessa grafica»), e «Fotografa una scheda»,
     * che lo riempie da una foto ({@link #importBlocks}). «Me lo scrive Myono» sceglie dal catalogo degli allenamenti
     * per Hyrox e CrossFit (25/11, {@link #fromTheCatalogue}), ed e' spenta e «A breve» per gli altri sport a blocchi.
     *
     * <p>Un modello di Myono ({@code &modello=}), una foto letta o un rifiuto di {@link #createBlocks} (nel flash)
     * riaprono la pagina sul passo «Scheda» gia' riempito.
     *
     * @param sport l'id di {@link SportType} ({@code RUNNING}), dal primo passo
     */
    @GetMapping(value = "/plans/new", params = "sport")
    public String newPlan(@RequestParam(required = false) String strada, @RequestParam String sport,
            @RequestParam(name = "modello", required = false) String modello, Model model) {
        return newPlan(strada, sport, modello, null, null, model);
    }

    /**
     * «Altro» of «Crea nuova scheda» (12/12, Luca: «deve esserci anche tessera "altro" per permettere a utente di inserire la
     * disciplina a mano»). Without a name, the step «Che disciplina è?»; with a name that is one of our sports («corsa a
     * ostacoli»), that sport's creation; with any other name, the creation of a card of that sport, written by hand or by
     * Myono ({@link app.myono.service.SportCardDesigner}), one question per step.
     *
     * @param nome the sport as the athlete wrote it
     */
    @GetMapping(value = "/plans/new", params = {"sport=OTHER", "!luogo", "!scrive"})
    public String newOtherPlan(@RequestParam(required = false) String strada,
            @RequestParam(required = false) String nome, Model model) {
        String name = app.myono.dto.SportCardBrief.nameOf(nome);
        if (name == null && model.getAttribute("blocksTyped") instanceof app.myono.dto.PlanBlocksForm typed) {
            name = app.myono.dto.SportCardBrief.nameOf(typed.getSportName());
        }
        if (name == null) {
            model.addAttribute("sportPicks", app.myono.dto.SportCardBrief.PICKS);
            return "plan/other-sport";
        }
        java.util.Optional<app.myono.dto.SportCardBrief.Ours> ours = app.myono.dto.SportCardBrief.ours(name);
        if (ours.isPresent()) {
            return "redirect:/plans/new?sport=" + ours.get().sport().id()
                    + (ours.get().place() != null ? "&luogo=" + ours.get().place() : "");
        }
        UUID userId = currentUser.get().id();
        model.addAttribute("scheduleSport", SportType.OTHER);
        model.addAttribute("sportName", name);
        // No photo yet: the reading of a photo does not know the blocks told in words (12/12).
        model.addAttribute("scanAvailable", false);
        model.addAttribute("how", "own");
        model.addAttribute("catalogPicks", List.of());
        app.myono.service.SportCardDesigner designer =
                sportCardDesigners == null ? null : sportCardDesigners.getIfAvailable();
        if (designer != null && designer.isAvailable()) {
            model.addAttribute("sportWrite", true);
            model.addAttribute("sportMinutes", app.myono.dto.SportCardBrief.MINUTES);
            model.addAttribute("sportFocuses", app.myono.dto.SportCardBrief.Focus.values());
            model.addAttribute("sportLevels", app.myono.dto.SportCardBrief.Level.values());
            if (!model.containsAttribute("sportMinutesChosen")) {
                model.addAttribute("sportMinutesChosen", app.myono.dto.SportCardBrief.MINUTES_FIRST);
            }
            if (!model.containsAttribute("sportFocusChosen")) {
                model.addAttribute("sportFocusChosen", app.myono.dto.SportCardBrief.Focus.ANY);
            }
            if (!model.containsAttribute("sportLevelChosen")) {
                model.addAttribute("sportLevelChosen", app.myono.dto.SportCardBrief.Level.INTERMEDIATE);
            }
            if (model.containsAttribute("sportCardError") || "scrivi".equals(strada)) {
                model.addAttribute("how", "write");
            }
        }
        blocksStep(userId, SportType.OTHER, null, model);
        if (model.getAttribute("blocksTyped") instanceof app.myono.dto.PlanBlocksForm typed
                && typed.getSportName() == null) {
            typed.setSportName(name);
        }
        return "plan/new";
    }

    /**
     * «Calisthenics» di «Crea nuova scheda» (12/12): la creazione della palestra con il luogo già scelto, e «Me la scrive Myono»
     * se il modello c'è. Un luogo che non è fra quelli offerti è la palestra.
     */
    @GetMapping(value = "/plans/new", params = {"sport", "luogo", "!scrive"})
    public String newPlanAt(@RequestParam String sport, @RequestParam String luogo, Model model) {
        GymPlace place = GymPlace.fromId(luogo);
        if (GymPlace.offered().contains(place)) {
            model.addAttribute("placeChosen", place);
        }
        return newPlan(place == GymPlace.CALISTHENICS ? "coach" : null, sport, null, model);
    }

    /**
     * Lo stesso, con la scelta di «Me lo scrive Myono» per Hyrox e CrossFit (25/11): {@code scrive} è che allenamento
     * l'atleta vuole ({@link app.myono.service.ScheduleTemplates.Pick}), e la pagina si apre sul passo «Scheda» con
     * l'allenamento che Java ha scelto dal catalogo per il suo livello e il suo luogo, da controllare prima di crearlo;
     * {@code dopo} è quello mostrato prima, per «Un altro». Niente si salva e il modello non entra.
     */
    @GetMapping(value = "/plans/new", params = {"sport", "scrive"})
    public String newPlan(@RequestParam(required = false) String strada, @RequestParam String sport,
            @RequestParam(name = "modello", required = false) String modello,
            @RequestParam(name = "scrive", required = false) String scrive,
            @RequestParam(name = "dopo", required = false) String dopo, Model model) {
        SportType chosen = scheduleSport(sport);
        UUID userId = currentUser.get().id();
        if (chosen.usesBlocks()) {
            model.addAttribute("scheduleSport", chosen);
            boolean scanAvailable = vision.isAvailable();
            model.addAttribute("scanAvailable", scanAvailable);
            model.addAttribute("how", scanAvailable && "photo".equals(wayOf(strada)) ? "photo" : "own");
            fromTheCatalogue(userId, chosen, scrive, dopo,
                    app.myono.service.ScheduleTemplates.find(chosen, modello), model);
            runWrite(userId, chosen, strada, model);
            blocksStep(userId, chosen, modello, model);
            return "plan/new";
        }
        // Il modulo nasce vuoto: un esercizio con una serie, com'era prima che Myono potesse proporre qualcosa. Qui e
        // non nel template, cosi' il frammento dei due passi non ha un ramo fra "proposta" e "vuoto". Una foto letta
        // (19/10, nel flash) lo riempie, e la pagina si apre sul passo «Nome ed esercizi», con il nome da scrivere.
        if (model.getAttribute(SCANNED_DRAFT) instanceof PlanDraftView scanned) {
            model.addAttribute("draft", scanned);
            model.addAttribute("gymStart", 2);
            // Letta da una foto: il modulo lo dice con un campo nascosto, e la scheda nasce fra le importate (06/12, V275).
            model.addAttribute("gymImported", true);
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
     * «Me lo scrive Myono» di uno sport a blocchi (25/11): le scelte che l'atleta ha (vuote per gli sport senza
     * allenamenti nel catalogo, e la carta resta «A breve»), e con una scelta nell'indirizzo l'allenamento scelto, già
     * scritto nel passo «Scheda». Una scelta senza allenamenti dove l'atleta si allena lo dice, e resta sul passo «Come».
     */
    private void fromTheCatalogue(UUID userId, SportType sport, String scrive, String dopo,
            app.myono.service.ScheduleTemplates.Template template, Model model) {
        List<app.myono.service.ScheduleTemplates.Pick> picks = templates.picksFor(userId, sport);
        model.addAttribute("catalogPicks", picks);
        java.util.Optional<app.myono.service.ScheduleTemplates.Pick> pick =
                app.myono.service.ScheduleTemplates.Pick.of(scrive).filter(picks::contains);
        if (pick.isEmpty()) {
            return;
        }
        model.addAttribute("how", "catalog");
        model.addAttribute("catalogPick", pick.get());
        if (model.containsAttribute("blocksTyped")) {
            return;
        }
        // Un modello toccato dopo la scelta (04/12, Luca nel CrossFit: «Se premi uno di questi tre il bottone un altro
        // sparisce»): i blocchi sono quelli del modello (blocksStep), e «Un altro» resta, per uno diverso da lui.
        if (template != null && template.workout() != null) {
            templates.pickFor(userId, sport, pick.get(), template.workout()).ifPresent(next -> {
                model.addAttribute("catalogAnotherAfter", template.workout());
                model.addAttribute("catalogAnother", true);
            });
            return;
        }
        templates.pickFor(userId, sport, pick.get(), dopo).ifPresentOrElse(picked -> {
            model.addAttribute("blocksTyped",
                    templates.writtenFor(userId, sport, picked.workout(), LocaleContextHolder.getLocale()));
            model.addAttribute("catalogPicked", picked.workout());
            model.addAttribute("catalogAnother", picked.another());
        }, () -> model.addAttribute("catalogNone", true));
    }

    /**
     * «Me la scrive Myono» for running and trail (12/12): the sessions on offer, the lengths, the athlete's zone 2, and what
     * {@link RunCardController} sent back - the written card (in {@code blocksTyped}, read by {@link #blocksStep}) or the
     * sentence with what was chosen.
     */
    private void runWrite(UUID userId, SportType sport, String strada, Model model) {
        app.myono.service.RunDesigner runDesigner = runDesigners == null ? null : runDesigners.getIfAvailable();
        if (runDesigner == null || !app.myono.dto.RunBrief.SPORTS.contains(sport) || !runDesigner.isAvailable()) {
            return;
        }
        model.addAttribute("runWrite", true);
        model.addAttribute("runKinds", app.myono.dto.RunBrief.Kind.of(sport));
        model.addAttribute("runMinutes", app.myono.dto.RunBrief.MINUTES);
        model.addAttribute("runKms", app.myono.dto.RunBrief.KM);
        if (!model.containsAttribute("runKindSaid")) {
            model.addAttribute("runKind", app.myono.dto.RunBrief.Kind.ZONE2);
        } else {
            model.addAttribute("runKind", model.getAttribute("runKindSaid"));
        }
        model.addAttribute("runMinutesChosen", model.getAttribute("runMinutesSaid"));
        model.addAttribute("runKmChosen", model.getAttribute("runKmSaid"));
        if (model.containsAttribute("runError") || "scrivi".equals(strada)) {
            model.addAttribute("how", "write");
        }
    }

    /**
     * Il passo «Scheda» di uno sport a blocchi: le righe da scrivere - quelle del flash (una foto letta, un rifiuto), o
     * quelle di un modello di Myono (L6, riempite con i passi dell'atleta), o un blocco di lavoro vuoto - e se la pagina
     * si apre gia' su di lui. Niente si salva: la scheda nasce con «Crea scheda» ({@link #createBlocks}).
     */
    private void blocksStep(UUID userId, SportType sport, String modello, Model model) {
        app.myono.service.ScheduleTemplates.Template template = app.myono.service.ScheduleTemplates.find(sport, modello);
        boolean filled = model.containsAttribute("blocksTyped");
        if (!filled && template != null) {
            model.addAttribute("blocksTyped", templates.fill(userId, template, LocaleContextHolder.getLocale()));
            filled = true;
        }
        if (!filled) {
            app.myono.dto.PlanBlocksForm blank = new app.myono.dto.PlanBlocksForm();
            blank.setSport(sport.id());
            blank.getBlocks().add(app.myono.dto.PlanBlocksForm.BlockRow.uniform(
                    app.myono.model.TrainingPlanBlock.Kind.WORK, 1, null, null, null, null, null));
            model.addAttribute("blocksTyped", blank);
        }
        model.addAttribute("blocksStart", filled);
        model.addAttribute("scheduleTemplates", app.myono.service.ScheduleTemplates.Template.of(sport));
        model.addAttribute("scheduleTemplate", template);
        model.addAttribute("blockKinds", app.myono.model.TrainingPlanBlock.Kind.CHOSEN);
        model.addAttribute("hyroxStations", app.myono.model.HyroxStation.values());
        model.addAttribute("mostBlocks", app.myono.model.TrainingPlan.MOST_BLOCKS);
        model.addAttribute("mostSets", app.myono.model.TrainingPlanBlock.MOST_SETS);
    }

    /**
     * Quello che serve al passo «Come» della palestra: le carte che ci sono, quella scelta, le tre domande.
     *
     * <p>Una carta che non puo' funzionare non si disegna - senza modello niente «Me la scrive
     * Myono», senza la lettura delle foto niente «Fotografa una scheda» - e quindi non si sceglie:
     * un radio scelto che non c'e' e' nessun radio scelto. Un'opzione che non puo' funzionare e'
     * peggio di un'opzione che non c'e'.
     */
    private void firstStep(UUID userId, String how, Model model) {
        // Lo sport scelto al primo passo: la creazione guidata e' della palestra.
        model.addAttribute("scheduleSport", SportType.STRENGTH);
        boolean writeAvailable = builder.isAvailable();
        boolean scanAvailable = vision.isAvailable();
        model.addAttribute("writeAvailable", writeAvailable);
        model.addAttribute("scanAvailable", scanAvailable);
        boolean offered = ("coach".equals(how) && writeAvailable) || ("photo".equals(how) && scanAvailable);
        model.addAttribute("how", offered ? how : "own");
        // Le tre domande, gia' compilate con quello che era stato risposto l'ultima volta.
        model.addAttribute("intake", users.getIntake(userId));
        // Il builder (04/10): i giorni della settimana dopo con i suoi riposi (fino al 13/11 le ore degli orari) e
        // le altre sedute, gli avvisi, cosa sa gia' Myono, e le scelte. Solo dove la strada di Myono
        // c'e': senza modello sono letture per una carta che non si disegna.
        if (writeAvailable) {
            // Una proposta avviata e non ancora presa (05/12): la pagina riaperta la aspetta, invece di farla rifare.
            if (proposals != null && proposals.has(userId) && !model.containsAttribute("draftPending")) {
                model.addAttribute("draftPending", true);
                proposals.progressOf(userId).ifPresent(shown -> model.addAttribute("draftProgress", shown));
            }
            model.addAttribute("gymPage", builder.page(userId, LocaleContextHolder.getLocale()));
            model.addAttribute("gymSplits", GymSplit.values());
            model.addAttribute("gymFocuses", GymFocus.values());
            model.addAttribute("gymPlaces", GymPlace.offered());
            model.addAttribute("gymMinutes", GymBrief.MINUTES);
            if (!model.containsAttribute("gymForm")) {
                GymBriefForm form = new GymBriefForm();
                // «Calisthenics» di «Crea nuova scheda» (12/12): il luogo è già scelto.
                if (model.getAttribute("placeChosen") instanceof GymPlace chosen) {
                    form.setGymPlace(chosen.id());
                }
                model.addAttribute("gymForm", form);
            }
        }
    }

    /**
     * La strada che l'indirizzo chiede, in una delle tre parole del modulo ({@code own},
     * {@code coach}, {@code photo}).
     *
     * <p>Con {@code equals} su una costante, e non {@code List.of(...).contains(strada)} ne' uno
     * {@code switch}: tutti e due lanciano su un valore nullo, cioe' un 500 su {@code /plans/new}
     * senza parametri ({@code src/main/java/CLAUDE.md}). Nullo, vuoto o sconosciuto e' «la scrivo io».
     */
    private static String wayOf(String strada) {
        if ("coach".equals(strada)) {
            return "coach";
        }
        return "foto".equals(strada) ? "photo" : "own";
    }

    /**
     * "Scrivimela tu": Myono propone le schede del brief, e non ne scrive nessuna.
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
     * quando JavaScript e' spento. Dal 05/12 con HTMX il frammento è l'attesa: la proposta gira sul server
     * ({@link app.myono.service.GymProposals}) e la pagina la riprende da {@link #draftReady}; senza script la
     * richiesta la aspetta, come prima.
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
            firstStep(userId, "coach", model);
            return "plan/new";
        }

        GymBrief brief = read.brief();
        session.removeAttribute(BUILDER_PROPOSAL);
        // Con lo script la proposta è un lavoro sul server (05/12): la richiesta torna subito con l'attesa, che chiede
        // ogni due secondi se è pronta. Con la pagina ricaricata o la connessione persa la proposta non si perde.
        if (htmx != null && proposals != null) {
            var job = proposals.start(userId, brief, () -> builder.propose(userId, brief));
            model.addAttribute("draft", PlanDraftView.blank());
            model.addAttribute("draftPending", true);
            model.addAttribute("draftProgress", job.progress());
            return PLAN_CREATE_STEPS;
        }
        showDraft(userId, brief, builder.propose(userId, brief), session, model);
        if (htmx != null) {
            return PLAN_CREATE_STEPS;
        }
        // Senza script torna la pagina intera, quindi le servono anche le cose del primo passo: le
        // tre carte, e scelta quella di Myono, da cui la proposta e' partita.
        firstStep(userId, "coach", model);
        return "plan/new";
    }

    /**
     * La proposta avviata da {@link #draftPlan} (05/12): ancora in corso, il poller di nuovo con la barra fuori banda;
     * finita, la proposta come la mostrava la richiesta che la aspettava, al posto dei passi. Senza una proposta
     * dell'atleta - presa da un'altra pagina, o persa con un rilascio - la frase che dice di chiederla di nuovo.
     *
     * <p>Chi chiede lo dice {@code HX-Target}: il poller ({@value #DRAFT_POLL_ID}) riceve sé stesso finché la proposta gira,
     * e i passi interi con {@code HX-Retarget} quando c'è; una pagina aperta prima del rilascio puntava ai passi, e li
     * riceve interi ogni volta, come prima - al giro dopo ha il poller.
     */
    @GetMapping("/plans/new/draft/ready")
    public String draftReady(@RequestHeader(value = "HX-Target", required = false) String target, Model model,
            HttpSession session, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        boolean polled = DRAFT_POLL_ID.equals(target);
        var job = proposals == null ? java.util.Optional.<app.myono.service.ProposalJobs.Job<GymBrief, GymDraft>>empty()
                : proposals.take(userId);
        if (job.isPresent() && !job.get().done()) {
            model.addAttribute("draftProgress", job.get().progress());
            if (polled) {
                return "fragments/plan-create :: draftPolled";
            }
            model.addAttribute("draft", PlanDraftView.blank());
            model.addAttribute("draftPending", true);
            return PLAN_CREATE_STEPS;
        }
        if (polled) {
            response.setHeader("HX-Retarget", "#plan-create-steps");
            response.setHeader("HX-Reswap", "outerHTML");
        }
        if (job.isEmpty()) {
            model.addAttribute("draft", PlanDraftView.blank());
            model.addAttribute("draftError", "plan.write.error.lost");
            return PLAN_CREATE_STEPS;
        }
        session.removeAttribute(BUILDER_PROPOSAL);
        showDraft(userId, job.get().brief(), job.get().draft(), session, model);
        return PLAN_CREATE_STEPS;
    }

    /** La proposta nella pagina: una scheda nell'editor, più schede in linguette, o la frase di quello che non è andato. */
    private void showDraft(UUID userId, GymBrief brief, GymDraft proposal, HttpSession session, Model model) {
        if (proposal.failed() || proposal.cards().isEmpty()) {
            model.addAttribute("draft", PlanDraftView.blank());
            model.addAttribute("draftError", proposal.failed() ? proposal.errorKey() : null);
        } else if (proposal.cards().size() == 1) {
            model.addAttribute("draft", firstCardOf(proposal));
            model.addAttribute("brief", brief);
            calendarOf(userId, proposal.cards(), model);
            // Anche una scheda sola resta in sessione (04/12): «Vuoi aggiungere o modificare qualcosa?» la rifà da lì.
            session.setAttribute(BUILDER_PROPOSAL, new BuilderProposal(proposal.cards(), brief));
        } else {
            BuilderProposal stored = new BuilderProposal(proposal.cards(), brief);
            session.setAttribute(BUILDER_PROPOSAL, stored);
            showProposal(userId, stored, 0, model);
        }
    }

    /**
     * «Vuoi aggiungere o modificare qualcosa? Scrivilo qua» sotto la proposta (04/12, Luca: <i>«metti un secondo box di
     * testo quando esce la proposta»</i>): il coach la rifà con quelle parole ({@link GymBuilder#revise}), che si aggiungono
     * a quelle del modulo, e la proposta nuova prende il posto di quella in sessione. Senza parole, o se il coach non
     * risponde, resta quella di prima, con la frase e quello che c'era scritto.
     */
    @PostMapping("/plans/new/revise")
    public String reviseProposal(@RequestParam(name = "change", required = false) String change,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, HttpSession session,
            RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        if (!(session.getAttribute(BUILDER_PROPOSAL) instanceof BuilderProposal proposal)) {
            return expired(redirect, request, response);
        }
        String said = app.myono.dto.TextLimits.clip(change, app.myono.dto.TextLimits.GYM_PREFERENCES);
        if (said == null || said.isBlank()) {
            shown(userId, proposal, model);
            model.addAttribute("reviseError", "plan.brief.revise.empty");
            return answer(userId, htmx, model);
        }
        GymBrief brief = proposal.brief().withMoreWords(said);
        GymDraft revised = builder.revise(userId, brief, proposal.cards(), said);
        if (revised.failed() || revised.cards().isEmpty()) {
            shown(userId, proposal, model);
            model.addAttribute("reviseError", revised.failed() ? revised.errorKey() : "plan.write.error.notUsable");
            model.addAttribute("reviseTyped", said);
            return answer(userId, htmx, model);
        }
        BuilderProposal stored = new BuilderProposal(revised.cards(), brief);
        session.setAttribute(BUILDER_PROPOSAL, stored);
        shown(userId, stored, model);
        return answer(userId, htmx, model);
    }

    /** La proposta come esce la prima volta: una scheda nell'editor, più schede in linguette. */
    private void shown(UUID userId, BuilderProposal proposal, Model model) {
        if (proposal.cards().size() == 1) {
            GymCard card = proposal.cards().get(0);
            model.addAttribute("draft", new PlanDraftView(card.name(), card.summary(), card.exercises()));
            model.addAttribute("brief", proposal.brief());
            calendarOf(userId, proposal.cards(), model);
        } else {
            showProposal(userId, proposal, 0, model);
        }
    }

    /** Le schede proposte in linguette, con quella accesa: dopo la proposta, e tornando da «Modifica o integra». */
    private void showProposal(UUID userId, BuilderProposal proposal, int tab, Model model) {
        model.addAttribute("draft", PlanDraftView.blank());
        model.addAttribute("proposal", proposal.cards());
        model.addAttribute("proposalTab", tab);
        model.addAttribute("brief", proposal.brief());
        calendarOf(userId, proposal.cards(), model);
    }

    /**
     * La casella del calendario, e il giorno di ogni linguetta, corto e nella lingua di chi guarda: dal 28/11 il giorno è
     * quello che il coach ha proposto per la scheda ({@code GymCard.day}), e c'è solo quando ogni scheda ha il suo. La
     * casella sempre, perché dal 03/11 (Luca: «Mettila anche in calendario anche in guidata») le schede vanno nel piano
     * dell'atleta, e lì il giorno lo decide il piano. La casella dice dove vanno: nel piano che ha la palestra, con il suo
     * nome ({@code calendarPlan}), o in un piano nuovo.
     */
    private void calendarOf(UUID userId, List<GymCard> cards, Model model) {
        model.addAttribute("calendarShown", true);
        model.addAttribute("calendarPlan", book.planWithGymTitle(userId, LocaleContextHolder.getLocale()).orElse(null));
        if (cards.size() < 2 || cards.stream().anyMatch(card -> card.day() == null)) {
            return;
        }
        model.addAttribute("cardDays", cards.stream()
                .map(card -> card.day().getDisplayName(java.time.format.TextStyle.SHORT, LocaleContextHolder.getLocale()))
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
                || index < 0 || index >= proposal.cards().size()) {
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
                || index < 0 || index >= proposal.cards().size()) {
            return expired(redirect, request, response);
        }
        TrainingPlanService.EditedCard edited = TrainingPlanService.editedCard(form);
        GymCard before = proposal.cards().get(index);
        if (edited.refused()) {
            // Con lo script il carico e il recupero hanno la forma del server, e il browser non manda un valore che non
            // si legge: questo è l'invio senza script, o uno fatto a mano. La scheda torna com'era, con la frase.
            editing(proposal, index, edited.errorKey(), model);
            return answer(userId, htmx, model);
        }
        List<GymCard> cards = new java.util.ArrayList<>(proposal.cards());
        cards.set(index, new GymCard(edited.name() == null ? before.name() : edited.name(), before.day(),
                before.summary(), edited.exercises()));
        BuilderProposal changed = new BuilderProposal(List.copyOf(cards), proposal.brief());
        session.setAttribute(BUILDER_PROPOSAL, changed);
        showProposal(userId, changed, index, model);
        return answer(userId, htmx, model);
    }

    /**
     * The proposal the session still has, for a page reopened where it was left (28/12, {@code steps.js}): as it came out the
     * first time. With none left the page stays on its last question (204).
     */
    @GetMapping("/plans/new/proposal")
    public String proposalAgain(@RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            HttpSession session, HttpServletResponse response) {
        if (htmx == null) {
            return GYM_WITH_MYONO;
        }
        if (!(session.getAttribute(BUILDER_PROPOSAL) instanceof BuilderProposal proposal)) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return null;
        }
        shown(currentUser.get().id(), proposal, model);
        return PLAN_CREATE_STEPS;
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
        int at = tab == null || tab < 0 || tab >= proposal.cards().size() ? 0 : tab;
        showProposal(userId, proposal, at, model);
        return answer(userId, htmx, model);
    }

    /** L'editor su una scheda della proposta, con la frase di un rifiuto se c'è. */
    private static void editing(BuilderProposal proposal, int index, String errorKey, Model model) {
        GymCard card = proposal.cards().get(index);
        model.addAttribute("draft", new PlanDraftView(card.name(), card.summary(), card.exercises()));
        model.addAttribute("editingCard", index);
        model.addAttribute("brief", proposal.brief());
        model.addAttribute("proposalError", errorKey);
    }

    /** I passi per HTMX, la pagina intera senza script, sulla strada di Myono. */
    private String answer(UUID userId, String htmx, Model model) {
        if (htmx != null) {
            return PLAN_CREATE_STEPS;
        }
        firstStep(userId, "coach", model);
        return "plan/new";
    }

    /**
     * Una proposta che non c'è più - la sessione scaduta, le schede già create: si torna al builder con la frase. A HTMX con
     * {@code HX-Redirect}, mai con un {@code redirect:} che l'XHR seguirebbe dentro ai passi.
     */
    private static String expired(RedirectAttributes redirect, jakarta.servlet.http.HttpServletRequest request,
            HttpServletResponse response) {
        redirect.addFlashAttribute("draftError", "plan.brief.error.expired");
        return HtmxRedirect.answer(GYM_WITH_MYONO, redirect, request, response);
    }

    /** La prima scheda proposta, che e' l'unica chiesta. */
    private static PlanDraftView firstCardOf(GymDraft proposal) {
        GymCard card = proposal.cards().get(0);
        return new PlanDraftView(card.name(), card.summary(), card.exercises());
    }

    /**
     * Crea tutte le schede proposte dal builder, quelle che la pagina ha mostrato, e se l'atleta l'ha chiesto le porta nel
     * suo piano ({@link #toThePlan}).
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
            return GYM_WITH_MYONO;
        }
        GymBuilder.Created created = builder.createAll(userId, proposal.cards());
        if (created.failed()) {
            redirect.addFlashAttribute("draftError", created.errorKey());
            return GYM_WITH_MYONO;
        }
        session.removeAttribute(BUILDER_PROPOSAL);
        ManualActivityController.forgetTheSheet(session);
        if (gym.isGymCalendar()) {
            return toThePlan(userId, created.ids(), proposal.brief().times(), true, redirect);
        }
        redirect.addFlashAttribute("savedKey", "saved.plans");
        return "redirect:/allenamento";
    }

    /**
     * Crea la scheda dell'editor: scritta dall'atleta, o una sola proposta da Myono e corretta qui.
     *
     * <p>Dal builder (04/10) la casella «Mettila anche in calendario» c'e' sotto una proposta di Myono; dal 03/11 la porta
     * nel piano dell'atleta ({@link #toThePlan}), e le volte a settimana sono quelle dei passi prima, che stanno nello
     * stesso modulo. Dall'08/12 una scheda caricata da «Registra un allenamento» torna al foglio, scelta
     * ({@link ManualActivityController#backAfterACard}).
     */
    @PostMapping("/plans/new")
    public String createStarted(
            @ModelAttribute PlanSaveForm form,
            @ModelAttribute("gymForm") GymBriefForm gym,
            @RequestParam(name = "ritornoGiorni", required = false) Integer ritornoGiorni,
            RedirectAttributes redirect, HttpSession session) {
        UUID userId = currentUser.get().id();
        Integer welcome = welcomeDays(ritornoGiorni);
        return plans.createStarted(userId, form)
                .map(id -> {
                    if (welcome != null) {
                        ManualActivityController.forgetTheSheet(session);
                        return "redirect:/welcome/plan?giorni=" + welcome + "#giorni-scheda";
                    }
                    GymBrief brief = gym.isGymCalendar() ? gym.read().brief() : null;
                    if (brief != null) {
                        ManualActivityController.forgetTheSheet(session);
                        return toThePlan(userId, List.of(id), brief.times(), false, redirect);
                    }
                    // Caricata da «Registra un allenamento» (08/12): si torna al foglio, con questa scheda scelta.
                    Optional<String> sheet = ManualActivityController.backAfterACard(session, id, redirect);
                    if (sheet.isPresent()) {
                        return "redirect:" + sheet.get();
                    }
                    redirect.addFlashAttribute("savedKey", "saved.plan");
                    return "redirect:/plans/" + id;
                })
                .orElse("redirect:/allenamento");
    }

    /**
     * «Mettila anche in calendario» della creazione guidata, dal 03/11 (Luca: <i>«Mettila anche in calendario anche in
     * guidata»</i>; DA-FARE §65, una strada sola): le schede appena create prendono le palestre del piano dell'atleta che ha
     * la palestra ({@code PlanBookService.takeTheGymDays}), e si arriva alla pagina del piano con la frase che lo dice; senza
     * un piano così si arriva a «Nuovo piano» con la palestra e queste schede gia' scelte sotto «Uso le mie», e la frase che
     * dice perche'. Un piano di schede nuovo non nasce piu': era l'ultima porta che lo creava.
     *
     * @param days le volte a settimana dei passi prima, per le sedute del piano nuovo
     */
    private String toThePlan(UUID userId, List<UUID> cards, int days, boolean many, RedirectAttributes redirect) {
        var taken = book.takeTheGymDays(userId, cards);
        if (taken.isPresent()) {
            redirect.addFlashAttribute("successKey", many ? "saved.plans.inThePlan" : "saved.plan.inThePlan");
            return "redirect:/piani/" + taken.get().planId();
        }
        redirect.addFlashAttribute("successKey", many ? "saved.plans.toAPlan" : "saved.plan.toAPlan");
        return "redirect:" + PlanBookController.newPlanWith(cards, days);
    }

    @PostMapping("/plans")
    public String create(@RequestParam(required = false) String name) {
        return plans.create(currentUser.get().id(), name, SportType.STRENGTH)
                .map(id -> "redirect:/plans/" + id)
                .orElse("redirect:/allenamento");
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
    public String saveBlocks(@PathVariable UUID planId, @ModelAttribute app.myono.dto.PlanBlocksForm form,
            @RequestParam(name = "command", required = false) String command,
            @RequestParam(name = "saveAs", required = false) String saveAs,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        // «Salva modifiche» (04/12): la scheda intera, applicata a questa o in una nuova. Senza saveAs è una pagina aperta
        // prima del rilascio, che salva ancora da sola a ogni campo: la strada di prima, finché una pagina così può esistere.
        if ("new".equals(saveAs) || "this".equals(saveAs)) {
            return saveTheDraft(userId, planId, form, saveAs, redirect);
        }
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
            Optional<app.myono.dto.TrainingPlanView> saved = plans.find(userId, planId);
            if (saved.isEmpty()) {
                response.setHeader("HX-Redirect", "/allenamento");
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
        // Le spunte restano dopo «Duplica» (26/10): lavoro e recupero si duplicano tre volte di fila, senza rispuntarli.
        if ("duplicate".equals(command)) {
            redirect.addFlashAttribute("blocksPicked", form.getPicked());
        }
        // I blocchi arrivano chiusi (03/12), e un comando ricarica la pagina: il blocco su cui si lavorava torna aperto, e
        // la pagina va a lui.
        Integer open = openAfter(command, form);
        if (open != null) {
            redirect.addFlashAttribute("blockOpen", open);
            return "redirect:/plans/" + planId + "#blocco-" + open;
        }
        return "redirect:/plans/" + planId + "#blocchi";
    }

    /**
     * Le modifiche in sospeso di una scheda a blocchi (04/12, Luca: «salvando deve chiedere se crearne una nuova con le
     * modifiche o applicare le modifiche a quella»): «Applica a questa scheda» la riscrive
     * ({@link app.myono.service.TrainingPlanService#rewriteBlocks}), «Crea una nuova scheda» ne fa nascere un'altra e ci porta
     * ({@link app.myono.service.TrainingPlanService#copyBlocks}). Un rifiuto torna alla scheda com'era scritta, con la frase;
     * al tetto delle schede, la frase del tetto.
     */
    private String saveTheDraft(UUID userId, UUID planId, app.myono.dto.PlanBlocksForm form, String saveAs,
            RedirectAttributes redirect) {
        if ("new".equals(saveAs)) {
            app.myono.service.TrainingPlanService.BlocksCreated created = plans.copyBlocks(userId, planId, form);
            if (created.planId() != null) {
                redirect.addFlashAttribute("blocksSaved", true);
                return "redirect:/plans/" + created.planId() + "#blocchi";
            }
            redirect.addFlashAttribute("blocksTyped", form);
            redirect.addFlashAttribute(BUILDER_ERROR, created.refusal() == null ? "plan.copy.full" : created.refusal());
            redirect.addFlashAttribute(BUILDER_ERROR_WHERE, form.getRefusedAt());
            return "redirect:/plans/" + planId + "#blocchi";
        }
        Optional<String> refused = plans.rewriteBlocks(userId, planId, form);
        if (refused.isPresent()) {
            redirect.addFlashAttribute("blocksTyped", form);
            redirect.addFlashAttribute(BUILDER_ERROR, refused.get());
            redirect.addFlashAttribute(BUILDER_ERROR_WHERE, form.getRefusedAt());
        } else {
            redirect.addFlashAttribute("blocksSaved", true);
        }
        return "redirect:/plans/" + planId + "#blocchi";
    }

    /**
     * Il blocco da riaprire dopo un comando della scheda salvata, per posizione: quello nuovo dopo «+ Aggiungi blocco», quello
     * della serie aggiunta o tolta. Null per gli altri comandi, dopo i quali i blocchi restano tutti chiusi.
     */
    public static Integer openAfter(String command, app.myono.dto.PlanBlocksForm form) {
        List<app.myono.dto.PlanBlocksForm.BlockRow> rows = form.getBlocks() == null ? List.of() : form.getBlocks();
        if ("addBlock".equals(command)) {
            return rows.size();
        }
        if (command == null || !(command.startsWith("addSet:") || command.startsWith("removeSet:"))) {
            return null;
        }
        String id = command.split(":")[1];
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i) != null && rows.get(i).getId() != null && rows.get(i).getId().toString().equals(id)) {
                return i;
            }
        }
        return null;
    }

    /**
     * «Crea scheda» di uno sport a blocchi: la scheda nasce con i blocchi scritti. Un rifiuto torna al passo «Scheda»
     * com'era scritto, con la frase, e niente e' creato. Il comando ({@code command}) lo mandava la pagina dei blocchi
     * di una scheda nuova, fino al 09/10: una pagina aperta allora lo manda ancora, e si applica dopo.
     *
     * @param scritta the card was written by Myono: the refusal goes back to that page, not to the one with the questions
     */
    @PostMapping("/plans/new/blocks")
    public String createBlocks(@ModelAttribute app.myono.dto.PlanBlocksForm form,
            @RequestParam(name = "command", required = false) String command,
            @RequestParam(name = "scritta", required = false) String scritta, RedirectAttributes redirect) {
        TrainingPlanService.BlocksCreated created = plans.createBlocks(currentUser.get().id(), form, command);
        if (created.refusal() != null) {
            redirect.addFlashAttribute("blocksTyped", form);
            redirect.addFlashAttribute(BUILDER_ERROR, created.refusal());
            redirect.addFlashAttribute(BUILDER_ERROR_WHERE, form.getRefusedAt());
            String name = app.myono.dto.SportCardBrief.nameOf(form.getSportName());
            return "redirect:" + (SportType.OTHER.id().equals(form.getSport()) && name != null ? SportCardController.pageOf(name)
                    : "/plans/new?sport=" + scheduleSport(form.getSport()).id())
                    + (scritta != null ? "&scritta=1" : "") + "#blocchi";
        }
        if (created.planId() == null) {
            return "redirect:/allenamento";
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
    private String blocksPage(app.myono.dto.TrainingPlanView plan, Model model) {
        model.addAttribute("plan", plan);
        if (!model.containsAttribute("blocksTyped")) {
            app.myono.dto.PlanBlocksForm typed = new app.myono.dto.PlanBlocksForm();
            typed.setName(plan.name());
            typed.setSport(plan.sport().id());
            typed.setSportName(plan.sportName());
            if (plan.blocks().isEmpty()) {
                typed.getBlocks().add(app.myono.dto.PlanBlocksForm.BlockRow.uniform(
                        app.myono.model.TrainingPlanBlock.Kind.WORK, 1, null, null, null, null, null));
            }
            typed.getBlocks().addAll(app.myono.dto.PlanBlocksForm.rowsOf(plan.blocks(), catalogId -> templates.exerciseName(
                    catalogId, org.springframework.context.i18n.LocaleContextHolder.getLocale())));
            model.addAttribute("blocksTyped", typed);
        }
        model.addAttribute("blockKinds", app.myono.model.TrainingPlanBlock.Kind.CHOSEN);
        model.addAttribute("hyroxStations", app.myono.model.HyroxStation.values());
        model.addAttribute("mostBlocks", app.myono.model.TrainingPlan.MOST_BLOCKS);
        model.addAttribute("mostSets", app.myono.model.TrainingPlanBlock.MOST_SETS);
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
            app.myono.dto.PlanExerciseView exercise = plan.exercises().get(at);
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
            // La carta torna aperta (04/12, la riga stretta): il comando l'ha premuto chi ci stava lavorando.
            model.addAttribute("cardOpen", true);
            // La carta sola, al posto di se stessa: le altre non si toccano, e in una si puo' star scrivendo.
            response.setHeader("HX-Retarget", "#exercise-" + exerciseId);
            response.setHeader("HX-Reswap", "outerHTML");
            return CARD_ANSWER;
        }).orElseGet(() -> goneToTheChoice(response));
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
    private String savedAnswer(Model model, app.myono.dto.PlanExerciseView exercise, boolean nameChanged,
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
    private static java.util.Set<UUID> filledWeights(PlanSaveForm.ExerciseRow row, app.myono.dto.PlanExerciseView saved) {
        java.util.Set<UUID> sentEmpty = new java.util.HashSet<>();
        for (PlanSaveForm.SetRow set : row.getSets() == null ? List.<PlanSaveForm.SetRow>of() : row.getSets()) {
            if (set != null && set.getId() != null && app.myono.dto.SetFields.weightKg(set.getWeightKg()) == null) {
                sentEmpty.add(set.getId());
            }
        }
        java.util.Set<UUID> filled = new java.util.HashSet<>();
        for (app.myono.dto.PlanSetView set : saved.sets()) {
            if (sentEmpty.contains(set.id()) && set.weightKg() != null) {
                filled.add(set.id());
            }
        }
        return filled;
    }

    /** Le serie il cui recupero salvato non e' quello mandato: lo ha riempito il server dalle ripetizioni. */
    private static java.util.Set<UUID> filledRests(PlanSaveForm.ExerciseRow row, app.myono.dto.PlanExerciseView saved) {
        java.util.Map<UUID, String> sent = new java.util.HashMap<>();
        for (PlanSaveForm.SetRow set : row.getSets() == null ? List.<PlanSaveForm.SetRow>of() : row.getSets()) {
            if (set != null && set.getId() != null) {
                sent.put(set.getId(), set.getRestSeconds() == null ? "" : set.getRestSeconds().strip());
            }
        }
        java.util.Set<UUID> filled = new java.util.HashSet<>();
        for (app.myono.dto.PlanSetView set : saved.sets()) {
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
    private static void typedBack(app.myono.dto.TrainingPlanView plan, Model model) {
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
        UUID userId = currentUser.get().id();
        // Lo sport prima di cancellare: «Scegli la scheda» si riapre su quello (24/10), dove la scheda non c'e' piu'.
        SportType sport = plans.find(userId, planId).map(app.myono.dto.TrainingPlanView::sport).orElse(null);
        // Dal Cestino (20/11): copiata, poi eliminata come prima; la frase con «Ripristina» la disegna il layout. Vuoto vuol
        // dire che non c'era, o che un piano aperto la usa: nel secondo caso la scheda c'è ancora, e la sua pagina lo dice.
        java.util.Optional<UUID> kept = trash.throwAwayCard(userId, planId);
        if (kept.isEmpty() && plans.find(userId, planId).isPresent()) {
            redirect.addFlashAttribute(BUILDER_ERROR, "plan.error.inAPlan");
            return "redirect:/plans/" + planId;
        }
        kept.ifPresent(id -> redirect.addFlashAttribute("trashedId", id));
        return toTheChoice(sport);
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
            @RequestParam(required = false) String ritorno, @RequestParam(required = false) Integer giorni,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        // Con lo script il modulo parte con HTMX, perché l'invio si veda (DA-FARE §35): a lui HX-Redirect.
        Integer welcome = "welcome".equals(ritorno) ? welcomeDays(giorni) : null;
        return HtmxRedirect.answer(imported(photos, welcome, redirect), redirect, request, response);
    }

    /**
     * I giorni della scheda della configurazione, se sono fra quelli che il passo chiede; altrimenti nessun ritorno. Un
     * numero, e l'indirizzo lo scrive il server: un percorso preso dalla richiesta sarebbe un rimando aperto.
     */
    static Integer welcomeDays(Integer giorni) {
        return giorni != null && giorni >= 1 && giorni <= OnboardingController.GYM_MOST_CARDS ? giorni : null;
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
        // Più foto di quelle che una lettura prende: fermata prima del tetto e senza aprirne una (25/11).
        String tooMany = PhotoIntake.overTheMost(photos, PhotoIntake.SCHEDULE);
        if (tooMany != null) {
            redirect.addFlashAttribute("scanError", tooMany);
            return refused;
        }
        if (photoLimit.blocks(userId, photos)) {
            redirect.addFlashAttribute("scanError", "photo.error.tooMany");
            return refused;
        }
        PhotoIntake.Taken taken = intake.from(photos, PhotoIntake.SCHEDULE);
        app.myono.dto.ScannedBlocks scanned = taken.refused() ? app.myono.dto.ScannedBlocks.unavailable(taken.errorKey())
                : taken.images().isEmpty() ? app.myono.dto.ScannedBlocks.unavailable("plan.scan.error.noPhoto")
                : vision.readBlocks(userId, sport, taken.images());
        if (!scanned.isRead()) {
            if (scanned.messageKey() != null) {
                redirect.addFlashAttribute("scanError", scanned.messageKey());
            }
            return refused;
        }
        app.myono.dto.PlanBlocksForm read = scanned.form();
        // Letta da una foto: il modulo lo porta in un campo nascosto, anche dopo un rifiuto, e la scheda nasce fra le
        // importate (06/12, V275).
        read.setImported(true);
        redirect.addFlashAttribute("blocksTyped", read);
        redirect.addFlashAttribute("blocksScanned", true);
        return "redirect:/plans/new?sport=" + sport.id() + "#blocchi";
    }

    /**
     * Le foto lette, o il rifiuto. Dalla configurazione ({@code welcome}, i giorni della scheda) un rifiuto torna al passo
     * della scheda, con la frase sopra ai giorni, e una lettura riuscita porta il ritorno fino all'editor.
     */
    private String imported(List<MultipartFile> photos, Integer welcome, RedirectAttributes redirect) {
        String refusedTo = welcome == null ? PHOTO_REFUSED : "redirect:/welcome/plan?giorni=" + welcome + "#giorni-scheda";
        UUID userId = currentUser.get().id();
        // Più foto di quelle che una lettura prende: fermata prima del tetto e senza aprirne una (25/11).
        String tooMany = PhotoIntake.overTheMost(photos, PhotoIntake.SCHEDULE);
        if (tooMany != null) {
            redirect.addFlashAttribute("scanError", tooMany);
            return refusedTo;
        }
        if (photoLimit.blocks(userId, photos)) {
            redirect.addFlashAttribute("scanError", "photo.error.tooMany");
            return refusedTo;
        }
        // Una scheda che non potrebbe nascere non si legge: la lettura e' una chiamata al modello.
        if (plans.isFull(userId)) {
            redirect.addFlashAttribute("scanError", "plan.scan.error.full");
            return refusedTo;
        }

        ScannedSchedule scanned = read(userId, photos);
        if (!scanned.isRead()) {
            if (scanned.messageKey() != null) {
                redirect.addFlashAttribute("scanError", scanned.messageKey());
            }
            return refusedTo;
        }

        // Non si crea niente (19/10): la foto riempie il passo «Nome ed esercizi» di «La scrivo io», con il nome da
        // scrivere, e la scheda nasce con «Crea scheda» (TrainingPlanService.scannedDraft).
        return plans.scannedDraft(userId, scanned.exercises())
                .map(draft -> {
                    redirect.addFlashAttribute(SCANNED_DRAFT, draft);
                    if (welcome != null) {
                        redirect.addFlashAttribute(WELCOME_RETURN, welcome);
                    }
                    return "redirect:/plans/new?sport=" + SportType.STRENGTH.id() + "#plan-create-steps";
                })
                .orElseGet(() -> {
                    redirect.addFlashAttribute("scanError", "plan.scan.error.noExercises");
                    return refusedTo;
                });
    }

    /*
      QUI C'ERA "SCRIVILA TU", e se n'e' andato con la carta che lo chiamava.

      Scriveva sulla scheda aperta: il primo giorno in fondo a quello che c'era gia' - da cui la
      spunta di conferma - e gli altri giorni come schede nuove. Adesso la proposta si chiede mentre
      la scheda si crea, non dopo averne creata una vuota, e non scrive niente finche' l'atleta non
      preme "Crea scheda": vedi draftPlan() qui sopra.

    */

    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     */
    private ScannedSchedule read(UUID userId, List<MultipartFile> photos) {
        PhotoIntake.Taken taken = intake.from(photos, PhotoIntake.SCHEDULE);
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
     *
     * <p><b>Dal 25/11 il «+» apre il catalogo con i filtri</b> (Luca: «5 ok»): tornano gli esercizi scelti
     * ({@code catalogId}, anche piu' d'uno) o il nome scritto nella ricerca ({@code name}), e si aggiungono quelli
     * ({@link TrainingPlanService#addFromCatalog}); la pagina va alla prima carta nuova. Senza script il modulo parte
     * vuoto, e nasce «Nuovo esercizio».
     */
    @PostMapping("/plans/{planId}/exercises")
    public String addExercise(@PathVariable UUID planId,
            @RequestParam(name = "catalogId", required = false) List<String> catalogIds,
            @RequestParam(name = "name", required = false) String name,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        // Dal catalogo con i filtri (25/11): gli esercizi scelti, o il nome scritto; senza nessuno dei due, il «+» di sempre.
        // Gli id del catalogo non hanno virgole: la lista che Spring spezza sulla virgola con un valore solo non li tocca.
        boolean chosen = (catalogIds != null && !catalogIds.isEmpty()) || (name != null && !name.isBlank());
        UUID added = (chosen ? plans.addFromCatalog(userId, planId, catalogIds, name, language())
                : plans.addExercise(userId, planId)).orElse(null);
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
            boolean pageOpen, app.myono.service.CatalogSheet.Sheet all) {

        /** Senza «O cerca fra tutti»: i simili e basta. */
        public SwapSheet(UUID planId, UUID exerciseId, TrainingPlanService.Swap swap, String language, boolean pageOpen) {
            this(planId, exerciseId, swap, language, pageOpen, null);
        }
    }

    /**
     * Il catalogo con i filtri sotto ai simili di «Sostituisci» (25/11, il mock D). Con un setter e opzionale: le prove
     * che costruiscono il controller a mano hanno il foglio con i simili soltanto, com'era.
     */
    private app.myono.service.CatalogSheet catalogSheets;

    @org.springframework.beans.factory.annotation.Autowired
    public void setCatalogSheets(app.myono.service.CatalogSheet catalogSheets) {
        this.catalogSheets = catalogSheets;
    }

    private SwapSheet swapSheet(UUID userId, UUID planId, UUID exerciseId, TrainingPlanService.Swap swap,
            boolean pageOpen) {
        app.myono.service.CatalogSheet.Sheet all = catalogSheets == null ? null
                : catalogSheets.toReplace(userId, swap.catalogId(), swap.options());
        return new SwapSheet(planId, exerciseId, swap, language(), pageOpen, all);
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
        UUID userId = currentUser.get().id();
        return plans.swapsFor(userId, planId, exerciseId)
                .map(swap -> {
                    model.addAttribute("swap", swapSheet(userId, planId, exerciseId, swap, false));
                    return "fragments/replace-exercise :: sheet";
                })
                .orElse("fragments/load-trend :: nothing");
    }

    /**
     * Sostituisce l'esercizio con quello scelto nel foglio, e torna alla scheda. L'id lo controlla il servizio contro
     * i simili o, dal 25/11, gli esercizi contati allo stesso modo («O cerca fra tutti»); un id che non lo è non scrive
     * niente, e la pagina lo dice.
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
     * <p>A schedule that is not the caller's sends the athlete back to «Scegli la scheda» rather than into a broken
     * tracker page. One without exercises goes back to itself, saying so: «Esegui» is off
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
            // Dalla carta di oggi si torna alla home (un valore chiuso, mai un indirizzo); dalla scheda, alla scheda.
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
        if (start.refusalKey() != null) {
            // Il tetto delle sedute del giorno (14/11): alla scheda, con la frase in cima, come la
            // scheda vuota.
            redirect.addFlashAttribute(BUILDER_ERROR, start.refusalKey());
            return "redirect:/plans/" + planId;
        }
        // Il rifiuto torna a «Scegli la scheda», che dice quale allenamento e' aperto e porta dentro (la libreria, dove
        // tornava «Esegui» premuto li', non c'e' piu' dal 24/10).
        return "redirect:/allenamento";
    }

    /**
     * The builder in place for HTMX, a redirect for everyone else - and for HTMX on a plan that is not
     * there any more, {@code HX-Redirect} to «Scegli la scheda», never a {@code redirect:}.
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
            // caller's has no fragment to render. The browser is told to go to «Scegli la scheda» with
            // HX-Redirect and a 204: a redirect: was followed by the XHR, and the whole library, bar
            // and scripts included, landed inside #plan-builder (scan S-257).
            return plans.find(currentUser.get().id(), planId).map(plan -> {
                model.addAttribute("plan", plan);
                model.addAttribute(BUILDER_ERROR, errorKey);
                builderReads(currentUser.get().id(), plan, model);
                return BUILDER;
            }).orElseGet(() -> goneToTheChoice(response));
        }
        return "redirect:/plans/" + planId + (exerciseId == null ? "#plan-read" : "#exercise-" + exerciseId);
    }

    /**
     * Quello che il costruttore legge oltre alla scheda, nei due posti che lo disegnano intero (la pagina e la risposta
     * a un comando): uno solo, perché una lettura dimenticata nel secondo fa sparire il suo pezzo al primo comando.
     * Gli andamenti dei carichi, per voce di scheda, una lettura sola per tutta la pagina come nell'allenamento; e dove
     * fa male, con gli esercizi che lo caricano (lotto 2, 06/10), per la riga sotto «Esegui».
     */
    private void builderReads(UUID userId, app.myono.dto.TrainingPlanView plan, Model model) {
        model.addAttribute("trends", sessions.loadTrendsOfPlan(userId, plan));
        if (muscles != null && plan.sport() == app.myono.model.SportType.STRENGTH) {
            boolean female = users.findProfile(userId).map(app.myono.dto.AthleteProfile::sex).orElse(null)
                    == app.myono.model.Sex.FEMALE;
            model.addAttribute("planMuscles", muscles.ofPlan(plan, female).orElse(null));
        }
        model.addAttribute("planPain", sessions.painOfPlan(userId, plan.id(), LocaleContextHolder.getLocale())
                .orElse(null));
    }

    /**
     * «Salva modifiche» della scheda di palestra (04/12, DA-FARE §120): la scheda intera, applicata a questa
     * ({@link TrainingPlanService#rewriteGym}) o in una nuova ({@link TrainingPlanService#copyGym}), come le schede a blocchi. Un
     * rifiuto torna alla scheda con la frase; al tetto delle schede, la frase del tetto.
     */
    @PostMapping("/plans/{planId}/gym")
    public String saveGymDraft(@PathVariable UUID planId, @ModelAttribute PlanSaveForm form,
            @RequestParam(name = "saveAs", required = false) String saveAs, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if ("new".equals(saveAs)) {
            TrainingPlanService.BlocksCreated created = plans.copyGym(userId, planId, form);
            if (created.planId() != null) {
                redirect.addFlashAttribute("savedKey", "saved.plan");
                return "redirect:/plans/" + created.planId();
            }
            if (created.refusal() == null) {
                return "redirect:/plans/" + planId;
            }
            redirect.addFlashAttribute(BUILDER_ERROR, created.refusal());
            redirect.addFlashAttribute("gymTyped", app.myono.dto.SavedGymDraft.typed(form));
            return "redirect:/plans/" + planId + "#plan-read";
        }
        Optional<TrainingPlanService.Refusal> refused = plans.rewriteGym(userId, planId, form);
        if (refused.isPresent()) {
            redirect.addFlashAttribute(BUILDER_ERROR, refused.get().messageKey());
            redirect.addFlashAttribute("gymTyped", app.myono.dto.SavedGymDraft.typed(form));
            redirect.addFlashAttribute("draftOpen", refusedAt(form, refused.get().exerciseId()));
        } else {
            redirect.addFlashAttribute("savedKey", "saved.plan");
        }
        return "redirect:/plans/" + planId + "#plan-read";
    }

    /** Il posto nel modulo della carta respinta, da aprire perché la frase si legga accanto al campo; null per il titolo. */
    static Integer refusedAt(PlanSaveForm form, UUID exerciseId) {
        List<PlanSaveForm.ExerciseRow> rows = form.getExercises() == null ? List.of() : form.getExercises();
        for (int i = 0; exerciseId != null && i < rows.size(); i++) {
            if (rows.get(i) != null && exerciseId.equals(rows.get(i).getId())) {
                return i;
            }
        }
        return null;
    }

    /** Una scheda che non c'e' piu', a una richiesta HTMX: a «Scegli la scheda» con HX-Redirect, mai un redirect:. */
    private static String goneToTheChoice(HttpServletResponse response) {
        response.setHeader("HX-Redirect", "/allenamento");
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }
}
