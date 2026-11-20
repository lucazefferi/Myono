package app.myono.controller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.service.TrashService;

/**
 * Le righe del Cestino per tipo, nell'ordine del mock: allenamenti, pasti, schede, piani alimentari. Un tipo senza righe non
 * ha il suo gruppo.
 *
 * @param kind  il tipo, che la pagina usa per la chiave del titolo del gruppo ({@code trash.group.<kind>})
 * @param items le righe, la più recente per prima
 */
public record TrashGroups(TrashService.Kind kind, List<Row> items) {

    /**
     * Una riga: la cosa eliminata, i suoi numeri sotto il nome, e quando era - nel fuso e nella lingua dell'atleta,
     * «20 nov» - nella riga piccola, davanti ai giorni che restano; una scheda non ha un quando. Data e numeri su una riga
     * sola non ci stavano a 390 punti («18 se…»).
     */
    public record Row(TrashService.Entry entry, String figures, String when) {
    }

    public TrashGroups {
        items = items == null ? null : Collections.unmodifiableList(new ArrayList<>(items));
    }

    /** I gruppi che hanno righe, nell'ordine dei tipi, con il quando nel fuso e nella lingua dati. */
    public static List<TrashGroups> of(List<TrashService.Entry> entries, java.time.ZoneId zone, java.util.Locale locale) {
        java.time.format.DateTimeFormatter format = java.time.format.DateTimeFormatter
                .ofPattern("d MMM", locale).withZone(zone);
        List<TrashGroups> groups = new ArrayList<>();
        for (TrashService.Kind kind : TrashService.Kind.values()) {
            List<Row> mine = entries.stream().filter(entry -> entry.kind() == kind)
                    .map(entry -> new Row(entry, entry.summary(), entry.happenedAt() == null
                            || kind == TrashService.Kind.CARD ? null : format.format(entry.happenedAt()).replace(".", "")))
                    .toList();
            if (!mine.isEmpty()) {
                groups.add(new TrashGroups(kind, mine));
            }
        }
        return groups;
    }


    /** Il nome della chiave del titolo: {@code trash.group.workout} e così via. */
    public String key() {
        return "trash.group." + kind.name().toLowerCase(java.util.Locale.ROOT);
    }
}
