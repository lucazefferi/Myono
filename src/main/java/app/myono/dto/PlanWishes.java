package app.myono.dto;

import java.time.DayOfWeek;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.myono.model.SportType;

/**
 * Quello che il riquadro di «Nuovo piano» ha detto della settimana, in un elenco chiuso (05/11, Luca: <i>«deve essere proprio
 * solo un riquadro in cui l'utente può scrivere cose e la creazione del piano le tiene in considerazione»</i>, con gli esempi
 * «domenica sempre corsa, lunedì sempre palestra, mai attività pesanti al giovedì»). Le parole le legge il modello una volta,
 * alla creazione ({@code PlanNoteReader}); il piano tiene solo questo, e lo rispetta a ogni settimana che riscrive.
 *
 * @param off    i giorni in cui ha detto che non si allena: vanno con quelli spuntati in «I giorni in cui non puoi
 *               allenarti», e si salvano lì
 * @param sports la disciplina che vuole in un giorno, fra quelle del piano
 * @param easy   i giorni senza sedute dure
 * @param apart  «mai due sedute uguali di fila» (07/11): la stessa disciplina mai in due giorni consecutivi, come il «Mai» di
 *               «Due attività uguali di fila»; si salva con il piano
 * @param nextWeek «parto dalla prossima settimana» (07/11): il piano comincia il lunedì dopo, come «Inizia lunedì» del modulo;
 *               vale alla creazione e non si salva
 */
public record PlanWishes(Set<DayOfWeek> off, Map<DayOfWeek, SportType> sports, Set<DayOfWeek> easy, boolean apart,
        boolean nextWeek) implements java.io.Serializable {

    public static final PlanWishes NONE = new PlanWishes(Set.of(), Map.of(), Set.of());

    /** La parola della colonna per «mai due uguali di fila»: un pezzo senza giorno. */
    private static final String APART = "APART";

    /** Senza le due regole del 07/11: i giorni soltanto, com'era dal 05/11. */
    public PlanWishes(Set<DayOfWeek> off, Map<DayOfWeek, SportType> sports, Set<DayOfWeek> easy) {
        this(off, sports, easy, false, false);
    }

    /** Al più sette regole per tipo, e la colonna (V205) le tiene tutte: «SUNDAY=RUNNING;THURSDAY=EASY» sono 30 caratteri. */
    public static final int COLUMN = 200;

    private static final String EASY = "EASY";

    public PlanWishes {
        off = off == null || off.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(off));
        sports = sports == null || sports.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(sports));
        easy = easy == null || easy.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(easy));
    }

    public boolean isEmpty() {
        return off.isEmpty() && sports.isEmpty() && easy.isEmpty() && !apart && !nextWeek;
    }

    /** Senza i giorni «no», che stanno nella colonna di sempre: quello che le settimane rileggono dal piano. */
    public PlanWishes withoutOff() {
        return new PlanWishes(Set.of(), sports, easy, apart, nextWeek);
    }

    /** La forma della colonna: «SUNDAY=RUNNING;THURSDAY=EASY», nell'ordine dei giorni; null quando non c'è niente. */
    public String column() {
        StringBuilder text = new StringBuilder();
        for (DayOfWeek day : DayOfWeek.values()) {
            if (sports.containsKey(day)) {
                text.append(text.isEmpty() ? "" : ";").append(day.name()).append('=').append(sports.get(day).name());
            }
            if (easy.contains(day)) {
                text.append(text.isEmpty() ? "" : ";").append(day.name()).append('=').append(EASY);
            }
        }
        if (apart) {
            text.append(text.isEmpty() ? "" : ";").append(APART);
        }
        return text.isEmpty() ? null : text.toString();
    }

    /** La colonna riletta; un pezzo che non si legge si salta, come una disciplina che non c'è più. */
    public static PlanWishes read(String stored) {
        if (stored == null || stored.isBlank()) {
            return NONE;
        }
        Map<DayOfWeek, SportType> sports = new EnumMap<>(DayOfWeek.class);
        Set<DayOfWeek> easy = EnumSet.noneOf(DayOfWeek.class);
        boolean apart = false;
        for (String piece : stored.split(";")) {
            if (APART.equals(piece.strip())) {
                apart = true;
                continue;
            }
            String[] pair = piece.split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            DayOfWeek day = day(pair[0]);
            if (day == null) {
                continue;
            }
            String value = pair[1].strip().toUpperCase(Locale.ROOT);
            if (EASY.equals(value)) {
                easy.add(day);
                continue;
            }
            try {
                sports.put(day, SportType.valueOf(value));
            } catch (IllegalArgumentException unknown) {
                // una disciplina che non c'è più: la regola se ne va
            }
        }
        return new PlanWishes(Set.of(), sports, easy, apart, false);
    }

    private static DayOfWeek day(String raw) {
        try {
            return DayOfWeek.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
