package app.myono.model;

/** The phone said at sign-up (31/12), to send the right app: {@code users.signup_phone}, written as text (V311). */
public enum SignupPhone {
    IPHONE,
    ANDROID;

    /** The form's value, or null: nothing chosen, or a word that is neither. */
    public static SignupPhone fromForm(String typed) {
        for (SignupPhone one : values()) {
            if (one.name().equals(typed)) {
                return one;
            }
        }
        return null;
    }
}
