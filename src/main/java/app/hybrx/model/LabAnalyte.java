package app.hybrx.model;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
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
 * «bilirubina diretta» non lo è; «k» è il potassio, ma non dentro «vitamina k».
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
    MCV("mcv", Category.BLOOD_COUNT, "mcv", "volume corpuscolare medio"),
    MCH("mch", Category.BLOOD_COUNT, "mch", "contenuto emoglobinico medio", "emoglobina corpuscolare media"),
    MCHC("mchc", Category.BLOOD_COUNT, "mchc", "concentrazione emoglobinica corpuscolare media"),
    RDW("rdw", Category.BLOOD_COUNT, "rdw"),
    NEUTROPHILS("neutrophils", Category.BLOOD_COUNT, "neutrofili", "neutrophils"),
    LYMPHOCYTES("lymphocytes", Category.BLOOD_COUNT, "linfociti", "lymphocytes"),
    RETICULOCYTES("reticulocytes", Category.BLOOD_COUNT, "reticolociti", "reticulocytes"),

    GLUCOSE("glucose", Category.METABOLISM, "glicemia", "glucosio", "glucose"),
    HBA1C("hba1c", Category.METABOLISM, "emoglobina glicata", "hba1c", "glycated hemoglobin"),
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
    BILIRUBIN("bilirubin", Category.LIVER, "bilirubina totale", "=bilirubina", "total bilirubin", "=bilirubin"),
    ALKALINE_PHOSPHATASE("alkaline-phosphatase", Category.LIVER, "fosfatasi alcalina", "=alp",
            "alkaline phosphatase"),

    CREATININE("creatinine", Category.KIDNEY, "creatinina", "creatininemia", "creatinine"),
    UREA("urea", Category.KIDNEY, "urea", "azotemia", "=bun"),
    EGFR("egfr", Category.KIDNEY, "egfr", "filtrato glomerulare"),

    CK("ck", Category.MUSCLE, "=ck", "=cpk", "creatinchinasi", "creatina chinasi", "creatin chinasi",
            "creatine kinase"),
    LDH("ldh", Category.MUSCLE, "ldh", "lattato deidrogenasi", "lactate dehydrogenase"),

    VITAMIN_D("vitamin-d", Category.VITAMINS, "vitamina d", "25 oh vitamina d", "25 idrossi vitamina d",
            "vitamin d"),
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

    CRP("crp", Category.INFLAMMATION, "=pcr", "proteina c reattiva", "=crp", "c reactive protein"),
    ESR("esr", Category.INFLAMMATION, "=ves", "velocita di eritrosedimentazione", "=esr");

    /**
     * I gruppi della pagina, nel suo ordine: prima quello che chi si allena guarda di più (il ferro, l'emocromo), poi il
     * resto. {@link #OTHER} raccoglie gli esami che il catalogo non ha.
     */
    public enum Category {
        IRON, BLOOD_COUNT, METABOLISM, LIPIDS, LIVER, KIDNEY, MUSCLE, VITAMINS, ELECTROLYTES, HORMONES,
        INFLAMMATION, OTHER;

        /** Il pezzo della chiave del messaggio: {@code labs.category.blood-count}. */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    /** Quanto è lunga al più una chiave, come la colonna {@code lab_values.analyte}. */
    public static final int KEY_LENGTH = 48;

    /** Il prefisso delle chiavi che non vengono dal catalogo: non può mai essere l'id di una voce. */
    public static final String OWN_KEY_PREFIX = "x-";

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

    /** Il gruppo di una chiave salvata: quello della voce, o {@link Category#OTHER}. */
    public static Category categoryOf(String key) {
        return ofId(key).map(LabAnalyte::category).orElse(Category.OTHER);
    }

    /** L'esame di questo nome, dal sinonimo più lungo che ci sta dentro a parole intere; niente se non c'è. */
    public static Optional<LabAnalyte> recognise(String name) {
        String words = " " + reduce(name) + " ";
        if (words.isBlank()) {
            return Optional.empty();
        }
        LabAnalyte best = null;
        int longest = 0;
        for (LabAnalyte analyte : values()) {
            for (String synonym : analyte.synonyms) {
                boolean whole = synonym.startsWith("=");
                String term = whole ? synonym.substring(1) : synonym;
                boolean fits = whole ? words.equals(" " + term + " ") : words.contains(" " + term + " ");
                if (fits && term.length() > longest) {
                    best = analyte;
                    longest = term.length();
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
        String reduced = reduce(name).replace(' ', '-');
        if (reduced.isEmpty()) {
            return "";
        }
        String key = OWN_KEY_PREFIX + reduced;
        return key.length() > KEY_LENGTH ? key.substring(0, KEY_LENGTH) : key;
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
