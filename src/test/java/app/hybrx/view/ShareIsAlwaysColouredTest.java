package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il comando «condividi» è colorato, in tutte e due le schermate e anche sotto al dito.
 *
 * <p><b>Scritto perché non lo era:</b> <i>"l'icona condividi deve essere sempre colorata"</i>. Nello
 * storico usciva nell'inchiostro della pagina e sulla carta dell'ultima seduta nell'accento — lo
 * stesso comando di due colori a due schermate di distanza. Misurato con un browser prima di
 * toccare niente: {@code rgb(242,243,247)} sulla prima, {@code rgb(255,0,159)} sulla seconda.
 *
 * <p>La causa è la trappola della specificità già scritta in {@code CLAUDE.md}, vista dai bottoni:
 * {@code button.history-share} pesa 0-1-1 e {@code button.orb-x} pesa 0-1-1, e a parità vince chi
 * viene dopo — l'orb-x sta seimila righe più in giù. La regola giusta e quella sbagliata erano
 * decise dalla riga in cui erano scritte, non da quello che dicevano.
 *
 * <p><b>Quindi questo non cerca una regola nel testo: calcola la cascata.</b> Un test che cercasse
 * {@code "color: var(--accent)"} accanto a {@code .history-share} sarebbe stato verde per tutto il
 * tempo in cui il difetto è esistito — la regola c'era, semplicemente perdeva. Qui si raccolgono
 * <i>tutte</i> le regole del foglio che assegnano {@code color} e che si applicano davvero a quel
 * bottone, si ordinano per specificità e poi per posizione, e si guarda chi vince. Che è quello che
 * fa il browser.
 *
 * <p>Il riposo e il passaggio del dito sono due domande diverse e si chiedono tutte e due:
 * {@code .orb-x:hover} pesa 0-2-0, più di quanto pesasse ciascuna delle due regole giuste, e su un
 * telefono lo stato {@code :hover} resta appiccicato dopo il tocco.
 *
 * <p><b>Colorata e leggibile: {@code --accent-text}, non {@code --accent}</b> (taglio 5, D3, 26/09).
 * Nel tema chiaro l'icona non si vedeva con cinque tavolozze su sette: misurato sulla riga dello
 * storico, volt {@code rgb(215,255,46)} e tiffany {@code rgb(46,230,223)} su {@code rgb(246,246,248)}.
 * {@code --accent} è il colore del riempimento; un segno su fondo chiaro è {@code --accent-text}, che
 * nel chiaro si scurisce e nel buio è lo stesso colore. La regola è una per i due bottoni, quindi
 * cambia anche la carta dell'ultima seduta sulla home, e solo nel chiaro: <i>«l'icona condividi deve
 * essere sempre colorata»</i> vale per tutte e due.
 */
class ShareIsAlwaysColouredTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** I due bottoni, con le classi che portano nel markup. */
    private static final List<Set<String>> BOTTONI = List.of(
            Set.of("rbtn", "orb-x", "history-share"),
            Set.of("rbtn", "orb-x", "session-share"));

    @Test
    @DisplayName("il comando condividi vince con l'accento da leggere, da fermo e sotto al dito")
    void theShareCommandKeepsTheAccent() throws IOException {
        List<Regola> regole = regoleCheAssegnanoIlColore(senzaCommenti(Files.readString(CSS,
                StandardCharsets.UTF_8)));
        assertThat(regole).as("il foglio ha regole che assegnano un colore").isNotEmpty();

        for (Set<String> bottone : BOTTONI) {
            for (boolean sottoIlDito : new boolean[] {false, true}) {
                Regola vincitrice = vincitrice(regole, bottone, sottoIlDito);
                assertThat(vincitrice)
                        .as("%s%s: nessuna regola gli dà un colore", bottone,
                                sottoIlDito ? " (hover)" : "")
                        .isNotNull();
                assertThat(vincitrice.colore())
                        .as("%s%s: vince «%s», che non è l'accento da leggere", bottone,
                                sottoIlDito ? " (hover)" : "", vincitrice.selettore())
                        .isEqualTo("var(--accent-text)");
            }
        }
    }

    /** Una regola che assegna un colore: il selettore così com'è scritto, e dove sta. */
    private record Regola(String selettore, String colore, int specificita, int posizione) {
    }

    /**
     * Chi vince: specificità, e a parità la posizione nel foglio.
     *
     * <p>Le regole con uno stato che non è quello chiesto non partecipano — {@code :active} e
     * {@code :focus-visible} rispondono ad altre domande.
     */
    private static Regola vincitrice(List<Regola> regole, Set<String> classi, boolean sottoIlDito) {
        Regola migliore = null;
        for (Regola regola : regole) {
            boolean haHover = regola.selettore().contains(":hover");
            if (haHover && !sottoIlDito) {
                continue;
            }
            if (regola.selettore().contains(":active")
                    || regola.selettore().contains(":focus")) {
                continue;
            }
            if (!combacia(regola.selettore().replace(":hover", ""), classi)) {
                continue;
            }
            if (migliore == null || regola.specificita() > migliore.specificita()
                    || (regola.specificita() == migliore.specificita()
                        && regola.posizione() > migliore.posizione())) {
                migliore = regola;
            }
        }
        return migliore;
    }

    /**
     * Se un selettore semplice si applica a un {@code <button>} con quelle classi.
     *
     * <p>Semplice: nessun combinatore. Un selettore con un antenato che nomina una di quelle classi
     * <b>fa fallire il test</b> invece di essere saltato in silenzio — è una regola che potrebbe
     * vincere, e saltarla renderebbe questo controllo verde su un foglio in cui il colore è di
     * nuovo sbagliato. Lo stesso per una pseudo-classe che non si sa valutare.
     */
    private static boolean combacia(String selettore, Set<String> classi) {
        String s = selettore.trim();
        boolean parlaDiNoi = classi.stream().anyMatch(c -> s.contains("." + c));
        if (s.matches(".*[ >+~].*")) {
            assertThat(parlaDiNoi)
                    .as("«%s» ha un antenato e nomina il bottone: questo test non lo sa valutare,"
                            + " e saltarlo lo renderebbe verde su un colore sbagliato", s)
                    .isFalse();
            return false;
        }
        // Il resto è un compound: un nome di elemento facoltativo, poi classi, attributi e
        // pseudo-classi.
        Matcher m = Pattern.compile("^([a-zA-Z][\\w-]*)?((?:[.\\[:][^.\\[:]*)*)$").matcher(s);
        if (!m.matches()) {
            assertThat(parlaDiNoi).as("«%s» non si sa leggere", s).isFalse();
            return false;
        }
        String elemento = m.group(1);
        if (elemento != null && !elemento.equals("button")) {
            return false;
        }
        Matcher pezzo = Pattern.compile("[.\\[:][^.\\[:]*").matcher(m.group(2));
        while (pezzo.find()) {
            String p = pezzo.group();
            if (p.startsWith(".")) {
                if (!classi.contains(p.substring(1))) {
                    return false;
                }
            } else if (p.equals("[class]")) {
                continue;               // il bottone ha delle classi
            } else if (p.equals(":not([class])")) {
                return false;           // ...quindi questo non lo prende
            } else if (p.startsWith("[")) {
                return false;           // altri attributi: il bottone non ne porta
            } else {
                assertThat(parlaDiNoi)
                        .as("«%s» porta la pseudo-classe «%s», che questo test non sa valutare", s, p)
                        .isFalse();
                return false;
            }
        }
        return true;
    }

    /** Le regole che assegnano {@code color}, in ordine di foglio, anche dentro a un {@code @}. */
    private static List<Regola> regoleCheAssegnanoIlColore(String css) {
        List<Regola> regole = new ArrayList<>();
        raccogli(css, 0, regole, new int[] {0});
        return regole;
    }

    private static void raccogli(String css, int da, List<Regola> regole, int[] posizione) {
        int i = da;
        while (i < css.length()) {
            int apre = css.indexOf('{', i);
            if (apre < 0) {
                return;
            }
            String testa = css.substring(i, apre).trim();
            int chiude = chiusura(css, apre);
            if (chiude < 0) {
                return;
            }
            String corpo = css.substring(apre + 1, chiude);
            if (testa.startsWith("@")) {
                // Una regola annidata: dentro ci sono altre regole, e l'ordine continua.
                if (corpo.contains("{")) {
                    raccogli(corpo, 0, regole, posizione);
                }
            } else if (!testa.isEmpty()) {
                posizione[0]++;
                Matcher colore = Pattern
                        .compile("(?:^|;)\\s*color\\s*:\\s*([^;]+)").matcher(corpo);
                if (colore.find()) {
                    String valore = colore.group(1).trim();
                    for (String selettore : testa.split(",")) {
                        regole.add(new Regola(selettore.trim(), valore,
                                specificita(selettore.trim()), posizione[0]));
                    }
                }
            }
            i = chiude + 1;
        }
    }

    private static int chiusura(String css, int apre) {
        int livello = 0;
        for (int i = apre; i < css.length(); i++) {
            if (css.charAt(i) == '{') {
                livello++;
            } else if (css.charAt(i) == '}' && --livello == 0) {
                return i;
            }
        }
        return -1;
    }

    /** Id, poi classi/attributi/pseudo-classi, poi elementi: il conto del browser, in un numero. */
    private static int specificita(String selettore) {
        int id = conta(selettore, "#[\\w-]+");
        String senzaId = selettore.replaceAll("#[\\w-]+", " ");
        int classi = conta(senzaId, "\\.[\\w-]+|\\[[^\\]]*\\]|:(?!:)[\\w-]+(?:\\([^)]*\\))?");
        String senzaClassi = senzaId
                .replaceAll("\\.[\\w-]+|\\[[^\\]]*\\]|:(?!:)[\\w-]+(?:\\([^)]*\\))?", " ");
        int elementi = conta(senzaClassi, "\\b[a-zA-Z][\\w-]*\\b");
        return id * 10000 + classi * 100 + elementi;
    }

    private static int conta(String testo, String regex) {
        Matcher m = Pattern.compile(regex).matcher(testo);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    /**
     * Via i commenti, prima di tutto il resto.
     *
     * <p>Questo foglio spiega a parole i selettori che nomina, quindi un commento contiene
     * selettori veri — e uno di quelli, letto come regola, direbbe qualunque cosa. È la trappola
     * dei controlli sul testo, e qui morderebbe forte.
     */
    private static String senzaCommenti(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
