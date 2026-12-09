package app.myono.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * I numeri che il telefono porta ogni giorno, e che hanno una pagina con il loro andamento (23/10).
 *
 * <p>Chiesto così, con la cattura delle tre caselle della home: <i>«Cliccando quelle box deve portare a una pagina che
 * mostra andamento nel tempo da prima sincronizzazione [...] di ogni valore (passi, sonno, calorie bruciate). Andamento
 * tendenziale come trend carichi palestra, stesso stile dei grafici e deve anche dare la media dei valori settimanale,
 * mensile e storica»</i>. Il nome nell'indirizzo è la parola italiana ({@code /salute/passi}): l'indirizzo lo legge chi
 * lo condivide, e le altre pagine dell'atleta fanno lo stesso ({@code /programma}, {@code /allenamento/corsa}).
 */
public enum PhoneFigure {

    /** Attive più a riposo, come le somma il telefono (V168): un giorno senza tutte e due non entra. */
    CALORIES("calorie"),
    STEPS("passi"),
    /** Una notte per giorno, quello del risveglio (V93). */
    SLEEP("sonno"),
    /** The phone's resting heart rate of each day (V278). */
    RESTING("battito"),
    /** The phone's HRV of each day, from one provider only: iPhone's SDNN and Android's RMSSD do not compare (V278). */
    HRV("hrv");

    private final String slug;

    PhoneFigure(String slug) {
        this.slug = slug;
    }

    /** La parola dell'indirizzo. */
    public String slug() {
        return slug;
    }

    /** Il numero di un indirizzo, o vuoto: una parola che non è qui è una pagina che non c'è. */
    public static Optional<PhoneFigure> ofSlug(String slug) {
        return Arrays.stream(values()).filter(figure -> figure.slug.equals(slug)).findFirst();
    }

    /** The icon of its pill on the history page. */
    public String icon() {
        return switch (this) {
            case CALORIES -> "load";
            case STEPS -> "sport-walking";
            case SLEEP -> "moon";
            case RESTING -> "heart";
            case HRV -> "pulse";
        };
    }

    /** A whole night or a day's average: the last one read counts, today's included. */
    public boolean countsToday() {
        return this == SLEEP || this == RESTING || this == HRV;
    }

    /** La chiave delle sue frasi: {@code phone.history.steps.title}. */
    public String messageKey(String what) {
        return "phone.history." + name().toLowerCase(java.util.Locale.ROOT) + "." + what;
    }
}
