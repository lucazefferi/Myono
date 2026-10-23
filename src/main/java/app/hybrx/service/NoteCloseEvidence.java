package app.hybrx.service;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import app.hybrx.model.BodyArea;

/**
 * Se quello che l'atleta ha appena detto regge la chiusura di quella nota.
 *
 * <p>Nata il 23/10, da una cattura della chat. L'atleta: <i>«La spalla dx sta gradualmente guarendo, ho ricominciato a
 * fare le spinte con manubri su panca inclinata con carico ridotto»</i>. Il coach: <i>«Chiudere la nota "Ho operato il
 * crociato anteriore del ginocchio destro nel 2009, lesionato menisco mediale nel 2022": non vale più. Confermi?»</i>
 * - <i>«parlo di spalla e mi chiede di annullare la nota su un intervento chirurgico del ginocchio»</i>. Due errori del
 * modello nella stessa proposta: la nota sbagliata (l'id lo copia da un elenco di note, e il server controllava solo
 * che fosse una nota aperta dell'atleta), e una chiusura per una cosa che sta migliorando, che la regola 14 del prompt
 * già vietava. Il «sì» dell'atleta resta l'ultima parola; questo controllo toglie le proposte che non dovrebbe
 * nemmeno vedere.
 *
 * <p>Java, non il modello (Luca, 04/10): le zone le trova {@link BodyArea#namedIn}, il miglioramento due elenchi di
 * parole. Quello che non sa leggere lo lascia passare - una nota senza zone, un messaggio che non ne nomina («è
 * passato») - perché il controllo ferma solo quello che può dire sbagliato.
 */
final class NoteCloseEvidence {

    /** La nota parla di una parte del corpo, l'atleta di un'altra. */
    static final String ANOTHER_AREA = "the_note_is_about_another_body_area";

    /** L'atleta dice che migliora, non che è passato. */
    static final String STILL_HEALING = "improving_is_not_resolved";

    /** «Sta guarendo», «va meglio», «non è ancora», «carico ridotto»: migliora, quindi c'è ancora. */
    private static final Pattern IMPROVING = Pattern.compile(
            "\\b(?:sta|stanno|sto|si sta)\\s+(?:\\w+\\s+){0,2}(?:guarendo|migliorando|recuperando|passando|sistemando)\\b"
            + "|\\bva\\s+(?:\\w+\\s+){0,2}meglio\\b|\\bmeglio di prima\\b|\\bmigliorat[oaie]\\b|\\bin via di guarigione\\b"
            + "|\\bnon (?:e |sono |ha |hanno )?ancora\\b|\\bquasi\\s+(?:guarit|passat|risolt)\\w*|\\bcarico ridotto\\b|\\bsempre meno\\b|\\bpiano piano\\b"
            + "|\\bgetting\\s+better\\b|\\bimproving\\b|\\bhealing\\b|\\balmost\\s+(?:gone|healed)\\b|\\breduced load\\b");

    /** «È guarita», «non mi fa più male»: passato, e allora un «va meglio» accanto non conta. «Non è ancora guarita» no. */
    private static final Pattern RESOLVED = Pattern.compile(
            "(?<!quasi )(?<!ancora )(?<!non e )(?<!non )\\b(?:guarit[oaie]|risolt[oaie]|passat[oaie])\\b"
            + "|\\bnon (?:mi )?fa piu male\\b|\\bnon (?:la |lo |li |le )?sento piu\\b"
            + "|\\b(?:healed|resolved|gone)\\b");

    private NoteCloseEvidence() {
    }

    /**
     * Il motivo per non proporre la chiusura, o vuoto se le parole la reggono (o se non sa dirlo).
     *
     * @param note    il testo della nota che il modello vuole chiudere
     * @param message il messaggio dell'atleta di questo turno, o null
     */
    static Optional<String> refusal(String note, String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        Set<BodyArea> noteAreas = BodyArea.namedIn(note);
        Set<BodyArea> saidAreas = BodyArea.namedIn(message);
        if (!noteAreas.isEmpty() && !saidAreas.isEmpty() && Collections.disjoint(noteAreas, saidAreas)) {
            return Optional.of(ANOTHER_AREA);
        }
        String about = aboutTheNote(message, noteAreas);
        if (IMPROVING.matcher(about).find() && !RESOLVED.matcher(about).find()) {
            return Optional.of(STILL_HEALING);
        }
        return Optional.empty();
    }

    /**
     * Le frasi del messaggio che nominano una zona della nota: in «il ginocchio è guarito, la spalla va meglio» il
     * miglioramento è della spalla. Se nessuna frase ne nomina, il messaggio intero.
     */
    private static String aboutTheNote(String message, Set<BodyArea> noteAreas) {
        String plain = BodyArea.plain(message);
        if (noteAreas.isEmpty()) {
            return plain;
        }
        StringBuilder about = new StringBuilder();
        for (String sentence : plain.split("[.!?;\\n]+|,\\s+(?=(?:ma|mentre|invece|la|il|lo|le|i|gli|l')\\b)")) {
            if (!Collections.disjoint(BodyArea.namedIn(sentence), noteAreas)) {
                about.append(sentence).append(". ");
            }
        }
        return about.isEmpty() ? plain : about.toString();
    }
}
