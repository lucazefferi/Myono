package app.hybrx.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.repository.ChatSeenRepository;

/**
 * <b>Quello che il coach ha scritto e l'atleta non ha ancora visto</b> (05/11, Luca: «Quando ci sono nuovi messaggi dal coach
 * deve apparire un pallino color dettaglio sul fumetto, che ogni 10 sec fa qualche rimbalzo per attirare attenzione utente»,
 * «qua deve esserci scritto "NUOVO"», e «I pallini per tutti i messaggi anche Java»). Ogni messaggio del coach conta - le
 * risposte, le frasi fisse dei bottoni, quelli che scrive da solo ({@link CoachNudges}) - finché l'atleta non apre la chat;
 * aprirla segna l'ora (V207). Il pallino lo disegna la barra di ogni pagina ({@code CoachUnreadAdvice}), «Nuovo» la chat.
 */
@Service
public class CoachUnread {

    private final ChatSeenRepository seen;

    public CoachUnread(ChatSeenRepository seen) {
        this.seen = seen;
    }

    /** Se il coach ha scritto dopo l'ultima apertura della chat. */
    @Transactional(readOnly = true)
    public boolean any(UUID userId) {
        return userId != null && seen.unread(userId);
    }

    /** Fin dove la chat è vista, senza segnarla (la chat preparata in sottofondo, 06/11). */
    @Transactional(readOnly = true)
    public Optional<Instant> seenUntil(UUID userId) {
        return userId == null ? Optional.empty() : seen.seenUntil(userId);
    }

    /**
     * L'atleta apre la chat: da adesso è tutto visto. Restituisce l'ora fino a cui era visto prima, per i «Nuovo» di questa
     * apertura; vuoto senza una conversazione.
     */
    @Transactional
    public Optional<Instant> seeNow(UUID userId) {
        return userId == null ? Optional.empty() : seen.seeNow(userId, Instant.now());
    }
}
