package app.myono.model;

/**
 * How long the athlete has practised a discipline, as the goals page asks it (16/12, Luca: «appena iniziato, meno di un anno,
 * 1-2 anni, 2-4 anni, più di 5 anni», «cinque fasce, cinque livelli»), one level each: esordiente, principiante, amatore,
 * avanzato, esperto ({@code experience.level.*}). Written as text in {@code user_disciplines.experience} (V293). The years
 * kept beside it ({@link #years()}) are what the rules written before read: under a year is a novice.
 */
public enum Experience {
    JUST_STARTED(0),
    UNDER_A_YEAR(0),
    ONE_TO_TWO(1),
    TWO_TO_FOUR(3),
    OVER_FIVE(5);

    /**
     * The three answers of the setup's one question, for every discipline ticked (28/12): «Sto iniziando», «Mi alleno già», «Da
     * anni» ({@code onboarding.level.*}). The five bands, one discipline at a time, are in «Obiettivi».
     */
    public static final java.util.List<Experience> AT_THE_DOOR = java.util.List.of(JUST_STARTED, ONE_TO_TWO, TWO_TO_FOUR);

    private final int years;

    /** The answer at the door nearest to this band: it is the one the page shows ticked. */
    public Experience atTheDoor() {
        return switch (this) {
            case JUST_STARTED, UNDER_A_YEAR -> JUST_STARTED;
            case ONE_TO_TWO -> ONE_TO_TWO;
            case TWO_TO_FOUR, OVER_FIVE -> TWO_TO_FOUR;
        };
    }

    Experience(int years) {
        this.years = years;
    }

    public int years() {
        return years;
    }

    /** The two answers under a year, esordiente and principiante: the short running test. */
    public boolean isNew() {
        return this == JUST_STARTED || this == UNDER_A_YEAR;
    }

    /** The end of the message keys, {@code experience.band.*} and {@code experience.level.*}. */
    public String messageSuffix() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The form's value, or null: blank, or a word that is not one of the five, means «not said». */
    public static Experience fromForm(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        for (Experience one : values()) {
            if (one.name().equals(typed.strip())) {
                return one;
            }
        }
        return null;
    }

    /**
     * The answer the years said before the question existed (the sign-up asks years): null without years, under one a
     * year, then the band they fall in.
     */
    public static Experience fromYears(Integer years) {
        if (years == null || years < 0) {
            return null;
        }
        return years == 0 ? UNDER_A_YEAR : years <= 2 ? ONE_TO_TWO : years <= 4 ? TWO_TO_FOUR : OVER_FIVE;
    }
}
