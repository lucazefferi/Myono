package app.hybrx.model;

import java.util.Locale;
import java.util.Optional;

/**
 * Che cosa carica un esercizio di una scheda.
 *
 * <p>Una domanda sola decide perché esiste: <b>stanca le gambe per la corsa di domani?</b> Chiesto
 * così: <i>«la palestra il giorno prima delle ripetute va bene purché sia una scheda che non prevede
 * gambe pesanti»</i>. Le altre voci servono a dire di no con precisione - una panca non è «non
 * gambe pesanti» per esclusione, è busto - e a non buttare la lettura quando servirà per altro.
 *
 * <p>Un elenco chiuso, perché lo scrive il modello: una voce che non è in questo elenco si scarta,
 * e il {@code CHECK} di V107 è la sua copia dal lato del database.
 */
public enum ExerciseLoad {

    /** Squat, stacchi, affondi, pressa, slitta: le gambe arrivano stanche alla corsa dopo. */
    HEAVY_LEGS,

    /** Leg extension, polpacci, ponte a corpo libero: gambe, ma non da togliere il giorno prima. */
    LIGHT_LEGS,

    /** Panca, trazioni, rematore, spalle, braccia. */
    UPPER,

    /** Addominali, plank, core. */
    CORE,

    /** Burpee, vogatore, bici, corda: fiato più che carico. */
    CONDITIONING,

    /** Quello che non è niente di sopra, e che quindi non cambia niente. */
    OTHER;

    /** Il nome scritto dal modello, o vuoto: mai un'eccezione su una risposta malformata. */
    public static Optional<ExerciseLoad> from(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(raw.strip().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }
}
