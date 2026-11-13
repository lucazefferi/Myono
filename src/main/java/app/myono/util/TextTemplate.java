package app.myono.util;

/**
 * Un testo con i suoi segnaposti, {@code %s} e {@code %d}, in ordine o numerati ({@code %2$s}): lo stesso risultato di
 * {@code String.format(Locale.ROOT, ...)} per queste forme, e niente altro (13/11).
 *
 * <p>Perché non {@code String.format}: i prompt e le due query costruite sono text block, con l'a capo {@code \n} dentro,
 * e SpotBugs (VA_FORMAT_STRING_USES_NEWLINE) chiede {@code %n}, l'a capo del sistema. Qui l'a capo giusto è {@code \n} su
 * ogni sistema: è quello che il modello legge e da cui nasce l'impronta dei prompt, e una query non cambia con il
 * computer. Un segnaposto che non è {@code %s}, {@code %d} o {@code %%} è un errore, come un valore che manca;
 * i valori in più si ignorano, come fa {@code String.format}. {@code ATemplateFillsLikeFormatTest} tiene il confronto.
 */
public final class TextTemplate {

    private TextTemplate() {
    }

    /**
     * Il testo con ogni {@code %s} e {@code %d} sostituito dal valore successivo, ogni {@code %N$s} e {@code %N$d} dal
     * valore N, e {@code %%} da {@code %}. Come in {@code String.format}, i numerati non spostano quelli in ordine.
     */
    public static String fill(String template, Object... values) {
        StringBuilder out = new StringBuilder(template.length() + 64);
        int next = 0;
        int from = 0;
        int at = template.indexOf('%');
        while (at >= 0) {
            if (at + 1 >= template.length()) {
                throw new IllegalArgumentException("a % at the end of the template");
            }
            out.append(template, from, at);
            int kindAt = at + 1;
            int position = -1;
            int digits = kindAt;
            while (digits < template.length() && template.charAt(digits) >= '0' && template.charAt(digits) <= '9') {
                digits++;
            }
            if (digits > kindAt && digits < template.length() && template.charAt(digits) == '$') {
                position = Integer.parseInt(template.substring(kindAt, digits)) - 1;
                if (position < 0) {
                    throw new IllegalArgumentException("placeholders are numbered from 1");
                }
                kindAt = digits + 1;
                if (kindAt >= template.length()) {
                    throw new IllegalArgumentException("a numbered placeholder at the end of the template");
                }
            }
            char kind = template.charAt(kindAt);
            if (kind == '%' && position < 0) {
                out.append('%');
            } else if (kind == 's' || kind == 'd') {
                int index = position >= 0 ? position : next;
                if (index < 0 || index >= values.length) {
                    throw new IllegalArgumentException("no value for placeholder " + (index + 1));
                }
                Object value = values[index];
                if (position < 0) {
                    next++;
                }
                if (kind == 'd' && value != null && !(value instanceof Integer || value instanceof Long
                        || value instanceof Short || value instanceof Byte || value instanceof java.math.BigInteger)) {
                    throw new IllegalArgumentException("%d needs a whole number, not " + value.getClass().getSimpleName());
                }
                out.append(value);
            } else {
                throw new IllegalArgumentException("unsupported placeholder %" + kind);
            }
            from = kindAt + 1;
            at = template.indexOf('%', from);
        }
        out.append(template, from, template.length());
        return out.toString();
    }
}
