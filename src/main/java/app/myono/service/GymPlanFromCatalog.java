package app.myono.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.dto.GymBrief;
import app.myono.dto.GymNeeds;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.AthleteInjury;
import app.myono.model.SupportedLanguage;
import app.myono.service.GymCandidates.CardCandidates;
import app.myono.service.GymCandidates.ChosenCard;
import app.myono.service.GymCandidates.SlotCandidates;

/**
 * Le schede del builder scritte dal catalogo: Java fa la struttura e i candidati, il modello sceglie fra quattro e
 * dice perché (05/10, {@code docs/lavoro/CATALOGO-ESERCIZI.md} §6, lotto 3).
 *
 * <p><b>Perché esiste.</b> Fino al 05/10 il modello scriveva tutto - gli esercizi, l'ordine, le serie, come si esegue -
 * e gli esercizi erano nomi inventati ogni volta: «Panca piana con bilanciere» un giorno, «Bench press» il giorno
 * dopo, nessun legame fra le schede, e le regole di un personal trainer erano righe di un prompt. Luca: <i>«le schede
 * devono seguire la logica di costruzione che userebbe un pt professionale»</i>, e <i>«il modello deve entrare solo
 * se con Java non è positivo fare qualcosa»</i>. Ora:
 * <ol>
 *   <li>il bisogno lo raccoglie {@link GymBuilder#needs} (passo A);</li>
 *   <li>le parole libere - preferenze, limitazioni, infortuni - le legge {@link GymWordsReader} (passo B); se c'erano
 *       e la lettura fallisce, nessuna proposta: una scheda che ignora una spalla operata è peggio di nessuna;</li>
 *   <li>lo scheletro e i candidati sono Java ({@link GymSkeleton}, {@link GymCandidates}: passi C e D);</li>
 *   <li>il modello sceglie un id per spazio fra i candidati, e scrive il nome e il perché di ogni scheda (passo E). Il
 *       server non crede alla risposta: un id fuori dai candidati prende il primo ({@link GymCandidates#pick}), e il
 *       testo passa dai due controlli come ogni risposta;</li>
 *   <li>senza il modello - spento, budget finito, risposta illeggibile o trattenuta - la settimana è il primo
 *       candidato di ogni spazio, con un nome e un perché fissi dai messaggi, e la pagina lo dice in una riga
 *       (passo F). Un fornitore giù fa dire qualcosa alla funzione, non rompe la pagina.</li>
 * </ol>
 *
 * <p>Serie, ripetizioni e recuperi vengono dallo scheletro, come si esegue dal catalogo nella lingua dell'atleta, e
 * nessun carico: come la scheda del modello ({@link GymPlanWriter}), il peso lo sceglie l'atleta alla prima seduta.
 * Ogni esercizio porta il suo id del catalogo, e la scheda nasce collegata per scelta ({@code CatalogLinkedBy.CHOICE}).
 *
 * <p>Il builder scrive solo da qui: la sua strada di prima, dietro un interruttore, è stata tolta il 05/10. La chat
 * resta sullo scrittore di prima ({@link GymPlanWriter}).
 */
@Service
public class GymPlanFromCatalog {

    private static final Logger log = LoggerFactory.getLogger(GymPlanFromCatalog.class);

    /**
     * Sei schede di nomi, perché e id: circa centottanta token ciascuna, quindi circa 1.100 per sei. Il tetto per il
     * caso peggiore, non un obiettivo; la scheda del modello ne chiedeva 4200, perché scriveva anche come si esegue
     * ogni esercizio.
     */
    private static final int MAX_REPLY_TOKENS = 1500;

    /** Il perché del modello, al più: il resto dei cinquecento della colonna è del riscaldamento. */
    static final int MAX_SUMMARY = 360;

    /** Come {@code training_plans.name}. */
    private static final int MAX_NAME = 120;

    /** Dove la pagina dice che il perché è quello fisso. */
    static final String FIXED_NOTICE = "plan.brief.notice.fixed";

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final AthleteLanguage language;
    private final UserService users;
    private final HistoryAndRecordsService history;
    private final ObjectMapper json;
    private final AthleteClock clock;
    private final CoachTopicPolicy topicPolicy;
    private final SecondCheck secondCheck;
    private final AthletePortrait portrait;
    private final GymCandidates candidates;
    private final GymWordsReader words;
    private final MessageSource messages;

    public GymPlanFromCatalog(CoachClient coach, AiBudgetGuard budget, AiMetrics metrics, AthleteLanguage language,
            UserService users, HistoryAndRecordsService history, ObjectMapper json, AthleteClock clock,
            CoachTopicPolicy topicPolicy, SecondCheck secondCheck, AthletePortrait portrait, GymCandidates candidates,
            GymWordsReader words, MessageSource messages) {
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.language = language;
        this.users = users;
        this.history = history;
        this.json = json;
        this.clock = clock;
        this.topicPolicy = topicPolicy;
        this.secondCheck = secondCheck;
        this.portrait = portrait;
        this.candidates = candidates;
        this.words = words;
        this.messages = messages;
    }

    /**
     * Le schede del brief, senza scriverle: la proposta che la pagina mostra.
     *
     * @param needs  il bisogno dell'atleta (passo A), senza le sue parole: le legge questo metodo
     * @param around le altre sedute della settimana dopo attorno ai giorni scelti, per il modello
     */
    public GymPlanWriter.Draft draft(UUID userId, GymBrief brief, GymNeeds needs, List<String> around) {
        GymWordsReader.Words said = wordsOf(userId, brief);
        if (!said.isEmpty()) {
            GymWordsReader.Read read = words.read(userId, said);
            if (read.failed()) {
                // Anche con le sole preferenze: sono la cosa che l'atleta ha appena scritto, e una scheda che le
                // ignora in silenzio e' una scheda che si rifà a mano.
                return GymPlanWriter.Draft.problem(read.errorKey());
            }
            needs = needs.withWords(read.excluded(), read.avoidOverhead(), read.preferred(), read.wishes());
        }

        List<CardCandidates> week = candidates.week(needs);
        if (week.isEmpty() || week.stream().anyMatch(card -> card.slots().isEmpty())) {
            return GymPlanWriter.Draft.problem("plan.write.error.notUsable");
        }
        SupportedLanguage written = language.of(userId);
        List<Choice> chosen = choose(userId, brief, around, week, written);

        List<GymPlanWriter.Day> days = new ArrayList<>();
        Map<String, Integer> names = new HashMap<>();
        boolean fixed = false;
        for (int index = 0; index < week.size(); index++) {
            CardCandidates card = week.get(index);
            Choice choice = index < chosen.size() ? chosen.get(index) : null;
            ChosenCard picked = GymCandidates.pick(card, choice == null ? List.of() : choice.picks());
            String name = choice == null || choice.name() == null ? fixedName(card, week.size(), written)
                    : choice.name();
            // Due schede con lo stesso nome nella libreria non si distinguono: con quattro giorni il ripiego scriveva
            // «Parte alta» due volte (scan del ramo, 05/10). La seconda è «Parte alta 2».
            int same = names.merge(name, 1, Integer::sum);
            if (same > 1) {
                name = name + " " + same;
            }
            String why = choice == null || choice.summary() == null ? fixedWhy(card, written) : choice.summary();
            fixed |= choice == null || choice.summary() == null;
            days.add(new GymPlanWriter.Day(name, why + " " + warmUp(picked, written), exercises(picked, written)));
        }
        return new GymPlanWriter.Draft(List.copyOf(days), null, fixed ? FIXED_NOTICE : null);
    }

    /** Le parole dell'atleta da leggere: le preferenze del builder, le limitazioni, gli infortuni aperti. */
    private GymWordsReader.Words wordsOf(UUID userId, GymBrief brief) {
        var intake = users.getIntake(userId);
        List<String> injuries = new ArrayList<>();
        for (AthleteInjury injury : history.openInjuries(userId)) {
            String note = injury.getNote() == null || injury.getNote().isBlank() ? ""
                    : ": " + injury.getNote().strip().replaceAll("\\s+", " ");
            String line = injury.getName() + note;
            injuries.add(line.length() <= OpenInjuries.NOTE_CHARS ? line : line.substring(0, OpenInjuries.NOTE_CHARS));
            if (injuries.size() >= OpenInjuries.MOST) {
                break;
            }
        }
        return new GymWordsReader.Words(brief.preferences(), intake == null ? null : intake.limitations(), injuries);
    }

    /**
     * La scelta del modello, una per scheda nell'ordine delle schede; vuota quando non c'è - nessun modello, budget
     * finito, risposta illeggibile o trattenuta dai controlli - e allora ogni scheda è il ripiego.
     */
    private List<Choice> choose(UUID userId, GymBrief brief, List<String> around, List<CardCandidates> week,
            SupportedLanguage written) {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null || budget.checkAllowance(userId) != null || !budget.tryAcquireCallSlot(userId)) {
            return List.of();
        }
        AiBudgetGuard.Reservation reservation = budget.reserve(userId, "gym-plan");
        if (reservation.refused()) {
            budget.releaseCallSlot(userId);
            return List.of();
        }
        long start = System.currentTimeMillis();
        String reply;
        try {
            StringBuilder text = new StringBuilder();
            IntakePrompt.appendTo(text, users.getIntake(userId));
            portrait.appendTo(text, userId, clock.today(userId), clock.zoneOf(userId));
            text.append(GymPlanWriter.briefBlock(brief, around)).append(weekBlock(week, written));
            ChatResponse response = client.prompt()
                    .options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS))
                    .system(language.instructionFor(written) + instructions(week.size())
                            + SecureCoachPrompt.HOW_MYONO_DECIDES + SecureCoachPrompt.HEALTH_BOUNDARY)
                    .user(text.toString())
                    .call()
                    .chatResponse();
            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            budget.recordSpend(reservation.callId(), response);
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());
            reply = response.getResult().getOutput().getText();
        } catch (RuntimeException e) {
            log.warn("Choosing the gym exercises failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return List.of();
        } finally {
            budget.releaseCallSlot(userId);
        }
        if (!topicPolicy.passes(reply, "gym plan from catalog")
                || !secondCheck.passes(userId, reply, "gym plan from catalog")) {
            return List.of();
        }
        return parse(reply, week.size());
    }

    /**
     * Il contratto: un id per spazio, scelto fra i candidati, il nome e il perché. I candidati li dà il catalogo; come
     * sceglierli lo dice anche quello che sa un personal trainer (Luca, 14/10: «il coach deve sempre incrociare il suo
     * database con la conoscenza comune nel settore»): il modello sceglie con quella conoscenza, e il server tiene solo
     * gli id dei candidati.
     */
    private static String instructions(int cards) {
        return """
                You are the athlete's coach. The application has already built their gym cards from a personal
                trainer's rules: the split, the slots of each card in order, the sets, reps and rests. For each slot
                it lists the candidate exercises that fit this athlete, the most suitable first. You choose one
                exercise per slot and explain each card.

                ANSWER WITH JSON AND NOTHING ELSE. No prose before or after, no code fences.

                {"cards":[{"name":"Spinta","summary":"...","picks":["Barbell_Bench_Press_-_Medium_Grip","..."]}]}

                THE RULES.

                1. EXACTLY %d card(s), in the order given.
                2. "picks": one id per slot, in the order of the slots, each copied exactly from THAT slot's
                   candidates. Keep the first candidate unless what you know of this athlete makes another one
                   better: an exercise they already do with a load, one they asked for, one that suits their sport,
                   or the same exercise on two cards of the week. An id that is not among the slot's candidates is
                   replaced with the first one.
                   Judge the candidates against what is common knowledge in the field, as an experienced personal
                   trainer would, not only against the list: what the athlete said they want or do not want, a card
                   that trains what its name says, no two exercises that do the same job, and an order that makes
                   sense in the gym.
                3. "name": a short name saying what the card trains - "Spinta", "Gambe e core", "Total body A". Not
                   "Giorno 1": the athlete picks the card by its name when they walk in.
                4. "summary": two or three sentences on why this card for THIS athlete: what it trains, why these
                   exercises in this order, what to watch for. Not a description of the sport. Under 350
                   characters. Never a weight, never food, never a medicine.
                5. You do not write sets, reps, rests, weights or how to perform the exercises: the application
                   writes them.
                6. Write the names and the summaries in the athlete's language.
                """.formatted(cards);
    }

    /**
     * Le schede costruite da Java, per il modello: cosa ha deciso e perché, e i candidati di ogni spazio con il nome
     * nella lingua dell'atleta.
     */
    static String weekBlock(List<CardCandidates> week, SupportedLanguage written) {
        StringBuilder text = new StringBuilder("\nTHE CARDS THE APPLICATION BUILT - choose one id per slot:\n");
        for (int index = 0; index < week.size(); index++) {
            CardCandidates card = week.get(index);
            text.append("CARD ").append(index + 1).append(" - ")
                    .append(card.kind().name().toLowerCase(Locale.ROOT).replace('_', ' '))
                    .append(", for ")
                    .append(card.days().stream()
                            .map(day -> day.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH))
                            .collect(Collectors.joining(", ")))
                    .append(":\n");
            for (int slot = 0; slot < card.slots().size(); slot++) {
                SlotCandidates candidates = card.slots().get(slot);
                GymSkeleton.Slot what = candidates.slot();
                text.append("  ").append(slot + 1).append(". ")
                        .append(what.role().name().toLowerCase(Locale.ROOT)).append(", ")
                        .append(what.pattern() != null ? what.pattern().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                                : "for " + what.discipline().name().toLowerCase(Locale.ROOT))
                        .append(what.lightLegsOnly() ? ", light on the legs (hard session the day after)" : "")
                        .append(", ").append(what.sets()).append(" sets, rest ").append(what.restSeconds())
                        .append("s. Candidates: ")
                        .append(candidates.candidates().stream()
                                .map(exercise -> exercise.id() + " (" + exercise.name(written.tag()) + "; "
                                        + mainMuscles(exercise) + ")")
                                .collect(Collectors.joining(", ")))
                        .append('\n');
            }
        }
        return text.toString();
    }

    /**
     * I muscoli principali di un candidato, in inglese come il resto del blocco (10/10): il modello sceglie fra quattro
     * sapendo cosa lavora ognuno, senza indovinarlo dal nome. Solo i principali: i secondari allungherebbero ogni riga
     * per una scelta che non li chiede.
     */
    private static String mainMuscles(CatalogExercise exercise) {
        return exercise.primaryMuscles().stream()
                .map(muscle -> muscle.name().toLowerCase(Locale.ROOT).replace('_', ' '))
                .collect(Collectors.joining(", "));
    }

    /**
     * La risposta in scelte, tenendo solo quello che è ben formato; una scheda senza id resta una scelta con il nome e
     * il perché, e prende i primi candidati.
     *
     * <p>Package-private perché le prove ci mettano una risposta direttamente: quello che conta è cosa fa di una
     * risposta sbagliata.
     *
     * @return una scelta per scheda, al più quante le schede; vuota quando la risposta non si legge
     */
    List<Choice> parse(String reply, int cards) {
        if (reply == null || reply.isBlank()) {
            return List.of();
        }
        List<Choice> choices = new ArrayList<>();
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            for (JsonNode node : root.path("cards")) {
                if (choices.size() >= cards) {
                    break;
                }
                List<String> picks = new ArrayList<>();
                for (JsonNode pick : node.path("picks")) {
                    picks.add(pick.isTextual() ? pick.asString("") : null);
                }
                choices.add(new Choice(text(node.path("name"), MAX_NAME), text(node.path("summary"), MAX_SUMMARY),
                        Collections.unmodifiableList(picks)));
            }
        } catch (Exception notJson) {
            log.info("The gym choice was not usable JSON: {}", notJson.getClass().getSimpleName());
            return List.of();
        }
        return List.copyOf(choices);
    }

    /** Un testo della risposta, ripulito e tagliato; null quando non c'è. */
    private static String text(JsonNode node, int most) {
        if (!node.isTextual()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asString(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() <= most ? value : value.substring(0, most);
    }

    /**
     * La scelta del modello per una scheda.
     *
     * @param picks gli id nell'ordine degli spazi, come la risposta li ha scritti: li controlla {@link GymCandidates#pick}
     */
    record Choice(String name, String summary, List<String> picks) {
    }

    /** Gli esercizi della scheda, nella lingua dell'atleta, con come si eseguono e il loro id. Nessun carico. */
    private static List<ScannedExercise> exercises(ChosenCard card, SupportedLanguage written) {
        List<ScannedExercise> exercises = new ArrayList<>();
        for (GymCandidates.Chosen chosen : card.exercises()) {
            CatalogExercise exercise = chosen.exercise();
            List<ScannedSet> sets = new ArrayList<>();
            for (int set = 0; set < chosen.sets(); set++) {
                sets.add(new ScannedSet(chosen.reps(), null, (short) chosen.restSeconds()));
            }
            exercises.add(new ScannedExercise(exercise.name(written.tag()), List.copyOf(sets),
                    exercise.cue(written.tag()), exercise.id()));
        }
        return List.copyOf(exercises);
    }

    /** Il nome fisso: «Total body» per una scheda sola, «Total body A» quando sono più d'una. */
    private String fixedName(CardCandidates card, int cards, SupportedLanguage written) {
        boolean full = card.kind().name().startsWith("FULL_");
        String key = full && cards == 1 ? "plan.fixed.name.FULL" : "plan.fixed.name." + card.kind().name();
        return messages.getMessage(key, null, written.toLocale());
    }

    /** Il perché fisso, per famiglia di scheda, e una riga per lo spazio dello sport quando c'è. */
    private String fixedWhy(CardCandidates card, SupportedLanguage written) {
        String family = switch (card.kind()) {
            case FULL_A, FULL_B, FULL_C -> "FULL";
            case UPPER -> "UPPER";
            case LOWER, LEGS -> "LOWER";
            case PUSH -> "PUSH";
            case PULL -> "PULL";
            case CHEST, BACK, SHOULDERS, ARMS -> "PART";
        };
        String why = messages.getMessage("plan.fixed.why." + family, null, written.toLocale());
        boolean sport = card.slots().stream().anyMatch(slot -> slot.slot().discipline() != null);
        return sport ? why + " " + messages.getMessage("plan.fixed.why.sport", null, written.toLocale()) : why;
    }

    /** Il riscaldamento, scritto da Java in fondo al perché (§5.8): generale, poi due serie leggere del primo. */
    private String warmUp(ChosenCard card, SupportedLanguage written) {
        String first = card.exercises().isEmpty() ? "" : card.exercises().get(0).exercise().name(written.tag());
        return messages.getMessage("plan.fixed.warmUp", new Object[] {GymSkeleton.WARM_UP_MINUTES, first},
                written.toLocale());
    }
}
