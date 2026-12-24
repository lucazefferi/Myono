package app.myono.dto;

import app.myono.model.ExerciseVariant;

import java.util.Locale;

/**
 * Quale esercizio è: la chiave con cui lo storico di un esercizio si ritrova, la stessa per i record, il trend dei
 * carichi, il consiglio di salire e «l'ultima volta» del coach.
 *
 * <p>Un esercizio del catalogo è il suo id, comunque si chiamasse quel giorno; uno scritto a mano è il suo nome, senza
 * maiuscole e senza spazi ai bordi. Luca, 05/10: <i>«un nome che non è del catalogo è un esercizio a sé»</i>, e sulla
 * panca piana sostituita con l'inclinata: le sedute fatte restano della panca piana, e rimettendola lo storico c'è.
 * Fino a quel giorno il trend e il consiglio leggevano per <b>riga di scheda</b>, qualunque esercizio la riga fosse
 * stata: dopo «Sostituisci» la riga dell'inclinata mostrava la piana e ne imparava i salti.
 *
 * <p>Una riga di seduta sostituita «per oggi» ({@code replaced_from}) <b>è l'esercizio che ha preso il posto</b>: porta il
 * suo id del catalogo, o il suo nome se è scritto a mano, e il suo storico è quello di quell'esercizio - ritrovato la volta
 * che l'atleta lo rifà (Luca, 08/10: <i>«deve metterlo a storico e tenerlo a memoria se in futuro l'utente lo rifacesse»</i>).
 * Non è mai nello storico né nel trend dell'esercizio che ha sostituito, perché non ne porta più l'id né il nome. Fino al 08/10
 * una riga così teneva l'id dell'esercizio di prima e contava per il suo nome: un sostituto del catalogo, poi rifatto con il suo
 * id, non ritrovava niente. Le query del trend filtrano con {@code lower(trim(...))} e lasciano la chiave a Java
 * ({@link ExerciseLoadPoint#key()}); i record scrivono la stessa regola in SQL ({@code GymRecordRepository.bestLifts},
 * {@code TheExerciseKeyIsOneRuleTest} le tiene allineate).
 *
 * <p>Il confronto senza maiuscole nel database lo fa {@code lower()}, che segue il locale del database: con
 * {@code C.UTF-8} o {@code en_US.UTF-8} abbassa le lettere accentate come Java, con il {@code C} puro no.
 * {@code AnExerciseIsItsCatalogueIdOrItsNameIT} lo prova con una «È».
 *
 * <p>A variant is an exercise of its own (23/12, Luca: <i>«ogni esercizio ha uno storico diverso per le varianti»</i>): the
 * key of «push down, variante braccio singolo» is not the one of the push down, so half the load on one arm does not bend
 * the trend of the exercise. The variant comes first, up to the first «|», which a stored variant never holds
 * ({@code ExerciseVariant}, and the columns' check of V302); the queries write the same string for the rows with a variant.
 *
 * @param value {@code c:<id del catalogo>} o {@code n:<nome senza maiuscole>}; with a variant,
 *              {@code v:<variant in lower case>|} before it
 */
public record ExerciseKey(String value) {

    private static final String CATALOGUE = "c:";
    private static final String NAME = "n:";
    private static final String VARIANT = "v:";

    /**
     * La chiave di una riga di scheda o di seduta: il suo esercizio del catalogo, o il nome che porta, e la variante in cui
     * è fatta (null: l'esercizio com'è).
     */
    public static ExerciseKey ofLine(String catalogId, String name, String variant) {
        String exercise = catalogId != null ? CATALOGUE + catalogId : NAME + nameKey(name);
        String how = ExerciseVariant.key(variant);
        return new ExerciseKey(how == null ? exercise : VARIANT + how + ExerciseVariant.SEPARATOR + exercise);
    }

    /**
     * The slot a set is measured in against the athlete's best (23/12): one side at a time and both sides are two histories
     * of the same exercise, and so are a set with a load and one without.
     */
    public static String slot(String key, boolean singleLimb, boolean loaded) {
        return key + (singleLimb ? "|1" : "|2") + (loaded ? "kg" : "bw");
    }

    /** Il nome come lo confronta lo storico: senza spazi ai bordi e senza maiuscole, come {@code lower(trim(...))}. */
    public static String nameKey(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    /** True when the key is of a variant: the queries look for it whole, not by catalogue id or by name. */
    public boolean hasVariant() {
        return value.startsWith(VARIANT);
    }

    /** L'esercizio del catalogo, o null per un esercizio scritto a mano. */
    public String catalogId() {
        String exercise = exercise();
        return exercise.startsWith(CATALOGUE) ? exercise.substring(CATALOGUE.length()) : null;
    }

    /** Il nome senza maiuscole, o null per un esercizio del catalogo. */
    public String name() {
        String exercise = exercise();
        return exercise.startsWith(NAME) ? exercise.substring(NAME.length()) : null;
    }

    private String exercise() {
        return hasVariant() ? value.substring(value.indexOf(ExerciseVariant.SEPARATOR) + 1) : value;
    }
}
