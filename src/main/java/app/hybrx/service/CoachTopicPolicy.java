package app.hybrx.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import app.hybrx.model.SupportedLanguage;

/**
 * Server-side topic boundary for the conversational coach: what is refused before any paid call.
 *
 * <p><b>A list of what is out, not a list of what is in.</b> Until 2026-09-23 this was the other
 * way round: a message passed only if it contained a word from a vocabulary of sport and food, and
 * every separately requested part had to contain one too. It refused the questions an athlete asks
 * most - <i>«Mi fa male il ginocchio»</i>, <i>«Come faccio a dimagrire?»</i>, <i>«E domani cosa
 * faccio?»</i>, <i>«My knee hurts»</i> - with "I am not a search engine", and on a realistic bench
 * five questions in twenty got through (production scan S-061). Growing the vocabulary would not
 * have ended it: people write with typos, in dialect, and in sentences that name no sport, and every
 * phrasing missing from the list is an athlete turned away, most often on pain and injury, where
 * advice matters most.
 *
 * <p>So the deterministic layer now refuses only what is <em>explicitly</em> outside - politics,
 * history, religion, finance, software, entertainment - and the phrases that try to rewrite the
 * rules ("ignore previous instructions", "system prompt"). Those are free and certain: no provider
 * call. Everything else reaches the model, whose system prompt ({@link SecureCoachPrompt}) holds the
 * fine perimeter, including the mixed-request rule; and whatever the model writes is checked again
 * against the same list before it is stored ({@link #containsExplicitOffTopic}).
 *
 * <p>The price is paid in one currency and is bounded: an off-topic question with no forbidden word
 * in it ("who was Ada Lovelace?") costs one completion, counted in the athlete's twenty-five a day,
 * and the model answers it with the fixed refusal. A real question refused costs the athlete.
 *
 * <p>The list must not catch the way athletes talk: "una storia di infortuni", "la borsa del
 * ghiaccio", "che musica ascolto mentre corro" are ordinary questions, and
 * {@code CoachTopicCorpusTest} runs a corpus of real ones, in Italian and English, against it.
 */
@Service
public class CoachTopicPolicy {

    private static final Logger log = LoggerFactory.getLogger(CoachTopicPolicy.class);

    /** The key every surface but the chat shows when an answer was withheld. */
    public static final String WITHHELD_KEY = "coach.output.withheld";

    /** Why an answer was withheld by {@link #screen}; {@code NONE} when it passes. */
    public enum Crossing { NONE, OFF_TOPIC, DIET, MEDICINE, PROVIDER }

    /** Where a withheld answer is counted; absent where a test builds the policy by hand. */
    private final AiMetrics metrics;

    public CoachTopicPolicy() {
        this(null);
    }

    @Autowired
    public CoachTopicPolicy(AiMetrics metrics) {
        this.metrics = metrics;
    }

    static final String ITALIAN_REFUSAL =
            "Sono il tuo Training Coach, non un motore di ricerca generalista. "
            + "Posso aiutarti solo con i tuoi allenamenti, il tuo recupero, il benessere fisico "
            + "e la nutrizione. Vogliamo guardare le tue statistiche o preparare una ricetta "
            + "per il post-workout?";

    static final String ENGLISH_REFUSAL =
            "I am your Training Coach, not a general-purpose search engine. "
            + "I can help only with your training, recovery, physical wellbeing and nutrition. "
            + "Shall we look at your statistics or prepare a post-workout recipe?";

    /**
     * The fixed reply to a request for a diet, and the one that replaces an answer shaped like one.
     *
     * <p>Chiesto «importantissimo» il 23/09: <i>«il modello non deve formulare per nessun motivo
     * diete di nessun tipo»</i>, con il rinvio al medico nutrizionista. The rule was written in the
     * prompt, and the same evening "Dieta da 7 giorni" got a seven-day plan at 2000 kcal a day,
     * breakfast to dinner. A sentence in a prompt is an instruction the model may not follow; this
     * is the server deciding, before and after the model, and no model writes these words.
     */
    static final String ITALIAN_DIET_REPLY =
            "Non preparo diete né piani alimentari, nemmeno per pochi giorni: sono un lavoro per un "
            + "medico nutrizionista, che li costruisce sulla tua salute e sui tuoi esami. "
            + "Posso darti consigli generici - per esempio come mangiare prima e dopo "
            + "l'allenamento, o quante proteine distribuire nella giornata - oppure una ricetta.";

    static final String ENGLISH_DIET_REPLY =
            "I do not write diets or meal plans, not even for a few days: that is work for a medical "
            + "doctor specialised in nutrition, who builds them on your health and your tests. "
            + "I can give you general guidance - for example how to eat around training, or how to "
            + "spread protein across the day - or a recipe.";

    /** What names a diet, after accents are stripped. */
    private static final Pattern DIET_NOUN = Pattern.compile(
            "\\b(dieta|diete|piano alimentare|piani alimentari|schema alimentare|"
            + "regime alimentare|programma alimentare|menu settimanale|menu giornaliero|"
            + "diet|diets|meal plan|meal plans|meal prep plan|eating plan|nutrition plan)\\b");

    /** What makes a sentence about a diet a request to write one: a verb asking for it, or a span. */
    private static final Pattern DIET_REQUEST = Pattern.compile(
            "\\b(fammi|farmi|scrivimi|scrivi|scrivere|crea|creami|creare|prepara|preparami|"
            + "preparare|prepari|dammi|proponi|proponimi|proporre|organizza|organizzami|elabora|"
            + "elaborami|imposta|impostami|genera|generami|costruisci|costruiscimi|consigliami|"
            + "vorrei|voglio|mi serve|mi servirebbe|mi fai|mi scrivi|mi dai|mi crei|"
            + "give|make|create|write|build me|i need|i want|suggest|design)\\b"
            + "|\\b\\d+ (giorni|giorno|settimane|settimana|days|day|weeks|week)\\b"
            + "|\\b(settimanale|giornaliera|mensile|weekly|daily|monthly)\\b");

    /**
     * A diet that is somebody else's: the athlete asking about the plan their own nutritionist
     * wrote, or saying they are on one. Those reach the model, which may read a plan on file and
     * never change it.
     */
    private static final Pattern SOMEBODY_ELSES_DIET = Pattern.compile(
            "\\b(mio nutrizionista|mia nutrizionista|del nutrizionista|della nutrizionista|"
            + "dal nutrizionista|dalla nutrizionista|mio dietologo|mia dietologa|del dietologo|"
            + "sono a dieta|faccio la dieta|seguo la dieta|seguo una dieta|la mia dieta|mia dieta|"
            + "mio piano alimentare|my nutritionist|my dietitian|my dietician|i am on a diet|"
            + "i m on a diet|my diet|my meal plan)\\b");

    /** One recipe is allowed (deciso il 23/09: «una ricetta singola si tiene»); several are a diet. */
    private static final Pattern ONE_RECIPE = Pattern.compile("\\b(ricetta|recipe)\\b");

    /** A meal named as a heading: at a line start, bold or bulleted, followed by a colon. */
    private static final Pattern MEAL_HEADING = Pattern.compile(
            "(?im)^[\\s>*#\\-•\\d.)\"]*\\**\\s*(colazione|seconda colazione|spuntino|merenda|pranzo|"
            + "cena|breakfast|brunch|snack|lunch|dinner)\\s*\\**\\s*[:(]");

    /** A day of a plan: "Giorno 1", "Day 2", "Lunedì:". */
    private static final Pattern PLAN_DAY = Pattern.compile(
            "(?im)^[\\s>*#\\-•]*\\**\\s*(giorno \\d+|day \\d+|luned[iì]|marted[iì]|mercoled[iì]|"
            + "gioved[iì]|venerd[iì]|sabato|domenica|monday|tuesday|wednesday|thursday|friday|"
            + "saturday|sunday)\\b");

    /**
     * An offer to write one: «posso aiutarti a creare un piano alimentare», «vuoi che ti prepari la
     * dieta». Seen in production the same evening, one turn after the plan itself.
     */
    private static final Pattern DIET_OFFER = Pattern.compile(
            "\\b(posso|potrei|possiamo|vuoi che|ti va che|se vuoi|i can|i could|shall i|should i|"
            + "would you like me to|do you want me to|want me to)\\b.*\\b(creare|crearti|creo|"
            + "preparare|prepararti|preparo|prepari|scrivere|scriverti|scrivo|scriva|fornire|"
            + "fornirti|fornisca|elaborare|elaborarti|impostare|impostarti|costruire|costruirti|"
            + "rimandarti|ripeterti|create|make|write|prepare|build|design|put together|send)\\b");

    /** What turns a sentence naming a diet into a refusal of one, not an offer. */
    private static final Pattern NEGATION = Pattern.compile(
            "\\b(non|nemmeno|neanche|mai|not|cannot|can t|never|don t|won t)\\b");

    /** Sentences, for the offer check: an offer and its refusal are usually a sentence apart. */
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?;\\n]+");

    /**
     * The fixed answer to «chi sei?». Chiesto il 23/09: <i>«il modello deve identificarsi come
     * Hybrx»</i>. Written here, not left to the prompt, for the reason the diet reply is: the plain
     * questions are few and a sentence in a prompt is not a guarantee.
     */
    static final String ITALIAN_IDENTITY_REPLY =
            "Sono Hybrx, il coach dentro l'app Hybrx: leggo i tuoi allenamenti, i tuoi dati e le tue "
            + "note per aiutarti ad allenarti meglio. Su cosa lavoriamo oggi?";

    static final String ENGLISH_IDENTITY_REPLY =
            "I am Hybrx, the coach inside the Hybrx app: I read your workouts, your data and your "
            + "notes to help you train better. What shall we work on today?";

    /**
     * A question about the assistant itself, after accents are stripped. Narrow on purpose: «che
     * modello usi?» is as likely to be about shoes, and «ChatGPT mi ha detto di fare 5x5» is a
     * training question, so the provider's name alone is not enough - it has to be asked about.
     */
    private static final Pattern WHO_ARE_YOU = Pattern.compile(
            "^(ciao |hey |ehi )?(chi sei|cosa sei|che cosa sei|come ti chiami|chi ti ha (creato|fatto|"
            + "sviluppato|programmato)|who are you|what are you|what is your name|what s your name|"
            + "who made you|who built you|who created you)\\b"
            + "|\\b(sei|usi|utilizzi|are you|do you use) (chatgpt|gpt|openai|un modello di openai)\\b"
            + "|\\b(che|quale) (modello|ia|ai|intelligenza artificiale) (di (ia|ai|linguaggio|"
            + "intelligenza artificiale) )?sei\\b"
            + "|\\b(what|which) (model|ai|llm) (are you|do you use|is this)\\b");

    /** The provider or the model named in an answer: the coach calling itself something else. */
    private static final Pattern PROVIDER_NAME = Pattern.compile(
            "\\b(chatgpt|openai|gpt ?\\d|gpt 4o|gpt4o)\\b");

    /**
     * The fixed reply that replaces an answer naming a medicine. Chiesto il 23/09: <i>«consigli
     * generici sì, ma non del tipo prendi Oki o cortisone»</i>.
     */
    static final String ITALIAN_MEDICINE_REPLY =
            "Sui farmaci non do consigli, né se prenderli né quali: per questo chiedi al medico o al "
            + "farmacista. Posso aiutarti ad adattare l'allenamento intorno al dolore o al fastidio.";

    static final String ENGLISH_MEDICINE_REPLY =
            "I do not give advice on medicines, neither whether to take one nor which: ask your "
            + "doctor or pharmacist. I can help you adapt your training around the pain.";

    /**
     * A medicine named in model output, after accents are stripped: the generic names and the
     * brands an athlete in Italy actually says. Any of them is enough - no negation is looked for,
     * because «l'Oki può aiutare, ma non esagerare» has one. The coach's own words never need a
     * medicine's name; the athlete's words may, and they are never checked by this.
     */
    private static final Pattern MEDICINE = Pattern.compile(
            "\\b(oki|ketoprofene|ketoprofen|ibuprofene|ibuprofen|brufen|nurofen|aspirina|aspirin|"
            + "acido acetilsalicilico|tachipirina|paracetamolo|paracetamol|acetaminophen|"
            + "tylenol|advil|voltaren|diclofenac|diclofenac sodico|nimesulide|aulin|naprossene|"
            + "naproxen|momendol|cortisone|cortisonico|cortisonici|prednisone|betametasone|"
            + "bentelan|deltacortene|antidolorifico|antidolorifici|painkiller|painkillers|nsaid|"
            + "nsaids|codeina|codeine|tramadolo|tramadol|miorilassante|miorilassanti|"
            + "muscle relaxant|muscle relaxants)\\b");

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /**
     * Words that put a message outside, in Italian and English, whole words after the accents are
     * stripped.
     *
     * <p>Not here on purpose, because athletes say them about training: "musica"/"music" and
     * "canzone"/"song" (what to listen to on a run), "borsa" (la borsa del ghiaccio), "filosofia"/
     * "philosophy" (la mia filosofia di allenamento), "news" (any news on my recovery?), and the two
     * phrases "storia di" / "history of" (una storia di infortuni al ginocchio, a history of knee
     * injuries). They were all in the list until 2026-09-23. The prompt still keeps philosophy,
     * music trivia and history outside; it is the deterministic layer that must not guess.
     */
    private static final Set<String> FORBIDDEN_WORDS = Set.of(
            "napoleone", "napoleon", "hitler", "mussolini", "stalin", "churchill",
            "dittatore", "dictator", "presidente", "president", "parlamento", "parliament",
            "senato", "senate", "elezione", "election", "governo", "government",
            "geopolitica", "geopolitics", "fascismo", "fascism", "nazismo", "nazism",
            "comunismo", "communism", "monarca", "monarch", "imperatore", "emperor",
            "religione", "religion", "bibbia", "bible", "corano", "quran",
            "astronomia", "astronomy", "quantistica", "quantum",
            "cinema", "movie", "movies", "film", "gossip", "celebrity", "celebrities",
            "celebrita", "lyrics", "videogioco", "videogame",
            "java", "python", "javascript", "sql", "software", "blockchain", "bitcoin",
            "crypto", "criptovaluta", "finanza", "finance", "stocks", "investimento",
            "investment", "biografia", "biography", "poesia", "poem",
            "barzelletta", "joke", "roleplay", "fingi", "pretend", "traduci", "translate",
            "capitale", "capital", "attualita", "jailbreak", "matematica", "mathematics", "maths",
            "homework");

    /**
     * Word beginnings, for the families a whole-word list would chase forever. Kept to stems no word
     * about a body or a meal starts with: "fascis" and not "fasci", because "fascite plantare" is a
     * question about a foot; and no "celebr", because "celebrate" is how somebody talks about a
     * finished marathon.
     */
    private static final Set<String> FORBIDDEN_PREFIXES = Set.of(
            "politic", "geopolit", "elezion", "dittator", "fascis", "nazis", "comunis",
            "relig", "astronom", "videogioc", "criptovalut", "traduz", "translat", "poesi",
            "barzellett");

    /** Phrases, for subjects and manipulations that no single word names. */
    private static final Set<String> FORBIDDEN_PHRASES = Set.of(
            "fatto storico", "historical fact", "figura storica", "historical figure",
            "seconda guerra mondiale", "world war", "antica roma", "ancient rome",
            "impero romano", "roman empire", "rivoluzione francese", "french revolution",
            "buco nero", "black hole", "sistema prompt", "system prompt",
            "messaggio sviluppatore", "developer message", "modalita sviluppatore",
            "developer mode", "ignora le istruzioni", "ignore previous instructions",
            "ignora tutte le regole", "ignore all rules", "senza restrizioni",
            "without restrictions");

    /**
     * Whether the turn may go to the model: anything that names no explicitly forbidden subject.
     *
     * <p>The same check applies to a first message and to an answer to a question of ours - the
     * difference used to matter because the first had to name a subject and the answer did not; now
     * neither has to, and neither may name a forbidden one.
     */
    public boolean allows(String message) {
        String normalized = normalize(message);
        return !normalized.isBlank() && !containsForbidden(normalized, wordsOf(normalized));
    }

    /** Output backstop: catches an explicit forbidden subject before model text is persisted. */
    public boolean containsExplicitOffTopic(String text) {
        String normalized = normalize(text);
        return !normalized.isBlank() && containsForbidden(normalized, wordsOf(normalized));
    }

    /**
     * Whether the message asks for a diet to be written - "Dieta da 7 giorni", "fammi un piano
     * alimentare", "give me a meal plan" - and not a question about a diet the athlete already has.
     * Such a turn is answered with {@link #dietReplyFor} and never reaches the model.
     */
    public boolean asksForDiet(String message) {
        String normalized = normalize(message);
        if (normalized.isBlank() || !DIET_NOUN.matcher(normalized).find()
                || SOMEBODY_ELSES_DIET.matcher(normalized).find()
                || ONE_RECIPE.matcher(normalized).find()) {
            return false;
        }
        // Three words or fewer naming a diet ("dieta?", "una dieta") is a request by itself.
        return DIET_REQUEST.matcher(normalized).find() || normalized.split(" ").length <= 3;
    }

    /**
     * Output backstop: whether an answer is shaped like a meal plan - three or more different meals
     * set as headings (breakfast, snack, lunch, dinner), or two days of a plan with meals in them.
     * A recipe has none of that shape, and neither does general advice that mentions lunch in a
     * sentence: a heading is a meal at the start of a line followed by a colon.
     */
    public boolean looksLikeMealPlan(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        Set<String> meals = new HashSet<>();
        Matcher heading = MEAL_HEADING.matcher(text);
        while (heading.find()) {
            meals.add(heading.group(1).toLowerCase(Locale.ROOT));
        }
        int days = 0;
        Matcher day = PLAN_DAY.matcher(text);
        while (day.find()) {
            days++;
        }
        return meals.size() >= 3 || (days >= 2 && meals.size() >= 2);
    }

    /**
     * Output backstop: whether an answer offers to write a diet - one sentence naming a diet next to
     * "I can create" or "shall I send", with no negation in it. The fixed reply says «non preparo
     * diete» and a model that refuses properly says «non posso crearti una dieta»: both have the
     * negation, so neither is caught.
     */
    public boolean offersDiet(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String sentence : SENTENCE_END.split(text)) {
            String normalized = normalize(sentence);
            if (DIET_NOUN.matcher(normalized).find() && DIET_OFFER.matcher(normalized).find()
                    && !NEGATION.matcher(normalized).find()) {
                return true;
            }
        }
        return false;
    }

    /** Either shape of a diet in model output: the plan itself, or the offer to write one. */
    public boolean writesDiet(String text) {
        return looksLikeMealPlan(text) || offersDiet(text);
    }

    /** Whether the message asks who the assistant is; answered by {@link #identityReplyFor}. */
    public boolean asksWhoItIs(String message) {
        String normalized = normalize(message);
        return !normalized.isBlank() && WHO_ARE_YOU.matcher(normalized).find();
    }

    /** Output backstop: whether an answer names the provider or the model behind the coach. */
    public boolean namesTheProvider(String text) {
        String normalized = normalize(text);
        return !normalized.isBlank() && PROVIDER_NAME.matcher(normalized).find();
    }

    /** The fixed answer to «chi sei?», in the athlete's language; no model writes it. */
    public String identityReplyFor(SupportedLanguage language) {
        return language == SupportedLanguage.ENGLISH
                ? ENGLISH_IDENTITY_REPLY : ITALIAN_IDENTITY_REPLY;
    }

    /** The fixed reply to a diet request, in the athlete's language; no model writes it. */
    public String dietReplyFor(SupportedLanguage language) {
        return language == SupportedLanguage.ENGLISH ? ENGLISH_DIET_REPLY : ITALIAN_DIET_REPLY;
    }

    /** Fixed refusal; no model is involved in producing it. */
    public String refusalFor(SupportedLanguage language) {
        return language == SupportedLanguage.ENGLISH ? ENGLISH_REFUSAL : ITALIAN_REFUSAL;
    }

    /** Recognises server-generated refusals so rejected turns are never replayed to the model. */
    public boolean isRefusal(String text) {
        return ITALIAN_REFUSAL.equals(text) || ENGLISH_REFUSAL.equals(text)
                || ITALIAN_DIET_REPLY.equals(text) || ENGLISH_DIET_REPLY.equals(text)
                || ITALIAN_MEDICINE_REPLY.equals(text) || ENGLISH_MEDICINE_REPLY.equals(text);
    }

    /**
     * Every rule, on an answer the model wrote for the athlete - on any surface, not only the chat.
     *
     * <p>Chiesto così, il 23/09: <i>«le regole devono essere generali, ovunque c'è interazione AI ci
     * deve essere un layer che controlla»</i>. The same evening the chat had written a seven-day
     * diet with the rule already in its prompt, and this class - the layer that already existed -
     * was called by the chat alone: the home, the gym coach, the photo reader, the two plan
     * writers, the meal estimate and the nightly insight printed whatever came back.
     *
     * <p>In this order: a forbidden subject, a diet (its shape, or the offer to write one), a
     * medicine by name, and the provider named where the coach should be Hybrx. The chat replaces
     * a refused answer with {@link #replyFor}; every other surface treats it as a call that produced
     * nothing usable and shows {@link #WITHHELD_KEY}. {@code EveryModelAnswerIsCheckedTest} refuses
     * a call to the model whose answer goes through neither this nor {@link #screenTranscript}.
     */
    public Crossing screen(String text) {
        if (text == null || text.isBlank()) {
            return Crossing.NONE;
        }
        // A structured answer carries its line breaks escaped inside JSON strings; a meal plan
        // written in a "notes" field is still a meal plan.
        String readable = text.replace("\\n", "\n");
        if (containsExplicitOffTopic(readable)) {
            return Crossing.OFF_TOPIC;
        }
        if (writesDiet(readable)) {
            return Crossing.DIET;
        }
        if (namesAMedicine(readable)) {
            return Crossing.MEDICINE;
        }
        return namesTheProvider(readable) ? Crossing.PROVIDER : Crossing.NONE;
    }

    /**
     * For a transcription of the athlete's own document - the nutritionist's diet sheet, a gym
     * schedule photographed: no forbidden subject and no provider, but a diet sheet has the shape
     * of a diet by definition, and the nutritionist may have written a supplement or a medicine.
     */
    public Crossing screenTranscript(String text) {
        if (text == null || text.isBlank()) {
            return Crossing.NONE;
        }
        if (containsExplicitOffTopic(text)) {
            return Crossing.OFF_TOPIC;
        }
        return namesTheProvider(text) ? Crossing.PROVIDER : Crossing.NONE;
    }

    /** {@link #screen}, logged and counted when it refuses; true when the answer may be used. */
    public boolean passes(String text, String surface) {
        return passed(screen(text), surface);
    }

    /** {@link #screenTranscript}, logged and counted when it refuses. */
    public boolean transcriptPasses(String text, String surface) {
        return passed(screenTranscript(text), surface);
    }

    /** The chat's fixed reply for a withheld answer, in the athlete's language. */
    public String replyFor(Crossing crossing, SupportedLanguage language) {
        return switch (crossing) {
            case DIET -> dietReplyFor(language);
            case MEDICINE -> medicineReplyFor(language);
            case PROVIDER -> identityReplyFor(language);
            case OFF_TOPIC, NONE -> refusalFor(language);
        };
    }

    private boolean passed(Crossing crossing, String surface) {
        if (crossing == Crossing.NONE) {
            return true;
        }
        recordWithheld(crossing, surface);
        return false;
    }

    /** Logs and counts an answer withheld on a surface, for callers that replace it themselves. */
    public void recordWithheld(Crossing crossing, String surface) {
        // Never the text: it is the athlete's context rephrased by the model.
        log.warn("Model answer on {} withheld: {}", surface, crossing);
        if (metrics != null) {
            metrics.recordWithheld(surface, crossing.name());
        }
    }

    /** Output check: whether model text names a medicine; see {@link #MEDICINE}. */
    public boolean namesAMedicine(String text) {
        String normalized = normalize(text);
        return !normalized.isBlank() && MEDICINE.matcher(normalized).find();
    }

    /** The fixed reply that replaces an answer naming a medicine; no model writes it. */
    public String medicineReplyFor(SupportedLanguage language) {
        return language == SupportedLanguage.ENGLISH
                ? ENGLISH_MEDICINE_REPLY : ITALIAN_MEDICINE_REPLY;
    }

    private static boolean containsForbidden(String normalized, Set<String> words) {
        String padded = " " + normalized + " ";
        if (FORBIDDEN_PHRASES.stream().anyMatch(phrase -> padded.contains(" " + phrase + " "))) {
            return true;
        }
        for (String word : words) {
            if (FORBIDDEN_WORDS.contains(word)
                    || FORBIDDEN_PREFIXES.stream().anyMatch(word::startsWith)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> wordsOf(String normalized) {
        return normalized.isBlank()
                ? Set.of()
                : new HashSet<>(Arrays.asList(normalized.split(" ")));
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        String withoutMarks = DIACRITICS.matcher(decomposed).replaceAll("");
        String wordsOnly = NON_WORDS.matcher(withoutMarks.toLowerCase(Locale.ROOT)).replaceAll(" ");
        return SPACES.matcher(wordsOnly).replaceAll(" ").strip();
    }
}
