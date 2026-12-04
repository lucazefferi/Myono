package app.myono.dto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.TrainingPlanBlockSet;

/**
 * I passi delle ripetute dal vivo (lotto 2 dei moduli in esecuzione, 12/10): ogni serie di ogni blocco della scheda, in
 * ordine - il riscaldamento, le ripetute, il defaticamento -, con la sua misura, il passo e il recupero dopo. La pagina li
 * scrive in un elenco nascosto che {@code intervals.js} legge, e il salvataggio manda un numero per passo, nello stesso
 * ordine.
 *
 * <p>L'impronta ({@link #print}) dice se la scheda e' ancora quella con cui si e' partiti: si salva con la copia sul
 * telefono, torna con il salvataggio, e il server la ricalcola sulla scheda di adesso. Una scheda cambiata a meta' - una
 * serie tolta da un'altra scheda del browser - ha passi che non combaciano piu' con i numeri del telefono: la seduta si salva
 * con i totali e senza le serie, invece di mettere un tempo sulla serie sbagliata.
 *
 * @param steps i passi, in ordine
 * @param print l'impronta della scheda: sedici cifre esadecimali dei passi
 */
public record RunSteps(List<Step> steps, String print) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public RunSteps {
        steps = steps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
    }

    /**
     * Il massimo dei passi che la pagina dal vivo prende: duecento serie sono piu' di qualunque seduta di corsa, e tengono il
     * corpo del salvataggio sotto il suo tetto. Una scheda piu' lunga si esegue con il tracker.
     */
    public static final int MOST_STEPS = 200;

    /**
     * Gli sport delle ripetute dal vivo: corsa e trail (Luca, 12/10), e dal 03/12 l'Hyrox (Luca: «Scheda Hyrox deve avere
     * esecuzione live come le ripetute coi blocchi e il tempo che cresce negli esercizi e m/tempo nei blocchi di corsa,
     * salvare gli intertempi»), dal 04/12 il CrossFit e l'OCR (Luca: «fai CrossFit e ocr»). Il nuoto resta al tracker.
     */
    public static final List<SportType> SPORTS = List.of(SportType.RUNNING, SportType.TRAIL, SportType.HYROX,
            SportType.CROSSFIT, SportType.OCR);

    /**
     * Gli sport in cui fra un blocco e l'altro non si aspetta START (03/12, Luca: il cambio «dentro il blocco dopo»): una
     * serie senza recupero passa subito alla dopo, e il tempo del cambio va alla serie dopo - come in gara, dove la Roxzone
     * corre con l'orologio. Dal 04/12 anche il CrossFit e l'OCR, dove gli esercizi di un WOD e gli ostacoli si fanno uno dopo
     * l'altro; un recupero scritto (il CrossFit lo ha) resta un recupero. Sono anche gli sport in cui un esercizio si chiude
     * con un tocco ({@link Step#byTap}) e un blocco di corsa si chiama «Corsa» ({@link Step#runs}).
     */
    public static final List<SportType> CONTINUOUS = List.of(SportType.HYROX, SportType.CROSSFIT, SportType.OCR);

    /**
     * Un passo: una serie di un blocco.
     *
     * @param kind      il tipo del blocco: riscaldamento, lavoro, recupero, defaticamento
     * @param block     il numero del blocco, da 1
     * @param set       il numero della serie nel blocco, da 1
     * @param sets      quante serie ha il blocco
     * @param work      il numero della ripetuta fra quelle di lavoro, da 1; 0 per gli altri tipi
     * @param distanceM i metri della serie, o null
     * @param durationS i secondi della serie, o null; con nessuno dei due la serie finisce quando lo dice l'atleta
     * @param target    il passo o la zona scritti, o null
     * @param recoveryS il recupero dopo la serie, in secondi, o null
     * @param recovery  come si recupera, dalla serie (V165, della serie dalla V179), o null quando la scheda non lo dice
     * @param recoveryM il recupero dopo la serie, in metri (V179), o null: la pagina li conta con il GPS come una serie a
     *                  distanza
     */
    public record Step(TrainingPlanBlock.Kind kind, int block, int set, int sets, int work, Integer distanceM,
            Integer durationS, String target, Integer recoveryS, TrainingPlanBlock.Recovery recovery, Integer recoveryM,
            HyroxStation station, String catalogId, boolean byTap, Role role) {

        /** Un passo senza ruolo: le prove e le schede di prima della V273. */
        public Step(TrainingPlanBlock.Kind kind, int block, int set, int sets, int work, Integer distanceM,
                Integer durationS, String target, Integer recoveryS, TrainingPlanBlock.Recovery recovery,
                Integer recoveryM, HyroxStation station, String catalogId, boolean byTap) {
            this(kind, block, set, sets, work, distanceM, durationS, target, recoveryS, recovery, recoveryM, station,
                    catalogId, byTap, Role.NONE);
        }

        /** Un passo con il recupero a tempo: le prove di prima della V179. */
        public Step(TrainingPlanBlock.Kind kind, int block, int set, int sets, int work, Integer distanceM,
                Integer durationS, String target, Integer recoveryS, TrainingPlanBlock.Recovery recovery) {
            this(kind, block, set, sets, work, distanceM, durationS, target, recoveryS, recovery, null);
        }

        /** Un passo di corsa: niente stazione né esercizio, e la misura la conta il GPS. */
        public Step(TrainingPlanBlock.Kind kind, int block, int set, int sets, int work, Integer distanceM,
                Integer durationS, String target, Integer recoveryS, TrainingPlanBlock.Recovery recovery,
                Integer recoveryM) {
            this(kind, block, set, sets, work, distanceM, durationS, target, recoveryS, recovery, recoveryM, null, null,
                    false);
        }

        /**
         * Se il passo e' una corsa in un allenamento di stazioni o di esercizi (04/12): niente stazione, niente esercizio, e
         * il GPS che conta. La pagina lo chiama «Corsa»; la finestra a tempo di un AMRAP, che finisce con il tocco, no.
         */
        public boolean runs() {
            return station == null && catalogId == null && !byTap;
        }

        /** Se dopo la serie c'e' un recupero, a tempo o a distanza. */
        public boolean recovers() {
            return recoveryS != null || recoveryM != null;
        }
    }

    /**
     * Che parte ha un passo in un AMRAP o in un EMOM (V273, 04/12, DA-FARE §40 lotto 4). {@code AMRAP}: la finestra, con
     * «Giro completato», che finisce allo scadere. {@code ROUND}: un blocco del giro dopo la finestra, che non si esegue da solo
     * - si ripete dentro la finestra - e si salva fatto quanto i giri. {@code EMOM}: il minuto, in cui il tocco dice fatto e il
     * resto è riposo fino allo scadere.
     */
    public enum Role {
        NONE, AMRAP, ROUND, EMOM
    }

    /** Quante sono le ripetute di lavoro: «2 di 4». */
    public int workCount() {
        return (int) steps.stream().filter(step -> step.work() > 0).count();
    }

    /**
     * I passi di una scheda, o niente quando non si esegue dal vivo: uno sport che non e' corsa o trail, nessuna serie, o
     * piu' di {@link #MOST_STEPS}.
     */
    public static Optional<RunSteps> of(TrainingPlan plan) {
        if (plan == null || !SPORTS.contains(plan.getSport())) {
            return Optional.empty();
        }
        List<Step> steps = new ArrayList<>();
        int work = 0;
        int block = 0;
        boolean taps = CONTINUOUS.contains(plan.getSport());
        boolean crossfit = plan.getSport() == SportType.CROSSFIT;
        // Il giro di un AMRAP (V273): i blocchi dopo la finestra, dello stesso tipo, fino a un blocco con un suo segno del tempo.
        TrainingPlanBlock.Kind roundOf = null;
        for (TrainingPlanBlock planned : plan.getBlocks()) {
            block++;
            List<TrainingPlanBlockSet> sets = planned.getSets();
            TrainingPlanBlock.Timing timing = taps ? planned.getTiming() : null;
            Role role;
            if (timing == TrainingPlanBlock.Timing.AMRAP) {
                role = Role.AMRAP;
                roundOf = planned.getKind();
            } else if (timing == null && roundOf != null && planned.getKind() == roundOf) {
                role = Role.ROUND;
            } else {
                role = timing == TrainingPlanBlock.Timing.EMOM ? Role.EMOM : Role.NONE;
                roundOf = null;
            }
            // Una stazione o un esercizio dell'Hyrox (03/12), e un esercizio o un ostacolo del CrossFit e dell'OCR (04/12), finisce
            // con un tocco e il tempo che cresce - o al suo tempo, se ne ha uno: i metri di una slitta o di uno SkiErg il GPS
            // non li conta. Restano nel passo scritto, con le ripetute e i chili («25 m · 101 kg»).
            boolean named = taps && (planned.getStation() != null || planned.getCatalogId() != null);
            for (int index = 0; index < sets.size(); index++) {
                TrainingPlanBlock.SetPlan set = sets.get(index).plan();
                // Nel CrossFit un blocco a tempo senza esercizio è la finestra di un AMRAP (la regola di BlockRow.runs): niente
                // GPS, e finisce al suo tempo. A metri è una corsa, come nell'Hyrox e nell'OCR.
                boolean byTap = named || crossfit && set.distanceM() == null || role == Role.AMRAP;
                // I blocchi del giro di un AMRAP (V273) non sono ripetute a sé: non hanno la loro tacca.
                boolean isWork = planned.getKind() == TrainingPlanBlock.Kind.WORK && role != Role.ROUND;
                steps.add(new Step(planned.getKind(), block, index + 1, sets.size(), isWork ? ++work : 0,
                        byTap ? null : set.distanceM(), set.durationS(), byTap ? said(set) : set.target(),
                        set.recoveryS(), set.recoveryMode(), set.recoveryM(), planned.getStation(),
                        planned.getCatalogId(), byTap, role));
            }
        }
        if (steps.isEmpty() || steps.size() > MOST_STEPS) {
            return Optional.empty();
        }
        return Optional.of(new RunSteps(List.copyOf(steps), printOf(steps)));
    }

    /**
     * Quello che una stazione chiede, in una riga (03/12): i metri, le ripetute e i chili, e il passo scritto - «25 m · 101
     * kg», «50 × 4 kg», «500 m · facile». Al più quaranta caratteri, come il passo di una serie.
     */
    static String said(TrainingPlanBlock.SetPlan set) {
        List<String> parts = new ArrayList<>();
        if (set.distanceM() != null) {
            parts.add(set.distanceM() + " m");
        }
        String load = BlockFields.load(set.reps(), set.weightKg());
        if (load != null) {
            parts.add(load);
        }
        if (set.target() != null && !set.target().isBlank()) {
            parts.add(set.target().strip());
        }
        String said = String.join(" · ", parts);
        return said.isEmpty() ? null : said.length() > 40 ? said.substring(0, 40) : said;
    }

    /**
     * L'impronta: SHA-256 dei passi scritti uno per riga, tagliato a 64 bit. Solo quello che decide come si corre e dove va un
     * numero - tipo, misura, recupero -; il passo scritto e il nome no, perche' cambiarli non sposta niente. I metri del
     * recupero (V179) entrano solo quando ci sono: le impronte delle schede di prima restano quelle, e una corsa partita
     * prima del rilascio si salva con le sue serie.
     */
    static String printOf(List<Step> steps) {
        StringBuilder text = new StringBuilder();
        for (Step step : steps) {
            text.append(step.kind()).append('|').append(step.block()).append('|').append(step.set()).append('|')
                    .append(step.distanceM()).append('|').append(step.durationS()).append('|').append(step.recoveryS());
            if (step.recoveryM() != null) {
                text.append("|m").append(step.recoveryM());
            }
            // Il ruolo in un AMRAP o in un EMOM (V273) decide dove vanno i giri: entra solo quando c'è, e le impronte delle schede
            // di prima restano quelle.
            if (step.role() != null && step.role() != Role.NONE) {
                text.append("|").append(step.role());
            }
            text.append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", impossible);
        }
    }
}
