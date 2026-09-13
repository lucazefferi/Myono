package app.hybrx.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import app.hybrx.model.AthleteEvent;

/**
 * Gli eventi di un atleta, e soltanto i suoi.
 *
 * <p>La proprietà è dentro l'interrogazione — {@code ...AndUserId(...)} — come per ogni altra cosa in
 * questo pacchetto (spec §7.6). Non c'è nessun metodo che legga un evento per solo id: uno di quelli
 * è tutto ciò che serve perché la gara di un altro atleta finisca nel prompt di questo.
 */
public interface AthleteEventRepository extends JpaRepository<AthleteEvent, UUID> {

    /**
     * Quelli in una finestra attorno a oggi, in ordine di data.
     *
     * <p>L'unica lettura che esiste, e la usano sia la home sia il prompt del coach. Non c'e' un
     * "tutti": una lista che cresce per sempre e' una lista che nessuno guarda, e una data che non
     * cambia piu' niente non deve stare ne' sulla pagina ne' nel prompt.
     */
    List<AthleteEvent> findByUserIdAndEventOnBetweenOrderByEventOnAsc(
            UUID userId, LocalDate from, LocalDate to);

    /** Per cancellarne uno: l'id da solo non basta mai. */
    Optional<AthleteEvent> findByIdAndUserId(UUID id, UUID userId);
}
