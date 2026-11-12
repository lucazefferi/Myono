package app.myono.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Stores the original {@code .FIT} files on disk.
 *
 * <p>Two properties matter here, both from spec §7.7:
 *
 * <ul>
 *   <li><b>No path ever comes from user input.</b> The directory is the athlete's id and the
 *       filename is a fresh UUID. An uploaded name like {@code ../../etc/passwd} is only ever
 *       stored as a display label, never used to locate a file — path traversal is not defended
 *       against, it is structurally impossible.
 *   <li><b>Files live outside the web root</b> and are readable only by the application user.
 * </ul>
 *
 * <p>The originals are <em>not</em> kept: a file lives here only while its import job runs and is
 * deleted when the job ends ({@code FitImportService.forgetTheFile}), because nothing reads it again
 * and it carries the GPS track (decided 23/09, {@code OPERAZIONI.md} §6.2).
 */
@Component
public class FitFileStorage {

    private final Path storageRoot;

    public FitFileStorage(@Value("${app.storage.path}") String storagePath) {
        this.storageRoot = Path.of(storagePath).toAbsolutePath().normalize();
    }

    /**
     * Writes the file and returns its location relative to the storage root.
     *
     * @param userId owner, used as the directory name
     * @return a relative path such as {@code <userId>/<uuid>.fit}, safe to store in the database
     */
    public String store(UUID userId, UUID fileId, byte[] content) {
        Path userDirectory = storageRoot.resolve(userId.toString());
        try {
            Files.createDirectories(userDirectory);
            Path target = userDirectory.resolve(fileId + ".fit");
            Files.write(target, content);
            restrictPermissions(target);
            return storageRoot.relativize(target).toString();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store uploaded file for user " + userId, e);
        }
    }

    /**
     * Resolves a stored path back to an absolute one.
     *
     * @param relativePath a value previously returned by {@link #store}, read from the database
     * @throws IllegalArgumentException if the path escapes the storage root — this should be
     *     unreachable, and is checked precisely because a bug or tampered row must not turn into
     *     arbitrary file access
     */
    public Path resolve(String relativePath) {
        Path resolved = storageRoot.resolve(relativePath).normalize();
        if (!resolved.startsWith(storageRoot)) {
            throw new IllegalArgumentException("Stored path escapes the storage root: " + relativePath);
        }
        return resolved;
    }

    /** Removes a stored file, tolerating one that is already gone. */
    public void delete(String relativePath) {
        try {
            Files.deleteIfExists(resolve(relativePath));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete stored file " + relativePath, e);
        }
    }

    /** The directory holding one athlete's files. May not exist if they never uploaded. */
    public Path directoryFor(UUID userId) {
        return storageRoot.resolve(userId.toString());
    }

    /**
     * Removes every file belonging to one athlete, used when an account is deleted (RF-12).
     *
     * <p>The database cascades take care of the rows; the filesystem has no foreign keys, so this
     * is the step that stops health data outliving the account it belonged to.
     */
    public void deleteAllFor(UUID userId) {
        Path directory = directoryFor(userId);
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (var entries = Files.walk(directory)) {
            // Deepest first, because a directory cannot be removed while it still holds files.
            entries.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new UncheckedIOException("Cannot delete " + path, e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot clear storage for user " + userId, e);
        }
    }

    /** SHA-256 of the contents: the deduplication key, and the reason re-uploads are harmless. */
    public String sha256(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }

    /** Owner-only access, so other local accounts cannot read athletes' training files. */
    private void restrictPermissions(Path file) throws IOException {
        try {
            Files.setPosixFilePermissions(
                    file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException e) {
            // Non-POSIX filesystem (a developer on Windows): the production container is Linux,
            // where this always applies.
        }
    }
}
