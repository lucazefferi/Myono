package app.hybrx.dto;

import java.util.UUID;

/**
 * Quante sedute tiene in agenda un piano: quelle davanti, e quelle già eseguite.
 *
 * <p>Esiste per poter contare <b>in una query sola</b> invece che due per piano. Con dei conteggi
 * derivati, un atleta con sei piani ne farebbe dodici per disegnare un elenco di sei righe — dentro
 * una pagina che di query ne fa già parecchie.
 *
 * <p>Tre numeri, tre domande diverse, e tutte e tre servono all'elenco: {@code upcoming} è quanto
 * quel piano pesa ancora sul calendario, cioè quello che sparisce eliminandolo; {@code done} è
 * quanto resta comunque, perché un allenamento eseguito è un fatto e cancellare il piano che lo
 * aveva previsto non lo disfa; {@code total} dice se il piano ha ancora righe <i>qualsiasi</i>, ed è
 * quello che decide se compare nell'elenco — un piano abbandonato che si porta dietro cinque sedute
 * di tre settimane fa, mai fatte e mai saltate, ingombra la pagina delle attività programmate
 * esattamente come quelle davanti, e in nessuno degli altri due numeri si vedrebbe.
 *
 * @param upcoming da oggi in avanti, nel calendario dell'atleta: la data la decide chi chiama, come
 *     ovunque qui, così un solo posto sa dove comincia il giorno di questo atleta
 */
public record PlanSessionCount(UUID cycleId, long total, long upcoming, long done) {
}
