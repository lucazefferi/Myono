package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import app.myono.dto.CatalogExercise;
import app.myono.model.BodyArea;
import app.myono.model.ExerciseLoad;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * Un dolore e le sedute dei prossimi sette giorni: quali caricano la zona, e cosa proporre per ognuna (05/10).
 *
 * <p>Chiesto così: <i>«se mi fa male la gamba e domani ho le gambe, il coach propone di ridurre il carico o di
 * spostare; se ho il petto, niente»</i>, per ogni zona e ogni disciplina, e solo dove la zona c'entra. Le regole le
 * decide Java, come la settimana ({@link WeekRearranger}): il modello capisce dove fa male, il server chiede quanto,
 * e qui si conta. Pura: niente database, niente atleta, così ogni regola ha la sua prova.
 *
 * <p><b>Le fasce vengono dal modello di monitoraggio del dolore</b> (Silbernagel e altri, 2007, ripreso nella
 * riabilitazione dei tendini e del ginocchio): da 0 a 2 su 10 ci si allena, da 3 a 5 si continua riducendo il
 * carico, sopra 5 la zona non si carica. Il 20% in meno è il margine alto della riduzione da 10-20% dei protocolli
 * di ritorno alla corsa; i tre giorni sono le 72 ore in cui un dolore muscolare dopo uno sforzo tocca il massimo
 * (Cheung, Hume e Maxwell, 2003). I numeri sono confermati il 06/10 (<i>«Soglie ok»</i>, DA-FARE §36).
 *
 * <p><b>Fuori, di proposito</b>: la palestra (si riduce esercizio per esercizio, lotto 2: una scheda carica zone
 * diverse da un esercizio all'altro), una disciplina di cui non si sa cosa carica (un corso, «altro»: inventarlo
 * sarebbe peggio di non dire niente), e la gara, che non si tocca mai. <b>Fuori, ma detto</b> (06/10): la gara che
 * carica la zona, e ogni seduta o gara di cui mancano i dati ({@link Missing}). Tacerle faceva dire «nessuna seduta
 * carica questa zona» con un Hyrox senza durata in calendario.
 */
final class PainAdaptation {

    /** Quanti giorni guarda, oggi compreso: deciso da Luca, la settimana che arriva. */
    static final int DAYS_AHEAD = 7;

    /** Per quanti giorni un dolore forte vuol dire non caricare la zona: le 72 ore del picco. */
    static final int SEVERE_DAYS = 3;

    /** Quanto resta di una seduta con un dolore da 3 a 5, e dopo i primi tre giorni di uno forte: il 20% in meno. */
    static final BigDecimal MODERATE_KEEPS = new BigDecimal("0.8");

    /** Quanto resta di una seduta nei primi tre giorni di un dolore forte, se l'atleta sceglie di ridurla: metà. */
    static final BigDecimal SEVERE_KEEPS = new BigDecimal("0.5");

    /**
     * Da qui in su, su 5, i DOMS alleggeriscono le sedute e gli esercizi che caricano quei muscoli (30/11, DA-FARE §115 E;
     * Luca: «DOMS 3-4 5% in meno, DOMS 5 10% in meno, DOMS 1-2 rimane uguale»). Fino ad allora da 4, il 20% in meno, per le 48
     * ore del check-up: Roberto, trainer della prova, scriveva che per un DOMS al petto il coach diceva «riprendi quando stai
     * meglio», e «lo fermava quasi».
     */
    static final int DOMS_FROM = 3;

    /** Quanto resta con un DOMS da 3 o da 4: il 5% in meno. */
    static final BigDecimal DOMS_KEEPS = new BigDecimal("0.95");

    /** Quanto resta con un DOMS da 5: il 10% in meno. */
    static final BigDecimal DOMS_FIVE_KEEPS = new BigDecimal("0.90");

    /** Quanto resta di una seduta o di un esercizio con un DOMS a questo livello; 1 sotto {@link #DOMS_FROM}. */
    static BigDecimal domsKeeps(int level) {
        return level >= 5 ? DOMS_FIVE_KEEPS : level >= DOMS_FROM ? DOMS_KEEPS : BigDecimal.ONE;
    }

    /**
     * I DOMS che contano oggi (lotto 3, 06/10; dal 30/11 dalla chat e dal check-up, V267): le zone da {@link #DOMS_FROM} in su,
     * il livello di oggi della più forte, e il giorno in cui è stata detta. Uno solo per l'app: lo leggono la palestra
     * ({@code GymPain}), il riorganizzatore, la riga della home e la proposta in chat. <b>Ogni giorno scende di un punto</b>
     * (Luca, 30/11: «ogni giorno scendono di un punto a meno che il check-up non dica diversamente»): un DOMS a 4 lunedì è 3
     * martedì e 2 mercoledì, quando si torna normali. Una semplificazione detta: le zone di una giornata prendono il livello della
     * più forte.
     */
    record Sore(Set<app.myono.model.SorenessArea> areas, int level, LocalDate day) {

        /** Le zone del corpo che le zone del check-up coprono, solo muscoli ({@code SorenessArea.parts}). */
        Set<BodyArea> parts() {
            Set<BodyArea> parts = EnumSet.noneOf(BodyArea.class);
            areas.forEach(area -> parts.addAll(area.parts()));
            return parts;
        }

        /** Il livello di oggi di un DOMS detto: un punto in meno per ogni giorno passato. */
        static int levelOn(app.myono.repository.DomsRepository.Doms doms, LocalDate day) {
            return doms.level() - (int) Math.max(0, ChronoUnit.DAYS.between(doms.ratedOn(), day));
        }

        /** I DOMS che contano oggi, o vuoto: nessuna zona da {@link #DOMS_FROM} in su. */
        static Optional<Sore> of(List<app.myono.repository.DomsRepository.Doms> said, LocalDate today) {
            if (said == null || today == null) {
                return Optional.empty();
            }
            Set<app.myono.model.SorenessArea> areas = EnumSet.noneOf(app.myono.model.SorenessArea.class);
            int strongest = 0;
            LocalDate day = null;
            for (var one : said) {
                int level = levelOn(one, today);
                if (level >= DOMS_FROM) {
                    areas.add(one.area());
                    if (level > strongest) {
                        strongest = level;
                        day = one.ratedOn();
                    }
                }
            }
            return areas.isEmpty() ? Optional.empty() : Optional.of(new Sore(Set.copyOf(areas), strongest, day));
        }

        /** Il livello di un giorno che viene: un punto in meno per ogni giorno da oggi ({@code today}). */
        int levelOn(LocalDate today, LocalDate later) {
            return level - (int) Math.max(0, ChronoUnit.DAYS.between(today, later));
        }
    }

    /**
     * Le sedute che i DOMS alleggeriscono, fuori dalla palestra (lotto 3, 06/10; Luca: «tutta questa logica deve
     * funzionare per tutti gli sport»): quelle dei giorni in cui il DOMS, scendendo di un punto al giorno, è ancora da
     * {@link #DOMS_FROM} in su, e che caricano quei muscoli; quanto, lo dice il livello di quel giorno ({@link #domsKeeps}).
     * Una seduta senza km né minuti non si riduce, e la gara non si tocca.
     */
    static List<Row> domsRows(Sore sore, LocalDate today, List<Planned> planned) {
        List<Row> rows = new ArrayList<>();
        for (Planned session : soreLoads(sore, today, planned)) {
            WeekRearrangementService.Step reduce = reduced(session, domsKeeps(sore.levelOn(today, session.day())));
            if (reduce != null) {
                rows.add(new Row(session, reduce, null, false));
            }
        }
        return rows;
    }

    /**
     * Le sedute dei DOMS che hanno i km o i minuti ma sono troppo corte per alleggerirle: si dicono, e restano com'è
     * (Luca, 06/10: «dirlo»). Prima si saltavano senza una parola.
     */
    static List<Planned> domsTooShort(Sore sore, LocalDate today, List<Planned> planned) {
        return soreLoads(sore, today, planned).stream()
                .filter(session -> {
                    BigDecimal keeps = domsKeeps(sore.levelOn(today, session.day()));
                    return reduced(session, keeps) == null && measured(session) && !alreadyEased(session, keeps);
                })
                .toList();
    }

    /** Le sedute dei DOMS già alleggerite (V146): non si tolgono un'altra volta, e la proposta le nomina. */
    static List<Planned> domsEased(Sore sore, LocalDate today, List<Planned> planned) {
        return soreLoads(sore, today, planned).stream()
                .filter(session -> alreadyEased(session, domsKeeps(sore.levelOn(today, session.day())))).toList();
    }

    /** Le sedute, non gare, dei giorni in cui il DOMS conta ancora, che caricano i suoi muscoli. */
    private static List<Planned> soreLoads(Sore sore, LocalDate today, List<Planned> planned) {
        Set<BodyArea> parts = sore.parts();
        return planned.stream().filter(session -> ahead(today, session) && sore.levelOn(today, session.day()) >= DOMS_FROM
                && loadedBy(session).stream().anyMatch(parts::contains)).toList();
    }

    /** Da qui in su il messaggio dice di farlo vedere: un dolore così non è uno da gestire con il calendario. */
    static final int SEE_SOMEONE_FROM = 7;

    /**
     * «polpaccio, lato destro», «collo»: la zona come la leggono la chat, il tracker e la home. Una sola, perché tre
     * copie della stessa etichetta sono tre modi di scriverla.
     */
    static String label(org.springframework.context.MessageSource messages, BodyArea area, BodyArea.Side side,
            java.util.Locale locale) {
        String name = messages.getMessage(area.messageKey(), null, locale);
        return side == BodyArea.Side.NONE ? name
                : messages.getMessage("pain.side." + side.name().toLowerCase(java.util.Locale.ROOT),
                        new Object[] {name}, locale);
    }

    /**
     * La zona con il suo articolo e il suo lato, per le frasi in elenco (20/11): «la spalla sinistra», «il ginocchio destro»,
     * «entrambe le spalle», «il collo». Una chiave per zona e lato (`session.zone.<zona>.<lato>`), perché il lato si accorda
     * con il genere e il «tutti e due» cambia l'articolo.
     */
    static String zonePhrase(org.springframework.context.MessageSource messages, BodyArea area, BodyArea.Side side,
            java.util.Locale locale) {
        return messages.getMessage("session.zone." + area.name().toLowerCase(java.util.Locale.ROOT) + "."
                + (side == null ? BodyArea.Side.NONE : side).name().toLowerCase(java.util.Locale.ROOT), null, locale);
    }

    /** «gambe, polpacci»: le zone del check-up come le legge una frase. */
    static String soreLabel(org.springframework.context.MessageSource messages, Sore sore, java.util.Locale locale) {
        return sore.areas().stream().map(area -> messages.getMessage(area.messageKey(), null, locale).toLowerCase(locale))
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /**
     * Quanto resta del carico in palestra (lotto 2, 06/10), con le costanti delle sedute: metà nei tre giorni dopo un
     * numero sopra 5, il 20% in meno altrimenti. Vuoto per un dolore da 1 a 2.
     *
     * @param early l'ultimo numero è di meno di tre giorni fa
     */
    static Optional<BigDecimal> keeps(int intensity, boolean early) {
        return switch (Band.of(intensity)) {
            case MILD -> Optional.empty();
            case MODERATE -> Optional.of(MODERATE_KEEPS);
            case SEVERE -> Optional.of(early ? SEVERE_KEEPS : MODERATE_KEEPS);
        };
    }

    /** Da 1 a 2, da 3 a 5, da 6 a 10. */
    enum Band {
        MILD, MODERATE, SEVERE;

        static Band of(int intensity) {
            return intensity <= 2 ? MILD : intensity <= 5 ? MODERATE : SEVERE;
        }
    }

    /**
     * Una seduta ancora da fare, con quello che serve per dire se carica la zona e quanto toglierle.
     *
     * @param planId    la scheda di una seduta di palestra, o null: per chiedere se la scheda carica la zona
     * @param kmBefore  i km prima del primo alleggerimento, quando la seduta è già stata alleggerita ed è ancora com'era
     *                  dopo ({@code planned_session_eases}, V146), o null: il taglio si conta da qui
     * @param minBefore lo stesso per i minuti
     * @param name      il nome con cui l'atleta la conosce, o null: lo sport scritto di una seduta «Altro» («Padel»), il
     *                  nome di un test («Test di forza»). La proposta nomina quello (12/11, Luca: un allenamento si
     *                  legge, e «Altro» non dice niente)
     * @param read      cosa carica lo sport scritto di una seduta «Altro», letto dal suo nome (14/11, {@link NamedSports}),
     *                  o null: senza, «Altro» carica le zone della corsa
     */
    record Planned(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km, Short minutes,
            UUID planId, BigDecimal kmBefore, Short minBefore, String name, SportLoad read) {

        /** Senza la lettura del nome: la forma di prima del 14/11. */
        Planned(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km, Short minutes, UUID planId,
                BigDecimal kmBefore, Short minBefore, String name) {
            this(id, sport, kind, day, km, minutes, planId, kmBefore, minBefore, name, null);
        }

        /** Senza il nome dello sport scritto: la forma di prima del 12/11. */
        Planned(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km, Short minutes, UUID planId,
                BigDecimal kmBefore, Short minBefore) {
            this(id, sport, kind, day, km, minutes, planId, kmBefore, minBefore, null);
        }

        /** Una seduta mai alleggerita. */
        Planned(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km, Short minutes, UUID planId) {
            this(id, sport, kind, day, km, minutes, planId, null, null, null);
        }

        /** Già alleggerita, e ancora com'era dopo: c'è un «prima» da cui contare. */
        boolean wasEased() {
            return kmBefore != null || minBefore != null;
        }
    }

    /**
     * Cosa proporre per una seduta.
     *
     * @param reduce il passo che la riduce, o null quando non ha né km né minuti da ridurre
     * @param drop   il passo che la toglie, solo nei primi tre giorni di un dolore forte
     * @param easy   una seduta dura con un dolore medio: la riga dice anche «a ritmo facile», che è parte della proposta.
     *               La regola che porta lì non si scrive (Luca, 02/11: le logiche del coach sono segreti industriali)
     */
    record Row(Planned session, WeekRearrangementService.Step reduce, WeekRearrangementService.Step drop, boolean easy) {
    }

    /**
     * Perché di una seduta o di una gara non si può dire se, e quanto, il dolore la tocca (06/10). Luca:
     * <i>«semplicemente dire non ho dati a sufficienza [...] ma ti consiglio comunque di stare attento, o di darmi
     * informazioni migliori in modo tale che ti posso scrivere qualcosina in chat»</i>.
     */
    enum Missing {
        /** Carica la zona, ma non ha km o minuti da ridurre. */
        MEASURE,
        /**
         * Un corso, «altro», una scheda con esercizi che non si sanno collocare (dal 04/11 la frase li nomina,
         * {@link Unclear#exercises}): non si sa cosa carica.
         */
        LOAD,
        /** Una palestra senza scheda. */
        CARD,
        /** Una gara o un test segnati senza la disciplina. */
        SPORT;

        String messageKey() {
            return "pain.unclear." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Una gara o un test segnati in calendario: il giorno, il nome, la disciplina se l'atleta l'ha detta, e se è un test.
     */
    record Race(LocalDate day, String title, SportType sport, boolean test) {

        /** Una gara: la forma di prima del 12/11. */
        Race(LocalDate day, String title, SportType sport) {
            this(day, title, sport, false);
        }
    }

    /**
     * Il test di forza si legge dalla sua scheda, sempre (12/11, Luca: <i>«continua a dire che non sa cosa c'è nel test forza
     * [...] OGNI VOLTA che deve commentare o analizzare un allenamento deve cercarlo aprirlo leggerlo e interpretarlo»</i>).
     * Con la palestra del suo giorno che ha una scheda la legge lei ({@link #readOnItsCard}); senza, la scheda del test
     * dell'atleta diventa la seduta di quel giorno, e la settimana la guarda esercizio per esercizio come ogni palestra.
     *
     * @param testCard la scheda del test di forza dell'atleta, o null se non l'ha ancora
     */
    static List<Planned> withTheTestCard(List<Planned> planned, List<Race> marked, UUID testCard) {
        if (testCard == null) {
            return planned;
        }
        List<Planned> out = new ArrayList<>(planned);
        for (Race race : marked) {
            if (race.test() && race.sport() == SportType.STRENGTH && !readOnItsCard(race, out)) {
                out.add(new Planned(UUID.nameUUIDFromBytes(("strength-test:" + race.day()).getBytes(
                        java.nio.charset.StandardCharsets.UTF_8)), SportType.STRENGTH, SessionKind.STRENGTH, race.day(),
                        null, null, testCard, null, null, race.title()));
            }
        }
        return out;
    }

    /**
     * Una seduta, o una gara, dei sette giorni di cui mancano i dati, e quale. Una delle due è nulla.
     *
     * @param exercises per una scheda che non si sa ({@link Missing#LOAD}), gli esercizi che non si sono saputi collocare
     *                  (04/11): la frase li nomina, «non so cosa caricano Burpee e Rematore con elastico», così l'atleta
     *                  sa a cosa rispondere. Vuoto altrimenti
     */
    record Unclear(LocalDate day, Planned session, Race race, Missing missing, List<String> exercises) {

        Unclear(LocalDate day, Planned session, Race race, Missing missing) {
            this(day, session, race, missing, List.of());
        }
    }

    /**
     * Le sedute dei sette giorni che toccano la zona; i giorni di palestra e le gare che la caricano, che qui non si
     * cambiano; quelle di cui mancano i dati; e quelle troppo corte per ridurle, che restano com'è. La proposta dice
     * tutte e cinque, invece di far credere che una scheda di gambe o un corso siano stati guardati. E quelle già
     * alleggerite per quanto la fascia chiede (V146, 06/10), che restano com'è e si nominano.
     */
    record Week(List<Row> rows, List<LocalDate> gymDays, List<Race> races, List<Unclear> unclear,
            List<Planned> tooShort, List<Planned> eased) {
    }

    private PainAdaptation() {
    }

    /** Un dolore così, o gonfio, o che fa male da fermo: il messaggio dice di farlo vedere a un medico o a un fisioterapista. */
    static boolean seeSomeone(int intensity, boolean swellingOrPainAtRest) {
        return swellingOrPainAtRest || intensity >= SEE_SOMEONE_FROM;
    }

    /**
     * Le zone che una disciplina carica.
     *
     * <p>Un {@code switch} senza {@code default}: una disciplina nuova non compila finché qualcuno non dice cosa carica.
     */
    static Set<BodyArea> loadedBy(SportType sport) {
        return switch (sport) {
            // «Altro», lo sport scritto dall'atleta, come la corsa (09/11, Luca: «Sport sconosciuto carica come corsa»)
            // finché il suo nome non è stato letto: da allora lo dice loadedBy(SportLoad), qui sotto (14/11).
            case RUNNING, TRAIL, OTHER -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.HAMSTRINGS,
                    BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);
            case WALKING -> EnumSet.of(BodyArea.HIP, BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);
            // Salite, discese e lo zaino.
            case HIKING -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.HAMSTRINGS,
                    BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT, BodyArea.LOWER_BACK);
            // La pedalata e la posizione in sella.
            case CYCLING -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.HAMSTRINGS,
                    BodyArea.KNEE, BodyArea.LOWER_BACK);
            // La bracciata, e il collo che ruota per respirare.
            case SWIMMING -> EnumSet.of(BodyArea.NECK, BodyArea.SHOULDER, BodyArea.CHEST, BodyArea.UPPER_BACK,
                    BodyArea.TRICEPS, BodyArea.ELBOW);
            // Corsa, slitte, wall ball, prese, ostacoli: tutto il corpo.
            case HYROX, OCR, CROSSFIT -> EnumSet.allOf(BodyArea.class);
            // La palestra si guarda esercizio per esercizio (lotto 2); un corso non si sa cosa carichi.
            case STRENGTH, TRAINING -> EnumSet.noneOf(BodyArea.class);
        };
    }

    /**
     * Le zone che una seduta carica: quelle della sua disciplina, e tutto il corpo per un metcon, come un Hyrox (Luca,
     * 06/10: il metcon dei programmi Hyrox era «altro allenamento», e con un dolore «non so cosa carica»). Una seduta
     * «Altro» con il nome già letto carica le zone della lettura ({@link #loadedBy(SportLoad)}, 14/11).
     */
    static Set<BodyArea> loadedBy(Planned session) {
        if (session.sport() == SportType.OTHER && session.read() != null) {
            return loadedBy(session.read());
        }
        return session.kind() == SessionKind.METCON ? EnumSet.allOf(BodyArea.class) : loadedBy(session.sport());
    }

    /** Le zone di chi lavora con le gambe: quelle della corsa, la stessa lista di {@link #loadedBy(SportType)}. */
    private static final Set<BodyArea> LOWER_ZONES = loadedBy(SportType.RUNNING);

    /** Le zone del busto: dal collo al polso. Uno sport che carica «il busto» non dice quale parte, e si avvisa per tutte. */
    private static final Set<BodyArea> UPPER_ZONES = EnumSet.of(BodyArea.NECK, BodyArea.SHOULDER, BodyArea.CHEST,
            BodyArea.UPPER_BACK, BodyArea.BICEPS, BodyArea.TRICEPS, BodyArea.ELBOW, BodyArea.WRIST);

    /** Le zone del core: gli addominali e la zona lombare, come i muscoli del core in {@link SessionLoads#regionOf}. */
    private static final Set<BodyArea> CORE_ZONES = EnumSet.of(BodyArea.CORE, BodyArea.LOWER_BACK);

    /**
     * Le zone che carica una scheda, dai suoi distretti (01/12, {@link ScheduledSessions}): ogni distretto che carica, anche
     * poco, con le stesse zone della lettura di un nome. È la lettura grossa, per dire al coach che una seduta tocca un posto
     * che fa male; l'esercizio per esercizio resta a {@code GymPain}, per la scheda e per l'allenamento.
     */
    static Set<BodyArea> loadedBy(SessionLoads.Load load) {
        Set<BodyArea> zones = EnumSet.noneOf(BodyArea.class);
        if (load.of(SessionLoads.Region.LOWER) != null) {
            zones.addAll(LOWER_ZONES);
        }
        if (load.of(SessionLoads.Region.UPPER) != null) {
            zones.addAll(UPPER_ZONES);
        }
        if (load.of(SessionLoads.Region.CORE) != null) {
            zones.addAll(CORE_ZONES);
        }
        return zones;
    }

    /**
     * Le zone che carica uno sport scritto dall'atleta, dalla lettura del suo nome (14/11): quelle dei distretti che la
     * lettura dice caricati, anche poco - come una corsa lenta, che è «gambe leggere» e per un ginocchio conta. Le zone le
     * deriva Java dai tre distretti: il modello non le nomina, e non serve un secondo elenco da tenergli chiuso. Uno sport
     * letto che non carica nessun distretto non carica nessuna zona.
     */
    static Set<BodyArea> loadedBy(SportLoad read) {
        Set<BodyArea> zones = EnumSet.noneOf(BodyArea.class);
        if (read.lower() != null) {
            zones.addAll(LOWER_ZONES);
        }
        if (read.upper() != null) {
            zones.addAll(UPPER_ZONES);
        }
        if (read.core() != null) {
            zones.addAll(CORE_ZONES);
        }
        return zones;
    }

    /**
     * Le sedute dei prossimi sette giorni che caricano la zona, ognuna con cosa proporre. Vuoto per un dolore da 1
     * a 2, che non cambia niente.
     *
     * @param planned le sedute ancora da fare da oggi in avanti; quelle oltre i sette giorni si lasciano
     */
    static List<Row> rows(BodyArea area, int intensity, LocalDate today, List<Planned> planned) {
        Band band = Band.of(intensity);
        List<Row> rows = new ArrayList<>();
        if (band == Band.MILD) {
            return rows;
        }
        for (Planned session : planned) {
            if (!ahead(today, session) || !loadedBy(session).contains(area)) {
                continue;
            }
            boolean early = early(band, today, session);
            BigDecimal keeps = keeps(band, today, session);
            if (alreadyEased(session, keeps)) {
                // Già alleggerita almeno quanto questa fascia chiede: niente riga, né per ridurla né per toglierla.
                continue;
            }
            WeekRearrangementService.Step reduce = reduced(session, keeps);
            WeekRearrangementService.Step drop = early ? new WeekRearrangementService.Step("DROP", session.id(),
                    session.day().toString(), session.km(), null, null) : null;
            if (reduce == null && drop == null) {
                continue;
            }
            boolean hard = WeekRearranger.weightOf(session.kind(), session.sport()) == WeekRearranger.Weight.HARD;
            rows.add(new Row(session, reduce, drop, hard && band == Band.MODERATE));
        }
        return rows;
    }

    /** Quanto resta di una seduta in questa fascia: la metà nei primi tre giorni di un dolore forte, se no il 20% in meno. */
    private static BigDecimal keeps(Band band, LocalDate today, Planned session) {
        return early(band, today, session) ? SEVERE_KEEPS : MODERATE_KEEPS;
    }

    /** Un dolore forte, e la seduta nei primi tre giorni: la metà, o toglierla. */
    private static boolean early(Band band, LocalDate today, Planned session) {
        return band == Band.SEVERE && ChronoUnit.DAYS.between(today, session.day()) < SEVERE_DAYS;
    }

    /** Una seduta dei sette giorni, da oggi, che non sia una gara: la gara non si tocca. */
    private static boolean ahead(LocalDate today, Planned session) {
        long inDays = ChronoUnit.DAYS.between(today, session.day());
        return inDays >= 0 && inDays < DAYS_AHEAD
                && WeekRearranger.weightOf(session.kind(), session.sport()) != WeekRearranger.Weight.RACE;
    }

    /**
     * Tutto quello che un dolore tocca nei sette giorni: le sedute da ridurre ({@link #rows}), i giorni di palestra,
     * le gare che caricano la zona, le sedute e le gare di cui mancano i dati, in ordine di giorno, e quelle che la
     * caricano ma sono troppo corte per ridurle (mezzo chilometro, cinque minuti: Luca, 06/10, «dirlo»). Vuoto per un
     * dolore da 1 a 2, che non cambia niente.
     *
     * @param loads  per scheda, da {@code GymPain.plansLoading}: TRUE, FALSE, o null (o assente) quando non si sa
     * @param marked le gare e i test segnati in calendario
     */
    static Week week(BodyArea area, int intensity, LocalDate today, List<Planned> planned,
            java.util.Map<UUID, Boolean> loads, List<Race> marked) {
        return week(area, intensity, today, planned, loads, java.util.Map.of(), marked);
    }

    /**
     * Lo stesso, con gli esercizi che non si sono saputi collocare per ogni scheda che non si sa (04/11): la riga di
     * quella seduta li nomina.
     *
     * @param unplaced per scheda, da {@code GymPain.plansLoading}: i nomi, nell'ordine della scheda
     */
    static Week week(BodyArea area, int intensity, LocalDate today, List<Planned> planned,
            java.util.Map<UUID, Boolean> loads, java.util.Map<UUID, List<String>> unplaced, List<Race> marked) {
        List<Row> rows = rows(area, intensity, today, planned);
        List<Race> races = new ArrayList<>();
        List<Unclear> unclear = new ArrayList<>();
        List<Planned> tooShort = new ArrayList<>();
        List<Planned> eased = new ArrayList<>();
        if (Band.of(intensity) == Band.MILD) {
            return new Week(rows, List.of(), races, unclear, tooShort, eased);
        }
        for (Planned session : planned) {
            if (!ahead(today, session)) {
                continue;
            }
            boolean hasARow = rows.stream().anyMatch(row -> row.session().equals(session));
            Missing missing = missing(area, session, hasARow, loads);
            if (missing != null) {
                List<String> names = missing == Missing.LOAD && session.planId() != null
                        ? unplaced.getOrDefault(session.planId(), List.of()) : List.of();
                unclear.add(new Unclear(session.day(), session, null, missing, List.copyOf(names)));
            } else if (!hasARow && loadedBy(session).contains(area)) {
                // Carica la zona e ha i km o i minuti: già alleggerita (V146), o il taglio non lascerebbe niente.
                (alreadyEased(session, keeps(Band.of(intensity), today, session)) ? eased : tooShort).add(session);
            }
        }
        for (Race race : marked) {
            long inDays = ChronoUnit.DAYS.between(today, race.day());
            if (inDays < 0 || inDays >= DAYS_AHEAD || readOnItsCard(race, planned)) {
                continue;
            }
            if (race.sport() == null || loadedBy(race.sport()).isEmpty()) {
                unclear.add(new Unclear(race.day(), null, race, race.sport() == null ? Missing.SPORT : Missing.LOAD));
            } else if (loadedBy(race.sport()).contains(area)) {
                races.add(race);
            }
        }
        unclear.sort(java.util.Comparator.comparing(Unclear::day));
        return new Week(rows, gymDays(today, planned, loads), races, unclear, tooShort, eased);
    }

    /**
     * Un test o una gara di palestra con la palestra del suo giorno, che ha una scheda: la scheda dice cosa carica, ed è già
     * guardata come seduta ({@link #gymDays}, o fra quelle di cui la scheda non si sa). Luca, 10/11, con la proposta per un
     * dolore che diceva «Test di forza, giovedì 12/11: non so cosa carica» sotto «Palestra di giovedì 12/11: la scheda non la
     * cambio»: <i>«Ti ho detto che deve sempre guardare il contenuto delle schede»</i>. La data «Test» di forza dice solo la
     * disciplina, e la forza da sola non dice che zone carica; la scheda del test sì (la mette sulla seduta
     * {@code PlanCalendar.giveTheTestItsCard}).
     */
    private static boolean readOnItsCard(Race race, List<Planned> planned) {
        return race.sport() == SportType.STRENGTH && planned.stream().anyMatch(session -> session.day().equals(race.day())
                && session.sport() == SportType.STRENGTH && session.planId() != null);
    }

    /** Cosa manca a una seduta per dire se, e quanto, il dolore la tocca; null quando non manca niente. */
    private static Missing missing(BodyArea area, Planned session, boolean hasARow,
            java.util.Map<UUID, Boolean> loads) {
        if (session.sport() == SportType.STRENGTH) {
            if (session.planId() == null) {
                return Missing.CARD;
            }
            return loads.get(session.planId()) == null ? Missing.LOAD : null;
        }
        if (loadedBy(session).isEmpty()) {
            return Missing.LOAD;
        }
        // Carica la zona e non ha una riga perché non ha né km né minuti; con quelli, e senza riga, è troppo corta.
        return loadedBy(session).contains(area) && !hasARow && !measured(session) ? Missing.MEASURE : null;
    }

    /** Una seduta con i km o con i minuti: qualcosa che {@link #reduced} può tagliare. */
    private static boolean measured(Planned session) {
        return session.km() != null && session.km().signum() > 0
                || session.minutes() != null && session.minutes() > 0;
    }

    /**
     * I giorni di palestra dei prossimi sette, ancora da fare, la cui scheda carica la zona (06/10): un ginocchio e
     * un giorno di petto non nominano la palestra. Una scheda che non si sa, o una palestra senza scheda, vanno fra
     * quelle di cui mancano i dati ({@link #week}).
     *
     * @param loads per scheda, da {@code GymPain.plansLoading}: TRUE, FALSE, o null quando non si sa
     */
    static List<LocalDate> gymDays(LocalDate today, List<Planned> planned, java.util.Map<UUID, Boolean> loads) {
        return planned.stream().filter(session -> session.sport() == SportType.STRENGTH)
                .filter(session -> session.planId() != null && Boolean.TRUE.equals(loads.get(session.planId())))
                .map(Planned::day).filter(day -> !day.isBefore(today) && day.isBefore(today.plusDays(DAYS_AHEAD)))
                .distinct().sorted().toList();
    }

    /** Le zone del bacino e delle gambe, per gli esercizi esplosivi (girate, salti, slanci). */
    private static final Set<BodyArea> LOWER_BODY = EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS,
            BodyArea.HAMSTRINGS, BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);

    /** I pesi liberi in mano: caricano il polso, e con il busto inclinato o in piedi la zona lombare. */
    private static final Set<CatalogExercise.Equipment> FREE_WEIGHTS = EnumSet.of(CatalogExercise.Equipment.BARBELL,
            CatalogExercise.Equipment.DUMBBELL, CatalogExercise.Equipment.KETTLEBELL, CatalogExercise.Equipment.EZ_BAR);

    /**
     * Le zone che un esercizio del catalogo carica (lotto 2, 06/10), o vuoto quando non si sa: il condizionamento è
     * troppo vario, come «altro» per le discipline.
     *
     * <p>Lo schema di movimento dice i muscoli e le articolazioni che lavorano; l'attrezzo aggiunge quello che lo
     * schema non dice, perché la presa e la tenuta non sono schemi: il polso per un peso libero in mano, una trazione,
     * un trasporto o una spinta a terra; il collo per le spinte sopra la testa, le scrollate, i trasporti e lo squat
     * con il bilanciere sulle spalle; la zona lombare per stacchi, esplosivi e trasporti, e per gli altri schemi in
     * piedi con un peso libero. Leg extension e leg curl hanno lo stesso schema, quindi caricano tutti e due i lati
     * della coscia: è il lato prudente. La tabella è confermata il 06/10 (<i>«Soglie ok»</i>, DA-FARE §36).
     */
    static Optional<Set<BodyArea>> loadedBy(CatalogExercise.Pattern pattern, CatalogExercise.Equipment equipment) {
        EnumSet<BodyArea> zones = switch (pattern) {
            case SQUAT -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.KNEE);
            case HINGE -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.HAMSTRINGS, BodyArea.LOWER_BACK);
            case SINGLE_LEG -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.KNEE,
                    BodyArea.ANKLE_FOOT);
            case KNEE_ISOLATION -> EnumSet.of(BodyArea.KNEE, BodyArea.QUADS, BodyArea.HAMSTRINGS);
            case CALVES -> EnumSet.of(BodyArea.CALF, BodyArea.ANKLE_FOOT);
            case HORIZONTAL_PUSH -> EnumSet.of(BodyArea.CHEST, BodyArea.SHOULDER, BodyArea.TRICEPS, BodyArea.ELBOW);
            case CHEST_ISOLATION -> EnumSet.of(BodyArea.CHEST, BodyArea.SHOULDER);
            case VERTICAL_PUSH -> EnumSet.of(BodyArea.SHOULDER, BodyArea.TRICEPS, BodyArea.ELBOW, BodyArea.UPPER_BACK);
            case SHOULDER_ISOLATION -> EnumSet.of(BodyArea.SHOULDER, BodyArea.UPPER_BACK);
            case HORIZONTAL_PULL, VERTICAL_PULL -> EnumSet.of(BodyArea.UPPER_BACK, BodyArea.SHOULDER,
                    BodyArea.BICEPS, BodyArea.ELBOW);
            case BICEPS -> EnumSet.of(BodyArea.BICEPS, BodyArea.ELBOW);
            case TRICEPS -> EnumSet.of(BodyArea.TRICEPS, BodyArea.ELBOW);
            case CORE -> EnumSet.of(BodyArea.CORE);
            case CARRY -> EnumSet.of(BodyArea.SHOULDER, BodyArea.UPPER_BACK, BodyArea.CORE);
            case POWER -> {
                EnumSet<BodyArea> power = EnumSet.copyOf(LOWER_BODY);
                power.add(BodyArea.SHOULDER);
                yield power;
            }
            case CONDITIONING -> null;
        };
        if (zones == null) {
            return Optional.empty();
        }
        boolean free = equipment != null && FREE_WEIGHTS.contains(equipment);
        if (free || pattern == CatalogExercise.Pattern.HORIZONTAL_PULL || pattern == CatalogExercise.Pattern.VERTICAL_PULL
                || pattern == CatalogExercise.Pattern.CARRY || (pattern == CatalogExercise.Pattern.HORIZONTAL_PUSH
                        && equipment == CatalogExercise.Equipment.BODY_ONLY)) {
            zones.add(BodyArea.WRIST);
        }
        if (pattern == CatalogExercise.Pattern.VERTICAL_PUSH || pattern == CatalogExercise.Pattern.SHOULDER_ISOLATION
                || pattern == CatalogExercise.Pattern.CARRY
                || (pattern == CatalogExercise.Pattern.SQUAT && equipment == CatalogExercise.Equipment.BARBELL)) {
            zones.add(BodyArea.NECK);
        }
        if (pattern == CatalogExercise.Pattern.POWER || pattern == CatalogExercise.Pattern.CARRY
                || (free && EnumSet.of(CatalogExercise.Pattern.SQUAT, CatalogExercise.Pattern.SINGLE_LEG,
                        CatalogExercise.Pattern.HORIZONTAL_PULL, CatalogExercise.Pattern.VERTICAL_PUSH)
                        .contains(pattern))) {
            zones.add(BodyArea.LOWER_BACK);
        }
        return Optional.of(zones);
    }

    /**
     * Le zone di un esercizio del catalogo: quelle del suo schema e del suo attrezzo, più quelle dei suoi muscoli
     * principali (10/10; Luca, <i>«così il modello non deve capirlo da sé»</i>). I principali bastano anche al
     * condizionamento, che dallo schema non sa dire niente: il vogatore carica i quadricipiti, la battle rope le spalle.
     * I secondari no: sono coinvolti meno, e un dolore in una zona che aiuta soltanto non toglie l'esercizio.
     */
    static Optional<Set<BodyArea>> loadedBy(CatalogExercise exercise) {
        EnumSet<BodyArea> zones = EnumSet.noneOf(BodyArea.class);
        loadedBy(exercise.pattern(), exercise.equipment()).ifPresent(zones::addAll);
        exercise.primaryMuscles().forEach(muscle -> zones.addAll(muscle.areas()));
        return zones.isEmpty() ? Optional.empty() : Optional.of(zones);
    }

    /**
     * Le zone di un esercizio non collegato al catalogo, dalla lettura grossa di cosa carica ({@link ExerciseLoad}),
     * o vuoto quando non basta: solo «gambe pesanti» e «core» dicono una zona con certezza. «Busto» non distingue una
     * panca da un curl, «gambe leggere» un polpaccio da un ponte: non si sa, e senza sapere non si avvisa.
     */
    static Optional<Set<BodyArea>> loadedBy(ExerciseLoad load) {
        if (load == null) {
            return Optional.empty();
        }
        return switch (load) {
            case HEAVY_LEGS -> Optional.of(EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.KNEE));
            case CORE -> Optional.of(EnumSet.of(BodyArea.CORE));
            case LIGHT_LEGS, UPPER, CONDITIONING, OTHER -> Optional.empty();
        };
    }

    /**
     * La seduta più corta: i km arrotondati in giù al mezzo chilometro, o i minuti ai cinque, quando non ha km, contati
     * da com'era prima del primo alleggerimento (V146). Null quando non ha nessuno dei due, quando ne resterebbe meno di
     * mezzo chilometro o di cinque minuti, o quando è già lì o sotto ({@link #alreadyEased}).
     */
    static WeekRearrangementService.Step reduced(Planned session, BigDecimal keeps) {
        if (session.km() != null && session.km().signum() > 0) {
            BigDecimal km = keptKm(session, keeps);
            // Già lì o sotto: una seduta alleggerita non si alleggerisce una seconda volta (V146).
            return km.signum() <= 0 || km.compareTo(session.km()) >= 0 ? null
                    : new WeekRearrangementService.Step("SHORTEN", session.id(), session.day().toString(),
                            session.km(), null, km);
        }
        if (session.minutes() != null && session.minutes() > 0) {
            int minutes = keptMinutes(session, keeps);
            return minutes <= 0 || minutes >= session.minutes() ? null
                    : WeekRearrangementService.Step.minutes("SHORTEN_MIN", session.id(), session.day().toString(),
                            session.minutes(), minutes);
        }
        return null;
    }

    /**
     * Le sedute alleggerite per un dolore che tornano com'erano, quando il dolore passa o scende a 1 o 2 (03/11). Luca:
     * <i>«nel momento in cui nel check dei dolori io metto è passato o metto un dolore 1 o 2, lui deve riportare quelle
     * sedute al valore originale, cioè togliere l'abbassamento dei chilometri»</i>.
     *
     * <p>Tornano solo quelle ancora da fare da oggi in avanti e ancora come le aveva lasciate l'alleggerimento
     * ({@link Planned#wasEased}): una seduta cambiata a mano dopo è dell'atleta, e resta com'è. E nemmeno quelle che un
     * altro dolore aperto, non lieve, carica ancora ({@link #stillLoadedBy}): restano alleggerite per lui. Con un numero
     * da 3 in su non torna niente: il dolore c'è ancora, e la proposta di sempre vale ancora.
     *
     * @param rating il numero appena detto, 0 per «è passato»
     * @param eased  le sedute alleggerite per questo dolore, con il «prima» solo se valgono ancora
     * @param open   i dolori aperti dopo questo numero
     */
    static List<Planned> back(int rating, LocalDate today, List<Planned> eased,
            List<app.myono.repository.PainReportRepository.PainReport> open) {
        if (Band.of(rating) != Band.MILD) {
            return List.of();
        }
        return eased.stream().filter(session -> !session.day().isBefore(today) && session.wasEased()
                && stillLoadedBy(session, open).isEmpty()).toList();
    }

    /**
     * Le sedute tolte per un dolore («Toglile») che tornano in programma, quando passa o scende a 1 o 2 (03/11, V196). Luca:
     * <i>«Seduta tolta riappare se dolore passa»</i>. Le stesse regole di {@link #back}, senza il «come le aveva lasciate»:
     * una seduta tolta non ha km da confrontare, e una riaperta a mano non è più tolta (la lettura non la dà). Solo da oggi
     * in avanti: il giorno passato resta com'è. E sul suo giorno anche se nel frattempo ce n'è un'altra: l'atleta la vede, e
     * la sposta o la toglie lui.
     *
     * @param dropped le sedute tolte per questo dolore e ancora tolte
     */
    static List<Planned> backFromDropped(int rating, LocalDate today, List<Planned> dropped,
            List<app.myono.repository.PainReportRepository.PainReport> open) {
        if (Band.of(rating) != Band.MILD) {
            return List.of();
        }
        return dropped.stream().filter(session -> !session.day().isBefore(today)
                && stillLoadedBy(session, open).isEmpty()).toList();
    }

    /**
     * Il dolore aperto più forte, da 3 in su, che carica ancora questa seduta, o vuoto: una seduta alleggerita per il
     * ginocchio che carica anche il polpaccio ancora dolente resta alleggerita, e passa al nome del polpaccio.
     */
    static Optional<app.myono.repository.PainReportRepository.PainReport> stillLoadedBy(Planned session,
            List<app.myono.repository.PainReportRepository.PainReport> open) {
        Set<BodyArea> loads = loadedBy(session);
        return open.stream().filter(pain -> Band.of(pain.intensity()) != Band.MILD && loads.contains(pain.area()))
                .max(java.util.Comparator.comparingInt(app.myono.repository.PainReportRepository.PainReport::intensity));
    }

    /**
     * Già alleggerita almeno quanto chiede questa fascia (06/10, V146): il taglio contato da com'era prima arriva dove la
     * seduta è già, o sopra. Niente riga, né per ridurla né per toglierla: un dolore che scende e risale, o i DOMS
     * proposti due volte, la riducevano di nuovo (10 km, poi 8, poi 6,5).
     */
    static boolean alreadyEased(Planned session, BigDecimal keeps) {
        if (!session.wasEased()) {
            return false;
        }
        if (session.km() != null && session.km().signum() > 0) {
            BigDecimal km = keptKm(session, keeps);
            return km.signum() > 0 && km.compareTo(session.km()) >= 0;
        }
        if (session.minutes() != null && session.minutes() > 0) {
            int minutes = keptMinutes(session, keeps);
            return minutes > 0 && minutes >= session.minutes();
        }
        return false;
    }

    /** I km che restano, contati da com'era prima del primo alleggerimento: in giù al mezzo chilometro. */
    private static BigDecimal keptKm(Planned session, BigDecimal keeps) {
        BigDecimal from = session.kmBefore() != null ? session.kmBefore() : session.km();
        return from.multiply(keeps).multiply(BigDecimal.TWO).setScale(0, RoundingMode.FLOOR)
                .divide(BigDecimal.TWO, 1, RoundingMode.UNNECESSARY);
    }

    /** I minuti che restano, contati da com'era prima: in giù ai cinque. */
    private static int keptMinutes(Planned session, BigDecimal keeps) {
        int from = session.minBefore() != null ? session.minBefore() : session.minutes();
        return keeps.multiply(BigDecimal.valueOf(from)).intValue() / 5 * 5;
    }
}
