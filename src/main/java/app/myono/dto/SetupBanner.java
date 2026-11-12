package app.myono.dto;

/**
 * One "you still need to do this" card at the top of the page.
 *
 * <p>A record rather than a pair of loose model attributes because there is more than one of these,
 * and they differ in where they lead: the profile banner goes to the profile, the setup one back into
 * the guided setup.
 *
 * <p>Dal 02/11 è una carta come «Imposta il tuo piano» (Luca: <i>«Gli avvisi rendili delle carte come quella del piano
 * con link diretto alla sezione appropriata»</i>): un titolo corto, la frase, e il bottone pieno che porta dritto al
 * posto dove la cosa si fa - il foglio del profilo che manca, gli obiettivi aperti, il foglio della pesata.
 *
 * @param titleKey   il titolo della carta, corto: «Completa il profilo», «Pesati oggi»
 * @param messageKey what it says, resolved against the message bundle so it stays translated
 * @param ctaKey     the label of the button; per-banner, because "Open profile" on a banner that
 *                   leads somewhere else would be a plain lie about where the click goes
 * @param href       where the button goes, and the whole card with it: the deepest place that answers
 *                   the banner, with the parameter that opens its sheet and the anchor
 * @param args       gli argomenti del messaggio, già testo: il nome di una scheda, dei nomi di
 *                   esercizio. Vuoto per gli avvisi che non ne hanno, cioè quasi tutti
 */
public record SetupBanner(String titleKey, String messageKey, String ctaKey, String href, java.util.List<String> args) {

    public SetupBanner {
        args = args == null ? java.util.List.of() : java.util.List.copyOf(args);
    }

    /** Un avviso che si dice senza argomenti. */
    public SetupBanner(String titleKey, String messageKey, String ctaKey, String href) {
        this(titleKey, messageKey, ctaKey, href, java.util.List.of());
    }
}
