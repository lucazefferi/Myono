package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * <b>Chi vince nel foglio di stile, calcolato come lo calcola il browser</b>: per un elemento vero -
 * il tag, le classi e la catena dei suoi antenati - le regole che lo prendono, ordinate per
 * importanza, specificità e posizione, anche dentro a un {@code @media}.
 *
 * <p>Nasce dalla verifica delle prove del taglio 5 (26/09): <i>«tre prove su cinque chiedono solo che
 * esista una regola con il valore giusto»</i>. Una regola scritta dopo, con un altro selettore, che
 * rimetteva il «+» dello storico a 37 punti o condividi e la X a 34 per 30, lasciava verdi le prove
 * che dicevano di guardarle. La forma era già in {@link ShareIsAlwaysColouredTest}, per il colore di
 * un bottone solo; qui è generale, per le prove che chiedono una misura o un colore a un elemento.
 *
 * <p><b>Fallisce invece di saltare.</b> Un selettore che nomina una classe dell'elemento e che questa
 * classe non sa valutare - un fratello ({@code +}, {@code ~}), {@code :has()}, una pseudo-classe che
 * non conosce, un {@code @media} che non sa leggere - fa fallire la prova: è una regola che potrebbe
 * vincere, e saltarla terrebbe verde un foglio sbagliato. Le regole che non nominano niente
 * dell'elemento si saltano in silenzio, come fa un browser con quelle che non combaciano.
 *
 * <p>Il contesto è un telefono: niente {@code :hover}, salvo che la prova lo chieda; un {@code @media}
 * sulla larghezza si valuta sulla larghezza data; {@code (scripting: none)} vale solo senza script. E
 * {@code :disabled} vale per un elemento che porta l'attributo ({@code button.btn[disabled]}, 06/10).
 */
final class Cascade {

    /** Un elemento: il tag, le classi, gli attributi che porta, e se è il primo o l'ultimo figlio. */
    record El(String tag, String id, Set<String> classes, Set<String> attributes, boolean first, boolean last) {

        /**
         * {@code "button.rbtn.orb-x"}, {@code "div#jobs"}, {@code "svg.ico[hidden]"}, {@code "html[data-style=galassia]"}: un
         * attributo con il valore si tiene come {@code nome} e {@code nome=valore} (13/11, lo stile di Galassia).
         */
        static El of(String spec) {
            Matcher m = Pattern.compile("^([a-z][\\w-]*)?(?:#([\\w-]+))?((?:\\.[\\w-]+)*)((?:\\[[\\w-]+(?:=[\\w-]+)?\\])*)$").matcher(spec);
            if (!m.matches()) {
                throw new IllegalArgumentException(spec);
            }
            Set<String> classes = new LinkedHashSet<>();
            for (String c : m.group(3).split("\\.")) {
                if (!c.isEmpty()) {
                    classes.add(c);
                }
            }
            Set<String> attributes = new LinkedHashSet<>();
            Matcher a = Pattern.compile("\\[([\\w-]+)(?:=([\\w-]+))?\\]").matcher(m.group(4));
            while (a.find()) {
                attributes.add(a.group(1));
                if (a.group(2) != null) {
                    attributes.add(a.group(1) + "=" + a.group(2));
                }
            }
            return new El(m.group(1) == null ? "div" : m.group(1), m.group(2), classes, attributes, true, true);
        }

        /** Lo stesso elemento, con il suo posto fra i fratelli. */
        El at(boolean isFirst, boolean isLast) {
            return new El(tag, id, classes, attributes, isFirst, isLast);
        }
    }

    /** Dove si guarda: la larghezza, lo script, il dito appoggiato o no. */
    /** The height of the smallest phone, 360 by 720: a rule for a low screen takes there. */
    private static final int PHONE_HEIGHT = 720;

    record Context(int width, boolean script, boolean hover) {
        static final Context PHONE = new Context(360, true, false);
        static final Context PHONE_WITHOUT_SCRIPT = new Context(360, false, false);
    }

    /** Una dichiarazione che vince: il valore, e il selettore che la porta. */
    record Winner(String value, String selector, String media) {
    }

    private record Rule(String selector, String media, String body, int position) {
    }

    private final List<Rule> rules = new ArrayList<>();

    private Cascade(String css) {
        collect(css.replaceAll("(?s)/\\*.*?\\*/", ""), "", new int[] {0});
    }

    static Cascade of(Path sheet) throws IOException {
        return new Cascade(Files.readString(sheet, StandardCharsets.UTF_8));
    }

    static Cascade ofText(String css) {
        return new Cascade(css);
    }

    /** Il foglio dell'applicazione. */
    static Cascade app() throws IOException {
        return of(Path.of("src/main/resources/static/css/app.css"));
    }

    private void collect(String css, String media, int[] position) {
        int i = 0;
        while (i < css.length()) {
            int open = css.indexOf('{', i);
            if (open < 0) {
                return;
            }
            String head = css.substring(i, open).trim();
            int depth = 0;
            int close = open;
            for (; close < css.length(); close++) {
                if (css.charAt(close) == '{') {
                    depth++;
                } else if (css.charAt(close) == '}' && --depth == 0) {
                    break;
                }
            }
            String body = css.substring(open + 1, Math.min(close, css.length()));
            if (head.startsWith("@media")) {
                collect(body, (media.isEmpty() ? "" : media + " && ") + head.substring(6).trim(), position);
            } else if (head.startsWith("@supports")) {
                collect(body, media, position);
            } else if (!head.startsWith("@") && !head.isEmpty()) {
                position[0]++;
                for (String one : splitTop(head)) {
                    rules.add(new Rule(one.strip().replaceAll("\\s+", " "), media, body, position[0]));
                }
            }
            i = close + 1;
        }
    }

    /**
     * Il valore che vince per {@code property} sull'ultimo elemento della catena, o null se nessuna
     * regola lo dichiara. Una proprietà lunga ({@code padding-top}) si legge anche dalla corta
     * ({@code padding}), e {@code flex-basis} da {@code flex}.
     */
    Winner winner(List<El> chain, String property, Context context) {
        return winner(chain, property, context, null);
    }

    /** Lo stesso per uno pseudo-elemento ({@code "::after"}). */
    Winner winner(List<El> chain, String property, Context context, String pseudoElement) {
        Winner best = null;
        int[] bestKey = null;
        for (Rule rule : rules) {
            String value = declared(rule.body(), property);
            if (value == null) {
                continue;
            }
            boolean important = value.endsWith("!important");
            if (important) {
                value = value.substring(0, value.length() - "!important".length()).trim();
            }
            if (!matches(rule.selector(), chain, context, pseudoElement)) {
                continue;
            }
            if (!mediaHolds(rule.media(), context, rule.selector(), chain)) {
                continue;
            }
            int[] key = {important ? 1 : 0, specificity(rule.selector()), rule.position()};
            if (bestKey == null || Arrays.compare(key, bestKey) >= 0) {
                best = new Winner(value, rule.selector(), rule.media());
                bestKey = key;
            }
        }
        return best;
    }

    /**
     * Il valore di una proprietà personalizzata, che si eredita: se l'elemento non la dichiara, quella
     * del genitore, e così via fino alla radice.
     */
    Winner inherited(List<El> chain, String property, Context context) {
        for (int end = chain.size(); end > 0; end--) {
            Winner found = winner(chain.subList(0, end), property, context);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** Un numero in punti, o null se il valore non è un numero di punti ({@code auto}, un {@code calc}). */
    static Integer px(Winner winner) {
        if (winner == null) {
            return null;
        }
        Matcher m = Pattern.compile("^(-?\\d+(?:\\.\\d+)?)px$").matcher(winner.value());
        if (m.matches()) {
            return (int) Math.round(Double.parseDouble(m.group(1)));
        }
        return "0".equals(winner.value()) ? 0 : null;
    }

    // ---------------------------------------------------------------- le dichiarazioni

    private static final List<String> SIDES = List.of("top", "right", "bottom", "left");

    /** L'ultima dichiarazione di {@code property} nel corpo, anche da una corta; null se non c'è. */
    static String declared(String body, String property) {
        String found = null;
        for (String declaration : body.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String name = declaration.substring(0, colon).trim();
            String value = declaration.substring(colon + 1).trim();
            if (name.equals(property)) {
                found = value;
                continue;
            }
            for (String box : List.of("padding", "margin")) {
                if (name.equals(box) && property.startsWith(box + "-")
                        && SIDES.contains(property.substring(box.length() + 1))) {
                    found = side(value, SIDES.indexOf(property.substring(box.length() + 1)));
                }
                // Le corte logiche (02/11, le carte sotto «In programma»): `margin-inline` da' sinistra e destra,
                // `padding-block` sopra e sotto - una o due misure, l'inizio e la fine (in una lingua da sinistra a destra).
                String side = property.startsWith(box + "-") ? property.substring(box.length() + 1) : "";
                boolean inline = name.equals(box + "-inline") && (side.equals("left") || side.equals("right"));
                boolean block = name.equals(box + "-block") && (side.equals("top") || side.equals("bottom"));
                if (inline || block) {
                    found = side(value, side.equals("left") || side.equals("top") ? 0 : 1);
                }
            }
            if (name.equals("flex") && property.equals("flex-basis")) {
                found = basis(value);
            }
            if (name.equals("flex") && (property.equals("flex-grow") || property.equals("flex-shrink"))) {
                found = growOrShrink(value, property.equals("flex-grow"));
            }
        }
        return found;
    }

    /** The sizes of a shorthand: a space inside {@code calc(4px + var(--x))} separates nothing. */
    private static String[] sizes(String value) {
        StringBuilder marked = new StringBuilder();
        int depth = 0;
        for (char c : value.toCharArray()) {
            depth += c == '(' ? 1 : c == ')' ? -1 : 0;
            marked.append(depth == 0 && Character.isWhitespace(c) ? '\n' : c);
        }
        return marked.toString().split("\n+");
    }

    private static String side(String value, int index) {
        boolean important = value.endsWith("!important");
        String[] parts = sizes(value.replace("!important", "").trim());
        String one = switch (parts.length) {
            case 1 -> parts[0];
            case 2 -> parts[index % 2];
            case 3 -> index == 3 ? parts[1] : parts[index];
            default -> parts[index];
        };
        return important ? one + " !important" : one;
    }

    /** {@code flex-grow} o {@code flex-shrink} dalla corta {@code flex}, come la scioglie il browser. */
    private static String growOrShrink(String flex, boolean grow) {
        String value = flex.replace("!important", "").trim();
        switch (value) {
            case "none":
                return "0";
            case "auto":
                return "1";
            case "initial":
                return grow ? "0" : "1";
            default:
                break;
        }
        String[] parts = value.split("\\s+");
        if (grow) {
            return parts[0].matches("-?\\d*\\.?\\d+") ? parts[0] : "1";
        }
        return parts.length > 1 && parts[1].matches("-?\\d*\\.?\\d+") ? parts[1] : "1";
    }

    private static String basis(String flex) {
        String value = flex.replace("!important", "").trim();
        if (value.equals("none") || value.equals("auto") || value.equals("initial")) {
            return "auto";
        }
        String[] parts = value.split("\\s+");
        if (parts.length == 3) {
            return parts[2];
        }
        if (parts.length == 2) {
            return parts[1].matches("-?\\d*\\.?\\d+") ? "0%" : parts[1];
        }
        return parts[0].matches("-?\\d*\\.?\\d+") ? "0%" : parts[0];
    }

    // ---------------------------------------------------------------- i @media

    private boolean mediaHolds(String media, Context context, String selector, List<El> chain) {
        if (media.isEmpty()) {
            return true;
        }
        for (String part : media.split(" && ")) {
            Boolean holds = mediaQuery(part, context);
            if (holds == null) {
                throw new AssertionError("«@media " + part + "» porta «" + selector + "», che prende "
                        + describe(chain) + ": questa prova non la sa valutare, e saltarla la renderebbe"
                        + " verde su un foglio sbagliato");
            }
            if (!holds) {
                return false;
            }
        }
        return true;
    }

    /** Vero, falso, o null per una condizione che non si sa leggere. */
    private static Boolean mediaQuery(String query, Context context) {
        for (String alternative : query.split(",")) {
            Boolean all = true;
            for (String feature : alternative.trim().split("\\s+and\\s+")) {
                Boolean one = feature(feature.trim(), context);
                if (one == null) {
                    return null;
                }
                all = all && one;
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    private static Boolean feature(String feature, Context context) {
        if (feature.equals("screen") || feature.equals("all")) {
            return true;
        }
        if (feature.equals("print")) {
            return false;
        }
        Matcher m = Pattern.compile("^\\(\\s*([\\w-]+)\\s*:\\s*([^)]+?)\\s*\\)$").matcher(feature);
        if (!m.matches()) {
            return null;
        }
        String name = m.group(1);
        String value = m.group(2);
        return switch (name) {
            case "scripting" -> value.equals("none") ? !context.script() : context.script();
            case "max-width" -> value.endsWith("px") ? context.width() <= Double.parseDouble(value.replace("px", "")) : null;
            case "min-width" -> value.endsWith("px") ? context.width() >= Double.parseDouble(value.replace("px", "")) : null;
            case "max-height" -> value.endsWith("px") ? PHONE_HEIGHT <= Double.parseDouble(value.replace("px", "")) : null;
            case "min-height" -> value.endsWith("px") ? PHONE_HEIGHT >= Double.parseDouble(value.replace("px", "")) : null;
            case "hover" -> value.equals("none");
            case "pointer" -> value.equals("coarse");
            case "any-hover" -> value.equals("none");
            case "prefers-reduced-motion" -> value.equals("no-preference");
            case "prefers-color-scheme" -> value.equals("dark");
            case "display-mode" -> value.equals("browser");
            default -> null;
        };
    }

    // ---------------------------------------------------------------- i selettori

    private static final Pattern COMBINATOR = Pattern.compile("\\s*([>+~])\\s*|\\s+");

    private boolean matches(String selector, List<El> chain, Context context, String pseudoElement) {
        List<String> compounds = new ArrayList<>();
        List<Character> combinators = new ArrayList<>();
        split(selector, compounds, combinators);
        El subject = chain.get(chain.size() - 1);
        String last = compounds.get(compounds.size() - 1);
        boolean aboutUs = namesAny(last, subject);
        if (combinators.contains('+') || combinators.contains('~')) {
            if (aboutUs) {
                throw new AssertionError("«" + selector + "» ha un fratello e prende " + describe(chain)
                        + ": questa prova non lo sa valutare");
            }
            return false;
        }
        String wantedPseudo = null;
        Matcher pe = Pattern.compile("(?:::([\\w-]+)|:(before|after|first-letter|first-line))$").matcher(last);
        if (pe.find()) {
            wantedPseudo = "::" + (pe.group(1) != null ? pe.group(1) : pe.group(2));
            last = last.substring(0, pe.start());
            compounds.set(compounds.size() - 1, last);
        }
        if (!java.util.Objects.equals(wantedPseudo, pseudoElement)) {
            return false;
        }
        return matchFrom(compounds, combinators, compounds.size() - 1, chain, chain.size() - 1, context, selector);
    }

    private boolean matchFrom(List<String> compounds, List<Character> combinators, int ci, List<El> chain,
            int ei, Context context, String selector) {
        if (!compound(compounds.get(ci), chain, ei, context, selector)) {
            return false;
        }
        if (ci == 0) {
            return true;
        }
        char combinator = combinators.get(ci - 1);
        if (combinator == '>') {
            return ei > 0 && matchFrom(compounds, combinators, ci - 1, chain, ei - 1, context, selector);
        }
        for (int up = ei - 1; up >= 0; up--) {
            if (matchFrom(compounds, combinators, ci - 1, chain, up, context, selector)) {
                return true;
            }
        }
        return false;
    }

    private boolean compound(String compound, List<El> chain, int index, Context context, String selector) {
        El el = chain.get(index);
        Matcher m = Pattern.compile("^(\\*|[a-zA-Z][\\w-]*)?(.*)$").matcher(compound);
        if (!m.matches()) {
            return false;
        }
        String tag = m.group(1);
        if (tag != null && !tag.equals("*") && !tag.equalsIgnoreCase(el.tag())) {
            return false;
        }
        for (String piece : pieces(m.group(2))) {
            if (piece.startsWith(".")) {
                if (!el.classes().contains(piece.substring(1))) {
                    return false;
                }
            } else if (piece.startsWith("#")) {
                if (!piece.substring(1).equals(el.id())) {
                    return false;
                }
            } else if (piece.startsWith("[")) {
                Matcher attr = Pattern.compile("^\\[\\s*([\\w-]+)\\s*(?:([~|^$*]?=)\\s*\"?([^\"\\]]*)\"?)?\\s*\\]$").matcher(piece);
                if (!attr.matches()) {
                    return unknown(piece, compound, chain, index, selector);
                }
                boolean has = attr.group(1).equals("class") ? !el.classes().isEmpty()
                        : el.attributes().contains(attr.group(1));
                if (!has) {
                    return false;
                }
                if ("=".equals(attr.group(2))) {
                    // Un valore esatto si confronta con quello che l'elemento porta (html[data-style=galassia]); senza un
                    // valore dichiarato nella catena, l'elemento non dice quale ha, e la prova non lo indovina.
                    boolean anyValue = el.attributes().stream().anyMatch(one -> one.startsWith(attr.group(1) + "="));
                    if (!anyValue) {
                        return unknown(piece, compound, chain, index, selector);
                    }
                    if (!el.attributes().contains(attr.group(1) + "=" + attr.group(3))) {
                        return false;
                    }
                } else if (attr.group(2) != null) {
                    // Gli altri operatori (~=, ^=, ...): questa classe non li valuta.
                    return unknown(piece, compound, chain, index, selector);
                }
            } else if (piece.equals(":hover")) {
                if (!context.hover()) {
                    return false;
                }
            } else if (piece.equals(":first-child")) {
                if (!el.first()) {
                    return false;
                }
            } else if (piece.equals(":last-child")) {
                if (!el.last()) {
                    return false;
                }
            } else if (piece.equals(":only-child")) {
                if (!(el.first() && el.last())) {
                    return false;
                }
            } else if (piece.equals(":root")) {
                if (index != 0) {
                    return false;
                }
            } else if (piece.startsWith(":not(") && piece.endsWith(")")) {
                String inner = piece.substring(5, piece.length() - 1);
                if (inner.contains(",") || COMBINATOR.matcher(inner.trim()).find()) {
                    return unknown(piece, compound, chain, index, selector);
                }
                if (compound(inner.trim(), chain, index, context, selector)) {
                    return false;
                }
            } else if (piece.startsWith(":is(") && piece.endsWith(")")) {
                // Una delle alternative, ognuna un selettore semplice (04/12, gli elenchi della creazione:
                // «:is([data-plan-create-block-list], [data-plan-create-exercise-list]) > details»). Con una combinazione
                // dentro non si sa valutare.
                boolean any = false;
                for (String alternative : piece.substring(4, piece.length() - 1).split(",")) {
                    if (COMBINATOR.matcher(alternative.trim()).find()) {
                        return unknown(piece, compound, chain, index, selector);
                    }
                    if (compound(alternative.trim(), chain, index, context, selector)) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    return false;
                }
            } else if (piece.equals(":disabled")) {
                // Un controllo spento lo dice l'attributo: «button.btn[disabled]» (06/10, «Avanti» spento e rosa).
                if (!el.attributes().contains("disabled")) {
                    return false;
                }
            } else if (piece.equals(":modal")) {
                // Un foglio aperto con showModal (07/11, «Riorganizza» a schermo intero): nella catena lo dice «[modal]»,
                // come lo spento lo dice «[disabled]». Senza, il foglio è a riposo e la regola non vale.
                if (!el.attributes().contains("modal")) {
                    return false;
                }
            } else if (piece.matches(":(active|focus|focus-visible|focus-within|visited|checked|"
                    + "placeholder-shown|invalid|target|open|popover-open|empty|user-invalid)")) {
                return false;
            } else if (piece.equals(":link") || piece.equals(":any-link")) {
                if (!el.tag().equals("a")) {
                    return false;
                }
            } else {
                return unknown(piece, compound, chain, index, selector);
            }
        }
        return true;
    }

    /** Un pezzo che non si sa valutare: falso se non parla dell'elemento, un errore se sì. */
    private boolean unknown(String piece, String compound, List<El> chain, int index, String selector) {
        if (namesAny(compound, chain.get(index))) {
            throw new AssertionError("«" + selector + "» porta «" + piece + "» su " + describe(chain)
                    + ": questa prova non lo sa valutare, e saltarlo la renderebbe verde su un foglio sbagliato");
        }
        return false;
    }

    private static boolean namesAny(String compound, El el) {
        if (el.id() != null && Pattern.compile("#" + Pattern.quote(el.id()) + "(?![\\w-])").matcher(compound).find()) {
            return true;
        }
        for (String cls : el.classes()) {
            if (Pattern.compile("\\." + Pattern.quote(cls) + "(?![\\w-])").matcher(compound).find()) {
                return true;
            }
        }
        return false;
    }

    private static List<String> pieces(String rest) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < rest.length()) {
            char c = rest.charAt(i);
            int j = i + 1;
            if (c == '[') {
                j = rest.indexOf(']', i) + 1;
            } else if (c == ':') {
                while (j < rest.length() && (Character.isLetterOrDigit(rest.charAt(j)) || rest.charAt(j) == '-')) {
                    j++;
                }
                if (j < rest.length() && rest.charAt(j) == '(') {
                    int depth = 0;
                    for (; j < rest.length(); j++) {
                        if (rest.charAt(j) == '(') {
                            depth++;
                        } else if (rest.charAt(j) == ')' && --depth == 0) {
                            j++;
                            break;
                        }
                    }
                }
            } else {
                while (j < rest.length() && "[.:#".indexOf(rest.charAt(j)) < 0) {
                    j++;
                }
            }
            out.add(rest.substring(i, j));
            i = j;
        }
        return out;
    }

    /** I pezzi di un selettore e i combinatori fra loro, senza spezzare dentro alle parentesi. */
    private static void split(String selector, List<String> compounds, List<Character> combinators) {
        StringBuilder current = new StringBuilder();
        int depth = 0;
        Character pending = null;
        for (int i = 0; i < selector.length(); i++) {
            char c = selector.charAt(i);
            if (c == '(' || c == '[') {
                depth++;
            } else if (c == ')' || c == ']') {
                depth--;
            }
            if (depth == 0 && (c == ' ' || c == '>' || c == '+' || c == '~')) {
                if (current.length() > 0) {
                    compounds.add(current.toString());
                    current.setLength(0);
                    pending = ' ';
                }
                if (c != ' ') {
                    pending = c;
                }
                continue;
            }
            if (pending != null && current.length() == 0 && !compounds.isEmpty()) {
                combinators.add(pending);
                pending = null;
            }
            current.append(c);
        }
        if (current.length() > 0) {
            compounds.add(current.toString());
        }
    }

    /** I selettori di una regola, separati dalle virgole fuori dalle parentesi. */
    private static List<String> splitTop(String head) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < head.length(); i++) {
            char c = head.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(head.substring(start, i));
                start = i + 1;
            }
        }
        out.add(head.substring(start));
        return out;
    }

    /**
     * Id, poi classi, attributi e pseudo-classi, poi elementi e pseudo-elementi. {@code :not()}, {@code :is()} e
     * {@code :has()} pesano quanto il più pesante dei loro argomenti, {@code :where()} niente: come il browser.
     * Fino al 27/09 {@code :has(input:checked)} contava una classe sola, e una regola con {@code :has()} che
     * batteva il «3» scelto del check-up sembrava più debole di lui (verifica delle prove, V21).
     */
    static int specificity(String selector) {
        String s = selector;
        int ids = 0;
        int classes = 0;
        int elements = 0;
        Matcher not = Pattern.compile(":(not|is|has|where)\\(([^()]*)\\)").matcher(s);
        StringBuilder rest = new StringBuilder();
        int last = 0;
        while (not.find()) {
            int inner = 0;
            if (!"where".equals(not.group(1))) {
                for (String argument : not.group(2).split(",")) {
                    inner = Math.max(inner, specificity(argument.strip()));
                }
            }
            ids += inner / 10000;
            classes += inner % 10000 / 100;
            elements += inner % 100;
            rest.append(s, last, not.start()).append(' ');
            last = not.end();
        }
        rest.append(s.substring(last));
        s = rest.toString();
        ids += count(s, "#[\\w-]+");
        s = s.replaceAll("#[\\w-]+", " ");
        elements += count(s, "::[\\w-]+");
        s = s.replaceAll("::[\\w-]+", " ");
        classes += count(s, "\\.[\\w-]+|\\[[^\\]]*\\]|:[\\w-]+(?:\\([^)]*\\))?");
        s = s.replaceAll("\\.[\\w-]+|\\[[^\\]]*\\]|:[\\w-]+(?:\\([^)]*\\))?", " ");
        elements += count(s, "(?<![\\w-])[a-zA-Z][\\w-]*");
        return ids * 10000 + classes * 100 + elements;
    }

    private static int count(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    private static String describe(List<El> chain) {
        StringBuilder out = new StringBuilder();
        for (El el : chain) {
            out.append(out.length() == 0 ? "" : " > ").append(el.tag());
            el.classes().forEach(c -> out.append('.').append(c));
        }
        return out.toString();
    }

    /** Una catena scritta come in un selettore, dall'alto: {@code "ul.record-list", "li.record-tile"}. */
    static List<El> chain(String... specs) {
        List<El> out = new ArrayList<>();
        for (String spec : specs) {
            out.add(El.of(spec));
        }
        return out;
    }

    /** La stessa catena, con l'ultimo elemento al suo posto fra i fratelli. */
    static List<El> placed(List<El> chain, boolean first, boolean last) {
        List<El> out = new ArrayList<>(chain);
        out.set(out.size() - 1, out.get(out.size() - 1).at(first, last));
        return out;
    }

    /** La guardia prova se stessa: un foglio piccolo, con le forme che promette di valutare. */
    static void selfCheck() {
        Cascade sheet = ofText(String.join("\n",
                ".a .b { width: 30px }",
                ".a > .b { width: 40px }",
                "div.b { width: 50px }",
                ".x.b:not(.c) { padding: 1px 2px 3px }",
                "@media (scripting: none) { .a .b { width: 60px } }",
                "@media (max-width: 380px) { .b { height: 9px } }",
                ".b { flex: 0 0 88px }"));
        List<El> b = chain("div.a", "div.b");
        assertThat(sheet.winner(b, "width", Context.PHONE).value()).as("0-2-0 batte 0-1-1").isEqualTo("40px");
        assertThat(sheet.winner(b, "width", Context.PHONE_WITHOUT_SCRIPT).value()).as("il @media dopo").isEqualTo("60px");
        assertThat(sheet.winner(chain("section.y", "div.b"), "width", Context.PHONE).value()).isEqualTo("50px");
        assertThat(sheet.winner(chain("section.a", "p.b"), "width", Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("60px");
        assertThat(sheet.winner(chain("section.a", "p.b"), "width", Context.PHONE).value()).isEqualTo("40px");
        assertThat(sheet.winner(chain("section.a", "i", "p.b"), "width", Context.PHONE).value()).isEqualTo("30px");
        assertThat(sheet.winner(chain("p.x.b"), "padding-left", Context.PHONE).value()).isEqualTo("2px");
        assertThat(sheet.winner(chain("p.x.b"), "padding-bottom", Context.PHONE).value()).isEqualTo("3px");
        assertThat(sheet.winner(chain("p.x.b.c"), "padding-left", Context.PHONE)).isNull();
        assertThat(sheet.winner(chain("p.b"), "height", Context.PHONE).value()).isEqualTo("9px");
        assertThat(sheet.winner(chain("p.b"), "height", new Context(400, true, false))).isNull();
        assertThat(sheet.winner(chain("p.b"), "flex-basis", Context.PHONE).value()).isEqualTo("88px");
        Cascade sum = ofText(".b { margin: calc(-4px - var(--up)) calc(1px + (2px * 3)) 5px }");
        assertThat(sum.winner(chain("p.b"), "margin-top", Context.PHONE).value()).as("calc, sopra").isEqualTo("calc(-4px - var(--up))");
        assertThat(sum.winner(chain("p.b"), "margin-left", Context.PHONE).value()).as("calc, di lato").isEqualTo("calc(1px + (2px * 3))");
        assertThat(sum.winner(chain("p.b"), "margin-bottom", Context.PHONE).value()).as("calc, sotto").isEqualTo("5px");
        Cascade either = ofText(":is([data-x], .y) > .b { width: 7px }");
        assertThat(either.winner(chain("div[data-x]", "p.b"), "width", Context.PHONE).value()).as(":is, la prima").isEqualTo("7px");
        assertThat(either.winner(chain("div.y", "p.b"), "width", Context.PHONE).value()).as(":is, la seconda").isEqualTo("7px");
        assertThat(either.winner(chain("div.z", "p.b"), "width", Context.PHONE)).as(":is, nessuna").isNull();
        Cascade styled = ofText(":root[data-style=\"galassia\"] .b { color: #fff }");
        assertThat(styled.winner(chain("html[data-style=galassia]", "p.b"), "color", Context.PHONE).value())
                .as("il valore dell'attributo combacia").isEqualTo("#fff");
        assertThat(styled.winner(chain("html[data-style=bento]", "p.b"), "color", Context.PHONE))
                .as("un altro valore no").isNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> ofText("html[data-style=\"galassia\"].b { color: #fff }")
                        .winner(chain("html.b[data-style]"), "color", Context.PHONE))
                .as("un valore che la catena non dice non si indovina").isInstanceOf(AssertionError.class);
        Cascade sibling = ofText(".a + .b { width: 1px }");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> sibling.winner(chain("p.a", "p.b"), "width", Context.PHONE))
                .as("un fratello che prende l'elemento non si salta").isInstanceOf(AssertionError.class);
        Cascade has = ofText(".b:has(.c) { width: 1px }");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> has.winner(chain("p.b"), "width", Context.PHONE))
                .as(":has() che prende l'elemento non si salta").isInstanceOf(AssertionError.class);
    }
}
