package app.myono.controller;

import app.myono.service.UserService;

/** «Come vuoi le schede?» for the tests of other packages. */
public final class GymWishesForTests {

    private GymWishesForTests() {
    }

    public static GymWishesPage page(UserService users) {
        return new GymWishesPage(users);
    }
}
