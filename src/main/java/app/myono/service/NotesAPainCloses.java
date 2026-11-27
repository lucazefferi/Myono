package app.myono.service;

import java.util.EnumSet;
import java.util.regex.Pattern;

import app.myono.model.BodyArea;

/**
 * Quale nota chiude un dolore passato (07/11, Luca: <i>«Le note [...] chiuderle [...] ogni volta che un'azione dell'utente
 * le smentisce (ad esempio, se nel checkup mattutino sui dolori segna è passato, oppure se in chat scrive che non ha più
 * quel dolore)»</i>).
 *
 * <p>Java, non il modello, come {@link NoteCloseEvidence}: una nota che parla di quella zona sola ({@link BodyArea#namedIn}),
 * di un dolore (le parole di {@link DurableNote#PAIN_WORDS}), non del lato opposto, e non di un intervento o di una lesione.
 * Tutto il resto resta aperto, perché una chiusura sbagliata toglie al coach una cosa vera:
 * <ul>
 * <li>una nota con due zone non si chiude per una sola (2026-11-04 (6)): la spalla che fa ancora male resterebbe fuori da
 * ogni prompt;</li>
 * <li>una nota senza parole del dolore - «preferisce correre in pista» con il ginocchio dentro - non parla di quel dolore;</li>
 * <li>«ha operato il crociato nel 2009», «lesione al menisco»: è la storia del ginocchio, e resta vera dopo che il dolore di
 * oggi è passato.</li>
 * </ul>
 * La nota chiusa va in «Non più vere», e si riapre. Una nota con quella zona e altre si divide prima
 * ({@link #namesItAmongOthers}, 27/11), e si chiude il suo pezzo.
 */
final class NotesAPainCloses {

    private static final Pattern PAIN = Pattern.compile(DurableNote.PAIN_WORDS);

    /** Un intervento, una lesione, una protesi: la storia di una zona, che un dolore passato non smentisce. */
    private static final Pattern HISTORY = Pattern.compile(
            "\\b(?:operat|intervent|chirurg|lesion|lesionat|rottur|frattur|protesi|crociat|menisc|ricostru"
            + "|surgery|operated|torn|tear|fractur|reconstruct)\\w*");

    private NotesAPainCloses() {
    }

    /**
     * Se questa nota la chiude il dolore passato in questa zona, da questo lato.
     *
     * @param note il testo della nota
     * @param area la zona del dolore passato
     * @param side il suo lato; {@code NONE} o {@code BOTH} non escludono nessun lato
     */
    static boolean closes(String note, BodyArea area, BodyArea.Side side) {
        if (note == null || note.isBlank() || area == null) {
            return false;
        }
        if (!BodyArea.namedIn(note).equals(EnumSet.of(area))) {
            return false;
        }
        String plain = BodyArea.plain(note);
        if (!PAIN.matcher(plain).find() || HISTORY.matcher(plain).find()) {
            return false;
        }
        BodyArea.Side said = BodyArea.Side.namedIn(note);
        return !(oneSide(side) && oneSide(said) && said != side);
    }

    /**
     * Se questa nota nomina il dolore passato insieme ad altre zone (27/11): la regola qui sopra non la chiude, e allora si
     * divide, perché il dolore passato non resti dentro a una nota aperta. Le stesse condizioni di {@link #closes} - le
     * parole del dolore, niente storia - tranne la zona sola; il lato si guarda sul pezzo, dopo la divisione.
     */
    static boolean namesItAmongOthers(String note, BodyArea area, BodyArea.Side side) {
        if (note == null || note.isBlank() || area == null) {
            return false;
        }
        java.util.Set<BodyArea> zones = BodyArea.namedIn(note);
        if (!zones.contains(area) || zones.size() < 2) {
            return false;
        }
        String plain = BodyArea.plain(note);
        return PAIN.matcher(plain).find() && !HISTORY.matcher(plain).find();
    }

    private static boolean oneSide(BodyArea.Side side) {
        return side == BodyArea.Side.LEFT || side == BodyArea.Side.RIGHT;
    }
}
