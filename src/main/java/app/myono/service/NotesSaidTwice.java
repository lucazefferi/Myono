package app.myono.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Di notte, una volta per atleta: le note già superate da altre, riunite ({@link MemoryService#tidyOnce}).
 *
 * <p>Luca, 07/11: <i>«tiene a memoria delle note vecchissime e superate da altre note o da messaggi miei»</i>, e poi
 * <i>«le note chiuderle di notte e ogni volta che un'azione dell'utente le smentisce»</i>. Da quel giorno una nota nuova
 * prende da sé il posto delle vecchie sullo stesso argomento, anche di quelle che l'atleta aveva chiesto di ricordare
 * ({@link NoteMerger}); i gesti che dicono un dolore passato chiudono le sue note ({@link NotesAPainCloses}). Restavano le
 * note già superate prima, e questo passo le riunisce, poi segna l'atleta ({@code users.notes_tidied_at}, V219) e non lo
 * riguarda più. Gli account nati dopo la V219 sono segnati alla nascita: le loro note si riuniscono già quando le scrivono.
 *
 * <p>Una classe sua e non un metodo in più di {@link NightlyJobs}: fa un lavoro solo, per un tempo limitato, e il giorno
 * che non resta nessuno da riunire si toglie senza toccare il resto della notte, come il 23/10 (DECISIONI 2026-10-23
 * (13)). Dieci minuti dopo il riassunto della chat, perché le note che quello scrive stanotte sono già riunite da sé. Al
 * più {@value #MOST_PER_NIGHT} atleti per notte, sulla corsia della notte del budget: chi resta aspetta la notte dopo, e
 * non costa niente a nessuno. Un no del budget ferma la notte di quell'atleta e non lo segna a metà
 * ({@link NoteMerger.Lane#TIDY}); gli altri continuano (08/12).
 */
@Component
public class NotesSaidTwice {

    private static final Logger log = LoggerFactory.getLogger(NotesSaidTwice.class);

    /** Gli atleti riuniti in una notte. */
    static final int MOST_PER_NIGHT = 40;

    private final MemoryService memory;
    private final NoteMerger merger;
    private final CoachClient coach;

    public NotesSaidTwice(MemoryService memory, NoteMerger merger, CoachClient coach) {
        this.memory = memory;
        this.merger = merger;
        this.coach = coach;
    }

    @Scheduled(cron = "${app.ai.notes-tidy-cron:0 40 3 * * *}", zone = "Europe/Rome")
    public void tidy() {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("Skipping the notes said twice: no AI provider configured");
            return;
        }
        List<UUID> athletes = memory.athletesWithNotesToTidy(MOST_PER_NIGHT);
        int written = 0;
        for (UUID athlete : athletes) {
            try {
                written += memory.tidyOnce(athlete, merger.with(client, athlete, NoteMerger.Lane.TIDY));
            } catch (NoteMerger.Refused e) {
                // Il budget ha detto no: quello che è riunito resta, l'atleta non si segna e la notte dopo riprende. Gli
                // altri no (08/12): il no è quasi sempre il tetto della notte di questo atleta (AiBudgetGuard.
                // SERVICE_KEPT_FOR_THE_DAY), e fermare tutti per uno lasciava le note degli altri ad aspettare. Quando è la
                // piattaforma, gli altri ricevono un no ciascuno, senza chiamare il modello.
                log.info("Notes said twice stopped for user {} tonight: {}", athlete, e.getMessage());
            } catch (RuntimeException e) {
                // Non segnato: la notte dopo ci riprova.
                log.warn("Could not tidy the notes of user {}: {}", athlete, e.toString());
            }
        }
        if (!athletes.isEmpty()) {
            log.info("Notes said twice: {} athlete(s) tidied, {} merged note(s) written", athletes.size(), written);
        }
    }
}
