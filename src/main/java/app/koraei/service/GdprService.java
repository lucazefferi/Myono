package app.koraei.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.ActivityFilter;
import app.koraei.dto.AthleteProfile;
import app.koraei.exception.NotFoundException;
import app.koraei.repository.ActivityQueryRepository;
import app.koraei.repository.ChatRepository;

/**
 * Data export and account deletion (RF-12, spec §7.12).
 *
 * <p>These are legal obligations under GDPR — the data here is health data, a special category
 * under Article 9 — but they are also the honest reading of "the athlete owns their data", which
 * is the premise the whole product rests on.
 *
 * <p>Both operations require the athlete to be signed in, and deletion additionally requires their
 * password: a borrowed unlocked laptop should not be enough to erase someone's training history.
 */
@Service
public class GdprService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserService users;
    private final ActivityQueryRepository activities;
    private final ChatRepository conversations;
    private final MemoryService memory;
    private final FitFileStorage storage;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper json;

    public GdprService(
            UserService users,
            ActivityQueryRepository activities,
            ChatRepository conversations,
            MemoryService memory,
            FitFileStorage storage,
            PasswordEncoder passwordEncoder,
            ObjectMapper json) {
        this.users = users;
        this.activities = activities;
        this.conversations = conversations;
        this.memory = memory;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.json = json;
    }

    /**
     * Writes everything held about an athlete into a ZIP.
     *
     * <p>Streamed straight to the response rather than written to disk first. The spec described a
     * background job producing a file, but that design needs the file kept somewhere, guarded,
     * and later deleted — a copy of someone's health data sitting on a volume waiting to be
     * forgotten about. At MVP volumes (a few hundred activities) building it in the request takes
     * well under a second, and nothing is left behind.
     *
     * @param output the response stream; closed by the caller
     */
    @Transactional(readOnly = true)
    public void exportTo(UUID userId, OutputStream output) throws IOException {
        AthleteProfile profile = users.getProfile(userId);

        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            writeJson(zip, "profile.json", profile);
            writeJson(zip, "activities.json",
                    activities.findPage(userId, ActivityFilter.none(), 10_000, 0));
            writeJson(zip, "coach-memory.json", memory.listAll(userId));
            writeJson(zip, "conversations.json",
                    conversations.findByUserIdOrderByCreatedAtDesc(userId,
                            org.springframework.data.domain.PageRequest.of(0, 1_000)));

            // The original files are included because they are the athlete's own data, and because
            // they let them rebuild their history elsewhere - the point of portability.
            copyOriginalFiles(zip, userId);
        }

        securityLog.info("GDPR export produced userId={}", userId);
    }

    /**
     * Deletes the account and everything attached to it.
     *
     * <p>The database does most of the work: every table cascades from {@code users}, so no code
     * path can forget a table. Stored files are removed separately, since the filesystem has no
     * foreign keys.
     *
     * @param rawPassword the athlete's current password, re-entered to confirm
     * @return true when the account was deleted; false when the password did not match
     */
    @Transactional
    public boolean deleteAccount(UUID userId, String rawPassword) {
        var account = users.findForAuthentication(users.getProfile(userId).email())
                .orElseThrow(() -> new NotFoundException("No account " + userId));

        if (!passwordEncoder.matches(rawPassword, account.passwordHash())) {
            securityLog.info("Account deletion refused, wrong password userId={}", userId);
            return false;
        }

        // Files first: if this fails the transaction rolls back and the account still exists,
        // which is recoverable. The reverse - rows gone, files orphaned - would leave health data
        // on disk belonging to nobody.
        storage.deleteAllFor(userId);
        users.deleteAccount(userId);

        securityLog.info("Account deleted userId={}", userId);
        return true;
    }

    private void writeJson(ZipOutputStream zip, String name, Object content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(json.writerWithDefaultPrettyPrinter().writeValueAsBytes(content));
        zip.closeEntry();
    }

    /** Adds the athlete's uploaded {@code .FIT} files, if any are still on disk. */
    private void copyOriginalFiles(ZipOutputStream zip, UUID userId) throws IOException {
        Path directory = storage.directoryFor(userId);
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (var files = Files.list(directory)) {
            List<Path> fitFiles = files.filter(Files::isRegularFile).toList();
            for (Path file : fitFiles) {
                zip.putNextEntry(new ZipEntry("fit-files/" + file.getFileName()));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }
}
