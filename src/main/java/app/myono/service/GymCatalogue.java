package app.myono.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Dose;
import app.myono.dto.CatalogExercise.Pattern;
import app.myono.model.AthleteInjury;
import app.myono.model.BodyArea;
import app.myono.model.Experience;
import app.myono.model.GymPlace;
import app.myono.model.SportType;
import app.myono.repository.PainReportRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * Il catalogo degli esercizi come lo riceve il coach che progetta una scheda: tutto, meno quello che per questo atleta è
 * impossibile.
 *
 * <p><b>Perché esiste.</b> Fino al 28/11 Java filtrava, ordinava e tagliava a quattro candidati per spazio
 * ({@code GymCandidates}), e il modello sceglieva fra quelli: l'ordine premiava lo sport prima dei fondamentali, e a un
 * intermedio toglieva lo squat con il bilanciere. Luca, 28/11: <i>«è il modello che deve progettare la scheda»</i>, con
 * tutto il catalogo, e a Java solo un prefiltraggio «che ha senso». Qui c'è quello: <b>fatti, mai giudizi</b>.
 *
 * <ul>
 *   <li><b>il luogo</b>: a casa con i manubri non si propone una macchina ({@link CatalogExercise#minPlace});</li>
 *   <li><b>il dolore, per fascia</b> (Luca, 01/12: <i>«Dolore forte sarebbe meglio togliere esercizi che caricano, dolore
 *       medio sostituire dolore leggero alleggerite»</i>, e <i>«Portale adesso nella scheda»</i>), come la schermata della seduta
 *       ({@code GymPain.Proposal}):
 *       <ul>
 *         <li>da 6 in su, via <b>ogni</b> esercizio che carica quella zona;</li>
 *         <li>da 3 a 5, e per un infortunio che limita ancora, via gli esercizi <b>pesanti</b> della zona ({@link #heavy}: con un
 *             peso libero e multiarticolari, i trasporti, e ogni esercizio esplosivo); restano le varianti guidate e leggere
 *             (la pressa, la macchina, il cavo, l'isolamento), che sono le sostitute. Luca: <i>«non possiamo correre il rischio
 *             che consigli di fare squat con 120 kg se segnali un dolore alla schiena»</i> - e lo squat con il bilanciere carica
 *             la zona lombare ({@link PainAdaptation#loadedBy(CatalogExercise)}), quindi esce;</li>
 *         <li>da 1 a 2 non esce niente: i carichi li abbassa la seduta.</li>
 *       </ul>
 *       Dal 30/11 al 01/12 un dolore da 6 toglieva i soli pesanti (Roberto, trainer della prova, su «ogni esercizio della
 *       zona»: <i>«non ti fa fare più niente»</i>); dal 01/12 è la regola di Luca, e da 3 a 5 vale quella di prima;</li>
 *   <li><b>la spalla</b>, con un dolore da 3 in su o un infortunio aperto: via le spinte e le tirate verticali e tutto
 *       quello che porta il peso sopra la testa ({@link #OVERHEAD}), la regola di sempre.</li>
 * </ul>
 *
 * <p>Un infortunio scritto a parole, senza una zona che Java sappia leggere, non toglie niente da qui: lo legge il coach
 * nel ritratto dell'atleta. Il livello dell'atleta non filtra: è un'informazione per il coach, non un divieto.
 *
 * <p><b>An advanced or expert athlete asks first</b> (Luca, 21/12: <i>«Preferenze utente prima della sicurezza se atleta
 * esperto»</i>, <i>«Anche dolore e referti»</i>, <i>«Avanzato ed esperto»</i>): the exercises they name or pick come back
 * even when a pain, an injury or the shoulder took them away ({@link #ASKS_FIRST}).
 *
 * <p>L'ordine è sempre lo stesso, per schema e poi come nel file: due atleti nello stesso luogo e senza dolori ricevono lo stesso testo, byte per
 * byte, e il fornitore lo tiene in cache.
 */
@Component
public class GymCatalogue {

    /** Da quale numero un dolore toglie ogni esercizio della sua zona: la fascia forte di {@link PainAdaptation.Band}. */
    static final int SEVERE_FROM = 6;

    /** Da quale numero un dolore toglie gli esercizi pesanti della sua zona: la fascia media (01/12). */
    static final int MODERATE_FROM = 3;

    /** Da quale numero un dolore alla spalla toglie il lavoro sopra la testa. */
    static final int SHOULDER_FROM = 3;

    /**
     * Gli esercizi che portano il peso sopra la testa senza essere una spinta o una tirata verticale: i sollevamenti
     * olimpici, i thruster, i trasporti a braccia tese, le sospensioni. Con una spalla che fa male non si propongono.
     */
    static final Set<String> OVERHEAD = Set.of("Kettlebell_Thruster", "Clean_and_Press", "own_wall_ball",
            "Kettlebell_Turkish_Get-Up_Squat_style", "Hanging_Leg_Raise", "own_dead_hang", "own_skierg",
            "Push_Press", "Clean_and_Jerk", "Snatch", "Power_Snatch", "Hang_Snatch", "Overhead_Squat",
            "Snatch_Balance", "own_thruster", "own_devil_press", "own_dumbbell_snatch",
            "own_dumbbell_clean_to_overhead", "own_american_swing", "own_overhead_walking_lunge",
            "own_toes_to_bar", "Cable_Rope_Overhead_Triceps_Extension", "Standing_Dumbbell_Triceps_Extension",
            "One-Arm_Medicine_Ball_Slam", "double-kettlebell-clean-and-press", "double-kettlebell-swing-snatch",
            "double-kettlebell-dead-split-snatch", "muscle-snatch", "kettlebell-overhead-carry",
            "double-kettlebell-overhead-carry", "double-db-overhead-carry", "kettlebell-overhead-hold",
            "kettlebell-lunge-press", "kettlebell-offset-reverse-lunge-and-press", "kettlebell-windmills",
            "kettlebell-overhead-tricep-extension", "ring-dead-hang", "hanging-l-sit", "battle-rope-double-slam",
            "kettlebell-halo", "ez-bar-overhead-extension", "single-arm-dumbbell-overhead-tricep-extension",
            "hanging-knee-raise", "db-overhead-carry");

    /** Who asks before the pain filters: two years of practice or more in the gym, «avanzato» and «esperto» (21/12). */
    static final Set<Experience> ASKS_FIRST = EnumSet.of(Experience.TWO_TO_FOUR, Experience.OVER_FIVE);

    /** Il luogo più povero prima: un esercizio si fa dove c'è il suo luogo o uno più ricco. */
    static final List<GymPlace> PLACES = List.of(GymPlace.BODYWEIGHT, GymPlace.HOME_DUMBBELLS,
            GymPlace.BASIC_GYM, GymPlace.FULL_GYM);

    private final ExerciseCatalog catalog;
    private final PainReportRepository pains;
    private final HistoryAndRecordsService history;

    /** Il giorno dell'atleta per la finestra di un infortunio, come in tutta l'app (revisione del 30/11: era quello di Roma). */
    private final AthleteClock clock;

    public GymCatalogue(ExerciseCatalog catalog, PainReportRepository pains, HistoryAndRecordsService history,
            AthleteClock clock) {
        this.catalog = catalog;
        this.pains = pains;
        this.history = history;
        this.clock = clock;
    }

    /** Set by Spring; without it nobody asks first, as in the tests that build the catalogue by hand. */
    private UserDisciplineRepository disciplines;

    @Autowired(required = false)
    void setDisciplines(UserDisciplineRepository disciplines) {
        this.disciplines = disciplines;
    }

    /** Whether the athlete's gym experience is advanced or expert, so that what they ask comes first. */
    boolean asksFirst(UUID userId) {
        return disciplines != null && disciplines.findFor(userId).stream()
                .filter(discipline -> discipline.sport() == SportType.STRENGTH && discipline.level() != null)
                .map(discipline -> discipline.level().band()).anyMatch(ASKS_FIRST::contains);
    }

    /**
     * How long the athlete has been in the gym ({@link GymMethod}): what they said of it, or the least practised of their other
     * sports, as the rest of the plan reads it ({@link PlanFromAnswers#yearsOf}). Null when they said nothing at all. Until 01/01
     * a plan with the gym, for who has only the run in their goals, gave a beginner's method to somebody who trains for years.
     */
    Experience gymBand(UUID userId) {
        return disciplines == null ? null : PlanFromAnswers.yearsOf(SportType.STRENGTH, disciplines.findFor(userId));
    }

    /** The disciplines the athlete trains, from their goals (21/12, {@link GymMethod}). */
    Set<SportType> sportsOf(UUID userId) {
        return disciplines == null ? Set.of() : disciplines.findFor(userId).stream()
                .map(app.myono.dto.AthleteDiscipline::sport).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** The exercises the athlete names in their own words, read from the catalogue ({@link ExerciseCatalog#namedIn}). */
    public List<List<String>> namedIn(String words) {
        return catalog.namedIn(words);
    }

    /** The exercises they wrote they do not want ({@link ExerciseCatalog#refusedIn}). */
    List<List<String>> refusedIn(String words) {
        return catalog.refusedIn(words);
    }

    /** Gli esercizi che questo atleta può fare in questo luogo, con i dolori e gli infortuni che ha adesso. */
    public Allowed allowedFor(UUID userId, GymPlace place) {
        return allowedFor(userId, place, Set.of());
    }

    /**
     * The same, with the exercises the athlete asked for: an advanced or expert athlete gets them back from the pain filters.
     *
     * @param asked the catalogue ids they picked or named
     */
    public Allowed allowedFor(UUID userId, GymPlace place, Set<String> asked) {
        Set<BodyArea> severe = EnumSet.noneOf(BodyArea.class);
        Set<BodyArea> heavyOut = EnumSet.noneOf(BodyArea.class);
        boolean soreShoulder = false;
        List<PainReportRepository.PainReport> open = pains.openFor(userId);
        java.time.LocalDate today = clock.today(userId);
        for (PainReportRepository.PainReport pain : open) {
            if (pain.intensity() >= SEVERE_FROM) {
                severe.add(pain.area());
            } else if (pain.intensity() >= MODERATE_FROM) {
                heavyOut.add(pain.area());
            }
            soreShoulder |= pain.area() == BodyArea.SHOULDER && pain.intensity() >= SHOULDER_FROM;
        }
        for (AthleteInjury injury : history.openInjuries(userId)) {
            // Solo nei giorni della sua natura (30/11, DA-FARE §115 C): dopo, la spalla si allena con attenzione.
            soreShoulder |= injury.zones().contains(BodyArea.SHOULDER) && InjuryWindow.stillLimits(injury, open, today);
            // Il lavoro pesante sulla sua zona esce, come per un dolore medio (dalla revisione del 30/11: un crociato operato da
            // dieci giorni teneva lo squat con il bilanciere, un'ernia «con cui convivo» no): finché limita, e sempre per uno
            // con cui l'atleta convive (§115 F).
            if (injury.livesWith() || InjuryWindow.stillLimits(injury, open, today)) {
                heavyOut.addAll(injury.zones());
            }
        }
        boolean expert = asksFirst(userId);
        return allowed(catalog.all(), place, severe, heavyOut, soreShoulder, expert ? asked : Set.of(), expert);
    }

    /** Lo stesso filtro con i soli pesanti fuori, sui fatti già letti: come fino al 01/12, per le prove che lo usano. */
    static Allowed allowed(List<CatalogExercise> all, GymPlace place, Set<BodyArea> heavyOut, boolean soreShoulder) {
        return allowed(all, place, Set.of(), heavyOut, soreShoulder);
    }

    /**
     * Lo stesso filtro, sui fatti già letti: per le prove, e per chi li ha in mano.
     *
     * @param severe   le zone di un dolore forte: ogni esercizio che le carica esce
     * @param heavyOut le zone di un dolore medio o di un infortunio: escono i pesanti che le caricano
     */
    static Allowed allowed(List<CatalogExercise> all, GymPlace place, Set<BodyArea> severe, Set<BodyArea> heavyOut,
            boolean soreShoulder) {
        return allowed(all, place, severe, heavyOut, soreShoulder, Set.of(), false);
    }

    /**
     * The same, with what an advanced or expert athlete asked for kept past the pain filters (21/12).
     *
     * @param keptAnyway the ids no pain, injury or shoulder takes away; the place and a retired exercise still do
     * @param expert     whether the athlete asks first, said to the coach
     */
    static Allowed allowed(List<CatalogExercise> all, GymPlace place, Set<BodyArea> severe, Set<BodyArea> heavyOut,
            boolean soreShoulder, Set<String> keptAnyway, boolean expert) {
        List<CatalogExercise> kept = new ArrayList<>();
        for (CatalogExercise exercise : all) {
            if (exercise.retired() || !fitsThePlace(exercise, place)) {
                continue;
            }
            if (keptAnyway.contains(exercise.id())) {
                kept.add(exercise);
                continue;
            }
            if (soreShoulder && goesOverhead(exercise)) {
                continue;
            }
            if (!severe.isEmpty() && loads(exercise, severe)) {
                continue;
            }
            if (!heavyOut.isEmpty() && heavy(exercise) && loads(exercise, heavyOut)) {
                continue;
            }
            kept.add(exercise);
        }
        Set<BodyArea> minded = EnumSet.noneOf(BodyArea.class);
        minded.addAll(severe);
        minded.addAll(heavyOut);
        if (soreShoulder) {
            minded.add(BodyArea.SHOULDER);
        }
        return new Allowed(kept, List.copyOf(minded), expert);
    }

    /** What calisthenics is done with: the body (with a bar or parallel bars, which the catalogue calls bodyweight) and rings. */
    static final Set<CatalogExercise.Equipment> CALISTHENICS_EQUIPMENT = EnumSet.of(CatalogExercise.Equipment.BODY_ONLY,
            CatalogExercise.Equipment.NONE, CatalogExercise.Equipment.RINGS);

    private static boolean fitsThePlace(CatalogExercise exercise, GymPlace place) {
        if (place == GymPlace.CALISTHENICS) {
            return CALISTHENICS_EQUIPMENT.contains(exercise.equipment());
        }
        return PLACES.indexOf(exercise.minPlace()) <= PLACES.indexOf(place);
    }

    private static boolean goesOverhead(CatalogExercise exercise) {
        return exercise.pattern() == Pattern.VERTICAL_PUSH || exercise.pattern() == Pattern.VERTICAL_PULL
                || OVERHEAD.contains(exercise.id());
    }

    /** I pesi liberi: con loro un esercizio multiarticolare è pesante per la zona che carica. */
    private static final Set<CatalogExercise.Equipment> FREE_WEIGHTS = EnumSet.of(CatalogExercise.Equipment.BARBELL,
            CatalogExercise.Equipment.EZ_BAR, CatalogExercise.Equipment.DUMBBELL, CatalogExercise.Equipment.KETTLEBELL,
            CatalogExercise.Equipment.SANDBAG);

    /**
     * Se un esercizio è pesante per la zona che carica, per un dolore da 3 a 5 o un infortunio (30/11, DA-FARE §115 B; fino al
     * 01/12 per un dolore da 6 in su): lo squat e lo stacco
     * con il bilanciere, gli affondi carichi, la panca con i manubri - un peso libero su un multiarticolare - un trasporto, e
     * ogni esercizio esplosivo, che carica una zona di colpo anche a corpo libero. Non lo è una variante guidata o leggera:
     * la pressa, una macchina, un cavo, un isolamento.
     */
    static boolean heavy(CatalogExercise exercise) {
        CatalogExercise.Kind kind = exercise.pattern() == null ? null : exercise.pattern().kind();
        return kind == CatalogExercise.Kind.POWER || (FREE_WEIGHTS.contains(exercise.equipment())
                && (kind == CatalogExercise.Kind.COMPOUND || kind == CatalogExercise.Kind.CARRY));
    }

    /** Se l'esercizio carica una delle zone; uno di cui non si sa cosa carica resta, e lo giudica il coach. */
    private static boolean loads(CatalogExercise exercise, Set<BodyArea> zones) {
        Optional<Set<BodyArea>> loaded = PainAdaptation.loadedBy(exercise);
        return loaded.isPresent() && !Collections.disjoint(loaded.get(), zones);
    }

    /**
     * Gli esercizi permessi a un atleta.
     *
     * @param exercises nell'ordine del catalogo
     * @param minded    the body areas a pain or an injury took exercises away for, said on the waiting screen (18/12)
     * @param expert    whether the athlete is advanced or expert in the gym, so their requests come first (21/12)
     */
    public record Allowed(List<CatalogExercise> exercises, List<BodyArea> minded, boolean expert) {

        /** Copiata, e con l'indice per id pronto: la proposta cerca ogni esercizio della risposta. */
        public Allowed {
            exercises = List.copyOf(exercises);
            minded = minded == null ? List.of() : List.copyOf(minded);
        }

        /** Without saying whether the athlete asks first. */
        public Allowed(List<CatalogExercise> exercises, List<BodyArea> minded) {
            this(exercises, minded, false);
        }

        /** Without a pain or an injury to mind. */
        public Allowed(List<CatalogExercise> exercises) {
            this(exercises, List.of());
        }

        /** L'esercizio con questo id, se è fra i permessi. */
        public Optional<CatalogExercise> find(String id) {
            if (id == null) {
                return Optional.empty();
            }
            return exercises.stream().filter(exercise -> exercise.id().equals(id)).findFirst();
        }

        /** Gli stessi, per id: chi ne cerca tanti lo chiede una volta. */
        public Map<String, CatalogExercise> byId() {
            Map<String, CatalogExercise> index = new HashMap<>();
            exercises.forEach(exercise -> index.put(exercise.id(), exercise));
            return index;
        }

        /**
         * Il catalogo per il coach: una riga per esercizio sotto il titolo del suo schema di movimento. In inglese come
         * il resto delle istruzioni, e senza i nomi nella lingua dell'atleta, così il testo è lo stesso per tutti.
         */
        public String promptBlock() {
            StringBuilder text = new StringBuilder("""

                    THE EXERCISE CATALOGUE. Every exercise you may use, grouped by movement pattern.
                    One line each: id | name | equipment | role | technique 1-3 (3 = hardest to learn) | flags | \
                    main muscles | helping muscles.
                    Flags: "1side" = done one side at a time, "secs" = counted in seconds, "metres" = counted in metres.
                    """);
            // Per schema, e dentro allo schema nell'ordine del file: un ordinamento stabile, sempre lo stesso testo.
            List<CatalogExercise> byPattern = exercises.stream()
                    .sorted(java.util.Comparator.comparing(CatalogExercise::pattern)).toList();
            Pattern current = null;
            for (CatalogExercise exercise : byPattern) {
                if (exercise.pattern() != current) {
                    current = exercise.pattern();
                    text.append('\n').append(current.name()).append(":\n");
                }
                text.append(line(exercise)).append('\n');
            }
            return text.toString();
        }
    }

    /** Una riga del catalogo per il coach. */
    static String line(CatalogExercise exercise) {
        List<String> flags = new ArrayList<>();
        if (exercise.unilateral()) {
            flags.add("1side");
        }
        if (exercise.dose() == Dose.SECONDS) {
            flags.add("secs");
        }
        if (exercise.dose() == Dose.METRES) {
            flags.add("metres");
        }
        return String.join(" | ", exercise.id(), exercise.nameEn(), lower(exercise.equipment()), lower(exercise.role()),
                "t" + exercise.technique(), flags.isEmpty() ? "-" : String.join(",", flags),
                muscles(exercise.primaryMuscles()), muscles(exercise.secondaryMuscles()));
    }

    static String muscles(List<CatalogExercise.Muscle> muscles) {
        return muscles.isEmpty() ? "-" : muscles.stream().map(GymCatalogue::lower).collect(Collectors.joining(","));
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
