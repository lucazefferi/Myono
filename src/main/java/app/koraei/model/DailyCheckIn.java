package app.koraei.model;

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
    @EmbeddedId private Key key;
    @Column(name = "sleep_quality", nullable = false) private short sleepQuality;
    @Column(name = "fatigue_level", nullable = false) private short fatigueLevel;
    @Column(name = "soreness_level", nullable = false) private short sorenessLevel;
    @Column(name = "stress_level", nullable = false) private short stressLevel;
    @Column(name = "motivation_level", nullable = false) private short motivationLevel;
    @Column(name = "soreness_areas_mask", nullable = false) private int sorenessAreasMask;
    @Column(name = "feedback") private String feedback;
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false) private Instant updatedAt;

    protected DailyCheckIn() { }
    public DailyCheckIn(UUID userId, LocalDate day, int sleepQuality, int fatigueLevel,
            int sorenessLevel, int stressLevel, int motivationLevel, int sorenessAreasMask) {
        this(userId, day, sleepQuality, fatigueLevel, sorenessLevel, stressLevel, motivationLevel, sorenessAreasMask, null);
    }
    public DailyCheckIn(UUID userId, LocalDate day, int sleepQuality, int fatigueLevel,
            int sorenessLevel, int stressLevel, int motivationLevel, int sorenessAreasMask,
            String feedback) {
        this.key = new Key(userId, day);
        this.sleepQuality = level(sleepQuality);
        this.fatigueLevel = level(fatigueLevel);
        this.sorenessLevel = level(sorenessLevel);
        this.stressLevel = level(stressLevel);
        this.motivationLevel = level(motivationLevel);
        if (sorenessAreasMask < 0 || (sorenessAreasMask & ~SorenessArea.KNOWN_MASK) != 0) throw new IllegalArgumentException("Unknown soreness-area mask");
        this.sorenessAreasMask = sorenessAreasMask;
        this.feedback = cleanFeedback(feedback);
    }
    private static short level(int value) {
        if (value < 1 || value > 5) throw new IllegalArgumentException("Check-up levels must be between 1 and 5");
        return (short) value;
    }
    private static String cleanFeedback(String value) { if (value == null) return null; String cleaned = value.strip(); return cleaned.isEmpty() ? null : cleaned; }
    public UUID getUserId() { return key.userId(); }
    public LocalDate getCheckInDate() { return key.checkInDate(); }
    public int getSleepQuality() { return sleepQuality; }
    public int getFatigueLevel() { return fatigueLevel; }
    public int getSorenessLevel() { return sorenessLevel; }
    public int getStressLevel() { return stressLevel; }
    public int getMotivationLevel() { return motivationLevel; }
    public int getSorenessAreasMask() { return sorenessAreasMask; }
    public String getFeedback() { return feedback; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    @Embeddable public static class Key implements Serializable {
        @Column(name = "user_id", nullable = false, updatable = false) private UUID userId;
        @Column(name = "check_in_date", nullable = false, updatable = false) private LocalDate checkInDate;
        protected Key() { }
        Key(UUID userId, LocalDate checkInDate) { this.userId = userId; this.checkInDate = checkInDate; }
        UUID userId() { return userId; }
        LocalDate checkInDate() { return checkInDate; }
        @Override public boolean equals(Object other) { return other instanceof Key key && Objects.equals(userId, key.userId) && Objects.equals(checkInDate, key.checkInDate); }
        @Override public int hashCode() { return Objects.hash(userId, checkInDate); }
    }
}
