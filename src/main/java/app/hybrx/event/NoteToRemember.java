package app.hybrx.event;

import java.util.UUID;

import app.hybrx.model.MemorySource;

/**
 * Una nota da scrivere nella memoria del coach quando la transazione che l'ha prodotta è chiusa.
 *
 * <p><b>Scan S-038.</b> Segnare una gara o spiegare una seduta saltata scriveva la nota dentro la
 * propria transazione, e scriverla vuol dire chiamare il fornitore di embedding: con il fornitore
 * lento, ogni richiesta così teneva una connessione del pool (dieci in tutto) per tutta la chiamata,
 * e dieci insieme fermavano ogni altra pagina. E un errore dell'inserimento lasciava la transazione
 * esterna abortita: saltava anche il salvataggio della gara. Chi ascolta ({@code MemoryService}) la
 * scrive dopo il commit, su un altro thread.
 */
public record NoteToRemember(UUID userId, String content, MemorySource source) {
}
