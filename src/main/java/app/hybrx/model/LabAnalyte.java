package app.hybrx.model;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Gli esami che Hybrx riconosce per nome, e il gruppo in cui la pagina «Le tue analisi» li mette (25/10).
 *
 * <p><b>Perché un catalogo.</b> Lo storico di un valore tiene insieme lo stesso esame fra un referto e l'altro, e due
 * laboratori lo chiamano in due modi: «Ferritina», «FERRITINA SIERICA», «S-Ferritina», «Ferritin». Senza una chiave
 * comune ogni referto aprirebbe un grafico suo, di un punto solo. La chiave la trova Java ({@link #recognise}), dalle
 * parole del nome: è la regola di {@code src/main/java/app/hybrx/service/CLAUDE.md}, prima Java, poi il modello. Il modello entra quando Java
 * non trova niente: sceglie una chiave dallo stesso elenco, e una chiave che non è nell'elenco non vale
 * ({@code LabService.keyOf}). Un esame che nessuno dei due riconosce ha la chiave del suo nome ({@code x-}, vedi
 * {@link #ownKey}), e il grafico c'è lo stesso finché il laboratorio lo chiama allo stesso modo.
 *
 * <p><b>Come si riconosce.</b> Il nome si riduce (minuscole, niente accenti, solo lettere e cifre) e vince il sinonimo
 * più lungo che ci sta dentro a parole intere: «colesterolo hdl» contiene «colesterolo» e «colesterolo hdl», e vince il
 * secondo. Un sinonimo che comincia con {@code =} vale solo per il nome intero: «bilirubina» è la totale, ma
 * «bilirubina diretta» non lo è; «k» è il potassio, ma non dentro «vitamina k». Uno che comincia con {@code !} è il
 * codice del laboratorio («PDW», «MPV», «RDW-SD»), e vince su ogni parola: «PDW-Distribuzione Piastrine» non sono le
 * piastrine (25/10, l'emocromo di un referto vero).
 *
 * <p><b>La chiave non è solo il nome</b> ({@link #keyOf}): lo stesso nome nelle urine è un altro esame (la sua chiave
 * comincia con {@link #URINE_PREFIX}, e il suo gruppo è {@link Category#URINE}), e la formula leucocitaria in
 * percentuale è un altro esame del conteggio («Neutrofili %» e «Neutrofili #»). Senza, l'emoglobina delle urine
 * (0,06 mg/dl) finiva sulla curva dell'emoglobina del sangue, convertita in 15700 mg/dl (25/10). I nomi dei referti
 * veri, con la chiave che devono avere, sono in {@code src/test/resources/lab-names/nomi-dei-laboratori.txt}.
 *
 * <p>L'id è la colonna {@code lab_values.analyte}: non si rinomina, o lo storico di prima si stacca da quello di dopo.
 * Una voce nuova si aggiunge in fondo al suo gruppo, con il suo id per sempre.
 */
public enum LabAnalyte {

    FERRITIN("ferritin", Category.IRON, "ferritina", "ferritin"),
    IRON("iron", Category.IRON, "sideremia", "=ferro", "ferro sierico", "iron", "serum iron"),
    TRANSFERRIN("transferrin", Category.IRON, "transferrina", "transferrin"),
    TRANSFERRIN_SATURATION("transferrin-saturation", Category.IRON, "saturazione della transferrina",
            "saturazione transferrina", "tsat", "transferrin saturation"),

    HEMOGLOBIN("hemoglobin", Category.BLOOD_COUNT, "emoglobina", "=hb", "=hgb", "hemoglobin", "haemoglobin"),
    HEMATOCRIT("hematocrit", Category.BLOOD_COUNT, "ematocrito", "=hct", "hematocrit", "haematocrit"),
    RED_CELLS("red-cells", Category.BLOOD_COUNT, "globuli rossi", "eritrociti", "=rbc", "red blood cells", "red cells"),
    WHITE_CELLS("white-cells", Category.BLOOD_COUNT, "globuli bianchi", "leucociti", "=wbc", "white blood cells", "white cells"),
    PLATELETS("platelets", Category.BLOOD_COUNT, "piastrine", "=plt", "platelets"),
    MCV("mcv", Category.BLOOD_COUNT, "!mcv", "volume corpuscolare medio"),
    MCH("mch", Category.BLOOD_COUNT, "!mch", "contenuto emoglobinico medio", "emoglobina corpuscolare media"),
    MCHC("mchc", Category.BLOOD_COUNT, "!mchc", "concentrazione emoglobinica corpuscolare media"),
    RDW("rdw", Category.BLOOD_COUNT, "!rdw", "!rdw cv"),
    NEUTROPHILS("neutrophils", Category.BLOOD_COUNT, "neutrofili", "neutrophils"),
    LYMPHOCYTES("lymphocytes", Category.BLOOD_COUNT, "linfociti", "lymphocytes"),
    RETICULOCYTES("reticulocytes", Category.BLOOD_COUNT, "reticolociti", "reticulocytes"),
    RDW_SD("rdw-sd", Category.BLOOD_COUNT, "!rdw sd"),
    PDW("pdw", Category.BLOOD_COUNT, "!pdw"),
    MPV("mpv", Category.BLOOD_COUNT, "!mpv", "volume piastrinico medio"),
    P_LCR("p-lcr", Category.BLOOD_COUNT, "!p lcr"),
    MONOCYTES("monocytes", Category.BLOOD_COUNT, "monociti", "monocytes"),
    EOSINOPHILS("eosinophils", Category.BLOOD_COUNT, "eosinofili", "eosinophils"),
    BASOPHILS("basophils", Category.BLOOD_COUNT, "basofili", "basophils"),
    NEUTROPHILS_PERCENT("neutrophils-pct", Category.BLOOD_COUNT),
    LYMPHOCYTES_PERCENT("lymphocytes-pct", Category.BLOOD_COUNT),
    MONOCYTES_PERCENT("monocytes-pct", Category.BLOOD_COUNT),
    EOSINOPHILS_PERCENT("eosinophils-pct", Category.BLOOD_COUNT),
    BASOPHILS_PERCENT("basophils-pct", Category.BLOOD_COUNT),

    GLUCOSE("glucose", Category.METABOLISM, "glicemia", "glucosio", "glucose"),
    HBA1C("hba1c", Category.METABOLISM, "emoglobina glicata", "emoglobina glicosilata", "hb glicata",
            "hb glicosilata", "hba1c", "glycated hemoglobin"),
    INSULIN("insulin", Category.METABOLISM, "insulina", "insulin"),
    URIC_ACID("uric-acid", Category.METABOLISM, "acido urico", "uricemia", "uric acid"),

    CHOLESTEROL("cholesterol", Category.LIPIDS, "colesterolo totale", "=colesterolo", "total cholesterol",
            "=cholesterol"),
    HDL("hdl", Category.LIPIDS, "colesterolo hdl", "hdl", "hdl cholesterol"),
    LDL("ldl", Category.LIPIDS, "colesterolo ldl", "ldl", "ldl cholesterol"),
    TRIGLYCERIDES("triglycerides", Category.LIPIDS, "trigliceridi", "triglycerides"),

    AST("ast", Category.LIVER, "ast", "got", "aspartato aminotransferasi"),
    ALT("alt", Category.LIVER, "alt", "gpt", "alanina aminotransferasi"),
    GGT("ggt", Category.LIVER, "ggt", "gamma gt", "gamma glutamil transferasi", "gamma glutamiltransferasi"),
    BILIRUBIN("bilirubin", Category.LIVER, "bilirubina totale", "bilirubinemia totale", "=bilirubina", "=bilirubinemia",
            "total bilirubin", "=bilirubin"),
    ALKALINE_PHOSPHATASE("alkaline-phosphatase", Category.LIVER, "fosfatasi alcalina", "=alp",
            "alkaline phosphatase"),
    // 30/10: la diretta e l'indiretta finivano sulla totale (keyOf). «Non coniugata» è più lunga, e vince.
    BILIRUBIN_DIRECT("bilirubin-direct", Category.LIVER, "bilirubina diretta", "bilirubinemia diretta",
            "bilirubina coniugata", "direct bilirubin", "bilirubin direct", "conjugated bilirubin"),
    BILIRUBIN_INDIRECT("bilirubin-indirect", Category.LIVER, "bilirubina indiretta", "bilirubinemia indiretta",
            "bilirubina non coniugata", "indirect bilirubin", "bilirubin indirect", "unconjugated bilirubin"),

    CREATININE("creatinine", Category.KIDNEY, "creatinina", "creatininemia", "creatinine"),
    UREA("urea", Category.KIDNEY, "urea", "azotemia", "=bun"),
    EGFR("egfr", Category.KIDNEY, "egfr", "filtrato glomerulare"),

    CK("ck", Category.MUSCLE, "=ck", "=cpk", "creatinchinasi", "creatina chinasi", "creatin chinasi",
            "creatine kinase"),
    LDH("ldh", Category.MUSCLE, "ldh", "lattato deidrogenasi", "lactate dehydrogenase"),

    VITAMIN_D("vitamin-d", Category.VITAMINS, "vitamina d", "vitamina d3", "25 oh vitamina d", "25 oh",
            "25 idrossi vitamina d", "vitamin d"),
    VITAMIN_B12("vitamin-b12", Category.VITAMINS, "vitamina b12", "cobalamina", "vitamin b12"),
    FOLATE("folate", Category.VITAMINS, "folati", "acido folico", "folato", "folate"),
    MAGNESIUM("magnesium", Category.VITAMINS, "magnesio", "magnesemia", "magnesium"),
    CALCIUM("calcium", Category.VITAMINS, "calcio", "calcemia", "calcium"),

    SODIUM("sodium", Category.ELECTROLYTES, "sodio", "sodiemia", "natremia", "sodium", "=na"),
    POTASSIUM("potassium", Category.ELECTROLYTES, "potassio", "potassiemia", "kaliemia", "potassium", "=k"),

    TSH("tsh", Category.HORMONES, "tsh"),
    FT4("ft4", Category.HORMONES, "ft4", "tiroxina libera", "free t4"),
    FT3("ft3", Category.HORMONES, "ft3", "triiodotironina libera", "free t3"),
    TESTOSTERONE("testosterone", Category.HORMONES, "=testosterone", "testosterone totale", "total testosterone"),
    CORTISOL("cortisol", Category.HORMONES, "cortisolo", "cortisolemia", "cortisol"),
    LH("lh", Category.HORMONES, "luteotropina", "ormone luteinizzante", "=lh", "luteinizing hormone"),
    FSH("fsh", Category.HORMONES, "follitropina", "ormone follicolo stimolante", "=fsh",
            "follicle stimulating hormone"),
    PROLACTIN("prolactin", Category.HORMONES, "prolattina", "=prl", "prolactin"),

    CRP("crp", Category.INFLAMMATION, "=pcr", "proteina c reattiva", "=crp", "c reactive protein"),
    ESR("esr", Category.INFLAMMATION, "=ves", "velocita di eritrosedimentazione", "=esr");

    /**
     * I gruppi della pagina, nel suo ordine: prima quello che chi si allena guarda di più (il ferro, l'emocromo), poi il
     * resto. {@link #OTHER} raccoglie gli esami che il catalogo non ha.
     */
    public enum Category {
        IRON, BLOOD_COUNT, METABOLISM, LIPIDS, LIVER, KIDNEY, MUSCLE, VITAMINS, ELECTROLYTES, HORMONES,
        INFLAMMATION, URINE, OTHER;

        /** Il pezzo della chiave del messaggio: {@code labs.category.blood-count}. */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    /** Quanto è lunga al più una chiave, come la colonna {@code lab_values.analyte}. */
    public static final int KEY_LENGTH = 48;

    /** Il prefisso delle chiavi che non vengono dal catalogo: non può mai essere l'id di una voce. */
    public static final String OWN_KEY_PREFIX = "x-";

    /** Il prefisso degli esami delle urine, davanti alla chiave dello stesso esame nel sangue. */
    public static final String URINE_PREFIX = "urine-";

    /** Il suffisso di un esame in percentuale che il catalogo non ha («Granulociti immaturi %»). */
    private static final String PERCENT_SUFFIX = "-pct";

    /** Le parole che dicono «nelle urine» dentro al nome di un esame. */
    private static final List<String> URINE_WORDS = List.of("urine", "urina", "urinaria", "urinario", "urinarie",
            "urinary");

    /**
     * Le parole degli esami che non si tengono ({@link #isLeftOut}), nella forma ridotta dei nomi. Un nome nuovo va prima
     * in {@code src/test/resources/lab-names/esami-che-non-si-tengono.txt}.
     */
    private static final List<String> LEFT_OUT = List.of(
            // le sostanze e l'alcol
            "tossicologico", "tossicologia", "droghe", "amfetamina", "amfetamine", "anfetamina", "anfetamine",
            "metanfetamina", "cannabinoidi", "cannabis", "thc", "cocaina", "benzoilecgonina", "ecstasy", "mdma",
            "metadone", "oppiacei", "oppioidi", "morfina", "eroina", "buprenorfina", "benzodiazepine", "barbiturici",
            "ketamina", "lsd", "alcol etilico", "etanolo", "etilglucuronide", "etg", "cdt", "carboidrato carente",
            // le infezioni a trasmissione sessuale e del sangue
            "hiv", "aids", "sifilide", "tpha", "tppa", "vdrl", "rpr", "treponema", "chlamydia", "clamidia", "gonorrea",
            "gonorrhoeae", "gonococco", "hpv", "papilloma", "papillomavirus", "herpes", "hsv", "epatite b", "epatite c",
            "hbsag", "hbeag", "anti hbs", "anti hbe", "anti hbc", "hbc", "hcv", "hbv", "trichomonas",
            "mycoplasma genitalium",
            // la gravidanza
            "hcg", "corionica", "gravidanza",
            // la genetica
            "genetica", "genetico", "genetiche", "brca1", "brca2", "cariotipo",
            // il livello di un farmaco
            "litio", "litiemia", "valproico", "valproato", "carbamazepina", "fenitoina", "digossina", "ciclosporina",
            "tacrolimus", "everolimus", "metotrexato");

    /** La formula leucocitaria: il conteggio, e la stessa cellula in percentuale. */
    private static final Map<LabAnalyte, LabAnalyte> PERCENT_OF = Map.of(
            NEUTROPHILS, NEUTROPHILS_PERCENT, LYMPHOCYTES, LYMPHOCYTES_PERCENT, MONOCYTES, MONOCYTES_PERCENT,
            EOSINOPHILS, EOSINOPHILS_PERCENT, BASOPHILS, BASOPHILS_PERCENT);

    private final String id;
    private final Category category;
    private final List<String> synonyms;

    LabAnalyte(String id, Category category, String... synonyms) {
        this.id = id;
        this.category = category;
        this.synonyms = List.of(synonyms);
    }

    public String id() {
        return id;
    }

    public Category category() {
        return category;
    }

    /** La voce di questo id, o niente: un id che non è del catalogo è di un esame che il catalogo non ha. */
    public static Optional<LabAnalyte> ofId(String id) {
        return Arrays.stream(values()).filter(analyte -> analyte.id.equals(id)).findFirst();
    }

    /** Il gruppo di una chiave salvata: le urine, quello della voce, o {@link Category#OTHER}. */
    public static Category categoryOf(String key) {
        if (key != null && key.startsWith(URINE_PREFIX)) {
            return Category.URINE;
        }
        return ofId(key).map(LabAnalyte::category).orElse(Category.OTHER);
    }

    /**
     * La voce del catalogo di una chiave salvata, nel sangue o nelle urine: «urine-creatinine» è la creatinina, e si
     * converte come lei. Niente per una chiave che il catalogo non ha.
     */
    public static Optional<LabAnalyte> ofKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return ofId(key.startsWith(URINE_PREFIX) ? key.substring(URINE_PREFIX.length()) : key);
    }

    /**
     * La chiave di un esame: il nome riconosciuto da Java, o la chiave scelta dal modello se è del catalogo e la voce non
     * esclude il nome ({@link #excludes}), o quella del nome ({@link #ownKey}); poi la percentuale (la cellula in %, un altro esame del conteggio) e il campione (le
     * urine, dal modello, dal nome o da una chiave che già lo dice). Vuota per un nome senza lettere né cifre.
     *
     * @param modelKey la chiave che ha scelto il modello, o quella già salvata; vale solo se è del catalogo
     */
    public static String keyOf(String name, String unit, boolean urine, String modelKey) {
        String given = modelKey == null ? "" : modelKey.strip();
        boolean inUrine = urine || given.startsWith(URINE_PREFIX) || namesUrine(name);
        String chosen = given.startsWith(URINE_PREFIX) ? given.substring(URINE_PREFIX.length()) : given;
        boolean percent = "%".equals(LabUnits.normal(unit)) || (name != null && name.contains("%"));
        String key = recognise(name).or(() -> ofId(chosen).filter(analyte -> !analyte.excludes(name)))
                .map(analyte -> analyte.inPercent(percent))
                .map(LabAnalyte::id).orElseGet(() -> ownKey(name, percent));
        if (key.isEmpty() || !inUrine) {
            return key;
        }
        String inTheUrine = URINE_PREFIX + key;
        return inTheUrine.length() > KEY_LENGTH ? inTheUrine.substring(0, KEY_LENGTH) : inTheUrine;
    }

    /**
     * Se la voce dice di non essere questo nome: il nome contiene una sua parola che vale solo da sola ({@code =}) insieme
     * ad altre. «Bilirubina» è la totale, e «bilirubina frazionata» no: il modello, che sceglie la voce più vicina
     * dell'elenco, metteva la diretta e l'indiretta sulla totale (30/10, Luca: «Le mette tutte e tre in bilirubina
     * indiretta e crea grafici sbagliati»). Allora vale la chiave del nome.
     */
    private boolean excludes(String name) {
        String words = " " + reduce(name) + " ";
        return synonyms.stream().filter(synonym -> synonym.startsWith("=")).map(synonym -> synonym.substring(1))
                .anyMatch(term -> words.contains(" " + term + " ") && !words.equals(" " + term + " "));
    }

    /** Questa voce in percentuale o in conteggio; le voci senza la gemella restano come sono. */
    private LabAnalyte inPercent(boolean percent) {
        if (percent) {
            return PERCENT_OF.getOrDefault(this, this);
        }
        return PERCENT_OF.entrySet().stream().filter(twin -> twin.getValue() == this).map(Map.Entry::getKey)
                .findFirst().orElse(this);
    }

    /** Se il nome dice che il campione sono le urine: «Creatinina urinaria», «Glucosio nelle urine». */
    private static boolean namesUrine(String name) {
        List<String> words = List.of(reduce(name).split(" "));
        return URINE_WORDS.stream().anyMatch(words::contains);
    }

    /**
     * Se un esame è di quelli che Hybrx non tiene (25/10, Luca: <i>«Se le analisi caricate mostrano dati sensibili, o
     * cose sensibili come droghe, malattie sessualmente trasmissibili ecc deve ignorarle e non metterle a storico»</i>):
     * le sostanze e l'alcol, le infezioni a trasmissione sessuale e del sangue, la gravidanza, la genetica, il livello di
     * un farmaco (che dice quale farmaco si prende). Una parola o un codice di {@link #LEFT_OUT} dentro al nome, a parole
     * intere. La lettura non li trascrive, e il server non li salva comunque: le istruzioni del modello sono una
     * richiesta, questo è il confine.
     */
    public static boolean isLeftOut(String name) {
        String words = " " + reduce(name) + " ";
        return !words.isBlank() && LEFT_OUT.stream().anyMatch(term -> words.contains(" " + term + " "));
    }

    /** L'esame di questo nome, dal sinonimo più lungo che ci sta dentro a parole intere; niente se non c'è. */
    public static Optional<LabAnalyte> recognise(String name) {
        String words = " " + reduce(name) + " ";
        if (words.isBlank()) {
            return Optional.empty();
        }
        LabAnalyte best = null;
        int longest = 0;
        boolean bestIsCode = false;
        for (LabAnalyte analyte : values()) {
            for (String synonym : analyte.synonyms) {
                boolean whole = synonym.startsWith("=");
                boolean code = synonym.startsWith("!");
                String term = whole || code ? synonym.substring(1) : synonym;
                boolean fits = whole ? words.equals(" " + term + " ") : words.contains(" " + term + " ");
                // Un codice vince su ogni parola; fra due dello stesso tipo, il più lungo.
                boolean better = code != bestIsCode ? code : term.length() > longest;
                if (fits && better) {
                    best = analyte;
                    longest = term.length();
                    bestIsCode = code;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * La chiave di un esame che il catalogo non ha: {@code x-} e il nome ridotto, con i trattini al posto degli spazi.
     * Due referti che lo chiamano allo stesso modo finiscono sullo stesso grafico. Vuota per un nome senza lettere né
     * cifre.
     */
    public static String ownKey(String name) {
        return ownKey(name, false);
    }

    /** La chiave del nome, e per un esame in percentuale {@code -pct} in fondo: «Granulociti immaturi %» e «#». */
    private static String ownKey(String name, boolean percent) {
        String reduced = reduce(name).replace(' ', '-');
        if (reduced.isEmpty()) {
            return "";
        }
        String suffix = percent ? PERCENT_SUFFIX : "";
        String key = OWN_KEY_PREFIX + reduced;
        int room = KEY_LENGTH - suffix.length();
        return (key.length() > room ? key.substring(0, room) : key) + suffix;
    }

    /** Minuscole, senza accenti, solo lettere e cifre separate da uno spazio. */
    static String reduce(String name) {
        if (name == null) {
            return "";
        }
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }
}
