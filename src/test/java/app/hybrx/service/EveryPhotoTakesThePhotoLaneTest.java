package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni servizio che manda una fotografia al modello passa dalla corsia delle foto.
 *
 * <p>La regola sta scritta in {@code ChatService}: «una domanda con una foto è una chiamata con una
 * foto, qualunque schermata l'abbia mandata». Era un commento, e un commento raggiunge un servizio
 * solo: {@code MealEstimateService} costruiva i {@code Media} e contava la chiamata fra le
 * venticinque generiche — cinquanta immagini al giorno per atleta invece di cinque, a parecchie
 * volte il prezzo di una frase, e nel registro sembravano domande. Audit di sicurezza di settembre
 * 2026, M-4.
 *
 * <p>Stesso schema di {@code NoteAgeingTest} e {@code AiCallMeteringTest}: chi costruisce un
 * {@code Media} deve chiedere {@code photoAllowance} e registrare con {@code PHOTO_PREFIX}. Sorgente
 * e non runtime, perché la proprietà è «quale corsia usa questo file», un fatto sul codice.
 */
class EveryPhotoTakesThePhotoLaneTest {

    private static final Path SERVICES = Path.of("src/main/java/app/hybrx/service");

    @Test
    @DisplayName("chi costruisce un Media chiede photoAllowance e registra con PHOTO_PREFIX")
    void everyMediaBuilderIsOnThePhotoLane() throws IOException {
        List<String> fuoriCorsia = new ArrayList<>();
        List<String> visti = new ArrayList<>();

        try (Stream<Path> sources = Files.walk(SERVICES)) {
            for (Path source : sources.filter(p -> p.toString().endsWith(".java")).toList()) {
                String code = Files.readString(source, StandardCharsets.UTF_8)
                        .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
                if (!code.contains("new Media(")) {
                    continue;
                }
                String name = source.getFileName().toString();
                visti.add(name);
                if (!code.contains("photoAllowance(")) {
                    fuoriCorsia.add(name + " costruisce un Media senza chiedere photoAllowance");
                }
                if (!code.contains("AiBudgetGuard.PHOTO_PREFIX")) {
                    fuoriCorsia.add(name + " costruisce un Media e registra senza PHOTO_PREFIX");
                }
                // E la riga la scrive reservePhoto, sotto il lucchetto dell'atleta: reserve() con il
                // prefisso delle foto controlla il tetto delle domande, non quello delle foto (scan
                // S-116, la seconda meta').
                if (!code.contains("budget.reservePhoto(")) {
                    fuoriCorsia.add(name + " costruisce un Media e non prenota con reservePhoto");
                }
            }
        }

        assertThat(fuoriCorsia)
                .as("una foto contata come una frase e' un fattore dieci sulla corsia fatta per evitarlo")
                .isEmpty();
        // Chat, il lettore delle schede, la scheda alimentare e il pasto (il lettore di foto a se' stante e' uscito il
        // 23/10, senza chiamanti): se scende, il pattern sopra ha smesso di vedere qualcuno.
        assertThat(visti).hasSizeGreaterThanOrEqualTo(4);
    }
}
