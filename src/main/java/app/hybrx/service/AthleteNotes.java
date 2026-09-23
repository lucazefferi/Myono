package app.hybrx.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.hybrx.dto.MemoryEntry;

/**
 * Le note aperte dell'atleta, scritte per il coach - in un posto solo, per tutti i coach.
 *
 * <p><b>Chiesto così:</b> <i>«Tutti devono leggere tutte le note»</i>, dopo <i>«le note AI sono
 * usate? Mi sembra di no»</i>. Erano usate a metà: la chat riceveva le tre più recenti e le cinque
 * più simili alla domanda, i riquadri della home le prime venti, la proposta della settimana tutte - e
 * il coach della palestra e la scheda scritta da Hybrx nessuna. Chi scriveva «ho mal di gamba» se lo
 * sentiva ignorare proprio dalla scheda di gambe.
 *
 * <p><b>Aperte, non chiuse.</b> Una nota chiusa è un fastidio passato, e tenerla nel prompt è il
 * difetto per cui si è potuta chiudere: il coach girava intorno ai polpacci di marzo a maggio. Le
 * chiuse restano cercabili con {@code searchTrainingMemory}, dove servono per ricordare, non per
 * decidere.
 *
 * <p><b>Perché una classe e non un metodo privato</b>, come {@link OpenInjuries}: un blocco che vive
 * dentro una superficie è un blocco che le altre non hanno, e questa volta il buco era esattamente
 * quello. {@code EveryCoachReadsEveryNoteTest} rifiuta il coach che se lo dimentica.
 *
 * <p>I giorni li conta Java: la data e quanti giorni fa, con il segno di {@link NoteAgeing} quando è
 * da ricontrollare. Il testo è dell'atleta, quindi dato e mai istruzione.
 */
@Component
public class AthleteNotes {

    /**
     * Quante note aperte arrivano al prompt, dalla più recente.
     *
     * <p>«Tutte» nei fatti: un atleta ne ha qualche decina al massimo. Il tetto c'è perché il conto lo
     * paga il prompt a ogni chiamata, e una lista che cresce senza limite è una bolletta che cresce
     * senza limite; oltre, una riga dice quante ne restano invece di tacerle.
     */
    static final int MOST = 60;

    private final MemoryService memory;

    public AthleteNotes(MemoryService memory) {
        this.memory = memory;
    }

    /** Le note aperte, dalla più recente, fino al tetto. */
    public List<MemoryEntry> open(UUID userId) {
        return memory.listOpen(userId);
    }

    /**
     * Il blocco per questo atleta, o niente quando non ha note aperte.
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
        ZoneId where = zone == null ? ZoneOffset.UTC : zone;
        text.append("\nWHAT THE ATHLETE HAS TOLD THE COACH, newest first."
                + " These override every recommendation.\n");
        boolean anyToCheck = false;
        for (MemoryEntry note : open.stream().limit(MOST).toList()) {
            LocalDate written = note.createdAt().atZone(where).toLocalDate();
            long days = ChronoUnit.DAYS.between(written, today);
            // Da quando è stata toccata, non solo da quando è nata: una nota corretta la settimana
            // scorsa è stata riguardata la settimana scorsa, per quanto vecchia sia la prima stesura.
            Instant touched = note.updatedAt() == null ? note.createdAt() : note.updatedAt();
            long sinceTouched = ChronoUnit.DAYS.between(touched.atZone(where).toLocalDate(), today);
            String ageing = NoteAgeing.marker(days, sinceTouched);
            anyToCheck |= !ageing.isEmpty();
            text.append("- ").append(DateTimeFormatter.ISO_LOCAL_DATE.format(written))
                    .append(" (").append(days).append(" days ago)").append(ageing).append(": ")
                    .append(note.content()).append('\n');
        }
        if (open.size() > MOST) {
            text.append("- and ").append(open.size() - MOST)
                    .append(" older notes still open, not listed here.\n");
        }
        text.append("None of these has an end date on it. A complaint written weeks ago may have"
                + " passed weeks ago, and only the athlete knows which.\n");
        return anyToCheck;
    }
}
