package app.myono.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Set;

import app.myono.model.SportType;

/**
 * The training guide the model reads: {@code docs/prodotto/allenamento/CORE.md} with {@code MODULO-CORSA.md} when it reads
 * the plan's box (20/12, Luca: «il nucleo (CORE.md) e il modulo della corsa (MODULO-CORSA.md) devono entrare nel suo
 * prompt»), with {@code MODULO-PALESTRA.md} when it designs gym cards (21/12: the module took the place of the rules
 * written in Java), and the running module again when it writes a run card ({@link RunDesigner}, 21/12). Since 28/12 with
 * the modules of its disciplines when it reads a whole new plan ({@link PlanReviewer}). Put in the jar
 * by the build ({@code pom.xml}, under {@code guida/}) and never copied, so the text the team edits is the text the model
 * reads.
 *
 * <p>Read once, when the class loads, and {@link PlanNoteReader} and {@link GymDesigner} load it at start-up: a jar without
 * them does not start, rather than send a prompt without the guide.
 * The core's own section on the answer (a JSON plan, {@code rules_applied}, the tone) is for a model that writes a whole
 * plan: the frames say what each answer is instead.
 */
public final class TrainingGuide {

    /** Where the build puts the two files in the jar ({@code pom.xml}). */
    private static final String IN_THE_JAR = "guida/";

    /** The guide's core, common to every discipline. */
    static final String CORE = load("CORE.md");

    /** The running module, next to the core. */
    static final String RUNNING = load("MODULO-CORSA.md");

    /** The gym module: Myono's rules for designing a gym card, next to the core. */
    static final String GYM = load("MODULO-PALESTRA.md");

    /** The disciplines the running module is for: a plan without one of them reads its box without the guide. */
    static final Set<SportType> RUNS = Set.of(SportType.RUNNING, SportType.TRAIL);

    private TrainingGuide() {
    }

    /** Whether a plan with these disciplines runs: then its box is read with the core and the running module. */
    public static boolean forRunning(Collection<SportType> sports) {
        return sports != null && sports.stream().anyMatch(RUNS::contains);
    }

    /**
     * The core and the running module, framed as the reference they are: what a plan of Myono follows, for reading what the
     * athlete's words mean, with the answer left to the instructions after it.
     */
    static String running() {
        return """
                MYONO'S TRAINING GUIDE - the rules Myono's running plans follow, for you to understand what the athlete's
                words mean for a plan (which hard runs they name, what a heavy day is). It is reference, not your task:
                the application writes the weeks with these rules. Its section on the output (a JSON plan,
                rules_applied, warnings, the tone) is not for you: your answer is only the JSON asked after the guide.

                """ + CORE.strip() + "\n\n" + RUNNING.strip() + "\n\nEND OF THE GUIDE.\n\n";
    }

    /**
     * The core and the running module for a single run card (21/12): the sessions, their limits and the athlete's level
     * come from the guide, while the zones stay names and the answer stays the JSON asked before it.
     */
    static String runCard() {
        return """

                MYONO'S RUNNING GUIDE - the head coach's rules. Build the session by them: its catalogue of sessions,
                the limits of a single session and of the athlete's level, the method that suits them. The core's safety
                section always applies. Its sections on the output (a JSON plan, rules_applied, warnings, paces or heart
                rates) are not for you: name the zones listed above and answer only with the JSON asked above.

                """ + CORE.strip() + "\n\n" + RUNNING.strip() + "\n\nEND OF THE GUIDE.\n";
    }

    /**
     * The core and the gym module, framed as the rules the coach designs every card by: the module wins on numbers, the
     * core's safety always, and the answer is only the JSON asked before the guide.
     */
    static String gym() {
        return """

                HOW MYONO TRAINS IN THE GYM - the head coach's rules. Design every card by them. The core is common to
                every discipline; the gym module after it says what changes in the gym and wins on every number, while
                the core's safety section always applies. The core's section on the output (a JSON plan, rules_applied,
                warnings, three forms of intensity, an alternative) is not for you: your answer is only the JSON above.

                """ + CORE.strip() + "\n\n" + GYM.strip() + "\n\nEND OF THE RULES.\n";
    }

    /**
     * The core with the modules of the plan's disciplines, framed for the coach that reads a whole new plan ({@link PlanReviewer},
     * 28/12): the rules it is checked by, with the answer left to the task after it.
     */
    static String review(boolean runs, boolean gym) {
        return """
                MYONO'S TRAINING GUIDE - the head coach's rules, the ones a plan of Myono is checked by. The core is common to
                every discipline; a module says what changes in its own and wins on numbers, while the core's safety section
                always applies. The sections on the output (a JSON plan, rules_applied, warnings, the tone) are not for you:
                your answer is only the JSON asked after the guide.

                """ + CORE.strip() + (runs ? "\n\n" + RUNNING.strip() : "") + (gym ? "\n\n" + GYM.strip() : "")
                + "\n\nEND OF THE GUIDE.\n";
    }

    private static String load(String name) {
        String path = IN_THE_JAR + name;
        try (InputStream in = TrainingGuide.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("The training guide is missing from the jar: " + path
                        + " (pom.xml copies it from docs/prodotto/allenamento)");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException("The training guide could not be read: " + path, e);
        }
    }
}
