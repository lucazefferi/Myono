package app.myono.controller;

import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanAnswers;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.service.PlanBookService;
import app.myono.service.PlanFromAnswers;
import app.myono.service.PlanNoteReader;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The athlete's words over a plan, wherever they are said: «Te lo dico io», before it is written (29/12), and «Cambia qualcosa»,
 * under its proposal. They are read once into closed lists ({@link PlanNoteReader}), kept to what this plan can take, and joined
 * to its answers.
 */
@Component
class PlanWords {

    static final String NO_DAYS = "trainingPlan.error.noDays";

    private final PlanNoteReader reader;
    private final PendingPlans pendings;
    private final PlanBookService book;
    private final CurrentAthlete athlete;

    PlanWords(PlanNoteReader reader, PendingPlans pendings, PlanBookService book, CurrentAthlete athlete) {
        this.reader = reader;
        this.pendings = pendings;
        this.book = book;
        this.athlete = athlete;
    }

    /**
     * What the words made of a plan.
     *
     * @param answers  with what they asked
     * @param request  the plan of those answers
     * @param read     what the plan took of them
     * @param errorKey why they change nothing, or null
     */
    record Heard(PlanAnswers answers, PlanBookService.Request request, PlanNoteReader.Read read, String errorKey) {

        /** No plan can be made of them: they could not be read, or they leave no day. */
        boolean unusable() {
            return read.failed() || NO_DAYS.equals(errorKey);
        }
    }

    /**
     * @param plan   the plan the words are about, as the athlete sees it
     * @param before the same when it is on the page already, so that the choices given on the way stay; null for a new one
     */
    Heard hear(PlanAnswers answers, PlanBookService.Request plan, String words, PlanBookService.Request before) {
        PendingPlans.Trains trains = pendings.trains(answers, athlete.now().today());
        PlanNoteReader.Read said = reader.read(answers.userId(), nowOf(answers, plan, trains), words);
        if (said.failed()) {
            return new Heard(answers, plan, said, said.errorKey());
        }
        PlanNoteReader.Read read = PlanFromAnswers.takenBy(said, trains.trained(), trains.goal(), answers.reason() == PlanReason.RACE);
        PlanAnswers after = answers.then(words, read.wishes(), read.change(), before == null || read.change().gym());
        if (after.trainable().isEmpty()) {
            return new Heard(answers, plan, read, NO_DAYS);
        }
        PlanBookService.Request asked = pendings.requestOf(after, athlete.now(), null, before);
        read = PlanFromAnswers.withoutTheGym(read, asked);
        return new Heard(after, asked, read, !read.nothing() ? null
                : read.left() ? "plan.change.notHere" : "plan.change.notUnderstood");
    }

    /** The plan the athlete is looking at, for who reads their words. */
    private PlanNoteReader.Now nowOf(PlanAnswers answers, PlanBookService.Request request, PendingPlans.Trains trains) {
        List<DisciplineMix.Part> week = trains.goal() != null ? List.of()
                : request.mix().isMixed() ? request.mix().parts()
                : List.of(new DisciplineMix.Part(request.discipline() == null ? SportType.OTHER : request.discipline(),
                        request.daysPerWeek()));
        // Every sport they train, also the one the days had no room for: naming it brings it back. Beside a sport of their
        // own the plan puts a run and a gym by itself when it is alone, and no word changes them.
        List<SportType> sports = trains.trained().alone() ? List.of(SportType.OTHER) : trains.trained().sports();
        Map<String, UUID> cards = trains.goal() == null && sports.contains(SportType.STRENGTH)
                ? book.gymCardNames(answers.userId()) : Map.of();
        return new PlanNoteReader.Now(sports, week, trains.trained().written(), answers.trainable(),
                request.gym().asked().minutes(), request.weeks(), cards);
    }
}
