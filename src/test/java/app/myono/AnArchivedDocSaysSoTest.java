package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un documento d'archivio dice che è una fotografia, di quale giorno, e dove sta lo stato vero.
 *
 * <p>Il difetto che chiude: l'analisi della crescita del database, scritta il 13/09, diceva ancora il
 * 24/09 che i file {@code .FIT} «non vengono mai cancellati - il problema più grande», mentre dal
 * 23/09 si buttano appena importati. Niente in quel file diceva che era una fotografia; chi lo apriva lo
 * leggeva come lo stato di oggi. Un archivio non si aggiorna - è la sua definizione - quindi
 * l'unica difesa è che lo dica lui, in cima: la data nel nome, la stessa data nella riga iniziale, e
 * il documento vivo dove guardare.
 */
class AnArchivedDocSaysSoTest {

    private static final Path ARCHIVE = Path.of("docs/archivio");
    private static final Pattern NAME = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})-[a-z0-9-]+\\.md");
    private static final Pattern DATE = Pattern.compile("del (\\d{2})/(\\d{2})/(\\d{4})");

    @Test
    @DisplayName("ogni file d'archivio ha la data nel nome e in cima dice dove sta lo stato vero")
    void everySnapshotSaysItIsOne() throws IOException {
        List<String> wrong = new ArrayList<>();
        List<Path> snapshots;
        try (Stream<Path> files = Files.list(ARCHIVE)) {
            snapshots = files.filter(path -> path.toString().endsWith(".md")).sorted().toList();
        }
        assertThat(snapshots).as("l'archivio esiste e non è vuoto").isNotEmpty();

        for (Path file : snapshots) {
            String name = file.getFileName().toString();
            Matcher dated = NAME.matcher(name);
            if (!dated.matches()) {
                wrong.add(name + ": il nome non comincia con la data (AAAA-MM-GG-)");
                continue;
            }
            String banner = bannerOf(Files.readString(file, StandardCharsets.UTF_8));
            if (!banner.startsWith("> **Archivio")) {
                wrong.add(name + ": la prima riga dopo il titolo non è «> **Archivio …»");
                continue;
            }
            if (!banner.contains("stato vero")) {
                wrong.add(name + ": la riga in cima non dice dove sta lo stato vero");
            }
            Matcher day = DATE.matcher(banner);
            if (!day.find() || !day.group(3).equals(dated.group(1))
                    || !day.group(2).equals(dated.group(2)) || !day.group(1).equals(dated.group(3))) {
                wrong.add(name + ": la data della riga in cima non è quella del nome");
            }
        }
        assertThat(wrong).isEmpty();
    }

    /** The blockquote right after the title, joined into one line. */
    private static String bannerOf(String text) {
        String[] lines = text.split("\n");
        StringBuilder banner = new StringBuilder();
        int i = 0;
        while (i < lines.length && (lines[i].startsWith("# ") || lines[i].isBlank())) {
            i++;
        }
        while (i < lines.length && lines[i].startsWith(">")) {
            banner.append(lines[i].startsWith("> ") && banner.length() > 0
                    ? lines[i].substring(2) : lines[i]).append(' ');
            i++;
        }
        return banner.toString().strip();
    }
}
