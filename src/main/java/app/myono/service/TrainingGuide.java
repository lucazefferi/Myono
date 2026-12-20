package app.myono.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Set;

import app.myono.model.SportType;

/**
 * The training guide the model reads when it reads the plan's box (20/12, Luca: «il nucleo (CORE.md) e il modulo della corsa
 * (MODULO-CORSA.md) devono entrare nel suo prompt»): {@code docs/prodotto/allenamento/CORE.md} and {@code MODULO-CORSA.md},
 * put in the jar by the build ({@code pom.xml}, under {@code guida/}) and never copied, so the text the team edits is the
 * text the model reads.
 *
 * <p>Read once, when the class loads, and {@link PlanNoteReader} loads it at start-up: a jar without them does not start,
 * rather than send a plan's box without the guide.
 * The guide is reference, not the task: its own section on the answer (a JSON plan, {@code rules_applied}, the tone) is
 * for a model that writes the whole plan, and here Java writes the weeks ({@link PlanWriter}), so the frame says so.
 */
public final class TrainingGuide {

    /** Where the build puts the two files in the jar ({@code pom.xml}). */
    private static final String IN_THE_JAR = "guida/";

    /** The guide's core, common to every discipline. */
    static final String CORE = load("CORE.md");

    /** The running module, next to the core. */
    static final String RUNNING = load("MODULO-CORSA.md");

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
