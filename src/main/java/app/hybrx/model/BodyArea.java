package app.hybrx.model;

import java.util.Locale;
import java.util.Optional;

/**
 * Dove fa male: le zone del corpo con cui il coach adatta le sedute a un dolore (05/10).
 *
 * <p>Chiesto così: <i>«deve funzionare per tutti i distretti, petto, schiena, bicipiti, tricipiti, glutei e così
 * via, femorali»</i>, e solo dove la zona c'entra con la seduta - <i>«se ti dico mi fa male il polso ma io ho una
 * corsa tutta la settimana è inutile che ti dico di abbassare i chilometri»</i>. Quindi più fine delle zone del
 * check-up ({@link SorenessArea}, che ha «braccia» e «gambe»): un bicipite non è un tricipite, e un femorale non è
 * un polpaccio. Quale disciplina carica quale zona lo dice {@code PainAdaptation}.
 *
 * <p>Un elenco chiuso perché la zona la sceglie il modello dalle parole dell'atleta: una voce che non è qui si
 * rifiuta, e il {@code CHECK} di V143 è la sua copia dal lato del database.
 */
public enum BodyArea {

    NECK, SHOULDER, CHEST, UPPER_BACK, LOWER_BACK, BICEPS, TRICEPS, ELBOW, WRIST, CORE, HIP, GLUTES, QUADS,
    HAMSTRINGS, KNEE, CALF, ANKLE_FOOT;

    /** Il lato: destro, sinistro, tutti e due, o nessuno (il collo, la schiena, o non l'ha detto). */
    public enum Side {
        LEFT, RIGHT, BOTH, NONE;

        /** Il lato scritto dal modello; vuoto o assente vuol dire che non l'ha detto. */
        public static Optional<Side> from(String raw) {
            return raw == null || raw.isBlank() ? Optional.of(NONE) : parse(Side.class, raw);
        }
    }

    /** La zona scritta dal modello, o vuoto: mai un'eccezione su una risposta malformata. */
    public static Optional<BodyArea> from(String raw) {
        return raw == null || raw.isBlank() ? Optional.empty() : parse(BodyArea.class, raw);
    }

    /** La chiave del suo nome nei pacchetti: {@code pain.area.calf}. */
    public String messageKey() {
        return "pain.area." + name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> Optional<E> parse(Class<E> type, String raw) {
        try {
            return Optional.of(Enum.valueOf(type, raw.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }
}
