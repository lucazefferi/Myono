package app.koraei.dto;

/**
 * The three questions as the form carries them.
 *
 * <p>A mutable class rather than a record because Spring binds it by setters, following
 * {@link MacroTargetForm} and {@link MealCorrectionForm}. See {@link AthleteIntake} for what each
 * answer is for.
 *
 * <p>The checkbox is the one field that is not free text, and it is the one that matters most: an
 * unticked box with an empty answer means the question was not answered, which is a different thing
 * from "nothing to declare". A browser sends nothing at all for an unticked checkbox, so false here
 * is both "unticked" and "not submitted" — the same state, correctly.
 */
public class AthleteIntakeForm {

    private String intent;
    private String limitations;
    private String dietConditions;
    private boolean noDietConditions;

    public AthleteIntakeForm() {
    }

    public AthleteIntakeForm(String intent, String limitations, String dietConditions,
            boolean noDietConditions) {
        this.intent = intent;
        this.limitations = limitations;
        this.dietConditions = dietConditions;
        this.noDietConditions = noDietConditions;
    }

    /**
     * The answers, trimmed and capped, ready to store.
     *
     * <p>Capped rather than refused: somebody pasting their whole clinical history into the injuries
     * box has answered the question, and rejecting the form would lose the answer to protect a column.
     * The first {@value AthleteIntake#MAX_LENGTH} characters are the part a coach would read anyway.
     */
    public AthleteIntake cleaned() {
        return new AthleteIntake(
                clean(intent), clean(limitations), clean(dietConditions), noDietConditions);
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > AthleteIntake.MAX_LENGTH
                ? trimmed.substring(0, AthleteIntake.MAX_LENGTH)
                : trimmed;
    }

    public String getIntent() {
        return intent;
    }

    public void setIntent(String intent) {
        this.intent = intent;
    }

    public String getLimitations() {
        return limitations;
    }

    public void setLimitations(String limitations) {
        this.limitations = limitations;
    }

    public String getDietConditions() {
        return dietConditions;
    }

    public void setDietConditions(String dietConditions) {
        this.dietConditions = dietConditions;
    }

    public boolean isNoDietConditions() {
        return noDietConditions;
    }

    public void setNoDietConditions(boolean noDietConditions) {
        this.noDietConditions = noDietConditions;
    }
}
