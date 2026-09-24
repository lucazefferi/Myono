package app.hybrx.repository;

import app.hybrx.model.ProgrammeFeedback;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Il feedback di un ciclo si scrive e basta: nessuna pagina e nessun prompt lo rilegge (la tabella
 * «che si scrive e non si legge» del registro dello scan, da decidere). Il ciclo a cui si attacca è
 * già stato letto per atleta, e l'ownership resta lì.
 */
public interface ProgrammeFeedbackRepository extends JpaRepository<ProgrammeFeedback, UUID> {
}
