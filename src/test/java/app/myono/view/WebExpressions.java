package app.myono.view;

import org.springframework.security.access.expression.AbstractSecurityExpressionHandler;
import org.springframework.security.access.expression.SecurityExpressionOperations;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.FilterInvocation;
import org.springframework.security.web.access.expression.WebSecurityExpressionRoot;

/**
 * Il gestore delle espressioni che {@code #authorization.expression(...)} cerca nel contesto, per le prove che
 * rendono una pagina senza avviare l'applicazione. Spring Security 7 ha tolto {@code DefaultWebSecurityExpressionHandler}
 * (18/10); nell'applicazione il gestore lo pubblica {@code WebSecurityConfiguration}, tipizzato su
 * {@link FilterInvocation} come questo: è dal tipo che gli extra di Thymeleaf lo riconoscono, e senza la pagina solleva.
 */
final class WebExpressions extends AbstractSecurityExpressionHandler<FilterInvocation> {

    @Override
    protected SecurityExpressionOperations createSecurityExpressionRoot(Authentication authentication,
            FilterInvocation invocation) {
        WebSecurityExpressionRoot root = new WebSecurityExpressionRoot(authentication, invocation);
        root.setTrustResolver(new AuthenticationTrustResolverImpl());
        return root;
    }
}
