package app.hybrx.dto;

/**
 * One "you still need to do this" strip at the top of the page.
 *
 * <p>A record rather than a pair of loose model attributes because there is more than one of these
 * now, and they differ in where they lead: the profile banner goes to another page, the Strava one
 * scrolls to a card on the page you are already looking at.
 *
 * @param messageKey what it says, resolved against the message bundle so it stays translated
 * @param ctaKey     the label at the far end; per-banner, because "Open profile" on a banner that
 *                   scrolls to the Strava card would be a plain lie about where the click leads
 * @param href       where clicking it goes; the whole strip is the link
 * @param args       gli argomenti del messaggio, già testo: il nome di una scheda, dei nomi di
 *                   esercizio. Vuoto per gli avvisi che non ne hanno, cioè quasi tutti
 */
public record SetupBanner(String messageKey, String ctaKey, String href, java.util.List<String> args) {

    public SetupBanner {
        args = args == null ? java.util.List.of() : java.util.List.copyOf(args);
    }

    /** Un avviso che si dice senza argomenti. */
    public SetupBanner(String messageKey, String ctaKey, String href) {
        this(messageKey, ctaKey, href, java.util.List.of());
    }
}
