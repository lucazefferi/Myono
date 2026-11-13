package app.myono.repository;

import java.util.Collection;
import java.util.Objects;
import java.util.UUID;

/**
 * Una lista di id come array, per {@code = ANY(CAST(? AS uuid[]))} al posto di {@code IN (?, ?, ?)}.
 *
 * <p>Perché (13/11): una query con tanti {@code ?} quanti sono gli id si costruisce concatenando, e SpotBugs con Find
 * Security Bugs non può sapere che dentro ci sono solo segnaposto: le segnava tutte come «possibile SQL injection»,
 * insieme a quelle vere che un giorno ci potrebbero essere. Con un array il testo è una costante, e il parametro è uno.
 * Il driver di PostgreSQL manda un {@code String[]} come {@code varchar[]}, e la query lo converte; come il
 * {@code ?::text[]} delle discipline in {@code ActivityQueryRepository}. Un id nullo non c'è: non avrebbe trovato niente
 * nemmeno dentro {@code IN}.
 */
final class SqlArrays {

    private SqlArrays() {
    }

    /** Gli id, come testo, per {@code CAST(? AS uuid[])}. */
    static String[] uuids(Collection<UUID> ids) {
        return ids.stream().filter(Objects::nonNull).map(UUID::toString).toArray(String[]::new);
    }
}
