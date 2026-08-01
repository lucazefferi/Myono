package app.koraei.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.dto.ProfilePhoto;

/**
 * The one table holding profile pictures.
 *
 * <p>Every method is keyed by the user id, which is also the primary key — there is no query here
 * that could return somebody else's picture, because there is no other way to ask for one.
 *
 * <p>JdbcTemplate rather than an entity: the row is a blob and a timestamp, it is fetched only when
 * the image is being served, and making it an entity would invite it into some other query's join.
 */
@Repository
public class ProfilePhotoRepository {

    private final JdbcTemplate jdbc;

    public ProfilePhotoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Stores the picture, replacing any previous one.
     *
     * <p>An upsert rather than delete-then-insert: one statement, no window in which the athlete has
     * no picture, and the primary key is what makes it possible.
     */
    public void replace(UUID userId, String contentType, byte[] bytes) {
        jdbc.update("""
                INSERT INTO user_photos (user_id, content_type, bytes, updated_at)
                VALUES (?, ?, ?, now())
                ON CONFLICT (user_id) DO UPDATE
                    SET content_type = EXCLUDED.content_type,
                        bytes = EXCLUDED.bytes,
                        updated_at = now()
                """, userId, contentType, bytes);
    }

    public Optional<ProfilePhoto> find(UUID userId) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    SELECT content_type, bytes, updated_at FROM user_photos WHERE user_id = ?
                    """, ProfilePhotoRepository::map, userId));
        } catch (EmptyResultDataAccessException noPhoto) {
            return Optional.empty();
        }
    }

    /**
     * Whether there is one, without loading it.
     *
     * <p>The layout asks this on every page to decide between the picture and the initial, and
     * fetching fifteen kilobytes to answer a yes-or-no question would be the wrong way round.
     */
    public boolean exists(UUID userId) {
        Boolean present = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM user_photos WHERE user_id = ?)", Boolean.class, userId);
        return Boolean.TRUE.equals(present);
    }

    /** @return whether there was one to delete */
    public boolean delete(UUID userId) {
        return jdbc.update("DELETE FROM user_photos WHERE user_id = ?", userId) > 0;
    }

    private static ProfilePhoto map(ResultSet rs, int rowNum) throws SQLException {
        return new ProfilePhoto(rs.getString("content_type"), rs.getBytes("bytes"),
                rs.getTimestamp("updated_at").toInstant());
    }
}
