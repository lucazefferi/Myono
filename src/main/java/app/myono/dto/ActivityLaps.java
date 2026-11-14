package app.myono.dto;

import java.util.List;
import java.util.Locale;

/**
 * I lap di un allenamento come li legge la pagina: una riga per lap e la riga del totale, come la
 * tabella di Garmin (Lap, Tempo, Distanza, Passo medio).
 *
 * <p>I conti stanno qui e non nel template: il totale è la somma dei lap e il suo passo è il tempo
 * totale diviso la distanza totale - 28:58.6 su 6,01 km fa 4:49, lo stesso numero di Garmin.
 */
public record ActivityLaps(List<ActivityLap> laps) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ActivityLaps {
        laps = laps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(laps));
    }

    public boolean isEmpty() {
        return laps.isEmpty();
    }

    /** I decimi si scrivono se la fonte li ha dati: il {@code .FIT} sì, il telefono no. */
    public boolean tenths() {
        return laps.stream().anyMatch(lap -> Math.round(lap.elapsedSeconds() * 10) % 10 != 0);
    }

    public String time(ActivityLap lap) {
        return ActivityLap.time(lap.elapsedSeconds(), tenths());
    }

    public String km(ActivityLap lap, Locale locale) {
        return ActivityLap.km(lap.distanceMeters(), locale);
    }

    public String pace(ActivityLap lap) {
        return ActivityLap.pace(lap.paceSecondsPerKm());
    }

    public double totalSeconds() {
        return laps.stream().mapToDouble(ActivityLap::elapsedSeconds).sum();
    }

    /** La distanza totale, o null se nessun lap ne ha una. */
    public Double totalMeters() {
        return laps.stream().allMatch(lap -> lap.distanceMeters() == null) ? null
                : laps.stream().mapToDouble(lap -> lap.distanceMeters() == null ? 0 : lap.distanceMeters()).sum();
    }

    public String totalTime() {
        return ActivityLap.time(totalSeconds(), tenths());
    }

    public String totalKm(Locale locale) {
        return ActivityLap.km(totalMeters(), locale);
    }

    public String totalPace() {
        Double meters = totalMeters();
        return ActivityLap.pace(meters == null || meters <= 0 ? null : totalSeconds() / (meters / 1000.0));
    }
}
