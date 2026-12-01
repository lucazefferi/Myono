package app.myono.service;

import java.time.LocalDate;
import java.util.Map;

import app.myono.dto.BoxAdvice;
import app.myono.model.DashboardBox;

/**
 * Quello che la home e la chat si dicono a vicenda: i riquadri della home di oggi per la chat, e l'ultima risposta della
 * chat di oggi per i riquadri. Una classe sola per le due direzioni, perché sono la stessa regola vista dai due lati.
 *
 * <p>Davide, 22/11: <i>«Ogni funzione deve avere contezza e conoscenza di quello che ha letto e che dice e che consiglia
 * nelle altre sezioni, e non devono esserci buchi, zone grigie o possibili conflitti»</i>. Fino ad allora i riquadri della
 * home si leggevano fra loro ({@code DashboardCommentService.appendOtherBoxes}), ma la chat non sapeva niente di loro e
 * loro niente della chat: «Myono dice» poteva consigliare un giorno leggero e la chat, un'ora dopo, le ripetute.
 *
 * <p>Né l'uno né l'altro sono fatti: sono parole del coach, scritte su cifre che possono essersi mosse. Le cifre si
 * prendono sempre dai blocchi datati; queste servono a non contraddirsi, o a dire perché si cambia idea. E nessuna delle
 * due entra in un'impronta: un messaggio in chat non fa riscrivere la home (sarebbe una riscrittura per riquadro a ogni
 * risposta), e un riquadro riscritto non cambia niente della chat, che rilegge tutto a ogni domanda.
 */
final class HomeAndChat {

    /** Quanto di ogni riquadro arriva alla chat: il verdetto e il suo perché, non la lettura intera (i token di ogni domanda). */
    static final int HOME_CHARS_FOR_THE_CHAT = 600;

    /** Quanto dell'ultima risposta della chat arriva a un riquadro. */
    static final int CHAT_CHARS_FOR_THE_HOME = 1200;

    /** L'istruzione accanto ai riquadri, nel prompt della chat. */
    static final String HOME_FOR_THE_CHAT = """

            WHAT THEIR HOME PAGE SAYS TODAY - your own words, written under the cards of their home today (the
            reading at the top, the last workout, their eating, their gym cards). They have read them. They are
            NOT facts: every figure and date comes from the blocks above, and where these disagree with them they
            were written from older numbers. Do not contradict them without saying why ("this morning I told you
            to keep it easy; with the pain you describe now, it is a rest day"), and do not repeat them back: build
            on them.
            """;

    /** L'istruzione accanto alla risposta della chat, nel prompt di ogni riquadro: dentro all'impronta del prompt. */
    static final String CHAT_FOR_THE_HOME = """

            WHAT YOU TOLD THEM IN THE CHAT TODAY - your latest reply there, about whatever they asked. They have read
            it. It is NOT a source of facts (every figure and date comes from the dated blocks above), but it is
            your word: do not advise the opposite on this card without saying what changed, and do not repeat it
            back - this card adds its own part.
            """;

    private HomeAndChat() {
    }

    /**
     * I riquadri della home scritti oggi, per la chat: nessuno, e il blocco non c'è.
     *
     * @param advice i riquadri sul file, come li legge {@code DashboardCommentRepository.advice}
     * @param today  il giorno dell'atleta: un riquadro di ieri non è quello che ha davanti
     */
    static void homeForTheChat(StringBuilder text, Map<DashboardBox, BoxAdvice> advice, LocalDate today) {
        if (advice == null || advice.isEmpty()) {
            return;
        }
        StringBuilder cards = new StringBuilder();
        for (DashboardBox box : DashboardBox.values()) {
            BoxAdvice written = advice.get(box);
            if (written == null || written.html() == null || !today.equals(written.day())) {
                continue;
            }
            // Senza la nota (01/12): c'è sotto ogni riquadro, e cinque volte la stessa frase fissa in ogni turno della chat
            // sarebbe testo pagato che non dice niente del riquadro.
            String said = CoachReplyRenderer.toPlainText(CoachTopicPolicy.withoutTheNote(written.html())).strip();
            if (!said.isEmpty()) {
                cards.append("- ").append(box.id()).append(": ").append(cut(said, HOME_CHARS_FOR_THE_CHAT)).append('\n');
            }
        }
        if (cards.length() > 0) {
            text.append(HOME_FOR_THE_CHAT).append(cards);
        }
    }

    /**
     * L'ultima risposta della chat di oggi, per un riquadro: vuota, e il blocco non c'è.
     *
     * @param reply il Markdown del coach com'è salvato ({@code ChatHistoryService.latestFromTheCoach})
     */
    static void chatForTheHome(StringBuilder text, String reply) {
        if (reply == null || reply.isBlank()) {
            return;
        }
        String plain = reply.replaceAll("(?m)^#{1,6}\\s*", "").replace("**", "").strip();
        if (!plain.isEmpty()) {
            text.append(CHAT_FOR_THE_HOME).append('"').append(cut(plain, CHAT_CHARS_FOR_THE_HOME)).append("\"\n");
        }
    }

    /** Fino a {@code max} caratteri, chiusi sull'ultima fine di frase che ci sta; i puntini se il testo continua. */
    static String cut(String text, int max) {
        String flat = text.replaceAll("\\s+", " ").strip();
        if (flat.length() <= max) {
            return flat;
        }
        String head = flat.substring(0, max);
        // Un'emoji è due caratteri: tagliata fra i due, al fornitore arrivava mezza (revisione del 22/11).
        if (Character.isHighSurrogate(head.charAt(head.length() - 1))) {
            head = head.substring(0, head.length() - 1);
        }
        int end = Math.max(head.lastIndexOf(". "), Math.max(head.lastIndexOf("? "), head.lastIndexOf("! ")));
        return (end > max / 2 ? head.substring(0, end + 1) : head.strip()) + " …";
    }
}
