package app.hybrx.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import app.hybrx.model.AthleteRecord;

/** I record scritti a mano. */
public interface AthleteRecordRepository extends JpaRepository<AthleteRecord, UUID> {

    /**
     * Tutti quelli di un atleta, nell'ordine in cui la pagina li raggruppa.
     *
     * <p>Senza finestra, ed è una delle pochissime letture di questo progetto che può permetterselo:
     * sono record scritti a mano, cioè poche decine di righe per chiunque, e l'indice
     * {@code (user_id, area, label)} li restituisce già ordinati. Una paginazione qui sarebbe un
     * controllo in piu' su una pagina che non ne ha bisogno.
     */
    List<AthleteRecord> findByUserIdOrderByAreaAscLabelAsc(UUID userId);

    Optional<AthleteRecord> findByIdAndUserId(UUID id, UUID userId);

    long deleteByIdAndUserId(UUID id, UUID userId);
}
