package app.myono.service;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.myono.model.SupportedLanguage;

/**
 * Un giorno detto come lo dice l'atleta, e mai come un numero (Luca, 28/10, con la carta «Hybrx dice» che scriveva «il
 * trail del 26/10 e la Spinta del 27/10»: <i>«Basta menzionare le date numeriche, deve dire martedì mercoledì giovedì ecc
 * e se si riferisce a giorni della sett prima o dopo deve dire esempio martedì scorso, giovedì prossimo, per le date più
 * lontane esempio mercoledì 12 dicembre ecc»</i>).
 *
 * <p>Le parole le sceglie Java, non il modello: oggi, ieri, domani; il giorno della settimana per questa settimana
 * («giovedì»); «scorso» e «prossimo» per la settimana prima e quella dopo; per gli altri giorni il giorno della
 * settimana con il giorno e il mese in lettere («mercoledì 12 dicembre»), e l'anno solo oltre sei mesi. La settimana va
 * dal lunedì alla domenica, come quella della home.
 *
 * <p>Due usi, una regola: il prompt dà al modello le parole dei giorni da copiare ({@link TrainingWeekPosition}), e il
 * server riscrive le date in numeri rimaste in una risposta ({@link #inWords}), su ogni superficie che scrive per
 * l'atleta: una regola scritta solo nel prompt è una regola che il modello a volte salta.
 */
public final class DaysInWords {

    /** Oltre questi giorni da oggi la data dice anche l'anno: «mercoledì 12 dicembre» è ambiguo solo lontano. */
    static final int YEAR_AFTER_DAYS = 183;

    private DaysInWords() {
    }

    /**
     * Il giorno nelle parole dell'atleta, rispetto a oggi: «oggi», «ieri», «domani», «giovedì», «martedì scorso»,
     * «domenica prossima», «mercoledì 12 dicembre».
     */
    public static String phrase(LocalDate day, LocalDate today, SupportedLanguage language) {
        boolean italian = language != SupportedLanguage.ENGLISH;
        long days = ChronoUnit.DAYS.between(today, day);
        if (days == 0) {
            return italian ? "oggi" : "today";
        }
        if (days == -1) {
            return italian ? "ieri" : "yesterday";
        }
        if (days == 1) {
            return italian ? "domani" : "tomorrow";
        }
        Locale locale = italian ? Locale.ITALIAN : Locale.ENGLISH;
        String weekday = day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        long weeks = Math.floorDiv(ChronoUnit.DAYS.between(monday, day), 7);
        boolean sunday = day.getDayOfWeek() == DayOfWeek.SUNDAY;
        if (weeks == 0) {
            return weekday;
        }
        if (weeks == -1) {
            return italian ? weekday + (sunday ? " scorsa" : " scorso") : "last " + weekday;
        }
        if (weeks == 1) {
            return italian ? weekday + (sunday ? " prossima" : " prossimo") : "next " + weekday;
        }
        String month = day.getMonth().getDisplayName(TextStyle.FULL, locale);
        String far = weekday + " " + day.getDayOfMonth() + " " + month;
        return Math.abs(days) > YEAR_AFTER_DAYS ? far + " " + day.getYear() : far;
    }

    /**
     * Una data in numeri, con quello che le sta davanti: una preposizione («del», «dal», «al», «entro il», «fino al»,
     * «il») o il giorno della settimana che la regola di prima chiedeva accanto («giovedì 29/10», «giovedì (29/10)»).
     * Senza nessuno dei due un «8/10» o un «10/12» sono un voto o un intervallo di ripetizioni, e restano come sono; una
     * data scritta per intero (2026-10-26) e' sempre una data.
     */
    private static final Pattern ITALIAN_DATE = Pattern.compile(
            "(?<prefix>\\b(?:a partire dal|fino al|entro il|del|dal|al|nel|il)\\s+)?"
                    + "(?<weekday>\\b(?:luned[iì]|marted[iì]|mercoled[iì]|gioved[iì]|venerd[iì]|sabato|domenica)\\s*(?<open>\\(\\s*)?)?"
                    + "(?<date>\\b\\d{1,2}/\\d{2}(?:/\\d{2,4})?\\b|\\b\\d{4}-\\d{2}-\\d{2}\\b)(?<close>\\s*\\))?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private static final Pattern ENGLISH_DATE = Pattern.compile(
            "(?<prefix>\\b(?:on|by|from|until|since|the)\\s+)?"
                    + "(?<weekday>\\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\s*(?<open>\\(\\s*)?)?"
                    + "(?<date>\\b\\d{1,2}/\\d{2}(?:/\\d{2,4})?\\b|\\b\\d{4}-\\d{2}-\\d{2}\\b)(?<close>\\s*\\))?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    /**
     * Le date in numeri di una risposta, riscritte nelle parole dei giorni: «il trail del 26/10» il mercoledi' 28 diventa
     * «il trail di lunedì». La preposizione articolata perde l'articolo («del» diventa «di», «dal» «da», «al» «a»): un giorno
     * della settimana con l'articolo vuol dire «ogni lunedì». Una data che non esiste («28/28 serie») resta com'e'.
     *
     * @param text  la risposta del modello, in markdown
     * @param today il giorno dell'atleta in cui la risposta e' scritta: «ieri» e' rispetto a questo
     */
    public static String inWords(String text, LocalDate today, SupportedLanguage language) {
        if (text == null || text.isEmpty() || today == null) {
            return text;
        }
        boolean italian = language != SupportedLanguage.ENGLISH;
        Matcher found = (italian ? ITALIAN_DATE : ENGLISH_DATE).matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        while (found.find()) {
            String written = found.group("date");
            boolean full = written.contains("-");
            String prefix = found.group("prefix");
            String weekday = found.group("weekday");
            // Senza contesto un «10/12» e' un intervallo di ripetizioni; una parentesi aperta senza chiusa non si tocca.
            LocalDate day = (!full && prefix == null && weekday == null)
                    || (found.group("open") != null && found.group("close") == null)
                    ? null : dateOf(written, today);
            if (day == null) {
                found.appendReplacement(out, Matcher.quoteReplacement(found.group()));
                continue;
            }
            String words = phrase(day, today, language);
            String before = prefix == null ? "" : prefixFor(prefix.strip().toLowerCase(Locale.ROOT), words, italian);
            String replacement = before + words;
            // Una chiusa che la parentesi non aveva aperto resta: «(entro il 29/10)» chiude la sua frase.
            if (found.group("close") != null && found.group("open") == null) {
                replacement += found.group("close");
            }
            if (Character.isUpperCase(found.group().charAt(0))) {
                replacement = Character.toUpperCase(replacement.charAt(0)) + replacement.substring(1);
            }
            found.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        found.appendTail(out);
        return italian ? withoutTheArticle(out.toString()) : out.toString();
    }

    /**
     * L'articolo che il modello mette davanti a un giorno copiato dal prompt (06/11, Luca sulla chat: «già segnato per il
     * domenica», «un secondo test massimale il domani» - «deve parlare la lingua selezionata correttamente»). «Il domenica»
     * non e' italiano («domenica» e' femminile, e «la domenica» vuol dire ogni domenica, e resta), e «il domani» davanti a un
     * giorno e' il giorno, non il futuro. Le preposizioni articolate perdono l'articolo come nella riscrittura delle date;
     * «al domani» resta («pensa al domani»), e il lunedi' con l'articolo pure: vuol dire ogni lunedi'.
     */
    private static final Pattern ARTICLE_BEFORE_A_DAY = Pattern.compile(
            "\\b(?<prefix>il|del|dal|al)\\s+(?<day>domenica|oggi|ieri|domani)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    static String withoutTheArticle(String text) {
        Matcher found = ARTICLE_BEFORE_A_DAY.matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        while (found.find()) {
            String prefix = found.group("prefix").toLowerCase(Locale.ROOT);
            String day = found.group("day");
            boolean sunday = day.equalsIgnoreCase("domenica");
            if (prefix.equals("al") && !sunday) {
                found.appendReplacement(out, Matcher.quoteReplacement(found.group()));
                continue;
            }
            String replacement = switch (prefix) {
                case "del" -> "di ";
                case "dal" -> "da ";
                case "al" -> "a ";
                default -> "";
            } + day.toLowerCase(Locale.ITALIAN);
            if (Character.isUpperCase(found.group().charAt(0))) {
                replacement = Character.toUpperCase(replacement.charAt(0)) + replacement.substring(1);
            }
            found.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        found.appendTail(out);
        return out.toString();
    }

    /** Quello che resta davanti al giorno: la preposizione senza l'articolo, o niente. */
    private static String prefixFor(String prefix, String words, boolean italian) {
        if (!italian) {
            boolean relative = words.equals("today") || words.equals("yesterday") || words.equals("tomorrow");
            return switch (prefix) {
                case "the" -> "";
                case "on" -> relative ? "" : "on ";
                default -> prefix + " ";
            };
        }
        return switch (prefix) {
            case "del" -> "di ";
            case "dal" -> "da ";
            case "al" -> "a ";
            case "fino al" -> "fino a ";
            case "entro il" -> "entro ";
            case "a partire dal" -> "a partire da ";
            default -> "";
        };
    }

    /**
     * La data scritta, o null quando non e' una data. Senza l'anno, quello che la mette piu' vicina a oggi: il «02/01»
     * scritto a fine dicembre e' il gennaio dopo.
     */
    static LocalDate dateOf(String written, LocalDate today) {
        try {
            if (written.contains("-")) {
                return LocalDate.parse(written);
            }
            String[] parts = written.split("/");
            int dayOfMonth = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            if (parts.length == 3) {
                int year = Integer.parseInt(parts[2]);
                return LocalDate.of(year < 100 ? 2000 + year : year, month, dayOfMonth);
            }
            LocalDate best = null;
            for (int year = today.getYear() - 1; year <= today.getYear() + 1; year++) {
                try {
                    LocalDate candidate = LocalDate.of(year, month, dayOfMonth);
                    if (best == null || Math.abs(ChronoUnit.DAYS.between(today, candidate))
                            < Math.abs(ChronoUnit.DAYS.between(today, best))) {
                        best = candidate;
                    }
                } catch (DateTimeException notThatYear) {
                    // Il 29 febbraio di un anno che non lo ha: si prova l'anno accanto.
                }
            }
            return best;
        } catch (DateTimeException | NumberFormatException notADate) {
            return null;
        }
    }
}
