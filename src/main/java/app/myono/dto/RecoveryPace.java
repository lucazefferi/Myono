package app.myono.dto;

import java.time.LocalDate;
import java.time.Period;

import app.myono.model.Lifestyle;

/**
 * Quanto in fretta recupera questo atleta, in punti dell'anello all'ora (07/11, la condizione nuova).
 *
 * <p>Luca: <i>«Quando l'utente poi sta fermo, gradualmente, ogni tot tempo, la condizione risale piano piano, fino a
 * tornare al 100%. [...] La condizione massima si raggiunge partendo da un minimo di 10% in 48 ore»</i>; e subito dopo
 * <i>«Il modello deve sempre considerare anche età, sesso, stile di vita, quanto è attivo l'utente [...] deve essere iper
 * personalizzato e l'utente deve percepire lo sia»</i>. Quindi i 48 ore sono quelle di un atleta di riferimento - fra i 35 e
 * i 44 anni, attivo - e l'età e lo stile di vita del profilo le allungano o le accorciano: chi è più giovane o si allena
 * di più recupera prima. Il sesso no: non c'è una regola solida che lo faccia recuperare più in fretta o più piano, e una
 * regola inventata sarebbe peggio di nessuna (lo decide Davide).
 *
 * <p>I numeri sono una proposta, da far rivedere a Davide: stanno qui, uno per riga.
 *
 * @param factor    quanto più in fretta della persona di riferimento, 1 uguale
 * @param age       gli anni, o null se il profilo non li dice
 * @param lifestyle lo stile di vita del profilo, o null
 */
public record RecoveryPace(double factor, Integer age, Lifestyle lifestyle) {

    /** Da 10 a 100 in 48 ore, per l'atleta di riferimento: novanta punti in quarantotto ore. */
    public static final double REFERENCE_POINTS_PER_HOUR = 90.0 / 48.0;

    /** Fuori da questa fascia il ritmo si dice «più in fretta» o «più piano» della media. */
    static final double SAID_FASTER = 1.05;
    static final double SAID_SLOWER = 0.95;

    /** Il ritmo di riferimento, per chi non ha un profilo letto (le prove). */
    public static RecoveryPace usual() {
        return new RecoveryPace(1.0, null, null);
    }

    /** Dal profilo: l'età dalla data di nascita a oggi, e lo stile di vita. */
    public static RecoveryPace of(LocalDate birthDate, Lifestyle lifestyle, LocalDate today) {
        Integer age = birthDate == null || today == null || birthDate.isAfter(today) ? null
                : Period.between(birthDate, today).getYears();
        return new RecoveryPace(ofAge(age) * ofLifestyle(lifestyle), age, lifestyle);
    }

    /** Punti dell'anello che tornano in un'ora di riposo. */
    public double pointsPerHour() {
        return REFERENCE_POINTS_PER_HOUR * factor;
    }

    /** Come si dice all'atleta: {@code faster}, {@code usual} o {@code slower}, senza numeri. */
    public String said() {
        return factor >= SAID_FASTER ? "faster" : factor <= SAID_SLOWER ? "slower" : "usual";
    }

    /** Il recupero con gli anni: più lento dopo i 45, più svelto sotto i 35. */
    static double ofAge(Integer age) {
        if (age == null) {
            return 1.0;
        }
        if (age < 25) {
            return 1.10;
        }
        if (age < 35) {
            return 1.05;
        }
        if (age < 45) {
            return 1.0;
        }
        if (age < 55) {
            return 0.9;
        }
        return age < 65 ? 0.8 : 0.7;
    }

    /** E con l'abitudine: chi si allena di più recupera prima, chi è sedentario dopo. */
    static double ofLifestyle(Lifestyle lifestyle) {
        if (lifestyle == null) {
            return 1.0;
        }
        return switch (lifestyle) {
            case SEDENTARY -> 0.85;
            case BALANCED -> 0.95;
            case ACTIVE -> 1.0;
            case ATHLETE -> 1.1;
        };
    }
}
