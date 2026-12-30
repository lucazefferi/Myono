package app.myono.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.dto.BoxAdvice;
import app.myono.dto.GymCoachReply;
import app.myono.dto.PlanLimit;
import app.myono.model.DashboardBox;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AiBudgetGuard;
import app.myono.service.AthleteClock;
import app.myono.service.CoachTopicPolicy;
import app.myono.service.DashboardCommentService;
import app.myono.service.PainFollowUp;

/**
 * The coach's advice under one dashboard section.
 *
 * <p>A POST, and the page fetches it itself once it has painted — the athlete asked for advice
 * waiting under every box, and the way to have that without a five-completion page render is to
 * write it when the facts under it move and read it thereafter. The service decides whether they
 * moved, so a page reloaded ten times with nothing new costs one call; this controller only
 * routes.
 *
 * <p>There used to be a second endpoint here, /dashboard/ask/{box}, answering a question typed into
 * a fold under each card. Those folds are gone: the home had five separate ways to talk to the
 * coach and now has one, which goes to the chat. Nothing could reach this endpoint any more, and an
 * unreachable POST that can spend a completion is worse than no endpoint at all.
 *
 * <p>The section is named in the path and resolved against a closed set. An unrecognised name is
 * refused rather than defaulted — unlike a colour or a tone there is no harmless section to fall
 * back to, and defaulting would mean paying for a completion about something nobody asked about.
 */
@Controller
public class DashboardCommentController {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DashboardCommentController.class);

    private final DashboardCommentService comments;
    private final CurrentUserProvider currentUser;
    private final PainFollowUp pains;
    private final AthleteClock clock;
    private final app.myono.service.AthleteTouches touches;
    /** Al tetto del piano, il giorno in cui il coach torna (lotto 5): letto solo allora. */
    private final AiBudgetGuard budget;

    public DashboardCommentController(DashboardCommentService comments,
            CurrentUserProvider currentUser, PainFollowUp pains, AthleteClock clock,
            app.myono.service.AthleteTouches touches, AiBudgetGuard budget) {
        this.comments = comments;
        this.currentUser = currentUser;
        this.pains = pains;
        this.clock = clock;
        this.touches = touches;
        this.budget = budget;
    }

    /** Today's advice for one section, generated if it does not exist yet. */
    @PostMapping("/dashboard/comment/{box}")
    public String comment(@PathVariable String box,
            @RequestParam(value = "auto", defaultValue = "false") boolean automatic,
            @RequestParam(value = "again", defaultValue = "false") boolean again, Model model) {
        DashboardBox section = DashboardBox.fromId(box).orElse(null);
        if (section == null) {
            // A name nobody wrote. Send them back to the page rather than explain.
            return "redirect:/dashboard";
        }

        UUID userId = currentUser.get().id();
        // Finché «Come va?» aspetta il numero di un dolore, la home non fa scrivere consigli (Luca, 14/10: «evitiamo il
        // doppio calcolo»): la pagina non li chiede (DashboardController), e una pagina rimasta aperta da prima che li
        // chieda non li fa scrivere lo stesso. Solo quelli che partono da soli, e non il cibo: /diet scrive il suo
        // consiglio come sempre, e un dolore non lo cambia.
        if (automatic && section != DashboardBox.NUTRITION && pains.askDue(userId, clock.now(userId))) {
            log.info("Home advice {} for user {} (page): waiting for the pain number", section.id(), userId);
            return render(model, section, storedAdvice(userId, section), null);
        }
        // Finché l'atleta tocca, il consiglio che c'è resta (Luca, 04/11: «aspettare che smetti di toccare, lo porterei a 5
        // minuti»): il riquadro torna a chiedere quando sono passati cinque minuti dall'ultimo gesto che ha salvato qualcosa,
        // e la riscrittura paga i fatti di quel momento una volta sola. Solo con un consiglio di oggi da mostrare: uno che
        // non c'è, o di un altro giorno, si scrive subito (il giorno si guarda dal 30/12: dopo il check-up la risposta a «Come
        // va?» era un tocco, e per cinque minuti restava il consiglio di ieri). Non il cibo, che ha il suo bottone e le sue regole.
        // Con i commenti già fermi l'attesa non serve: alla fine dei cinque minuti il rifiuto sarebbe lo stesso, e intanto
        // il riquadro mostrava il commento di ieri senza la riga che dice perché (28/11, la Home di Davide: «è rimasto fermo
        // al 27»; ogni gesto salvato ripartiva da capo, e la riga non arrivava mai). Il rifiuto qui sotto non costa niente.
        if (automatic && section != DashboardBox.NUTRITION && !commentsStopped(userId)) {
            BoxAdvice shown = storedAdvice(userId, section);
            java.time.Duration wait = touches.stillTouching(userId, java.time.Instant.now());
            if (shown != null && !wait.isZero() && clock.now(userId).today().equals(shown.day())) {
                log.info("Home advice {} for user {} (page): waiting {} s for the athlete to stop touching", section.id(),
                        userId, wait.toSeconds());
                model.addAttribute("box", section);
                model.addAttribute("boxAdvice", shown);
                model.addAttribute("boxCommentError", null);
                model.addAttribute("boxCommentPending", true);
                model.addAttribute("boxQuietMs", wait.toMillis());
                return "fragments/box-comment :: comment";
            }
        }
        GymCoachReply reply;
        try {
            reply = comments.generate(userId, section, automatic);
        } catch (RuntimeException failed) {
            // Un errore nostro non lascia la pagina muta (19/11, Davide: il consiglio fermo alle 23 di ieri, senza una parola):
            // un 500 a una richiesta della pagina non cambia niente a schermo, e il consiglio vecchio resta come se fosse
            // quello di oggi. Si dice nel registro con il suo tipo e il riquadro (mai l'atleta ne' il testo), e il riquadro
            // mostra la frase di sempre, con il consiglio che c'e'.
            log.warn("The advice of the box {} could not be written: {}", section.id(), failed.toString());
            return render(model, section, storedAdvice(userId, section), "dashboard.comment.error.failed");
        }
        // Re-read rather than trusting the reply: the row carries the time it was written, which
        // the page prints under the advice, and a stored answer returned unchanged has an older
        // one than now.
        if (DashboardCommentService.isNotInThePlan(reply)) {
            // Il Gratuito (22/11, lotto 6): niente commento e niente errore, il riquadro vuoto; la carta «Oggi» ha il suo
            // testo di base e la frase del piano, che la pagina disegna.
            return render(model, section, null, null);
        }
        // Il commento in testa aspetta il check-up di oggi (01/12): la richiesta di una Home aperta da prima riceve il posto
        // vuoto, come la Home di adesso, e niente del commento di ieri.
        if (DashboardCommentService.isWaitingForTheCheckUp(reply)) {
            return "fragments/box-comment :: invite";
        }
        if (DashboardCommentService.isTheDailyCap(reply)) {
            // Il tetto del giorno (04/11): l'ultimo consiglio resta com'è, con la riga del tetto in fondo, e niente di rosso.
            model.addAttribute("boxCommentCapped", true);
            return render(model, section, storedAdvice(userId, section), null);
        }
        AiBudgetGuard.Allowance stopped = DashboardCommentService.isThePlanLimit(reply) ? budget.allowance(userId) : null;
        if (stopped != null && automatic && !again && worthAskingAgain(stopped)) {
            // Una volta sola, fra venti secondi (28/11, l'analisi di Davide: «una volta scattato, il riquadro non riprova fino
            // al giorno dopo»): i riquadri chiesti insieme pesano la loro stima finché sono in volo (weighsItsEstimate), e il
            // tetto può dire di no per qualche secondo di troppo. Solo quando quello che li ferma torna domani: un tetto che
            // torna fra giorni non lo sblocca una chiamata finita, e richiedere vorrebbe dire leggere i fatti due volte a ogni
            // visita. Alla seconda il rifiuto resta, e il riquadro lo dice. Il commento di prima resta solo con la chat aperta,
            // come sotto (revisione del 28/11: con la chat ferma era firmato per venti secondi da un coach che non c'è).
            model.addAttribute("box", section);
            model.addAttribute("boxAdvice", stopped.questionsLimit() == null ? storedAdvice(userId, section) : null);
            model.addAttribute("boxCommentError", null);
            model.addAttribute("boxCommentPending", true);
            model.addAttribute("boxQuietMs", ASK_AGAIN_AFTER.toMillis());
            model.addAttribute("boxAskAgain", true);
            // E la riga c'è già nei venti secondi (28/11): ricaricando la Home il riquadro passava sempre da qui, e mostrava il
            // commento di prima senza dire che i commenti sono fermi. Se la seconda richiesta scrive, la riga se ne va con lei.
            PlanLimit chat = stopped.questionsLimit();
            model.addAttribute("boxCoachBack", chat != null ? chat : coachBack(stopped));
            model.addAttribute("boxOnlyTheHome", chat == null);
            return "fragments/box-comment :: comment";
        }
        if (DashboardCommentService.isThePlanLimit(reply)) {
            // Il tetto del piano (lotto 5; DECISIONI 2026-11-21 (8), regola 8: «i commenti della Home diventano testo di base»):
            // niente di rosso e niente «Riprova», che fino al giorno del ritorno rifiuterebbe ancora, e niente consiglio di
            // prima. Il riquadro è come quello del Gratuito (lotto 6): senza commento del modello e senza «Myono dice» - sulla
            // carta Oggi resta la nota scritta da Java, che la pagina ha già sopra il riquadro (readiness-hero) -, e in fondo,
            // in grigio, quando il coach torna. Fino al lotto 5 la frase del piano usciva qui come un errore, con «Riprova»;
            // fino all'unione con il lotto 6 il riquadro teneva il consiglio di prima, firmato dal coach che non c'era.
            // Solo i commenti fermi (la parte automatica, 25% della settimana) con la chat aperta: la riga dice «i commenti
            // della Home» e il loro giorno, non «il coach», che in chat risponde (Davide, 28/11). Con la chat ferma, «il coach
            // torna» con il giorno della chat, che può venire prima di quello dei commenti (revisione del 28/11).
            AiBudgetGuard.Allowance allowance = stopped;
            PlanLimit chat = allowance.questionsLimit();
            model.addAttribute("boxCoachBack", chat != null ? chat : coachBack(allowance));
            model.addAttribute("boxOnlyTheHome", chat == null);
            // E con la chat aperta il riquadro tiene il commento di prima, con il collegamento alla chat nella riga (Luca,
            // 28/11, sul riquadro vuoto: «è brutto»; la sua scelta: l'ultimo commento, e di scrivere in chat). Con la chat
            // ferma resta vuoto, come quello del Gratuito: lì il commento di prima sarebbe firmato da un coach che non c'è.
            return render(model, section, chat == null ? storedAdvice(userId, section) : null, null);
        }
        if (DashboardCommentService.isBusy(reply)) {
            // «Occupato» non si scrive (10/11, Luca: «Che cazzo vuol dire che è occupato??»): il riquadro resta in attesa, con il
            // consiglio di prima se c'è, e richiede da solo fra poco.
            model.addAttribute("box", section);
            model.addAttribute("boxAdvice", storedAdvice(userId, section));
            model.addAttribute("boxCommentError", null);
            model.addAttribute("boxCommentPending", true);
            model.addAttribute("boxQuietMs", ASK_AGAIN_AFTER.toMillis());
            return "fragments/box-comment :: comment";
        }
        return render(model, section, storedAdvice(userId, section), notice(reply));
    }

    /** Se i commenti della Home sono fermi adesso, per la spesa del piano o per la parte che l'app spende da sola. */
    private boolean commentsStopped(UUID userId) {
        AiBudgetGuard.Allowance allowance = budget.allowance(userId);
        return allowance != null && allowance.adviceLimit() != null;
    }

    /**
     * Quando torna il coach: il giorno del limite della spesa che ha fermato i commenti; se la lettura non lo trova più (fra
     * il rifiuto e adesso è cambiato qualcosa) «torna presto», senza un giorno che non si sa.
     */
    private static PlanLimit coachBack(AiBudgetGuard.Allowance allowance) {
        PlanLimit limit = allowance.adviceLimit();
        return limit != null ? limit : new PlanLimit("SPEND", null, null, false);
    }

    /**
     * Se un riquadro fermato dal tetto può richiedere fra venti secondi: solo se quello che lo ferma torna domani, l'unico caso
     * in cui una stima in volo può averlo fermato per niente.
     */
    private static boolean worthAskingAgain(AiBudgetGuard.Allowance allowance) {
        PlanLimit limit = allowance.adviceLimit();
        return limit != null && "DAY".equals(limit.period());
    }

    /** Fra quanto un riquadro rimasto senza posto richiede: abbastanza perché le chiamate in volo finiscano. */
    static final java.time.Duration ASK_AGAIN_AFTER = java.time.Duration.ofSeconds(20);

    /**
     * What the box says when there is no advice: why it failed, so the athlete can try again - and nothing for
     * an answer the checks withheld even after it was written again (SafeRewrite). Luca, 06/10, over Davide's
     * home at 07:43 saying «Questa risposta toccava diete, farmaci…»: «MAI un messaggio del genere». The box
     * stays empty, as it does at the next visit, which drops the withheld mark ({@code stored}).
     */
    private static String notice(GymCoachReply reply) {
        return reply.isAnswered() || CoachTopicPolicy.WITHHELD_KEY.equals(reply.messageKey())
                ? null : reply.messageKey();
    }

    /** The advice already on file, so a failed rewrite does not erase what is there. */
    private BoxAdvice storedAdvice(UUID userId, DashboardBox section) {
        return comments.stored(userId).get(section);
    }

    private String render(Model model, DashboardBox section, BoxAdvice advice, String errorKey) {
        model.addAttribute("box", section);
        model.addAttribute("boxAdvice", advice);
        model.addAttribute("boxCommentError", errorKey);
        // Already resolved, so the fragment must not ask for it again on load — that is what would
        // turn one call into a loop.
        model.addAttribute("boxCommentPending", false);
        return "fragments/box-comment :: comment";
    }
}
