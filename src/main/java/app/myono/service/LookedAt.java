package app.myono.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.myono.dto.ActivitySummary;
import app.myono.model.SupportedLanguage;

/**
 * Cosa ha guardato una risposta della chat, detto all'atleta da Java sotto la risposta.
 *
 * <p>Luca, 04/10, con la chat che a «FC medio?» rispondeva «non ho accesso ai dati specifici sulla
 * frequenza cardiaca media delle tue ultime sessioni» un minuto dopo aver elencato la corsa del 15/07 con
 * 165 bpm: <i>«Quando Myono risponde a qualcosa dove lo user non specifica il periodo, ci deve essere
 * scritto sempre in che periodo il bot ha guardato in modo automatico, se non ci sono dati deve chiedere a
 * quale periodo lo user vuole guardare»</i> - <i>«una cosa del tipo (risposta generata guardando il
 * riassunto degli ultimi 6 mesi e le ultime x sedute in modo approfondito)»</i>.
 *
 * <p>La frase la scrive il server e non il modello. Quello che il modello aveva davanti lo sa Java: il
 * riassunto dei sei mesi ({@link SixMonths}), le ultime sedute una per una
 * ({@link CoachPrompt#recentTraining}) e i giorni che uno strumento ha letto ({@link CoachTools#READ_KEY}).
 * Una frase chiesta al modello è una frase che a volte manca, e che a volte dice un periodo che non ha
 * guardato.
 */
@Component
public class LookedAt {

    /**
     * I giorni che uno strumento ha letto interi, nel fuso dell'atleta.
     *
     * @param from il primo giorno, o null per «dal primo allenamento registrato»
     * @param to   l'ultimo giorno
     */
    public record Days(LocalDate from, LocalDate to) {
    }

    /**
     * Quanti periodi letti dagli strumenti la frase nomina al più: tre, poi basta. Il modello può chiamare
     * uno strumento più volte in una risposta, e una frase con sei intervalli di date non la legge nessuno.
     */
    static final int MOST_PERIODS = 3;

    /** I mesi del riassunto, dalla stessa costante che gli dà i giorni. */
    static final int SUMMARY_MONTHS = LongMemory.DAYS / 30;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter DAY_AND_YEAR = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    private final MessageSource messages;

    public LookedAt(MessageSource messages) {
        this.messages = messages;
    }

    /**
     * La riga sotto la risposta: «Risposta generata guardando il riassunto degli ultimi 6 mesi e, nel
     * dettaglio, le ultime 5 sedute (dal 28/09 al 03/10).», con i giorni che gli strumenti hanno letto
     * quando ce ne sono.
     *
     * @param lastSessions le ultime sedute che il prompt elenca una per una, dalla più nuova
     * @param read         i giorni letti dagli strumenti in questa risposta, nell'ordine in cui li hanno letti
     */
    public String caption(List<ActivitySummary> lastSessions, List<Days> read, ZoneId zone, LocalDate today,
            SupportedLanguage language) {
        Locale locale = language.toLocale();
        if (lastSessions == null || lastSessions.isEmpty()) {
            return messages.getMessage("chat.lookedAt.nothing", null, locale);
        }
        return messages.getMessage("chat.lookedAt.caption",
                new Object[] {what(lastSessions, read, zone, today, locale)}, locale);
    }

    /**
     * La risposta che il server scrive al posto di una che dice di non avere i dati
     * ({@link CoachTopicPolicy#claimsNoData}): cosa ha guardato, che lì non c'è, e se l'atleta vuole che
     * guardi più indietro. Luca, 04/10: <i>«se l'utente non specifica una data e tu non hai dei dati nel
     * contesto, devi chiedere all'utente se vuole espandere la ricerca in un contesto più indietro e poi
     * dovresti utilizzare il tool di ricerca»</i>. Al «sì» il coach legge con {@code getWorkoutsBetween}
     * (la regola è nel prompt); fino al 04/10 pomeriggio chiedeva «per quale periodo?».
     *
     * <p>Senza allenamenti null: «non ho dati sui tuoi allenamenti» è vero, non c'è niente più indietro da guardare,
     * e la risposta resta quella del modello, che dice il resto che sa. Fino al 05/10 qui c'era «collega un servizio o
     * carica un file .FIT» al posto di tutta la risposta, profilo compreso (Luca: <i>«doveva rispondere con i dati
     * che sapeva, ovvero profilo»</i>).
     *
     * @return la frase al posto della risposta, o null quando la risposta resta
     */
    public String askToLookFurther(List<ActivitySummary> lastSessions, List<Days> read, ZoneId zone,
            LocalDate today, SupportedLanguage language) {
        Locale locale = language.toLocale();
        if (lastSessions == null || lastSessions.isEmpty()) {
            return null;
        }
        return messages.getMessage("chat.lookedAt.askToLookFurther",
                new Object[] {what(lastSessions, read, zone, today, locale)}, locale);
    }

    /**
     * Il complemento delle due frasi: il riassunto, le ultime sedute con i loro giorni, e i periodi letti.
     *
     * <p><b>Un periodo letto oltre i sei mesi prende il posto del riassunto, in testa</b> (Luca, 10/10: <i>«di base deve
     * essere 6 mesi [...], ma se faccio una ricerca dicendo che voglio un periodo più lungo poi nel commento deve esserci
     * scritto [...] gli ultimi x mesi o periodo compreso tra»</i>). Prima la frase diceva sempre «il riassunto degli
     * ultimi 6 mesi», e i dodici mesi chiesti finivano in coda come «gli allenamenti dal 10/10/2025 al 10/10».
     */
    private String what(List<ActivitySummary> lastSessions, List<Days> read, ZoneId zone, LocalDate today,
            Locale locale) {
        String summary = messages.getMessage("chat.lookedAt.summary", new Object[] {SUMMARY_MONTHS}, locale);
        LocalDate newest = lastSessions.get(0).startTime().atZone(zone).toLocalDate();
        LocalDate oldest = lastSessions.get(lastSessions.size() - 1).startTime().atZone(zone).toLocalDate();
        String sessions = messages.getMessage("chat.lookedAt.sessions",
                new Object[] {lastSessions.size(), days(new Days(oldest, newest), today, locale)}, locale);
        List<Days> periods = read == null ? List.of() : read.stream().distinct().limit(MOST_PERIODS).toList();
        if (periods.isEmpty()) {
            return messages.getMessage("chat.lookedAt.recent", new Object[] {summary, sessions}, locale);
        }
        LocalDate summaryStarts = today.minusDays(LongMemory.DAYS);
        if (periods.stream().anyMatch(period -> period.from() == null || period.from().isBefore(summaryStarts))) {
            String longer = messages.getMessage("chat.lookedAt.read", new Object[] {periods.stream()
                    .map(period -> longPeriod(period, today, locale))
                    .collect(Collectors.joining(", "))}, locale);
            return messages.getMessage("chat.lookedAt.recent", new Object[] {longer, sessions}, locale);
        }
        String workouts = messages.getMessage("chat.lookedAt.read", new Object[] {periods.stream()
                .map(period -> days(period, today, locale))
                .collect(Collectors.joining(", "))}, locale);
        return messages.getMessage("chat.lookedAt.recentAndRead", new Object[] {summary, sessions, workouts}, locale);
    }

    /**
     * Un periodo che arriva a oggi e comincia un numero intero di mesi prima, a tre giorni di tolleranza, è «degli ultimi
     * 12 mesi (dal 10/10/2025 al 10/10/2026)»; gli altri le loro date.
     */
    private String longPeriod(Days period, LocalDate today, Locale locale) {
        if (period.from() != null && !period.to().isBefore(today.minusDays(1))) {
            long months = Math.round(ChronoUnit.DAYS.between(period.from(), period.to()) / 30.44);
            if (months >= 1 && Math.abs(ChronoUnit.DAYS.between(period.to().minusMonths(months), period.from())) <= 3) {
                return messages.getMessage("chat.lookedAt.lastMonths",
                        new Object[] {months, days(period, today, locale)}, locale);
            }
        }
        return days(period, today, locale);
    }

    /**
     * «dal 28/09 al 03/10», «del 15/07», «dal primo registrato al 03/10»; l'anno solo quando non è questo, e su tutte e due
     * le date quando il periodo è a cavallo di due anni («dal 10/10/2025 al 10/10/2026», non «al 10/10»).
     */
    private String days(Days period, LocalDate today, Locale locale) {
        String to = day(period.to(), today);
        if (period.from() == null) {
            return messages.getMessage("chat.lookedAt.fromTheFirst", new Object[] {to}, locale);
        }
        if (period.from().equals(period.to())) {
            return messages.getMessage("chat.lookedAt.day", new Object[] {to}, locale);
        }
        if (period.from().getYear() != period.to().getYear()) {
            return messages.getMessage("chat.lookedAt.days",
                    new Object[] {DAY_AND_YEAR.format(period.from()), DAY_AND_YEAR.format(period.to())}, locale);
        }
        return messages.getMessage("chat.lookedAt.days", new Object[] {day(period.from(), today), to}, locale);
    }

    private static String day(LocalDate date, LocalDate today) {
        return (date.getYear() == today.getYear() ? DAY : DAY_AND_YEAR).format(date);
    }
}
