package app.myono.dto;

import java.util.Locale;

import app.myono.service.Durations;

/**
 * Una gara o un test finiti, come li disegna la carta delle attività recenti della home: la data
 * segnata, il suo risultato quando l'atleta l'ha scritto, e la corsa dell'orologio collegata.
 *
 * <p>Chiesto così, il 04/10: <i>«le gare completate devono apparire in allenamenti (rinominare in
 * attività recenti)»</i>. Fino ad allora la carta leggeva soltanto la tabella degli allenamenti, e la
 * domenica della mezza diceva la corsa di venerdì. Il fratello di {@link LastSessionCard}, che fa lo
 * stesso per un allenamento: i conti stanno qui e non nel template.
 *
 * <p><b>E la corsa</b> (lo stesso giorno: <i>«bisogna che siano collegate»</i>): la riga è una sola, con
 * condividi e grafici della corsa, e ogni cifra che l'atleta non ha scritto la dice l'orologio. Quello che
 * l'atleta scrive vince, cifra per cifra.
 *
 * @param event la data segnata, già finita
 * @param result il risultato scritto, o null quando non c'è ancora
 * @param zone la zona della frequenza media mostrata, per il massimo dell'atleta, o null
 * @param run la corsa dell'orologio collegata, o null
 * @param bySport the silhouette of what its sport works (22/12), for the closed row of a race without a workout; null with one
 */
public record FinishedRace(AthleteEventView event, ResultView result, Integer zone, LastSessionCard run, MuscleMap bySport) {

    /** Without the silhouette of its sport. */
    public FinishedRace(AthleteEventView event, ResultView result, Integer zone, LastSessionCard run) {
        this(event, result, zone, run, null);
    }

    /** The silhouette on the closed row: the one of its workout, or of its sport ({@link LastSessionCard#rowMuscles}). */
    public MuscleMap rowMuscles() {
        return run == null ? bySport : run.rowMuscles();
    }

    /** The heart-rate line on the closed row, of its workout; null without one. */
    public HeartPreview rowHeart() {
        return run == null ? null : run.rowHeart();
    }

    /** Vero quando l'atleta ha scritto un numero: una riga del risultato vuota non è un risultato. */
    public boolean hasResult() {
        return result != null && result.saysAnything();
    }

    /** Vero quando c'è qualcosa da mettere nelle caselle: il risultato scritto, o la corsa collegata. */
    public boolean hasFigures() {
        return hasResult() || run != null;
    }

    /** Il risultato da cui leggere ogni cifra non scritta: quello dell'orologio, o null. */
    private ResultView watch() {
        return run == null ? null : RaceRun.fromTheWatch(run.activity());
    }

    /**
     * I chilometri come si scrivono nella lingua dell'atleta, «21,1»: scritti, o dall'orologio. Quelli
     * dell'orologio con un decimale arrotondato come nelle caselle di un allenamento ({@code #numbers
     * .formatDecimal}, la stessa regola di {@link java.text.DecimalFormat}): con {@code String.format} la
     * stessa corsa era «21,2» qui e «21,1» nella riga accanto.
     */
    public String distance(Locale locale) {
        if (result != null && result.distanceKm() != null) {
            return result.distanceAsWritten(locale);
        }
        ActivitySummary activity = run == null ? null : run.activity();
        if (activity == null || activity.distanceMeters() == null || activity.distanceMeters() <= 0) {
            return null;
        }
        java.text.NumberFormat oneDecimal = java.text.NumberFormat.getNumberInstance(locale);
        oneDecimal.setMinimumFractionDigits(1);
        oneDecimal.setMaximumFractionDigits(1);
        return oneDecimal.format(activity.distanceMeters() / 1000.0);
    }

    /** Il tempo, «1:42:07»: scritto, o dall'orologio. */
    public String time() {
        if (result != null && result.durationAsWritten() != null) {
            return result.durationAsWritten();
        }
        ResultView watch = watch();
        return watch == null ? null : watch.durationAsWritten();
    }

    /** La frequenza media: scritta, o dall'orologio. */
    public Short heartRate() {
        if (result != null && result.averageHeartRate() != null) {
            return result.averageHeartRate();
        }
        ResultView watch = watch();
        return watch == null ? null : watch.averageHeartRate();
    }

    /**
     * L'ora della partenza come la scrive la carta, «09:30», con le due cifre dell'ora degli allenamenti
     * accanto («09:31 · FILE .FIT»); null senza un'ora. In Java e non con {@code #temporals}, che i template
     * di questo progetto non usano ({@code TemplateTimeZoneTest}).
     */
    public String startsAtLabel() {
        java.time.LocalTime at = event.startsAt();
        return at == null ? null : String.format(java.util.Locale.ROOT, "%02d:%02d", at.getHour(), at.getMinute());
    }

    /**
     * Il passo medio, «4:49»: dal tempo e dai chilometri scritti quando ci sono tutti e due, se no quello
     * dell'orologio; null quando non c'è. Contato qui, come il passo di un allenamento: diviso nel template
     * sarebbe un calcolo che vive nella vista.
     */
    public String pace() {
        if (result != null && result.distanceKm() != null && result.distanceKm().signum() > 0) {
            Integer seconds = Durations.secondsFrom(result.durationAsWritten());
            if (seconds != null && seconds > 0) {
                return Pace.perKm(seconds / result.distanceKm().doubleValue());
            }
        }
        return run == null ? null : run.activity().describePace();
    }
}
