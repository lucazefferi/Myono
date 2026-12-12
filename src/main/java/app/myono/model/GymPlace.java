package app.myono.model;

import java.util.List;
import java.util.Locale;

/**
 * Dove si allena: decide con che cosa si può scrivere la scheda.
 *
 * <p>Chiesto il 04/10 nel builder delle schede. La regola del prompt dice «solo l'attrezzatura di una
 * palestra normale», e a chi si allena in casa con due manubri una scheda con la panca e il cavo è una
 * scheda da riscrivere. Questa riga restringe quella regola, non la cambia.
 */
public enum GymPlace {

    /** Una palestra completa: la regola del prompt com'è. */
    FULL_GYM(null),

    /** Una palestra piccola. */
    BASIC_GYM("Where they train: a small gym - dumbbells, a bench, a barbell and a rack, a cable station at"
            + " most. Nothing else."),

    /** Casa, con i manubri. */
    HOME_DUMBBELLS("Where they train: at home, with dumbbells and a bench only. Use nothing else."),

    /** Corpo libero. */
    BODYWEIGHT("Where they train: bodyweight only, no equipment at all apart from a chair or a step."),

    /**
     * Calisthenics (12/12, Luca: «anche calisthenics»): il corpo, una sbarra, le parallele e gli anelli, con le skill e le loro
     * progressioni. Le sue schede sono di palestra, eseguite con il tracker; il catalogo dà solo quello che si fa così
     * ({@code GymCatalogue}).
     */
    CALISTHENICS("Where they train: calisthenics - their bodyweight, a pull-up bar, parallel bars or a dip station and"
            + " gymnastic rings. Skills and their progressions belong (L-sit, muscle-up, pistol squat, handstand work,"
            + " lever tucks), with the athlete's level deciding the step. No barbells, dumbbells, machines or cables.");

    private final String instruction;

    GymPlace(String instruction) {
        this.instruction = instruction;
    }

    /**
     * I luoghi che le domande della scheda propongono (05/12, Luca: «Come opzioni metti palestra, casa con manubri, corpo
     * libero»; dal 12/12 anche il calisthenics): la palestra piccola resta un valore valido - il profilo la offre, e chi l'aveva scelta la tiene - ma non si
     * propone più lì.
     */
    public static List<GymPlace> offered() {
        return List.of(FULL_GYM, HOME_DUMBBELLS, BODYWEIGHT, CALISTHENICS);
    }

    /** Il suffisso della chiave di messaggio, che è anche il valore che arriva dal modulo. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** La riga da mettere nel prompt, o {@code null} per la palestra completa. */
    public String instruction() {
        return instruction;
    }

    /** Il valore che arriva dal modulo, o {@link #FULL_GYM}: mai {@code valueOf} su una stringa del modulo. */
    public static GymPlace fromId(String id) {
        if (id != null) {
            for (GymPlace place : values()) {
                if (place.id().equalsIgnoreCase(id.trim())) {
                    return place;
                }
            }
        }
        return FULL_GYM;
    }
}
