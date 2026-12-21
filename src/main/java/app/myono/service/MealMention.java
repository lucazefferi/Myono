package app.myono.service;

import app.myono.dto.TextLimits;
import app.myono.model.ChatMessage;
import app.myono.repository.ChatMessageRepository;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * A meal said in chat ("ho mangiato un panino", "registra che ho mangiato due banane"), read by the server.
 * The coach cannot log a meal, and on 21/12 it told an athlete it had: the server now offers it, with a link that
 * opens the meal sheet with the athlete's words already typed. Said alone, the server answers by itself; said with
 * something else ("ho mangiato una pizza e oggi mi sento gonfio"), the coach answers and the offer follows. A question
 * is not a meal.
 */
@Component
public class MealMention {

    private static final String FOOD = "(?<food>[^\\n.!;]{2,})";
    private static final List<Pattern> SAID = List.of(
            Pattern.compile("(?:^|[\\s,])(?<!non )ho\\s+(?:appena\\s+|già\\s+|gia'\\s+|anche\\s+)?(?:mangiato|bevuto)\\s+" + FOOD,
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("(?:registra|segna|aggiungi|inserisci|annota)(?:mi)?\\s+(?:il\\s+|un\\s+|questo\\s+|nuovo\\s+)?pasto\\s*[:,\\-–]?\\s*"
                    + FOOD, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("(?:colazione|pranzo|cena|merenda|spuntino)\\s+ho\\s+preso\\s+" + FOOD,
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("\\bI\\s+(?:just\\s+|also\\s+)?(?:ate|drank)\\s+" + FOOD, Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\blog\\s+(?:a\\s+|this\\s+|my\\s+)?meal\\s*[:,\\-–]?\\s*" + FOOD, Pattern.CASE_INSENSITIVE));

    /** Words that say how much or how well, not what: "ho mangiato troppo" is not a meal to log. */
    private static final Set<String> NOT_FOOD = Set.of("troppo", "poco", "bene", "male", "tanto", "niente", "nulla",
            "abbastanza", "molto", "pochissimo", "tantissimo", "di", "fuori", "too", "nothing", "well", "badly", "a lot",
            "late", "tardi", "presto");

    /** The tail that says where to put it, not what was eaten. */
    private static final Pattern WHERE = Pattern.compile(
            "\\s+(?:nel|al|sul|in|nella|to|in the|on the)\\s+(?:monitor|diario|riepilogo|registro|log|tracker)\\b.*$"
                    + "|[\\s,]+(?:per favore|grazie|please|thanks)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Where a second sentence starts inside the meal: "una pizza | e oggi mi sento gonfio". */
    private static final Pattern MORE = Pattern.compile(
            "(?:\\s+(?:e|ed|ma|però|pero'|poi|perché|perchè|quindi|così|and|but|then|because|so)|\\s*,)\\s+"
                    + "(?!ho\\s+(?:anche\\s+)?(?:mangiato|bevuto)\\b)"
                    + "(?=(?:oggi|ieri|stamattina|stasera|adesso|ora|domani|mi|ho|sono|sto|non|vorrei|devo|posso|cosa|come"
                    + "|sento|va|è|e'|i'm|i\\s+(?:feel|am|have|want|need|will|should|can)|today|my|it|now|should|what|how)\\b)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Words around a meal that ask the coach nothing: "ciao, oggi a pranzo ho mangiato…", "…, grazie". */
    private static final Set<String> FILLER = Set.of("ciao", "ok", "okay", "allora", "coach", "hey", "ehi", "dunque",
            "registra", "segna", "aggiungi", "inserisci", "annota", "registrami", "segnami", "che", "oggi", "ieri",
            "stamattina", "stasera", "stanotte", "adesso", "ora", "a", "al", "per", "come", "colazione", "pranzo", "cena",
            "merenda", "spuntino", "grazie", "favore", "please", "thanks", "hi", "today", "yesterday", "for", "breakfast",
            "lunch", "dinner", "snack");

    /** What the athlete said about a meal: the meal itself, and whether that is all the message says. */
    public record Said(String food, boolean alone) {
    }

    private final ChatMessageRepository messages;

    public MealMention(ChatMessageRepository messages) {
        this.messages = messages;
    }

    /** The meal in this message, as the athlete wrote it, or empty when it is not one or is a question. */
    public static Optional<String> of(String message) {
        return read(message).map(Said::food);
    }

    /** The meal and whether the message says nothing else, or empty when it is not a meal or is a question. */
    public static Optional<Said> read(String message) {
        if (message == null || message.isBlank() || message.contains("?")) {
            return Optional.empty();
        }
        for (Pattern said : SAID) {
            Matcher found = said.matcher(message);
            if (found.find()) {
                String told = found.group("food");
                String after = message.substring(found.end("food"));
                Matcher more = MORE.matcher(told);
                if (more.find()) {
                    after = told.substring(more.start()) + after;
                    told = told.substring(0, more.start());
                }
                String food = WHERE.matcher(told.strip()).replaceAll("").strip()
                        .replaceAll("[,:\\-–]+$", "").strip();
                if (food.length() < 2 || NOT_FOOD.contains(firstWord(food))) {
                    return Optional.empty();
                }
                String cut = food.length() <= TextLimits.MEAL_TEXT ? food : food.substring(0, TextLimits.MEAL_TEXT);
                return Optional.of(new Said(cut, onlyFiller(message.substring(0, found.start())) && onlyFiller(after)));
            }
        }
        return Optional.empty();
    }

    /**
     * The meal to type in the sheet, from the coach's reply the link sits under: the reply names the athlete's
     * message, and both are read for this athlete only.
     */
    public Optional<String> typedFor(UUID userId, UUID replyId) {
        if (userId == null || replyId == null) {
            return Optional.empty();
        }
        return messages.findByIdAndUserId(replyId, userId)
                .filter(reply -> reply.getRole() == ChatMessage.Role.ASSISTANT)
                .map(ChatMessage::mealFrom)
                .flatMap(asked -> messages.findByIdAndUserId(asked, userId))
                .filter(asked -> asked.getRole() == ChatMessage.Role.USER)
                .flatMap(asked -> of(asked.getContent()));
    }

    private static boolean onlyFiller(String text) {
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}']+")) {
            if (!word.isEmpty() && !FILLER.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private static String firstWord(String food) {
        String lower = food.toLowerCase(Locale.ROOT);
        if (lower.startsWith("a lot")) {
            return "a lot";
        }
        int space = lower.indexOf(' ');
        return space < 0 ? lower : lower.substring(0, space);
    }
}
