package app.myono.dto;

import java.util.List;
import java.util.Set;

import app.myono.dto.CatalogExercise.Pattern;

/**
 * Quello che l'atleta chiede alla forma delle sue schede, letto dalle sue parole (14/10, Luca: <i>«spalle ogni giorno
 * con alzate laterali con e senza cavo, addome a ogni seduta, sempre un esercizio di bicipiti e uno di tricipiti, 10
 * esercizi per scheda almeno»</i>, e la proposta non aveva né spalle né braccia). Fino ad allora le parole potevano solo
 * togliere e preferire esercizi; la forma della seduta la decideva lo scheletro da solo. Ora lo scheletro
 * ({@code GymSkeleton}) ne tiene conto: gli schemi chiesti stanno in ogni seduta e non si tolgono, e una seduta ha
 * almeno gli esercizi chiesti, anche oltre i minuti scelti (Luca, 14/10: la richiesta vince sui minuti).
 *
 * @param everySession gli schemi che devono stare in ogni seduta
 * @param favoured     gli schemi che l'atleta vuole di più: vengono prima quando lo scheletro aggiunge esercizi
 * @param minExercises quanti esercizi almeno in ogni seduta, 0 se non l'ha detto; al più {@link #MOST_EXERCISES}
 */
public record GymWishes(Set<Pattern> everySession, List<Pattern> favoured, int minExercises) {

    /** Niente chiesto: lo scheletro fa da sé. */
    public static final GymWishes NONE = new GymWishes(Set.of(), List.of(), 0);

    /**
     * Il tetto degli esercizi chiesti per seduta: oltre, una seduta passa le due ore, e un numero letto male («100
     * ripetizioni») non diventa cento esercizi.
     */
    public static final int MOST_EXERCISES = 12;

    public GymWishes {
        everySession = everySession == null ? Set.of() : Set.copyOf(everySession);
        favoured = favoured == null ? List.of() : List.copyOf(favoured);
        minExercises = Math.max(0, Math.min(MOST_EXERCISES, minExercises));
    }

    public boolean isEmpty() {
        return everySession.isEmpty() && favoured.isEmpty() && minExercises == 0;
    }
}
