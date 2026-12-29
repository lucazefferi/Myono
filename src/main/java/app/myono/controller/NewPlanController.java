package app.myono.controller;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanAnswers;
import app.myono.dto.TextLimits;
import app.myono.dto.WeekdayChoice;
import app.myono.model.PlanRace;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.model.UsedFeature;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.FeatureUses;
import app.myono.service.PlanBookService;
import app.myono.service.PlanFeatures;
import app.myono.service.PlanFromAnswers;
import app.myono.service.PlanProposals;
import app.myono.service.UserService;
import app.myono.util.RateLimiter;
import jakarta.servlet.http.HttpSession;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * «Nuovo piano» in three questions (28/12, Davide: «dobbiamo snellire al massimo»): why the athlete trains, what this plan
 * trains and the days they have; for a race, which one and when, after the first. It took the place of a form of seventeen
 * steps that testers did not finish. The rest comes from the profile and from the guides ({@link PlanFromAnswers}), and the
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
    static final String SPORTS = "/piani/nuovo/discipline";
    static final String DAYS = "/piani/nuovo/giorni";

    /** «So già il giorno», beside the months of «Fra quanto?». */
    static final String ON_A_DAY = "giorno";

    /** How far a race can be: the limit of a plan towards one. */
    private static final int MOST_DAYS_AHEAD = 731;

    private final PlanBookService book;
    private final PlanProposals proposals;
    private final PendingPlans pending;
    private final PlanFeatures features;
    private final AthleteEventService events;
    private final UserService users;
    private final FeatureUses uses;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final RateLimiter rateLimiter;
    private final long eventsPerHour;

    public NewPlanController(PlanBookService book, PlanProposals proposals, PendingPlans pending, PlanFeatures features,
            AthleteEventService events, UserService users, FeatureUses uses, CurrentUserProvider currentUser,
            CurrentAthlete athlete, RateLimiter rateLimiter, @Value("${app.ratelimit.events-per-hour:30}") long eventsPerHour) {
        this.book = book;
        this.proposals = proposals;
        this.pending = pending;
        this.features = features;
        this.events = events;
        this.users = users;
        this.uses = uses;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.rateLimiter = rateLimiter;
        this.eventsPerHour = eventsPerHour;
    }

    /**
     * «Perché ti alleni?». Two ways in have already answered it, and open the question after: {@code ?evento=}, from a date of the calendar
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
            return "redirect:" + afterTheReason(known.get());
        }
        model.addAttribute("reasons", PlanReason.ASKED);
        model.addAttribute("answers", answers);
        return page("training/plan-why", 1, answers, null, model);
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

    /** «Quale gara?»: the ones of the calendar first, then the six of {@link PlanRace}. */
    @GetMapping("/piani/nuovo/gara")
    public String race(HttpSession session, Model model) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        if (answers.reason() != PlanReason.RACE) {
            return "redirect:" + WHY;
        }
        LocalDate today = athlete.now().today();
        model.addAttribute("races", events.between(userId, today.plusDays(1), today.plusDays(MOST_DAYS_AHEAD)).stream()
                .filter(one -> one.kind().deservesAPlan()).limit(PlanBookService.MOST_CANDIDATES).toList());
        model.addAttribute("raceChoices", PlanRace.values());
        model.addAttribute("months", PlanAnswers.MONTHS);
        model.addAttribute("firstDay", today.plusDays(1));
        model.addAttribute("lastDay", today.plusDays(MOST_DAYS_AHEAD));
        model.addAttribute("answers", answers);
        model.addAttribute("version", version(answers.race(), answers.raceName(), answers.months(), answers.raceOn()));
        return page("training/plan-race", 2, answers, WHY, model);
    }

    /** One tap on a race of the calendar, or a new one and when. What was typed is kept even when it is refused. */
    @PostMapping("/piani/nuovo/gara")
    public String towards(@RequestParam(required = false) String segnata, @RequestParam(required = false) String gara,
            @RequestParam(required = false) String nome, @RequestParam(required = false) String fra,
            @RequestParam(required = false) String giorno, HttpSession session, RedirectAttributes redirect) {
        PlanAnswers answers = answersOf(session, currentUser.get().id());
        if (answers.reason() != PlanReason.RACE) {
            return "redirect:" + WHY;
        }
        LocalDate today = athlete.now().today();
        if (segnata != null) {
            PlanAnswers marked = fromTheDate(answers, uuid(segnata)).filter(one -> one.reason() == PlanReason.RACE).orElse(null);
            if (marked == null) {
                return refused("trainingPlan.error.event", answers, redirect);
            }
            session.setAttribute(ANSWERS, marked);
            return "redirect:" + afterTheReason(marked);
        }
        PlanRace chosen = PlanRace.fromForm(gara);
        LocalDate on = ON_A_DAY.equals(fra) ? date(giorno) : null;
        Integer months = PlanAnswers.MONTHS.stream().filter(one -> one.toString().equals(fra)).findFirst().orElse(null);
        PlanAnswers said = answers.towards(chosen, TextLimits.clip(nome, TextLimits.EVENT_TITLE), months, on);
        session.setAttribute(ANSWERS, said);
        String refusal = chosen == null ? "plan.race.error.which"
                : chosen == PlanRace.OTHER && (said.raceName() == null || said.raceName().isBlank()) ? "plan.race.error.name"
                : ON_A_DAY.equals(fra) && (on == null || !on.isAfter(today) || on.isAfter(today.plusDays(MOST_DAYS_AHEAD)))
                        ? "plan.race.error.day"
                : !said.raceKnown() ? "plan.race.error.when" : null;
        return refusal == null ? "redirect:" + afterTheReason(said) : refused(refusal, said, redirect);
    }

    /** What the plan trains, or the days where the race has already said it: a marathon has a block of its own. */
    private String afterTheReason(PlanAnswers answers) {
        return PlanFromAnswers.choicesFor(answers, pending.dateOf(answers, athlete.now().today()).orElse(null)).isEmpty() ? DAYS : SPORTS;
    }

    /** The question before this one, when it has no answer yet or its date is gone; null when this one can be asked. */
    private String toAnswerFirst(PlanAnswers answers, AthleteEventView date, RedirectAttributes redirect) {
        return answers.reason() == null ? "redirect:" + WHY
                : answers.reason() == PlanReason.RACE && !answers.raceKnown() ? "redirect:" + RACE
                : answers.eventId() != null && date == null ? refused("trainingPlan.error.event", answers, redirect) : null;
    }

    /** «Cosa vuoi allenare?»: the sports of this plan, from the ones of the profile. The race's own is ticked and stays. */
    @GetMapping("/piani/nuovo/discipline")
    public String sports(HttpSession session, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        AthleteEventView date = pending.dateOf(answers, athlete.now().today()).orElse(null);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        List<SportType> choices = PlanFromAnswers.choicesFor(answers, date);
        if (choices.isEmpty()) {
            return "redirect:" + DAYS;
        }
        PlanFromAnswers.Trained trained = PlanFromAnswers.trainedFor(answers, users.getDisciplines(userId), date);
        List<SportType> ticked = tickedOf(answers, trained, choices);
        model.addAttribute("answers", answers);
        model.addAttribute("sportChoices", choices);
        model.addAttribute("ticked", ticked);
        model.addAttribute("written", ticked.contains(SportType.OTHER) ? writtenIn(answers, trained) : null);
        model.addAttribute("ofTheRace", PlanFromAnswers.runOf(answers, date));
        model.addAttribute("canWriteSport", choices.equals(SportType.declarable()));
        model.addAttribute("version", version(ticked, trained.written(), choices));
        return page("training/plan-sports", answers.reason() == PlanReason.RACE ? 3 : 2, answers,
                answers.reason() == PlanReason.RACE ? RACE : WHY, model);
    }

    /** The sports the page ticks: the ones chosen, also when the plan makes one of them, or the ones the plan would train. */
    private static List<SportType> tickedOf(PlanAnswers answers, PlanFromAnswers.Trained trained, List<SportType> choices) {
        return !answers.sports().isEmpty() && choices.equals(SportType.declarable()) ? answers.sports()
                : trained.written() != null ? List.of(SportType.OTHER) : trained.sports();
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
        AthleteEventView date = pending.dateOf(before, athlete.now().today()).orElse(null);
        String first = toAnswerFirst(before, date, redirect);
        if (first != null) {
            return first;
        }
        List<SportType> choices = PlanFromAnswers.choicesFor(before, date);
        if (choices.isEmpty()) {
            return "redirect:" + DAYS;
        }
        boolean ours = choices.equals(SportType.declarable());
        String written = TextLimits.clip(altro, TextLimits.TRAINING_PLAN_SPORT);
        if (ours && sport != null && sport.contains(SportType.OTHER.name()) && (written == null || written.isBlank())) {
            return refused("plan.sports.error.name", before, redirect);
        }
        Set<SportType> chosen = new LinkedHashSet<>(sportsOf(sport, written));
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
        boolean asFound = chosen.equals(Set.copyOf(tickedOf(before, shown, choices)))
                && (name == null || name.equals(writtenIn(before, shown)));
        session.setAttribute(ANSWERS, asFound ? before : before.training(List.copyOf(chosen), name));
        return "redirect:" + DAYS;
    }

    /** «Che giorni puoi?», with what the plan will train in one line, and the athlete's gym cards when it lifts. */
    @GetMapping("/piani/nuovo/giorni")
    public String days(Locale locale, HttpSession session, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers answers = answersOf(session, userId);
        AthleteEventView date = pending.dateOf(answers, athlete.now().today()).orElse(null);
        String first = toAnswerFirst(answers, date, redirect);
        if (first != null) {
            return first;
        }
        PlanFromAnswers.Trained trained = PlanFromAnswers.trainedFor(answers, users.getDisciplines(userId), date);
        // A race with a block of its own has its own sports: nothing was asked before this page, and no card of the athlete is in it.
        boolean asked = !PlanFromAnswers.choicesFor(answers, date).isEmpty();
        model.addAttribute("answers", answers);
        // The sports as they are drawn, not only as they were answered: a race draws others, and its cards are not a plan's.
        model.addAttribute("version", version(answers.trainable(), trained.sports(), trained.written(), asked, answers.cards()));
        model.addAttribute("chosenDays", answers.trainable().stream().map(DayOfWeek::name).toList());
        model.addAttribute("weekdays", WeekdayChoice.week(locale));
        model.addAttribute("trained", trained);
        model.addAttribute("trainedKeys", trained.sports().stream()
                .map(sport -> "sport." + sport.name().toLowerCase(Locale.ROOT)).toList());
        model.addAttribute("gymCards", asked && trained.sports().contains(SportType.STRENGTH) ? book.gymCards(userId, locale) : List.of());
        return page("training/plan-days", answers.reason() == PlanReason.RACE ? 4 : 3, answers,
                asked ? SPORTS : answers.reason() == PlanReason.RACE ? RACE : WHY, model);
    }

    /**
     * The days, and the plan: written, read and thrown away once ({@link PlanProposals#outcomeOf}), so a refusal or the question
     * about a race plan already open is said here, and not on the proposal.
     *
     * @param conflitto the answer to «Hai già un piano verso una gara»: {@code unisci} or {@code sostituisci}
     */
    @PostMapping("/piani/nuovo/giorni")
    public String on(@RequestParam(required = false) List<String> giorni, @RequestParam(required = false) List<String> scheda,
            @RequestParam(required = false) String conflitto, HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlanAnswers before = answersOf(session, userId);
        if (before.reason() == null || before.reason() == PlanReason.RACE && !before.raceKnown()) {
            return "redirect:" + DAYS;
        }
        PlanAnswers answers = before.on(daysOf(giorni), before.sports(), before.sportName(), uuids(scheda));
        session.setAttribute(ANSWERS, answers);
        if (answers.days().isEmpty()) {
            return refused("trainingPlan.error.noDays", answers, redirect);
        }
        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, Duration.ofHours(1))) {
            return refused("event.error.tooFast", answers, redirect);
        }
        PlanBookService.Request request = pending.requestOf(answers, athlete.now(), PlanBookService.Choice.from(conflitto), null);
        PlanBookService.Outcome outcome = proposals.outcomeOf(userId, request);
        if (outcome.asks()) {
            redirect.addFlashAttribute("conflict", outcome.conflict());
            return "redirect:" + DAYS;
        }
        if (!outcome.created()) {
            return refused(outcome.error(), answers, request, redirect);
        }
        if (outcome.empty()) {
            return refused("plan.race.error.tooClose", answers, redirect);
        }
        pending.propose(session, new PendingPlans.Pending(answers, request, false));
        return "redirect:" + PlanProposalController.PROPOSAL;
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
        redirect.addFlashAttribute("planError", why);
        Integer number = argumentOf(why, plan);
        if (number != null) {
            redirect.addFlashAttribute("planErrorArg", number);
        }
        return "redirect:" + pageOf(why, answers);
    }

    /** The number a refusal says: how many plans can be open, or how many of the athlete's cards this one takes. */
    static Integer argumentOf(String why, PlanBookService.Request plan) {
        return "trainingPlan.error.tooMany".equals(why) ? Integer.valueOf(PlanBookService.MOST_OPEN)
                : "trainingPlan.error.cards.tooMany".equals(why) && plan != null
                        ? Integer.valueOf(PlanBookService.MOST_CARDS_PER_GYM_DAY * PlanBookService.gymDaysOf(plan)) : null;
    }

    /** The page of a refusal: the reason, the race with its day, the sports, or the days. */
    static String pageOf(String why, PlanAnswers answers) {
        if ("trainingPlan.error.purpose".equals(why) || PlanFeatures.Feature.RACE_PLANS.messageKey().equals(why)
                || answers.reason() == null) {
            return WHY;
        }
        if (why.startsWith("plan.sports.error.")) {
            return SPORTS;
        }
        boolean aboutTheRace = why.startsWith("plan.race.error.") || Set.of("trainingPlan.error.event",
                "trainingPlan.error.raceDate", "trainingPlan.error.notOpened", "trainingPlan.error.duration").contains(why);
        // A return that is no longer in the calendar has no race to ask about: from the start.
        return !aboutTheRace ? DAYS : answers.reason() == PlanReason.RACE ? RACE : WHY;
    }

    /** A date of the calendar as the first answer: the race the plan ends on, or the return it starts from. */
    private Optional<PlanAnswers> fromTheDate(PlanAnswers answers, UUID event) {
        return events.view(answers.userId(), event, athlete.now().today()).filter(found -> !found.isPast())
                .filter(found -> PlanReason.fromDate(found.kind()) != null)
                .map(found -> answers.forTheDate(PlanReason.fromDate(found.kind()), event));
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

    /** The frame of the questions ({@code fragments/onboarding-shell}): without the two bars, the command is at the bottom. */
    private static String page(String view, int step, PlanAnswers answers, String back, Model model) {
        model.addAttribute("stepNumber", step);
        model.addAttribute("stepCount", answers.reason() == PlanReason.RACE ? 4 : 3);
        model.addAttribute("backTo", back == null ? "/piani" : back);
        // The first page was opened from many places: its «Indietro» is the page the athlete came from.
        model.addAttribute("backExact", back != null);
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

    /** The ids that read, each once, at most as many as a plan can use: a request written by hand fills nothing. */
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
