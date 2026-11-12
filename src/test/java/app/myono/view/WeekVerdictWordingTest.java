package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "Restano 1 sedute", which is not Italian.
 *
 * <p>Reported from production with a screenshot of the home. The verdict under the week strip counts
 * things, and a count reaches one on the last day of nearly every week — so the sentence an athlete
 * sees most often was the broken one.
 *
 * <p>Fixed in the bundle rather than in Java, with {@code MessageFormat}'s choice format, because
 * the agreement is a property of the language and not of the arithmetic: English needs a different
 * split ("1 session" against "1 sessions") and a third language would need a third. A translator
 * editing the bundle can get it right without anybody touching a class.
 *
 * <p>Read through {@link ResourceBundle} and formatted for real, not matched against the pattern:
 * a choice format that is subtly malformed throws at render time and looks fine in a diff.
 *
 * <p>The keys have changed twice and the fault has not, so the test follows the keys. First when the
 * page went down to one verdict; then when the sentence itself was removed — <i>"elimina il commento
 * sotto al calendario e sostituiscilo col reminder del prossimo evento salvato... l'utente vede già
 * cosa manca e cosa no"</i> — which took {@code week.verdict.left.*} with it.
 *
 * <p><b>Deleting this test along with those keys was the wrong move available.</b> The defect is not
 * a property of that sentence; it is a property of every counted phrase in the bundles. Rehoming it
 * found two live ones with exactly the fault: <i>"fra 1 giorni"</i>, which the new reminder prints
 * the day before a race — the day it is read most — and <i>"Corsa 1 sedute"</i> in the summary the
 * coach shows before changing a weekly target.
 */
class WeekVerdictWordingTest {

    private static final Locale IT = Locale.of("it");

    private static String render(Locale locale, String key, Object... arguments) {
        String pattern = ResourceBundle.getBundle("messages", locale).getString(key);
        return new MessageFormat(pattern, locale).format(arguments);
    }

    /** Il bersaglio settimanale nel riassunto che il coach mostra prima di cambiarlo. */
    @Test
    @DisplayName("one session a week reads \"1 seduta\", never \"1 sedute\"")
    void italianAgreesInTheSingular() {
        assertThat(render(IT, "chat.action.summary.sessions", 1))
                .isEqualTo("1 seduta");

        assertThat(render(IT, "chat.action.summary.sessions", 3))
                .as("and the plural branch still prints the figure - a choice written as"
                        + " \"1<sedute\" is grammatical and silently loses the number")
                .isEqualTo("3 sedute");
    }

    /** English splits in a different place, which is the whole reason this lives in the bundles. */
    @Test
    @DisplayName("English agrees on its own terms")
    void englishAgreesToo() {
        assertThat(render(Locale.ENGLISH, "chat.action.summary.sessions", 1))
                .isEqualTo("1 session");

        assertThat(render(Locale.ENGLISH, "chat.action.summary.sessions", 2))
                .isEqualTo("2 sessions");
    }

    /**
     * E i giorni che mancano alla prossima data segnata, che e' la frase piu' letta delle due.
     *
     * <p>Il promemoria sotto la striscia dice quanto manca alla gara, quindi passa per "1" il giorno
     * prima — e "fra 1 giorni" sarebbe li', sulla home, proprio il giorno in cui quella riga la si
     * guarda. Il passato ha lo stesso scatto un giorno dopo.
     */
    @Test
    @DisplayName("the day before a race reads \"fra 1 giorno\", and the day after \"1 giorno fa\"")
    void theCountdownAgreesInBothDirections() {
        assertThat(render(IT, "event.away.ahead", 1)).isEqualTo("fra 1 giorno");
        assertThat(render(IT, "event.away.ahead", 23)).isEqualTo("fra 23 giorni");
        assertThat(render(IT, "event.away.past", 1)).isEqualTo("1 giorno fa");
        assertThat(render(IT, "event.away.past", 4)).isEqualTo("4 giorni fa");

        assertThat(render(Locale.ENGLISH, "event.away.ahead", 1)).isEqualTo("in 1 day");
        assertThat(render(Locale.ENGLISH, "event.away.ahead", 23)).isEqualTo("in 23 days");
        assertThat(render(Locale.ENGLISH, "event.away.past", 1)).isEqualTo("1 day ago");
    }

    /**
     * And the finished week is the sentence the athlete themselves picked.
     *
     * <p>It was on the page already, printed by the card below the strip, next to a contradicting
     * one printed by the strip: <i>"e' corretto quello sotto"</i>. Kept word for word so the fix is
     * the one that was asked for.
     */
    @Test
    @DisplayName("a met week keeps the wording that was chosen for it")
    void theCompleteWeekKeepsItsWords() {
        assertThat(render(IT, "week.verdict.complete"))
                .isEqualTo("La settimana è completa. Tutto il resto è in più.");
    }

    /**
     * Scan S-069: «1 esercizi · 3 serie» sotto una scheda con un esercizio solo, e con lei le due
     * sorelle che contavano allo stesso modo - gli esercizi di oggi sulla carta palestra e il totale
     * degli allenamenti nello storico. Lo zero ha un ramo suo: senza, un choice che parte da
     * {@code 1#} manda lo zero nel primo ramo e una scheda vuota dice «1 esercizio».
     */
    @Test
    @DisplayName("one exercise reads \"1 esercizio\", none reads \"0 esercizi\"")
    void theExercisesAgree() {
        assertThat(render(IT, "plan.exerciseSets", 1, 3)).isEqualTo("1 esercizio · 3 serie");
        assertThat(render(IT, "plan.exerciseSets", 4, 12)).isEqualTo("4 esercizi · 12 serie");
        assertThat(render(IT, "plan.exerciseSets", 0, 0)).isEqualTo("0 esercizi · 0 serie");
        assertThat(render(IT, "plan.exerciseCount", 1)).isEqualTo("1 esercizio");
        assertThat(render(IT, "history.count", 1)).isEqualTo("1 allenamento in totale");
        assertThat(render(IT, "history.count", 0)).isEqualTo("0 allenamenti in totale");
        assertThat(render(Locale.ENGLISH, "plan.exerciseSets", 1, 1)).isEqualTo("1 exercise · 1 set");
        assertThat(render(Locale.ENGLISH, "history.count", 2)).isEqualTo("2 workouts in total");
    }

    /**
     * La riga-piega del giorno prima sulla carta «Ultima sessione» (27/09): «Giovedì 24 settembre · 1
     * allenamento». Era «Altri 1», che non accordava niente perché non diceva di cosa; ora dice
     * «allenamento», e un giorno con un allenamento solo è il caso di tutti i giorni. Dal 04/10 dice
     * «attività»: il giorno prima può essere quello di una gara, e la sezione si chiama «Attività recenti».
     */
    @Test
    @DisplayName("the day before on the home card reads \"1 attività\", and \"2 attività\"")
    void theDayBeforeAgrees() {
        assertThat(render(IT, "lastSession.before.count", 1)).isEqualTo("1 attività");
        assertThat(render(IT, "lastSession.before.count", 2)).isEqualTo("2 attività");
        assertThat(render(Locale.ENGLISH, "lastSession.before.count", 1)).isEqualTo("1 activity");
        assertThat(render(Locale.ENGLISH, "lastSession.before.count", 3)).isEqualTo("3 activities");
    }

    /**
     * La parola sotto «3 / 15» nella testata del tracker (taglio 4b, 26/09): contata sul totale, in
     * tutte e due le lingue. In inglese «1 / 1 sets» era l'errore di prima, e con zero serie (la scheda
     * svuotata) un choice che parte da {@code 1#} avrebbe detto «0 / 0 set» (critica del server, E10).
     */
    @Test
    @DisplayName("the sets under the head counter agree with the total, zero included")
    void theHeadCounterAgrees() {
        assertThat(render(IT, "session.sets.label", 0)).isEqualTo("serie");
        assertThat(render(IT, "session.sets.label", 1)).isEqualTo("serie");
        assertThat(render(IT, "session.sets.label", 15)).isEqualTo("serie");
        assertThat(render(Locale.ENGLISH, "session.sets.label", 0)).isEqualTo("sets");
        assertThat(render(Locale.ENGLISH, "session.sets.label", 1)).isEqualTo("set");
        assertThat(render(Locale.ENGLISH, "session.sets.label", 15)).isEqualTo("sets");
    }
}
