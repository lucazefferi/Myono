package app.myono.controller;

import java.io.Serializable;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.TextLimits;
import app.myono.model.BodyArea;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.CheckUpTalk;
import app.myono.service.CoachActionTurns;
import app.myono.service.DailyCheckInService;
import app.myono.util.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * «Come stai oggi?» in cima al check-up (03/11): manda solo il testo, e il foglio resta aperto con i cinque valori già
 * scelti. Un modulo suo, fratello di quello del check-up e mai dentro (src/main/resources/CLAUDE.md, il foglio).
 *
 * <p>Con lo script la risposta è il giro solo, aggiunto in fondo alla chat del foglio; senza, la pagina del check-up con
 * il foglio aperto, all'ancora della chat. I giri stanno nella sessione, per il giorno del check-up: si rileggono alla
 * riapertura del foglio, e una sessione persa (un rilascio) li perde - non le parole, che sono già nel check-up di oggi
 * o, se il check-up non c'è ancora, aspettano il salvataggio qui ({@link #heldWords}).
 *
 * <p>Il testo conta sul secchio dei check-up dell'ora (dodici): ogni frase può far leggere le note, nella corsia pagata,
 * e un ciclo su questa strada sarebbe un ciclo sul fornitore (la ragione di C-1). Un numero di un dolore conta sul
 * secchio dei messaggi del giorno, come «Aggiungi un dolore».
 */
@Controller
public class CheckUpTalkController {

    /** La chat del check-up di oggi, nella sessione. */
    static final String THREAD = "myono.checkUpTalk";

    /** Dove torna un invio senza script: il foglio aperto, all'ancora della chat. */
    private static final String BACK = "redirect:/check-up?compila=true#checkin-say";

    /** I giri di oggi, e le parole che aspettano il check-up (null quando sono già scritte). */
    record Thread(UUID userId, LocalDate day, List<CheckUpTalk.Turn> turns, String held) implements Serializable {
    }

    private final CheckUpTalk talk;
    private final DailyCheckInService checkIns;
    private final AthleteClock clock;
    private final CurrentUserProvider currentUser;
    private final RateLimiter rateLimiter;
    private final long checkInsPerHour;
    private final long messagesPerDay;
    private final app.myono.service.DashboardService dashboard;

    public CheckUpTalkController(CheckUpTalk talk, DailyCheckInService checkIns, AthleteClock clock,
            CurrentUserProvider currentUser, RateLimiter rateLimiter,
            @Value("${app.ratelimit.check-ins-per-hour:12}") long checkInsPerHour,
            @Value("${app.ratelimit.chat-messages-per-day:300}") long messagesPerDay,
            app.myono.service.DashboardService dashboard) {
        this.dashboard = dashboard;
        this.talk = talk;
        this.checkIns = checkIns;
        this.clock = clock;
        this.currentUser = currentUser;
        this.rateLimiter = rateLimiter;
        this.checkInsPerHour = checkInsPerHour;
        this.messagesPerDay = messagesPerDay;
    }

    /**
     * Una frase: letta da Java, tenuta con il check-up, e il giro con la risposta. Vuota si rifiuta con la frase; più lunga
     * della casella si taglia, come ogni testo libero (src/main/resources/CLAUDE.md, i limiti dei campi): gli a capo del
     * browser sono due caratteri e il {@code maxlength} ne conta uno.
     */
    @PostMapping("/check-up/scrivi")
    public String say(@RequestParam(required = false) String testo, Model model, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response, HttpSession session) {
        UUID userId = currentUser.get().id();
        String words = wordsOf(testo);
        if (words.isEmpty()) {
            return refused("checkin.say.error.empty", words, model, redirect, request, response);
        }
        if (!rateLimiter.tryConsumeFor(userId, "check-in", checkInsPerHour, Duration.ofHours(1))) {
            return refused("checkin.error.tooFast", words, model, redirect, request, response);
        }
        LocalDate day = checkIns.day(userId);
        CheckUpTalk.Turn read = talk.turnFor(words, clock.now(userId).today(), LocaleContextHolder.getLocale());
        CheckUpTalk.Kept kept = talk.keep(userId, read);
        if (kept.written()) {
            // The ring reads these words (a fever): with today's check-up already saved nobody else recounts it.
            dashboard.invalidate(userId);
        }
        Thread thread = threadOf(session, userId, day);
        List<CheckUpTalk.Turn> turns = new ArrayList<>(thread.turns());
        turns.add(kept.turn());
        while (turns.size() > CheckUpTalk.MOST_TURNS) {
            turns.remove(0);
        }
        String held = kept.written() ? thread.held()
                : DailyCheckInService.joined(thread.held(), words);
        session.setAttribute(THREAD, new Thread(userId, day, List.copyOf(turns), held));
        if (request.getHeader("HX-Request") == null) {
            return BACK;
        }
        model.addAttribute("turn", kept.turn());
        return "fragments/daily-check-in :: sayTurn";
    }

    /**
     * Il numero di un dolore del giro, dalla scala dei dolori: zona e lato da elenchi chiusi e del giro, il numero da 1
     * a 10. Segnato come «Aggiungi un dolore», e il giro torna con la risposta al posto della scala.
     */
    @PostMapping("/check-up/dolore")
    public String rate(@RequestParam(required = false) String giro, @RequestParam(required = false) String area,
            @RequestParam(required = false) String side, @RequestParam(required = false) String decision,
            Model model, RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response,
            HttpSession session) {
        UUID userId = currentUser.get().id();
        Thread thread = threadOf(session, userId, checkIns.day(userId));
        Optional<CheckUpTalk.Turn> turn = thread.turns().stream().filter(one -> one.id().equals(giro)).findFirst();
        Optional<BodyArea> where = BodyArea.from(area);
        Optional<BodyArea.Side> which = BodyArea.Side.from(side);
        String tap = CoachActionTurns.tapOf(decision);
        Optional<CheckUpTalk.Pain> waiting = turn.isEmpty() || where.isEmpty() || which.isEmpty() ? Optional.empty()
                : turn.get().waiting(where.get(), which.get());
        if (waiting.isEmpty() || tap == null || !tap.chars().allMatch(Character::isDigit) || "0".equals(tap)) {
            // Un modulo scritto a mano, o una scala già risposta in un'altra scheda: niente da segnare.
            return turn.isEmpty() ? goneTurn(model, redirect, request, response)
                    : answer(turn.get(), null, model, redirect, request);
        }
        if (!rateLimiter.tryConsumeFor(userId, "chat", messagesPerDay, Duration.ofDays(1))) {
            return answer(turn.get(), "chat.error.dailyLimit", model, redirect, request);
        }
        Optional<CheckUpTalk.Pain> answered = talk.rate(userId, waiting.get(), Integer.parseInt(tap),
                LocaleContextHolder.getLocale());
        if (answered.isEmpty()) {
            return answer(turn.get(), "chat.action.expired", model, redirect, request);
        }
        CheckUpTalk.Turn now = turn.get().answered(answered.get());
        List<CheckUpTalk.Turn> turns = new ArrayList<>(thread.turns());
        turns.replaceAll(one -> one.id().equals(now.id()) ? now : one);
        session.setAttribute(THREAD, new Thread(thread.userId(), thread.day(), List.copyOf(turns), thread.held()));
        return answer(now, null, model, redirect, request);
    }

    /** What the box sent, with its line ends made one character and cut at the box's ceiling. */
    static String wordsOf(String typed) {
        String words = typed == null ? "" : typed.replace("\r\n", "\n").strip();
        return words.length() > TextLimits.CHECKIN_FEEDBACK ? words.substring(0, TextLimits.CHECKIN_FEEDBACK).strip() : words;
    }

    /** I giri di oggi per il foglio: vuoto per un altro giorno, o per un altro atleta nella stessa sessione. */
    public static List<CheckUpTalk.Turn> turnsOf(HttpSession session, UUID userId, LocalDate day) {
        return session == null ? List.of() : threadOf(session, userId, day).turns();
    }

    /** Le parole che aspettano il check-up di oggi, o null. */
    public static String heldWords(HttpSession session, UUID userId, LocalDate day) {
        return session == null ? null : threadOf(session, userId, day).held();
    }

    /** Il check-up è salvato con le parole: non aspettano più. */
    public static void wordsSaved(HttpSession session, UUID userId, LocalDate day) {
        if (session == null) {
            return;
        }
        Thread thread = threadOf(session, userId, day);
        if (thread.held() != null) {
            session.setAttribute(THREAD, new Thread(userId, day, thread.turns(), null));
        }
    }

    private static Thread threadOf(HttpSession session, UUID userId, LocalDate day) {
        return session.getAttribute(THREAD) instanceof Thread thread && thread.userId().equals(userId)
                && thread.day().equals(day) ? thread : new Thread(userId, day, List.of(), null);
    }

    /** Il giro, con una frase d'errore o senza: scambiato al suo posto, o la pagina del foglio senza script. */
    private static String answer(CheckUpTalk.Turn turn, String errorKey, Model model, RedirectAttributes redirect,
            HttpServletRequest request) {
        if (request.getHeader("HX-Request") == null) {
            if (errorKey != null) {
                redirect.addFlashAttribute("sayErrorKey", errorKey);
            }
            return BACK;
        }
        model.addAttribute("turn", turn);
        model.addAttribute("turnErrorKey", errorKey);
        return "fragments/daily-check-in :: sayTurn";
    }

    /** Un giro che non c'è più (la sessione è cambiata): la frase nel posto delle frasi della chat. */
    private static String goneTurn(Model model, RedirectAttributes redirect, HttpServletRequest request,
            HttpServletResponse response) {
        return refused("checkin.say.error.gone", null, model, redirect, request, response);
    }

    /**
     * Un invio respinto torna com'era scritto (src/main/resources/CLAUDE.md): con lo script la frase sola nel posto delle
     * frasi della chat, e la casella resta com'è; senza, il foglio aperto con le parole nella casella.
     */
    private static String refused(String key, String words, Model model, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response) {
        if (request.getHeader("HX-Request") == null) {
            redirect.addFlashAttribute("sayErrorKey", key);
            if (words != null && !words.isEmpty()) {
                redirect.addFlashAttribute("sayDraft", words);
            }
            return BACK;
        }
        response.setHeader("HX-Retarget", "#checkin-say-error");
        response.setHeader("HX-Reswap", "innerHTML");
        model.addAttribute("sayErrorKey", key);
        return "fragments/daily-check-in :: sayError";
    }
}
