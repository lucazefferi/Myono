package app.myono.service;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import app.myono.model.BodyArea;

/**
 * Se quello che l'atleta ha appena detto regge la chiusura di quella nota - o di quell'infortunio, o di quel dolore.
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
 * <p><b>E una nota con due zone non si chiude per una sola</b> (04/11, DA-FARE §54). Luca: <i>«È passato solo il
 * ginocchio, la spalla ancora fa lievemente male»</i>, poi <i>«Segna te il ginocchio guarito»</i>, e il coach proponeva di
 * chiudere la nota che teneva insieme spalla e ginocchio: il controllo rifiutava solo zone del tutto diverse. Ora una
 * zona della nota che il messaggio non dice passata ferma la chiusura ({@link #PARTLY}), e il coach propone di
 * riscrivere la nota con quello che resta ({@code CoachOperations.proposeNoteRewrite}).
 *
 * <p>Java, non il modello (Luca, 04/10): le zone le trova {@link BodyArea#namedIn}, il miglioramento e il dolore che resta
 * due elenchi di parole. Quello che non sa leggere lo lascia passare - una nota senza zone, un messaggio che non ne nomina
 * («è passato») - perché il controllo ferma solo quello che può dire sbagliato. Per segnare guarito un infortunio o
 * togliere un dolore dalla chat serve di più: che il messaggio lo dica passato ({@link #saysItPassed}), perché «guarito» è
 * una frase dell'atleta e mai un giudizio del coach.
 */
final class NoteCloseEvidence {

    /** La nota parla di una parte del corpo, l'atleta di un'altra. */
    static final String ANOTHER_AREA = "the_note_is_about_another_body_area";

    /** L'atleta dice che migliora, o che fa ancora male, non che è passato. */
    static final String STILL_HEALING = "improving_is_not_resolved";

    /** Nomina anche una zona che l'atleta non ha detto passata: «segna il ginocchio guarito» su spalla e ginocchio. */
    static final String PARTLY = "only_part_of_it_has_passed";

    /** Il messaggio non dice che è passato: per un infortunio o un dolore il server vuole le parole dell'atleta. */
    static final String NOT_SAID = "the_athlete_did_not_say_it_has_passed";

    /** «Sta guarendo», «va meglio», «non è ancora», «carico ridotto»: migliora, quindi c'è ancora. */
    private static final Pattern IMPROVING = Pattern.compile(
            "\\b(?:sta|stanno|sto|si sta)\\s+(?:\\w+\\s+){0,2}(?:guarendo|migliorando|recuperando|passando|sistemando)\\b"
            + "|\\bva\\s+(?:\\w+\\s+){0,2}meglio\\b|\\bmeglio di prima\\b|\\bmigliorat[oaie]\\b|\\bin via di guarigione\\b"
            + "|\\bnon (?:e |sono |ha |hanno )?ancora\\b|\\bquasi\\s+(?:guarit|passat|risolt)\\w*|\\bcarico ridotto\\b|\\bsempre meno\\b|\\bpiano piano\\b"
            + "|\\bgetting\\s+better\\b|\\bimproving\\b|\\bhealing\\b|\\balmost\\s+(?:gone|healed)\\b|\\breduced load\\b");

    /**
     * «La spalla ancora fa lievemente male», «mi fa ancora male», «still hurts» (04/11): non migliora nemmeno, c'è. Era la
     * metà della frase di Luca che nessun elenco leggeva.
     */
    private static final Pattern STILL_THERE = Pattern.compile(
            "\\bancora\\s+(?:mi\\s+|lo\\s+|la\\s+)?(?:fa|da|fanno)\\s+(?:\\w+\\s+){0,2}(?:male|fastidio)\\b"
            + "|\\b(?:fa|da|fanno)\\s+ancora\\s+(?:\\w+\\s+){0,2}(?:male|fastidio)\\b"
            + "|\\b(?:la|lo|li|le)\\s+sento\\s+ancora\\b|\\bstill\\s+(?:hurts?|sore|painful)\\b");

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
        return refusal(BodyArea.namedIn(note), message);
    }

    /**
     * Lo stesso per una cosa di cui si sanno già le zone: una nota, un infortunio ({@code AthleteInjury#zones}), un
     * dolore (la sua).
     *
     * <p>Ogni zona deve essere chiusa dal messaggio: nominata, e non in una frase che dice che migliora o fa ancora male.
     * Nessuna nominata: {@link #ANOTHER_AREA}. Nominate ma nessuna chiusa: {@link #STILL_HEALING}. Chiuse solo alcune:
     * {@link #PARTLY}.
     *
     * @param zones   le zone della cosa da chiudere; vuote quando non ne nomina
     * @param message il messaggio dell'atleta di questo turno, o null
     */
    static Optional<String> refusal(Set<BodyArea> zones, String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        Set<BodyArea> said = BodyArea.namedIn(message);
        if (zones.isEmpty() || said.isEmpty()) {
            return stillThere(BodyArea.plain(message)) ? Optional.of(STILL_HEALING) : Optional.empty();
        }
        if (Collections.disjoint(zones, said)) {
            return Optional.of(ANOTHER_AREA);
        }
        Set<BodyArea> closed = EnumSet.noneOf(BodyArea.class);
        for (BodyArea zone : zones) {
            if (said.contains(zone) && !stillThere(about(message, EnumSet.of(zone)))) {
                closed.add(zone);
            }
        }
        if (closed.isEmpty()) {
            return Optional.of(STILL_HEALING);
        }
        return closed.containsAll(zones) ? Optional.empty() : Optional.of(PARTLY);
    }

    /**
     * Se il messaggio dice passato quello che ha queste zone: «guarito», «passato», «non mi fa più male», nelle frasi che
     * le nominano - o nel messaggio intero quando non ne nomina nessuna («è passato»). Per segnare guarito un infortunio e
     * togliere un dolore dalla chat (04/11) non basta che non dica «va meglio».
     */
    static boolean saysItPassed(Set<BodyArea> zones, String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        return RESOLVED.matcher(about(message, zones)).find();
    }

    /** Migliora o fa ancora male, e non dice anche che è passato. */
    private static boolean stillThere(String text) {
        return (IMPROVING.matcher(text).find() || STILL_THERE.matcher(text).find()) && !RESOLVED.matcher(text).find();
    }

    /**
     * Le frasi del messaggio che nominano una di queste zone: in «il ginocchio è guarito, la spalla va meglio» il
     * miglioramento è della spalla. Se nessuna frase ne nomina, il messaggio intero.
     */
    private static String about(String message, Set<BodyArea> zones) {
        String plain = BodyArea.plain(message);
        if (zones.isEmpty()) {
            return plain;
        }
        StringBuilder about = new StringBuilder();
        for (String sentence : plain.split("[.!?;\\n]+|,\\s+(?=(?:ma|mentre|invece|la|il|lo|le|i|gli|l')\\b)")) {
            if (!Collections.disjoint(BodyArea.namedIn(sentence), zones)) {
                about.append(sentence).append(". ");
            }
        }
        return about.isEmpty() ? plain : about.toString();
    }
}
