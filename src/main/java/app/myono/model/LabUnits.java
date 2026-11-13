package app.myono.model;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le conversioni fra le unità di un esame, per mettere sulla stessa curva due laboratori che lo scrivono in due modi
 * (25/10, Luca, sul testosterone: <i>«Toccando testosterone di giugno mi apre quello di settembre e non li mette assieme
 * in un grafico, perché?»</i> - giugno 3,61 ng/mL, settembre 14,11 nmol/L).
 *
 * <p><b>Due passi, tutti e due in Java.</b> Un'unità si legge in tre pezzi - il prefisso e la quantità sopra, il prefisso
 * del volume sotto: «ng/mL» è nano-grammi per milli-litro - e fra due unità della stessa quantità (massa con massa,
 * moli con moli, unità enzimatiche con unità) il fattore lo danno i prefissi: ng/mL e µg/L sono la stessa cosa, mg/dL
 * è dieci volte mg/L. Fra massa e moli serve la <b>massa molare</b> dell'esame, che sta qui sotto, una per voce del
 * catalogo: il testosterone pesa 288,42 g/mol, quindi 1 ng/mL sono 3,467 nmol/L. L'emoglobina glicata è l'unico caso
 * che non è un fattore: % e mmol/mol passano per la formula dell'IFCC.
 *
 * <p><b>I conteggi delle cellule</b> (dal 25/10, i globuli rossi «x10^6/ul» di un referto e «10^6/µL» di un altro su
 * due righe che non si univano): «x10^6/µl», «10^12/L», «/mm3» sono tutti cellule per un volume, e si leggono come
 * 10 alla N per litro. Fra due conteggi il fattore è una potenza di dieci, per ogni esame.
 *
 * <p><b>Quello che non si sa convertire non si converte.</b> Un'unità che il lettore non riconosce (il %, i mEq), o un
 * esame senza massa molare, resta fuori dalla curva e resta nell'elenco con il suo numero:
 * un fattore sbagliato è un valore falso detto con sicurezza. I fattori vengono dalle masse molari standard; chi ne
 * aggiunge una la prova in {@code ALabUnitBecomesAnotherTest} con un valore di riferimento noto.
 */
public final class LabUnits {

    /** Prefisso, quantità (g, mol, U), prefisso del litro: «ng/ml», «mmol/l», «u/l», «g/dl». */
    private static final Pattern UNIT = Pattern.compile("([pnµmcd]?)(g|mol|u)/([µmcd]?)l");

    /**
     * Un conteggio come lo scrivono i laboratori: «x10^6/ul», «X10^3/µl», «10*9/L», «/µl», con o senza la «x»; il
     * millimetro cubo è già diventato microlitro.
     */
    private static final Pattern COUNT = Pattern.compile("x{0,1}(?:10[\\^*]{0,1}(\\d{1,2}))?/([µmcd]?)l");

    /** Un conteggio nella forma che si confronta: 10 alla N per litro. */
    private static final Pattern COUNT_PER_LITRE = Pattern.compile("10\\^(\\d{1,2})/l");

    private static final MathContext PRECISION = MathContext.DECIMAL64;

    /**
     * Le masse molari in g/mol, per gli esami del catalogo che un laboratorio scrive in massa e un altro in moli. Le
     * emoglobine in mmol/L contano il monomero (16.114,5), come fanno i laboratori del Nord Europa.
     */
    private static final Map<LabAnalyte, Double> MOLAR_MASS = Map.ofEntries(
            Map.entry(LabAnalyte.TESTOSTERONE, 288.42),
            Map.entry(LabAnalyte.CORTISOL, 362.46),
            Map.entry(LabAnalyte.GLUCOSE, 180.16),
            Map.entry(LabAnalyte.CHOLESTEROL, 386.65),
            Map.entry(LabAnalyte.HDL, 386.65),
            Map.entry(LabAnalyte.LDL, 386.65),
            Map.entry(LabAnalyte.TRIGLYCERIDES, 885.7),
            Map.entry(LabAnalyte.CREATININE, 113.12),
            Map.entry(LabAnalyte.URIC_ACID, 168.11),
            Map.entry(LabAnalyte.VITAMIN_D, 400.64),
            Map.entry(LabAnalyte.VITAMIN_B12, 1355.37),
            Map.entry(LabAnalyte.FOLATE, 441.4),
            Map.entry(LabAnalyte.IRON, 55.845),
            Map.entry(LabAnalyte.CALCIUM, 40.078),
            Map.entry(LabAnalyte.MAGNESIUM, 24.305),
            Map.entry(LabAnalyte.SODIUM, 22.99),
            Map.entry(LabAnalyte.POTASSIUM, 39.098),
            Map.entry(LabAnalyte.FT4, 776.87),
            Map.entry(LabAnalyte.FT3, 650.97),
            Map.entry(LabAnalyte.HEMOGLOBIN, 16114.5));

    private LabUnits() {
    }

    /**
     * Il valore di questo esame portato in un'altra unità, o niente quando non si sa fare. La stessa unità scritta in un
     * altro modo («ng/ml», «µg/L») torna con lo stesso numero.
     *
     * @param key la chiave dell'esame ({@link LabAnalyte#id}, o una chiave fuori catalogo, che sa solo i prefissi)
     */
    public static Optional<BigDecimal> convert(String key, BigDecimal value, String from, String to) {
        if (value == null) {
            return Optional.empty();
        }
        String source = normal(from);
        String target = normal(to);
        if (source.equals(target)) {
            return Optional.of(value);
        }
        Matcher countA = COUNT_PER_LITRE.matcher(source);
        Matcher countB = COUNT_PER_LITRE.matcher(target);
        if (countA.matches() || countB.matches()) {
            if (!countA.matches() || !countB.matches()) {
                return Optional.empty();
            }
            int power = Integer.parseInt(countA.group(1)) - Integer.parseInt(countB.group(1));
            return Optional.of(value.scaleByPowerOfTen(power).round(PRECISION));
        }
        Optional<LabAnalyte> analyte = LabAnalyte.ofKey(key);
        if (analyte.filter(LabAnalyte.HBA1C::equals).isPresent()) {
            return glycated(value, source, target);
        }
        Matcher a = UNIT.matcher(source);
        Matcher b = UNIT.matcher(target);
        if (!a.matches() || !b.matches()) {
            return Optional.empty();
        }
        // Prima tutto in unità di base per litro (g/L, mol/L, U/L), poi nell'unità chiesta.
        double base = value.doubleValue() * scale(a.group(1)) / scale(a.group(3));
        String quantity = a.group(2);
        String wanted = b.group(2);
        if (!quantity.equals(wanted)) {
            Double molar = analyte.map(MOLAR_MASS::get).orElse(null);
            if (molar == null || quantity.equals("u") || wanted.equals("u")) {
                return Optional.empty();
            }
            base = quantity.equals("g") ? base / molar : base * molar;
        }
        double converted = base / scale(b.group(1)) * scale(b.group(3));
        return Optional.of(BigDecimal.valueOf(converted).round(PRECISION));
    }

    /** Se due unità sono la stessa scritta in due modi («UI/L» e «U/L», «mcg/dL» e «µg/dL»). */
    public static boolean same(String a, String b) {
        return normal(a).equals(normal(b));
    }

    /**
     * L'emoglobina glicata: % (NGSP) e mmol/mol (IFCC) non stanno in un rapporto, ma su una retta, quella del consenso
     * IFCC: mmol/mol = (% − 2,15) × 10,929.
     */
    private static Optional<BigDecimal> glycated(BigDecimal value, String from, String to) {
        double v = value.doubleValue();
        if (from.equals("%") && to.equals("mmol/mol")) {
            return Optional.of(BigDecimal.valueOf((v - 2.15) * 10.929).round(PRECISION));
        }
        if (from.equals("mmol/mol") && to.equals("%")) {
            return Optional.of(BigDecimal.valueOf(v / 10.929 + 2.15).round(PRECISION));
        }
        return Optional.empty();
    }

    /**
     * Un'unità nella forma che si confronta: minuscole, senza spazi, il micro in un modo solo («µ», «μ», «u», «mc»),
     * le unità enzimatiche in un modo solo («UI», «IU», «U»), un conteggio come 10 alla N per litro («x10^6/ul» è
     * «10^12/l»).
     */
    public static String normal(String unit) {
        if (unit == null) {
            return "";
        }
        String u = unit.strip().toLowerCase(Locale.ROOT).replace(" ", "").replace('μ', 'µ');
        u = u.replaceFirst("^(mcg|ug)/", "µg/").replaceFirst("^umol/", "µmol/").replaceFirst("^(ui|iu)/", "u/")
                .replaceFirst("^(µui|µiu|uui|uiu|µu)/", "µu/").replaceFirst("^mui/", "mu/");
        Matcher count = COUNT.matcher(u.replaceFirst("/(mm3|mm\\^3|mmc)$", "/µl").replaceFirst("/ul$", "/µl"));
        if (count.matches()) {
            int power = count.group(1) == null ? 0 : Integer.parseInt(count.group(1));
            return "10^" + (power - (int) Math.round(Math.log10(scale(count.group(2))))) + "/l";
        }
        return u;
    }

    private static double scale(String prefix) {
        return switch (prefix) {
            case "d" -> 1e-1;
            case "c" -> 1e-2;
            case "m" -> 1e-3;
            case "µ" -> 1e-6;
            case "n" -> 1e-9;
            case "p" -> 1e-12;
            default -> 1;
        };
    }
}
