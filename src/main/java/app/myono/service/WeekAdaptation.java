package app.myono.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.myono.model.BodyArea;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionEaseRepository;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * La stanchezza di una zona vale come un dolore: le sedute di oggi che caricano una zona lavorata ieri o l'altro ieri si
 * alleggeriscono o saltano, con le fasce del dolore che ci sono già (fase B della settimana adattiva,
 * docs/lavoro/SETTIMANA-ADATTIVA.md §3.2).
 *
 * <p>Le regole sono di Luca, 29/10, corrette due volte lo stesso giorno, l'ultima così: <i>«USA le soglie che hai messo su
 * oggi»</i>, e la stanchezza di un distretto vale come un dolore. Si leggono dall'alto, e la prima che vale decide:
 *
 * <table>
 *   <tr><th>Zona allenata…</th><th>condizione</th><th>dolore equivalente</th><th>e quindi</th></tr>
 *   <tr><td>il giorno prima</td><td>sotto 35</td><td>6</td><td>salta</td></tr>
 *   <tr><td>il giorno prima o due giorni prima</td><td>sotto 50</td><td>3</td><td>il 20% in meno</td></tr>
 *   <tr><td>il giorno prima</td><td>50 o più</td><td>5</td><td>il 20% in meno</td></tr>
 *   <tr><td>due giorni prima, e non il giorno prima</td><td>50 o più</td><td>1</td><td>niente</td></tr>
 * </table>
 *
 * <p>Il numero passa dalle fasce di {@link PainAdaptation.Band} (da 1 a 2 niente, da 3 a 5 il 20% in meno, da 6 il salto),
 * <b>una regola sola per il dolore e per la stanchezza</b>; e vale il più alto fra la stanchezza e il dolore segnalato
 * sulla stessa zona. Un dolore segnalato da solo, senza stanchezza, qui non entra: lo propone già la sua strada (la riga
 * della home e la chat, {@link PainAdaptation#rows}), e due proposte sulla stessa seduta sarebbero una di troppo.
 *
 * <p><b>Oggi, non la settimana.</b> «Il giorno prima» di una seduta di giovedì è il mercoledì, che non è ancora successo:
 * la regola si può applicare solo alle sedute di oggi, e domani la ricalcola l'apertura di domani (§5.1). Le azioni sono
 * un elenco chiuso (§3.5): niente, il 20% in meno, saltare. Mai un aumento.
 *
 * <p><b>Fuori, di proposito</b>: la gara, che non si tocca; e il 20% in meno della palestra, che si fa esercizio per
 * esercizio nella seduta e non da qui: dal 02/11 lo fa {@link GymPain#forWorkout}, con {@link #equivalent} e le zone di
 * {@link RecentlyTrained} - fino ad allora questa frase lo prometteva e il tracker non lo faceva. Una palestra che carica
 * una zona stanca con la condizione sotto 35 salta come le altre. <b>Il dolore segnalato, in palestra, qui non conta</b>
 * (01/12): un dolore forte toglie solo il lavoro pesante della zona e la seduta si alleggerisce da sé (DA-FARE §115 B,
 * {@link GymCatalogue}, {@link GymPain}); con il polpaccio a 8 la carta diceva «Oggi è meglio saltare la palestra» mentre
 * la chat diceva di tenerla. E <b>un dolore per cui la seduta è già stata alleggerita</b> (dalla chat o dalla home: la riga
 * di {@code planned_session_eases} con il suo nome) non la decide una seconda volta: la carta restava aperta, con
 * «Applica», su una seduta già cambiata per lo stesso dolore. Una seduta tolta non c'è: non è più da fare. Pura: niente
 * database, niente atleta, come {@link PainAdaptation}.
 */
final class WeekAdaptation {

    /** Sotto: la zona allenata il giorno prima vale un dolore forte, e la seduta salta. Luca, 29/10. */
    static final int LOW = 35;
    /** Sotto: una zona allenata nei due giorni prima vale un dolore moderato. Luca, 29/10. */
    static final int MIDDLE = 50;

    /** Il giorno prima, con la condizione sotto {@link #LOW}. */
    static final int YESTERDAY_LOW = 6;
    /** Il giorno prima o l'altro ieri, con la condizione sotto {@link #MIDDLE}. */
    static final int RECENT_UNDER_MIDDLE = 3;
    /** Il giorno prima, con la condizione da {@link #MIDDLE} in su. */
    static final int YESTERDAY_HIGH = 5;
    /** Solo l'altro ieri, con la condizione da {@link #MIDDLE} in su. */
    static final int DAY_BEFORE_HIGH = 1;

    private WeekAdaptation() {
    }

    /**
     * Le zone lavorate: ieri, e l'altro ieri.
     *
     * @param yesterday dalle sedute di ieri, dagli esercizi della palestra di ieri, dalle gare segnate ieri (02/11) e,
     *                  per il controllo del mattino, dai DOMS del check-up ({@link RecentlyTrained})
     */
    record Worked(Set<BodyArea> yesterday, Set<BodyArea> dayBefore) {

        Worked {
            yesterday = yesterday.isEmpty() ? EnumSet.noneOf(BodyArea.class) : EnumSet.copyOf(yesterday);
            dayBefore = dayBefore.isEmpty() ? EnumSet.noneOf(BodyArea.class) : EnumSet.copyOf(dayBefore);
        }

        static Worked none() {
            return new Worked(Set.of(), Set.of());
        }

        boolean any() {
            return !yesterday.isEmpty() || !dayBefore.isEmpty();
        }
    }

    /** Il dolore equivalente di una zona, da 0 (non lavorata) a 6, con le righe della tabella lette dall'alto. */
    static int equivalent(BodyArea area, Worked worked, int condition) {
        boolean yesterday = worked.yesterday().contains(area);
        boolean dayBefore = worked.dayBefore().contains(area);
        if (yesterday && condition < LOW) {
            return YESTERDAY_LOW;
        }
        if ((yesterday || dayBefore) && condition < MIDDLE) {
            return RECENT_UNDER_MIDDLE;
        }
        if (yesterday) {
            return YESTERDAY_HIGH;
        }
        return dayBefore ? DAY_BEFORE_HIGH : 0;
    }

    /** Cosa fare di una seduta: l'elenco chiuso del piano (§3.5), senza «niente», che non è una decisione. */
    enum Action {
        /** Il 20% in meno: i km o i minuti. */
        EASE,
        /** Salta. */
        SKIP
    }

    /**
     * Una seduta di oggi che cambia.
     *
     * @param step      il passo che la cambia, quello che «Approva» applica
     * @param zones     le zone che hanno deciso: quelle con il numero più alto
     * @param intensity il numero che ha deciso, da 3 a 10
     * @param fromPain  il numero era di un dolore segnalato, più alto della stanchezza della stessa zona
     */
    record Decision(PainAdaptation.Planned session, Action action, WeekRearrangementService.Step step,
            Set<BodyArea> zones, int intensity, boolean fromPain) {
    }

    /**
     * Le sedute di oggi che la stanchezza cambia.
     *
     * @param condition il numero dell'anello, da 0 a 100
     * @param pains     i dolori aperti
     * @param planned   le sedute ancora da fare; si guardano solo quelle di oggi
     * @param gymZones  per scheda, le zone che i suoi esercizi caricano; una palestra senza scheda, o con una scheda di cui
     *                  non si sa, non carica niente che si possa dire
     */
    static List<Decision> today(LocalDate today, int condition, Worked worked, List<PainReport> pains,
            List<PainAdaptation.Planned> planned, Map<UUID, Set<BodyArea>> gymZones) {
        return today(today, condition, worked, pains, planned, gymZones, Map.of());
    }

    /**
     * Lo stesso, sapendo per quale dolore le sedute di oggi sono già state alleggerite.
     *
     * @param easedFor per seduta, l'alleggerimento fatto per un dolore ({@code planned_session_eases}, V194): quel dolore non
     *                 la decide di nuovo, finché l'atleta non lo rivaluta dopo (revisione del 01/12: un 4 alleggerito e poi
     *                 detto 8 non toglieva più la seduta)
     */
    static List<Decision> today(LocalDate today, int condition, Worked worked, List<PainReport> pains,
            List<PainAdaptation.Planned> planned, Map<UUID, Set<BodyArea>> gymZones,
            Map<UUID, PlannedSessionEaseRepository.Ease> easedFor) {
        List<Decision> decisions = new ArrayList<>();
        if (!worked.any()) {
            return decisions;
        }
        for (PainAdaptation.Planned session : planned) {
            if (!today.equals(session.day())
                    || WeekRearranger.weightOf(session.kind(), session.sport()) == WeekRearranger.Weight.RACE) {
                continue;
            }
            boolean gym = session.sport() == SportType.STRENGTH;
            Set<BodyArea> loads = gym ? gymZones.getOrDefault(session.planId(), Set.of())
                    : PainAdaptation.loadedBy(session);
            int highest = 0;
            boolean fromPain = false;
            Set<BodyArea> deciding = EnumSet.noneOf(BodyArea.class);
            for (BodyArea area : loads) {
                int tired = equivalent(area, worked, condition);
                if (tired == 0) {
                    continue;
                }
                // In palestra il dolore lo legge la seduta (§115 B); e il dolore che l'ha già alleggerita non conta due volte.
                PlannedSessionEaseRepository.Ease already = easedFor.get(session.id());
                int hurts = gym ? 0 : pains.stream().filter(pain -> pain.area() == area)
                        .filter(pain -> !easedFor(already, pain))
                        .mapToInt(PainReport::intensity).max().orElse(0);
                int value = Math.max(tired, hurts);
                if (value > highest) {
                    highest = value;
                    deciding.clear();
                    fromPain = hurts > tired;
                }
                if (value == highest) {
                    deciding.add(area);
                }
            }
            decide(session, gym, highest, deciding, fromPain).ifPresent(decisions::add);
        }
        return decisions;
    }

    /**
     * Se la seduta è già stata alleggerita per questo dolore, e l'atleta non l'ha rivalutato dopo: allora non la decide di
     * nuovo. Un numero detto dopo l'alleggerimento (un 4 diventato 8) la decide come la prima volta.
     */
    static boolean easedFor(PlannedSessionEaseRepository.Ease ease, PainReport pain) {
        if (ease == null || ease.pain() == null || ease.pain().area() != pain.area() || ease.pain().side() != pain.side()) {
            return false;
        }
        return ease.easedAt() == null || pain.ratedAt() == null || !pain.ratedAt().isAfter(ease.easedAt());
    }

    private static java.util.Optional<Decision> decide(PainAdaptation.Planned session, boolean gym, int intensity,
            Set<BodyArea> zones, boolean fromPain) {
        return switch (PainAdaptation.Band.of(intensity)) {
            case MILD -> java.util.Optional.empty();
            case MODERATE -> {
                BigDecimal keeps = PainAdaptation.MODERATE_KEEPS;
                WeekRearrangementService.Step step = gym || PainAdaptation.alreadyEased(session, keeps) ? null
                        : PainAdaptation.reduced(session, keeps);
                yield step == null ? java.util.Optional.empty()
                        : java.util.Optional.of(new Decision(session, Action.EASE, step, zones, intensity, fromPain));
            }
            case SEVERE -> java.util.Optional.of(new Decision(session, Action.SKIP,
                    new WeekRearrangementService.Step("DROP", session.id(), session.day().toString(), session.km(), null,
                            null),
                    zones, intensity, fromPain));
        };
    }
}
