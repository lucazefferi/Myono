package app.myono.controller;

import app.myono.dto.TextLimits;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import app.myono.dto.BoxAdvice;
import app.myono.dto.ChatMessageView;
import app.myono.dto.ChatReply;
import app.myono.dto.UploadedImage;
import app.myono.model.DashboardBox;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ActivityService;
import app.myono.service.CoachActionTurns;
import app.myono.service.ChatHistoryService;
import app.myono.service.ChatService;
import app.myono.service.CoachReplyRenderer;
import app.myono.service.DashboardCommentService;
import app.myono.service.VoiceChat;
import app.myono.util.RateLimiter;

/**
 * The chat screen (RF-10).
 *
 * <p>Sending a message with the script returns only the thread fragment, so the page never reloads.
 * The same fragment renders on a full page load, which keeps the markup for a message defined once.
 * Without the script the same post answers with a redirect to the conversation's page (PRG): it used
 * to answer the fragment to everybody, and a browser without htmx showed the bare thread with no page
 * around it, no box and the refused words gone (taglio 7, D2, 26/09).
 */
@Controller
public class ChatController {

    private final ChatService chat;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final ChatHistoryService history;
    private final DashboardCommentService comments;
    private final CurrentUserProvider currentUserProvider;
    private final MessageSource messages;
    private final CoachActionTurns actionTurns;
    private final RateLimiter rateLimiter;
    private final long messagesPerDay;
    private final ActivityService activities;
    private final PhotoBatches batches;
    /** I messaggi che il coach scrive da solo (05/11): scritti prima di disegnare la conversazione. */
    private final app.myono.service.CoachNudges nudges;
    /** Fin dove l'atleta ha visto la chat (05/11): aprirla lo segna, e i messaggi del coach di dopo portano «Nuovo». */
    private final app.myono.service.CoachUnread unread;
    /** Il giorno dell'atleta, per dividere la conversazione per giorni con la sua mezzanotte (22/11). */
    private final app.myono.service.AthleteClock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ChatController(ChatService chat, ChatHistoryService history,
            CurrentUserProvider currentUserProvider,
            MessageSource messages,
            CoachActionTurns actionTurns,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake,
            DashboardCommentService comments,
            RateLimiter rateLimiter,
            @Value("${app.ratelimit.chat-messages-per-day:300}") long messagesPerDay,
            ActivityService activities,
            PhotoBatches batches,
            app.myono.service.CoachNudges nudges,
            app.myono.service.CoachUnread unread,
            app.myono.service.AthleteClock clock) {
        this.clock = clock;
        this.nudges = nudges;
        this.unread = unread;
        this.activities = activities;
        this.batches = batches;
        this.rateLimiter = rateLimiter;
        this.messagesPerDay = messagesPerDay;
        this.comments = comments;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.chat = chat;
        this.history = history;
        this.currentUserProvider = currentUserProvider;
        this.messages = messages;
        this.actionTurns = actionTurns;
    }

    /**
     * Chi può fare la chat vocale (25/11, in prova): chiusa finché Spring non porta la sua, come nelle prove che
     * costruiscono il controller a mano. Con un setter, perché i due costruttori restino quelli che le prove chiamano.
     */
    private VoiceChat voiceChat = VoiceChat.closed();

    @Autowired
    public void setVoiceChat(VoiceChat voiceChat) {
        this.voiceChat = voiceChat;
    }

    /**
     * Quanti turni a voce al minuto, per atleta. Un turno vero - la domanda detta, la risposta del modello, la risposta
     * letta - dura più di quindici secondi, quindi quattro non fermano nessuna chat vocale; fermano il telefono che sente la
     * sua stessa voce, o un televisore, e manda una domanda dopo l'altra, ognuna una chiamata pagata al modello.
     */
    static final long VOICE_TURNS_PER_MINUTE = 4;

    /** Un turno a voce oltre il ritmo: la chat vocale si chiude con questa frase, e la domanda non si scrive. */
    static final String VOICE_TOO_FAST = "chat.voice.error.tooFast";

    /** Quanti caratteri di una risposta il telefono legge al più: il resto si legge in chat (CoachReplyRenderer.toSpokenText). */
    static final int SPOKEN_CHARS = 900;

    /** Senza i messaggi del coach in chat: le prove che costruiscono il controller a mano. */
    public ChatController(ChatService chat, ChatHistoryService history,
            CurrentUserProvider currentUserProvider,
            MessageSource messages,
            CoachActionTurns actionTurns,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake,
            DashboardCommentService comments,
            RateLimiter rateLimiter,
            long messagesPerDay,
            ActivityService activities,
            PhotoBatches batches) {
        this(chat, history, currentUserProvider, messages, actionTurns, photoLimit, intake, comments, rateLimiter,
                messagesPerDay, activities, batches, null, null, null);
    }

    /**
     * The chat, on its own screen, on the latest conversation - or on none, for a new one.
     *
     * <p>It took an {@code ask}, a question carried in by a link from the dashboard and typed into
     * the box; the last such link went on 20/09, when the question became a POST to
     * {@code /chat/ask}, and the parameter stayed with nobody sending it (scan round 3).
     *
     * <p>A question refused before it was stored comes back here in the flash, without the script
     * ({@code chatDraft}, with {@code errorKey}), and the page puts it back in the box: nothing on
     * this path writes over them.
     *
     * <p>One conversation per athlete (Luca, 04/10): the page is theirs, empty until the first question
     * creates it. Until then {@code ?nuova=true} opened a new thread and the ten most recent were listed
     * at the foot, and what the coach saw depended on the thread it was in.
     */
    @GetMapping("/chat")
    public String chatPage(Model model,
            @RequestHeader(value = PREPARED_AHEAD, required = false) String ahead) {
        CurrentUser user = currentUserProvider.get();
        // I messaggi che il coach scrive da solo (05/11, CoachNudges), prima di leggere la conversazione: possono crearla.
        if (nudges != null) {
            nudges.catchUp(user.id(), org.springframework.context.i18n.LocaleContextHolder.getLocale());
        }
        UUID theirs = history.mostRecentConversationId(user.id()).orElse(null);
        return renderThread(model, user.id(), theirs, ahead != null);
    }

    /**
     * L'intestazione della pagina preparata in sottofondo (06/11, app.js): fra Home, Calendario e Chat lo script chiede le
     * altre due pagine a telefono fermo, perché il tocco le trovi pronte. Una chat chiesta così non è guardata da nessuno, e
     * segnarla vista spegneva il pallino del fumetto pochi secondi dopo l'apertura della Home, e con lui i «Nuovo» - Davide,
     * 06/11: «Manca ancora pallino delle notifiche».
     */
    public static final String PREPARED_AHEAD = "X-Myono-Ahead";

    /**
     * La chat preparata è stata mostrata: adesso è vista (06/11). Lo manda lo script dopo averla messa al posto della pagina,
     * con il gettone dei moduli; una riga sola, e nessuna risposta da disegnare.
     */
    @PostMapping("/chat/vista")
    public org.springframework.http.ResponseEntity<Void> seen() {
        if (unread != null) {
            unread.seeNow(currentUserProvider.get().id());
        }
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    /**
     * A question asked from the dashboard: sent here, read on the chat page.
     *
     * <p>The card on the dashboard used to carry the question across without sending it — the
     * athlete typed, arrived on /chat with their own words sitting in the input, and had to press
     * send a second time. Reported as the card not doing anything. This sends it.
     *
     * <p>A POST, and that is what makes sending it allowed at all: the rule the old links obeyed is
     * that a GET must never spend a billed call, because a browser may follow one nobody asked for
     * — a prefetch, a scanner, a restored tab. A POST happens because somebody pressed something.
     *
     * <p>Redirect rather than a rendered page, so the answer lives at the conversation's own URL.
     * Refreshing it re-reads the thread instead of asking the question again, and the back button
     * goes to the dashboard rather than to a resubmission warning.
     *
     * <p>It continues the most recent conversation, exactly as typing the same words on the chat
     * page would. A question asked from the dashboard is not a different kind of question, and
     * starting a thread for each one would leave the athlete with a list of one-line conversations
     * and no way to follow anything up.
     */
    @PostMapping("/chat/ask")
    public String askFromDashboard(@RequestParam(name = "ask", required = false) String ask,
            @RequestParam(name = "box", required = false) String box,
            RedirectAttributes redirect) {

        String question = ask == null ? "" : ask.strip();
        if (question.isEmpty()) {
            // An empty send is a slip, not a request. Open the chat and charge nothing for it.
            return "redirect:/chat";
        }
        // Quanto lascia scrivere la casella da cui arriva, sotto a un riquadro o dentro alla seduta.
        if (question.length() > TextLimits.QUICK_QUESTION) {
            question = question.substring(0, TextLimits.QUICK_QUESTION);
        }

        // Nothing is asked here any more, and that is the whole change.
        //
        // This used to call the model and redirect afterwards, so the athlete stayed on the
        // dashboard looking at their own frozen answer bar for the ten or fifteen seconds the coach
        // took: "quando mando un messaggio di risposta deve aprire subito la chat col mio mess e
        // animazione sta scrivendo, invece ora rimane fisso". There was nothing wrong with the wait
        // - a coach takes a moment - only with where it was spent.
        //
        // So the question travels as a flash attribute and the chat page fires it on load. A flash
        // survives exactly one redirect: refreshing the thread does not ask it again and cannot
        // spend a second interaction, which a question carried in the query string would have.
        //
        // The billing guard is untouched and still sits where it was, inside the one call that
        // reaches the model. Nothing is charged for by this method, because nothing happens in it.
        redirect.addFlashAttribute("pendingAsk", question);
        // Only a box that exists, by its own id: the parameter is whatever the sender wrote, and it
        // went into the session as it came - a megabyte a POST (scan, giro 5).
        named(box).ifPresent(known -> redirect.addFlashAttribute("pendingBox", known.name()));
        return "redirect:/chat";
    }

    /**
     * What the card above the box had asked, when it ended by asking something.
     *
     * <p>Read from the athlete's own stored advice, never from the request. The browser knows which
     * card it is posting from and that is all it is trusted with: a sentence taken from a form field
     * and written into the thread as the coach's own turn would let anybody put words in the coach's
     * mouth on their own thread, and a note or a summary made from that thread later would carry
     * them as something the coach had said.
     *
     * <p>Silent about everything that can go wrong - an unknown box name, no advice on file, advice
     * that ends in a full stop. The answer still reaches the coach; it simply arrives without the
     * question, which is where this started and is no worse than it was.
     */
    private String askedBy(UUID userId, String box) {
        return named(box).map(asking -> comments.stored(userId).get(asking))
                // Il consiglio in testa di un altro giorno non ha chiesto niente (01/12, revisione): prima del check-up la Home
                // mostra l'invito al suo posto, e la casella sotto mandava in chat la domanda di ieri, che l'atleta non vede.
                .filter(advice -> clock == null || !DashboardBox.LOAD.name().equalsIgnoreCase(box.strip())
                        || clock.now(userId).today().equals(advice.day()))
                // Con la domanda finale, la domanda; senza, la lettura intera (10/12, Davide: «box per rispondere alle
                // valutazioni e approfondire»): la risposta scritta sotto a una carta arriva al coach con quello a cui risponde.
                .map(advice -> advice.closingQuestion() != null ? advice.closingQuestion() : advice.plainText())
                .orElse(null);
    }

    /** The box a form names, as the card writes it ({@code box.name()}); empty for anything else. */
    private static java.util.Optional<DashboardBox> named(String box) {
        if (box == null || box.isBlank()) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(DashboardBox.valueOf(box.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknownBox) {
            return java.util.Optional.empty();
        }
    }

    /**
     * One conversation by its id - the athlete's one, since 04/10: kept so that an old link or a
     * bookmark still opens the chat.
     *
     * <p>Ownership is checked before anything is read. Every query below already filters by user,
     * so a stranger's id produced an empty thread rather than a leak — but it produced it with a
     * 200 and with that id in the hidden field the form posts back, which made one check at the
     * far end of the write path the only thing standing between the two athletes. Refusing here
     * matches how every other addressable thing in the application behaves.
     */
    @GetMapping("/chat/{conversationId}")
    public String conversation(@PathVariable UUID conversationId, Model model) {
        CurrentUser user = currentUserProvider.get();
        history.requireOwned(conversationId, user.id());
        return renderThread(model, user.id(), conversationId, false);
    }

    /**
     * The same thread with a page of older messages added, for the button at the top of it.
     *
     * <p>The whole thread comes back rather than just the older chunk. Day headings are computed
     * over the set being drawn, so prepending a chunk would print a day's heading twice whenever
     * the page boundary fell inside a day — and it keeps one rendering path for the thread instead
     * of two that have to agree.
     *
     * <p>A GET, because it reads. {@code shown} is a hint about what is already on screen and is
     * clamped in the service: it arrives in a query string, so a number somebody typed must not be
     * able to ask this application to render a hundred thousand rows.
     */
    @GetMapping("/chat/{conversationId}/earlier")
    public String earlier(@PathVariable UUID conversationId,
            @RequestParam(name = "shown", defaultValue = "0") int shown, Model model) {

        CurrentUser user = currentUserProvider.get();
        history.requireOwned(conversationId, user.id());
        putThreadOnModel(model, user.id(), conversationId, ChatHistoryService.nextPage(shown));
        return "fragments/chat-messages :: threadRefresh";
    }

    /**
     * Sends a question, or a decision on the coach's proposal, and answers with the updated thread.
     *
     * <p><b>With the script</b> (htmx, {@code HX-Request}) the answer is the thread fragment alone. It
     * used to be {@code "chat/index"}, the whole page, and htmx swapped an entire page inside the chat
     * card: the interface appeared twice, nested. Every outcome answers the same way - an answer, a
     * provider failure, a refusal - so the athlete always sees their thread and a sentence, never an
     * error page; and never a {@code redirect:}, which htmx would follow and put a whole document inside
     * {@code #thread} («la chat non carica correttamente le foto», the refused photographs of 20/09).
     * A question refused before it was stored carries {@code data-question-kept="false"} on the thread
     * and nothing else: the words are in the page already, and the script that took them out of the box
     * puts them back (taglio 7, D1; the server does not send them, or they would land on top of what the
     * athlete typed meanwhile). The page's address never changes: {@code /chat} is the athlete's one
     * conversation (04/10).
     *
     * <p><b>Without the script</b> it is a PRG to {@code /chat}, with the sentence in the flash and, when
     * the question was not stored, the question itself ({@code chatDraft}, cut one character past the
     * box: S-201). The anchor is the sentence, or the last message of an answer.
     *
     * <p><b>A decision</b> ({@code decision=yes|no}, the two buttons under a proposal) never reaches the
     * model: see {@link ChatService#decide}. The buttons sent {@code message=Sì}, and a «Sì» on a
     * proposal that had expired, or been confirmed in another tab, went on as an ordinary paid question
     * (taglio 7, D5). A «Sì» typed in the box is still a message, and the athlete wrote it.
     *
     * @param box the dashboard card being answered, when the question came from the home page.
     *     Only the card's name travels; the question itself is read from the athlete's own stored
     *     advice by {@link #askedBy}, never from the request — a sentence posted by a browser and
     *     written into the thread as the coach's own turn would let anybody put words in its mouth.
     * @param decision {@code yes} or {@code no}, {@code drop} or {@code reduce} under a strong pain, {@code attach} or
     *     {@code new} under a workout read from a photo, a number from 0 to 10 under «quanto fa male?»
     *     ({@link CoachActionTurns#tapOf}); anything else is no decision at all
     * @param voice {@code 1} for a question said aloud in a voice chat (25/11, in prova): its bar sends it with
     *     the text the phone heard. Whoever sends the request writes it, so it only ever tightens: a shorter answer, one
     *     more pace limit, no decision taken from the words ({@link ChatService#ask}; they are read for notes like typed ones). Without it the same
     *     words are an ordinary question. With a button, a photograph or a home card it is ignored.
     */
    @PostMapping("/chat/messages")
    public String sendMessage(
            @RequestParam(required = false) String message,
            @RequestParam(name = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(required = false) String box,
            @RequestParam(required = false) String decision,
            @RequestParam(required = false) String voice,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model, RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        // The athlete's one conversation (04/10), read here and never from the request: a hidden field
        // used to carry the id back, and with it the only check standing between two athletes.
        UUID conversationId = history.mostRecentConversationId(user.id()).orElse(null);
        String tap = CoachActionTurns.tapOf(decision);
        boolean spoken = "1".equals(voice) && tap == null && box == null && noneOf(photos);
        ChatReply reply = answer(user.id(), message, photos, conversationId, box, tap, null, spoken);

        // The reply's own id when it has one - it is authoritative, including on failures that
        // happened after the thread was created. Falling back to the incoming id lost the thread
        // on every provider error, so the question was stored and then unreachable.
        UUID thread = reply.conversationId() != null ? reply.conversationId() : conversationId;
        if (htmxRequest == null) {
            if (!reply.isAnswered()) {
                redirect.addFlashAttribute("errorKey", reply.messageKey());
                if (reply.planLimit() != null) {
                    redirect.addFlashAttribute("planLimit", reply.planLimit());
                }
            }
            String draft = tap == null && !reply.questionKept() ? draftOf(message) : null;
            if (draft != null) {
                redirect.addFlashAttribute("chatDraft", draft);
            }
            return "redirect:/chat" + (reply.isAnswered() ? "#chat-ultimo" : "#chat-errore");
        }
        model.addAttribute("errorKey", reply.messageKey());
        // Al limite del piano il filo finisce con il fumetto di Myono che dice quando torna, e «Vedi i piani» (lotto 5).
        model.addAttribute("planLimit", reply.planLimit());
        if (!reply.questionKept()) {
            model.addAttribute("questionKept", false);
        }
        putThreadOnModel(model, user.id(), thread);
        if (spoken) {
            sayItAloud(model, reply);
        }
        // La risposta arriva nella chat aperta, e l'atleta la sta guardando: è vista (05/11). Senza, tornando alla Home il
        // pallino del fumetto si accendeva per la risposta appena letta. «Nuovo» no: è la risposta alla sua domanda.
        if (unread != null) {
            unread.seeNow(user.id());
        }
        return "fragments/chat-messages :: threadRefresh";
    }

    /**
     * «Annulla» sotto un «Fatto» del coach (08/12, {@link ChatService#undo}): rimette com'era, senza il modello, e risponde
     * con il filo come un messaggio. La conversazione è quella dell'atleta, letta qui; il messaggio si cerca dentro di lei e
     * per atleta. Conta nel secchio dei messaggi del giorno, come un «Confermo»: scrive una riga.
     */
    @PostMapping("/chat/undo")
    public String undo(@RequestParam(required = false) String message,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model, RedirectAttributes redirect) {
        CurrentUser user = currentUserProvider.get();
        UUID conversationId = history.mostRecentConversationId(user.id()).orElse(null);
        UUID messageId;
        try {
            messageId = message == null ? null : UUID.fromString(message.strip());
        } catch (IllegalArgumentException notAnId) {
            messageId = null;
        }
        ChatReply reply = !rateLimiter.tryConsumeFor(user.id(), "chat", messagesPerDay, Duration.ofDays(1))
                ? ChatReply.unavailable("chat.error.dailyLimit")
                : chat.undo(user.id(), conversationId, messageId);
        UUID thread = reply.conversationId() != null ? reply.conversationId() : conversationId;
        if (htmxRequest == null) {
            if (!reply.isAnswered()) {
                redirect.addFlashAttribute("errorKey", reply.messageKey());
            }
            return "redirect:/chat" + (reply.isAnswered() ? "#chat-ultimo" : "#chat-errore");
        }
        model.addAttribute("errorKey", reply.messageKey());
        putThreadOnModel(model, user.id(), thread);
        if (unread != null) {
            unread.seeNow(user.id());
        }
        return "fragments/chat-messages :: threadRefresh";
    }

    /** Se la richiesta non porta nessuna foto: un campo file vuoto arriva comunque, come una parte senza contenuto. */
    private static boolean noneOf(List<MultipartFile> photos) {
        return photos == null || photos.stream().allMatch(photo -> photo == null || photo.isEmpty());
    }

    /**
     * Quello che il telefono legge dopo un turno a voce, e cosa fa la chat vocale dopo (25/11): due attributi sul filo
     * ({@code data-spoken}, {@code data-voice-next}), scritti dal server e non ricavati dallo script dal fumetto, che porta
     * anche l'ora, «Nuovo», la riga di cosa il coach ha guardato e i bottoni.
     *
     * <ul>
     *   <li>Una risposta: il testo dell'ultimo messaggio del coach com'è salvato - quindi già passato dai controlli del
     *       server - senza segni, al più {@link #SPOKEN_CHARS} caratteri; poi la chat vocale ascolta di nuovo
     *       ({@code listen}).</li>
     *   <li>Una risposta con dei bottoni sotto (una proposta, il numero di un dolore): una frase fissa che dice di
     *       rispondere lì, e la chat vocale aspetta un tocco ({@code wait}). Il riepilogo di una proposta si legge sullo
     *       schermo: a voce si conferma solo quello che si è visto.</li>
     *   <li>Nessuna risposta (un tetto, il fornitore giù, una proposta aperta): la frase del motivo, e la chat vocale si
     *       chiude ({@code end}). Mai un altro tentativo da sola: ogni tentativo è una domanda.</li>
     * </ul>
     */
    private void sayItAloud(Model model, ChatReply reply) {
        Locale locale = LocaleContextHolder.getLocale();
        if (!reply.isAnswered()) {
            model.addAttribute("spokenText", messages.getMessage(reply.messageKey(), null, "", locale));
            model.addAttribute("voiceNext", "end");
            return;
        }
        if (Boolean.TRUE.equals(model.getAttribute("hasPendingAction"))) {
            model.addAttribute("spokenText", messages.getMessage("chat.voice.answerOnScreen", null, "", locale));
            model.addAttribute("voiceNext", "wait");
            return;
        }
        Object shown = model.getAttribute("messages");
        String last = "";
        if (shown instanceof List<?> thread) {
            for (Object each : thread) {
                if (each instanceof ChatMessageView message && message.fromCoach()) {
                    last = message.content();
                }
            }
        }
        model.addAttribute("spokenText", CoachReplyRenderer.toSpokenText(last, SPOKEN_CHARS,
                messages.getMessage("chat.voice.restInChat", null, "", locale)));
        model.addAttribute("voiceNext", "listen");
    }

    /**
     * Lo screenshot dei dati di un allenamento, dal «+» della sua riga sulla home (Luca, 13/10: «carica screenshot dei
     * dati [...] associandoli a quell'allenamento così che coach possa valutarli»). Si conferma in chat (Luca, «In
     * chat»): la foto fa il giro di ogni foto della chat - il ritmo dei messaggi, il tetto delle foto, la lettura - e il
     * coach la legge con lo strumento dell'allenamento da foto, che qui sa già su quale riga scrivere
     * ({@code CoachTools.ONTO_KEY}). La pagina arriva in chat, dove ci sono la lettura e la proposta.
     *
     * <p>L'allenamento deve essere dell'atleta: uno che non lo è risponde come uno che non c'è
     * ({@link ActivityService#sportOf}), e la lettura lo ricontrolla da sé ({@code WorkoutFromPhoto.find}). La frase
     * sotto il nome dell'atleta la scrive il server, come per una foto mandata senza parole.
     */
    @PostMapping("/chat/onto/{activityId}")
    public String screenshotOnto(@PathVariable UUID activityId,
            @RequestParam(name = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(required = false) String batch,
            @RequestParam(required = false) Integer part,
            @RequestParam(required = false) Integer of,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        CurrentUser user = currentUserProvider.get();
        String sportType = activities.sportOf(activityId, user.id());
        UUID conversationId = history.mostRecentConversationId(user.id()).orElse(null);
        Locale locale = LocaleContextHolder.getLocale();
        String sport = messages.getMessage("sport." + sportType.toLowerCase(Locale.ROOT), null, sportType, locale);
        String said = messages.getMessage("chat.photo.onto", new Object[] {sport}, locale);
        ChatReply reply;
        if (batch == null && part == null && of == null) {
            reply = answer(user.id(), said, photos, conversationId, null, null, activityId, false);
        } else {
            reply = onePhotoOf(user.id(), said, photos, conversationId, activityId, batch, part, of);
            if (reply == null) {
                // Non è l'ultima: tenuta, e lo script manda quella dopo.
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return null;
            }
        }
        if (!reply.isAnswered()) {
            redirect.addFlashAttribute("errorKey", reply.messageKey());
            if (reply.planLimit() != null) {
                redirect.addFlashAttribute("planLimit", reply.planLimit());
            }
        }
        return HtmxRedirect.answer("redirect:/chat" + (reply.isAnswered() ? "#chat-ultimo" : "#chat-errore"),
                redirect, request, response);
    }

    /**
     * «Aggiungi un dolore» nella pagina «Dolori e infortuni» (06/10, Luca: «fai possibilità di inserire anche
     * dolore»): la zona, il lato e il numero toccato vanno in chat come dopo un «mi fa male» detto al coach, con le
     * regole di sempre e la proposta per le sedute. Zona e lato da elenchi chiusi, il numero da 1 a 10 (lo 0 è «è
     * passato», e un dolore nuovo non è passato); un modulo scritto a mano torna alla pagina. Conta come un messaggio sul
     * secchio del giorno.
     */
    @PostMapping("/chat/pain/new")
    public String newPainFromPage(@RequestParam(required = false) String area,
            @RequestParam(required = false) String side, @RequestParam(required = false) String decision,
            RedirectAttributes redirect) {
        UUID userId = currentUserProvider.get().id();
        var where = app.myono.model.BodyArea.from(area);
        var which = app.myono.model.BodyArea.Side.from(side);
        String tap = CoachActionTurns.tapOf(decision);
        if (where.isEmpty() || which.isEmpty() || tap == null || !tap.chars().allMatch(Character::isDigit)
                || "0".equals(tap)) {
            return "redirect:/storico/infortuni";
        }
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            redirect.addFlashAttribute("errorKey", "chat.error.dailyLimit");
            return "redirect:/chat#chat-errore";
        }
        ChatReply reply = chat.newPainFromPage(userId, where.get(), which.get(), Integer.parseInt(tap));
        if (!reply.isAnswered()) {
            redirect.addFlashAttribute("errorKey", reply.messageKey());
            if (reply.planLimit() != null) {
                redirect.addFlashAttribute("planLimit", reply.planLimit());
            }
            return "redirect:/chat#chat-errore";
        }
        return "redirect:/chat#chat-ultimo";
    }

    /**
     * Al settimo giorno, «Segnalo fra gli infortuni» sulla carta «Come va?» (lotto 3, 06/10): la proposta va in chat, da
     * confermare con Sì e No (Luca, 06/10). Zona e lato da elenchi chiusi, e il dolore deve essere dell'atleta e
     * ancora aperto ({@code CoachOperations.proposeInjuryFromPain}). Conta sul secchio dei messaggi del giorno.
     */
    @PostMapping("/chat/pain/injury")
    public String injuryFromHome(@RequestParam(required = false) String area,
            @RequestParam(required = false) String side, RedirectAttributes redirect) {
        UUID userId = currentUserProvider.get().id();
        var where = app.myono.model.BodyArea.from(area);
        var which = app.myono.model.BodyArea.Side.from(side);
        if (where.isEmpty() || which.isEmpty()) {
            return "redirect:/";
        }
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            redirect.addFlashAttribute("errorKey", "chat.error.dailyLimit");
            return "redirect:/chat#chat-errore";
        }
        ChatReply reply = chat.injuryFromHome(userId, where.get(), which.get());
        if (!reply.isAnswered()) {
            redirect.addFlashAttribute("errorKey", reply.messageKey());
            if (reply.planLimit() != null) {
                redirect.addFlashAttribute("planLimit", reply.planLimit());
            }
            return "redirect:/chat#chat-errore";
        }
        return "redirect:/chat#chat-ultimo";
    }

    /**
     * «Proponimelo in chat» sotto la riga delle sedute aggiunte dopo un dolore (06/10): la proposta va in chat. Zona e
     * lato da elenchi chiusi, e il dolore deve essere dell'atleta e ancora aperto
     * ({@code CoachOperations.proposeAddedSessions}). Conta sul secchio dei messaggi del giorno.
     */
    @PostMapping("/chat/pain/added")
    public String addedSessionsFromHome(@RequestParam(required = false) String area,
            @RequestParam(required = false) String side, RedirectAttributes redirect) {
        UUID userId = currentUserProvider.get().id();
        var where = app.myono.model.BodyArea.from(area);
        var which = app.myono.model.BodyArea.Side.from(side);
        if (where.isEmpty() || which.isEmpty()) {
            return "redirect:/";
        }
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            redirect.addFlashAttribute("errorKey", "chat.error.dailyLimit");
            return "redirect:/chat#chat-errore";
        }
        ChatReply reply = chat.addedSessionsFromHome(userId, where.get(), which.get());
        if (!reply.isAnswered()) {
            redirect.addFlashAttribute("errorKey", reply.messageKey());
            if (reply.planLimit() != null) {
                redirect.addFlashAttribute("planLimit", reply.planLimit());
            }
            return "redirect:/chat#chat-errore";
        }
        return "redirect:/chat#chat-ultimo";
    }

    /**
     * «Proponimelo in chat» sotto i DOMS della home (lotto 3, 06/10): la proposta va in chat, da confermare con Sì e
     * No (L2). Niente dal modulo: i DOMS e le sedute li legge il server. Conta sul secchio dei messaggi del giorno.
     */
    @PostMapping("/chat/doms")
    public String domsFromHome(RedirectAttributes redirect) {
        UUID userId = currentUserProvider.get().id();
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            redirect.addFlashAttribute("errorKey", "chat.error.dailyLimit");
            return "redirect:/chat#chat-errore";
        }
        ChatReply reply = chat.domsFromHome(userId);
        if (!reply.isAnswered()) {
            redirect.addFlashAttribute("errorKey", reply.messageKey());
            if (reply.planLimit() != null) {
                redirect.addFlashAttribute("planLimit", reply.planLimit());
            }
            return "redirect:/chat#chat-errore";
        }
        return "redirect:/chat#chat-ultimo";
    }

    /**
     * What one post asks for, with every refusal that comes before the service as a reply of its own.
     *
     * <p>A photograph refused, the daily pace, the photo limit: they returned {@code "redirect:/chat"}
     * once, to an htmx post, and the conversation was replaced by a second copy of the application.
     * As replies they are answered the way every other outcome is.
     *
     * @param onto l'allenamento scelto con il «+» della sua riga, o null: la foto è la domanda, e la lettura sa già
     *     su quale riga scrivere
     * @param spoken un turno di una chat vocale: prima di ogni altra cosa chi la può fare
     *     ({@link VoiceChat#refusalFor}) e il suo ritmo ({@link #VOICE_TURNS_PER_MINUTE}), tutti e due prima che
     *     qualcosa si scriva o si paghi
     */
    private ChatReply answer(UUID userId, String message, List<MultipartFile> photos, UUID conversationId,
            String box, String tap, UUID onto, boolean spoken) {
        // Più foto di quelle che la domanda prende: fermata qui, prima di ogni conto e senza aprirne una (25/11).
        String tooMany = PhotoIntake.overTheMost(photos, onto != null ? PhotoIntake.CHARTS : PhotoIntake.CHAT);
        if (tooMany != null) {
            return ChatReply.unavailable(tooMany);
        }
        if (spoken) {
            String closed = voiceChat.refusalFor(userId);
            if (closed != null) {
                return ChatReply.unavailable(closed);
            }
            if (!rateLimiter.tryConsumeFor(userId, "voice", VOICE_TURNS_PER_MINUTE, Duration.ofMinutes(1))) {
                return ChatReply.unavailable(VOICE_TOO_FAST);
            }
        }
        // Per atleta, al giorno, e prima di tutto. Ogni messaggio scrive due righe, e le risposte
        // fisse del server - fuori tema, dieta, «chi sei» - non passano da nessun tetto AI: uno
        // script con la sessione riempiva il disco del database senza spendere un centesimo (scan
        // S-089). I tetti AI restano quelli che contano le chiamate al modello. Il messaggio e' suo e
        // non quello del ritmo al minuto: il secchio si riempie tutto insieme a fine giornata, e
        // «aspetta un momento» detto a chi deve aspettare ore e' un errore che non dice cosa fare.
        // Anche un «Sì» dei bottoni conta come un messaggio: su una proposta viva scrive due righe, e
        // su una chiusa nessuna, ma il secchio lo conta lo stesso.
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            return ChatReply.unavailable("chat.error.dailyLimit");
        }
        if (tap != null) {
            return chat.decide(userId, conversationId, tap);
        }
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(userId, photos)) {
            return ChatReply.unavailable("photo.error.tooMany");
        }
        PhotoIntake.Taken taken = imagesIn(photos, onto != null ? PhotoIntake.CHARTS : PhotoIntake.CHAT);
        if (taken.refused()) {
            return ChatReply.unavailable(taken.errorKey());
        }
        return asked(userId, message, taken.images(), conversationId, box, onto, spoken);
    }

    /**
     * Una delle foto del «+» di un allenamento mandate una per richiesta (14/10, {@link PhotoBatches}): null quando
     * non è l'ultima ed è stata tenuta, la risposta di sempre quando è l'ultima o quando qualcosa la rifiuta. Il tetto
     * dei messaggi conta all'ultima, quando la domanda parte. Tutto quello che arriva dal modulo si ricontrolla: il nome
     * della raccolta, i numeri, una foto per richiesta.
     *
     * <p><b>La prima foto prenota tutte le {@code of} nel tetto delle foto, insieme</b> (14/11, {@link PhotoUploadLimit#reserves}):
     * prima la raccolta contava una foto sola, e dieci richieste da dieci foto passavano un tetto di venti foto all'ora.
     * Prenotate una alla volta si sarebbe fermata a meta', con «persa» sulla settima. <b>E dalla seconda in poi una foto
     * senza la sua raccolta aperta si rifiuta prima di essere letta</b>: decodificata e poi buttata da
     * {@link PhotoBatches#keep}, era una foto letta fuori da ogni tetto, a ogni richiesta.
     */
    private ChatReply onePhotoOf(UUID userId, String said, List<MultipartFile> photos, UUID conversationId,
            UUID onto, String batch, Integer part, Integer of) {
        UUID batchId = batchId(batch);
        List<MultipartFile> sent = photos == null ? List.of()
                : photos.stream().filter(photo -> photo != null && !photo.isEmpty()).toList();
        if (batchId == null || part == null || of == null || part < 1 || of > ChatService.MAX_WORKOUT_PHOTOS
                || part > of || sent.size() != 1) {
            return ChatReply.unavailable("photo.error.missing");
        }
        if (part > 1 && !batches.isOpen(userId, batchId, onto, of)) {
            return ChatReply.unavailable("photo.error.notAllArrived");
        }
        if (part == 1 && !photoLimit.reserves(userId, of)) {
            return ChatReply.unavailable("photo.error.tooMany");
        }
        PhotoIntake.Taken taken = imagesIn(sent, PhotoIntake.CHARTS);
        if (taken.refused() || taken.images().isEmpty()) {
            return ChatReply.unavailable(taken.refused() ? taken.errorKey() : "photo.error.missing");
        }
        UploadedImage photo = taken.images().get(0);
        if (part < of) {
            batches.keep(userId, batchId, onto, part, of, photo);
            return null;
        }
        List<UploadedImage> all = batches.complete(userId, batchId, onto, of, photo);
        if (all == null) {
            return ChatReply.unavailable("photo.error.notAllArrived");
        }
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            return ChatReply.unavailable("chat.error.dailyLimit");
        }
        return asked(userId, said, all, conversationId, null, onto, false);
    }

    private static UUID batchId(String batch) {
        try {
            return batch == null ? null : UUID.fromString(batch);
        } catch (IllegalArgumentException notAName) {
            return null;
        }
    }

    /** La domanda, con le foto già lette e ogni tetto già passato. */
    private ChatReply asked(UUID userId, String message, List<UploadedImage> images, UUID conversationId,
            String box, UUID onto, boolean spoken) {
        // Dal «+» di un allenamento la foto è la domanda: senza, non c'è niente da leggere né da chiedere.
        if (onto != null && images.isEmpty()) {
            return ChatReply.unavailable("photo.error.missing");
        }
        // A photograph with nothing written is a whole turn: "look at this" is what people do with a
        // camera. The thread still needs a line of text under the athlete's name, because the image
        // is not kept - so one is supplied here, in their language, from the bundle. Doing it in the
        // controller rather than in the service keeps interface wording out of the service layer and
        // out of the database's only copy of what they said.
        // Dal «+» di un allenamento la riga la scrive il server anche lei (screenshotOnto): non sono parole dell'atleta,
        // e non si leggono per le note.
        boolean written = onto == null && message != null && !message.isBlank();
        String said = onto != null || written || images.isEmpty() ? message
                : messages.getMessage("chat.photo.sent", null, LocaleContextHolder.getLocale());
        // Detta a voce è la stessa domanda con una parola in più; ogni altra passa dalla strada di sempre, com'era.
        if (spoken) {
            return chat.ask(userId, conversationId, said, images, askedBy(userId, box), written, onto, true);
        }
        return chat.ask(userId, conversationId, said, images, askedBy(userId, box), written, onto);
    }

    /**
     * What the athlete wrote, for the way back: never the line the server writes for a photograph
     * alone, and at most one character past the box, so a refusal for length is still one and a
     * megabyte sent by hand does not travel in the session (S-201).
     */
    private static String draftOf(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        return message.length() > TextLimits.CHAT_QUESTION + 1
                ? message.substring(0, TextLimits.CHAT_QUESTION + 1) : message;
    }

    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     *
     * <p>The loop that used to live here called {@code getBytes()} on everything and judged it after,
     * so an oversized request was copied into the heap in full and then refused.
     */
    private PhotoIntake.Taken imagesIn(List<MultipartFile> photos, PhotoIntake.Most most) {
        return intake.from(photos, most);
    }

    /**
     * Puts one conversation on the model and returns the full page that draws it.
     *
     * <p>The camera's clip is for the page, not for the thread: it sat in {@link #putThreadOnModel}, so
     * every message sent computed what the fragment coming back never drew (scan round 3).
     */
    private String renderThread(Model model, UUID userId, UUID conversationId, boolean ahead) {
        putThreadOnModel(model, userId, conversationId);
        // Aperta la chat, è tutto visto (05/11): i messaggi del coach arrivati dopo l'apertura di prima portano «Nuovo», e il
        // pallino della barra di questa pagina si spegne - l'advice l'aveva letto prima che l'apertura fosse segnata. Una chat
        // preparata in sottofondo conta i «Nuovo» senza segnare niente: lo segna /chat/vista, quando lo script la mostra.
        if (unread != null) {
            model.addAttribute("newSince", ahead ? unread.seenUntil(userId).orElse(null) : unread.seeNow(userId).orElse(null));
            model.addAttribute("coachUnread", false);
        }
        // Whether to draw the clip. Nothing to attach a photograph to when no provider is
        // configured, and a control that can only fail is worse than no control.
        model.addAttribute("canSendPhotos", chat.canSendPhotos());
        // Il bottone della chat vocale (25/11, in prova): «on» per chi la può fare, «plan» per chi la vede ma ha un
        // piano che non la include (la frase del piano al posto del comando), niente per tutti gli altri. Il confine resta
        // il server, a ogni turno (answer).
        model.addAttribute("voiceChat", !voiceChat.offeredTo(userId) ? null
                : voiceChat.inThePlanOf(userId) ? "on" : "plan");
        return "chat/index";
    }

    private void putThreadOnModel(Model model, UUID userId, UUID conversationId) {
        putThreadOnModel(model, userId, conversationId, ChatHistoryService.firstPage());
    }

    private void putThreadOnModel(Model model, UUID userId, UUID conversationId, int limit) {
        model.addAttribute("conversationId", conversationId);
        var shown = conversationId == null
                ? List.<app.myono.dto.ChatMessageView>of()
                : history.messagesOf(conversationId, userId, limit);
        model.addAttribute("messages", shown);
        var live = conversationId == null ? java.util.Optional.<app.myono.service.CoachPendingActions.Pending>empty()
                : actionTurns.current(userId, conversationId);
        // I bottoni solo sotto la domanda della proposta: dopo un'altra risposta del coach un «Sì» o un «No» risponderebbe
        // a lei, non alla proposta (13/10). La proposta resta aperta, e un sì scritto la fa ripetere.
        boolean answerable = live.isPresent() && actionTurns.answerable(userId, conversationId, live.get());
        model.addAttribute("hasPendingAction", answerable);
        // La carta della proposta (16/11, come la vetrina): nel fumetto del coach che la porta, l'ultimo, al posto del primo
        // paragrafo del riepilogo; con le frecce di «Riorganizza» quando sposta sedute. Senza carta (una proposta che non tocca
        // sedute né date) resta la frase, e sotto le frecce come prima (F6, 31/10).
        app.myono.dto.ChatMessageView lastWord = shown.stream().filter(app.myono.dto.ChatMessageView::fromCoach)
                .reduce((first, second) -> second).orElse(null);
        app.myono.dto.ProposalCard card = answerable && lastWord != null
                ? actionTurns.cardOf(userId, live.get(), lastWord.content()).orElse(null) : null;
        model.addAttribute("pendingCard", card);
        model.addAttribute("pendingCardMessage", card != null && card.inBubble() ? lastWord : null);
        model.addAttribute("pendingWeek", answerable && card == null
                ? actionTurns.weekOf(userId, live.get()).orElse(null) : null);
        // Quali bottoni sotto: le undici pillole del dolore, le sue due strade, o «Confermo» e «Annulla» (05/10; dall'08/12 anche
        // sotto una settimana, che fino ad allora diceva «Applica» e «Lascia com'è»).
        model.addAttribute("pendingAsksARating", live.map(app.myono.service.CoachPendingActions.Pending::asksARating)
                .orElse(false));
        model.addAttribute("pendingOffersTwoWays", live.map(
                app.myono.service.CoachPendingActions.Pending::offersTwoWays).orElse(false));
        // E «com'è adesso?» su un dolore o un infortunio aperto: tre bottoni colorati (16/11).
        model.addAttribute("pendingChecksAPain", live.map(app.myono.service.CoachPendingActions.Pending::checksAPain)
                .orElse(false));
        // E le due strade di un allenamento da una foto, quando non è chiaro quale sia (10/10).
        model.addAttribute("pendingOffersAWorkoutChoice", live.map(
                app.myono.service.CoachPendingActions.Pending::offersAWorkoutChoice).orElse(false));
        // Grouped from the messages already read, not read a second time (scan S-139: the same query
        // ran twice on every render). Over the whole set rather than per page, which is why "show
        // earlier" re-renders the thread instead of prepending a chunk: a page boundary in the
        // middle of a day would print that day's heading twice.
        // I giorni con la mezzanotte dell'atleta (22/11): senza l'orologio, le prove che costruiscono il controller a mano,
        // quella di Roma, il fuso di chi non l'ha ancora detto.
        java.time.ZoneId zone = clock == null ? java.time.ZoneId.of("Europe/Rome") : clock.zoneOf(userId);
        var days = app.myono.dto.ChatDay.group(shown, zone);
        // The new sign-ups, for an admin (31/12): in their place in time, drawn and never stored as a message.
        if (model.getAttribute("newUsers") instanceof app.myono.dto.NewUsers fresh && fresh.any()) {
            days = app.myono.dto.ChatDay.withDayOf(days, fresh.at(), zone);
            model.addAttribute("newUsersDay", java.time.LocalDate.ofInstant(fresh.at(), zone));
            model.addAttribute("newUsersBefore", shown.stream()
                    .filter(message -> message.createdAt().isAfter(fresh.at())).findFirst().orElse(null));
        }
        model.addAttribute("chatDays", days);
        // Il messaggio della giornata di oggi, richiamato in cima alla chat e segnato nel filo (10/11).
        model.addAttribute("dayMessage", app.myono.dto.ChatDay.lastOfToday(days));
        // What the button needs: whether to appear at all, and what to ask for next. The count of
        // messages actually drawn, not the limit that was requested - a conversation of sixty asked
        // for a hundred still has sixty on screen, and the next request must say so.
        model.addAttribute("shownCount", shown.size());
        model.addAttribute("hasEarlier", conversationId != null
                && history.hasEarlierThan(conversationId, userId, shown.size()));
    }
}
