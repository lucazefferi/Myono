package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.dto.NewUsers;
import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AdminUsers;

/**
 * Se il cassetto mostra le voci «Utenti», «App» e «Costi» (01/12): solo a un admin (DECISIONI 2026-11-21 (8), regole 9 e 10).
 *
 * <p>Lo decide il server, dalla sessione e da {@link AdminAccounts}, per ogni pagina che disegna il cassetto: per questo un
 * advice e non una riga in un controller. Non è il confine - quello è {@code AdminGate}, che risponde «Non trovato» a chi
 * non è admin anche se l'indirizzo lo scrive a mano -, è solo il collegamento che gli altri non vedono. Mai un comando in
 * chat e mai uno strumento del modello: queste pagine il coach non le vede.
 */
@ControllerAdvice(annotations = Controller.class)
public class AdminPagesAdvice {

    private final CurrentUserProvider currentUser;
    private final AdminAccounts admins;
    private final AdminUsers users;

    public AdminPagesAdvice(CurrentUserProvider currentUser, AdminAccounts admins, AdminUsers users) {
        this.currentUser = currentUser;
        this.admins = admins;
        this.users = users;
    }

    /**
     * The sign-ups this admin has not seen yet (31/12), for the dot beside «Admin» and the notice in the chat. One query, for
     * an admin only: nobody else pays for it, and nobody else has the attribute filled.
     */
    @ModelAttribute("newUsers")
    public NewUsers newUsers() {
        return currentUser.find().filter(user -> admins.isAdmin(user.id())).map(user -> users.newUsers(user.id()))
                .orElse(NewUsers.NONE);
    }

    @ModelAttribute("adminPages")
    public boolean adminPages() {
        return currentUser.find().map(user -> admins.isAdmin(user.id())).orElse(false);
    }
}
