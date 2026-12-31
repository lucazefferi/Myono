package app.myono.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteNow;
import app.myono.model.BodyArea;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * «Come va?» sulla home (lotto 3 del dolore, 06/10): quale dolore aperto richiedere, e se è il giorno di proporre di
 * segnarlo fra gli infortuni. Le decisioni di Luca del 05/10: un dolore dura finché non è «passato», la home lo
 * richiede (dal 14/10 ogni giorno: «all'avvio di una nuova giornata [...] se rimangono ancora»; erano due), e al settimo
 * il coach propone di segnarlo come infortunio.
 *
 * <p>Il numero toccato si segna sulla home, uno dopo l'altro, e il quadro con la proposta va in chat alla fine
 * ({@code PainRoundController}, 15/10). Qui anche i
 * dolori aperti come li mostra la pagina «Dolori e infortuni», e la loro X, e la riga della home per le sedute
 * aggiunte dopo un dolore (06/10).
 */
@Service
public class PainFollowUp {

    /**
     * Quanti giorni dall'ultimo numero prima che la home lo richieda: uno, cioè ogni giornata nuova (Luca, 14/10: «all'avvio
     * di una nuova giornata il box che chiede il dolore [...] se rimangono ancora»). Erano due dal 05/10.
     */
    static final int ASK_AFTER_DAYS = 1;

    /** Da quanti giorni dal primo «mi fa male» si propone di segnarlo fra gli infortuni, se fa ancora male da 3. */
    static final int INJURY_AFTER_DAYS = 7;

    /** Da qui in su, su 10, al settimo giorno si propone l'infortunio: un fastidio da 1 o 2 non lo è. */
    static final int INJURY_FROM = 3;

    /**
     * La domanda della home: il dolore (zona e lato, per il modulo), come si legge, quando e quanto era l'ultima volta,
     * e se è il giorno dell'infortunio, con il giorno in cui è cominciato. {@code zone} è il nome della zona da solo
     * («Polpaccio»), che la home scrive nell'accento (Luca, 14/10: «solo il nome polpaccio, ginocchio e non tutta la
     * frase lo scrivi in colore accento»).
     */
    public record Ask(BodyArea area, BodyArea.Side side, String zone, String where, String lastTime, int intensity,
            boolean injuryDue, String since) {

        /** Quello che nel titolo viene dopo il nome della zona: «, lato destro», o niente per una zona senza lato. */
        public String afterZone() {
            return where.startsWith(zone) ? where.substring(zone.length()) : "";
        }

        /** Se il titolo può scrivere la zona da sola e poi il resto; altrimenti la frase intera è la zona. */
        public String zoneShown() {
            return where.startsWith(zone) ? zone : where;
        }
    }

    /** Whether the coach of the Home waits for a pain number before writing its advice (14/10). */
    @Transactional(readOnly = true)
    public boolean askDue(UUID userId, AthleteNow now) {
        return coachWaits(open(userId), now);
    }

    /**
     * {@link #askDue} over pains already read. Between midnight and 04:00 the Home does not ask yet, but the coach waits
     * all the same: advice written at night would be written again after the number of the morning.
     */
    public boolean coachWaits(List<PainReport> open, AthleteNow now) {
        return open.stream().anyMatch(pain -> due(pain, now) || lastDay(pain, now).isBefore(now.today()));
    }

    /** To ask today: the last number is not of today's day of the notices, from 04:00 to 04:00 ({@link #ASK_AFTER_DAYS}). */
    private static boolean due(PainReport pain, AthleteNow now) {
        LocalDate told = AthleteClock.dayOfEatingAt(pain.ratedAt().atZone(now.zone()));
        return !told.isAfter(AthleteClock.noticeDayOf(now).minusDays(ASK_AFTER_DAYS));
    }

    private final PainReportRepository pains;
    private final MessageSource messages;

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }
    private final WeekRearrangementService rearrangements;

    public PainFollowUp(PainReportRepository pains, MessageSource messages, WeekRearrangementService rearrangements) {
        this.pains = pains;
        this.messages = messages;
        this.rearrangements = rearrangements;
    }

    /**
     * I DOMS sulle altre discipline (lotto 3, 06/10; dal 30/11 dal check-up e dalla chat): la riga della home quando caricano
     * una seduta dei giorni in cui contano ancora che si può alleggerire, o vuoto. La proposta con le sedute la scrive la chat.
     * Dal 02/11 senza il livello e la percentuale: la causa a parole, non la regola (Luca: «segreti industriali»).
     */
    @Transactional(readOnly = true)
    public Optional<String> domsLine(UUID userId, AthleteNow now, Locale locale) {
        return domsLine(userId, now, locale, null);
    }

    /**
     * La stessa riga, con il check-up che la Home ha già letto per la carta «Sistema la settimana» (20/11, {@link
     * OnePageReads}).
     *
     * @param reads le letture di questa pagina, o null per leggere qui
     */
    @Transactional(readOnly = true)
    public Optional<String> domsLine(UUID userId, AthleteNow now, Locale locale, OnePageReads reads) {
        // Una proposta che la settimana fa da sola: da Pro in su (22/11, lotto 6). Senza la riga, nemmeno il messaggio in chat.
        if (!features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK)) {
            return Optional.empty();
        }
        return rearrangements.forDoms(userId, now.today(), java.time.Instant.now(), reads)
                .filter(week -> !week.rows().isEmpty())
                .map(week -> messages.getMessage("home.doms", new Object[] {
                        CoachOperations.dayLabel(week.sore().day(), locale),
                        PainAdaptation.soreLabel(messages, week.sore(), locale), week.rows().size()}, locale));
    }

    /**
     * I dolori aperti dell'atleta, letti una volta per la home: servono a {@link #dueFor}, alle zone di riserva e ai
     * commenti dei riquadri.
     */
    @Transactional(readOnly = true)
    public List<PainReport> open(UUID userId) {
        return pains.openFor(userId);
    }

    /**
     * Le zone dei dolori aperti, a parole e al massimo tre («polpaccio sinistro, ginocchio»), per la frase di riserva
     * della carta Oggi quando il commento del coach non c'è (Luca, 17/11: il messaggio alternativo parli anche della
     * salute dell'atleta). Dalla lista già letta per la home: nessuna lettura in più. Vuota se non c'è un dolore aperto.
     */
    public String openZones(List<PainReport> open, Locale locale) {
        return open.stream().limit(3)
                .map(pain -> PainAdaptation.label(messages, pain.area(), pain.side(), locale))
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /** Quanti dolori chiedono ancora il numero di oggi: il «di N» della carta, mentre si risponde uno dopo l'altro. */
    public long dueCount(List<PainReport> open, AthleteNow now) {
        return open.stream().filter(pain -> due(pain, now)).count();
    }

    /**
     * Il dolore da richiedere oggi fra quelli aperti ({@link #open}), o vuoto: il più vecchio fra quelli il cui ultimo
     * numero non è di oggi. Uno alla volta, perché tre carte di domande sono un modulo, e un modulo si chiude senza
     * leggerlo (confermato da Luca il 14/10, fra «tutti insieme» e «uno alla volta»): risposto uno, la home chiede il
     * prossimo.
     */
    public Optional<Ask> dueFor(List<PainReport> open, AthleteNow now, Locale locale) {
        LocalDate today = now.today();
        return open.stream()
                .filter(pain -> due(pain, now))
                .min(Comparator.comparing(PainReport::ratedAt))
                .map(pain -> new Ask(pain.area(), pain.side(),
                        CoachOperations.capitalized(messages.getMessage(pain.area().messageKey(), null, locale), locale),
                        CoachOperations.capitalized(PainAdaptation.label(messages, pain.area(), pain.side(), locale),
                                locale),
                        CoachOperations.capitalized(CoachOperations.dayLabel(lastDay(pain, now), locale), locale),
                        pain.intensity(),
                        ChronoUnit.DAYS.between(pain.startedOn(), today) >= INJURY_AFTER_DAYS
                                && pain.intensity() >= INJURY_FROM,
                        CoachOperations.dayLabel(pain.startedOn(), locale)));
    }

    /** La riga della home per le sedute aggiunte dopo un dolore: zona e lato per il modulo, e la frase. */
    public record Added(BodyArea area, BodyArea.Side side, String line) {
    }

    /**
     * Le sedute aggiunte dopo l'ultimo numero di un dolore, che si possono alleggerire (06/10, Luca: «la home propone
     * le sedute nuove»): la riga della home, o vuoto. Un dolore da 3 in su, e non nei giorni di «Come va?»: lì il
     * numero nuovo propone già tutte le sedute, anche quelle aggiunte. Uno solo, il più forte; a parità, l'ultimo
     * numero più recente.
     */
    @Transactional(readOnly = true)
    public Optional<Added> addedFor(UUID userId, List<PainReport> open, AthleteNow now, Locale locale) {
        // Come i DOMS: alleggerire da sé le sedute nuove è la settimana che si riadatta, da Pro in su (22/11, lotto 6).
        if (!features.allows(userId, PlanFeatures.Feature.ADAPTIVE_WEEK)) {
            return Optional.empty();
        }
        LocalDate today = now.today();
        List<PainReport> strong = open.stream()
                .filter(pain -> PainAdaptation.Band.of(pain.intensity()) != PainAdaptation.Band.MILD)
                .filter(pain -> lastDay(pain, now).isAfter(today.minusDays(ASK_AFTER_DAYS)))
                .toList();
        return rearrangements.addedAfter(userId, strong, today).stream()
                .max(Comparator.comparingInt((WeekRearrangementService.Added added) -> added.pain().intensity())
                        .thenComparing(added -> added.pain().ratedAt()))
                .map(added -> new Added(added.pain().area(), added.pain().side(), messages.getMessage("home.painAdded",
                        new Object[] {CoachOperations.capitalized(PainAdaptation.label(messages, added.pain().area(),
                                added.pain().side(), locale), locale), added.pain().intensity(), added.sessions()},
                        locale)));
    }

    /**
     * Un dolore aperto come lo mostra la pagina «Dolori e infortuni» (Luca, 06/10: «salvare a db i dolori nella stessa
     * sezione infortuni [...] categorizzarli come dolore lieve medio alto tenendoli separati da vero infortunio»): la
     * zona, il numero, la fascia ({@code mild}, {@code moderate}, {@code severe}: le parole e i colori della pagina), il
     * giorno d'inizio e quello dell'ultimo numero.
     */
    public record Listed(BodyArea area, BodyArea.Side side, String where, int intensity, String band,
            LocalDate startedOn, String lastTime) {

        /** L'id del suo foglio: «pain-knee-right». */
        public String sheet() {
            return "pain-" + area.name().toLowerCase(Locale.ROOT) + "-" + side.name().toLowerCase(Locale.ROOT);
        }

        /** Il valore di {@code ?dolore=} che apre il foglio senza script: «KNEE-RIGHT». */
        public String key() {
            return area.name() + "-" + side.name();
        }

        /** Da 3 in su si può segnare fra gli infortuni, come al settimo giorno della home. */
        public boolean canBecomeAnInjury() {
            return intensity >= INJURY_FROM;
        }
    }

    /** I dolori aperti, dal più forte; a parità, l'ultimo numero più recente prima. */
    @Transactional(readOnly = true)
    public List<Listed> listed(UUID userId, AthleteNow now, Locale locale) {
        return pains.openFor(userId).stream()
                .sorted(Comparator.comparingInt(PainReport::intensity).reversed()
                        .thenComparing(PainReport::ratedAt, Comparator.reverseOrder()))
                .map(pain -> new Listed(pain.area(), pain.side(),
                        CoachOperations.capitalized(PainAdaptation.label(messages, pain.area(), pain.side(), locale),
                                locale),
                        pain.intensity(), PainAdaptation.Band.of(pain.intensity()).name().toLowerCase(Locale.ROOT),
                        pain.startedOn(), CoachOperations.dayLabel(lastDay(pain, now), locale)))
                .toList();
    }

    /** Il giorno dell'ultimo numero, nel fuso dell'atleta. */
    private static LocalDate lastDay(PainReport pain, AthleteNow now) {
        return pain.ratedAt().atZone(now.zone()).toLocalDate();
    }
}
