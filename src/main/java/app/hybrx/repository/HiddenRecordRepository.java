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

    boolean existsByUserIdAndAreaAndLabelIgnoreCase(UUID userId, RecordArea area, String label);
}
