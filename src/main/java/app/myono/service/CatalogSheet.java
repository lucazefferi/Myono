package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Equipment;
import app.myono.dto.CatalogExercise.Kind;
import app.myono.dto.CatalogExercise.Zone;
import app.myono.repository.RecentTrainingRepository;

/**
 * Il foglio del catalogo con i filtri (25/11, Luca sulla proposta: «Filtri adesso»; `docs/lavoro/CATALOGO-ESERCIZI.md`
 * §7.5): tutti gli esercizi non ritirati, ognuno con le sue voci di Zona, Attrezzo e Tipo scritte sulla riga, e le voci
 * di ogni filtro che il catalogo ha davvero. I filtri lavorano sul telefono ({@code catalogo.js}), senza una richiesta a
 * ogni tocco: il server scrive le righe una volta, all'apertura, nella lingua dell'atleta.
 *
 * <p><b>I più usati prima</b>: gli esercizi del catalogo che l'atleta ha fatto nell'ultimo anno, il più fatto in cima
 * ({@link RecentTrainingRepository#mostUsed}); poi gli altri nell'ordine del catalogo, che mette prima il più comune del
 * suo schema. Una query per apertura; il resto sta in memoria, calcolato all'avvio.
 */
@Service
public class CatalogSheet {

    /** Quanto indietro si guarda per i più usati: un anno, le abitudini e non una seduta di tanto tempo fa. */
    static final Duration USED_SINCE = Duration.ofDays(365);

    /** Le zone che il foglio scrive sotto al nome: due bastano, la terza è nel filtro. */
    static final int ZONES_SAID = 2;

    private final ExerciseCatalog catalog;
    private final RecentTrainingRepository recent;
    private final GymCandidates candidates;
    private final List<Row> rows;
    private final List<Zone> zones;
    private final List<Equipment> tools;
    private final List<Kind> kinds;

    public CatalogSheet(ExerciseCatalog catalog, RecentTrainingRepository recent, GymCandidates candidates) {
        this.catalog = catalog;
        this.recent = recent;
        this.candidates = candidates;
        List<Row> all = new ArrayList<>();
        Set<Zone> zonesSeen = EnumSet.noneOf(Zone.class);
        Set<Equipment> toolsSeen = EnumSet.noneOf(Equipment.class);
        Set<Kind> kindsSeen = EnumSet.noneOf(Kind.class);
        for (CatalogExercise exercise : catalog.all()) {
            if (exercise.retired()) {
                continue;
            }
            all.add(rowOf(exercise));
            zonesSeen.addAll(exercise.zones());
            toolsSeen.add(exercise.tool());
            kindsSeen.add(exercise.kind());
        }
        this.rows = List.copyOf(all);
        this.zones = List.copyOf(zonesSeen);
        this.tools = List.copyOf(toolsSeen);
        this.kinds = List.copyOf(kindsSeen);
    }

    private Row rowOf(CatalogExercise exercise) {
        List<String> keys = new ArrayList<>(catalog.namesOf(exercise));
        keys.addAll(catalog.wordsOf(exercise));
        Set<Zone> its = exercise.zones();
        return new Row(exercise,
                its.stream().map(Zone::name).collect(Collectors.joining(" ")),
                exercise.tool().name(),
                exercise.kind().name(),
                String.join("|", keys),
                exercise.tool() == Equipment.OTHER ? null : exercise.tool(),
                its.stream().limit(ZONES_SAID).toList());
    }

    /**
     * Il foglio per un atleta: le righe con i suoi più usati in cima.
     *
     * @param many vero per l'aggiunta, dove se ne scelgono più d'uno (le caselle); falso per un nome solo (i pallini)
     */
    public Sheet of(UUID userId, boolean many) {
        Map<String, Row> byId = new LinkedHashMap<>();
        rows.forEach(row -> byId.put(row.exercise().id(), row));
        List<Row> ordered = new ArrayList<>();
        for (String id : recent.mostUsed(userId, Instant.now().minus(USED_SINCE))) {
            Row row = byId.remove(id);
            if (row != null) {
                ordered.add(row);
            }
        }
        ordered.addAll(byId.values());
        return new Sheet(many, ordered, zones, tools, kinds, Set.of(), true);
    }

    /**
     * Il foglio di «O cerca fra tutti» in «Sostituisci» (25/11, il mock D dei filtri): solo gli esercizi che possono
     * prendere il posto di questo, contati allo stesso modo, tranne quelli già mostrati sopra fra i simili;
     * i pallini, e la zona e il tipo dell'esercizio già scelti nei filtri, da dove si parte a cercare
     * ({@link GymCandidates#countedAlike}, la stessa regola che il server usa per accettare la scelta). Niente nome scritto:
     * qui un esercizio a sé si mette con «Un altro esercizio», dove c'è.
     *
     * @param catalogId l'esercizio che si sostituisce; uno che il catalogo non conosce non ha il foglio (null)
     * @param shown     gli id già nel foglio, sopra (i simili): non si ripetono
     */
    public Sheet toReplace(UUID userId, String catalogId, List<CatalogExercise> shown) {
        CatalogExercise exercise = catalogId == null ? null : catalog.find(catalogId).orElse(null);
        if (exercise == null) {
            return null;
        }
        Set<String> keep = new java.util.HashSet<>();
        candidates.countedAlike(catalogId).forEach(other -> keep.add(other.id()));
        shown.forEach(other -> keep.remove(other.id()));
        List<Row> mine = of(userId, false).rows().stream().filter(row -> keep.contains(row.exercise().id())).toList();
        Set<String> preset = new java.util.LinkedHashSet<>();
        exercise.zones().forEach(zone -> preset.add("zone:" + zone.name()));
        preset.add("kind:" + exercise.kind().name());
        return new Sheet(false, mine, zones, tools, kinds, preset, false);
    }

    /**
     * Una riga del foglio: l'esercizio e le sue voci nei filtri, come le legge lo script.
     *
     * @param zones    le sue zone, separate da uno spazio ({@code LEGS GLUTES})
     * @param tool     la sua voce di Attrezzo
     * @param kind     la sua voce di Tipo
     * @param keys     i nomi, i sinonimi e le parole di ricerca, già normalizzati da {@link ExerciseCatalog#normalize},
     *                 separati da «|»: la ricerca del foglio è quella del menu a tendina
     * @param saidTool l'attrezzo scritto sotto al nome, o null per «altro», che non dice niente
     * @param saidZones le zone scritte sotto al nome, al più {@value #ZONES_SAID}
     */
    public record Row(CatalogExercise exercise, String zones, String tool, String kind, String keys, Equipment saidTool,
            List<Zone> saidZones) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Row {
            saidZones = saidZones == null ? null : Collections.unmodifiableList(new ArrayList<>(saidZones));
        }
    }

    /**
     * Il foglio: le righe e le voci dei tre filtri, nell'ordine delle voci, solo quelle che il catalogo ha.
     *
     * @param many   vero quando se ne scelgono più d'uno
     * @param preset le voci già scelte all'apertura, come {@code filtro:VOCE} ({@code zone:CHEST})
     * @param byName se un nome scritto nella ricerca, che il catalogo non ha, si può usare com'è
     */
    public record Sheet(boolean many, List<Row> rows, List<Zone> zones, List<Equipment> tools, List<Kind> kinds,
            Set<String> preset, boolean byName) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Sheet {
            rows = rows == null ? null : Collections.unmodifiableList(new ArrayList<>(rows));
            zones = zones == null ? null : Collections.unmodifiableList(new ArrayList<>(zones));
            tools = tools == null ? null : Collections.unmodifiableList(new ArrayList<>(tools));
            kinds = kinds == null ? null : Collections.unmodifiableList(new ArrayList<>(kinds));
            preset = preset == null ? null : Collections.unmodifiableSet(new java.util.LinkedHashSet<>(preset));
        }

        /** Se una voce di un filtro è già scelta all'apertura. */
        public boolean presetHas(String filter, Object value) {
            return preset.contains(filter + ":" + value);
        }
    }
}
