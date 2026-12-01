package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUserProvider;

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

    public AdminPagesAdvice(CurrentUserProvider currentUser, AdminAccounts admins) {
        this.currentUser = currentUser;
        this.admins = admins;
    }

    @ModelAttribute("adminPages")
    public boolean adminPages() {
        return currentUser.find().map(user -> admins.isAdmin(user.id())).orElse(false);
    }
}
