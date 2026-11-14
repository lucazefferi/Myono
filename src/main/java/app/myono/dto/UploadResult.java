package app.myono.dto;

import app.myono.service.FitFileValidator;

/**
 * What happened to one file in an upload batch.
 *
 * <p>Reported per file rather than per request because a batch of twenty is expected to be partly
 * imperfect — one corrupt export among a year of history should not obscure the nineteen that were
 * fine (spec RF-05).
 *
 * @param filename   the sanitized display name
 * @param outcome    what the system did with it
 * @param messageKey i18n key explaining a rejection, {@code null} otherwise
 */
public record UploadResult(String filename, Outcome outcome, String messageKey) {

    public enum Outcome {
        /** Accepted and waiting to be processed. */
        QUEUED,
        /** Identical content was already imported; nothing to do. */
        DUPLICATE,
        /** Not a usable FIT file. */
        REJECTED
    }

    public static UploadResult queued(String filename) {
        return new UploadResult(filename, Outcome.QUEUED, null);
    }

    public static UploadResult duplicate(String filename) {
        return new UploadResult(filename, Outcome.DUPLICATE, "import.upload.duplicate");
    }

    /** A file over the athlete's daily limit of uploads (scan S-088): refused, not read. */
    public static UploadResult overTheDailyLimit(String filename) {
        return new UploadResult(filename, Outcome.REJECTED, "import.upload.daily-limit");
    }

    /** Un file oltre il tetto della coda dell'atleta (14/11): rifiutato, non letto. */
    public static UploadResult overTheQueue(String filename) {
        return new UploadResult(filename, Outcome.REJECTED, "import.upload.queue-full");
    }

    /** Il volume del database quasi pieno (S-008, {@code DiskSpace}): rifiutato, non letto. */
    public static UploadResult storageFull(String filename) {
        return new UploadResult(filename, Outcome.REJECTED, "storage.full");
    }

    public static UploadResult rejected(String filename, FitFileValidator.Rejection rejection) {
        return new UploadResult(filename, Outcome.REJECTED, messageKeyFor(rejection));
    }

    private static String messageKeyFor(FitFileValidator.Rejection rejection) {
        return switch (rejection) {
            case EMPTY -> "import.upload.empty";
            case TOO_LARGE -> "import.upload.too-large";
            case WRONG_EXTENSION -> "import.upload.wrong-extension";
            case NOT_A_FIT_FILE -> "import.upload.not-fit";
        };
    }
}
