package app.myono.service;

import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.CatalogExercise;

/**
 * Scrive nel database gli id e i nomi del catalogo, all'avvio (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §4.2).
 *
 * <p><b>Perché.</b> Il catalogo vive in un file ({@link ExerciseCatalog}); il database ne tiene solo l'id e i due nomi,
 * perché le schede ci puntano con una chiave esterna. Scritti da qui, a ogni avvio, e non da una migrazione: un nome
 * corretto è una riga del file che cambia, non una migrazione immutabile in più.
 *
 * <p><b>Le cinque condizioni</b>, dall'architetto che ha rivisto il piano:
 * <ol>
 *   <li><b>Mai ritirare un id perché manca dal file.</b> Un rollback a un'immagine vecchia ritirerebbe gli id nuovi.
 *       Il ritiro si scrive nel file ({@code retired}), e l'elenco degli id pubblicati può solo crescere
 *       ({@code TheExerciseCatalogTest}); l'unica eccezione è V228, che il 14/11 ha tolto i 35 id di prima.</li>
 *   <li><b>Non scrive niente se niente è cambiato</b>: {@code ON CONFLICT ... WHERE ... IS DISTINCT FROM}, in una
 *       transazione sola con un'attesa massima del lucchetto e un lucchetto consultivo, per due container che partono
 *       insieme. Aggiornare colonne che non sono chiave non blocca le chiavi esterne del container vecchio.</li>
 *   <li><b>Dopo Flyway e prima del traffico</b>: un bean che dipende dall'inizializzatore di Flyway, non un evento
 *       ad applicazione pronta, che arriva a porta già aperta.</li>
 *   <li><b>Se fallisce, l'applicazione non parte</b>, come con una migrazione: il file lo valida prima una prova.</li>
 *   <li><b>L'indice in memoria si costruisce dal file</b>, non rileggendo la tabella.</li>
 * </ol>
 */
@Component
@DependsOn("flywayInitializer")
public class ExerciseCatalogLoader implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(ExerciseCatalogLoader.class);

    /** Il lucchetto consultivo del caricamento: un numero fisso, che nessun'altra parte usa. */
    static final long LOCK = 0x45584552_43415401L;

    /**
     * Tutte le righe in un'istruzione sola, dagli array: il conto che PostgreSQL restituisce è quello delle righe
     * inserite o cambiate. Un lotto di {@code INSERT} no: con {@code reWriteBatchedInserts} il driver li fonde e
     * risponde «riuscito, senza numero», e il primo avvio diceva «1 rows written» per 167 righe (04/10).
     */
    private static final String UPSERT = """
            INSERT INTO exercise_catalog (id, name_it, name_en, retired)
            SELECT * FROM unnest(?::varchar[], ?::varchar[], ?::varchar[], ?::boolean[])
            ON CONFLICT (id) DO UPDATE SET name_it = EXCLUDED.name_it, name_en = EXCLUDED.name_en,
                retired = EXCLUDED.retired
            WHERE (exercise_catalog.name_it, exercise_catalog.name_en, exercise_catalog.retired)
                IS DISTINCT FROM (EXCLUDED.name_it, EXCLUDED.name_en, EXCLUDED.retired)
            """;

    private final ExerciseCatalog catalog;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public ExerciseCatalogLoader(ExerciseCatalog catalog, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.catalog = catalog;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public void afterPropertiesSet() {
        int written = write();
        log.info("Exercise catalogue: {} exercises, {} rows written", catalog.all().size(), written);
        try {
            LeftBehind left = leftOnARetiredId();
            log.info("Exercise catalogue: {} card rows and {} session rows still name a retired exercise",
                    left.cards(), left.sessions());
        } catch (org.springframework.dao.DataAccessException unread) {
            // Il conto e' un'informazione per chi guarda il registro, non una condizione per partire.
            log.warn("Exercise catalogue: the rows on a retired exercise could not be counted");
        }
    }

    /** Quante righe di schede e quante di sedute citano un esercizio ritirato. */
    record LeftBehind(long cards, long sessions) {
    }

    /**
     * Le righe degli atleti che citano ancora un esercizio ritirato, contate (12/11).
     *
     * <p><b>Perché.</b> Il 12/11 i 35 esercizi di casa hanno cambiato id e V225 ha spostato le righe che li citavano;
     * quelle scritte dall'istanza di prima nel minuto del rilascio restano sull'id ritirato finché una migrazione
     * non le sposta (il 12/11 non ce ne sono state: DECISIONI 2026-11-12 (2)). Il conto serviva a mano, con due {@code SELECT} sul
     * database di produzione; scritto nel registro a ogni avvio lo legge chiunque veda il deploy. Solo due numeri:
     * nessun id, nessun atleta.
     *
     * <p>Dalla V251 contano anche i blocchi che nominano un esercizio, nelle schede e nelle sedute: una migrazione che
     * un giorno togliesse un id deve prima spostare anche quelli, o la chiave esterna la ferma.
     *
     * <p><b>Quanto costa.</b> Gli esercizi ritirati sono qualche decina, e le quattro tabelle hanno un indice su
     * {@code catalog_id} (V139, V251): una ricerca per id ritirato, una volta per avvio.
     */
    LeftBehind leftOnARetiredId() {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM training_plan_exercises e
                         WHERE e.catalog_id IN (SELECT id FROM exercise_catalog WHERE retired))
                     + (SELECT count(*) FROM training_plan_blocks b
                         WHERE b.catalog_id IN (SELECT id FROM exercise_catalog WHERE retired)),
                       (SELECT count(*) FROM workout_exercise_notes n
                         WHERE n.catalog_id IN (SELECT id FROM exercise_catalog WHERE retired))
                     + (SELECT count(*) FROM workout_blocks w
                         WHERE w.catalog_id IN (SELECT id FROM exercise_catalog WHERE retired))
                """, (row, n) -> new LeftBehind(row.getLong(1), row.getLong(2)));
    }

    /** Le righe nuove o cambiate, scritte; quante sono. Zero quando il file è quello dell'avvio prima. */
    int write() {
        List<CatalogExercise> rows = catalog.all().stream()
                .sorted(Comparator.comparing(CatalogExercise::id)).toList();
        if (rows.isEmpty()) {
            return 0;
        }
        Integer written = transaction.execute(status -> {
            jdbc.execute("SET LOCAL lock_timeout = '5s'");
            jdbc.query("SELECT pg_advisory_xact_lock(?)", result -> null, LOCK);
            return jdbc.update(UPSERT, statement -> {
                var connection = statement.getConnection();
                statement.setArray(1, connection.createArrayOf("varchar",
                        rows.stream().map(CatalogExercise::id).toArray()));
                statement.setArray(2, connection.createArrayOf("varchar",
                        rows.stream().map(CatalogExercise::nameIt).toArray()));
                statement.setArray(3, connection.createArrayOf("varchar",
                        rows.stream().map(CatalogExercise::nameEn).toArray()));
                statement.setArray(4, connection.createArrayOf("boolean",
                        rows.stream().map(CatalogExercise::retired).toArray()));
            });
        });
        return written == null ? 0 : written;
    }
}
