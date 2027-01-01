package app.myono.dto;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import app.myono.model.SportType;

/**
 * Le discipline di un piano e quante volte a settimana ciascuna, in media (31/10, Luca: *«Deve essere possibile creare piani
 * multidisciplinari (utente sceglie le discipline e quanti giorni settimana in media, il piano deve incastrare tutti con
 * logica)»*). Un posto solo per la forma della colonna (V189, «RUNNING:2,STRENGTH:2,SWIMMING:1») e per i limiti.
 *
 * @param parts le discipline, nell'ordine in cui l'atleta le ha scelte, ognuna una volta sola
 */
public record DisciplineMix(List<Part> parts) implements java.io.Serializable {

    /** Una disciplina e le sue volte a settimana. */
    public record Part(SportType sport, int times) implements java.io.Serializable {
    }

    /**
     * The sports a plan of several sports can write: the ones with their sessions in {@code PlanWriter}. Trail is one of them
     * since 29/12 (Davide: «posso volere un piano solo per corsa e trail, o solo palestra e trail»): until then it became road.
     */
    public static final Set<SportType> MIXABLE = EnumSet.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH, SportType.SWIMMING,
            SportType.WALKING, SportType.HIKING, SportType.HYROX, SportType.CROSSFIT);

    /** What a stored mix can hold: those, and the sport written by hand (01/01), whose sessions Myono counts and does not write. */
    private static final Set<SportType> WEEKLY = EnumSet.copyOf(MIXABLE);

    static {
        WEEKLY.add(SportType.OTHER);
    }

    /** Al più una seduta al giorno: sette in tutto, e una disciplina da una a cinque volte. */
    public static final int MOST_IN_A_WEEK = 7;
    public static final int MOST_PER_DISCIPLINE = 5;

    public static final DisciplineMix NONE = new DisciplineMix(List.of());

    public DisciplineMix {
        parts = List.copyOf(parts);
    }

    /** Più di una disciplina: un piano che si incastra. */
    public boolean isMixed() {
        return parts.size() > 1;
    }

    /** Whether this sport has its sessions in the week. */
    public boolean has(SportType sport) {
        return parts.stream().anyMatch(part -> part.sport() == sport);
    }

    public int total() {
        return parts.stream().mapToInt(Part::times).sum();
    }

    /** La forma della colonna. */
    public String column() {
        return parts.stream().map(part -> part.sport().name() + ":" + part.times()).collect(Collectors.joining(","));
    }

    /**
     * Dalla colonna. Ignora in silenzio quello che non riconosce, come {@code ProgrammeService.readDays}: la scrive solo
     * questa applicazione, e un piano non deve diventare irraggiungibile per una virgola.
     */
    public static DisciplineMix read(String stored) {
        if (stored == null || stored.isBlank()) {
            return NONE;
        }
        List<Part> parts = new ArrayList<>();
        Set<SportType> seen = EnumSet.noneOf(SportType.class);
        for (String piece : stored.split(",")) {
            String[] pair = piece.trim().split(":");
            if (pair.length != 2) {
                continue;
            }
            try {
                SportType sport = SportType.valueOf(pair[0].trim());
                int times = Integer.parseInt(pair[1].trim());
                if (WEEKLY.contains(sport) && times >= 1 && times <= MOST_PER_DISCIPLINE && seen.add(sport)) {
                    parts.add(new Part(sport, times));
                }
            } catch (IllegalArgumentException unreadable) {
                // Una disciplina che non c'e' piu', o un numero rovinato: la riga si salta.
            }
        }
        return new DisciplineMix(parts);
    }

    /**
     * Dal modulo: le discipline scelte e, per ognuna, i giorni a settimana. Null quando qualcosa non va - una disciplina
     * che non si mescola, le volte fuori da uno a cinque, più di sette sedute - e chi chiama rifiuta con la frase.
     */
    public static DisciplineMix fromForm(List<String> sports, java.util.function.Function<SportType, String> times) {
        List<Part> parts = new ArrayList<>();
        Set<SportType> seen = EnumSet.noneOf(SportType.class);
        for (String name : sports == null ? List.<String>of() : sports) {
            if (name == null) {
                // Un nome mancante si dice, non si prende come NullPointerException (13/11, SpotBugs): un catch così
                // avrebbe nascosto anche un errore vero.
                return null;
            }
            SportType sport;
            try {
                sport = SportType.valueOf(name);
            } catch (IllegalArgumentException unknown) {
                return null;
            }
            if (!MIXABLE.contains(sport) || !seen.add(sport)) {
                return null;
            }
            String written = times.apply(sport);
            int n;
            try {
                n = written == null || written.isBlank() ? 1 : Integer.parseInt(written.trim());
            } catch (NumberFormatException notANumber) {
                return null;
            }
            if (n < 1 || n > MOST_PER_DISCIPLINE) {
                return null;
            }
            parts.add(new Part(sport, n));
        }
        DisciplineMix mix = new DisciplineMix(parts);
        return mix.total() > MOST_IN_A_WEEK ? null : mix;
    }
}
