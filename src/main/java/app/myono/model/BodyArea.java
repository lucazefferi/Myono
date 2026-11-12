package app.myono.model;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Dove fa male: le zone del corpo con cui il coach adatta le sedute a un dolore (05/10).
 *
 * <p>Chiesto così: <i>«deve funzionare per tutti i distretti, petto, schiena, bicipiti, tricipiti, glutei e così
 * via, femorali»</i>, e solo dove la zona c'entra con la seduta - <i>«se ti dico mi fa male il polso ma io ho una
 * corsa tutta la settimana è inutile che ti dico di abbassare i chilometri»</i>. Quindi più fine delle zone del
 * check-up ({@link SorenessArea}, che ha «braccia» e «gambe»): un bicipite non è un tricipite, e un femorale non è
 * un polpaccio. Quale disciplina carica quale zona lo dice {@code PainAdaptation}.
 *
 * <p>Un elenco chiuso perché la zona la sceglie il modello dalle parole dell'atleta: una voce che non è qui si
 * rifiuta, e il {@code CHECK} di V143 è la sua copia dal lato del database.
 */
public enum BodyArea {

    NECK, SHOULDER, CHEST, UPPER_BACK, LOWER_BACK, BICEPS, TRICEPS, ELBOW, WRIST, CORE, HIP, GLUTES, QUADS,
    HAMSTRINGS, KNEE, CALF, ANKLE_FOOT;

    /** Il lato: destro, sinistro, tutti e due, o nessuno (il collo, la schiena, o non l'ha detto). */
    public enum Side {
        LEFT, RIGHT, BOTH, NONE;

        /** Il lato scritto dal modello; vuoto o assente vuol dire che non l'ha detto. */
        public static Optional<Side> from(String raw) {
            return raw == null || raw.isBlank() ? Optional.of(NONE) : parse(Side.class, raw);
        }

        private static final Pattern RIGHT_WORDS = words("destr[oaie]|dx|right");
        private static final Pattern LEFT_WORDS = words("sinistr[oaie]|sx|left");
        private static final Pattern BOTH_WORDS = words("entramb[ie]|bilateral[ei]|both");

        /**
         * Il lato che un nome scritto a parole dice, con le stesse parole chiuse delle zone (02/11): «dolore al ginocchio
         * destro» è {@code RIGHT}, «Lussazione acromion claveare dx» anche; destro e sinistro insieme sono {@code BOTH},
         * nessuno dei due {@code NONE}. Per gli infortuni scritti per nome ({@code AthleteInjury#side}) e, dal 03/11, per
         * le frasi di «Come stai oggi?» del check-up ({@code CheckUpWords}), dove decide Java; mai per una frase della chat,
         * dove zona e lato li dice il modello ({@code reportPain}).
         */
        public static Side namedIn(String text) {
            if (text == null || text.isBlank()) {
                return NONE;
            }
            String plain = plain(text);
            boolean right = RIGHT_WORDS.matcher(plain).find();
            boolean left = LEFT_WORDS.matcher(plain).find();
            return BOTH_WORDS.matcher(plain).find() || (right && left) ? BOTH : right ? RIGHT : left ? LEFT : NONE;
        }
    }

    /** La zona scritta dal modello, o vuoto: mai un'eccezione su una risposta malformata. */
    public static Optional<BodyArea> from(String raw) {
        return raw == null || raw.isBlank() ? Optional.empty() : parse(BodyArea.class, raw);
    }

    /**
     * Le parole con cui un atleta nomina la zona, in italiano e in inglese, senza accenti e in minuscolo.
     *
     * <p>Nate il 23/10: «la spalla dx sta gradualmente guarendo» e il coach ha proposto di chiudere la nota sul
     * crociato e sul menisco del ginocchio. Il server controllava che la nota fosse dell'atleta, non che parlasse di
     * quello che l'atleta aveva detto ({@code CoachOperations.proposeNoteClosed}). Un nome generico copre più zone
     * («schiena», «coscia»), e una zona che manca qui non ferma niente: il controllo è sulle zone nominate da tutti e
     * due i testi. Fuori apposta le parole che vogliono dire anche altro: «anche» (le anche, e «anche»), «back» da
     * solo («I'm back»), «in piedi».
     *
     * <p>Dal 02/11 le legge anche il nome di un infortunio scritto a parole ({@code AthleteInjury#zones}): il consiglio in
     * palestra lo vede come uno nato da un dolore. Un elenco chiuso, non una lettura del testo: una parola che manca qui
     * lascia l'infortunio senza zona, come prima.
     */
    private static final Map<BodyArea, Pattern> WORDS = Map.ofEntries(
            Map.entry(NECK, words("coll[oi]|cervical[ei]|neck")),
            // L'acromion e la clavicola dal 02/11: «Lussazione acromion claveare dx», un infortunio di Luca scritto per nome.
            Map.entry(SHOULDER, words("spall[ae]|deltoid[ei]|cuffia dei rotatori|shoulders?|rotator cuff|delts?"
                    + "|acromion|acromial[ei]|acromio-?clavicolare|acromio-?claveare|claveare|clavicol[ae]|collarbone")),
            Map.entry(CHEST, words("petto|pettoral[ei]|chest|pecs?")),
            Map.entry(UPPER_BACK, words("schiena|dorsal[ei]|trapezi[o]?|upper back|back pain|lats?")),
            Map.entry(LOWER_BACK, words("schiena|lombar[ei]|lombalgia|lower back|back pain")),
            Map.entry(BICEPS, words("bicipit[ei]|biceps")),
            Map.entry(TRICEPS, words("tricipit[ei]|triceps")),
            Map.entry(ELBOW, words("gomit[oi]|epicondilit[ei]|elbows?")),
            Map.entry(WRIST, words("pols[oi]|wrists?")),
            Map.entry(CORE, words("addom[ei]|addominal[ei]|core|abs")),
            Map.entry(HIP, words("anca|psoas|hips?")),
            Map.entry(GLUTES, words("glute[oi]|glutes?")),
            Map.entry(QUADS, words("quadricipit[ei]|cosc[ei]a|cosce|quads?|thighs?")),
            Map.entry(HAMSTRINGS, words("femoral[ei]|ischiocrural[ei]|cosc[ei]a|cosce|hamstrings?|thighs?")),
            Map.entry(KNEE, words("ginocch[io]o?|ginocchia|menisc[oi]|crociat[oi]|rotul[ae]|lca|acl|knees?|meniscus")),
            Map.entry(CALF, words("polpacc[io]o?|polpacci|soleo|calf|calves")),
            Map.entry(ANKLE_FOOT, words("cavigli[ae]|(?<!in )pied[ei]|tallon[ei]|plantare|fascite|achille|ankles?|foot|feet|heels?"
                    + "|achilles")));

    private static Pattern words(String alternatives) {
        return Pattern.compile("\\b(?:" + alternatives + ")\\b");
    }

    /**
     * Le zone che un testo libero nomina, per parola: vuoto se non ne nomina nessuna.
     *
     * @param text quello che ha scritto l'atleta, o una nota; null vale vuoto
     */
    public static Set<BodyArea> namedIn(String text) {
        Set<BodyArea> named = EnumSet.noneOf(BodyArea.class);
        if (text == null || text.isBlank()) {
            return named;
        }
        String plain = plain(text);
        WORDS.forEach((area, pattern) -> {
            if (pattern.matcher(plain).find()) {
                named.add(area);
            }
        });
        return named;
    }

    /** Minuscolo e senza accenti: «più» e «piu», «Spalla» e «spalla» sono la stessa parola. */
    public static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** La chiave del suo nome nei pacchetti: {@code pain.area.calf}. */
    public String messageKey() {
        return "pain.area." + name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> Optional<E> parse(Class<E> type, String raw) {
        try {
            return Optional.of(Enum.valueOf(type, raw.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }
}
