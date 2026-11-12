package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code scripts/export-athlete.sql} is launched with {@code FETCH_COUNT}, so that psql reads a year
 * of heart rate in pieces instead of holding it whole. psql honours it only for a statement that
 * begins with {@code SELECT} or {@code VALUES}: the script began with {@code WITH}, and a million rows
 * took 248 MB of the operator's memory instead of 10 (giro 9, P-2). Nothing fails when it happens -
 * the export is just as right, and slower, until the laptop runs out.
 */
class TheExportIsReadInPiecesTest {

    @Test
    @DisplayName("the export begins with SELECT, the only form psql fetches in pieces")
    void theExportBeginsWithSelect() throws IOException {
        String sql = Files.readAllLines(Path.of("scripts/export-athlete.sql"), StandardCharsets.UTF_8)
                .stream()
                .filter(line -> !line.startsWith("--"))
                .collect(Collectors.joining("\n"))
                .strip();
        assertThat(sql).as("the first word psql sees").startsWithIgnoringCase("SELECT ");
    }
}
