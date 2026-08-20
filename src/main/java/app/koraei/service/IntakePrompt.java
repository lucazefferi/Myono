package app.koraei.service;

import app.koraei.dto.AthleteIntake;

/**
 * What the athlete answered, in front of whatever is about to be written for them.
 *
 * <p>Asked for by Davide: three questions before a schedule or a week is produced — what they want
 * out of it, what their body will not do, and what they cannot eat. Until this existed all three
 * generators worked from the profile, the goals and the training history, so an injury reached them
 * only if it happened to be in an old note.
 *
 * <p>One class rather than a block in each writer, for the same reason there is one form: two copies
 * would be two wordings, and the one that mattered would be the one somebody forgot to update.
 *
 * <p><b>The limitations are a constraint, not context.</b> That distinction is written into the
 * prompt because a model given "shoulder operated on in 2023" alongside a goal of building shoulders
 * will otherwise weigh the two and produce a compromise. There is nothing to weigh: an exercise the
 * athlete has said they cannot do is not available, and a plan that includes it is a plan that can
 * hurt somebody the first time they follow it.
 */
final class IntakePrompt {

    private IntakePrompt() {
    }

    /**
     * Appends the answers, or nothing when there are none.
     *
     * <p>Silence rather than "the athlete declared nothing": a section saying an answer is missing
     * invites a sentence about the missing answer, and this prompt has enough to work from.
     */
    static void appendTo(StringBuilder text, AthleteIntake intake) {
        if (intake == null || intake.isEmpty()) {
            return;
        }
        text.append("\nWHAT THE ATHLETE ANSWERED JUST NOW, on the form that asked for this plan.\n");

        if (intake.intent() != null && !intake.intent().isBlank()) {
            text.append("- What they want out of it: ").append(intake.intent()).append('\n');
        }
        if (intake.limitations() != null && !intake.limitations().isBlank()) {
            text.append("- Injuries and limitations: ").append(intake.limitations())
                    .append("\n- THIS IS A CONSTRAINT AND NOT CONTEXT. Anything it rules out is not"
                            + " available to you: leave it out entirely and choose something that"
                            + " trains the same thing without it. Do not include it with a lighter"
                            + " load, a caution or a note to be careful - a plan that names an"
                            + " exercise the athlete has said they cannot do is a plan that can"
                            + " injure them the first time they follow it. If what they want and"
                            + " what their body allows genuinely conflict, the body wins and you say"
                            + " so in one sentence.\n");
        }
        if (intake.dietConditions() != null && !intake.dietConditions().isBlank()) {
            text.append("- Food, metabolic or insulin conditions, and allergies: ")
                    .append(intake.dietConditions())
                    .append("\n- You are writing training, not food. Use this only where it changes"
                            + " the training - a condition that affects fuelling or recovery changes"
                            + " how hard and how long, and nothing here entitles you to write a"
                            + " diet, name a food or give a nutritional instruction of any kind.\n");
        }
    }
}
