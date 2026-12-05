package app.myono.service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.config.ImportExecutorConfig;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;

/**
 * La proposta di una scheda come lavoro sul server, che la pagina riprende (05/12, DA-FARE §123; Luca: <i>«se cambio app
 * mettendola in background si ferma»</i>). Fino ad allora {@code POST /plans/new/draft} restava aperta per tutta la
 * progettazione, fino a un minuto e mezzo, e la risposta era legata a quella richiesta: con la pagina ricaricata o la
 * connessione persa la proposta, già pagata, non arrivava a nessuno. Adesso la richiesta avvia il lavoro e torna subito, la
 * pagina chiede ogni due secondi se è pronta, e una pagina aperta di nuovo la ritrova.
 *
 * <p>Un lavoro per atleta: chi chiede di nuovo mentre il suo gira ritrova quello, e non ne paga un secondo. La proposta
 * finita resta qui finché la pagina non la prende, al più {@link #KEPT}: è in memoria, come la proposta in sessione che
 * diventa, quindi un rilascio la perde, e la pagina lo dice.
 */
@Component
public class GymProposals {

    private static final Logger log = LoggerFactory.getLogger(GymProposals.class);

    /** Quanto resta una proposta che nessuno viene a prendere: più dell'attesa del modello, e di un caffè. */
    static final Duration KEPT = Duration.ofMinutes(15);

    /** Atleti con una proposta in corso o da prendere, al più: il tetto di ogni cache della casa. */
    static final int MOST_ATHLETES = 2_000;

    /**
     * Una proposta: il brief, e la risposta quando c'è. Una classe e non un record: il lavoro in corso resta dentro, e chi
     * lo riceve chiede solo se è finito e cosa ha risposto (un record lo darebbe fuori, e SpotBugs lo dice).
     */
    public static final class Job {

        private final GymBrief brief;
        private final CompletableFuture<GymDraft> answer;
        private final GymProgress progress;

        Job(GymBrief brief, CompletableFuture<GymDraft> answer, GymProgress progress) {
            this.brief = brief;
            this.answer = answer;
            this.progress = progress;
        }

        /** A che punto è, per la barra dell'attesa (05/12): i passi veri del lavoro, {@link GymProgress}. */
        public GymProgress.Shown progress() {
            return progress.shown();
        }

        /** Quello che la pagina aveva chiesto, da rimettere con la proposta. */
        public GymBrief brief() {
            return brief;
        }

        public boolean done() {
            return answer.isDone();
        }

        /** La risposta di un lavoro finito; un lavoro caduto è una risposta con la sua frase. */
        public GymDraft draft() {
            return answer.getNow(GymDraft.problem("plan.write.error.providerDown"));
        }
    }

    private final Executor executor;
    private final Cache<UUID, Job> jobs = Caffeine.newBuilder()
            .maximumSize(MOST_ATHLETES)
            .expireAfterWrite(KEPT)
            .build();

    public GymProposals(@Qualifier(ImportExecutorConfig.GYM_PROPOSAL_EXECUTOR_BEAN) Executor executor) {
        this.executor = executor;
    }

    /**
     * Avvia la proposta dell'atleta, o lascia quella che sta già girando: un secondo tocco su «Proponimi le schede» non
     * paga una seconda proposta. Una proposta finita e non presa si sostituisce con quella nuova.
     *
     * @param brief quello che la pagina deve riavere con la proposta (il brief)
     */
    public Job start(UUID userId, GymBrief brief, Supplier<GymDraft> design) {
        return jobs.asMap().compute(userId, (id, running) -> {
            if (running != null && !running.done()) {
                return running;
            }
            CompletableFuture<GymDraft> answer;
            GymProgress progress = GymProgress.forAJob();
            // La lingua della pagina viaggia con il lavoro: chi scrive la proposta la legge dalla richiesta
            // (AthleteLanguage), e il thread del lavoro non ne ha una. FOTOGRAFATA QUI, non il contesto della
            // richiesta: quello la legge dalla richiesta quando gli si chiede, e il lavoro gli chiedeva a richiesta
            // finita - «The request object has been recycled», e ogni proposta falliva (05/12, in produzione).
            org.springframework.context.i18n.LocaleContext language = new org.springframework.context.i18n.SimpleLocaleContext(
                    org.springframework.context.i18n.LocaleContextHolder.getLocale());
            Supplier<GymDraft> inTheLanguage = () -> {
                org.springframework.context.i18n.LocaleContextHolder.setLocaleContext(language);
                try {
                    return GymProgress.during(progress, design);
                } finally {
                    org.springframework.context.i18n.LocaleContextHolder.resetLocaleContext();
                }
            };
            try {
                answer = CompletableFuture.supplyAsync(inTheLanguage, executor).exceptionally(failed -> {
                    log.warn("A gym proposal failed for user {}: {}", id, failed.toString());
                    return GymDraft.problem("plan.write.error.providerDown");
                });
            } catch (RejectedExecutionException full) {
                log.warn("A gym proposal was refused for user {}: the queue is full", id);
                answer = CompletableFuture.completedFuture(GymDraft.problem("plan.write.error.busy"));
            }
            return new Job(brief, answer, progress);
        });
    }

    /** La proposta dell'atleta, in corso o finita; una finita la consegna e la toglie, così si prende una volta sola. */
    public Optional<Job> take(UUID userId) {
        Job job = jobs.getIfPresent(userId);
        if (job != null && job.done()) {
            jobs.asMap().remove(userId, job);
        }
        return Optional.ofNullable(job);
    }

    /** A che punto è la proposta dell'atleta, senza prenderla: la pagina riaperta mostra la barra dov'era. */
    public Optional<GymProgress.Shown> progressOf(UUID userId) {
        return Optional.ofNullable(jobs.getIfPresent(userId)).map(Job::progress);
    }

    /** Se l'atleta ha una proposta in corso o da prendere: la pagina riaperta la aspetta. */
    public boolean has(UUID userId) {
        return jobs.getIfPresent(userId) != null;
    }
}
