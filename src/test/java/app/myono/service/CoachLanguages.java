package app.myono.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import app.myono.model.SupportedLanguage;

/**
 * An {@link AthleteLanguage} for tests that are not about language.
 *
 * <p>Every prompt in this application now carries an instruction naming the athlete's chosen
 * language, and the tests around those prompts are checking other things — that the rules survived
 * an edit, that the budget was consulted, that a failure is handled. They should not have to build
 * an account row to say so.
 *
 * <p>The instruction is empty rather than a sentence, so a snapshot test of a prompt still sees
 * exactly the prompt its subject wrote. That the instruction is present at all is asserted where it
 * belongs, in the tests about language.
 */
final class CoachLanguages {

    private CoachLanguages() {
    }

    /** English, contributing nothing to any prompt. */
    static AthleteLanguage englishSpeaker() {
        return speaking(SupportedLanguage.ENGLISH);
    }

    static AthleteLanguage speaking(SupportedLanguage language) {
        AthleteLanguage stub = mock(AthleteLanguage.class);
        when(stub.of(any())).thenReturn(language);
        // Both overloads: a mock returns null for an unstubbed String, and a null concatenated into
        // a system prompt is the four letters "null" sent to the provider.
        when(stub.instructionFor(any(UUID.class))).thenReturn("");
        when(stub.instructionFor(any(SupportedLanguage.class))).thenReturn("");
        when(stub.answerInstructionFor(any(SupportedLanguage.class))).thenReturn("");
        return stub;
    }
}
