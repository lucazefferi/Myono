package app.koraei.importer.service;

import app.koraei.common.IdGenerator;
import app.koraei.importer.dto.UploadResult;
import app.koraei.importer.model.ImportJob;
import app.koraei.importer.repository.ImportJobRepository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;


/**
 * Accepts uploaded files and puts them on the queue (RF-04, RF-05).
 *
 * <p>This runs inside the HTTP request, so it does as little as possible: validate, hash, write to
 * disk, insert a row. Parsing thousands of telemetry samples happens later on a worker (spec §8.2),
 * which is what lets the response come back in well under a second even for twenty files.
 *
 * <p>Each file is independent — one corrupt file in a batch of twenty must not stop the other
 * nineteen, so failures are recorded per job rather than raised.
 */
@Service
public class UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadService.class);

    private final ImportJobRepository jobs;
    private final FitFileValidator validator;
    private final FitFileStorage storage;
    private final IdGenerator idGenerator;

    public UploadService(
            ImportJobRepository jobs, FitFileValidator validator, FitFileStorage storage, IdGenerator idGenerator) {
        this.jobs = jobs;
        this.validator = validator;
        this.storage = storage;
        this.idGenerator = idGenerator;
    }

    /**
     * Queues a batch of uploaded files.
     *
     * @param userId the owner, resolved server-side by the controller
     * @param files  the uploaded files; already limited in size and count by the servlet container
     * @return one result per file, in the order received, so the UI can report on each
     */
    @Transactional
    public List<UploadResult> queue(UUID userId, List<MultipartFile> files) {
        List<UploadResult> results = new ArrayList<>(files.size());
        for (MultipartFile file : files) {
            results.add(queueOne(userId, file));
        }
        return results;
    }

    private UploadResult queueOne(UUID userId, MultipartFile file) {
        String originalName = sanitizeForDisplay(file.getOriginalFilename());

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read uploaded file " + originalName, e);
        }

        FitFileValidator.Rejection rejection = validator.validate(file.getOriginalFilename(), content);
        if (rejection != null) {
            log.info("Rejected upload from user {}: {}", userId, rejection);
            return UploadResult.rejected(originalName, rejection);
        }

        String hash = storage.sha256(content);
        if (jobs.existsByUserIdAndFileSha256(userId, hash)) {
            // Already imported. Not an error: re-uploading the same file is a normal thing to do
            // when importing history in batches, and it must stay harmless (spec RF-05).
            return UploadResult.duplicate(originalName);
        }

        UUID jobId = idGenerator.newId();
        String storedPath = storage.store(userId, jobId, content);
        ImportJob job = new ImportJob(jobId, userId, originalName, storedPath, hash);

        try {
            jobs.save(job);
        } catch (DataIntegrityViolationException e) {
            // Two uploads of the same file racing each other: the unique constraint on
            // (user_id, file_sha256) is the only place that can settle it. Clean up the file we
            // just wrote, since the winning job already has its own copy.
            storage.delete(storedPath);
            return UploadResult.duplicate(originalName);
        }

        return UploadResult.queued(originalName, jobId);
    }

    /**
     * Strips directory separators and control characters from the display name.
     *
     * <p>The name is never used to build a path — that is handled by generating one server-side —
     * but it is shown in the UI and written to logs, so it should not carry surprises.
     */
    private String sanitizeForDisplay(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "unnamed.fit";
        }
        String cleaned = rawName.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
        return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
    }
}
