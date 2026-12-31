package app.myono.security;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * The account just created is signed in at once (31/12, Davide: «finita l'iscrizione si entra subito»).
 *
 * <p>With the chain's own pieces, handed over by {@code SecurityConfig} once it is built: a new session id, the session counted
 * among the three of an account, a new CSRF token, «remember me» where the page asks for it (the app), and the same handler as
 * the sign-in form. A sign-in written by hand here
 * would have skipped them one by one.
 */
@Component
public class SignInAtSignUp {

    private final DatabaseUserDetailsService accounts;
    private final LanguageAwareAuthenticationSuccessHandler entered;
    private volatile SessionAuthenticationStrategy sessions;
    private volatile SecurityContextRepository contexts;
    private volatile RememberMeServices remembered;

    public SignInAtSignUp(DatabaseUserDetailsService accounts, LanguageAwareAuthenticationSuccessHandler entered) {
        this.accounts = accounts;
        this.entered = entered;
    }

    /** The pieces of the running chain. */
    public void through(SessionAuthenticationStrategy sessions, SecurityContextRepository contexts,
            RememberMeServices remembered) {
        this.sessions = sessions;
        this.contexts = contexts;
        this.remembered = remembered;
    }

    /** Signs in the account with this address, which the caller has just created and activated, and writes the redirect. */
    public void enter(String email, HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        UserDetails account = accounts.loadUserByUsername(email);
        UsernamePasswordAuthenticationToken signedIn =
                UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities());
        signedIn.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        sessions.onAuthentication(signedIn, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(signedIn);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        remembered.loginSuccess(request, response, signedIn);
        entered.onAuthenticationSuccess(request, response, signedIn);
    }
}
