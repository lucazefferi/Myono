package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La barra dell'attesa dice il lavoro vero</b> (05/12, Luca: <i>«una barra con percentuale che cresce ma che rispecchi
 * davvero il lavoro dietro»</i>). I passi li dice {@link GymDesigner}, dentro a un passo si stima sul tempo misurato; la barra
 * non torna indietro, non arriva a 100 prima della fine, e una parte tornata la fa salire. Un orologio finto, di secondi.
 */
class GymProgressTest {

    private final AtomicLong now = new AtomicLong();

    @BeforeEach
    @AfterEach
    void startingTimings() {
        GymProgress.forgetTheTimings();
    }

    private void after(double seconds) {
        now.addAndGet((long) (seconds * 1_000_000_000L));
    }

    private GymProgress progress(boolean counts) {
        return new GymProgress(now::get, counts);
    }

    @Test
    @DisplayName("il passo è quello vero, e la barra sale con lui")
    void theStepIsTheRealOne() {
        GymProgress progress = progress(false);
        assertThat(progress.shown().step()).isEqualTo(GymProgress.Step.PROFILE);
        progress.shape(true, true);
        progress.planning();
        after(10);
        GymProgress.Shown planning = progress.shown();
        assertThat(planning.step()).isEqualTo(GymProgress.Step.PLAN);
        progress.writing(2);
        GymProgress.Shown writing = progress.shown();
        assertThat(writing.step()).isEqualTo(GymProgress.Step.WRITE);
        assertThat(writing.percent()).isGreaterThan(planning.percent());
        assertThat(writing.countsParts()).isTrue();
        progress.checking();
        assertThat(progress.shown().percent()).isGreaterThan(writing.percent());
    }

    /** The coach reading the plan (28/12) is the last stretch of the bar, or the whole of it for a plan with no card to write. */
    @Test
    @DisplayName("il piano riletto è l'ultimo tratto della barra, o tutta la barra se non ci sono schede da scrivere")
    void theCoachReadingThePlanHasItsStretch() {
        GymProgress alone = GymProgress.forAPlan(now::get, false, true);
        assertThat(alone.shown().percent()).isZero();
        alone.reviewing();
        after(1);
        assertThat(alone.shown().percent()).as("nessuna scheda da scrivere: la barra parte da zero").isLessThan(20);
        after(19);
        assertThat(alone.shown().step()).isEqualTo(GymProgress.Step.REVIEW);
        assertThat(alone.shown().percent()).as("il passo è tutta la barra").isGreaterThan(60).isLessThan(100);
        assertThat(alone.shown().said().key()).isEqualTo("plan.wait.step.REVIEW");

        GymProgress both = GymProgress.forAPlan(now::get, true, true);
        both.shape(true, true);
        both.writing(2);
        both.partDone();
        both.partDone();
        both.checking();
        after(60);
        assertThat(both.shown().percent()).as("le schede ci sono, il piano è ancora da rileggere").isLessThan(80);
        both.reviewing();
        after(20);
        assertThat(both.shown().percent()).isGreaterThan(85);

        GymProgress unread = GymProgress.forAPlan(now::get, true, false);
        unread.shape(true, true);
        unread.writing(2);
        unread.partDone();
        unread.partDone();
        unread.checking();
        after(60);
        assertThat(unread.shown().percent()).as("nessuno la rilegge: le schede sono tutta la barra").isGreaterThan(90);
    }

    /**
     * Luca, 18/12: <i>«spiegare quello che sta facendo, tipo "leggo il tuo profilo" "verifico i tuoi infortuni" "leggo le tue
     * indicazioni" [...] Così fa capire all'utente che c'è lavoro dietro»</i>. Only what the designer really does is said, and
     * each sentence stays at least {@link GymProgress#SAID_FOR} on the screen, in the order it was done.
     */
    @Test
    @DisplayName("le frasi vere, nell'ordine in cui il lavoro è fatto, ognuna a schermo almeno qualche secondo")
    void theSentencesAreTheWorkDone() {
        GymProgress progress = progress(false);
        assertThat(progress.shown().said()).as("nothing said yet").isNull();
        progress.say("plan.wait.say.profile");
        progress.say("plan.wait.say.minding", "knee", "calf");
        progress.say("plan.wait.say.words");
        assertThat(progress.shown().said().key()).as("the first, done in a moment, is still shown").isEqualTo("plan.wait.say.profile");
        after(GymProgress.SAID_FOR + 0.1);
        GymProgress.Said minding = progress.shown().said();
        assertThat(minding.key()).isEqualTo("plan.wait.say.minding");
        assertThat(minding.areas()).containsExactly("knee", "calf");
        after(GymProgress.SAID_FOR + 0.1);
        assertThat(progress.shown().said().key()).isEqualTo("plan.wait.say.words");
        after(60);
        assertThat(progress.shown().said().key()).as("the last stays until another comes").isEqualTo("plan.wait.say.words");
    }

    @Test
    @DisplayName("una parte tornata alza la barra anche se il tempo non è passato")
    void aPartDoneRaisesTheFloor() {
        GymProgress progress = progress(false);
        progress.shape(true, true);
        progress.planning();
        progress.writing(2);
        int before = progress.shown().percent();
        progress.partDone();
        GymProgress.Shown after = progress.shown();
        assertThat(after.percent()).isGreaterThan(before);
        assertThat(after.partsDone()).isEqualTo(1);
    }

    @Test
    @DisplayName("ferma in un passo lungo, la barra non arriva a 100 e non torna indietro")
    void neverHundredBeforeTheEndAndNeverBack() {
        GymProgress progress = progress(false);
        progress.writing(1);
        after(100_000);
        int stuck = progress.shown().percent();
        assertThat(stuck).isLessThan(100);
        // Una scrittura rifatta riparte, la barra no.
        progress.writing(1);
        assertThat(progress.shown().percent()).isGreaterThanOrEqualTo(stuck);
        assertThat(progress.shown().fill() % 5).isZero();
        GymProgress.during(progress, () -> null);
        assertThat(progress.shown().percent()).isEqualTo(100);
    }

    @Test
    @DisplayName("un passo finito insegna la sua durata alla barra dopo, e solo per i lavori veri")
    void aFinishedStepTeachesItsLength() {
        GymProgress quiet = progress(false);
        quiet.writing(1);
        after(5);
        quiet.checking();
        GymProgress.Shown untaught = taughtAt(5);

        GymProgress.forgetTheTimings();
        GymProgress job = progress(true);
        job.writing(1);
        after(5);
        job.checking();
        assertThat(taughtAt(5).percent()).as("cinque secondi su una scrittura che ora ne dura meno: più avanti")
                .isGreaterThan(untaught.percent());
    }

    private GymProgress.Shown taughtAt(double seconds) {
        GymProgress fresh = progress(false);
        fresh.writing(1);
        after(seconds);
        return fresh.shown();
    }
}
