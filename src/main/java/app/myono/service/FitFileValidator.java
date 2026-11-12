package app.myono.service;

import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * Decides whether an uploaded file is worth queueing (spec §7.7).
 *
 * <p>The rule that matters: <b>validate the content, not the name</b>. A filename ending in
 * {@code .fit} proves nothing, and the MIME type the browser reports is entirely under the
 * uploader's control. What we actually check is the FIT header, which every genuine file carries at
 * a fixed offset.
 *
 * <p>This is a cheap pre-filter, not a security boundary on its own — the parser still runs
 * defensively with its own limits. The point is to reject obvious junk before it costs a database
 * row and a worker slot.
 */
@Component
public class FitFileValidator {

    /** Bytes 8-11 of every FIT file spell ".FIT" in ASCII. */
    private static final byte[] MAGIC = {'.', 'F', 'I', 'T'};
    private static final int MAGIC_OFFSET = 8;

    /** Smallest plausible file: a 14-byte header, a little data and a 2-byte CRC. */
    private static final int MIN_SIZE = 16;

    /**
     * Largest file worth parsing: four megabytes.
     *
     * <p>A real two-hour session is under one megabyte; a whole Ironman with every sensor stays
     * well under four. The 25 MB the multipart layer accepts is the generic ceiling for photographs,
     * not a judgement about this format - and the security audit of September 2026 (C-2) showed
     * what parsing a large one cost before the parser streamed: a file of about seven megabytes
     * ended the process. The parser no longer needs this to survive, but a limit that refuses
     * before a byte is decoded is still the cheaper of the two.
     */
    static final int MAX_SIZE = 4 * 1024 * 1024;

    /** Why a file was rejected. The controller maps this to a message the athlete can act on. */
    public enum Rejection {
        EMPTY,
        TOO_LARGE,
        WRONG_EXTENSION,
        NOT_A_FIT_FILE
    }

    /**
     * @param filename the client-supplied name, used only for the extension pre-check
     * @param content  the uploaded bytes
     * @return the reason for rejection, or {@code null} when the file looks acceptable
     */
    public Rejection validate(String filename, byte[] content) {
        if (content == null || content.length < MIN_SIZE) {
            return Rejection.EMPTY;
        }
        if (content.length > MAX_SIZE) {
            return Rejection.TOO_LARGE;
        }
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".fit")) {
            return Rejection.WRONG_EXTENSION;
        }
        if (!hasFitHeader(content)) {
            return Rejection.NOT_A_FIT_FILE;
        }
        return null;
    }

    private boolean hasFitHeader(byte[] content) {
        for (int i = 0; i < MAGIC.length; i++) {
            if (content[MAGIC_OFFSET + i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }
}
