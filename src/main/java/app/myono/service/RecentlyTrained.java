package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

import app.myono.model.BodyArea;
import app.myono.model.SportType;
import app.myono.repository.RecentTrainingRepository;
import app.myono.service.WeekAdaptation.Worked;

/**
 * Cosa l'atleta ha allenato ieri e l'altro ieri, e quali zone ha caricato: una lettura sola per il controllo del mattino
 * ({@link MorningCheck}) e per la seduta in palestra ({@link GymPain}).
 *
 * <p>Una classe perché le strade sono due (02/11): le zone lavorate le calcolava solo il controllo del mattino, dentro a un
 * suo metodo, e il tracker non le vedeva - Luca, il giorno dopo una gara di 10 km, con lo squat in programma: <i>«neanche
 * una volta mi ha consigliato di abbassare o sostituire un carico»</i>. Le zone le dicono le discipline degli allenamenti
 * ({@link PainAdaptation#loadedBy(SportType)}; per uno sport «Altro» la lettura del suo nome, il titolo
 * dell'allenamento, da {@link NamedSports}, 14/11), gli esercizi della palestra fatti davvero (dal catalogo, o dal nome che il
 * catalogo riconosce) e, dal 02/11, <b>le gare segnate in calendario</b>: <i>«gli allenamenti pesanti e le gare dei giorni
 * prima devono contare un giorno dopo»</i>. Una gara con la corsa dell'orologio c'era già come allenamento; una con il
 * solo risultato scritto a mano no. Una gara senza disciplina non dice cosa ha caricato, e non si indovina.
 *
 * <p>Fuori, di proposito: i DOMS del check-up, che il controllo del mattino aggiunge da sé ({@code §3.1}) e la palestra
 * legge come una causa sua ({@link PainAdaptation.Sore}). Tre letture limitate a due giorni, sugli indici dell'atleta.
 * Non dipende dal lettore degli esercizi né da un servizio sopra al client del modello: {@link GymPain} sta sotto gli
 * strumenti del coach (il cerchio fra bean di {@code a3a3f44}); {@link NamedSports} legge solo la sua tabella.
 */
@Service
public class RecentlyTrained {

    private final RecentTrainingRepository recent;
    private final ExerciseCatalog catalog;
    private final AthleteClock clock;
    private final NamedSports namedSports;

    public RecentlyTrained(RecentTrainingRepository recent, ExerciseCatalog catalog, AthleteClock clock,
            NamedSports namedSports) {
        this.namedSports = namedSports;
        this.recent = recent;
        this.catalog = catalog;
        this.clock = clock;
    }

    /** One thing done, with the zones it loaded: an activity, an exercise of the gym, or a race with its title. */
    private record Loaded(SportType sport, String exercise, String race, Set<BodyArea> zones) {
    }

    /**
     * What was done on a day, in words: the disciplines, the exercises, the titles of the races. Each keeps the zones it loaded:
     * a sentence that names a zone takes its words from {@link #on}. Until 29/12 it took the first two exercises of the day, and
     * under a curl Davide read <i>«ieri hai allenato bicipite e gomito con abductor machine e adductor machine»</i>.
     */
    record Done(List<Loaded> all) {

        Done {
            all = List.copyOf(all);
        }

        List<SportType> sports() {
            return all.stream().map(Loaded::sport).filter(java.util.Objects::nonNull).distinct().toList();
        }

        List<String> exercises() {
            return all.stream().map(Loaded::exercise).filter(java.util.Objects::nonNull).distinct().toList();
        }

        List<String> races() {
            return all.stream().map(Loaded::race).filter(java.util.Objects::nonNull).distinct().toList();
        }

        /** Only what loaded one of these zones. */
        Done on(Set<BodyArea> zones) {
            return new Done(all.stream().filter(one -> one.zones().stream().anyMatch(zones::contains)).toList());
        }

        /** Qualcosa da dire a parole: le gare hanno già la loro disciplina fra le discipline, quando l'atleta l'ha detta. */
        boolean any() {
            return !sports().isEmpty() || !exercises().isEmpty();
        }

        private Set<BodyArea> zones() {
            Set<BodyArea> zones = EnumSet.noneOf(BodyArea.class);
            all.forEach(one -> zones.addAll(one.zones()));
            return zones;
        }
    }

    /** Le zone lavorate, e cosa c'era ieri e l'altro ieri. */
    record Recent(Worked worked, Done yesterday, Done dayBefore) {
    }

    /** Lo stesso, dall'istante: il giorno è quello dell'atleta, nel suo fuso. */
    Recent at(UUID userId, Instant now) {
        ZoneId zone = clock.zoneOf(userId);
        return of(userId, now.atZone(zone).toLocalDate(), zone);
    }

    /** Ieri e l'altro ieri rispetto a {@code today}, nel fuso {@code zone}. */
    Recent of(UUID userId, LocalDate today, ZoneId zone) {
        LocalDate yesterday = today.minusDays(1);
        LocalDate dayBefore = today.minusDays(2);
        List<Loaded> doneYesterday = new ArrayList<>();
        List<Loaded> doneBefore = new ArrayList<>();
        List<RecentTrainingRepository.Done> workouts = recent.workouts(userId, dayBefore, yesterday, zone);
        // Uno sport «Altro» col suo nome (il titolo dell'allenamento) carica quello che la lettura del nome dice (14/11).
        List<String> names = workouts.stream().filter(done -> NamedSports.namedByTheAthlete(done.sport(), done.source()))
                .map(RecentTrainingRepository.Done::title).filter(java.util.Objects::nonNull).toList();
        java.util.Map<String, SportLoad> named = names.isEmpty() ? java.util.Map.of() : namedSports.of(userId, names);
        for (RecentTrainingRepository.Done done : workouts) {
            SportType sport = SportType.normalize(done.sport());
            SportLoad read = NamedSports.namedByTheAthlete(done.sport(), done.source())
                    ? NamedSports.readFor(named, done.title()) : null;
            (done.day().equals(yesterday) ? doneYesterday : doneBefore).add(new Loaded(sport, null, null,
                    read != null ? PainAdaptation.loadedBy(read) : PainAdaptation.loadedBy(sport)));
        }
        for (RecentTrainingRepository.Exercise exercise : recent.gymExercises(userId, dayBefore, yesterday, zone)) {
            (exercise.day().equals(yesterday) ? doneYesterday : doneBefore).add(new Loaded(null, exercise.name(), null,
                    catalog.find(exercise.catalogId()).or(() -> catalog.named(exercise.name()))
                            .flatMap(PainAdaptation::loadedBy).orElse(Set.of())));
        }
        for (RecentTrainingRepository.Race race : recent.races(userId, dayBefore, yesterday)) {
            SportType sport = race.sport() == null || race.sport().isBlank() ? null : SportType.normalize(race.sport());
            (race.day().equals(yesterday) ? doneYesterday : doneBefore).add(new Loaded(sport, null,
                    race.title() == null || race.title().isBlank() ? null : race.title().strip(),
                    sport == null ? Set.of() : PainAdaptation.loadedBy(sport)));
        }
        Done dayOne = new Done(doneYesterday);
        Done dayTwo = new Done(doneBefore);
        return new Recent(new Worked(dayOne.zones(), dayTwo.zones()), dayOne, dayTwo);
    }

    // ---------- le parole ----------

    /** Le zone del corpo che, tutte insieme, si dicono «le gambe». */
    private static final Set<BodyArea> LEGS = EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS,
            BodyArea.HAMSTRINGS, BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);

    /** «corsa e palestra (squat, affondi)», o «niente». */
    static String inWords(Done done, MessageSource messages, Locale locale) {
        if (!done.any()) {
            return word(messages, "morning.done.nothing", locale);
        }
        Set<String> names = new LinkedHashSet<>();
        done.sports().forEach(sport -> names.add(word(messages, "sport." + sport.name().toLowerCase(Locale.ROOT), locale)
                .toLowerCase(locale)));
        String sports = String.join(", ", names);
        if (done.exercises().isEmpty()) {
            return sports;
        }
        String exercises = done.exercises().stream().limit(2).map(name -> name.toLowerCase(locale))
                .collect(Collectors.joining(", "));
        return (sports.isEmpty() ? word(messages, "sport.strength", locale).toLowerCase(locale) : sports)
                + " (" + exercises + ")";
    }

    /** «le gambe» quando le zone sono quasi tutte delle gambe, se no i loro nomi. */
    static String zonesInWords(Set<BodyArea> zones, MessageSource messages, Locale locale) {
        Set<BodyArea> legs = EnumSet.noneOf(BodyArea.class);
        legs.addAll(zones);
        legs.retainAll(LEGS);
        if (legs.size() >= 3) {
            return word(messages, "morning.zones.legs", locale);
        }
        // La «e» con gli spazi scritti qui: in un file dei messaggi « e » perde lo spazio in testa (il lettore dei .properties
        // lo toglie), e sul telefono di Luca si leggeva «colloe polso» (02/12, DA-FARE §118).
        return zones.stream().sorted().limit(2)
                .map(area -> word(messages, area.messageKey(), locale).toLowerCase(locale))
                .collect(Collectors.joining(" " + word(messages, "session.changes.and", locale) + " "));
    }

    private static String word(MessageSource messages, String key, Locale locale) {
        return messages.getMessage(key, null, locale);
    }
}
