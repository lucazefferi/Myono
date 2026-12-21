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
 * The coach cannot log a meal, and on 21/12 it told an athlete it had: the server now answers such a message
 * itself, with a link that opens the meal sheet with the athlete's words already typed. A question is not a meal.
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

    private final ChatMessageRepository messages;

    public MealMention(ChatMessageRepository messages) {
        this.messages = messages;
    }

    /** The meal in this message, as the athlete wrote it, or empty when it is not one or is a question. */
    public static Optional<String> of(String message) {
        if (message == null || message.isBlank() || message.contains("?")) {
            return Optional.empty();
        }
        for (Pattern said : SAID) {
            Matcher found = said.matcher(message);
            if (found.find()) {
                String food = WHERE.matcher(found.group("food").strip()).replaceAll("").strip()
                        .replaceAll("[,:\\-–]+$", "").strip();
                if (food.length() < 2 || NOT_FOOD.contains(firstWord(food))) {
                    return Optional.empty();
                }
                return Optional.of(food.length() <= TextLimits.MEAL_TEXT ? food : food.substring(0, TextLimits.MEAL_TEXT));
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

    private static String firstWord(String food) {
        String lower = food.toLowerCase(Locale.ROOT);
        if (lower.startsWith("a lot")) {
            return "a lot";
        }
        int space = lower.indexOf(' ');
        return space < 0 ? lower : lower.substring(0, space);
    }
}
