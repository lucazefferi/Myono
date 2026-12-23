package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.controller.NativeAppAdvice;

/**
 * Una sezione che ha bisogno del telefono, aperta dal sito, dice dove abita.
 *
 * <p>Chiesto così: <i>"mi interessa che se sto usando l'app dal sito le sezioni che richiedono app
 * nativa mi dicano disponibile in app"</i>. Prima la carta mostrava il titolo, l'introduzione e una
 * riga di stato, e i comandi comparivano solo se uno script trovava il bridge: da un browser
 * restava una sezione che non faceva niente e non diceva perché.
 *
 * <p>La decisione è del server (`NativeAppAdvice`), non dello script, e questo test la rende
 * davvero invece di leggere il sorgente — è la regola di `CLAUDE.md`: una proprietà osservabile a
 * runtime si verifica a runtime. Qui in particolare rende, perché la trappola che stava per
 * prendermi è di quelle che non si vedono nel diff: `th:replace` pesa 100 e `th:if` 300, quindi
 * sullo stesso tag il frammento entra comunque e la condizione non decide niente.
 */
class AvailableInTheAppTest {

    private static final String PANEL = "native-only";

    /**
     * Quanti comandi di sincronizzazione porta la pagina.
     *
     * <p>Con un confine di parola a destra, perché {@code data-health-sync-root} — la radice che lo
     * script cerca, e che sulla home è tutto quello che c'è — contiene {@code data-health-sync} per
     * intero. Un {@code contains} nudo qui direbbe «due comandi» su una pagina che ne ha uno, ed è
     * esattamente il modo in cui questo progetto ha già tenuto in vita una chiave morta per un
     * commit.
     */
    /**
     * Il tag che porta quell'attributo, dall'attributo alla parentesi che lo chiude.
     *
     * <p>Invece di chiedere che l'HTML cominci con «attributo hidden»: l'ordine degli attributi su
     * un tag non significa niente, e una prova che lo fissa si rompe il giorno in cui ne compare un
     * altro in mezzo — senza che sia cambiato niente di quello che voleva verificare. È successo.
     */
    private static String openingTag(String page, String attribute) {
        int start = page.indexOf(attribute);
        assertThat(start).as("%s c'è", attribute).isNotNegative();
        return page.substring(start, page.indexOf('>', start));
    }

    private static int commands(String page) {
        return count(page, "data-health-sync");
    }

    private static int count(String page, String attribute) {
        var matcher = java.util.regex.Pattern
                .compile(java.util.regex.Pattern.quote(attribute) + "(?![-\\w])").matcher(page);
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        return found;
    }

    @Test
    @DisplayName("dal browser la carta salute dice «disponibile nell'app» e i comandi restano chiusi")
    void theBrowserIsToldWhereTheFeatureLives() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
        });

        assertThat(page).contains(PANEL).contains("Disponibile nell");
        assertThat(panelIsHidden(page))
                .as("il pannello è la risposta giusta a un browser, quindi si vede")
                .isFalse();
        assertThat(openingTag(page, "data-health-controls"))
                .as("il comando di lettura nasce chiuso: un bottone che non raggiunge nessun bridge")
                .contains("hidden");
        assertThat(page)
                .as("ma quello che la sezione fa si legge lo stesso, passi e allenamenti insieme -"
                        + " «perché parla solo di passi? a me servono gli allenamenti anche»; e dal"
                        + " taglio 9 anche le notti, che legge")
                .contains("i passi, le notti, il battito a riposo e la HRV degli ultimi sette giorni e gli allenamenti");
        assertThat(commands(page))
                .as("e il comando è uno solo: «gli allenamenti servono per forza, quindi tanto vale"
                        + " avere una sola Sync»")
                .isEqualTo(1);
        assertThat(page)
                .as("e quello che è già stato importato resta leggibile anche dal sito: dal taglio 9 lo"
                        + " scrive il server, nel blocco che lo script rinnova dopo una lettura")
                .contains("data-health-read");
    }

    @Test
    @DisplayName("dentro l'app il pannello nasce già chiuso, senza un lampo di «apri l'app»")
    void theContainerDoesNotSeeThePanel() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
        });

        assertThat(commands(page)).isEqualTo(1);
        assertThat(panelIsHidden(page))
                .as("il marcatore dello User-Agent serve a questo: niente lampo prima che lo script"
                        + " confermi il bridge")
                .isTrue();
    }

    /**
     * Il consenso dato al testo di prima: la home manda qui con «Rispondi» (20/10), e la carta dice cosa fare. Nel browser
     * no, perché lì non c'è un «Sincronizza» da toccare.
     */
    @Test
    @DisplayName("nell'app, con il consenso al testo di prima, la carta dice che serve di nuovo")
    void theOldConsentIsSaidOnTheCard() {
        var old = new app.myono.repository.HealthConsentRepository.State(java.util.Set.of(), java.util.Map.of(),
                java.util.Set.of("steps", "workouts", "sleep"));
        String inTheApp = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
            context.setVariable("healthConsent", old);
        });
        String inTheBrowser = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
            context.setVariable("healthConsent", old);
        });

        // La riga dello stato, non la pagina.
        assertThat(statusLine(inTheApp)).contains("Un consenso era stato dato a un testo che non vale più");
        assertThat(statusLine(inTheBrowser)).isEmpty();
    }

    private static String statusLine(String page) {
        var line = java.util.regex.Pattern.compile("(?s)<p [^>]*data-health-status[^>]*>(.*?)</p>").matcher(page);
        assertThat(line.find()).as("la riga dello stato").isTrue();
        return line.group(1).strip();
    }

    /**
     * E il contenitore vecchio, che il marcatore non ce l'ha.
     *
     * <p>Riferito così: <i>"lo screenshot proviene dall'app ma comunque sembra non riconoscerla,
     * sto usando il vecchio apk"</i>. Il marcatore esiste solo nelle build fatte dopo, quindi il
     * server vede un browser e disegna il pannello — ed è giusto che lo disegni, perché è tutto
     * quello che sa. Quello che non deve succedere è che resti: il bridge è la prova che vale, e lo
     * script lo chiude quando il bridge risponde. Per questo le due metà sono entrambe nel markup.
     */
    @Test
    @DisplayName("con un APK vecchio il pannello c'è, ma lo script ha come chiuderlo")
    void anOlderContainerCanStillCorrectTheServer() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
        });

        assertThat(page)
                .as("il pannello porta il gancio che lo script cerca")
                .contains("data-health-native-only");
        assertThat(script())
                .as("e lo script lo chiude quando il bridge ha risposto, non prima")
                .contains("if (nativeOnly) nativeOnly.hidden = true;")
                .contains("card.querySelector('[data-health-native-only]')");
    }

    /**
     * La frase dell'ultima lettura arriva allo script con il segnaposto ancora dentro.
     *
     * <p>Lo script riscrive quella riga dopo una sincronizzazione senza ricaricare la pagina, e per
     * farlo ha bisogno della frase tradotta ma non ancora riempita: la traduzione sta nel bundle,
     * non in una copia inglese dentro a un file .js. Si ottiene passando {@code '{0}'} come
     * argomento del messaggio, e {@code MessageFormat} non rilegge gli argomenti — ma è
     * esattamente il genere di cosa che smette di funzionare in silenzio, perché una graffa mangiata
     * lascia una riga che si vede lo stesso e non si aggiorna più. Quindi si rende e si guarda.
     */
    @Test
    @DisplayName("il segnaposto dell'ultima lettura sopravvive al bundle")
    void theSentenceReachesTheScriptUnfilled() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
        });

        var attribute = java.util.regex.Pattern
                .compile("data-last-read-text=\"([^\"]*)\"").matcher(page);
        assertThat(attribute.find()).as("l'attributo c'è").isTrue();
        assertThat(attribute.group(1))
                .as("tradotto, e con il segnaposto intatto perché lo riempie il telefono")
                .contains("{0}")
                .isNotEqualTo("health.row.last")
                .doesNotContain("??");
    }

    /**
     * Cancellare è un comando solo, come leggere, e si raggiunge anche da un browser.
     *
     * <p>Erano due bottoni — <i>"perché due bottoni, se tanto la Sync è una?"</i> — e il secondo
     * prendeva il provider dal ponte nativo, che da un browser non c'è: la revoca era raggiungibile
     * solo dal dispositivo che aveva dato il consenso. Qui la pagina è resa <b>senza</b> contenitore,
     * che è esattamente il caso che non funzionava.
     */
    @Test
    @DisplayName("un solo comando per cancellare, e c'è anche dal sito")
    void oneWayToErase() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
            context.setVariable("phoneDataToErase", true);
            context.setVariable("healthConsent", new app.myono.repository.HealthConsentRepository
                    .State(java.util.Set.of("steps", "workouts"), java.util.Map.of()));
        });

        // Dal taglio 9 (27/09, D5) e' un modulo vero, fuori dalla carta, in un foglio che il server manda
        // aperto: il bottone data-health-erase e la sua conferma nella carta sono usciti.
        assertThat(count(page, "action=\"/connections/phone/erase\"")).isEqualTo(1);
        assertThat(page).doesNotContain("data-health-erase").doesNotContain("data-health-confirm")
                .doesNotContain("data-health-workout-erase");
    }

    /**
     * La media del sonno sui dodici mesi che si tengono, con quante notti la fanno (S-188, Davide
     * 25/09), e niente quando non ce n'è una. Dal taglio 9 (27/09) nella casella «Notti» di quello che il
     * telefono ha letto, e per intero nel foglio «I dati letti»: le notti non sono più una tabella dello
     * script.
     */
    @Test
    @DisplayName("la media del sonno dei dodici mesi sta nella casella delle notti e nel foglio")
    void theSleepAverageSitsAboveTheNights() {
        var night = new app.myono.dto.HealthSleepView("HEALTH_CONNECT", java.time.LocalDate.of(2026, 9, 25),
                "Europe/Rome", 380);
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
            context.setVariable("healthNights", java.util.List.of(night));
            context.setVariable("sleepAverage", new app.myono.dto.SleepAverage(432, 200));
        });
        assertThat(page).contains("Ultimi 12 mesi: in media 7 h 12 min a notte, su 200 notti.")
                .contains("7h 12m").contains("media a notte, su 200 notti");

        String without = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
            context.setVariable("healthNights", java.util.List.of(night));
        });
        assertThat(without).doesNotContain("Ultimi 12 mesi")
                .as("senza una media, l'ultima notte").contains("6h 20m").contains("ultima notte letta: 25/09");
    }

    /**
     * Il pallino dice se quello che si vede è di oggi, e dice solo quello.
     *
     * <p>Verde per una lettura di oggi, ambra per una più vecchia, spento per nessuna. Reso, perché
     * la classe la decide un'espressione a tre rami nel template e una condizione sbagliata lì non
     * rompe niente: la pagina si disegna lo stesso, con il colore che racconta un'altra cosa. È la
     * famiglia di difetti che in questo progetto sopravvive più a lungo — quelli che si disegnano.
     */
    @Test
    @DisplayName("lo stato è verde per oggi, ambra per ieri, spento per mai")
    void theChipSaysWhetherItIsFresh() {
        var today = java.time.LocalDate.of(2026, 9, 21);
        var rome = new Clock(java.time.ZoneId.of("Europe/Rome"));

        assertThat(stateOf(render(card(today, rome,
                java.time.Instant.parse("2026-09-21T08:26:00Z")))))
                .isEqualTo("status health-status is-ok");
        assertThat(stateOf(render(card(today, rome,
                java.time.Instant.parse("2026-09-19T19:40:00Z")))))
                .isEqualTo("status health-status is-stale");
        assertThat(stateOf(render(card(today, rome, null))))
                .as("consenso dato ma nessuna lettura ancora arrivata")
                .isEqualTo("status health-status is-idle");
    }

    /**
     * Il minimo che il template chiede a {@code when}: formattare e collocare un istante.
     *
     * <p>Non è {@code AthleteTimeFormat} perché il suo costruttore è deliberatamente
     * package-private, e allargarlo per un test sarebbe pagare in visibilità una comodità. Qui non
     * si sta verificando il fuso orario — quello ha il suo test, con l'istante notturno in cui UTC
     * dice ancora ieri — ma l'espressione a tre rami del template, che è l'unica cosa che questo
     * test può rompere.
     */
    public record Clock(java.time.ZoneId zone) {
        public String format(java.time.Instant moment, String pattern) {
            return moment == null ? "" : java.time.format.DateTimeFormatter
                    .ofPattern(pattern, java.util.Locale.ROOT).withZone(zone).format(moment);
        }

        /** An instant with the names of the days, in Italian ({@code AthleteTimeFormat.formatInLanguage}). */
        public String formatInLanguage(java.time.Instant moment, String pattern) {
            return moment == null ? "" : java.time.format.DateTimeFormatter
                    .ofPattern(pattern, java.util.Locale.ITALIAN).withZone(zone).format(moment);
        }

        /** Un giorno, come lo scrive la pagina vera ({@code AthleteTimeFormat.formatDate}): in italiano. */
        public String formatDate(java.time.LocalDate day, String pattern) {
            return day == null ? "" : java.time.format.DateTimeFormatter
                    .ofPattern(pattern, java.util.Locale.ITALIAN).format(day);
        }

        public boolean isOn(java.time.Instant moment, java.time.LocalDate day) {
            return moment != null && day != null && moment.atZone(zone).toLocalDate().equals(day);
        }
    }

    /** La carta con il consenso dato e una certa ultima lettura, o nessuna. */
    private static java.util.function.Consumer<WebContext> card(java.time.LocalDate today,
            Clock when, java.time.Instant lastRead) {
        return context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
            context.setVariable("today", today);
            context.setVariable("when", when);
            context.setVariable("healthConsent", new app.myono.repository.HealthConsentRepository
                    .State(java.util.Set.of("steps", "workouts"),
                            lastRead == null ? java.util.Map.of() : java.util.Map.of("steps", lastRead)));
        };
    }

    private static String stateOf(String page) {
        var matcher = java.util.regex.Pattern
                .compile("class=\"([^\"]*health-status[^\"]*)\"").matcher(page);
        assertThat(matcher.find()).as("il chip di stato c'è").isTrue();
        return matcher.group(1);
    }

    /**
     * Il consiglio su Health Connect e il suo bottone nascono chiusi.
     *
     * <p>Il riquadro dice «non c'è nessun allenamento da importare, ecco come condividerli»: detto
     * prima di aver letto è un consiglio dato a caso, e detto a chi apre la pagina dal sito è un
     * consiglio su un telefono che non c'è. Lo apre lo script, dopo una lettura riuscita che non ha
     * trovato niente.
     *
     * <p>Il bottone che apre Health Connect nasce chiuso pure lui e dentro al riquadro: lo mostra
     * solo un ponte che sa aprirla, e se poi non ci riesce si richiude. Sotto restano le istruzioni
     * scritte, che valgono ovunque — <i>«lo user medio non sa collegare Health a Health Connect»</i>
     * si risolve saltandogli la strada, non lasciandogli un bottone morto.
     */
    @Test
    @DisplayName("il consiglio e il bottone per Health Connect nascono chiusi")
    void theHintWaitsForAReading() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
        });

        assertThat(openingTag(page, "data-health-hint"))
                .as("il riquadro si apre dopo una lettura, non a pagina aperta")
                .contains("hidden");
        for (String quickLink : new String[] {"data-health-quick-grant", "data-health-quick-open"}) {
            assertThat(openingTag(page, quickLink))
                    .as("%s: il collegamento rapido e la riga che lo spiega si aprono insieme,"
                            + " e solo su un ponte che sa farlo", quickLink)
                    .contains("hidden");
        }
        // Ristretto al riquadro, non a tutta la pagina: «Health Connect» compare anche altrove
        // quando il ponte ha risposto, e una ricerca larga direbbe di sì anche a riquadro vuoto.
        String block = page.substring(page.indexOf("data-health-hint"),
                page.indexOf("data-health-read"));
        assertThat(block)
                .as("le istruzioni a parole ci sono comunque: valgono anche senza bottone")
                .contains("Health Connect")
                .as("e nominano la categoria con il nome che porta sul telefono: l'interruttore si"
                        + " chiama «Attività», e «Esercizio» è una voce dentro di essa")
                .contains("Attivit\u00e0");
    }

    /**
     * La carta porta le parole di tutti e due i magazzini, e nessuna nomina l'altro.
     *
     * <p>Il server non sa che telefono sta guardando la pagina: lo User-Agent dice se è il
     * contenitore, non cosa c'è dentro. Quindi manda entrambe le versioni e sceglie lo script,
     * quando il ponte ha detto chi è. Prima ne mandava una sola, scritta per Health Connect, e su
     * un iPhone avrebbe detto di aprire una schermata che non esiste — un'istruzione sbagliata
     * costa più di un'istruzione assente, perché la si segue.
     *
     * <p>La prova che conta è l'ultima: la versione per Salute Apple non deve contenere «Health
     * Connect», e viceversa. È un controllo su un'assenza, quindi ristretto all'attributo che si
     * sta nominando e non a tutta la pagina.
     */
    @Test
    @DisplayName("ogni magazzino ha le sue parole, e non nomina quello dell'altro telefono")
    void eachStoreSpeaksItsOwnLanguage() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
        });

        for (String pair : new String[] {"hint-how", "denied-how", "open-why", "open-label",
                "unavailable"}) {
            String android = attribute(page, "data-" + pair + "-hc");
            String apple = attribute(page, "data-" + pair + "-hk");
            assertThat(android).as("%s: la versione Android c'è", pair).isNotBlank();
            assertThat(apple).as("%s: e quella iPhone pure", pair).isNotBlank();
            assertThat(apple).as("%s: due telefoni, due frasi", pair).isNotEqualTo(android);
            assertThat(apple)
                    .as("%s: su un iPhone non si nomina Health Connect", pair)
                    .doesNotContain("Health Connect");
        }
    }

    /**
     * Ogni gancio che lo script cerca nella pagina esiste nella pagina.
     *
     * <p>Scritto perché uno non c'era. Lo script riscriveva la riga del riquadro con le parole del
     * magazzino che aveva risposto cercando {@code [data-health-hint-how]}, e quell'attributo nel
     * markup non c'era mai stato: la sostituzione non trovava niente, non falliva, e su un iPhone
     * si leggevano le istruzioni per Health Connect. Nessun test lo vedeva perché i due lati erano
     * d'accordo ciascuno con se stesso — il markup aveva le sue frasi, lo script il suo elenco.
     *
     * <p>Quindi il confronto è fra i due: i selettori si ricavano dal sorgente dello script, uno
     * per uno, e ognuno deve comparire nella pagina resa. È un fatto sulla sorgente da una parte —
     * quali selettori esistono — e la pagina vera dall'altra.
     */
    @Test
    @DisplayName("ogni [data-health-...] che lo script cerca esiste nella pagina")
    void everyHookTheScriptLooksForIsOnThePage() throws java.io.IOException {
        String script = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/js/health-sync.js"));
        // Con il consenso dato, perche' un gancio condizionato dal server - il comando di
        // cancellazione - esiste solo se c'e' qualcosa da ritirare, e renderlo senza vorrebbe dire
        // chiedere allo script di non cercarlo mai.
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", true);
            context.setVariable("healthConsent", new app.myono.repository.HealthConsentRepository
                    .State(java.util.Set.of("steps", "workouts", "sleep"), java.util.Map.of()));
        });

        var hooks = new java.util.LinkedHashSet<String>();
        var matcher = java.util.regex.Pattern
                .compile("querySelector\\('\\[(data-health-[a-z-]+)\\]'\\)").matcher(script);
        while (matcher.find()) {
            hooks.add(matcher.group(1));
        }

        assertThat(hooks).as("i selettori si ricavano dallo script, e ce ne sono").isNotEmpty();
        assertThat(hooks).allSatisfy(hook -> assertThat(page)
                .as("lo script cerca [%s] e la pagina non ce l'ha: la sostituzione non trova"
                        + " niente e non fallisce", hook)
                .contains(hook));
    }

    private static String attribute(String page, String name) {
        var matcher = java.util.regex.Pattern
                .compile(java.util.regex.Pattern.quote(name) + "=\"([^\"]*)\"").matcher(page);
        assertThat(matcher.find()).as("%s c'è", name).isTrue();
        return matcher.group(1);
    }

    /** E senza niente da ritirare non c'è niente da premere. */
    @Test
    @DisplayName("senza consenso non c'è nessun comando per cancellare")
    void nothingToWithdrawNothingToPress() {
        String page = render(context -> {
            context.setVariable("healthEnabled", true);
            context.setVariable("nativeApp", false);
        });

        assertThat(count(page, "data-health-erase")).isZero();
    }

    /** E con il flag spento non c'è né l'una né l'altra: una sola manopola, nessuno stato a metà. */
    @Test
    @DisplayName("con app.health.enabled falso la carta non esiste per nessuno dei due")
    void theFlagClosesBothHalves() {
        for (boolean insideTheApp : new boolean[] {false, true}) {
            String page = render(context -> {
                context.setVariable("healthEnabled", false);
                context.setVariable("nativeApp", insideTheApp);
            });
            assertThat(page).doesNotContain(PANEL).doesNotContain("data-health-card");
        }
    }

    /**
     * Il riconoscimento del contenitore, sulla stringa che il contenitore manda davvero.
     *
     * <p>Con il confine di parola, perché un `contains` nudo trova un nome dentro un nome più lungo
     * — `UnusedMessageKeyTest` ci è già cascato — e questa volta la frase sbagliata comparirebbe a
     * chi ha il telefono in mano.
     */
    @Test
    @DisplayName("il contenitore si riconosce dal proprio marcatore, non da qualcosa che gli somiglia")
    void theContainerIsRecognisedByItsOwnMarker() {
        assertThat(insideTheApp(
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile MyonoApp/1"))
                .isTrue();
        assertThat(insideTheApp("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0) MyonoApp/2")).isTrue();
        assertThat(insideTheApp("Mozilla/5.0 (Macintosh) Safari/605.1.15")).isFalse();
        assertThat(insideTheApp("MyonoAppleFanSite/1")).isFalse();
        assertThat(insideTheApp("MyonoApp/")).isFalse();
        assertThat(insideTheApp(null)).isFalse();
    }

    /**
     * Dal 22/11 il contenitore ha un nome solo, {@code MyonoApp}: le build di prima del cambio di nome, con un marcatore
     * loro, non si riconoscono più (DECISIONI 2026-11-22 (14)). Un'altra app non passa per la nostra.
     */
    @Test
    @DisplayName("il contenitore si riconosce solo con il suo nome")
    void theContainerHasOneName() {
        assertThat(insideTheApp("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0) MyonoApp/1")).isTrue();
        assertThat(insideTheApp("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0) OtherApp/1")).isFalse();
        assertThat(insideTheApp("MyonoAppleFanSite/1")).isFalse();
        assertThat(insideTheApp("NotMyonoApp/1")).isFalse();
        assertThat(insideTheApp("MyonoApp/")).isFalse();
    }

    /** Through the model attribute the pages actually read, not through an internal helper. */
    private static boolean insideTheApp(String userAgent) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userAgent != null) {
            request.addHeader("User-Agent", userAgent);
        }
        return new NativeAppAdvice("").insideTheApp(request);
    }

    /** Whether the panel was rendered already closed. */
    private static boolean panelIsHidden(String page) {
        int at = page.indexOf("data-health-native-only");
        assertThat(at).as("il pannello è nel markup in tutti e due i casi").isPositive();
        return page.substring(at, page.indexOf('>', at)).contains("hidden");
    }

    private static String script() {
        try {
            return java.nio.file.Files.readString(
                    java.nio.file.Path.of("src/main/resources/static/js/health-sync.js"),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static String render(Consumer<WebContext> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("nativeAppUrl", "");
        // Nessun consenso ancora dato: e' quello che vede chi apre la pagina per la prima volta,
        // che e' anche l'unico stato in cui questo test ha qualcosa da dire.
        context.setVariable("healthConsent", app.myono.repository.HealthConsentRepository.State.NONE);
        model.accept(context);
        return ((TemplateEngine) engine).process("connections/index", Set.of("main"), context);
    }
}
