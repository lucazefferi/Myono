package app.myono.controller;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;

import app.myono.dto.UploadedImage;

/**
 * Le foto che arrivano una per richiesta, tenute in memoria finché arriva l'ultima (14/10).
 *
 * <p>Luca, dal «+» dei grafici: <i>«Ho caricato 10 screen e rimane fisso al 28%»</i>, e poi «La foto non è arrivata».
 * Dieci screenshot in una richiesta sola sono sette megabyte che devono passare interi da una connessione del telefono,
 * dal proxy di Railway e da Tomcat: una richiesta a cui il server risponde prima di averla letta (una sessione finita
 * con un rilascio) viene ascoltata solo per i primi 2 MB - {@code max-swallow-size} di Tomcat, il 28% di sette - e
 * il telefono resta ad aspettare un invio che nessuno legge più. Una foto per richiesta sta sotto quella misura, e una
 * connessione che si ferma perde una foto, che si rimanda, e non dieci.
 *
 * <p>Una raccolta per atleta, e una nuova sostituisce quella di prima. Le foto stanno qui già rimpicciolite
 * ({@link PhotoIntake}), al più {@link #MOST_BYTES} in tutto e {@link #KEEP} di tempo: una raccolta lasciata a metà
 * se ne va da sola. Mai su disco, e via appena l'ultima foto arriva (<b>Photographs are read and thrown away</b>).
 */
@Component
public class PhotoBatches {

    /** Quanto aspetta una raccolta la foto dopo: dieci foto su una rete lenta stanno in un minuto. */
    static final Duration KEEP = Duration.ofMinutes(5);

    /** Il tetto di tutte le raccolte insieme: dieci screenshot rimpiccioliti sono 3-7 MB. */
    static final long MOST_BYTES = 96L * 1024 * 1024;

    /** Una raccolta: il suo nome, l'allenamento a cui va, e le foto al loro posto. */
    private record Batch(UUID id, UUID activityId, UploadedImage[] photos) {

        int weight() {
            return Arrays.stream(photos).mapToInt(photo -> photo == null ? 0 : photo.content().length).sum() + 1;
        }
    }

    private final Cache<UUID, Batch> batches;

    public PhotoBatches() {
        this(Ticker.systemTicker());
    }

    /** Con l'orologio della cache in mano alla prova. */
    PhotoBatches(Ticker ticker) {
        this.batches = Caffeine.newBuilder()
                .maximumWeight(MOST_BYTES)
                .weigher((UUID athlete, Batch batch) -> batch.weight())
                .expireAfterWrite(KEEP)
                .executor(Runnable::run)
                .ticker(ticker)
                .build();
    }

    /**
     * Tiene una foto che non è l'ultima. Solo la prima apre la raccolta (e ne chiude una lasciata a metà); una foto di
     * una raccolta che non c'è più, o per un altro allenamento, non si tiene: l'ultima lo dirà.
     *
     * <p>Solo la prima, dal 14/11: {@code part == 1 || batch == null} apriva una raccolta anche dalla seconda foto, e una
     * serie di seconde foto senza mai la prima teneva megabyte in memoria fuori dal tetto delle foto, che conta la prima.
     *
     * @param part da 1, e minore di {@code of}
     */
    public void keep(UUID athleteId, UUID batchId, UUID activityId, int part, int of, UploadedImage photo) {
        batches.asMap().compute(athleteId, (athlete, batch) -> {
            Batch kept = part == 1 ? new Batch(batchId, activityId, new UploadedImage[of]) : batch;
            if (kept == null || !kept.id().equals(batchId) || !kept.activityId().equals(activityId)
                    || kept.photos().length != of) {
                return batch;
            }
            kept.photos()[part - 1] = photo;
            return new Batch(kept.id(), kept.activityId(), kept.photos());
        });
    }

    /**
     * Se questa raccolta è aperta: la sua prima foto è arrivata, per lo stesso allenamento e lo stesso numero di foto.
     * Una foto dalla seconda in poi si guarda qui <b>prima di essere letta</b>: senza una prima foto accettata - che ha
     * prenotato tutta la raccolta nel tetto delle foto - non si decodifica niente (14/11).
     */
    public boolean isOpen(UUID athleteId, UUID batchId, UUID activityId, int of) {
        Batch batch = batches.getIfPresent(athleteId);
        return batch != null && batch.id().equals(batchId) && batch.activityId().equals(activityId)
                && batch.photos().length == of && batch.photos()[0] != null;
    }

    /**
     * L'ultima foto: la raccolta intera, in ordine, e se ne va dalla memoria. Null quando ne manca una - scaduta,
     * sostituita da un'altra raccolta, cacciata dal tetto - e allora non si legge niente: un allenamento letto da metà
     * delle foto sarebbe sbagliato in un modo che l'atleta non vede.
     */
    public List<UploadedImage> complete(UUID athleteId, UUID batchId, UUID activityId, int of, UploadedImage last) {
        Batch batch = batches.asMap().remove(athleteId);
        if (of == 1) {
            return List.of(last);
        }
        if (batch == null || !batch.id().equals(batchId) || !batch.activityId().equals(activityId)
                || batch.photos().length != of) {
            return null;
        }
        List<UploadedImage> all = new ArrayList<>(of);
        for (int i = 0; i < of - 1; i++) {
            if (batch.photos()[i] == null) {
                return null;
            }
            all.add(batch.photos()[i]);
        }
        all.add(last);
        return all;
    }
}
