package app.hybrx.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import app.hybrx.model.HiddenRecord;
import app.hybrx.model.RecordArea;

/** Quello che l'atleta ha tolto dai record calcolati. Per atleta, come ogni cosa qui dentro. */
@Repository
public interface HiddenRecordRepository extends JpaRepository<HiddenRecord, UUID> {

    List<HiddenRecord> findByUserId(UUID userId);

    /**
     * Lo rimette: togliere un record e poi riaverlo è lo stesso gesto al contrario, e un'operazione
     * che non si può disfare su un dato che l'applicazione ricalcola da sé non ha ragione di essere.
     */
    void deleteByUserIdAndAreaAndLabelIgnoreCase(UUID userId, RecordArea area, String label);

    boolean existsByUserIdAndAreaAndLabelIgnoreCase(UUID userId, RecordArea area, String label);
}
