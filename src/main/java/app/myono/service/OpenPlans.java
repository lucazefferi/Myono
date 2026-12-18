package app.myono.service;

import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.model.CycleStatus;
import app.myono.repository.MacroCycleRepository;

/**
 * Whether the athlete is following a training plan, told to the coach when they are not (18/12, Luca on «Myono dice»: <i>«quando
 * non ho piano attivo come ora non deve parlare di piano rispettato, anzi deve consigliare di aprire un piano di allenamento»</i>).
 * The week table shows what is in the calendar, and without this the model called it «the plan». One block for the home's boxes
 * and the chat; nothing when a plan is open, so the prompt of whoever follows one does not grow.
 */
@Component
public class OpenPlans {

    /** The block when no plan is open. In the home's prompt fingerprint, like the other instructions. */
    static final String NONE_OPEN = "\nTHE TRAINING PLAN\n"
            + "- NONE IS OPEN: the athlete is not following a training plan right now. The sessions and the rest days in the"
            + " week come from the calendar - written by hand, or left from a plan that was closed - so never write that \"the"
            + " plan\" says, foresees or schedules anything, never call a day the plan's rest, and never praise or blame them"
            + " for keeping to a plan. Speak of what is in the calendar.\n"
            + "- When you speak of the programme, advise them, in one clause, to open a training plan (the «Nuovo piano» page,"
            + " \"New plan\" in English), so the weeks are built around their goal.\n";

    private final MacroCycleRepository cycles;

    public OpenPlans(MacroCycleRepository cycles) {
        this.cycles = cycles;
    }

    /** The block for this athlete: {@link #NONE_OPEN} without an open plan, nothing with one. */
    public void appendTo(StringBuilder text, UUID userId) {
        if (cycles.countByUserIdAndStatus(userId, CycleStatus.ACTIVE) == 0) {
            text.append(NONE_OPEN);
        }
    }

    /** The same, as a string. */
    public String block(UUID userId) {
        StringBuilder text = new StringBuilder();
        appendTo(text, userId);
        return text.toString();
    }
}
