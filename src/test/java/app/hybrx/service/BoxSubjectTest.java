package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Each card talks about what it is, and the recent-workouts card talks about the whole day.
 *
 * <p>Two reports, one cause. The gym schedules card was explaining running cadence, and the
 * recent-workouts card discussed a walk as though the gym session two hours earlier had not
 * happened.
 *
 * <p>The cadence one was structural and mine. The rule telling the coach to read the technical
 * figures against the athlete's complaints lives in the shared rules, so it applies to every card —
 * and running is the discipline that arrives with figures, so every card drifted onto it. The fix is
 * not to weaken that rule, which is the reason the coaching is worth reading; it is to bound it, by
 * having each card state its own subject beside its own facts, where an instruction about a section
 * belongs and where it cannot leak into the others.
 */
class BoxSubjectTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    /** The rule travels with the facts, not with the shared rules that leaked. */
    @Test
    @DisplayName("every card is told what it is about, beside its own figures")
    void everyCardStatesItsSubject() throws IOException {
        String source = source();

        assertThat(source).contains("text.append(subjectRuleFor(box));");
        assertThat(source).contains("THIS CARD IS ABOUT");
        assertThat(source)
                .as("and why staying inside it is the point")
                .contains("every other subject has a card of its own");
    }

    /**
     * The reported one, in the strongest terms the prompt allows.
     *
     * <p>An athlete opening the gym schedules wants to know which schedule to do. Cadence is
     * genuinely useful and belongs on the card about running.
     */
    @Test
    @DisplayName("the gym schedules card is forbidden from discussing running")
    void theGymCardStaysOnGymTraining() throws IOException {
        String source = source();

        assertThat(source).contains("GYM TRAINING and nothing else");
        assertThat(source)
                .as("named specifically, because these are the three it kept reaching for")
                .contains("not pace, not cadence, not stride length");
        assertThat(source)
                .as("and told where that subject does belong, so the rule is a redirection")
                .contains("Running has its own card");
    }

    /**
     * The whole day, and the balance between disciplines.
     *
     * <p>Both halves of what was asked for: the card must read the day rather than the newest row,
     * and it is the card where the split across disciplines belongs — it is the only one that sees
     * them all, so nowhere else can say "too much running and no lifting".
     */
    @Test
    @DisplayName("the recent-workouts card reads the day and the balance between disciplines")
    void theRecentCardReadsTheWholeDay() throws IOException {
        String source = source();

        assertThat(source)
                .as("two sessions in a day are one day's training")
                .contains("they are one day's training and you talk about the day");
        assertThat(source)
                .as("the general reading asked for, placed where it can be made")
                .contains("BALANCE BETWEEN DISCIPLINES");
        assertThat(source)
                .as("and it is related to rest and to the week, not described in isolation")
                .contains("the rest taken before");
    }

    /**
     * And the facts to obey it with.
     *
     * <p>A rule without the data produces a coach apologising that it cannot be specific. The
     * section now carries every session of today, with the days before it as context.
     */
    @Test
    @DisplayName("the card is given all of today's sessions, and the days before as context")
    void theSectionCarriesTheWholeDay() throws IOException {
        String source = source();

        assertThat(source).contains("SECTION: everything the athlete trained today (");
        assertThat(source)
                .as("con il fuso e la data di oggi: l'istante da solo si legge in UTC, e la seduta"
                        + " della sera prima diventa quella di stamattina")
                // Dal 25/09 con i loro lap (appendSessions, TheCoachReadsTheLapsTest): il fuso e la
                // data di oggi passano ancora, ed è questo che la riga tiene.
                .contains("appendSessions(text, userId, todays, todays.size(), zone, today);");

        assertThat(source)
                .as("gli esercizi stanno nel contesto CONDIVISO: la frase sotto l'anello viene dalla"
                        + " scheda del carico, che le righe dell'ultima seduta non le vede mai")
                .contains("appendWhatWasTrained(text, userId, now);")
                // Le sedute si chiedono al servizio delle sedute. L'aggancio passando dalle
                // attivita' e' stato provato in due modi e non ha mai portato niente al prompt.
                .contains("workouts.recent(userId)")
                // Un pezzo che sta dentro a un solo letterale: la frase intera e' spezzata dalla
                // concatenazione, e cercarla per esteso non la trova mai.
                .contains("JUDGE A GYM SESSION FROM THESE EXERCISES");

        assertThat(source)
                .as("la scheda sotto l'anello commenta sempre la settimana, non si riduce a un"
                        + " ordine: la modifica ha un riquadro suo")
                .contains("ALWAYS comment on the week and on what is planned for today")
                .doesNotContain("Consiglio del coach:");
        assertThat(source)
                .as("i giorni intorno a oggi, in tutte e due le direzioni: ieri le gambe, sabato la"
                        + " gara")
                .contains("READ THE DAYS AROUND TODAY")
                .contains("FORWARDS: a race");
        assertThat(source)
                .as("without context the day is a report rather than coaching")
                .contains("The sessions before today, for context:");
        assertThat(source)
                .as("today is the athlete's day, not the server's")
                .contains("session.startTime().atZone(zone).toLocalDate().equals(today)");
    }

    /**
     * The eating card does not become a training card.
     *
     * <p>It is given the planned and completed training on purpose — that is what makes its advice
     * specific — and the risk of handing a card facts about another subject is that it starts
     * advising on it.
     */
    @Test
    @DisplayName("training is context on the eating card, never the subject")
    void theEatingCardStaysOnEating() throws IOException {
        assertThat(source())
                .contains("Training is context\n                    here, never the subject");
    }
}
