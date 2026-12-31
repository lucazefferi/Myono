package app.myono.dto;

import app.myono.model.SignupPhone;
import app.myono.model.SignupSport;

import java.util.Set;

/**
 * What the sign-up asks besides the account itself (31/12): the sports, the phone the app is sent for, and the news.
 *
 * @param otherSport the name written beside «Altro», or null: without a name «Altro» says nothing and is not kept
 * @param phone      null when the page did not say it
 */
public record SignUpAnswers(Set<SignupSport> sports, String otherSport, SignupPhone phone, boolean news) {

    public SignUpAnswers {
        sports = Set.copyOf(sports);
    }
}
