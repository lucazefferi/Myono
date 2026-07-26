package app.koraei.service.fit;


import app.koraei.dto.ParsedActivity;
import app.koraei.exception.FitParsingException;

import java.nio.file.Path;

/**
 * Decodes a {@code .FIT} file into our domain types.
 *
 * <p>An interface with a single implementation, on purpose: the Garmin SDK is the decoder of record
 * today, but keeping it behind this boundary means the rest of the importer never imports a Garmin
 * class, and tests can substitute a stub without touching a real file.
 */
public interface FitParser {

    /**
     * Reads and decodes the file at the given path.
     *
     * @param file absolute path to a stored {@code .FIT} file
     * @return the decoded workout
     * @throws FitParsingException when the file is corrupt, truncated, not a FIT file, or larger
     *     than the safety limits allow
     */
    ParsedActivity parse(Path file);
}
