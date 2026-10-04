package app.hybrx.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.RequestContextUtils;

import app.hybrx.service.AiBudgetGuard;

/**
 * After every action that called the model, how many tokens it used, on screen (04/10, Luca: <i>«ad ogni
 * azione compiuta da ai devi mostrare quanti token sono stati consumati a schermo»</i> - for everybody,
 * «a scopo di debug per ora»).
 *
 * <p>One place for every surface - the chat, the home's cards, a meal, a card or a week written, a scan -
 * because the figure is not theirs: {@link AiBudgetGuard#tokensCounted} adds up every completion the
 * request made, the second check and a rewrite included, counted from {@link #preHandle} to
 * {@link #afterCompletion}. Each action reaches the screen the way its response does:
 * <ul>
 *   <li>an HTMX swap carries it in {@code HX-Trigger}, and {@code app.js} draws the note;</li>
 *   <li>a redirect carries it in the flash, and the next page draws it;</li>
 *   <li>a page drawn whole has it in its model.</li>
 * </ul>
 * The work done after the answer on another thread - the notes read from the athlete's words - is not
 * in it: that is a cost of the action, but it ends after the action is on screen.
 *
 * <p>Nothing is written: the note says the figure once. The chat and the home's cards also keep it under
 * what they wrote, on their own rows.
 */
@Component
public class AiTokensOnScreen implements HandlerInterceptor {

    /** The name the flash and the model carry it under, and the layout reads. */
    public static final String SPENT = "aiTokensSpent";

    /** The event {@code app.js} listens for. */
    static final String EVENT = "hybrxTokens";

    private final boolean enabled;
    private final MessageSource messages;

    public AiTokensOnScreen(@Value("${app.ai.show-tokens:true}") boolean enabled, MessageSource messages) {
        this.enabled = enabled;
        this.messages = messages;
    }

    /** The action starts: from here, what the model calls of this request cost is counted. */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        AiBudgetGuard.startCountingTokens();
        return true;
    }

    /** And ends, also when the handler threw: the thread goes back to the pool without a count. */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception failure) {
        AiBudgetGuard.stopCountingTokens();
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
            ModelAndView view) {
        AiBudgetGuard.Tokens spent = AiBudgetGuard.tokensCounted();
        if (!enabled || spent.total() <= 0) {
            return;
        }
        String name = view == null ? null : view.getViewName();
        if (name != null && name.startsWith("redirect:")) {
            RequestContextUtils.getOutputFlashMap(request).put(SPENT, spent);
        } else if ("true".equals(request.getHeader("HX-Request"))) {
            // Not over a trigger a handler already set: one header, one owner. None sets one today.
            if (!response.isCommitted() && response.getHeader("HX-Trigger") == null) {
                response.setHeader("HX-Trigger", trigger(spent));
            }
        } else if (view != null) {
            view.addObject(SPENT, spent);
        }
    }

    /**
     * The event, with the two lines already written in the athlete's language: the script only shows
     * them, so the wording, the thousands and the English plural stay in the bundle, like every other
     * sentence on the page.
     */
    String trigger(AiBudgetGuard.Tokens spent) {
        var locale = LocaleContextHolder.getLocale();
        String total = messages.getMessage("ai.tokens.action", new Object[] {spent.total()}, locale);
        String split = messages.getMessage("ai.tokens.split", new Object[] {spent.input(), spent.output()}, locale);
        return "{\"" + EVENT + "\":{\"total\":" + json(total) + ",\"split\":" + json(split) + "}}";
    }

    /**
     * A JSON string that is plain ASCII: a header is not the place for «·» or an accent, so everything
     * past it travels as {@code \\uXXXX}, which the browser's JSON reader turns back.
     */
    static String json(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c < 0x20 || c > 0x7e) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }
}
