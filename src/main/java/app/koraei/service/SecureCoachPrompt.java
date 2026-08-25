package app.koraei.service;

import java.util.regex.Pattern;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import app.koraei.dto.CoachTones;

/**
 * Production prompt boundary layered over the historical coach prompt.
 *
 * <p>The base prompt still documents an older behaviour where the model could rewrite or close
 * persistent notes. The reviewed AI catalogue no longer exposes those mutations. This primary bean
 * removes that stale capability instruction from every system prompt until the base prompt is
 * simplified in place, keeping production behaviour fail-safe without duplicating the full prompt.
 */
@Service
@Primary
public class SecureCoachPrompt extends CoachPrompt {

    private static final Pattern MUTATING_NOTE_RULE = Pattern.compile(
            "(?s)2b\\. AND KEEP THOSE NOTES HONEST OVER TIME\\..*?(?=2c\\. AND ASK, when the time says to\\.)");

    private static final String READ_ONLY_NOTE_RULE = """
            2b. EXISTING NOTES ARE READ-ONLY TO YOU. You may search them and you may append a new
               note only from words the athlete has just written, but you cannot rewrite, close or
               delete an existing note. If the athlete says an old note is no longer true or needs
               changing, acknowledge that and call suggestSections with NOTES so they can review it
               themselves. Never treat an outdated note as current after the athlete has corrected
               it in the present conversation.
            """;

    @Override
    public String systemPrompt() {
        return secure(super.systemPrompt());
    }

    @Override
    public String systemPrompt(CoachTones tones) {
        return secure(super.systemPrompt(tones));
    }

    private static String secure(String prompt) {
        String secured = MUTATING_NOTE_RULE.matcher(prompt).replaceFirst(READ_ONLY_NOTE_RULE);
        if (secured.contains("closeAthleteNote") || secured.contains("updateAthleteNote")) {
            throw new IllegalStateException("Unsafe note-mutation tool instruction remains in coach prompt");
        }
        return secured;
    }
}
