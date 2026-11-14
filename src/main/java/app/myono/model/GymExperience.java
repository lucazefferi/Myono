package app.myono.model;

import java.util.Locale;

/**
 * Da quanto l'atleta si allena in palestra: decide quanto è complicata la scheda che gli si scrive.
 *
 * <p>Chiesto il 04/10 (Luca: <i>«Myono prima di creare la scheda deve raccogliere più dati»</i>), nel
 * builder delle schede. Lo scrittore sapeva già quanto l'atleta solleva - i carichi delle schede in corso
 * - ma non se lo squat lo ha mai fatto: a chi comincia una scheda con tre esercizi tecnici nuovi è una
 * scheda che non segue. Un vocabolario e non una frase libera, come {@link GymFocus}; le regole su serie,
 * ripetizioni e recuperi restano quelle che il modello usa già («regole come oggi», Luca).
 */
public enum GymExperience {

    /** Non lo dice: decide il coach da quello che sa. */
    COACH_DECIDES(null),

    /** Comincia ora. */
    BEGINNER("Experience in the gym: starting now. Machines and simple movements first, technique notes on"
            + " every exercise, no advanced techniques."),

    /** Da qualche mese a due anni. */
    UNDER_TWO_YEARS("Experience in the gym: under two years. They know the basic lifts; no advanced techniques."),

    /** Più di due anni. */
    OVER_TWO_YEARS("Experience in the gym: over two years. Free weights and the main lifts are fine.");

    private final String instruction;

    GymExperience(String instruction) {
        this.instruction = instruction;
    }

    /** Il suffisso della chiave di messaggio, che è anche il valore che arriva dal modulo. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** La riga da mettere nel prompt, o {@code null} quando non l'ha detto. */
    public String instruction() {
        return instruction;
    }

    /** Il valore che arriva dal modulo, o {@link #COACH_DECIDES}: mai {@code valueOf} su una stringa del modulo. */
    public static GymExperience fromId(String id) {
        if (id != null) {
            for (GymExperience experience : values()) {
                if (experience.id().equalsIgnoreCase(id.trim())) {
                    return experience;
                }
            }
        }
        return COACH_DECIDES;
    }
}
