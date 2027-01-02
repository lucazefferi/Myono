package app.myono.controller;

import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Whether this page is being drawn inside the Myono container rather than in an ordinary browser.
 *
 * <p>The same pages are served to both, on purpose — the container is a WebView pointed at this
 * origin, not a second front end. But a few sections can only work where the operating system's
 * health store is: on the web their buttons would be controls that cannot do anything, and a
 * control that does nothing reads as a broken feature rather than as one that lives elsewhere. So
 * the page says <i>available in the app</i> and stops there.
 *
 * <p>Decided on the server and not in JavaScript, for the same reason the theme is: the right half
 * of the page is there from the first pixel, it is right with scripts blocked, and there is no
 * moment where the browser shows a sync button and then takes it away.
 *
 * <p><b>This is a drawing decision and never an authorisation one.</b> The User-Agent is written by
 * the client and anybody can claim to be the app; what they get for it is a button that then finds
 * no bridge behind it. Every endpoint keeps its own checks — session, CSRF, ownership inside the
 * query, the server-issued ticket — exactly as it would for any other caller.
 */
@ControllerAdvice(annotations = Controller.class)
public class NativeAppAdvice {

    /**
     * The token the container appends to its User-Agent (see {@code mobile/scripts/configure.mjs}).
     *
     * <p>Anchored on a word boundary and carrying the contract version, because a bare
     * {@code contains} finds a name inside a longer name — the trap this codebase has already been
     * caught by — and because the day the bridge changes shape, the page has to be able to tell an
     * old container from a new one.
     *
     * <p>One name since 22/11: the builds of before the change of name, with a token of their own, are no longer
     * recognised - the app with the new identifier is the only one (DECISIONI 2026-11-22 (14)).
     */
    static final Pattern CONTAINER = Pattern.compile("\\bMyonoApp/(\\d+)\\b");

    private final String downloadUrl;

    public NativeAppAdvice(@Value("${app.mobile.download-url:}") String downloadUrl) {
        this.downloadUrl = downloadUrl == null ? "" : downloadUrl.strip();
    }

    @ModelAttribute("nativeApp")
    public boolean insideTheApp(HttpServletRequest request) {
        return isNative(request.getHeader("User-Agent"));
    }

    /**
     * Which phone draws the page, for a sentence that names a store: {@code "ios"}, {@code "android"} or {@code "web"}. Inside
     * the app a page names its own store only - Apple refuses an app that names another platform (02/01).
     */
    @ModelAttribute("phoneStore")
    public String phoneStore(HttpServletRequest request) {
        return storeOf(request.getHeader("User-Agent"));
    }

    /**
     * Where to get the container, when there is anywhere to send somebody.
     *
     * <p>Empty until the pilot has a listing, and the panel then shows no link at all: a button
     * pointing at a page that does not exist is worse than the absence it was covering.
     */
    @ModelAttribute("nativeAppUrl")
    public String downloadUrl() {
        return downloadUrl;
    }

    /**
     * Which health store this page can point at: {@code "android"} (Health Connect) or {@code "ios"} (Apple Health) inside the
     * app, {@code "web"} in a browser, where both are named (09/12, the heart news).
     */
    public static String storeOf(String userAgent) {
        if (!isNative(userAgent)) {
            return "web";
        }
        return userAgent.contains("Android") ? "android" : "ios";
    }

    /** Package-private so a test can ask the question without building a request. */
    public static boolean isNative(String userAgent) {
        return userAgent != null && CONTAINER.matcher(userAgent).find();
    }
}
