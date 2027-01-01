package app.myono.service;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.myono.service.SessionLoads.Intensity;
import app.myono.service.SessionLoads.Region;

/**
 * Cosa carica uno sport che l'app non ha, letto una volta dal nome che l'atleta ha scritto («Motocross»): i tre
 * distretti di {@link SessionLoads}, se una sua seduta è dura per il giorno dopo, e quanto è intenso in generale.
 *
 * <p>Nata il 14/11 dal motocross di Luca: ogni «Altro» caricava come la corsa (09/11), una seduta non dura era «legs
 * light», e il coach l'ha ripetuto - <i>«In motocross ti assicuro che è tutto tranne un carico leggero per le gambe, è
 * devastante»</i>. Il vocabolario è chiuso: il modello sceglie fra questi valori ({@link SportNameReader}), e
 * <b>i numeri li scrive Java</b>, qui.
 *
 * @param lower  quanto carica le gambe, o null per niente
 * @param upper  il busto
 * @param core   il core
 * @param hard   se una seduta di questo sport è dura per il giorno dopo, qualunque tipo abbia in calendario
 * @param effort l'intensità generale, mai null
 * @param byDistance se lo sport si misura in distanza, con il GPS (15/11, Luca: <i>«metti gps anche per motocross così uno
 *                   sa quanti km ha fatto [...] coach deve capire che sport è e applicare gps se ha senso»</i>): motocross,
 *                   enduro, ciclismo sì; padel, yoga, boxe no. Non entra in nessun conto del carico
 */
public record SportLoad(Intensity lower, Intensity upper, Intensity core, boolean hard, Effort effort,
        boolean byDistance) {

    /** Senza la distanza: la forma di prima del 15/11, per uno sport che non si misura col GPS. */
    public SportLoad(Intensity lower, Intensity upper, Intensity core, boolean hard, Effort effort) {
        this(lower, upper, core, hard, effort, false);
    }

    /**
     * L'intensità generale di uno sport, con il MET per calorie e carico e il peso di un'ora sulla «Condizione».
     *
     * <p>I numeri sono quelli delle due tabelle che l'app ha già, presi ai loro gradini e da rivedere con Davide: il MET
     * da {@link WorkoutEnergyEstimate#metFor} e dalle parole del modulo a mano (3,5 la camminata e la palestra, 6 il
     * nuoto e il trekking, 8 il circuito vigoroso di Hyrox e CrossFit, 10 il gradino più alto delle parole, lo squash);
     * il peso dell'ora da {@code WorkoutCost.typicalIntensity} (0,25 la camminata, 0,6 la bici, 1 un'ora dura).
     */
    public enum Effort {
        LIGHT(new BigDecimal("3.5"), 0.25), MODERATE(new BigDecimal("6.0"), 0.6), VIGOROUS(new BigDecimal("8.0"), 0.8),
        VERY_VIGOROUS(new BigDecimal("10.0"), 1.0);

        private final BigDecimal met;
        private final double hourCost;

        Effort(BigDecimal met, double hourCost) {
            this.met = met;
            this.hourCost = hourCost;
        }

        /** Il MET di un'ora di questo sport senza battito. */
        public BigDecimal met() {
            return met;
        }

        /** Quanto è dura un'ora per la «Condizione», 1 un'ora dura: la scala di {@code WorkoutCost.typicalIntensity}. */
        public double hourCost() {
            return hourCost;
        }
    }

    /** Senza l'intensità generale non è una lettura: Java non avrebbe un MET da darle. */
    public SportLoad {
        if (effort == null) {
            throw new IllegalArgumentException("a read sport always has its effort");
        }
    }

    /** Il carico di un distretto, o null per niente. */
    public Intensity of(Region region) {
        return switch (region) {
            case LOWER -> lower;
            case UPPER -> upper;
            case CORE -> core;
        };
    }

    /** Lo stesso carico nella forma che leggono il blocco del coach e il conflitto fra oggi e domani. */
    public SessionLoads.Load load() {
        Map<Region, Intensity> regions = new EnumMap<>(Region.class);
        for (Region region : Region.values()) {
            if (of(region) != null) {
                regions.put(region, of(region));
            }
        }
        return new SessionLoads.Load(regions, Map.of(), List.of(), true);
    }

    /**
     * What a session of it costs the days around it, for the week of a plan (01/01): a hard session leaves heavy every region it
     * loads at least moderately, the ones it {@link #wantsFresh}.
     */
    public SessionLoads.Load inAPlan() {
        Map<Region, Intensity> regions = new EnumMap<>(Region.class);
        regions.putAll(load().regions());
        if (hard) {
            wantsFresh().forEach(region -> regions.put(region, Intensity.HEAVY));
        }
        return new SessionLoads.Load(regions, Map.of(), List.of(), true);
    }

    /**
     * I distretti che una seduta dura di questo sport vuole freschi: quelli che carica almeno «medio». Un distretto
     * caricato leggero non è un motivo per dire che la palestra del giorno prima gli pesa.
     */
    public Set<Region> wantsFresh() {
        Set<Region> fresh = EnumSet.noneOf(Region.class);
        for (Region region : Region.values()) {
            Intensity level = of(region);
            if (level != null && level.ordinal() >= Intensity.MODERATE.ordinal()) {
                fresh.add(region);
            }
        }
        return fresh;
    }

    /** In una riga, per l'impronta dei riquadri: cambia quando la lettura arriva, e i commenti si riscrivono. */
    public String fingerprint() {
        return lower + "/" + upper + "/" + core + "/" + hard + "/" + effort;
    }
}
