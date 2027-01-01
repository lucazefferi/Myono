package app.myono.controller;

import java.util.Locale;

import app.myono.model.SportType;
import app.myono.service.ExerciseCatalog;
import app.myono.service.PlanProposals;

/** «Il tuo piano» and its carousel, as their components make them, for the tests of other packages. */
public final class PlanPagesForTests {

    private static final GymCarousel CAROUSEL = new GymCarousel(new ExerciseCatalog(app.myono.TestJson.mapper()));

    private PlanPagesForTests() {
    }

    public static GymCarousel carousel() {
        return CAROUSEL;
    }

    public static PlanPage.View of(PlanProposals.Proposal proposal, SportType main, Object km) {
        return new PlanPage(CAROUSEL).of(proposal, main, km, Locale.ITALIAN);
    }
}
