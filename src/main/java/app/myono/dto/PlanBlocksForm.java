package app.myono.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Il modulo di una scheda a blocchi: il nome e tutti i blocchi, mandati insieme dal salva in fondo (V149, DA-FARE §37
 * L1).
 *
 * <p>Ogni numero arriva come testo, come nel modulo della palestra ({@code PlanSaveForm}): un decimale scritto a meta'
 * non diventa un errore di binding che butta la richiesta, e la forma la guarda il server ({@link BlockFields}).
 *
 * <p><b>Ogni riga porta l'id del suo blocco</b>, e il servizio scrive per id, mai per posizione: un blocco aggiunto da
 * un'altra scheda aperta fra la resa e l'invio non sposta i numeri sul blocco accanto. Un id che la scheda non ha si
 * ignora. Le serie di un blocco invece si scrivono per posizione (V157): sono tutte nella sua carta, e la carta le manda
 * tutte.
 */
public class PlanBlocksForm {

    /**
     * Dove il server ha rifiutato i blocchi, o null (19/10): il blocco, la sessione e quello che c'era scritto, sotto la frase.
     * Non è un campo del modulo - niente setter, quindi nessuna richiesta lo scrive - ma lo mette il servizio che rifiuta.
     */
    private BlockFields.Where refusedAt;

    public BlockFields.Where getRefusedAt() {
        return refusedAt;
    }

    /** Il servizio segna dove ha rifiutato; null lascia com'era. */
    public void refuse(BlockFields.Where where) {
        if (where != null) {
            this.refusedAt = where;
        }
    }

    private String name;
    private String sport;

    /** The sport's name as the athlete wrote it, for a card of another sport (V285); ignored on any other card. */
    private String sportName;

    public String getSportName() {
        return sportName;
    }

    public void setSportName(String sportName) {
        this.sportName = sportName;
    }

    /**
     * Se le righe vengono da una foto letta (06/12, V275): un campo nascosto che il controller mette solo dopo una lettura
     * riuscita, perché «Scegli la scheda» la metta fra le importate. Lo scrive il mittente, quindi decide solo il gruppo in
     * cui la scheda si vede: nessun permesso e nessun dato di un altro dipende da lui.
     */
    private boolean imported;

    public boolean isImported() {
        return imported;
    }

    public void setImported(boolean imported) {
        this.imported = imported;
    }
    private List<BlockRow> blocks = new ArrayList<>();
    private List<UUID> picked = new ArrayList<>();

    /**
     * I blocchi spuntati sulla scheda salvata, per «Duplica» (26/10): gli id, che il servizio cerca nella scheda. Senza il
     * comando non dicono niente: la spunta parte con ogni salvataggio, e non si salva.
     */
    public List<UUID> getPicked() {
        return picked;
    }

    public void setPicked(List<UUID> picked) {
        // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
        this.picked = picked == null ? null : new java.util.ArrayList<>(picked);
    }

    /** L'id dello sport scelto fra le pastiglie in cima ({@code RUNNING}); null quando la pagina non lo manda. */
    public String getSport() {
        return sport;
    }

    public void setSport(String sport) {
        this.sport = sport;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<BlockRow> getBlocks() {
        return blocks;
    }

    public void setBlocks(List<BlockRow> blocks) {
        // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
        this.blocks = blocks == null ? null : new java.util.ArrayList<>(blocks);
    }

    /**
     * The saved blocks of a card as the rows a page shows (the saved card's page, and since 16/12 the plan's proposal): the
     * exercise a block names comes back with the catalogue's name, so saving without touching anything changes nothing.
     *
     * @param exerciseName the catalogue's name of an exercise id, in the page's language
     */
    public static List<BlockRow> rowsOf(List<PlanBlockView> blocks, java.util.function.Function<String, String> exerciseName) {
        List<BlockRow> rows = new ArrayList<>();
        for (PlanBlockView block : blocks) {
            BlockRow row = new BlockRow();
            row.setId(block.id());
            row.setKind(block.kind().name());
            row.setMeasure(block.mode().name());
            row.setStation(block.station() == null ? null : block.station().name());
            row.naming(exerciseName.apply(block.catalogId()), block.catalogId());
            row.setRecoveryMeasure(block.recoveryMeasure() == null ? null : block.recoveryMeasure().name());
            row.timed(block.timing());
            row.told(block.title(), block.how());
            for (PlanBlockView.SetView set : block.sets()) {
                SetRow typedSet = new SetRow();
                typedSet.setAmount(set.amountForInput());
                typedSet.setTarget(set.target());
                typedSet.setRecovery(set.recoveryForInput());
                typedSet.setRecoveryMode(set.recoveryMode() == null ? null : set.recoveryMode().name());
                typedSet.setReps(set.repsForInput());
                typedSet.setKg(set.kgForInput());
                row.getSets().add(typedSet);
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * Un blocco come e' scritto nei campi: il tipo, la misura delle serie («Distanza | Tempo»), la stazione di Hyrox o
     * l'esercizio del catalogo (V251), la
     * misura dei recuperi («Il recupero si misura a», V179) e le serie, una riga per serie (V157) con la sua riga di
     * recupero sotto.
     */
    public static class BlockRow {
        private UUID id;
        private String kind;
        private String measure;
        private String station;
        private String exercise;
        private String catalogId;
        private String title;
        private String how;
        private String recoveryMeasure;
        private String timing;
        private List<SetRow> sets = new ArrayList<>();

        /**
         * Un blocco tutto uguale, scritto come lo scriverebbe l'atleta: {@code repeats} serie della stessa misura, con il
         * recupero fra l'una e l'altra (sull'ultima no, se sono piu' di una). Lo usano i modelli di Myono e la lettura di
         * una foto, che dicono un blocco cosi': «6 × 1000 m a 4:30/km, recupero 1:30».
         *
         * @param metres  i metri di ogni serie, o null per un blocco a tempo
         * @param seconds il tempo di ogni serie, se il blocco non ha metri
         */
        public static BlockRow uniform(app.myono.model.TrainingPlanBlock.Kind kind, int repeats, Integer metres,
                Integer seconds, String target, Integer recoveryS, String station) {
            BlockRow row = new BlockRow();
            row.setKind(kind.name());
            row.setMeasure(metres == null && seconds != null ? "TIME" : "DISTANCE");
            row.setStation(station);
            int count = Math.max(1, repeats);
            for (int n = 1; n <= count; n++) {
                SetRow set = new SetRow();
                set.setAmount(metres != null ? String.valueOf(metres) : BlockFields.clock(seconds));
                set.setTarget(target);
                set.setRecovery(n < count || count == 1 ? BlockFields.clock(recoveryS) : "");
                row.getSets().add(set);
            }
            return row;
        }

        /**
         * Le stesse serie con le ripetizioni e i chili (V272): quelli che il catalogo dice per una stazione o un movimento,
         * scritti come li scriverebbe l'atleta («50», «6», «22,5»). Null lascia la casella vuota.
         */
        public BlockRow loaded(Integer reps, java.math.BigDecimal kg) {
            for (SetRow set : sets) {
                set.setReps(reps == null ? null : String.valueOf(reps));
                set.setKg(kg == null ? null : kg.stripTrailingZeros().toPlainString().replace('.', ','));
            }
            return this;
        }

        /** Il recupero di ogni serie, anche dell'ultima (il catalogo lo dice dopo ogni passo): «1:30». */
        public BlockRow recovering(Integer recoveryS) {
            for (SetRow set : sets) {
                set.setRecovery(BlockFields.clock(recoveryS));
            }
            return this;
        }

        /**
         * Se le serie si contano a ripetizioni e si caricano a chili, da quello che c'è scritto: la regola di
         * {@link app.myono.model.TrainingPlanBlock#takesLoad}, con l'esercizio scritto e non ancora riconosciuto. Decide la
         * riga «Rip · kg» quando la pagina si apre; poi la cambia lo script.
         */
        public boolean takesLoad() {
            for (app.myono.model.HyroxStation one : app.myono.model.HyroxStation.values()) {
                if (one.name().equals(station)) {
                    return one.takesLoad();
                }
            }
            return exercise != null && !exercise.isBlank();
        }

        /**
         * La chiave del nome di {@code row} sulla carta della creazione: la regola di {@link BlockFields#titleKey}, quella
         * del tracker e di «Riordina», letta da quello che c'è scritto nel modulo. {@code row} nullo è lo stampo che lo
         * script clona: un lavoro vuoto. Un tipo o una stazione che non si leggono valgono «lavoro» e «nessuna»: è un
         * titolo, e il rifiuto lo dà il salvataggio.
         */
        public static String titleKeyOf(BlockRow row, app.myono.model.SportType sport) {
            app.myono.model.TrainingPlanBlock.Kind kind = app.myono.model.TrainingPlanBlock.Kind.WORK;
            app.myono.model.HyroxStation station = null;
            if (row != null) {
                for (app.myono.model.TrainingPlanBlock.Kind one : app.myono.model.TrainingPlanBlock.Kind.values()) {
                    kind = one.name().equals(row.kind) ? one : kind;
                }
                for (app.myono.model.HyroxStation one : app.myono.model.HyroxStation.values()) {
                    station = one.name().equals(row.station) ? one : station;
                }
            }
            return BlockFields.titleKey(kind, row == null ? 1 : row.sets.size(), station, sport);
        }

        public UUID getId() {
            return id;
        }

        /** The block's name, on a card of another sport (V285). */
        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        /** How the block is done, in words, on a card of another sport (V285). */
        public String getHow() {
            return how;
        }

        public void setHow(String how) {
            this.how = how;
        }

        /** The same block with its words: a block of another sport written by Myono. */
        public BlockRow told(String title, String how) {
            this.title = title;
            this.how = how;
            return this;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getKind() {
            return kind;
        }

        public void setKind(String kind) {
            this.kind = kind;
        }

        /** {@code DISTANCE} o {@code TIME}, la pastiglia scelta; un altro valore e' la distanza. */
        public String getMeasure() {
            return measure;
        }

        public void setMeasure(String measure) {
            this.measure = measure;
        }

        /** Se le serie si misurano a tempo: la colonna «Tempo» al posto di «Metri». */
        public boolean byTime() {
            return "TIME".equals(measure);
        }

        /**
         * In cosa si misurano i recuperi delle serie (V179): {@code DISTANCE} o {@code TIME}, la pastiglia scelta; un altro
         * valore, o nessuno, e' il tempo, come i recuperi di prima.
         */
        public String getRecoveryMeasure() {
            return recoveryMeasure;
        }

        public void setRecoveryMeasure(String recoveryMeasure) {
            this.recoveryMeasure = recoveryMeasure;
        }

        /** Se i recuperi si misurano a distanza: la riga «REC» dice metri e non tempo. */
        public boolean recoversByDistance() {
            return "DISTANCE".equals(recoveryMeasure);
        }

        /**
         * L'esercizio del catalogo che il blocco nomina, col suo nome com'è scritto nel campo («Thruster con bilanciere»):
         * il servizio lo riconosce dal catalogo ({@code TrainingPlanService}), e un nome che non c'è rifiuta il
         * salvataggio. Vuoto per nessuno.
         */
        public String getExercise() {
            return exercise;
        }

        /** AMRAP, EMOM o vuoto (V273): come si usa il tempo del blocco; il servizio legge solo i due valori. */
        public String getTiming() {
            return timing;
        }

        public void setTiming(String timing) {
            this.timing = timing;
        }

        /** Lo stesso blocco con il suo segno del tempo: per chi scrive le righe da un allenamento del catalogo. */
        public BlockRow timed(app.myono.model.TrainingPlanBlock.Timing timing) {
            this.timing = timing == null ? null : timing.name();
            return this;
        }

        public void setExercise(String exercise) {
            this.exercise = exercise;
        }

        /** Lo stesso blocco, con l'esercizio che nomina: per chi scrive le righe da un allenamento del catalogo. */
        public BlockRow naming(String exerciseName) {
            this.exercise = exerciseName;
            return this;
        }

        /**
         * Lo stesso blocco, con l'esercizio che nomina e il suo id nel catalogo: la riga ne mostra l'immagine. L'id non ha un
         * setter, quindi non arriva dal modulo: lo scrive solo chi conosce l'esercizio (il catalogo, la scheda salvata).
         */
        public BlockRow naming(String exerciseName, String catalogId) {
            this.exercise = exerciseName;
            this.catalogId = catalogId;
            return this;
        }

        /**
         * L'esercizio del catalogo di cui la riga mostra l'immagine (03/12, Luca: «per le stazioni nome esercizio con foto da
         * db di esercizi»): la stazione, che è un esercizio del catalogo, o l'esercizio che il blocco nomina. Null per una
         * corsa, o per un nome scritto a mano che il salvataggio non ha ancora riconosciuto.
         */
        public String photoId() {
            app.myono.model.HyroxStation named = stationOrNull();
            return named != null ? named.exerciseId() : catalogId;
        }

        /**
         * Le caselle che il blocco non ha, come classi sulla carta (03/12, «cosa sono quei box vuoti?»): una stazione di
         * Hyrox dice le sue ({@link app.myono.model.HyroxStation}), e il foglio di stile nasconde le altre. Vuoto per tutto
         * il resto: lì decide ancora {@link #takesLoad}. Lo script le riscrive quando si cambia stazione.
         */
        public String missingFields() {
            app.myono.model.HyroxStation named = stationOrNull();
            if (named != null || exercise == null || exercise.isBlank()) {
                return missingFieldsOf(named);
            }
            return exerciseFields(said(SetRow::getAmount), said(SetRow::getReps), said(SetRow::getKg));
        }

        private boolean said(java.util.function.Function<SetRow, String> box) {
            return sets.stream().anyMatch(set -> set != null && !blank(box.apply(set)).isEmpty());
        }

        /**
         * Le caselle di un blocco che nomina un esercizio del catalogo (CrossFit, OCR, e l'Hyrox fuori dalle stazioni; 03/12,
         * Luca: «Ovviamente tutto anche per CrossFit e ocr»): niente passo, e sulla riga della serie i numeri che il blocco
         * dice - i metri o il tempo (una remata, un EMOM), le ripetizioni, i chili -, tre colonne quando li dice tutti.
         * Un esercizio che non dice ancora niente ha ripetizioni e chili, le caselle di un movimento.
         */
        public static String exerciseFields(boolean amount, boolean reps, boolean kilos) {
            if (!amount && !reps && !kilos) {
                reps = true;
                kilos = true;
            }
            List<String> fields = new ArrayList<>(List.of("has-exercise", "single-row", "no-pace"));
            if (amount && reps && kilos) {
                fields.add("three-numbers");
            }
            if (!amount) {
                fields.add("no-amount");
            }
            if (!reps) {
                fields.add("no-reps");
            }
            if (!kilos) {
                fields.add("no-kg");
            }
            return String.join(" ", fields);
        }

        /**
         * Se il blocco è una corsa nell'Hyrox o nell'OCR: niente stazione e niente esercizio, a metri o a tempo (04/12, Luca: «I
         * blocchi di corsa possono essere anche a tempo non solo in metri»). È quello che «Nascondi blocchi di corsa» toglie
         * dalla vista (Luca: «così utente può vedere solo le stazioni»); lo script la rifà quando cambia la stazione o
         * l'esercizio (app.js, markLoad). Nel CrossFit un blocco a tempo senza esercizio è la finestra di un AMRAP, e lì il
         * bottone non c'è.
         */
        public boolean runs() {
            return blank(station).isEmpty() && blank(exercise).isEmpty();
        }

        /**
         * Le caselle che una stazione non ha, e {@code has-station}, che toglie il campo «Esercizio» (un blocco ha un nome
         * solo): le stesse classi di {@link #missingFields}, che lo script legge dall'opzione scelta. Vuoto senza stazione.
         */
        public static String missingFieldsOf(app.myono.model.HyroxStation named) {
            if (named == null) {
                return "";
            }
            List<String> missing = new ArrayList<>();
            missing.add("has-station");
            if (named.takesLoad()) {
                missing.add("single-row");
            }
            if (!named.takesAmount()) {
                missing.add("no-amount");
            }
            if (!named.takesPace()) {
                missing.add("no-pace");
            }
            if (!named.takesReps()) {
                missing.add("no-reps");
            }
            if (!named.takesKilos()) {
                missing.add("no-kg");
            }
            return String.join(" ", missing);
        }

        private app.myono.model.HyroxStation stationOrNull() {
            for (app.myono.model.HyroxStation one : app.myono.model.HyroxStation.values()) {
                if (one.name().equals(station)) {
                    return one;
                }
            }
            return null;
        }

        public String getStation() {
            return station;
        }

        public void setStation(String station) {
            this.station = station;
        }

        /** Se le serie dicono tutte la stessa misura e lo stesso passo: il sommario dice «6 × 1000 m» e non «6 serie». */
        public boolean uniform() {
            SetRow first = sets.isEmpty() ? null : sets.get(0);
            return first == null || sets.stream().allMatch(set -> set != null
                    && java.util.Objects.equals(blank(set.getAmount()), blank(first.getAmount()))
                    && java.util.Objects.equals(blank(set.getTarget()), blank(first.getTarget()))
                    && java.util.Objects.equals(blank(set.getReps()), blank(first.getReps()))
                    && java.util.Objects.equals(blank(set.getKg()), blank(first.getKg())));
        }

        /**
         * Le ripetizioni e i chili della prima serie come si leggono nel sommario della carta (V272): «50 × 6 kg», «20 rip.»,
         * «152 kg»; null quando il blocco non li prende o non ce ne sono. La stessa forma di {@link BlockFields#load}, dai
         * campi come sono scritti.
         */
        public String loadSaid() {
            SetRow first = sets.isEmpty() ? null : sets.get(0);
            if (first == null || !takesLoad()) {
                return null;
            }
            String reps = blank(first.getReps());
            String kg = blank(first.getKg());
            String kilos = kg.isEmpty() ? null : kg + " kg";
            if (reps.isEmpty()) {
                return kilos;
            }
            return kilos == null ? reps + " rip." : reps + " × " + kilos;
        }

        private static String blank(String value) {
            return value == null ? "" : value.strip();
        }

        public List<SetRow> getSets() {
            return sets;
        }

        public void setSets(List<SetRow> sets) {
            // A copy, still a list that grows: Spring and the page add rows to it (13/11, SpotBugs EI_EXPOSE_REP2).
            this.sets = sets == null ? null : new java.util.ArrayList<>(sets);
        }
    }

    /**
     * Una serie come e' scritta: la misura (metri o tempo, secondo il blocco), il passo, nei blocchi che le prendono le
     * ripetizioni e i chili (V272), e nella riga sotto il recupero (secondi o metri, secondo il blocco) e come si fa (V179:
     * STANDING, WALKING, JOGGING, o vuoto per «non detto»).
     */
    public static class SetRow {
        private String amount;
        private String target;
        private String recovery;
        private String recoveryMode;
        private String reps;
        private String kg;

        /** Le ripetizioni come sono scritte (V272): solo nei blocchi che le prendono, una stazione o un esercizio. */
        public String getReps() {
            return reps;
        }

        public void setReps(String reps) {
            this.reps = reps;
        }

        /** I chili come sono scritti, con la virgola (V272). */
        public String getKg() {
            return kg;
        }

        public void setKg(String kg) {
            this.kg = kg;
        }

        public String getAmount() {
            return amount;
        }

        public void setAmount(String amount) {
            this.amount = amount;
        }

        public String getTarget() {
            return target;
        }

        public void setTarget(String target) {
            this.target = target;
        }

        public String getRecovery() {
            return recovery;
        }

        public void setRecovery(String recovery) {
            this.recovery = recovery;
        }

        public String getRecoveryMode() {
            return recoveryMode;
        }

        public void setRecoveryMode(String recoveryMode) {
            this.recoveryMode = recoveryMode;
        }
    }
}
