package app.myono.controller;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.GymBrief;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteEventView;
import app.myono.dto.Days;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymDays;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanGymCard;
import app.myono.dto.PlanShape;
import app.myono.dto.PlanSplit;
import app.myono.dto.SportCardBrief;
import app.myono.dto.RaceCourse;
import app.myono.dto.RaceAnswer;
import app.myono.dto.TextLimits;
import app.myono.dto.WeekdayChoice;
import app.myono.model.EventKind;
import app.myono.model.Experience;
import app.myono.model.RaceDistance;
import app.myono.model.GymPlace;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.model.UsedFeature;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.FeatureUses;
import app.myono.service.NamedSports;
import app.myono.service.PlanBookService;
import app.myono.service.PlanFeatures;
import app.myono.service.PlanFromAnswers;
import app.myono.service.RaceOutlook;
import app.myono.service.Durations;
import app.myono.service.PlanProposals;
import app.myono.service.RecentRuns;
import app.myono.service.UserService;
import app.myono.service.WeekShare;
import app.myono.util.RateLimiter;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * «Nuovo piano» in three questions (28/12, Davide: «dobbiamo snellire al massimo»): why the athlete trains, what this plan
 * trains and the days they have. For a race, after the first, what race it is and when and where it is run (29/12, Davide:
 * «chiedermi espressamente che tipo di gara è, sport, eventuale distanza, data, luogo … sempre a step per schermate»). It
 * took the place of a form of seventeen steps that testers did not finish. The rest comes from the profile and from the guides ({@link PlanFromAnswers}), and the
 * athlete corrects the week they see ({@link PlanProposalController}).
 *
 * <p>What it trains is asked every time (29/12, Davide: «negli obiettivi dici che sport fai, nel piano dici per quali sport è
 * quel piano»): the sports of the profile are the ticks it starts from, and no more than that.
 *
 * <p>Every question is a page of its own, and its answer is kept in the session as it is given: «Indietro» is always the
 * question before, answered.
 */
@Controller
public class NewPlanController {

    /** The answers given so far, in the athlete's session. */
    static final String ANSWERS = "myono.planAnswers";

    static final String WHY = "/piani/nuovo";
    static final String RACE = "/piani/nuovo/gara";
    static final String RACE_KIND = "/piani/nuovo/gara/tipo";
    /** «Per questa data è troppo» (01/01): only when it is. */
    static final String RACE_TARGET = "/piani/nuovo/gara/obiettivo";
    static final String RACE_DATE = "/piani/nuovo/gara/quando";
    static final String SPORTS = "/piani/nuovo/discipline";
    static final String MAIN = "/piani/nuovo/principale";
    static final String YEARS = "/piani/nuovo/livello";
    static final String GYM = "/piani/nuovo/palestra";
    static final String WORDS = "/piani/nuovo/come";
    static final String CARDS = "/piani/nuovo/schede";

    static final String CALISTHENICS = "calisthenics";

    /** «So il giorno», beside the months for who does not know it yet. */
    static final String ON_A_DAY = "giorno";

    /** «Un'altra gara», under the ones of the calendar. */
    static final String ANOTHER = "nuova";

    /** The sports a race is offered for; any other is written. */
    static final List<SportType> RACE_SPORTS = List.of(SportType.RUNNING, SportType.TRAIL, SportType.HYROX, SportType.OCR,
            SportType.CROSSFIT);

    /** How far a race can be: the limit of a plan towards one. */
    private static final int MOST_DAYS_AHEAD = 731;

    private final PlanBookService book;
    private final PlanProposals proposals;
    private final PendingPlans pending;
    private final PlanWords words;
    private final PlanFeatures features;
    private final AthleteEventService events;
    private final UserService users;
    private final FeatureUses uses;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final RateLimiter rateLimiter;
    private final RecentRuns runsOf;
    private final GymWishesPage gymPage;
    private final long eventsPerHour;

    public NewPlanController(PlanBookService book, PlanProposals proposals, PendingPlans pending, PlanWords words, PlanFeatures features,
            AthleteEventService events, UserService users, FeatureUses uses, CurrentUserProvider currentUser,
            CurrentAthlete athlete, RateLimiter rateLimiter, RecentRuns runsOf, GymWishesPage gymPage, @Value("${app.ratelimit.events-per-hour:30}") long eventsPerHour) {
        this.book = book;
        this.proposals = proposals;
        this.pending = pending;
        this.words = words;
        this.features = features;
        this.events = events;
        this.users = users;
        this.uses = uses;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.rateLimiter = rateLimiter;
        this.runsOf = runsOf;
        this.gymPage = gymPage;
        this.eventsPerHour = eventsPerHour;
    }

    /** What a sport written by hand loads; null in the tests that do not ask. */
    private NamedSports namedSports;

    @Autowired(required = false)
    public void setNamedSports(NamedSports namedSports) {
        this.namedSports = namedSports;
    }

    /**
     * «Per cosa ti vuoi allenare?». Two ways in have already answered it, and open the question after: {@code ?evento=}, from a date of the calendar
     * («Crea un piano per questa gara»), and {@code ?scheda=}, with the gym cards just made by the guided creation. A date or
     * a card that is not the athlete's counts as none.
     */
    @GetMapping("/piani/nuovo")
    public String why(@RequestParam(required = false) String evento, @RequestParam(required = false) List<String> scheda,
            Locale locale, HttpSession session, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        if (answers.reason() == null) {
            uses.count(userId, UsedFeature.PLAN_FORM_OPENED);
        }
        Optional<PlanAnswers> known = evento != null ? fromTheDate(answers, uuid(evento))
                : scheda != null ? fromTheCards(answers, scheda, locale) : Optional.empty();
        if (known.isPresent()) {
            // The same refusal of «Preparare una gara», before two more pages: a plan towards a race is of the Pro.
            if (known.get().reason() == PlanReason.RACE && !features.allows(userId, PlanFeatures.Feature.RACE_PLANS)) {
                return refused(PlanFeatures.Feature.RACE_PLANS.messageKey(), answers, redirect);
            }
            session.setAttribute(ANSWERS, known.get());
            // «Le schede sono salvate…» was written for the page the athlete ends on.
            if (model.getAttribute("successKey") != null) {
                redirect.addFlashAttribute("successKey", model.getAttribute("successKey"));
            }
            return "redirect:" + (known.get().reason() == PlanReason.RACE ? RACE_KIND : SPORTS);
        }
        model.addAttribute("reasons", PlanReason.ASKED);
        model.addAttribute("answers", answers);
        return page("training/plan-why", WHY, answers, null, model);
    }

    @PostMapping("/piani/nuovo")
    public String because(@RequestParam(required = false) String perche, HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        PlanReason why = PlanReason.fromForm(perche);
        if (why == null) {
            return refused("trainingPlan.error.purpose", answers, redirect);
        }
        // Said at once, not after two more questions: a plan towards a race is of the Pro.
        if (why == PlanReason.RACE && !features.allows(userId, PlanFeatures.Feature.RACE_PLANS)) {
            return refused(PlanFeatures.Feature.RACE_PLANS.messageKey(), answers, redirect);
        }
        session.setAttribute(ANSWERS, answers.because(why));
        return "redirect:" + (why == PlanReason.RACE ? RACE : SPORTS);
    }

    /** «Quale gara?»: the ones of the calendar, for who has some; for everybody else the first question is what race it is. */
    @GetMapping("/piani/nuovo/gara")
    public String race(HttpSession session, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        if (answers.reason() != PlanReason.RACE) {
            return "redirect:" + WHY;
        }
        AthleteEventView date = dateOf(answers);
        if (answers.eventId() != null && date == null) {
            // Removed from the calendar meanwhile: the page would send back here for ever.
            answers = answers.because(PlanReason.RACE);
            session.setAttribute(ANSWERS, answers);
        }
        List<AthleteEventView> marked = markedRaces(userId);
        if (marked.isEmpty()) {
            for (String said : List.of("planError", "planErrorArg")) {
                if (model.getAttribute(said) != null) {
                    redirect.addFlashAttribute(said, model.getAttribute(said));
                }
            }
            return "redirect:" + RACE_KIND;
        }
        model.addAttribute("races", marked);
        model.addAttribute("answers", answers);
        return page("training/plan-race", RACE, answers, date, model);
    }

    /** One tap: a race of the calendar, which says already some of the next page, or another one. */
    @PostMapping("/piani/nuovo/gara")
    public String which(@RequestParam(required = false) String segnata, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        if (answers.reason() != PlanReason.RACE) {
            return "redirect:" + WHY;
        }
        PlanAnswers said = ANOTHER.equals(segnata) ? answers.because(PlanReason.RACE)
                : fromTheDate(answers, uuid(segnata)).filter(one -> one.reason() == PlanReason.RACE).orElse(null);
        if (said == null) {
            return refused("trainingPlan.error.event", answers, redirect);
        }
        session.setAttribute(ANSWERS, said);
        return "redirect:" + RACE_KIND;
    }

    /** «Che gara è?»: the sport, how long where it has a length, and what the athlete wants to say of it. */
    @GetMapping("/piani/nuovo/gara/tipo")
    public String kind(HttpSession session, Model model, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        if (answers.reason() != PlanReason.RACE) {
            return "redirect:" + WHY;
        }
        AthleteEventView date = dateOf(answers);
        if (answers.eventId() != null && date == null) {
            return refused("trainingPlan.error.event", answers, redirect);
        }
        RaceAnswer race = answers.race();
        model.addAttribute("race", race);
        model.addAttribute("raceSports", RACE_SPORTS);
        // The sport of a date of the calendar that is none of these: its tile comes first, or the choice would be lost.
        model.addAttribute("otherSport", race.sport() == null || race.sport() == SportType.OTHER || RACE_SPORTS.contains(race.sport())
                ? null : race.sport());
        model.addAttribute("distances", RaceDistance.values());
        model.addAttribute("version", version(race.sport(), race.sportName(), race.distance(), race.km(), race.climb(), race.details(), race.targetS()));
        return page("training/plan-race-kind", RACE_KIND, answers, date, model);
    }

    /** What was typed is kept even when it is refused. */
    @PostMapping("/piani/nuovo/gara/tipo")
    public String isOf(@RequestParam(required = false) String sport, @RequestParam(required = false) String altro,
            @RequestParam(required = false) String distanza, @RequestParam(required = false) String km,
            @RequestParam(required = false) String salita, @RequestParam(required = false) String dettagli, @RequestParam(required = false) String tempo,
            HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        if (answers.reason() != PlanReason.RACE) {
            return "redirect:" + WHY;
        }
        SportType typed = sportsOf(sport == null ? List.of() : List.of(sport), "?").stream().findFirst().orElse(null);
        SportType which = typed == null || typed == SportType.OTHER || RACE_SPORTS.contains(typed) || typed == answers.race().sport()
                ? typed : null;
        String written = which == SportType.OTHER ? TextLimits.clip(altro, TextLimits.TRAINING_PLAN_SPORT) : null;
        // A name that is one of our sports is that sport, with its own plan: «corsa a ostacoli» is an OCR.
        SportType ours = SportCardBrief.ours(written).map(SportCardBrief.Ours::sport).filter(SportType.declarable()::contains).orElse(null);
        if (ours != null) {
            which = ours;
            written = null;
        }
        RaceDistance far = which == SportType.RUNNING ? RaceDistance.fromForm(distanza) : null;
        boolean writesKm = far == RaceDistance.OTHER || which != null && HAVE_A_LENGTH.contains(which);
        RaceCourse course = RaceCourse.typed(writesKm ? km : null, which == SportType.TRAIL ? salita : null, null);
        RaceCourse read = course == null ? RaceCourse.NONE : course;
        RaceAnswer race = answers.race().is(which, written, far, read.km(), read.climb(), TextLimits.clip(dettagli, TextLimits.EVENT_NOTE));
        boolean wantsATime = tempo != null && !tempo.isBlank() && HAVE_A_TIME.contains(which);
        Integer time = wantsATime ? RaceOutlook.timeOf(TextLimits.clip(tempo, TextLimits.RACE_TIME), race) : null;
        PlanAnswers said = answers.towards(race.in(time));
        session.setAttribute(ANSWERS, said);
        String refusal = which == null ? "plan.race.error.sport"
                : which == SportType.OTHER && (written == null || written.isBlank()) ? "plan.race.error.sportName"
                : which == SportType.RUNNING && far == null ? "plan.race.error.distance"
                : course == null || !said.race().knowsWhat() ? "plan.race.error.km"
                : wantsATime && time == null ? "plan.race.error.time" : null;
        return refusal != null ? refused(refusal, said, redirect)
                : "redirect:" + (said.eventId() == null ? RACE_DATE : afterTheRace(said));
    }

    /** «Quando e dove?», for a race that is not in the calendar: it goes there with the plan. */
    @GetMapping("/piani/nuovo/gara/quando")
    public String date(Locale locale, HttpSession session, Model model) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        if (answers.reason() != PlanReason.RACE || !answers.race().knowsWhat()) {
            return "redirect:" + (answers.reason() != PlanReason.RACE ? WHY : RACE_KIND);
        }
        if (answers.eventId() != null) {
            return "redirect:" + RACE_KIND;
        }
        LocalDate today = athlete.now().today();
        RaceAnswer race = answers.race();
        model.addAttribute("race", race);
        model.addAttribute("months", PlanAnswers.MONTHS.stream().collect(Collectors.toMap(many -> many,
                many -> PlanFromAnswers.sundayIn(many, today), (one, same) -> one, TreeMap::new)));
        model.addAttribute("today", today);
        model.addAttribute("firstDay", today.plusDays(1));
        model.addAttribute("lastDay", today.plusDays(MOST_DAYS_AHEAD));
        model.addAttribute("version", version(race.name(), race.place(), race.months(), race.on()));
        // The race as its card will show it, filled by race-date.js while it is written.
        String unnamed = race.sport() == SportType.OTHER ? race.sportName() : book.unnamedRace(race.goal(), race.sport(), race.course());
        LocalDate on = PlanFromAnswers.raceDayOf(answers, today);
        model.addAttribute("unnamed", unnamed);
        model.addAttribute("raceCard", new AthleteEventView(null, on, EventKind.RACE, race.name() == null ? unnamed : race.name(), null,
                race.sport(), on == null ? 0 : ChronoUnit.DAYS.between(today, on), null, false, race.course()));
        model.addAttribute("monthNames", IntStream.rangeClosed(1, 12).mapToObj(month -> Days.month(LocalDate.of(2027, month, 1), locale))
                .collect(Collectors.joining(" ")));
        return page("training/plan-race-date", RACE_DATE, answers, null, model);
    }

    @PostMapping("/piani/nuovo/gara/quando")
    public String dated(@RequestParam(required = false) String nome, @RequestParam(required = false) String luogo,
            @RequestParam(required = false) String fra, @RequestParam(required = false) String giorno, HttpSession session,
            RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        if (answers.reason() != PlanReason.RACE || !answers.race().knowsWhat() || answers.eventId() != null) {
            return "redirect:" + (answers.reason() != PlanReason.RACE ? WHY : RACE_KIND);
        }
        LocalDate today = athlete.now().today();
        LocalDate day = ON_A_DAY.equals(fra) ? date(giorno) : null;
        Integer months = PlanAnswers.MONTHS.stream().filter(one -> one.toString().equals(fra)).findFirst().orElse(null);
        PlanAnswers said = answers.towards(answers.race().at(TextLimits.clip(nome, TextLimits.EVENT_TITLE),
                TextLimits.clip(luogo, TextLimits.EVENT_PLACE), months, day));
        session.setAttribute(ANSWERS, said);
        String refusal = ON_A_DAY.equals(fra) && (day == null || !day.isAfter(today) || day.isAfter(today.plusDays(MOST_DAYS_AHEAD)))
                ? "plan.race.error.day" : !said.race().knowsWhen() ? "plan.race.error.when" : null;
        return refusal == null ? "redirect:" + afterTheRace(said) : refused(refusal, said, redirect);
    }

    /** The races with a length to write: on the road it is touched, and Hyrox and CrossFit have none. */
    private static final Set<SportType> HAVE_A_LENGTH = Set.of(SportType.TRAIL, SportType.OCR, SportType.OTHER);

    /** The races that end with a time of theirs. */
    private static final Set<SportType> HAVE_A_TIME = EnumSet.of(SportType.RUNNING, SportType.TRAIL, SportType.HYROX);

    /**
     * One way to have a race that is too much by its day.
     *
     * @param key   what the form sends
     * @param title its title, already written, or null: then it is «Tengo la mia gara»
     * @param on    the day of the race
     */
    public record RaceWay(String key, String title, String on) {
    }

    /** «Per questa data è troppo»: the same day with what there is time for, or what they want on a later one. */
    @GetMapping("/piani/nuovo/gara/obiettivo")
    public String target(Locale locale, HttpSession session, Model model, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        LocalDate today = athlete.now().today();
        RaceOutlook outlook = pending.outlookOf(answers, today);
        if (!outlook.tooMuch()) {
            return afterTheYears(answers);
        }
        RaceAnswer race = answers.race();
        java.time.format.DateTimeFormatter whole = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", locale);
        String on = whole.format(date == null ? PlanFromAnswers.raceDayOf(answers, today) : date.eventOn());
        // The day of a race of the calendar is its own, and so is how long it is.
        String later = date != null || outlook.enoughOn() == null ? null : whole.format(outlook.enoughOn());
        List<RaceWay> ways = new ArrayList<>();
        if (outlook.tooFast()) {
            ways.add(new RaceWay(REACHABLE, Durations.asWritten(roundedUp(outlook.reachable())), on));
            if (later != null) {
                ways.add(new RaceWay(LATER, Durations.asWritten(outlook.target()), later));
            }
        } else {
            String called = book.unnamedRace(race.goal(), race.sport(), race.course());
            ways.add(new RaceWay(AS_IT_IS, null, on));
            if (later != null) {
                ways.add(new RaceWay(LATER, called, later));
            }
            RaceDistance shorter = date != null ? null : RaceOutlook.shorterThan(race, outlook);
            if (shorter != null) {
                ways.add(new RaceWay(SHORTER, book.unnamedRace(shorter.goal(), SportType.RUNNING, new RaceCourse(shorter.km(), null, null)), on));
            }
        }
        model.addAttribute("outlook", outlook);
        model.addAttribute("now", Durations.asWritten(outlook.now()));
        model.addAttribute("wanted", Durations.asWritten(outlook.target()));
        model.addAttribute("ways", ways);
        return page("training/plan-race-target", RACE_TARGET, answers, date, model);
    }

    private static final String REACHABLE = "tempo";
    private static final String LATER = "giorno";
    private static final String SHORTER = "corta";
    private static final String AS_IT_IS = "gara";

    /** To ten seconds: a time nobody promises to the second. */
    private static int roundedUp(int seconds) {
        return (seconds + 9) / 10 * 10;
    }

    /** What was not offered is refused by the same sum that offers it. */
    @PostMapping("/piani/nuovo/gara/obiettivo")
    public String aimed(@RequestParam(required = false) String scelta, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        RaceOutlook outlook = pending.outlookOf(answers, athlete.now().today());
        if (!outlook.tooMuch()) {
            return afterTheYears(answers);
        }
        RaceAnswer race = answers.race();
        RaceDistance shorter = outlook.tooFar() && date == null ? RaceOutlook.shorterThan(race, outlook) : null;
        RaceAnswer chosen = REACHABLE.equals(scelta) && outlook.tooFast() ? race.in(roundedUp(outlook.reachable()))
                : LATER.equals(scelta) && date == null && outlook.enoughOn() != null ? race.at(race.name(), race.place(), null, outlook.enoughOn())
                : SHORTER.equals(scelta) && shorter != null
                        ? race.is(SportType.RUNNING, null, shorter, null, null, race.details())
                : AS_IT_IS.equals(scelta) && outlook.tooFar() ? race : null;
        if (chosen == null) {
            return "redirect:" + RACE_TARGET;
        }
        PlanAnswers said = answers.towards(chosen);
        session.setAttribute(ANSWERS, said);
        return afterTheYears(said);
    }

    private String afterTheYears(PlanAnswers answers) {
        return "redirect:" + (!answers.cards().isEmpty() && lifts(answers) ? CARDS : lifts(answers) ? GYM : WORDS);
    }

    private List<AthleteEventView> markedRaces(UUID userId) {
        LocalDate today = athlete.now().today();
        return events.between(userId, today.plusDays(1), today.plusDays(MOST_DAYS_AHEAD)).stream()
                .filter(one -> one.kind().deservesAPlan()).limit(PlanBookService.MOST_CANDIDATES).toList();
    }

    private AthleteEventView dateOf(PlanAnswers answers) {
        return pending.dateOf(answers, athlete.now().today()).orElse(null);
    }

    /** What the plan trains, or the days where the race has already said it: a marathon has a block of its own. */
    private String afterTheRace(PlanAnswers answers) {
        return PlanFromAnswers.choicesFor(answers, dateOf(answers)).isEmpty() ? YEARS : SPORTS;
    }

    /** The question before this one, when it has no answer yet or its date is gone; null when this one can be asked. */
    private String toAnswerFirst(PlanAnswers answers, AthleteEventView date, RedirectAttributes redirect) {
        return answers.reason() == null ? "redirect:" + WHY
                : answers.eventId() != null && date == null ? refused("trainingPlan.error.event", answers, redirect)
                : answers.reason() == PlanReason.RACE && !answers.raceKnown()
                        ? "redirect:" + (answers.race().knowsWhat() ? RACE_DATE : RACE_KIND) : null;
    }

    /** «Quali sport fai?»: the sports of this plan, from the ones of the profile. The race's own is ticked and stays. */
    @GetMapping("/piani/nuovo/discipline")
    public String sports(HttpSession session, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        List<SportType> choices = PlanFromAnswers.choicesFor(answers, date);
        if (choices.isEmpty()) {
            return "redirect:" + MAIN;
        }
        PlanFromAnswers.Trained trained = PlanFromAnswers.trainedFor(answers, users.getDisciplines(userId), date);
        List<SportType> ticked = tickedOf(answers, trained, choices);
        model.addAttribute("answers", answers);
        model.addAttribute("sportChoices", choices);
        boolean bodyweight = trainsTheBodyweight(answers);
        model.addAttribute("ticked", ticked);
        model.addAttribute("bodyweight", bodyweight);
        model.addAttribute("written", ticked.contains(SportType.OTHER) ? writtenIn(answers, trained) : null);
        model.addAttribute("ofTheRace", PlanFromAnswers.runOf(answers, date));
        model.addAttribute("canWriteSport", choices.equals(SportType.declarable()));
        model.addAttribute("version", version(ticked, trained.written(), choices, bodyweight));
        return page("training/plan-sports", SPORTS, answers, date, model);
    }

    /** The sports the page ticks: the ones chosen, also when the plan makes one of them, or the ones the plan would train. */
    private static List<SportType> tickedOf(PlanAnswers answers, PlanFromAnswers.Trained trained, List<SportType> choices) {
        return !answers.sports().isEmpty() && choices.equals(SportType.declarable()) ? answers.sports()
                : trained.alone() ? List.of(SportType.OTHER) : trained.sports();
    }

    /** Calisthenics is the gym with its place (GymPlace): its tile is ticked in the place of the gym's. */
    private boolean trainsTheBodyweight(PlanAnswers answers) {
        GymPlace place = answers.shape().place() != null ? answers.shape().place() : users.trainingPlaceOf(answers.userId());
        return place == GymPlace.CALISTHENICS;
    }

    /** The name and the icon of a sport on these pages. */
    private String keyOf(SportType sport, boolean bodyweight) {
        return sport == SportType.STRENGTH && bodyweight ? CALISTHENICS : sport.name().toLowerCase(Locale.ROOT);
    }

    private static String writtenIn(PlanAnswers answers, PlanFromAnswers.Trained trained) {
        return answers.sports().isEmpty() ? trained.written() : answers.sportName();
    }

    /** The sports of this plan. None is no answer, and «Altro» without a name is no sport: in silence it was left out. */
    @PostMapping("/piani/nuovo/discipline")
    public String training(@RequestParam(required = false) List<String> sport, @RequestParam(required = false) String altro,
            HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers before = answersOf(session, userId);
        AthleteEventView date = dateOf(before);
        String first = toAnswerFirst(before, date, redirect);
        if (first != null) {
            return first;
        }
        List<SportType> choices = PlanFromAnswers.choicesFor(before, date);
        if (choices.isEmpty()) {
            return "redirect:" + MAIN;
        }
        boolean ours = choices.equals(SportType.declarable());
        String written = TextLimits.clip(altro, TextLimits.TRAINING_PLAN_SPORT);
        if (ours && sport != null && sport.contains(SportType.OTHER.name()) && (written == null || written.isBlank())) {
            return refused("plan.sports.error.name", before, redirect);
        }
        Set<SportType> chosen = new LinkedHashSet<>(sportsOf(sport, written));
        boolean bodyweight = trainsTheBodyweight(before);
        boolean toTheBar = sport != null && sport.contains(CALISTHENICS) && !chosen.contains(SportType.STRENGTH);
        if (toTheBar) {
            chosen.add(SportType.STRENGTH);
        }
        chosen.removeIf(one -> !choices.contains(one) && !(ours && one == SportType.OTHER));
        SportType ofTheRace = PlanFromAnswers.runOf(before, date);
        if (ofTheRace != null) {
            chosen.add(ofTheRace);
        }
        if (chosen.isEmpty()) {
            return refused("plan.sports.error.none", before, redirect);
        }
        // Sent as it was found it is no change: a 10 km shows two sports of three, and the third is there for the next plan.
        PlanFromAnswers.Trained shown = PlanFromAnswers.trainedFor(before, users.getDisciplines(userId), date);
        String name = chosen.contains(SportType.OTHER) ? written : null;
        // Read while they answer the next screens: what it loads decides the days around it.
        if (name != null && namedSports != null) {
            namedSports.readSoon(userId, name);
        }
        boolean asFound = chosen.equals(Set.copyOf(tickedOf(before, shown, choices)))
                && (name == null || name.equals(writtenIn(before, shown)));
        PlanAnswers after = asFound ? before : before.training(List.copyOf(chosen), name);
        // Both tiles are a gym, which has the bar too.
        session.setAttribute(ANSWERS, !chosen.contains(SportType.STRENGTH) || toTheBar == bodyweight ? after
                : after.shaped(after.shape().at(toTheBar ? GymPlace.CALISTHENICS : GymPlace.FULL_GYM)));
        return "redirect:" + MAIN;
    }

    /** «Qual è lo sport principale?» and «Sedute a settimana»: not towards a race, whose guide says both. */
    @GetMapping("/piani/nuovo/principale")
    public String main(HttpSession session, Model model, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        if (answers.reason() == PlanReason.RACE) {
            return "redirect:" + YEARS;
        }
        List<AthleteDiscipline> mine = users.getDisciplines(answers.userId());
        List<SportType> sports = sportsOf(answers, mine, date);
        boolean bodyweight = trainsTheBodyweight(answers);
        int fewest = PlanShape.FEWEST;
        int suggested = Math.max(fewest, WeekShare.suggested(sports, sport -> PlanFromAnswers.yearsOf(sport, mine)));
        int sessions = answers.shape().sessions() == null ? suggested : answers.shape().sessions();
        SportType chosen = PlanFromAnswers.mainOf(answers, PlanFromAnswers.trainedFor(answers, mine, date));
        model.addAttribute("sports", sports.stream().map(sport -> new MainSport(sport, keyOf(sport, bodyweight), sport == chosen, weeksOf(sports, sport))).toList());
        model.addAttribute("written", PlanFromAnswers.trainedFor(answers, mine, date).written());
        model.addAttribute("sessions", sessions);
        model.addAttribute("fewest", fewest);
        model.addAttribute("most", PlanShape.MOST);
        model.addAttribute("version", version(sports, chosen, sessions));
        return page("training/plan-main", MAIN, answers, date, model);
    }

    /**
     * A tile of «Qual è lo sport principale?».
     *
     * @param key   its name and its icon
     * @param weeks the week with this one as the main sport, for each number of sessions: «3=STRENGTH:2,RUNNING:1;4=…». The page
     *              only draws it, so the rule stays in one place
     */
    public record MainSport(SportType sport, String key, boolean chosen, String weeks) {
    }

    private static String weeksOf(List<SportType> sports, SportType main) {
        return IntStream.rangeClosed(1, PlanShape.MOST)
                .mapToObj(n -> n + "=" + new DisciplineMix(WeekShare.even(sports, main, n, Map.of(), Map.of())).column())
                .collect(Collectors.joining(";"));
    }

    @PostMapping("/piani/nuovo/principale")
    public String mainIs(@RequestParam(required = false) String principale, @RequestParam(required = false) String sedute,
            HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        SportType main = sportsOf(answers, users.getDisciplines(answers.userId()), date).stream()
                .filter(sport -> sport.name().equals(principale)).findFirst().orElse(null);
        session.setAttribute(ANSWERS, answers.shaped(answers.shape().of(main,
                number(sedute, PlanShape.FEWEST, PlanShape.MOST))));
        return "redirect:" + YEARS;
    }

    /** The sports the next questions are about: the ones of the plan, and none for a race that has its own block. */
    private static List<SportType> sportsOf(PlanAnswers answers, List<AthleteDiscipline> mine, AthleteEventView date) {
        PlanFromAnswers.Trained trained = PlanFromAnswers.trainedFor(answers, mine, date);
        return trained.alone() ? List.of(SportType.OTHER) : trained.sports();
    }

    /** «Da quanto ti alleni?», a row for each sport, and the kilometres of who runs. */
    @GetMapping("/piani/nuovo/livello")
    public String years(HttpSession session, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        List<AthleteDiscipline> mine = users.getDisciplines(userId);
        PlanFromAnswers.Trained trained = PlanFromAnswers.trainedFor(answers, mine, date);
        boolean bodyweight = trainsTheBodyweight(answers);
        List<PractisedSport> sports = sportsOf(answers, mine, date).stream().map(sport -> {
            Experience said = mine.stream().filter(row -> row.sport() == sport).map(AthleteDiscipline::practised)
                    .filter(Objects::nonNull).findFirst().orElse(null);
            return new PractisedSport(sport, keyOf(sport, bodyweight), said == Experience.JUST_STARTED ? Experience.UNDER_A_YEAR : said);
        }).toList();
        boolean runs = PlanFromAnswers.runs(trained);
        BigDecimal ran = runs ? runsOf.weeklyKm(userId, athlete.now()) : null;
        int km = !runs ? 0 : answers.shape().km() != null ? answers.shape().km()
                : PlanFromAnswers.kmOf(mine, ran).setScale(0, RoundingMode.HALF_UP).intValue();
        model.addAttribute("sports", sports);
        model.addAttribute("written", trained.written());
        model.addAttribute("bands", BANDS);
        model.addAttribute("runs", runs);
        model.addAttribute("km", km);
        model.addAttribute("mostKm", MOST_KM);
        model.addAttribute("kmRan", ran != null && ran.intValue() == km);
        model.addAttribute("version", version(sports, km));
        return page("training/plan-years", YEARS, answers, date, model);
    }

    /** @param key its name and its icon
     *  @param said the band of the profile, or null */
    public record PractisedSport(SportType sport, String key, Experience said) {
    }

    /** The four answers of the page: «appena iniziato» and «meno di un anno» are one here. */
    static final List<Experience> BANDS = List.of(Experience.UNDER_A_YEAR, Experience.ONE_TO_TWO, Experience.TWO_TO_FOUR,
            Experience.OVER_FIVE);

    /** The most kilometres a week the page lets say. */
    static final int MOST_KM = 150;

    /**
     * @param typed every field: the radios of a sport are one group each, {@code da-RUNNING}
     */
    @PostMapping("/piani/nuovo/livello")
    public String practised(@RequestParam Map<String, String> typed, @RequestParam(required = false) String km,
            HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        List<AthleteDiscipline> mine = users.getDisciplines(userId);
        Map<SportType, Experience> said = new EnumMap<>(SportType.class);
        for (SportType sport : sportsOf(answers, mine, date)) {
            Experience years = Experience.fromForm(typed.get("da-" + sport.name()));
            if (years == null) {
                return refusedOn(YEARS, "plan.years.error.none", null, redirect);
            }
            boolean startedNow = years == Experience.UNDER_A_YEAR && mine.stream()
                    .anyMatch(row -> row.sport() == sport && row.practised() == Experience.JUST_STARTED);
            // «Altro» has no row to keep its years on: the profile's one is another sport of theirs.
            if (BANDS.contains(years) && !startedNow && sport != SportType.OTHER) {
                said.put(sport, years);
            }
        }
        users.saysHowLong(userId, said);
        answers = answers.shaped(answers.shape().running(number(km, 1, MOST_KM)));
        session.setAttribute(ANSWERS, answers);
        return pending.outlookOf(answers, athlete.now().today()).tooMuch() ? "redirect:" + RACE_TARGET : afterTheYears(answers);
    }

    /** «Come vuoi le schede?»: the muscles, the minutes and the split of the cards Myono writes. */
    @GetMapping("/piani/nuovo/palestra")
    public String gym(HttpSession session, Model model, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        AthleteEventView date = dateOf(answers);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        if (!lifts(answers)) {
            return "redirect:" + WORDS;
        }
        int times = pending.requestOf(answers, athlete.now(), PlanBookService.Choice.ASK, null).gym().asked().times();
        gymPage.ask(model, answers.userId(), answers.shape(), times);
        model.addAttribute("version", version(answers.shape(), times));
        return page("training/plan-gym", GYM, answers, date, model);
    }

    @PostMapping("/piani/nuovo/palestra")
    public String lifting(@RequestParam(required = false) List<String> gymMuscles, @RequestParam(required = false) String gymMinutes,
            @RequestParam(required = false) String gymSplit, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        String first = toAnswerFirst(answers, dateOf(answers), redirect);
        if (first != null) {
            return first;
        }
        session.setAttribute(ANSWERS, answers.shaped(answers.shape().lifting(Muscle.named(gymMuscles),
                GymBrief.minutesFrom(gymMinutes), GymWishesPage.splitOf(gymSplit))));
        return "redirect:" + WORDS;
    }

    private static Integer number(String typed, int least, int most) {
        if (typed == null || !typed.strip().matches("\\d{1,3}")) {
            return null;
        }
        return Math.max(least, Math.min(most, Integer.parseInt(typed.strip())));
    }

    /** «Come la vuoi?»: the week in the athlete's words, written or dictated. */
    @GetMapping("/piani/nuovo/come")
    public String how(HttpSession session, Model model, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        String first = toAnswerFirst(answers, dateOf(answers), redirect);
        if (first != null) {
            return first;
        }
        // The words of a reading that failed come back with the refusal.
        Object kept = model.getAttribute("planWords");
        model.addAttribute("said", kept != null ? kept : answers.said());
        model.addAttribute("hasCards", lifts(answers) && !book.gymCardNames(answers.userId()).isEmpty());
        model.addAttribute("runs", PlanFromAnswers.runs(PlanFromAnswers.trainedFor(answers,
                users.getDisciplines(answers.userId()), dateOf(answers))));
        model.addAttribute("version", version(answers.said()));
        return page("training/plan-words", WORDS, answers, dateOf(answers), model);
    }

    /** Words the plan can do nothing with do not stop it: the proposal says that a part of them stayed out. */
    @PostMapping("/piani/nuovo/come")
    public String asSaid(@RequestParam(required = false) String parole, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers before = answersOf(session, currentUser.get().id());
        String first = toAnswerFirst(before, dateOf(before), redirect);
        if (first != null) {
            return first;
        }
        String said = TextLimits.clip(parole, TextLimits.PLAN_NOTE);
        if (said == null) {
            return write(before.dividedBy(PlanSplit.MYONO, null, GymDays.NONE), PlanBookService.Choice.ASK, false, session, redirect);
        }
        if (before.isDividedBy(PlanSplit.WORDS, said)) {
            return write(before, PlanBookService.Choice.ASK, false, session, redirect);
        }
        PlanAnswers fresh = before.dividedBy(PlanSplit.WORDS, said, GymDays.NONE);
        PlanWords.Heard heard = words.hear(fresh, pending.requestOf(fresh, athlete.now(), PlanBookService.Choice.ASK, null), said, null);
        if (heard.unusable()) {
            redirect.addFlashAttribute("planWords", said);
            return refusedOn(WORDS, heard.errorKey(), null, redirect);
        }
        // A result alone, «panca a 100 kg», changes nothing of the week and nothing stayed out of it: who writes the cards has it.
        return write(heard.answers().wanting(said), PlanBookService.Choice.ASK, heard.read().left(), session, redirect);
    }

    /** «Quale scheda, che giorno?»: a row for each day, with one of the athlete's cards on it, or Myono. */
    @GetMapping("/piani/nuovo/schede")
    public String cards(Locale locale, HttpSession session, Model model, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        String first = toAnswerFirst(answers, dateOf(answers), redirect);
        if (first != null) {
            return first;
        }
        List<PlanGymCard> gymCards = lifts(answers) ? book.gymCards(answers.userId(), locale) : List.of();
        if (gymCards.isEmpty()) {
            return "redirect:" + WORDS;
        }
        Map<DayOfWeek, UUID> chosen = answers.cards().isEmpty() ? answers.gymDays().cards()
                : spread(answers.cards(), List.copyOf(answers.trainable()));
        Map<UUID, PlanGymCard> byId = gymCards.stream().collect(Collectors.toMap(PlanGymCard::id, one -> one));
        model.addAttribute("gymCards", gymCards);
        model.addAttribute("cardDays", WeekdayChoice.week(locale).stream()
                .filter(day -> answers.trainable().contains(DayOfWeek.valueOf(day.id())))
                .map(day -> new CardDay(day.id(), day.name(), byId.get(chosen.get(DayOfWeek.valueOf(day.id()))))).toList());
        model.addAttribute("version", version(answers.trainable(), chosen));
        return page("training/plan-cards", CARDS, answers, dateOf(answers), model);
    }

    /** @param card the card of the day, or null: Myono decides */
    public record CardDay(String id, String name, PlanGymCard card) {
    }

    /** The cards over the days, with the rest between them as even as it comes: three cards on five days are the first, the third and the fifth. */
    private static Map<DayOfWeek, UUID> spread(List<UUID> cards, List<DayOfWeek> days) {
        Map<DayOfWeek, UUID> on = new EnumMap<>(DayOfWeek.class);
        int many = Math.min(cards.size(), days.size());
        for (int i = 0; i < many; i++) {
            on.put(days.get(many == 1 ? 0 : Math.round((float) i * (days.size() - 1) / (many - 1))), cards.get(i));
        }
        return on;
    }

    /** @param giorno a value for each day, {@code MONDAY:id}; without an id Myono decides */
    @PostMapping("/piani/nuovo/schede")
    public String onTheirDays(@RequestParam(required = false) List<String> giorno, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        String first = toAnswerFirst(answers, dateOf(answers), redirect);
        if (first != null) {
            return first;
        }
        Map<DayOfWeek, UUID> chosen = new EnumMap<>(DayOfWeek.class);
        for (String one : giorno == null ? List.<String>of() : giorno) {
            int at = one.indexOf(':');
            UUID card = at < 0 ? null : uuid(one.substring(at + 1));
            if (card != null) {
                daysOf(List.of(one.substring(0, at))).stream().filter(answers.trainable()::contains).forEach(day -> chosen.put(day, card));
            }
        }
        return write(answers.dividedBy(PlanSplit.CARDS, null, new GymDays(chosen, null, null)), PlanBookService.Choice.ASK, false,
                session, redirect);
    }

    /** The answer to «Hai già un piano verso una gara»: {@code unisci} or {@code sostituisci}. */
    @PostMapping("/piani/nuovo/conflitto")
    public String withTheOther(@RequestParam(required = false) String conflitto, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        return answers.split() == null ? "redirect:" + WORDS
                : write(answers, PlanBookService.Choice.from(conflitto), false, session, redirect);
    }

    /**
     * The plan of these answers, once the week has who divides it: written, read and thrown away once
     * ({@link PlanProposals#outcomeOf}), so a refusal or the question about a race plan already open is said here, and not on the
     * proposal.
     *
     * @param left a part of the words stayed out: said beside the proposal
     */
    private String write(PlanAnswers answers, PlanBookService.Choice choice, boolean left, HttpSession session,
            RedirectAttributes redirect) {
        UUID userId = answers.userId();
        session.setAttribute(ANSWERS, answers);
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, Duration.ofHours(1))) {
            return refused("event.error.tooFast", answers, redirect);
        }
        PlanProposals.Tried tried = proposals.tried(userId, pending.requestOf(answers, athlete.now(), choice, null));
        PlanBookService.Request request = tried.request();
        PlanBookService.Outcome outcome = tried.outcome();
        if (outcome.asks()) {
            redirect.addFlashAttribute("conflict", outcome.conflict());
            return "redirect:" + lastOf(answers);
        }
        if (!outcome.created()) {
            return refused(outcome.error(), answers, request, redirect);
        }
        if (outcome.empty()) {
            return refused("plan.race.error.tooClose", answers, redirect);
        }
        pending.propose(session, new PendingPlans.Pending(answers, request, left));
        return "redirect:" + PlanProposalController.PROPOSAL;
    }

    /** The plan of answers already known, after a finished one: nothing to ask before the proposal. */
    String propose(PlanAnswers answers, HttpSession session, RedirectAttributes redirect) {
        return write(answers, PlanBookService.Choice.ASK, false, session, redirect);
    }

    /** The page that asked the last question of these answers: where the proposal, and what it refuses, go back to. */
    static String lastOf(PlanAnswers answers) {
        return answers.split() == PlanSplit.CARDS ? CARDS : WORDS;
    }

    /** Whether the gym of this plan can have the athlete's cards: a race with a block of its own writes its own sessions. */
    private boolean lifts(PlanAnswers answers) {
        AthleteEventView date = dateOf(answers);
        return !PlanFromAnswers.choicesFor(answers, date).isEmpty()
                && PlanFromAnswers.trainedFor(answers, users.getDisciplines(answers.userId()), date).sports().contains(SportType.STRENGTH);
    }

    /** The answers of this athlete: the ones another account left in the session are nobody's. */
    static PlanAnswers answersOf(HttpSession session, UUID userId) {
        return session.getAttribute(ANSWERS) instanceof PlanAnswers found && userId.equals(found.userId())
                ? found : PlanAnswers.none(userId);
    }

    /** Back to the page that asks what was refused, with the sentence there. */
    static String refused(String why, PlanAnswers answers, RedirectAttributes redirect) {
        return refused(why, answers, null, redirect);
    }

    /** @param plan the request refused, or null when no plan was asked for yet */
    static String refused(String why, PlanAnswers answers, PlanBookService.Request plan, RedirectAttributes redirect) {
        return refusedOn(pageOf(why, answers), why, plan, redirect);
    }

    private static String refusedOn(String page, String why, PlanBookService.Request plan, RedirectAttributes redirect) {
        redirect.addFlashAttribute("planError", why);
        Integer number = argumentOf(why, plan);
        if (number != null) {
            redirect.addFlashAttribute("planErrorArg", number);
        }
        return "redirect:" + page;
    }

    /** The number a refusal says: how many plans can be open, or how many of the athlete's cards this one takes. */
    static Integer argumentOf(String why, PlanBookService.Request plan) {
        return "trainingPlan.error.tooMany".equals(why) ? Integer.valueOf(PlanBookService.MOST_OPEN)
                : "trainingPlan.error.cards.tooMany".equals(why) && plan != null
                        ? Integer.valueOf(PlanBookService.MOST_CARDS_PER_GYM_DAY * PlanBookService.gymDaysOf(plan)) : null;
    }

    /** The page of a refusal: the reason, the race or its day, the sports, the days, or the last question. */
    static String pageOf(String why, PlanAnswers answers) {
        if ("trainingPlan.error.purpose".equals(why) || PlanFeatures.Feature.RACE_PLANS.messageKey().equals(why)
                || answers.reason() == null) {
            return WHY;
        }
        if (why.startsWith("plan.sports.error.")) {
            return SPORTS;
        }
        boolean aboutTheDate = Set.of("plan.race.error.when", "plan.race.error.day", "plan.race.error.tooClose", "trainingPlan.error.event",
                "trainingPlan.error.raceDate", "trainingPlan.error.notOpened", "trainingPlan.error.duration").contains(why);
        if (!aboutTheDate && !why.startsWith("plan.race.error.")) {
            return lastOf(answers);
        }
        // A return that is no longer in the calendar has no race to ask about: from the start. A race of the calendar has its
        // day there, so what is wrong with it is which one it is.
        return answers.reason() != PlanReason.RACE ? WHY : !aboutTheDate ? RACE_KIND : answers.eventId() != null ? RACE : RACE_DATE;
    }

    /** A date of the calendar as the first answer: the race the plan ends on, or the return it starts from. */
    private Optional<PlanAnswers> fromTheDate(PlanAnswers answers, UUID event) {
        return events.view(answers.userId(), event, athlete.now().today()).filter(found -> !found.isPast())
                .filter(found -> PlanReason.fromDate(found.kind()) != null)
                .map(found -> {
                    PlanReason why = PlanReason.fromDate(found.kind());
                    // Tapped again it keeps what was already said of it.
                    return why == answers.reason() && event.equals(answers.eventId()) ? answers
                            : answers.forTheDate(why, event, why == PlanReason.RACE ? PlanFromAnswers.raceOf(found) : null);
                });
    }

    /** The cards of the guided creation: a plan of the gym that uses them. */
    private Optional<PlanAnswers> fromTheCards(PlanAnswers answers, List<String> cards, Locale locale) {
        Set<UUID> theirs = book.gymCards(answers.userId(), locale).stream().map(card -> card.id()).collect(Collectors.toSet());
        List<UUID> chosen = uuids(cards).stream().filter(theirs::contains).toList();
        return chosen.isEmpty() ? Optional.empty()
                : Optional.of(answers.because(PlanReason.FIT).on(List.copyOf(answers.trainable()), List.of(SportType.STRENGTH), null, chosen));
    }

    /**
     * «Nuovo piano» with the cards of the guided creation: where «Mettila anche in calendario» leads when the athlete has no
     * plan with the gym (03/11).
     */
    static String withTheCards(List<UUID> cards) {
        return WHY + cards.stream().map(card -> "scheda=" + card).collect(Collectors.joining("&", "?", ""));
    }

    /** The questions of these answers up to this page and, when it has one, the next, in their order. */
    private List<String> pathOf(String at, PlanAnswers answers, AthleteEventView date) {
        List<String> path = new ArrayList<>();
        path.add(WHY);
        boolean race = answers.reason() == PlanReason.RACE;
        if (race) {
            if (!markedRaces(answers.userId()).isEmpty()) {
                path.add(RACE);
            }
            path.add(RACE_KIND);
            if (answers.eventId() == null) {
                path.add(RACE_DATE);
            }
        }
        if (!race || !answers.race().knowsWhat() || !PlanFromAnswers.choicesFor(answers, date).isEmpty()) {
            path.add(SPORTS);
        }
        if (!race) {
            path.add(MAIN);
        }
        path.add(YEARS);
        if (at.equals(RACE_TARGET) || race && pending.outlookOf(answers, athlete.now().today()).tooMuch()) {
            path.add(RACE_TARGET);
        }
        if (lifts(answers)) {
            path.add(GYM);
        }
        path.add(WORDS);
        if (at.equals(CARDS)) {
            path.add(CARDS);
        }
        return path;
    }

    /**
     * The frame of the questions ({@code fragments/onboarding-shell}): without the two bars, the command is at the bottom. The
     * question before and the dashes at the top come from the path of these answers, which a race makes longer.
     */
    private String page(String view, String at, PlanAnswers answers, AthleteEventView date, Model model) {
        List<String> path = pathOf(at, answers, date);
        int step = path.indexOf(at);
        model.addAttribute("stepNumber", step + 1);
        model.addAttribute("stepCount", path.size());
        model.addAttribute("backTo", step == 0 ? "/piani" : path.get(step - 1));
        // The first page was opened from many places: its «Indietro» is the page the athlete came from.
        model.addAttribute("backExact", step > 0);
        model.addAttribute("barHidden", true);
        model.addAttribute("footerHidden", true);
        return view;
    }

    /**
     * The answers a page draws, as one word: the ones the browser kept count only while it is the same (steps.js), or a day added
     * under the proposal, or the cards just made, were undone by what the page had been left at.
     */
    private static String version(Object... drawn) {
        return Integer.toHexString(Arrays.toString(drawn).hashCode());
    }

    // ---------- reading the fields ----------

    private static List<DayOfWeek> daysOf(List<String> typed) {
        return typed == null ? List.of() : EnumSet.allOf(DayOfWeek.class).stream().filter(day -> typed.contains(day.name())).toList();
    }

    /** The sports ticked, in the order of the tiles; the one written by hand only with its name. */
    private static List<SportType> sportsOf(List<String> typed, String written) {
        if (typed == null) {
            return List.of();
        }
        List<SportType> ours = SportType.declarable().stream().filter(sport -> typed.contains(sport.name())).toList();
        return typed.contains(SportType.OTHER.name()) && written != null && !written.isBlank()
                ? java.util.stream.Stream.concat(ours.stream(), java.util.stream.Stream.of(SportType.OTHER)).toList() : ours;
    }

    private static UUID uuid(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : UUID.fromString(raw.strip());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /** The ids that read, each once, at most as many as a plan can use. */
    private static List<UUID> uuids(List<String> raw) {
        return raw == null ? List.of() : raw.stream().map(NewPlanController::uuid).filter(Objects::nonNull).distinct()
                .limit(PlanBookService.MOST_CARD_ROWS).toList();
    }

    private static LocalDate date(String raw) {
        try {
            return raw == null || raw.isBlank() ? null : ProfileController.readDate(raw.strip());
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }
}
