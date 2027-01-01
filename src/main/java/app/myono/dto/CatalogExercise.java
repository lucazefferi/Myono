package app.myono.dto;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import app.myono.model.BodyArea;
import app.myono.model.ExerciseLoad;
import app.myono.model.GymPlace;
import app.myono.model.SportType;

/**
 * Un esercizio del catalogo (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md`): una riga di
 * {@code src/main/resources/catalogo/esercizi.json}, l'unica sorgente.
 *
 * @param id          l'id della sorgente ({@code Barbell_Squat}, e dal 24/11 di RepDB, {@code kettlebell-swing-clean}), o
 *                    {@code own_…} per i nostri (dal 12/11; gli id di prima sono usciti il 14/11, V228); non cambia mai
 * @param source      {@code free-exercise-db}, {@code own} o, dal 24/11, {@code repdb}: i 78 presi interi da RepDB, con
 *                    il nome inglese, il livello e i muscoli della sorgente, e il resto scritto da noi
 * @param nameIt      il nome in italiano
 * @param nameEn      il nome in inglese
 * @param aliases     i sinonimi univoci, nelle due lingue: collegano un nome scritto a mano a questo esercizio
 * @param searchWords le parole di ricerca: suggeriscono soltanto, non collegano mai («panca» sta su più esercizi)
 * @param pattern     lo schema di movimento
 * @param equipment   l'attrezzo
 * @param level       il livello della sorgente, quella del disegno per i {@code repdb}
 * @param role        il suo posto in una seduta (lotto 2, §5.4 del piano): principale, secondario, accessorio
 * @param technique   quanta tecnica chiede, da 1 a 3: un principiante non parte da un 3
 * @param unilateral  un lato alla volta: il coach lo legge nel catalogo («1side», {@code GymCatalogue}), e nei minuti
 *                    di una scheda il suo lavoro conta due volte ({@code GymCardCheck})
 * @param load        cosa carica, come gli esercizi delle schede ({@link ExerciseLoad}): le gambe pesanti non vanno
 *                    il giorno prima di una seduta dura di corsa
 * @param minPlace    il luogo più povero dove si fa: una trazione vuole una sbarra, quindi non il corpo libero
 * @param serves      le discipline dell'app che serve (§5.9): la palestra di chi corre non è quella di chi nuota
 * @param dose        come si conta una serie: ripetizioni, secondi (un plank, il vogatore) o metri (la slitta)
 * @param cueIt       come si esegue, in italiano: una o due frasi, scritte una volta e riviste da Davide
 * @param cueEn       come si esegue, in inglese
 * @param primaryMuscles   i muscoli che fanno il lavoro (dal 10/10; Luca: <i>«categorizzare ogni esercizio con i
 *                         gruppi muscolari coinvolti e quanto viene coinvolto, così il modello non deve capirlo da
 *                         sé»</i>): almeno uno. Quelli di free-exercise-db, corretti dove la voce è un altro esercizio;
 *                         per i {@code repdb} quelli di RepDB, portati sui nostri diciotto
 * @param secondaryMuscles i muscoli che aiutano: coinvolti meno, mai anche fra i principali
 * @param retired     tolto: non si propone più, ma un id pubblicato non sparisce mai
 * @param illustration il disegno di RepDB (24/11), o null. Prima i nostri del CrossFit, che free-exercise-db non ha;
 *                     poi, lo stesso giorno, tutti quelli che in RepDB hanno un equivalente o una variante vicina, al
 *                     posto della foto, per avere uno stile solo; e i {@code repdb}, con il loro id. Null solo sui
 *                     quindici di free-exercise-db senza equivalente, che tengono la loro foto. Dal 04/12 un disegno
 *                     può essere nostro: l'id con il prefisso {@code own-} (il thruster con kettlebell), che non viene da
 *                     RepDB
 * @param limb        gambe, braccia o neutro (10/12): decide se la seduta offre «Gamba singola», «Braccio singolo» o
 *                    niente. Scritto per ogni esercizio; alla prima stesura dal carico ({@code load}), le gambe pesanti
 *                    e leggere sono gambe, il busto è braccia, il resto neutro
 */
public record CatalogExercise(String id, String source, String nameIt, String nameEn, List<String> aliases,
        List<String> searchWords, Pattern pattern, Equipment equipment, Level level, Role role, int technique,
        boolean unilateral, ExerciseLoad load, GymPlace minPlace, List<SportType> serves, Dose dose, String cueIt,
        String cueEn, List<Muscle> primaryMuscles, List<Muscle> secondaryMuscles, boolean retired,
        Illustration illustration, app.myono.model.Limb limb) {

    public CatalogExercise {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        primaryMuscles = primaryMuscles == null ? List.of() : List.copyOf(primaryMuscles);
        secondaryMuscles = secondaryMuscles == null ? List.of() : List.copyOf(secondaryMuscles);
        searchWords = searchWords == null ? List.of() : List.copyOf(searchWords);
        serves = serves == null ? List.of() : List.copyOf(serves);
    }

    /** Il nome nella lingua dell'atleta: l'inglese per {@code en}, l'italiano per tutto il resto. */
    public String name(String language) {
        return "en".equals(language) ? nameEn : nameIt;
    }

    private static final java.util.regex.Pattern ONE_LIMB = java.util.regex.Pattern.compile(
            "\\b(una gamba|un braccio|one[- ]arm|one[- ]leg|single[- ]arm|single[- ]leg)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Its own name says one arm or one leg («Pressa a una gamba»): a workout starts it with the box ticked, so its kg count for
     * both sides (29/12, Davide). A lunge or a cable raise does not: there the athlete says.
     */
    public boolean oneLimb() {
        return unilateral && limb != app.myono.model.Limb.NEUTRAL && ONE_LIMB.matcher(nameIt + " | " + nameEn).find();
    }

    /** Come si esegue, nella lingua dell'atleta, con la stessa regola del nome. */
    public String cue(String language) {
        return "en".equals(language) ? cueEn : cueIt;
    }

    /** La sorgente che ha le foto: le sue due, partenza e arrivo, sono in {@code static/img/esercizi}. */
    public static final String PHOTO_SOURCE = "free-exercise-db";

    /**
     * Dove stanno i disegni di RepDB: una cartella loro, perché le immagini restano in cache un anno
     * ({@code src/main/resources/static/CLAUDE.md}) e i 153 esercizi che avevano la foto hanno cambiato immagine con lo
     * stesso id: con lo stesso nome il telefono avrebbe tenuto la foto.
     */
    public static final String DRAWINGS = "/img/esercizi/disegni/";

    /** Dove stanno le foto di free-exercise-db, da sempre: dal 24/11 solo quelli senza un disegno (quindici dal 04/12). */
    public static final String PHOTOS = "/img/esercizi/";

    /**
     * Ha la sua immagine: il disegno di RepDB, o la foto di free-exercise-db dove il disegno non c'è (26/10, Luca: «Vorrei
     * mettere anche le img?»; 24/11, uno stile solo). Dal 24/11 vero per ogni esercizio del catalogo - «Ogni esercizio
     * deve avere un immagine correlata SEMPRE» - e lo tiene {@code EveryCatalogPhotoIsThereTest}, con i file: un
     * controllo del disco a ogni pagina no. Il manubrio resta per i nomi scritti a mano, che il catalogo non ha.
     */
    public boolean hasPhotos() {
        return illustration != null || PHOTO_SOURCE.equals(source);
    }

    /**
     * Le zone dei suoi muscoli principali, nell'ordine del filtro «Zona»: quelle in cui il catalogo lo mostra (25/11). I
     * secondari no: un esercizio di petto che chiede anche i tricipiti non è un esercizio di braccia.
     */
    public Set<Zone> zones() {
        Set<Zone> zones = EnumSet.noneOf(Zone.class);
        primaryMuscles.forEach(muscle -> zones.add(muscle.zone()));
        return zones;
    }

    /** La voce del filtro «Attrezzo» in cui il catalogo lo mostra (25/11). */
    public Equipment tool() {
        return equipment.tool();
    }

    /** La voce del filtro «Tipo» in cui il catalogo lo mostra (25/11). */
    public Kind kind() {
        return pattern.kind();
    }

    /**
     * L'immagine grande di una posa, da {@code static}: {@code 0} la partenza (o la posa sola), {@code 1} l'arrivo. Il
     * disegno vince sulla foto.
     */
    public String picture(int pose) {
        return folder() + id + "-" + pose + ".webp";
    }

    /** La stessa posa nella misura della miniatura, nella cartella {@code mini/} accanto. */
    public String thumbnail(int pose) {
        return folder() + "mini/" + id + "-" + pose + ".webp";
    }

    private String folder() {
        return illustration != null ? DRAWINGS : PHOTOS;
    }

    /**
     * Un'immagine sola, senza partenza e arrivo: l'illustrazione che la sorgente disegna in una posa (la wall ball, il
     * burpee, la corda, le tenute). La miniatura non si alterna, e il foglio non dice «Partenza» e «Arrivo».
     */
    public boolean onePose() {
        return illustration != null && illustration.poses() == 1;
    }

    /**
     * Il disegno di un esercizio, da RepDB (24/11, «Trova un GitHub per CrossFit con immagini degli esercizi e caricalo
     * sull'app», poi «Sostituisci tutte le immagini realistiche per avere un solo stile»): il suo id nella sorgente, e
     * quante pose ha - due, partenza e arrivo, o una. La licenza permette l'uso nell'app, anche a pagamento, con la
     * citazione visibile, che sta nel piè di pagina ({@code footer.exerciseData}); niente ridistribuzione dei file come
     * raccolta, e niente modelli generativi: non si mandano al modello, e non se ne fanno altri a loro somiglianza.
     *
     * @param repdb l'id nella sorgente ({@code wall-ball}): solo lo strumento lo legge, i file prendono l'id nostro
     * @param poses 2 ({@code -start} e {@code -peak}) o 1 ({@code -main})
     */
    public record Illustration(String repdb, int poses) {
    }

    /**
     * Lo schema di movimento: un personal trainer riempie una seduta per schemi, e solo dopo pensa ai muscoli. Ognuno ha
     * il suo tipo nel filtro del catalogo ({@link Kind}).
     */
    public enum Pattern {
        SQUAT(Kind.COMPOUND), HINGE(Kind.COMPOUND), SINGLE_LEG(Kind.COMPOUND), KNEE_ISOLATION(Kind.ISOLATION),
        CALVES(Kind.ISOLATION), HORIZONTAL_PUSH(Kind.COMPOUND), CHEST_ISOLATION(Kind.ISOLATION),
        VERTICAL_PUSH(Kind.COMPOUND), SHOULDER_ISOLATION(Kind.ISOLATION), HORIZONTAL_PULL(Kind.COMPOUND),
        VERTICAL_PULL(Kind.COMPOUND), BICEPS(Kind.ISOLATION), TRICEPS(Kind.ISOLATION), CORE(Kind.CORE),
        CARRY(Kind.CARRY), POWER(Kind.POWER), CONDITIONING(Kind.CONDITIONING);

        private final Kind kind;

        Pattern(Kind kind) {
            this.kind = kind;
        }

        /** Il tipo che mostra il filtro «Tipo» del catalogo. */
        public Kind kind() {
            return kind;
        }
    }

    /**
     * Il tipo di un esercizio nel filtro «Tipo» del catalogo (25/11), dallo schema di movimento, nell'ordine delle voci. I
     * macchinari isolanti e non isolanti non sono voci: sono «Macchine» in Attrezzo con «Isolamento» o «Multiarticolari»
     * qui (Luca, 25/11, sulla proposta dei filtri: «3 come tua proposta»). Il cardio e i trasporti sono due voci: insieme
     * l'etichetta non stava nella pastiglia, e un vogatore e un farmer's walk non si cercano insieme.
     */
    public enum Kind {
        COMPOUND, ISOLATION, POWER, CORE, CONDITIONING, CARRY
    }

    /**
     * L'attrezzo, nell'ordine del filtro «Attrezzo» del catalogo. I nomi sono quelli della sorgente, tranne gli attrezzi
     * che free-exercise-db chiamava tutti «altro»: dal 25/11 gli anelli, la slitta, la corda (la fune da salire, quella per
     * saltare, le battle rope) e il sandbag hanno il loro, perché si cercano per attrezzo, e «altro» resta per quello che
     * non ha un nome suo (la trap bar, la ruota, la sbarra, il box). Il bilanciere EZ e «nessuno» si cercano come il
     * bilanciere e il corpo libero ({@link #tool}).
     */
    public enum Equipment {
        BODY_ONLY, NONE, BARBELL, EZ_BAR, DUMBBELL, KETTLEBELL, CABLE, MACHINE, RINGS, BANDS, SLED, ROPE, SANDBAG,
        MEDICINE_BALL, EXERCISE_BALL, OTHER;

        /** La voce del filtro «Attrezzo» che lo mostra: sé stesso, o quella con cui si cerca. */
        public Equipment tool() {
            return switch (this) {
                case NONE -> BODY_ONLY;
                case EZ_BAR -> BARBELL;
                default -> this;
            };
        }
    }

    /**
     * La zona del corpo del filtro «Zona» del catalogo (25/11), nell'ordine delle voci: i muscoli principali raccolti come
     * li cerca chi si allena. Un esercizio con due zone sta in tutte e due.
     */
    public enum Zone {
        CHEST, BACK, SHOULDERS, ARMS, LEGS, GLUTES, ABS, NECK
    }

    /** Il livello della sorgente. */
    public enum Level {
        BEGINNER, INTERMEDIATE, EXPERT
    }

    /**
     * Il posto in una seduta (NSCA, ACSM 2009): prima i principali, multiarticolari pesanti; poi i secondari,
     * multiarticolari di supporto e una gamba; in fondo gli accessori, isolamento, core e condizionamento. Quando i
     * minuti non bastano si toglie un accessorio, mai un principale.
     */
    public enum Role {
        MAIN, ASSISTANCE, ACCESSORY
    }

    /** Come si conta una serie: un plank non si fa «dieci volte», e una slitta si spinge per metri. */
    public enum Dose {
        REPS, SECONDS, METRES
    }

    /**
     * I gruppi muscolari: i diciassette di free-exercise-db, più il tibiale, che la fonte non ha e che serve al «Tibial
     * raise». Ognuno dice in quali zone del corpo del dolore ({@link BodyArea}) lavora: è così che i principali di un
     * esercizio si aggiungono alle zone del suo schema ({@code PainAdaptation.loadedBy}). Gli avambracci sono il polso e
     * il gomito: la presa li carica tutti e due. E dal 25/11 in quale zona del filtro del catalogo si cerca ({@link Zone}):
     * gli adduttori, gli abduttori e il tibiale con le gambe, gli avambracci con le braccia, la bassa schiena con la schiena.
     */
    public enum Muscle {
        ABDOMINALS(Zone.ABS, BodyArea.CORE), ABDUCTORS(Zone.LEGS, BodyArea.HIP), ADDUCTORS(Zone.LEGS, BodyArea.HIP),
        BICEPS(Zone.ARMS, BodyArea.BICEPS), CALVES(Zone.LEGS, BodyArea.CALF), CHEST(Zone.CHEST, BodyArea.CHEST),
        FOREARMS(Zone.ARMS, BodyArea.WRIST, BodyArea.ELBOW), GLUTES(Zone.GLUTES, BodyArea.GLUTES),
        HAMSTRINGS(Zone.LEGS, BodyArea.HAMSTRINGS), LATS(Zone.BACK, BodyArea.UPPER_BACK),
        LOWER_BACK(Zone.BACK, BodyArea.LOWER_BACK), MIDDLE_BACK(Zone.BACK, BodyArea.UPPER_BACK),
        NECK(Zone.NECK, BodyArea.NECK), QUADRICEPS(Zone.LEGS, BodyArea.QUADS),
        SHOULDERS(Zone.SHOULDERS, BodyArea.SHOULDER), TRAPS(Zone.BACK, BodyArea.UPPER_BACK),
        TRICEPS(Zone.ARMS, BodyArea.TRICEPS), TIBIALIS(Zone.LEGS, BodyArea.ANKLE_FOOT);

        private final Zone zone;
        private final Set<BodyArea> areas;

        Muscle(Zone zone, BodyArea first, BodyArea... more) {
            this.zone = zone;
            this.areas = EnumSet.of(first, more);
        }

        /** The ones a form names, each once and in our order; what is not a muscle is left out. */
        public static java.util.List<Muscle> named(java.util.List<String> typed) {
            return typed == null ? java.util.List.of()
                    : java.util.Arrays.stream(values()).filter(one -> typed.contains(one.name())).toList();
        }

        /** Le zone del corpo in cui lavora. */
        public Set<BodyArea> areas() {
            return EnumSet.copyOf(areas);
        }

        /** La zona del filtro del catalogo in cui si cerca. */
        public Zone zone() {
            return zone;
        }
    }
}
