package app.hybrx.dto;

import java.util.Locale;

/**
 * Quale esercizio è: la chiave con cui lo storico di un esercizio si ritrova, la stessa per i record e per il consiglio
 * di salire.
 *
 * <p>Un esercizio del catalogo è il suo id, comunque si chiamasse quel giorno; uno scritto a mano è il suo nome, senza
 * maiuscole e senza spazi ai bordi. Luca, 05/10: <i>«un nome che non è del catalogo è un esercizio a sé»</i>, e sulla
 * panca piana sostituita con l'inclinata: le sedute fatte restano della panca piana, e rimettendola lo storico c'è.
 * Fino a quel giorno il consiglio leggeva per <b>riga di scheda</b>, qualunque esercizio la riga fosse stata: dopo
 * «Sostituisci» la riga dell'inclinata imparava i salti della piana.
 *
 * <p>Una riga di seduta sostituita «per oggi» con un'alternativa più leggera ({@code replaced_from}) tiene l'id del
 * catalogo dell'esercizio di prima, ma non è lui: conta per il suo nome. È la regola che i record avevano già
 * ({@code GymRecordRepository.bestLifts}), che la scrivono in SQL con {@code lower} e {@code btrim}
 * ({@code TheExerciseKeyIsOneRuleTest} tiene le due allineate).
 *
 * @param value {@code c:<id del catalogo>} o {@code n:<nome senza maiuscole>}
 */
public record ExerciseKey(String value) {

    private static final String CATALOGUE = "c:";
    private static final String NAME = "n:";

    /**
     * La chiave di una riga di seduta.
     *
     * @param replacedForToday la riga è un'alternativa scelta per oggi ({@code replaced_from} non nullo)
     */
    public static ExerciseKey of(String catalogId, String name, boolean replacedForToday) {
        if (catalogId != null && !replacedForToday) {
            return new ExerciseKey(CATALOGUE + catalogId);
        }
        return new ExerciseKey(NAME + nameKey(name));
    }

    /** La chiave di una riga di scheda: il suo esercizio del catalogo, o il nome che porta. */
    public static ExerciseKey ofLine(String catalogId, String name) {
        return of(catalogId, name, false);
    }

    /** Il nome come lo confronta lo storico: senza spazi ai bordi e senza maiuscole, come {@code lower(trim(...))}. */
    public static String nameKey(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    /** L'esercizio del catalogo, o null per un esercizio scritto a mano. */
    public String catalogId() {
        return value.startsWith(CATALOGUE) ? value.substring(CATALOGUE.length()) : null;
    }

    /** Il nome senza maiuscole, o null per un esercizio del catalogo. */
    public String name() {
        return value.startsWith(NAME) ? value.substring(NAME.length()) : null;
    }
}
