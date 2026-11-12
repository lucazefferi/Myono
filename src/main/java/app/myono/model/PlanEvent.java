package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Una data che un piano prepara: la risposta «collegali» fra un piano e un evento (V128).
 *
 * <p>Una riga per legame e non una colonna sul piano: un piano prepara anche piu' date - la mezza come
 * tappa verso la maratona - e la stessa data puo' stare in piu' piani. L'atleta e' sulla riga anche se
 * lo dicono gia' le due cose che lega, perche' ogni lettura qui lo nomina nella query, come ovunque.
 */
@Entity
@Table(name = "plan_events")
@IdClass(PlanEvent.Key.class)
public class PlanEvent {

    @Id
    @Column(name = "cycle_id", nullable = false, updatable = false)
    private UUID cycleId;

    @Id
    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PlanEvent() {
        // JPA.
    }

    public PlanEvent(UUID userId, UUID cycleId, UUID eventId) {
        this.userId = userId;
        this.cycleId = cycleId;
        this.eventId = eventId;
        this.createdAt = Instant.now();
    }

    public UUID getCycleId() {
        return cycleId;
    }

    public UUID getEventId() {
        return eventId;
    }

    /** La chiave composta: il piano e la data. */
    public static class Key implements Serializable {

        private UUID cycleId;
        private UUID eventId;

        public Key() {
            // JPA.
        }

        public Key(UUID cycleId, UUID eventId) {
            this.cycleId = cycleId;
            this.eventId = eventId;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && Objects.equals(cycleId, key.cycleId)
                    && Objects.equals(eventId, key.eventId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(cycleId, eventId);
        }
    }
}
