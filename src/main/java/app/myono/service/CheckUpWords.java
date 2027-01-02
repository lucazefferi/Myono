package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.myono.model.BodyArea;

/**
 * Le parole di «Come stai oggi?», in cima al check-up (03/11), lette da Java in elenchi chiusi: un dolore, un cambio di
 * programma, o nient'altro che parole da tenere.
 *
 * <p>Luca, 03/11: <i>«se utente segnala dolori apre form per inserire livello dolore specifico, sempre senza chiudere
 * il check-up, se segnala cambio di programmi o di non potersi allenare gli mettiamo link diretto a riorganizza
 * settimana»</i>. Le tre cose si decidono con parole, non con un salto di significato: la zona dalle parole chiuse di
 * {@link BodyArea} (le stesse degli infortuni scritti per nome), il lato da {@link BodyArea.Side#namedIn}, il dolore e
 * il cambio di programma da due elenchi qui sotto, il giorno da «oggi», «domani» e dai nomi dei giorni. Quindi niente
 * modello (src/main/java/app/myono/service/CLAUDE.md, «Prima Java, poi il modello»): una frase che nessun elenco riconosce non si indovina, si
 * tiene con il check-up come le «Tue considerazioni» di prima, e la lettura delle note la legge come sempre.
 *
 * <p>Una parola che manca qui non rompe niente: la frase diventa parole tenute, e l'atleta il dolore lo segna lo stesso
 * da «Dolori e infortuni» o in chat. Una parola in più invece mostra una scala o un collegamento che non servivano, e
 * l'atleta li lascia stare. Per questo gli elenchi sono stretti.
 */
public final class CheckUpWords {

    private CheckUpWords() {
    }

    /** Al più tante zone per frase: «schiena» ne nomina due, e una frase con cinque zone è un elenco, non un dolore. */
    static final int MOST_ZONES = 3;

    /**
     * Le parole del dolore. «male» solo dopo «fa», «ho» o «sento» (con un «molto» o «un po'» in mezzo): «ho dormito male» è
     * il sonno, non un dolore.
     */
    private static final Pattern PAIN = Pattern.compile("\\b(?:dolor[ei]|dolorant[ei]|indolenzit[oaie]|fastidi[o]?"
            + "|duol[ei]|infiammat[oaie]|infiammazione|contrattur[ae]|stirament[oi]|strappo|tendinit[ei]"
            + "|distorsion[ei]|fitt[ae]|pain(?:ful)?|hurts?|hurting|sore(?:ness)?|aches?|aching|injur(?:y|ed)"
            + "|strain(?:ed)?|sprain(?:ed)?)\\b"
            + "|\\b(?:fa|fanno|faceva|facevano|ho|sento|sente)(?:\\s+(?:molto|tanto|parecchio|un\\s+po'?|un\\s+poco|piu"
            + "|ancora|sempre|di\\s+nuovo))*\\s+male\\b");

    /** Gonfio vale dolore solo con una zona: «mi sento gonfio» senza zona è la pancia, non un ginocchio. */
    private static final Pattern SWOLLEN = Pattern.compile("\\b(?:gonfi[oaie]|swollen|swelling)\\b");

    /** Le parole che negano un dolore subito prima: «nessun dolore», «non mi fa più male», «no pain». */
    private static final Pattern NEGATION = Pattern.compile("\\b(?:non|niente|nessun[oa]?|senza|zero|no|not|never)\\b");

    /**
     * Le parole di un cambio di programma. «non posso» e «non riesco» solo verso l'allenarsi o a fine frase: «non riesco
     * a piegare il ginocchio» è un dolore, non un giorno da spostare.
     */
    private static final Pattern PLANS = Pattern.compile("\\bnon\\s+(?:posso|riesco|riusciro|potro|ce\\s+la\\s+faccio)"
            + "(?:\\s+(?:oggi|domani|stasera|stamattina|dopodomani))?(?:\\s*(?:[,.;:!?]|$)|\\s+(?:a\\s+|ad\\s+)?"
            + "(?:allenar\\w*|venire|fare\\s+(?:la|il|l')|correre|nuotare|andare|esserci|farcela))"
            + "|\\bnon\\s+mi\\s+(?:alleno|allenero)\\b"
            + "|\\b(?:impegn[oi]|impegnat[oaie]|salt(?:o|a|are|ero|iamo)|spost(?:a|are|o|iamo|ate)"
            + "|rimand(?:a|are|o)|niente\\s+(?:allenamento|palestra|corsa)|viaggio|trasferta"
            + "|can'?t\\s+(?:train|make\\s+it|run|go)|cannot\\s+train|busy|skip|reschedule|move\\s+(?:my|the)"
            + "|no\\s+training|day\\s+off)\\b");

    /**
     * The words of a fever (02/01, Davide: «Ho scritto che ho la febbre [...] venga considerato abbassando la condizione»).
     * «influenza» only as an illness: «la musica influenza il mio umore» is a verb.
     */
    private static final Pattern FEVER = Pattern.compile("\\b(?:febbre|febbricola|febbricitante|febbrone|influenzat[oa]"
            + "|(?<=l['’]|ho |con )influenza|fever|feverish|(?<=the |have |got )flu)\\b");

    /** What, right before the word, says there is no fever, that it is over, or that somebody else has it. */
    private static final Pattern NO_FEVER_BEFORE = Pattern.compile("(?:\\b(?:senza|niente|nessuna|zero|no|not|without|no more"
            + "|non (?:ho|c['’]e|avevo|sono|sto)(?: piu| mai| avuto| ancora)*|non (?:credo|penso|mi sembra)(?: proprio)?(?: di)?(?: avere| che sia)?"
            + "|(?:don['’]?t|do not) have|avevo|aveva|ho avuto|ha avuto|had|passat[ao]|(?<!mi )ha|hanno|has))"
            + "\\s*(?:piu |anche |un po['’]? di |la |l['’]|a |any |the )*$");

    /** What, right after it, says it is over. */
    private static final Pattern FEVER_OVER = Pattern.compile("^\\s*(?:mi |m['’]|(?:se )?(?:n['’])?)?(?:e |is )?(?:gia |ormai )?"
            + "(?:passata|andata|sparita|finita|gone|over)\\b");

    /** I giorni nominati: oggi, domani, dopodomani, e i sette per nome, in italiano e in inglese. */
    private static final Pattern DAYS = Pattern.compile("\\b(?:oggi|stasera|stamattina|today|tonight|dopodomani|domani"
            + "|tomorrow|lunedi|martedi|mercoledi|giovedi|venerdi|sabato|domenica|monday|tuesday|wednesday|thursday"
            + "|friday|saturday|sunday)\\b");

    private static final Map<String, DayOfWeek> WEEKDAYS = Map.ofEntries(
            Map.entry("lunedi", DayOfWeek.MONDAY), Map.entry("monday", DayOfWeek.MONDAY),
            Map.entry("martedi", DayOfWeek.TUESDAY), Map.entry("tuesday", DayOfWeek.TUESDAY),
            Map.entry("mercoledi", DayOfWeek.WEDNESDAY), Map.entry("wednesday", DayOfWeek.WEDNESDAY),
            Map.entry("giovedi", DayOfWeek.THURSDAY), Map.entry("thursday", DayOfWeek.THURSDAY),
            Map.entry("venerdi", DayOfWeek.FRIDAY), Map.entry("friday", DayOfWeek.FRIDAY),
            Map.entry("sabato", DayOfWeek.SATURDAY), Map.entry("saturday", DayOfWeek.SATURDAY),
            Map.entry("domenica", DayOfWeek.SUNDAY), Map.entry("sunday", DayOfWeek.SUNDAY));

    /**
     * Cosa dice una frase.
     *
     * @param zones dove fa male (al più {@link #MOST_ZONES}), vuoto se non è un dolore o la zona non c'è
     * @param side  il lato, uno per la frase
     * @param pain  un dolore detto, con o senza zona
     * @param plans un cambio di programma: non può allenarsi, salta, sposta
     * @param day   il giorno nominato, il primo della frase, o null
     */
    public record Read(Set<BodyArea> zones, BodyArea.Side side, boolean pain, boolean plans, LocalDate day) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Read {
            zones = zones == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(zones));
        }

        /** Un dolore senza una zona che l'elenco conosca: si chiede dove. */
        public boolean painWithoutZone() {
            return pain && zones.isEmpty();
        }

        /** Niente che Java riconosca: parole da tenere e basta. */
        public boolean onlyWords() {
            return !pain && !plans;
        }
    }

    /**
     * Legge una frase.
     *
     * @param text  quello che l'atleta ha scritto
     * @param today il giorno dell'atleta, per «domani» e per i nomi dei giorni
     */
    public static Read read(String text, LocalDate today) {
        String plain = text == null ? "" : BodyArea.plain(text);
        Set<BodyArea> named = BodyArea.namedIn(plain);
        boolean pain = said(PAIN, plain) || !named.isEmpty() && said(SWOLLEN, plain);
        Set<BodyArea> zones = EnumSet.noneOf(BodyArea.class);
        if (pain) {
            named.stream().limit(MOST_ZONES).forEach(zones::add);
        }
        return new Read(zones, pain ? BodyArea.Side.namedIn(plain) : BodyArea.Side.NONE, pain,
                PLANS.matcher(plain).find(), dayNamed(plain, today));
    }

    /**
     * Whether the words of a check-up say the athlete has a fever now. The last mention decides: the words of a day pile up in
     * the same check-up, and «non ho più la febbre» written at night takes back the morning's.
     */
    public static boolean fever(String text) {
        String plain = text == null ? "" : BodyArea.plain(text);
        Matcher found = FEVER.matcher(plain);
        boolean has = false;
        while (found.find()) {
            has = !NO_FEVER_BEFORE.matcher(plain.substring(0, found.start())).find()
                    && !FEVER_OVER.matcher(plain.substring(found.end())).find();
        }
        return has;
    }

    /** Una delle parole c'è, e almeno una volta senza una negazione nelle tre parole prima. */
    private static boolean said(Pattern words, String plain) {
        Matcher found = words.matcher(plain);
        while (found.find()) {
            String before = plain.substring(0, found.start()).strip();
            String[] tail = before.isEmpty() ? new String[0] : before.split("\\s+");
            String window = String.join(" ", java.util.Arrays.copyOfRange(tail, Math.max(0, tail.length - 3),
                    tail.length));
            // Una virgola o un punto chiudono la negazione: «non so, mi fa male» è un dolore.
            int stop = Math.max(window.lastIndexOf(','), window.lastIndexOf('.'));
            if (!NEGATION.matcher(stop < 0 ? window : window.substring(stop + 1)).find()) {
                return true;
            }
        }
        return false;
    }

    /** Il primo giorno nominato, da oggi in avanti: un giorno della settimana è il prossimo, oggi compreso. */
    private static LocalDate dayNamed(String plain, LocalDate today) {
        Matcher found = DAYS.matcher(plain);
        if (!found.find()) {
            return null;
        }
        String word = found.group();
        return switch (word) {
            case "oggi", "stasera", "stamattina", "today", "tonight" -> today;
            case "domani", "tomorrow" -> today.plusDays(1);
            case "dopodomani" -> today.plusDays(2);
            default -> {
                DayOfWeek day = WEEKDAYS.get(word);
                yield today.plusDays((day.getValue() - today.getDayOfWeek().getValue() + 7) % 7);
            }
        };
    }
}
