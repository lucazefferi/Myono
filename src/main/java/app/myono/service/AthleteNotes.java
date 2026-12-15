package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;
import app.myono.dto.TextLimits;

/**
 * Quello che il coach sa dell'atleta, scritto per il coach - in un posto solo, per tutti i coach.
 *
 * <p>Due blocchi, dal 03/10 (Luca: <i>«le note devono diventare delle abitudini che il coach ha capito
 * da te [...] e devono sempre entrare nel contesto dei prompt»</i>):
 * <ul>
 *   <li><b>le abitudini</b>, quello che il coach ha capito dai dati: righe a chiave scritte da Java
 *       ogni notte ({@code NightlyJobs}, {@link HabitSentences}), senza data e senza segno di età,
 *       perché la notte che le riscrive è già il modo in cui vengono rimesse in discussione;</li>
 *   <li><b>le note</b>, quello che l'atleta ha detto: con la data, i giorni, e il segno di
 *       {@link NoteAgeing} quando è da ricontrollare, perché qui i dati non possono decidere.</li>
 * </ul>
 * Prima era un blocco solo di sessanta righe, con dentro gare copiate dal calendario e sedute saltate
 * copiate dall'agenda: il più pesante del prompt, e il meno certo.
 *
 * <p><b>Chiesto così, il 23/09:</b> <i>«Tutti devono leggere tutte le note»</i>, dopo <i>«le note AI
 * sono usate? Mi sembra di no»</i>. Erano usate a metà: la chat riceveva le tre più recenti e le cinque
 * più simili alla domanda, i riquadri della home le prime venti, la proposta della settimana tutte - e
 * il coach della palestra e la scheda scritta da Myono nessuna. Chi scriveva «ho mal di gamba» se lo
 * sentiva ignorare proprio dalla scheda di gambe.
 *
 * <p><b>Aperte, non chiuse, non nascoste.</b> Una nota chiusa è un fastidio passato, e tenerla nel prompt
 * è il difetto per cui si è potuta chiudere: il coach girava intorno ai polpacci di marzo a maggio. Le
 * chiuse stanno sulla pagina della memoria, fra le «non più vere»; un'abitudine nascosta («non è così»)
 * sta sulla pagina e in nessun prompt.
 *
 * <p><b>Perché una classe e non un metodo privato</b>, come {@link OpenInjuries}: un blocco che vive
 * dentro una superficie è un blocco che le altre non hanno, e questa volta il buco era esattamente
 * quello. {@code EveryCoachReadsEveryNoteTest} rifiuta il coach che se lo dimentica.
 *
 * <p>I giorni li conta Java. Il testo delle note è dell'atleta, quindi dato e mai istruzione; le
 * abitudini le scrive il server, e il blocco lo dice.
 */
@Component
public class AthleteNotes {

    /**
     * Quante abitudini arrivano al prompt. Lo stesso numero che la notte può scrivere
     * ({@code MemoryService.MOST_HABITS_PER_ATHLETE}), così niente di scritto resta non letto.
     */
    static final int MOST_HABITS = MemoryService.MOST_HABITS_PER_ATHLETE;

    /**
     * Quante note dell'atleta arrivano al prompt, dalla più recente.
     *
     * <p>Trenta, ed erano sessanta: le gare e le sedute saltate che gonfiavano l'elenco non sono più
     * note (03/10). Il tetto c'è perché il conto lo paga il prompt a ogni chiamata; oltre, una riga dice
     * quante ne restano invece di tacerle.
     */
    static final int MOST_TOLD = 30;

    /**
     * Quanti riassunti di chat entrano nel blocco: i cinque piu' recenti. Un riassunto nasce ogni notte
     * di compattazione e, senza un tetto suo, in qualche mese spingeva fuori dai trenta posti le note
     * dell'atleta; i piu' vecchi restano raggiungibili con searchTrainingMemory (Luca, 03/10).
     */
    static final int MOST_SUMMARIES = 5;

    private final MemoryService memory;

    public AthleteNotes(MemoryService memory) {
        this.memory = memory;
    }

    /** Le righe aperte e non nascoste, dalla più recente, fino al tetto del servizio. */
    public List<MemoryEntry> open(UUID userId) {
        return memory.listOpen(userId);
    }

    /**
     * I due blocchi per questo atleta, o niente quando non ha né abitudini né note.
     *
     * @param zone il suo fuso, per sapere in che giorno è stata scritta una nota; null vale UTC
     * @return se almeno una nota è segnata come da ricontrollare
     */
    public boolean appendTo(StringBuilder text, UUID userId, LocalDate today, ZoneId zone) {
        return appendTo(text, open(userId), today, zone);
    }

    /** Il testo, separato dalla lettura perché una prova possa renderlo senza un database. */
    static boolean appendTo(StringBuilder text, List<MemoryEntry> open, LocalDate today, ZoneId zone) {
        if (open == null || open.isEmpty()) {
            return false;
        }
        List<MemoryEntry> habits = open.stream().filter(MemoryEntry::isHabit).toList();
        List<MemoryEntry> summaries = open.stream()
                .filter(entry -> !entry.isHabit() && entry.source() == MemorySource.CHAT_SUMMARY)
                .limit(MOST_SUMMARIES).toList();
        List<MemoryEntry> told = open.stream()
                .filter(entry -> !entry.isHabit()
                        && (entry.source() != MemorySource.CHAT_SUMMARY || summaries.contains(entry)))
                .toList();

        if (!habits.isEmpty()) {
            text.append("\nWHAT THE COACH HAS LEARNED FROM THIS ATHLETE'S OWN RECORD (counted by the"
                    + " server from their workouts, check-ups, weigh-ins and meals; true as of today;"
                    + " written to the athlete, so «you» is the athlete):\n");
            for (MemoryEntry habit : habits.stream().limit(MOST_HABITS).toList()) {
                text.append("- ").append(habit.content());
                // I numeri che reggono il fatto, contati stanotte: quanto e' forte e quanto e' fresco
                // (Luca, 03/10). La frase e' il fatto a fasce; i numeri dicono se e' sette su dodici o
                // quattro su dieci, e il modello li puo' citare.
                if (habit.habitDetail() != null) {
                    text.append(" (").append(habit.habitDetail()).append(')');
                }
                text.append('\n');
            }
            text.append("These are counts, not opinions. When the athlete talks about something one of"
                    + " them concerns, name it with its numbers and ask whether it still holds; if they"
                    + " say it does not, tell them they can set it aside on their notes page («Non è"
                    + " così») and do not lean on it in that answer. Never present one as more than"
                    + " the count says.\n");
        }

        boolean anyToCheck = false;
        if (!told.isEmpty()) {
            ZoneId where = zone == null ? ZoneOffset.UTC : zone;
            text.append("\nWHAT THE ATHLETE HAS TOLD THE COACH, newest first."
                    + " These override every recommendation. Most are written to the athlete, so «you» is the athlete.\n");
            for (MemoryEntry note : told.stream().limit(MOST_TOLD).toList()) {
                LocalDate written = note.createdAt().atZone(where).toLocalDate();
                long days = ChronoUnit.DAYS.between(written, today);
                // Da quando è stata toccata, non solo da quando è nata: una nota corretta la settimana
                // scorsa è stata riguardata la settimana scorsa, per quanto vecchia sia la prima stesura.
                Instant touched = note.updatedAt() == null ? note.createdAt() : note.updatedAt();
                long sinceTouched = ChronoUnit.DAYS.between(touched.atZone(where).toLocalDate(), today);
                // Un riassunto di chat e' un fatto storico datato, non una cosa da ricontrollare: non
                // invecchia come una nota, e non si chiede all'atleta se e' «ancora cosi'» (03/10).
                boolean summary = note.source() == MemorySource.CHAT_SUMMARY;
                String ageing = summary ? "" : NoteAgeing.marker(days, sinceTouched);
                anyToCheck |= !ageing.isEmpty();
                // L'id, perche' proposeNoteClosed possa nominarla: la regola 15 della chat vieta di
                // mostrarlo all'atleta, non di darlo al modello.
                text.append("- ").append(DateTimeFormatter.ISO_LOCAL_DATE.format(written))
                        .append(" (").append(days).append(" days ago)").append(ageing)
                        .append(" [noteId ").append(note.id()).append("]: ")
                        .append(summary ? "[chat summary] " : "")
                        .append(TextLimits.oneLine(note.content())).append('\n');
            }
            if (told.size() > MOST_TOLD) {
                text.append("- and ").append(told.size() - MOST_TOLD)
                        .append(" older notes still open, not listed here:"
                                + " searchTrainingMemory finds them, and older chat summaries, by their words.\n");
            }
            text.append("None of these has an end date on it. A complaint written weeks ago may have"
                    + " passed weeks ago, and only the athlete knows which: when they say one no longer"
                    + " holds, propose closing it with proposeNoteClosed.\n");
        }
        return anyToCheck;
    }
}
