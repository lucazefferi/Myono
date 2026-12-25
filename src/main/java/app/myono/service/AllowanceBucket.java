package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.ToLongFunction;

import app.myono.repository.AiCallMoment;

/**
 * Un secchio che si riempie: quante volte l'atleta può usare una corsia adesso, e fra quanto ne ha un'altra (Luca, 04/11:
 * <i>«Applica secchio a tutto»</i>).
 *
 * <p>Prima ogni corsia era un conto in una finestra che si apriva alla prima chiamata e durava fino a mezzanotte, mai meno di
 * venti ore: chi finiva i sedici consigli della home alle nove aspettava l'indomani. Luca: <i>«fargli raggiungere il limite al
 * mattino e poi costringere l'utente ad aspettare fino al giorno dopo non va bene»</i>. Le tranche fisse (quattro ogni quattro
 * ore) tagliavano la mattina, quando i consigli servono di più. Il secchio tiene al più {@link #capacity} usi di fila e ne
 * restituisce uno ogni {@link #perUnit}: la media del giorno resta quella di prima, e il limite si incontra, ma si aspetta
 * al più un {@code perUnit}.
 *
 * <p><b>Dal registro, non in memoria</b>: il livello si ricalcola dalle chiamate delle ultime {@link #LOOK_BACK}, partendo
 * pieni, quindi un riavvio non regala niente a nessuno e due istanze vedono lo stesso secchio. Ventiquattro ore bastano:
 * per sbagliare il secchio dovrebbe essere rimasto vuoto per un giorno intero, e chi lo tiene vuoto per un giorno usa più
 * del limite di prima già così.
 *
 * <p>Dal numero al giorno che la configurazione dice ({@link #daily}): il ritmo è un giorno diviso quel numero, la capacità
 * i tre ottavi. Dal 22/11 il numero è del piano ({@link PlanCaps}): dal 24/11 le domande del Pro (25) sono 10 di fila e una
 * ogni 58 minuti; i commenti della home (16) 6 e uno ogni 90 minuti; le letture per le note, le note dai moduli e le note corrette (30) 12 e
 * una ogni 48 minuti; i token del Pro (2.500.000) 937.500 e 1.736 al minuto. Le foto non più, dal 24/11: si usano anche
 * tutte di fila, contate nel giorno o nella settimana del piano ({@link MonthlySpend}). In una giornata sveglia di sedici ore fa circa il numero.
 * <b>Un numero a zero non si passa qui</b>: il secchio non scende sotto uno, e da zero farebbe un tetto da uno al giorno
 * che nessuno ha deciso; chi ha zero (le domande e le foto del Gratuito, contate a settimana) non chiama il
 * secchio.
 */
public record AllowanceBucket(long capacity, Duration perUnit) {

    /** Fin dove si guardano le chiamate: un giorno, dopo il quale ogni secchio è di nuovo pieno. */
    public static final Duration LOOK_BACK = Duration.ofDays(1);

    /** Il secchio di una corsia dal suo numero al giorno: capacità i tre ottavi, ritmo un giorno diviso il numero. */
    public static AllowanceBucket daily(long perDay) {
        long per = Math.max(1, perDay);
        return new AllowanceBucket(Math.max(1, (long) Math.ceil(per * 3 / 8.0)),
                Duration.ofMillis(Math.max(1, LOOK_BACK.toMillis() / per)));
    }

    /**
     * Quanto c'è nel secchio adesso: pieno un giorno fa, ogni chiamata toglie la sua parte, il tempo rimette un'unità ogni
     * {@link #perUnit} fino alla capacità. Può essere sotto zero, quando l'ultima chiamata ha speso più di quello che c'era
     * (i token si scrivono a chiamata finita).
     *
     * @param spent  le chiamate di questa corsia, in ordine di tempo
     * @param amount quanto toglie ognuna: 1 per una chiamata, i suoi token per il secchio dei token
     */
    public double level(List<AiCallMoment> spent, ToLongFunction<AiCallMoment> amount, Instant now) {
        double level = capacity;
        Instant from = now.minus(LOOK_BACK);
        Instant at = from;
        for (AiCallMoment call : spent) {
            // Solo quelle più vecchie della finestra restano fuori: due chiamate nello stesso istante sono due.
            if (call.at() == null || call.at().isBefore(from)) {
                continue;
            }
            level = Math.min(capacity, level + refilled(at, call.at())) - amount.applyAsLong(call);
            at = call.at();
        }
        return Math.min(capacity, level + refilled(at, now));
    }

    /** Le chiamate intere che restano adesso, mai sotto zero. */
    public long left(double level) {
        return Math.max(0, (long) Math.floor(level));
    }

    /** Fra quanto c'è di nuovo un'unità intera: zero se c'è già. */
    public Duration untilOne(double level) {
        return level >= 1 ? Duration.ZERO : Duration.ofMillis((long) Math.ceil((1 - level) * perUnit.toMillis()));
    }

    private double refilled(Instant from, Instant to) {
        return Math.max(0, Duration.between(from, to).toMillis()) / (double) perUnit.toMillis();
    }
}
