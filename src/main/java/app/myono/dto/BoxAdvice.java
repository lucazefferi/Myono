package app.myono.dto;

import java.time.Instant;
import java.time.LocalDate;

import app.myono.model.DashboardBox;

/**
 * The coach's advice on file for one dashboard box, and everything needed to decide whether it
 * still answers the question.
 *
 * @param html      the advice, already through {@code CoachReplyRenderer}
 * @param writtenAt when it was written, shown under it so nobody reads Tuesday's advice as today's
 * @param day       the athlete's local date it was written on
 * @param stale     whether something the box is about has happened since
 * @param writesToday completions spent on this box on {@code day}
 * @param factsFingerprint the figures it was written from, or null for advice written before the
 *                         column existed - which counts as out of date
 */
public record BoxAdvice(String html, Instant writtenAt, LocalDate day, boolean stale,
        int writesToday, String factsFingerprint) {

    /**
     * Il titolo «Lettura della settimana», tolto sempre (Luca, 10/10: <i>«togli sempre la frase "lettura della
     * settimana"»</i>). Il prompt del riquadro sotto l'anello chiedeva «a short heading» sopra ai punti, e il modello
     * scriveva quello; il titolo in markdown ({@code ###}) non e' fra i tag permessi, quindi restava come testo nudo
     * fra il verdetto e i punti. Il prompt non lo chiede piu', e qui si toglie da quello gia' salvato: il titolo da
     * solo, in un suo tag o fra due tag, mai la frase dentro a una frase.
     */
    public BoxAdvice {
        html = withoutWeekHeading(html);
    }

    private static final String WEEK_HEADING = "(?:lettura della settimana|reading of the week|week(?:ly)? reading)";

    static String withoutWeekHeading(String html) {
        if (html == null) {
            return null;
        }
        return html
                .replaceAll("(?i)<(h[1-6]|p|strong)>\\s*" + WEEK_HEADING + "\\s*:?\\s*</\\1>\\s*", "")
                .replaceAll("(?i)(^|>|\\n|<br\\s*/?>)[ \\t]*" + WEEK_HEADING + "[ \\t]*:?[ \\t]*(?=\\s*<|\\n|$)", "$1");
    }

    /**
     * What is stored in place of advice the server withheld (scan S-105): the call was paid for, and
     * keeping its facts is what stops the next visit asking - and paying - for the same facts again.
     * A signal for the code, like {@link #CHANGE_MARKER}, never a word on the page:
     * {@code DashboardCommentService.stored} leaves it out.
     */
    public static final String WITHHELD = "WITHHELD";

    /** Whether this is the mark of withheld advice rather than advice; see {@link #WITHHELD}. */
    public boolean isWithheld() {
        return WITHHELD.equals(html);
    }

    /**
     * Whether this needs rewriting, given what the box measures.
     *
     * <p>The whole point of the per-box policy: a run landing makes the last session's advice wrong
     * and leaves the eight-week volume chart's advice exactly as right as it was.
     */
    public boolean needsRewriting(DashboardBox box, LocalDate today, String currentFacts) {
        // Before anything else: if the figures moved, the sentence about them is wrong, whatever
        // the box's own policy says. Every other rule here is an occasion somebody thought of in
        // advance - a workout, a new day, a new week - and the failure that kept being reported was
        // none of them. The percentage was recomputed on a different basis, the tile changed from
        // 162% to 0%, and the advice underneath went on quoting 162% because no event had happened.
        //
        // A null fingerprint is advice written before this existed. Out of date by definition.
        //
        // Not for a box about one day of eating, and a test caught this the hour it became possible.
        // The fingerprint is of the *training* figures - the week against the usual week, the ratio,
        // the last workout - and none of the eating card's numbers are in it. So a run landing changes
        // the fingerprint, which would have made this return true for the eating card and spent a
        // completion rewriting the day's food advice that nobody asked for, twice over on a day with
        // two sessions. That is the exact cost the workout listener was careful not to incur, avoided
        // there and then walked straight into here.
        //
        // The eating card has one occasion (its day turning) and one request (its button), and neither
        // of them is somebody else's figures moving.
        //
        // E quell'occasione si guarda PRIMA dell'impronta. L'impronta porta anche il giorno (fino al
        // 27/11 la fascia del giorno): un consiglio del cibo scritto ieri sera ha la data di ieri, e
        // alle otto di stamattina l'impronta dice oggi. Con l'impronta per prima si usciva qui con
        // false, il giorno girato non veniva mai guardato, e isAbout nascondeva quello vecchio: il
        // riquadro restava vuoto fino al bottone (scan S-085). Girato il giorno, decide la regola
        // del riquadro qui sotto.
        boolean itsDayTurned = box.isAboutOneDay() && !today.equals(day);
        if (!itsDayTurned && !java.util.Objects.equals(factsFingerprint, currentFacts)) {
            return box.writesUnprompted() && !box.isAboutOneDay();
        }
        return switch (box.refresh()) {
            case ON_EVENT -> stale;
            // Stale means the same thing everywhere: this is out of date, rewrite it. It used to
            // be ignored here, on the reasoning that one workout should not rewrite a seven-day
            // rolling figure - which is true, and is enforced where it belongs, in the listener
            // that decides which boxes a workout invalidates (it does not name this one). A flag
            // some boxes quietly disregard is a trap: V26 marked everything stale after the rules
            // changed, this box alone ignored it, and nobody would have known why.
            // For the eating card, "today" is the day of eating rather than the calendar day, so
            // this is what makes the morning advice happen: at 04:00 the stored day stops being the
            // current one and the box becomes something the page fetches.
            case DAILY -> stale || !day.equals(today);
            // No unprompted advice at all. The athlete can still ask a question under the box.
            case NEVER -> false;
        };
    }

    /**
     * Whether this advice is still about the day the card is showing.
     *
     * <p>Separate from {@link #needsRewriting} on purpose, because it answers a different question.
     * That one asks "should we spend a completion on this"; this one asks "may the athlete see what
     * we already have". For every box but the eating card the answer is always yes — Tuesday's reading of
     * the last session is still the right reading on Wednesday if nothing has been trained since,
     * and the timestamp under it says which day it belongs to.
     *
     * <p>The eating card is the exception, and it took a second pair of eyes on two phones to see it.
     * Its subject is not a rolling figure that spans days: it is <em>one day's eating</em>, the same
     * day the tiles above it count. A verdict from last night therefore survived the turn of the day
     * and sat under a card reading 0 kcal, still quoting yesterday's dinner. Being current and being
     * showable turn out to be two questions, and only the first one had an answer — so this is the
     * second, asked on the way out of the store rather than on the way in.
     *
     * <p>Nothing is deleted and nothing is spent by answering no: the row stays where it is until the
     * morning's advice is written over it.
     *
     * @param today for a box about one day, the day of eating rather than the calendar day — the
     *              caller picks, because it is the caller that knows which boundary the box uses
     */
    public boolean isAbout(DashboardBox box, LocalDate today) {
        return !box.isAboutOneDay() || day.equals(today);
    }

    /**
     * How much text is worth putting behind a control.
     *
     * <p>Roughly three lines of Italian on a 390px screen. Counted in characters because that is
     * what the server has: the clamp itself is done in CSS, which knows the font and the width and
     * is the only thing that can fold accurately — this only decides whether to draw the control at
     * all. Getting it a little wrong is cheap in one direction (a control that opens a comment
     * already fully visible) and cheap in the other (a comment of four lines shown whole).
     */
    private static final int LONG_ENOUGH_TO_FOLD = 190;

    /**
     * Whether this comment needs an "Espandi" under it.
     *
     * <p>Every card's comment folds now, not only the overall reading — three sentences of Italian
     * is five or six lines on a phone, under every card on the page. But a comment that already fits
     * must not carry a control that does nothing, which is what this decides.
     *
     * <p>Measured on the text rather than the markup: the html carries paragraph tags, and counting
     * those as text would fold a two-line comment because it happened to be in two paragraphs.
     */
    public boolean isLong() {
        // Senza la nota della diagnosi (01/12): è del server, e una lettura corta con la nota non si piega.
        String advice = app.myono.service.CoachTopicPolicy.withoutTheNote(adviceHtml());
        return advice != null
                && advice.replaceAll("<[^>]*>", "").strip().length() > LONG_ENOUGH_TO_FOLD;
    }

    /**
     * Il marcatore con cui il coach separa la modifica consigliata dal resto.
     *
     * <p>In inglese e in maiuscolo anche quando il consiglio e' scritto in italiano, come il
     * {@code NOTHING} dell'insight notturno: e' un segnale per il codice, non una parola per
     * l'atleta, e un marcatore che cambia con la lingua e' un marcatore che si perde in una delle
     * due. Non compare mai a schermo — quello che si vede e' il titolo del riquadro, che il
     * template scrive nella lingua giusta.
     */
    private static final String CHANGE_MARKER = "CHANGE_SUGGESTED:";

    /**
     * Il consiglio senza la modifica, che e' quello che resta nel riquadro rosa.
     *
     * <p>Tagliato all'inizio del paragrafo che contiene il marcatore e non al marcatore stesso:
     * tagliare li' lascerebbe un {@code <p>} aperto a meta', e il riquadro finirebbe con un
     * paragrafo vuoto.
     */
    public String adviceHtml() {
        if (html == null) {
            return null;
        }
        // La nota della diagnosi sta in fondo, dopo il marcatore (01/12): si toglie prima del taglio e si rimette dopo.
        String body = app.myono.service.CoachTopicPolicy.withoutTheNote(html);
        int at = body.indexOf(CHANGE_MARKER);
        if (at < 0) {
            return html;
        }
        int paragraph = body.lastIndexOf("<p", at);
        return body.substring(0, paragraph < 0 ? at : paragraph).strip()
                + app.myono.service.CoachTopicPolicy.noteOf(html);
    }

    /**
     * The question this advice ends with, when it ends with one.
     *
     * <p>Nearly every card closes by asking something — <i>"come stanno i tuoi polpacci dopo
     * l'allenamento di ieri?"</i> — and the box under it is where the athlete answers. Until this
     * existed the answer travelled to the chat on its own, so the coach received "sono ancora un po'
     * indolenziti ma stanno migliorando" with nothing in front of it: no idea what was sore, or that
     * anything had been asked. It read as a sentence out of nowhere and was turned away by the
     * perimeter as off-topic, which is exactly how it looked.
     *
     * <p>Taken from the text rather than stored beside it, because the question is not a separate
     * thing the coach produces: it is the last sentence of what it already wrote, and a second copy
     * would be a second thing to keep in step.
     *
     * @return the closing question, or null when the advice does not end in one
     */
    public String closingQuestion() {
        if (html == null) {
            return null;
        }
        // The tags out, the entities that survive them back to characters, and the whitespace
        // flattened: what is left is the sentence as the athlete read it on the card.
        // Senza la nota della diagnosi (01/12): la domanda è l'ultima frase del coach, e la nota viene dopo.
        String text = app.myono.service.CoachTopicPolicy.withoutTheNote(html).replaceAll("<[^>]*>", " ")
                .replace("&nbsp;", " ").replace("&#39;", "'").replace("&amp;", "&")
                .replaceAll("\s+", " ")
                .strip();
        if (!text.endsWith("?")) {
            return null;
        }
        // Back to the start of the last sentence. Not the whole paragraph: the card says several
        // things and only the last of them was addressed to the athlete.
        String question = text.substring(lastSentenceStart(text)).strip();
        return question.length() < 2 ? null : question;
    }

    /**
     * Dove comincia l'ultima frase di un testo: dopo l'ultimo punto, punto esclamativo, punto di domanda o a capo prima
     * dell'ultimo carattere; 0 quando il testo è una frase sola. Qui per la domanda di una carta, e per la chat, che mette
     * prima della domanda finale una frase che il server deve far dire ({@code CoachTopicPolicy.withTheSentences}).
     */
    public static int lastSentenceStart(String text) {
        for (int at = text.length() - 2; at >= 0; at--) {
            char here = text.charAt(at);
            if (here == '.' || here == '!' || here == '?' || here == '\n') {
                return at + 1;
            }
        }
        return 0;
    }

    /** How many more times this box may be written today. */
    public int writesLeftToday(LocalDate today, int perDay) {
        return day.equals(today) ? Math.max(0, perDay - writesToday) : perDay;
    }

}
