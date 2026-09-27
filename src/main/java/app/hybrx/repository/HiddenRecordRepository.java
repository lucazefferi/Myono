package app.hybrx.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import app.hybrx.model.HiddenRecord;

/** Quello che l'atleta ha tolto dai record calcolati. Per atleta, come ogni cosa qui dentro. */
@Repository
public interface HiddenRecordRepository extends JpaRepository<HiddenRecord, UUID> {

    List<HiddenRecord> findByUserId(UUID userId);

    /**
     * Registra che quel record calcolato non va contato, <b>una volta sola</b> anche con due richieste
     * nello stesso istante.
     *
     * <p>Era «c'è già? se no salvo»: due richieste insieme - la X premuta due volte senza script, dove
     * la X non chiede - leggevano tutte e due «non c'è», e il secondo {@code INSERT} urtava l'indice
     * unico {@code idx_athlete_hidden_records_one} e diventava una pagina d'errore (taglio 8, D8, 27/09).
     * Adesso decide il database: la seconda aspetta la prima sull'indice, e non scrive niente.
     * {@code ON CONFLICT} senza bersaglio, perché l'indice è su un'espressione ({@code lower(btrim(label))})
     * e un bersaglio dovrebbe ripeterla.
     *
     * @param area il nome dell'enum ({@code RecordArea.name()}), come lo scrive la colonna
     * @return le righe scritte: 1, o 0 se c'era già
     */
    @Modifying
    @Query(value = """
            INSERT INTO athlete_hidden_records (id, user_id, area, label, created_at)
            VALUES (:id, :userId, :area, :label, now())
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int hideOnce(@Param("id") UUID id, @Param("userId") UUID userId, @Param("area") String area,
            @Param("label") String label);
}
