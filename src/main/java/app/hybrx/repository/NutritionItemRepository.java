package app.hybrx.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.MealItem;
import app.hybrx.util.IdGenerator;

/**
 * Gli alimenti di un pasto (V198, 03/11): quello che la stima ha visto nel piatto, uno per uno, con le sue cifre.
 *
 * <p>Con JDBC e non un'entità: le righe si leggono per i pasti di una pagina e si scrivono tutte insieme, e nessuno ne
 * cambia una sola. Ogni istruzione nomina l'atleta, come il resto di questo pacchetto.
 */
@Repository
public class NutritionItemRepository {

    private final JdbcTemplate jdbc;
    private final IdGenerator ids;

    public NutritionItemRepository(JdbcTemplate jdbc, IdGenerator ids) {
        this.jdbc = jdbc;
        this.ids = ids;
    }

    /**
     * Gli alimenti di questi pasti dell'atleta, per pasto e nel loro ordine: <b>una query</b> per tutti i pasti che la
     * pagina mostra, non una per riga. Un pasto senza alimenti non c'è nella mappa.
     */
    public Map<UUID, List<MealItem>> of(UUID userId, Collection<UUID> entryIds) {
        Map<UUID, List<MealItem>> found = new HashMap<>();
        if (entryIds == null || entryIds.isEmpty()) {
            return found;
        }
        String marks = String.join(", ", Collections.nCopies(entryIds.size(), "?"));
        List<Object> arguments = new ArrayList<>();
        arguments.add(userId);
        arguments.addAll(entryIds);
        jdbc.query("SELECT entry_id, name, quantity, kcal, carbs_g, protein_g, fat_g FROM nutrition_entry_items"
                        + " WHERE user_id = ? AND entry_id IN (" + marks + ") ORDER BY entry_id, position",
                rs -> {
                    found.computeIfAbsent(rs.getObject("entry_id", UUID.class), id -> new ArrayList<>())
                            .add(new MealItem(rs.getString("name"), rs.getString("quantity"), rs.getInt("kcal"),
                                    rs.getInt("carbs_g"), rs.getInt("protein_g"), rs.getInt("fat_g")));
                },
                arguments.toArray());
        return found;
    }

    /**
     * Mette questi alimenti al posto di quelli che il pasto aveva: una correzione stima il pasto di nuovo, e gli alimenti
     * di prima descrivevano le parole di prima. Un elenco vuoto lascia il pasto senza.
     *
     * <p>L'{@code INSERT} prende il pasto dalla tabella dei pasti con l'atleta nella condizione: l'id di un pasto di un
     * altro atleta non scrive niente. In una transazione: o tutto l'elenco nuovo, o quello di prima.
     */
    @Transactional
    public void replace(UUID userId, UUID entryId, List<MealItem> items) {
        jdbc.update("DELETE FROM nutrition_entry_items WHERE user_id = ? AND entry_id = ?", userId, entryId);
        int position = 0;
        for (MealItem item : items) {
            jdbc.update("""
                    INSERT INTO nutrition_entry_items
                        (id, entry_id, user_id, position, name, quantity, kcal, carbs_g, protein_g, fat_g)
                    SELECT ?, e.id, e.user_id, ?, ?, ?, ?, ?, ?, ?
                      FROM nutrition_entries e WHERE e.id = ? AND e.user_id = ?
                    """, ids.newId(), position++, item.name(), item.quantity(), item.kcal(), item.carbsG(),
                    item.proteinG(), item.fatG(), entryId, userId);
        }
    }
}
