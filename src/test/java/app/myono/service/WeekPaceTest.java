package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The rule that decides whether "in ritardo" is a true thing to say.
 *
 * <p>Reported from production, in the plainest possible terms: <i>"Come porcoddio faccio ad essere in
 * ritardo alla corsa se è lunedì e oggi era un programma pesi, che ho fatto??"</i> The card had
 * written <i>"Sei in ritardo sulla corsa, e questo potrebbe costarti nel lungo periodo"</i> on day one
 * of seven, to somebody who had done exactly what that day asked of them.
 *
 * <p>He is right and the application was wrong in a way no amount of prompt wording would have fixed:
 * the coach was handed "0 of 25 km" and left to decide what it meant. A fraction of a week says
 * nothing until you know how much of the week was available. So the judgement moved into code, and
 * this is it — three states, and the arithmetic that separates them.
 */
class WeekPaceTest {

    /**
     * The reported case. Monday, seven days left, running not booked yet.
     *
     * <p>Whatever else is true, this may not come out as BEHIND — and it must not depend on how many
     * kilometres are outstanding, because on a Monday every kilometre of the week is outstanding.
     */
    @Test
    @DisplayName("a Monday with nothing booked is unplanned, never late")
    void mondayIsNeverLate() {
        assertThat(WeekPace.of(1, 7)).isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(2, 7)).isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(2, 7).isLate()).isFalse();
    }

    @Test
    @DisplayName("everything booked is on track, whatever day it is")
    void nothingOutstandingIsOnTrack() {
        assertThat(WeekPace.of(0, 7)).isEqualTo(WeekPace.COVERED);
        assertThat(WeekPace.of(0, 1)).isEqualTo(WeekPace.COVERED);
        assertThat(WeekPace.of(0, 1).isLate()).isFalse();
    }

    /**
     * Late is arithmetic that does not fit, and nothing else.
     *
     * <p>Two disciplines with one day left cannot both happen, so that is genuinely behind. Two with
     * two days left is one each: tight, possible, and calling it late would be the same mistake in a
     * smaller size.
     */
    @Test
    @DisplayName("late is more disciplines outstanding than days remaining")
    void lateIsWhenItDoesNotFit() {
        assertThat(WeekPace.of(2, 2))
                .as("exactly enough days is one session each, which fits")
                .isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(3, 2)).isEqualTo(WeekPace.BEHIND);
        assertThat(WeekPace.of(3, 2).isLate()).isTrue();
    }

    /**
     * Sunday, with something still outstanding.
     *
     * <p>Una disciplina sola e un giorno davanti è l'ultima occasione, non una causa persa: ci sta, e
     * l'atleta deve sentirsi dire che può ancora farlo.
     *
     * <p><b>Ma due discipline in una sera no, e questo è il quarto stato.</b> Riferito così: <i>"un
     * allenamento saltato va considerato per ciò che è, saltato, ma non necessariamente deve essere
     * recuperato — sennò, se salto tutti gli allenamenti, domenica mi direbbe di fare tre sedute di
     * palestra, sei km di camminata e venti di corsa per chiudere la settimana?"</i> Con tre stati la
     * risposta era sì: {@code BEHIND} invita a <i>"nominare cosa tagliare"</i>, che di mercoledì è il
     * consiglio giusto e di domenica sera è una lista della spesa.
     */
    @Test
    @DisplayName("l'ultimo giorno vale come giorno, ma non ci stanno due discipline")
    void theLastDayCounts() {
        assertThat(WeekPace.of(1, 1))
                .as("una cosa sola nell'ultimo giorno ci sta, ed è l'ultima occasione")
                .isEqualTo(WeekPace.NOT_PLANNED);
        assertThat(WeekPace.of(2, 1))
                .as("due no, e li' non c'e' piu' niente da tagliare: la settimana chiude sotto")
                .isEqualTo(WeekPace.CLOSING_SHORT);
        assertThat(WeekPace.of(1, 0)).isEqualTo(WeekPace.CLOSING_SHORT);
    }

    /**
     * I due stati che non stanno insieme, e perché sono due.
     *
     * <p>{@code BEHIND} e {@code CLOSING_SHORT} nascono dalla stessa aritmetica — non ci sta — e
     * portano a due consigli opposti. Confonderli è come è nato il difetto: la sottrazione non sa che
     * giorno è.
     */
    @Test
    @DisplayName("in ritardo e settimana che chiude sotto non sono la stessa cosa")
    void behindAndClosingShortAreDifferentAdvice() {
        assertThat(WeekPace.of(3, 2)).isEqualTo(WeekPace.BEHIND);
        assertThat(WeekPace.of(3, 2).isLate()).isTrue();

        assertThat(WeekPace.of(3, 1)).isEqualTo(WeekPace.CLOSING_SHORT);
        assertThat(WeekPace.of(3, 1).isLate())
                .as("a settimana finita non si e' \"in ritardo\": si e' arrivati dove si e' arrivati")
                .isFalse();
    }
}
