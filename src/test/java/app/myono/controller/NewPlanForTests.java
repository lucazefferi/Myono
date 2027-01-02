package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteNow;
import app.myono.dto.PlanAnswers;
import app.myono.dto.ProposedWeek;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.FeatureUses;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCardDrafts;
import app.myono.service.PlanFeatures;
import app.myono.service.PlanNoteReader;
import app.myono.service.PlanProposals;
import app.myono.service.PlanReviewer;
import app.myono.service.ProgrammeService;
import app.myono.service.UserService;
import app.myono.service.Welcome;
import app.myono.util.RateLimiter;

/**
 * «Nuovo piano» for the tests of its pages: the questions, the proposal and the yes over mocks, in one athlete's session.
 * The jobs that write the cards and read the plan wait in {@link #queued} until {@link #runTheJobs()}, as the model is slow.
 */
class NewPlanForTests {

    static final UUID ATHLETE = UUID.randomUUID();
    static final UUID PLAN = UUID.randomUUID();
    /** A Monday. */
    static final LocalDate TODAY = LocalDate.of(2026, 12, 28);

    final PlanBookService book = mock(PlanBookService.class);
    final PlanProposals proposals = mock(PlanProposals.class);
    final ProgrammeService programme = mock(ProgrammeService.class);
    final GymBuilder gymBuilder = mock(GymBuilder.class);
    final PlanReviewer reviewer = mock(PlanReviewer.class);
    final PlanNoteReader reader = mock(PlanNoteReader.class);
    final PlanFeatures features = mock(PlanFeatures.class);
    final AthleteEventService events = mock(AthleteEventService.class);
    final UserService users = mock(UserService.class);
    /** The kilometres of the last weeks: none until a test says so. */
    final app.myono.service.RecentRuns runs = mock(app.myono.service.RecentRuns.class);
    final Welcome welcome = mock(Welcome.class);
    final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    final CurrentAthlete athlete = mock(CurrentAthlete.class);
    final RateLimiter limiter = new RateLimiter();
    final MockHttpSession session = new MockHttpSession();
    final List<Runnable> queued = new ArrayList<>();
    final PendingPlans pending;
    final NewPlanController questions;
    final PlanProposalController proposal;

    /** An athlete who runs and lifts, whose plans can all be created. */
    NewPlanForTests() {
        this(30);
    }

    NewPlanForTests(long eventsPerHour) {
        signedIn(ATHLETE);
        when(athlete.now()).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.NOON));
        when(programme.isAvailable()).thenReturn(true);
        when(features.allows(any(UUID.class), any(PlanFeatures.Feature.class))).thenReturn(true);
        when(events.view(any(), any(), any())).thenReturn(Optional.empty());
        when(events.between(any(), any(), any())).thenReturn(List.of());
        trains(SportType.RUNNING, SportType.STRENGTH);
        answers(new PlanBookService.Outcome(PLAN, null, null, 16, 0, 0));
        pending = new PendingPlans(new PlanCardDrafts(queued::add), reviewer, gymBuilder, programme, users, events, runs);
        doCallRealMethod().when(proposals).tried(any(), any());
        PlanWords words = new PlanWords(reader, pending, book, athlete);
        questions = new NewPlanController(book, proposals, pending, words, features, events, users, mock(FeatureUses.class),
                currentUser, athlete, limiter, runs, new GymWishesPage(users), eventsPerHour);
        proposal = new PlanProposalController(book, proposals, new PlanPage(PlanPagesForTests.carousel()), pending, words, gymBuilder, welcome, currentUser, athlete,
                mock(app.myono.service.MuscleWork.class));
    }

    void signedIn(UUID who) {
        when(currentUser.get()).thenReturn(new CurrentUser(who, "d@example.com", "Davide", Role.USER));
    }

    /** The sports of the profile. */
    void trains(SportType... sports) {
        when(users.getDisciplines(any())).thenReturn(List.of(sports).stream()
                .map(sport -> new AthleteDiscipline(sport, null, null, null)).toList());
    }

    /** The profile runs only, and a kilometre in this many seconds. */
    void runsAKilometreIn(int seconds) {
        when(users.getDisciplines(any())).thenReturn(List.of(new AthleteDiscipline(SportType.RUNNING, null, null,
                new AthleteDiscipline.Level(1, seconds, null, null, null))));
    }

    /** What the creation answers, on the proposal and at the yes. */
    final void answers(PlanBookService.Outcome outcome) {
        when(proposals.outcomeOf(any(), any())).thenReturn(outcome);
        when(proposals.propose(any(), any(), any(), any())).thenAnswer(call -> shown(outcome, weekOf(call.getArgument(1))));
        when(book.create(any(), any())).thenReturn(outcome);
    }

    static PlanProposals.Proposal shown(PlanBookService.Outcome outcome, ProposedWeek week) {
        return new PlanProposals.Proposal(outcome, null, week, List.of(), null, null);
    }

    /** The week of a request, as the generator would write it at best: a sport where it was asked, the others on the days left. */
    static ProposedWeek weekOf(PlanBookService.Request request) {
        if (request == null) {
            return ProposedWeek.NONE;
        }
        List<SportType> sessions = new ArrayList<>();
        if (request.mix().isMixed()) {
            request.mix().parts().forEach(part -> sessions.addAll(java.util.Collections.nCopies(part.times(), part.sport())));
        } else {
            SportType alone = request.goal() != null ? SportType.RUNNING : request.sportName() != null ? SportType.OTHER : request.discipline();
            sessions.addAll(java.util.Collections.nCopies(request.daysPerWeek(), alone));
        }
        Map<DayOfWeek, SportType> placed = new java.util.EnumMap<>(DayOfWeek.class);
        request.wishes().sports().forEach((day, sport) -> {
            if (!request.daysOff().contains(day) && sessions.remove(sport)) {
                placed.put(day, sport);
            }
        });
        for (DayOfWeek day : DayOfWeek.values()) {
            if (!request.daysOff().contains(day) && !placed.containsKey(day) && !sessions.isEmpty()) {
                placed.put(day, sessions.remove(0));
            }
        }
        return new ProposedWeek(java.util.Arrays.stream(DayOfWeek.values()).map(day -> new ProposedWeek.Day(TODAY.with(day),
                !placed.containsKey(day) ? List.of() : List.of(new ProposedWeek.Session(placed.get(day), "x", null, null, null, null,
                        null, null, null, false)))).toList());
    }

    /** «Perché ti alleni?». */
    String because(String why) {
        return questions.because(why, session, new RedirectAttributesModelMap());
    }

    /** A race on the road that is not in the calendar, on its two pages; answers where the last one sends. */
    String runs(String distance, String name, String when, String day) {
        String next = race("RUNNING", null, distance, "OTHER".equals(distance) ? "15" : null, null, null, new RedirectAttributesModelMap());
        return next.endsWith(NewPlanController.RACE_DATE) ? date(name, null, when, day, new RedirectAttributesModelMap()) : next;
    }

    /** «Quale gara?»: one of the calendar, or {@link NewPlanController#ANOTHER}. */
    String tapped(String race, RedirectAttributesModelMap redirect) {
        return questions.which(race, session, redirect);
    }

    /** «Che gara è?». */
    String race(String sport, String written, String distance, String km, String climb, String details, RedirectAttributesModelMap redirect) {
        return questions.isOf(sport, written, distance, km, climb, details, null, session, redirect);
    }

    /** The same race on the road, with the time they want. */
    String raceIn(String distance, String time) {
        return questions.isOf("RUNNING", null, distance, null, null, null, time, session, new RedirectAttributesModelMap());
    }

    /** «Quando e dove?». */
    String date(String name, String place, String when, String day, RedirectAttributesModelMap redirect) {
        return questions.dated(name, place, when, day, session, redirect);
    }

    /** As many sessions as these days, on them, with the sports of the profile; and nothing written in «Che risultato vuoi?». */
    String on(String... days) {
        return on(List.of(days), null, null, null, new RedirectAttributesModelMap());
    }

    /**
     * The same with the sports of this plan first, when they are not left as the profile has them. With cards the athlete divides
     * the week: the first card on the first day, and so on.
     */
    String on(List<String> days, List<String> sports, String written, List<String> cards, RedirectAttributesModelMap redirect) {
        String next = sports == null ? NewPlanController.MAIN : training(sports, written, redirect);
        if (!next.endsWith(NewPlanController.MAIN)) {
            return next;
        }
        counting(days);
        return cards == null ? said("", redirect)
                : questions.onTheirDays(java.util.stream.IntStream.range(0, Math.min(days.size(), cards.size()))
                        .mapToObj(i -> days.get(i) + ":" + cards.get(i)).toList(), session, redirect);
    }

    /** A session on each of these days and none on the others, as the words of before had left the week. */
    void counting(List<String> days) {
        PlanAnswers answers = NewPlanController.answersOf(session, currentUser.get().id());
        session.setAttribute(NewPlanController.ANSWERS, answers.on(days.stream().map(DayOfWeek::valueOf).toList())
                .shaped(answers.shape().of(answers.shape().main(), days.size())));
    }

    /** «Che risultato vuoi?». */
    String said(String words, RedirectAttributesModelMap redirect) {
        return questions.asSaid(words, session, redirect);
    }

    /** «Quali sport fai?». */
    String training(List<String> sports, String written, RedirectAttributesModelMap redirect) {
        return questions.training(sports, written, session, redirect);
    }

    /** The page of «Quali sport fai?», or where it sends. */
    String sports(ExtendedModelMap model) {
        return questions.sports(session, model, new RedirectAttributesModelMap());
    }

    /** A plan to stay in shape on Monday, Wednesday, Friday and Sunday: two runs and two gyms. */
    void asked() {
        because("FIT");
        on("MONDAY", "WEDNESDAY", "FRIDAY", "SUNDAY");
    }

    /** The page of the proposal, or the one of its wait. */
    String page(ExtendedModelMap model) {
        return proposal.proposal(session, Locale.ITALIAN, model, new RedirectAttributesModelMap());
    }

    String yes() {
        return proposal.confirm(session, new RedirectAttributesModelMap());
    }

    void runTheJobs() {
        List<Runnable> now = new ArrayList<>(queued);
        queued.clear();
        now.forEach(Runnable::run);
    }

    /** The last plan asked for before the proposal. */
    PlanBookService.Request request() {
        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(proposals, atLeastOnce()).outcomeOf(eq(ATHLETE), request.capture());
        return request.getValue();
    }

    /** The plan the yes wrote. */
    PlanBookService.Request written() {
        ArgumentCaptor<PlanBookService.Request> request = ArgumentCaptor.forClass(PlanBookService.Request.class);
        verify(book).create(eq(ATHLETE), request.capture());
        return request.getValue();
    }

    /** A copy: AssertJ's list of the flash attributes is read more than once. */
    static Map<String, Object> flash(RedirectAttributesModelMap redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }

    void writesCards(app.myono.dto.GymDraft cards) {
        when(gymBuilder.draftForAPlan(eq(ATHLETE), anyInt(), any(), any())).thenReturn(cards);
    }
}
