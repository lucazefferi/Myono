package app.myono.service;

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
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");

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
     * The workout on top of the card, and nothing else.
     *
     * <p>Until 02/12 this card read the whole day and the balance between disciplines. Since the card is written only by
     * «Valuta questo allenamento», it assesses that workout (Luca: «il box dell'allenamento deve solo e esclusivamente
     * valutare quello che ho fatto in quell'allenamento»): a second workout on the same day only where it explains this
     * one, and the balance across disciplines is the headline's, which sees them all.
     */
    @Test
    @DisplayName("the last-session card assesses the workout on top, and a second one only to explain it")
    void theRecentCardReadsTheWorkoutOnTop() throws IOException {
        String source = source();

        assertThat(source).contains("THE WORKOUT ON TOP OF THE CARD, and NOTHING ELSE");
        assertThat(source)
                .as("two workouts on one day: the one on top, the other only where it explains it")
                .contains("assess the one on top; the other only where it explains this one");
    }

    /**
     * And the facts to obey it with.
     *
     * <p>A rule without the data produces a coach apologising that it cannot be specific. The
     * section now carries every session of today, with the days before it as context.
     */
    @Test
    @DisplayName("the card is given the workout it assesses, with the athlete's zone and today")
    void theSectionCarriesTheWholeDay() throws IOException {
        String source = source();

        assertThat(source).contains("SECTION: THE WORKOUT TO ASSESS");
        assertThat(source)
                .as("con il fuso e la data di oggi: l'istante da solo si legge in UTC, e la seduta"
                        + " della sera prima diventa quella di stamattina")
                // Dal 25/09 con i loro lap (appendSessions, TheCoachReadsTheLapsTest): il fuso e la
                // data di oggi passano ancora, ed è questo che la riga tiene.
                .contains("appendSessions(text, userId, List.of(workout), 1, zone, today);");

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
                .as("without the earlier ones the workout is a report rather than coaching")
                .contains("THEIR EARLIER SESSIONS OF THE SAME SPORT");
        assertThat(source)
                .as("the workout's day is the athlete's day, not the server's")
                .contains("LocalDate day = workout.startTime().atZone(zone).toLocalDate();");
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
