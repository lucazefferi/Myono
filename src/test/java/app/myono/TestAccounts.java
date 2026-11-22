package app.myono;

import app.myono.model.AccountStatus;
import app.myono.model.UserAccount;

/** Gli account delle prove che devono poter entrare: un account nasce in attesa, e un admin in attesa non è admin. */
public final class TestAccounts {

    private TestAccounts() {
    }

    /** Lo stesso account, attivo. */
    public static UserAccount active(UserAccount account) {
        account.setAccountStatus(AccountStatus.ACTIVE);
        return account;
    }
}
