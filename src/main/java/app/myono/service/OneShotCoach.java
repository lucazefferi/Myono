package app.myono.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;

import app.myono.dto.GymCoachReply;
import app.myono.model.SupportedLanguage;

/**
 * One question, one answer, no conversation.
 *
 * <p>Several features want exactly this: a comment on a finished session, on a dashboard section,
 * the morning check. None of them has a thread to append to or history to replay —
 * each is generated once, stored against the thing it is about, and never sent back to the model.
 *
 * <p>Extracted because the second such feature was about to copy forty lines of it. What is shared
 * is everything that keeps a call to an external provider safe, and it is exactly the part nobody
 * should be reimplementing: the {@link AiBudgetGuard} allowance, the ledger entry, the concurrency
 * slot with its release in a finally block, and the sanitising step before a word of
 * model output reaches a page (spec §7.8, §9.9, §9.10).
 *
 * <p>Nothing here throws. No provider, budget exhausted, the call itself failing — the caller gets
 * an explanatory key and the page keeps working without a comment.
 */
@Service
public class OneShotCoach {

    private static final Logger log = LoggerFactory.getLogger(OneShotCoach.class);

    /** Quanto spazio ha una lettura che deve spiegare, non riassumere. Il default globale e' 700. */
    private static final int ROOM_TO_EXPLAIN = 1500;

    /** Abbastanza da prendere posizione. Il default globale e' 0,3, che sceglie sempre il generico. */
    private static final double ENOUGH_TO_COMMIT = 0.6;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final CoachReplyRenderer renderer;
    private final AthleteLanguage language;

    /** What checks every answer before the athlete reads it (see CoachTopicPolicy#screen). */
    private final CoachTopicPolicy topicPolicy;
    private final SecondCheck secondCheck;
    private final SafeRewrite safeRewrite;

    /** Il giorno dell'atleta, per le date rimaste in numeri nella risposta ({@link DaysInWords}). */
    private final AthleteClock clock;

    public OneShotCoach(CoachClient coach, AiBudgetGuard budget, CoachReplyRenderer renderer, AthleteLanguage language, CoachTopicPolicy topicPolicy,
            SecondCheck secondCheck, SafeRewrite safeRewrite, AthleteClock clock) {
        this.clock = clock;
        this.topicPolicy = topicPolicy;
        this.secondCheck = secondCheck;
        this.safeRewrite = safeRewrite;
        this.coach = coach;
        this.budget = budget;
        this.renderer = renderer;
        this.language = language;
    }

    /**
     * Asks for one comment.
     *
     * <p>The allowance is checked before anything else, so a refusal costs nothing; the ledger entry
     * is written once a slot has been taken, because a provider failing on every attempt is still
     * spending the athlete's attempts.
     *
     * @param feature      the tag this call is recorded under, for the metric breakdown
     * @param systemPrompt the rules for this kind of comment, from the feature's own prompt class
     * @param context      the figures to comment on, already assembled by the caller
     * @param errorKeys    which message key to return for each way this can decline
     * @return the sanitised HTML, or the reason there is none
     */
    public GymCoachReply ask(UUID userId, String feature, String systemPrompt, String context,
            ErrorKeys errorKeys) {
        return ask(userId, feature, systemPrompt, () -> context, errorKeys, Lane.QUESTION);
    }

    /**
     * The same, for advice the athlete did not ask for.
     *
     * <p>Two things differ, and both follow from "they did not ask for it".
     *
     * <p>It is paid for from the separate advice allowance rather than the twenty-five interactions
     * an athlete has for their own questions. Charging work nobody requested to the budget they use
     * for requests means a day spent before they have typed anything.
     *
     * <p>And it skips the per-minute limiter, which exists to stop somebody hammering an endpoint —
     * a page filling several panels on load is not that, and leaving it in place meant the
     * athlete's first question competed with work they never asked for.
     *
     * <p>The feature tag is prefixed here rather than by the caller, so a feature written tomorrow
     * cannot accidentally spend the athlete's allowance instead.
     */
    public GymCoachReply askForAdvice(UUID userId, String feature, String systemPrompt,
            String context, ErrorKeys errorKeys) {
        return askForAdvice(userId, feature, systemPrompt, () -> context, errorKeys);
    }

    /**
     * Lo stesso, con il contesto preparato solo se la chiamata passa i tetti (revisione del 27/11): un riquadro della Home
     * fermo dalla parte automatica della settimana costruiva il suo prompt intero - dieci letture e più - per sentirsi dire di
     * no, a ogni apertura della Home.
     */
    public GymCoachReply askForAdvice(UUID userId, String feature, String systemPrompt,
            java.util.function.Supplier<String> context, ErrorKeys errorKeys) {
        return ask(userId, AiBudgetGuard.ADVICE_PREFIX + feature, systemPrompt, context,
                errorKeys, Lane.ADVICE);
    }

    /**
     * Un messaggio che il coach scrive in chat da solo, a un'ora sua (09/11: l'apertura e la chiusura della giornata,
     * {@link DayBookends}). Lo stesso giro di un commento - le regole, il confine sulla salute, il controllo e la riscrittura,
     * le date in parole - ma pagato nella corsia del lavoro dell'applicazione ({@link AiBudgetGuard#reserveService}): non lo
     * ha chiesto l'atleta, e i sedici commenti della home sono dei riquadri. E il testo, non l'HTML: un messaggio della
     * chat si salva come testo e lo disegna la pagina.
     *
     * @param feature il nome nel registro, senza la corsia
     * @return il testo controllato, con la lingua della nota se il controllo vi ha riconosciuto una diagnosi (01/12); o
     *         vuoto se non c'è (niente fornitore, tetto pieno, risposta trattenuta, errore)
     */
    public java.util.Optional<Said> writeForTheChat(UUID userId, String feature, String systemPrompt, String context) {
        Written written = write(userId, feature, systemPrompt, () -> context, ErrorKeys.under("coach.oneShot"),
                Lane.SERVICE);
        return written.text() == null ? java.util.Optional.empty()
                : java.util.Optional.of(new Said(written.text(), written.note()));
    }

    /**
     * Un messaggio per la chat, controllato.
     *
     * @param text il testo, in markdown, senza la chiusura fissa ({@link CoachTopicPolicy#withoutTheClosing})
     * @param note la lingua della nota della diagnosi da mettere sotto (01/12), o null se il controllo non ne ha vista una
     */
    public record Said(String text, SupportedLanguage note) {
    }

    /** Chi paga una chiamata: la domanda dell'atleta, un consiglio che non ha chiesto, il lavoro dell'applicazione. */
    private enum Lane { QUESTION, ADVICE, SERVICE }

    /** Il testo controllato con la lingua della sua nota (o null), o la chiave che dice perché non c'è. */
    private record Written(String text, String failure, SupportedLanguage note) {
        static Written failed(String key) {
            return new Written(null, key, null);
        }
    }

    /**
     * Il commento come HTML pulito, e sotto, quando il controllo vi ha riconosciuto una diagnosi, la nota (01/12): un
     * paragrafo che scrive il server dopo il filtro, e che resta con l'HTML dove la superficie lo salva - i riquadri
     * della Home, il riepilogo della seduta, la spiegazione di un referto.
     */
    private GymCoachReply ask(UUID userId, String feature, String systemPrompt,
            java.util.function.Supplier<String> context, ErrorKeys errorKeys, Lane lane) {
        Written written = write(userId, feature, systemPrompt, context, errorKeys, lane);
        if (written.text() == null) {
            return GymCoachReply.unavailable(written.failure());
        }
        String html = renderer.toSafeHtml(written.text());
        return GymCoachReply.answered(written.note() == null || html.isBlank() ? html
                : html + CoachTopicPolicy.noteParagraph(written.note()));
    }

    private Written write(UUID userId, String feature, String systemPrompt,
            java.util.function.Supplier<String> context, ErrorKeys errorKeys, Lane lane) {

        AiBudgetGuard.Refusal refusal = switch (lane) {
            case QUESTION -> budget.checkAllowance(userId);
            case ADVICE -> budget.adviceAllowance(userId);
            case SERVICE -> null;
        };
        if (refusal != null) {
            return Written.failed(errorKeys.forRefusal(refusal));
        }

        // withoutTools, and this is the fix for "the coach could not answer" appearing under some
        // boxes and not others on the same page load.
        //
        // This used to take coach.get(), which is the client with the whole tool catalogue
        // attached - while passing no toolContext, because a one-shot comment has no conversation
        // to carry one. So the moment the model chose to call a tool, the tool reached for the
        // athlete in the context, found nothing, and threw "Tool executed without an athlete in
        // the context". Caught here, reported as a provider failure. Intermittent because whether
        // a tool gets called is the model's decision and differs per box: the load box answered,
        // the volume box did not, on the same page.
        //
        // Tools were never wanted here anyway, and CoachClient says so where withoutTools is
        // defined: everything this call needs is already in the prompt, and a tool is a way for
        // the model to decide, unpredictably, to make several more billed round trips first.
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("A one-shot comment was requested but no AI provider is configured");
            return Written.failed(errorKeys.unavailable());
        }

        // Il contesto adesso, dopo i tetti e prima del posto e della prenotazione (revisione del 28/11): preparato dentro
        // alla chiamata, un errore nel costruirlo lasciava una riga prenotata che pesava la sua stima per un quarto d'ora.
        String prompt = context.get();

        if (!budget.tryAcquireCallSlot(userId)) {
            return Written.failed(errorKeys.busy());
        }
        // The gate that decides, under the athlete's lock (security audit of September 2026, M-7).
        AiBudgetGuard.Reservation reservation = switch (lane) {
            case QUESTION -> budget.reserve(userId, feature);
            case ADVICE -> budget.reserveAdvice(userId, feature);
            case SERVICE -> budget.reserveService(userId, feature);
        };
        if (reservation.refused()) {
            budget.releaseCallSlot(userId);
            return Written.failed(errorKeys.busy());
        }
        UUID callId = reservation.callId();
        try {
            // The language instruction is added here rather than by each caller, so no feature can
            // be written that forgets it. Nothing in a one-shot prompt is a conversation the model
            // could take the hint from - it is a list of numbers and a rule sheet written in
            // English, which is exactly why the advice came back in English to Italian athletes.
            //
            // Top and bottom, from one read. A single line in the middle of a long prompt is the
            // one a model quietly drops, and the prompt it is wrapping is several hundred words.
            // And the register that goes with that language, for the same reason and in the same
            // place: the advice under the boxes and the reading of a finished session are the coach
            // speaking, and a coach that sounds like one person in the chat and like a manual on the
            // dashboard is two coaches. Empty for every language that has no register of its own.
            SupportedLanguage speaks = language.of(userId);
            String speak = language.answerInstructionFor(speaks);
            /*
              SPAZIO E TEMPERATURA PROPRI, invece del default globale.

              application.properties fissa 700 token e temperatura 0,3 per ogni chiamata al modello,
              e questo metodo - che scrive tutti i commenti della home - non li sovrascriveva. Quei
              due valori sono giusti per i lettori di JSON: il pianificatore, i parser delle foto, chi
              deve essere fedele a un numero e non creativo. Qui non lo sono.

              "Le interazioni col coach sono troppo generiche... se da' consigli generici tipo valuta
              di andare da un medico e' inutile." A 700 token una lettura che spiega un meccanismo e
              lo lega ai numeri dell'atleta non ci sta, e a 0,3 il modello sceglie sempre la frase
              piu' sicura - che e' la piu' generica.

              Millecinquecento e 0,6, e solo qui. Non e' una licenza di inventare: a decidere cosa
              puo' affermare sono le regole, e la piu' severa - "mai un fatto su questo atleta che
              non ti sia stato dato" - resta esattamente dov'era.
            */
            ChatResponse response = client.prompt()
                    // Come decide Myono resta dentro (02/11): la home, il riepilogo della seduta e il mattino consigliano.
                    // E parlano all'atleta di un dolore come la chat (15/11): gli obblighi prima, il confine per ultimo.
                    .system(speak + systemPrompt + SecureCoachPrompt.WHEN_IT_HURTS
                            + SecureCoachPrompt.HOW_MYONO_DECIDES + SecureCoachPrompt.HEALTH_BOUNDARY
                            + language.registerFor(speaks) + speak)
                    .user(prompt)
                    .options(ChatOptions.builder()
                            .maxTokens(ROOM_TO_EXPLAIN)
                            .temperature(ENOUGH_TO_COMMIT))
                    .call()
                    .chatResponse();

            // Prima il conto, poi la lettura (13/11, revisione): una risposta senza testo ma pagata entra nel conto,
            // come nelle altre superfici.
            budget.recordSpend(callId, response);
            String answer = ModelReply.text(response);

            // Paid for and counted above, and not shown as it is: see CoachTopicPolicy#screen. Written again
            // without what crossed, and checked again (SafeRewrite: 02/10 for food, 06/10 for the rest).
            CoachTopicPolicy.Crossing crossing = topicPolicy.screen(answer);
            if (crossing != CoachTopicPolicy.Crossing.NONE) {
                topicPolicy.recordWithheld(crossing, "one-shot coach");
            } else if (lane != Lane.ADVICE || topicPolicy.needsASecondLook(answer)) {
                // I commenti della home senza una parola di salute, farmaci o cibo non hanno niente che il secondo controllo cerchi:
                // la seconda chiamata in fila e' meta' dell'attesa (19/11, il controllo delle tempistiche, C).
                crossing = secondCheck.screen(userId, answer, "one-shot coach");
            }
            // Una diagnosi non si ferma dal 01/12 (Luca: «togli la regola su diagnosi»): passa, con la nota sotto.
            boolean diagnosis = crossing == CoachTopicPolicy.Crossing.DIAGNOSIS;
            if (crossing.withholds()) {
                SafeRewrite.Passed passed = safeRewrite.withinTheBoundary(userId, answer, crossing, "one-shot coach");
                if (passed == null) {
                    return Written.failed(CoachTopicPolicy.WITHHELD_KEY);
                }
                answer = passed.text();
                diagnosis = passed.diagnosis();
            }
            // La chiusura fissa esce dal testo: con una diagnosi la dice la nota, una volta sola e sotto. E se il modello l'aveva
            // scritta, la nota c'è anche senza il verdetto del controllo (revisione del 01/12: tolta e non rimessa, il
            // richiamo al medico spariva).
            String withoutClosing = CoachTopicPolicy.withoutTheClosing(answer);
            diagnosis |= !java.util.Objects.equals(withoutClosing, answer);
            answer = withoutClosing;
            // Le date in numeri che il modello ha lasciato, nelle parole dei giorni (28/10, Luca: «Basta menzionare le date
            // numeriche»): la regola e' nel prompt (AthleteLanguage), e qui il server la fa rispettare.
            answer = DaysInWords.inWords(answer, clock.today(userId), speaks);
            // La nota sempre (01/12, Luca: «sempre», «interessa tutelarci legalmente»): sotto ogni testo che il coach scrive
            // qui, non solo dove il controllo ha visto una diagnosi.
            return new Written(answer, null, speaks);

        } catch (RuntimeException e) {
            log.warn("One-shot coach reply failed for user {}: {}", userId, e.toString());
            return Written.failed(errorKeys.providerDown());
        } finally {
            budget.releaseCallSlot(userId);
        }
    }

    /**
     * The message keys one feature uses to explain a declined comment.
     *
     * <p>Per feature rather than shared, because the wording belongs to the page the athlete is
     * looking at: "no AI provider" on the tracker and on the dashboard are the same fault and
     * different sentences.
     */
    public record ErrorKeys(String tooFast, String dailyCap, String busy, String unavailable,
            String providerDown) {

        /** Every key under one prefix, which is how both callers happen to be named. */
        public static ErrorKeys under(String prefix) {
            return new ErrorKeys(prefix + ".tooFast", prefix + ".dailyCap", prefix + ".busy",
                    prefix + ".unavailable", prefix + ".providerDown");
        }

        String forRefusal(AiBudgetGuard.Refusal refusal) {
            return switch (refusal) {
                case TOO_FAST -> tooFast;
                // Nessuno di questi chiamanti manda foto: la corsia delle immagini ha la sua
                // guardia, e qui il valore non puo' arrivare. Mappato invece che ignorato perche'
                // uno switch esaustivo e' cio' che ha fatto trovare tutti questi punti.
                case DAILY_CAP_REACHED -> dailyCap;
                case SYSTEM_BUSY -> busy;
                // Un tetto del piano (lotto 4): una frase sola, che dice quando torna.
                case PLAN_DAY_REACHED, PLAN_WEEK_REACHED, PLAN_MONTH_REACHED, PHOTOS_DAY_REACHED,
                        PHOTOS_WEEK_REACHED -> refusal.planMessageKey();
            };
        }
    }
}
