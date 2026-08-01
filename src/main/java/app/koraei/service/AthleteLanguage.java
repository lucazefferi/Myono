package app.koraei.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.model.SupportedLanguage;
import app.koraei.repository.UserAccountRepository;

/**
 * Which language to write to this athlete in, and the line that tells the model so.
 *
 * <p>It exists because the coach was answering in English to somebody using the application in
 * Italian. The chat had always got away with it — its prompt said "reply in the language the
 * athlete writes in", and an Italian question is an unmistakable hint — but everything the coach
 * writes unprompted has no athlete sentence to take the hint from. The advice under the dashboard
 * boxes, the nightly observation, the reading of a finished session: all of them are generated from
 * a list of numbers and a prompt written in English, and English is what came back.
 *
 * <p>"Reply in the language they write in" is the wrong rule anyway. The athlete has chosen a
 * language for the interface; that choice is the answer, and it does not stop being the answer
 * because they typed one word of English into the box. So the instruction is explicit and comes
 * from the stored preference.
 *
 * <p>One primary-key read per model call. Next to a completion that is nothing, and paying it here
 * means no caller can forget: {@link OneShotCoach} applies this to every prompt it sends, which is
 * every feature that writes prose without a conversation behind it.
 */
@Service
public class AthleteLanguage {

    private final UserAccountRepository users;

    public AthleteLanguage(UserAccountRepository users) {
        this.users = users;
    }

    /** The athlete's chosen language, or English when the account cannot be read. */
    @Transactional(readOnly = true)
    public SupportedLanguage of(UUID userId) {
        return users.findById(userId)
                .map(account -> account.getPreferredLanguage())
                .orElse(SupportedLanguage.DEFAULT);
    }

    /**
     * The instruction to append to a system prompt.
     *
     * <p>First and last, deliberately: it is prepended by the callers here <em>and</em> the rules
     * they carry end with it, because a single line buried in the middle of a long prompt is the
     * one a model drops. Naming the language in English keeps the instruction itself unambiguous
     * to the model regardless of what it is being asked to produce.
     */
    public String instructionFor(UUID userId) {
        return instructionFor(of(userId));
    }

    /** The same instruction for a language already resolved, so a caller reads the row once. */
    public String instructionFor(SupportedLanguage language) {
        return "\nLANGUAGE: write your entire answer in " + nameOf(language)
                + ". This is the language the athlete chose for the application. Use it even when"
                + " the figures, the labels or the athlete's own words are in another language.\n";
    }

    /** The language's English name, which is how a model is reliably told which one to use. */
    private static String nameOf(SupportedLanguage language) {
        return switch (language) {
            case ITALIAN -> "Italian";
            case ENGLISH -> "English";
        };
    }
}
