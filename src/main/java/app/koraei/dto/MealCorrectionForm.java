package app.koraei.dto;

/**
 * A correction to one logged meal: the words, and only the words.
 *
 * <p>It used to carry the five figures as well, and the athlete typed them by hand. Davide, of the
 * dialog with a calories box, a protein box, a carbohydrate box and a fat box in it: <i>"quando
 * modifico un pasto registrato deve permettermi solo di modificare grammatura totale e testo, i macro
 * deve poi ricalcolarli lui. Nessuna modifica da solo i macro assunti se usa l'app apposta per
 * calcolarli"</i>.
 *
 * <p>He is right, and the old design had the reasoning inside out. It was built to make a correction
 * free — hand-typed numbers call no model — but the thing an athlete wants to correct is what they
 * ate, not what four macronutrient totals should be. Nobody knows that 150 g of grilled beef is 60 g
 * of protein; knowing it is the entire reason this application exists. Asked for numbers they cannot
 * produce, most people would either invent them or give up on the pencil.
 *
 * <p>So the correction is the description, and the figures are worked out again from it. The
 * grammage is part of that description rather than a field of its own, because a meal is routinely
 * several foods with a weight each — "150 g di carne di manzo e 100 g di hamburger di pollo" — and a
 * single total for that is not a number anybody can use.
 *
 * <p>A mutable class rather than a record because Spring binds it by setters.
 */
public class MealCorrectionForm {

    private String description;

    public MealCorrectionForm() {
    }

    public MealCorrectionForm(String description) {
        this.description = description;
    }

    /**
     * The description to store: what was typed, or what was already there.
     *
     * <p>A blank field must not blank the row — the description is what makes the numbers reviewable
     * at all, and an athlete who opens the pencil and changes their mind has corrected nothing.
     * Returning the existing text is also what tells the caller there is nothing to re-estimate.
     *
     * <p>Not sanitised for markup here, because it is rendered with {@code th:text} and escaped at the
     * point of display. What it is is capped, so a paste of a whole recipe cannot fail the update.
     */
    public String cleanDescription(String existing) {
        String typed = description == null ? "" : description.strip();
        if (typed.isEmpty()) {
            return existing;
        }
        return typed.length() > MealEstimate.MAX_DESCRIPTION
                ? typed.substring(0, MealEstimate.MAX_DESCRIPTION)
                : typed;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
