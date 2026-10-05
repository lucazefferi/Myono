package app.hybrx.controller;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.service.ExerciseCatalog;

/**
 * Il catalogo degli esercizi come lo legge il menu a tendina del browser (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §7.2).
 *
 * <p><b>Una volta, e poi niente rete.</b> Il menu filtra in {@code app.js} mentre si scrive: una ricerca sul server a
 * ogni lettera sarebbe una richiesta a ogni pausa, dal telefono in palestra, con risposte fuori ordine e un limite per
 * atleta da tenere. Qui per ogni esercizio non ritirato l'id, i due nomi, e le chiavi di ricerca già normalizzate da
 * Java con la funzione della chat ({@link ExerciseCatalog#normalize}), così le due ricerche non si allontanano.
 *
 * <p><b>Costruito una volta all'avvio</b>, come il catalogo: qualche decina di KB, qualche KB compressi, gli stessi
 * per tutti. Il browser lo tiene un giorno e poi lo richiede con l'impronta ({@code ETag}): un 304 senza corpo se non
 * è cambiato. Un catalogo vecchio di un giorno dopo un rilascio non sbaglia niente: gli id non spariscono mai, e
 * l'esercizio nuovo arriva il giorno dopo. Per questo un indirizzo fisso e non uno con l'impronta dentro, che avrebbe
 * chiesto di scriverlo in ogni pagina.
 *
 * <p>Autenticato come ogni pagina (negato per default): non c'è niente di personale, ma non è nemmeno pubblico.
 */
@RestController
public class ExerciseCatalogController {

    /** Quanto il browser lo tiene prima di chiederlo di nuovo con l'impronta. */
    static final Duration KEPT = Duration.ofDays(1);

    private final byte[] body;
    private final String etag;

    public ExerciseCatalogController(ExerciseCatalog catalog, ObjectMapper json) {
        List<Map<String, Object>> rows = catalog.all().stream()
                .filter(exercise -> !exercise.retired())
                .map(exercise -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", exercise.id());
                    row.put("it", exercise.nameIt());
                    row.put("en", exercise.nameEn());
                    row.put("names", catalog.namesOf(exercise));
                    row.put("words", catalog.wordsOf(exercise));
                    return row;
                })
                .toList();
        try {
            this.body = json.writeValueAsBytes(rows);
        } catch (JsonProcessingException unwritable) {
            throw new IllegalStateException("catalogo: il JSON per il browser non si scrive", unwritable);
        }
        this.etag = "\"" + fingerprint(body) + "\"";
    }

    private static String fingerprint(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).substring(0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Il catalogo per il menu a tendina; 304 senza corpo quando il browser ha già questa versione. */
    @GetMapping(value = "/esercizi/catalogo.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> catalogue() {
        // I byte scritti all'avvio, sempre gli stessi: nessuna serializzazione per richiesta.
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(KEPT).cachePrivate())
                .eTag(etag)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }
}
