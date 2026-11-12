package app.myono.model;

import app.myono.dto.TextLimits;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One athlete's subjective state for one athlete-local waking day. */
@Entity
@Table(name = "daily_check_ins")
public class DailyCheckIn {

    public static final int MAX_FEEDBACK_LENGTH = TextLimits.CHECKIN_FEEDBACK;

    @EmbeddedId
    private Key key;

    @Column(name = "sleep_quality", nullable = false)
    private short sleepQuality;

    @Column(name = "fatigue_level", nullable = false)
    private short fatigueLevel;

    @Column(name = "soreness_level", nullable = false)
    private short sorenessLevel;

    @Column(name = "stress_level", nullable = false)
    private short stressLevel;

    @Column(name = "motivation_level", nullable = false)
    private short motivationLevel;

    @Column(name = "soreness_areas_mask", nullable = false)
    private int sorenessAreasMask;

    @Column(name = "feedback", length = MAX_FEEDBACK_LENGTH)
    private String feedback;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    protected DailyCheckIn() {
    }

    /**
     * Una riga costruita a mano, per le prove.
     *
     * <p>In produzione la riga la scrive l'upsert di {@code DailyCheckInRepository} e Hibernate usa
     * il costruttore vuoto. Qui c'erano un secondo costruttore e una seconda copia delle regole sui
     * livelli e sulla nota, che non giravano mai: le regole stanno una volta sola, in
     * {@code DailyCheckInService} (scan, giro 3).
     */
    public DailyCheckIn(UUID userId, LocalDate day, int sleepQuality, int fatigueLevel,
            int sorenessLevel, int stressLevel, int motivationLevel, int sorenessAreasMask) {
        this.key = new Key(userId, day);
        this.sleepQuality = (short) sleepQuality;
        this.fatigueLevel = (short) fatigueLevel;
        this.sorenessLevel = (short) sorenessLevel;
        this.stressLevel = (short) stressLevel;
        this.motivationLevel = (short) motivationLevel;
        this.sorenessAreasMask = sorenessAreasMask;
    }

    public LocalDate getCheckInDate() {
        return key.checkInDate();
    }

    public int getSleepQuality() {
        return sleepQuality;
    }

    public int getFatigueLevel() {
        return fatigueLevel;
    }

    public int getSorenessLevel() {
        return sorenessLevel;
    }

    public int getStressLevel() {
        return stressLevel;
    }

    public int getMotivationLevel() {
        return motivationLevel;
    }

    public int getSorenessAreasMask() {
        return sorenessAreasMask;
    }

    public String getFeedback() {
        return feedback;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "user_id", nullable = false, updatable = false)
        private UUID userId;

        @Column(name = "check_in_date", nullable = false, updatable = false)
        private LocalDate checkInDate;

        protected Key() {
        }

        Key(UUID userId, LocalDate checkInDate) {
            this.userId = userId;
            this.checkInDate = checkInDate;
        }

        LocalDate checkInDate() {
            return checkInDate;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(userId, key.userId)
                    && Objects.equals(checkInDate, key.checkInDate);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, checkInDate);
        }
    }
}
