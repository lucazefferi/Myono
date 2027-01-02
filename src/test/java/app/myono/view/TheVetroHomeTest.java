package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import app.myono.controller.AppearanceController;
import app.myono.dto.AthleteProfile;
import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.Role;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.UserService;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.service.AthleteClock;
import app.myono.service.DashboardService;
import app.myono.util.IdGenerator;
import app.myono.service.WeightGuardrail;
import app.myono.service.WeightLogService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.transaction.PlatformTransactionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import app.myono.dto.BoxAdvice;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.MemoryEntry;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.RecoveryFigure;
import app.myono.model.BodyArea;
import app.myono.model.BodyPlace;
import app.myono.model.DashboardBox;
import app.myono.model.MemorySource;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.service.MuscleRecovery;

/**
 * The home in Vetro (22/12, the approved «Misto»: «Va bene implementa»), drawn by the real controller: today, the dial, the
 * check-up and the silhouette in one card, and the last three observations. Bento keeps its own top, and has the silhouette in the condition sheet.
 */
class TheVetroHomeTest {

    private static final Map<String, Object> VETRO = Map.of("style", "galassia");

    private final HomePages pages = new HomePages();
    private final MuscleRecovery recovery = mock(MuscleRecovery.class);

    private static MemoryEntry habit(String words, int daysAgo) {
        Instant born = Instant.now().minus(Duration.ofDays(daysAgo));
        return new MemoryEntry(UUID.randomUUID(), words, MemorySource.INSIGHT, born, born, null, null);
    }

    @BeforeEach
    void anAthleteWhoTrainedTheirLegs() {
        pages.controller.setRecovery(recovery);
        when(recovery.of(eq(BodyPages.ATHLETE), anyBoolean(), any(), any(), any(), any())).thenReturn(new RecoveryFigure(false, List.of(
                new RecoveryFigure.Load(Muscle.QUADRICEPS, .9, Instant.parse("2026-09-28T05:00:00Z"), false),
                new RecoveryFigure.Load(Muscle.GLUTES, .7, null, true)), List.of(
                new RecoveryFigure.Sore(BodyPlace.SHOULDER, BodyArea.Side.RIGHT, 3, false),
                new RecoveryFigure.Sore(BodyPlace.ANKLE_FOOT, BodyArea.Side.LEFT, 0, true),
                new RecoveryFigure.Sore(BodyPlace.COLLARBONE, BodyArea.Side.RIGHT, 0, true))));
        when(pages.memory.listAll(BodyPages.ATHLETE)).thenReturn(List.of(habit("Dormi meglio se ti alleni la mattina", 1),
                habit("Il ginocchio dà fastidio dopo 12 km", 2), habit("Recuperi prima se mangi subito", 3), habit("Quarta", 4)));
    }

    private void trainsToday() {
        when(pages.planned.shownBetween(eq(BodyPages.ATHLETE), any(), any())).thenReturn(List.of(new PlannedSessionView(
                UUID.randomUUID(), SportType.STRENGTH, BodyPages.NOW.today(), null, (short) 50, UUID.randomUUID(), "Parte alta",
                null, PlannedStatus.PLANNED, null, null)));
    }

    /** Drawn from the phone, so this bench has none: the order is read in the template. */
    @Test
    @DisplayName("sotto la carta passi, sonno e battito, in quest'ordine")
    void theThreeTiles() throws Exception {
        String hero = Files.readString(Path.of("src/main/resources/templates/fragments/vetro-hero.html"), StandardCharsets.UTF_8);
        String tiles = hero.substring(hero.indexOf("class=\"vetro-tiles\""));
        List<String> order = java.util.regex.Pattern.compile("readiness-hero :: (\\w+)").matcher(tiles).results()
                .map(tile -> tile.group(1)).toList();
        assertThat(order).containsExactly("stepsTile", "sleepTile", "heartTile");
    }

    @Test
    @DisplayName("la prima carta tiene oggi, il quadrante, il check-up e la sagoma")
    void oneCardWithEverything() throws Exception {
        trainsToday();
        String home = pages.render(VETRO);
        String hero = TemplatePages.element(home, "class=\"vetro-hero");

        assertThat(TemplatePages.element(hero, "class=\"vetro-today\"")).contains("oggi").doesNotContain("oggi ·").contains("Parte alta")
                .contains("50 min");
        assertThat(hero).contains("class=\"vetro-dial\"").contains("dot-field").contains("class=\"checkin-state\"")
                .contains("recovery-figures");
        assertThat(home).as("la testata di Bento non c'è").doesNotContain("class=\"readiness\"");
        assertThat(home).as("nessuna chiave senza testo").doesNotContain("??").endsWith("</main>");
    }

    @Test
    @DisplayName("la sagoma: il carico, i DOMS a puntini, la zona infortunata e i due segni, davanti e dietro")
    void theSilhouette() throws Exception {
        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(recoveryCard).contains("/img/corpo/maschio-fronte-piatta.png").contains("/img/corpo/maschio-retro-piatta.png");
        assertThat(recoveryCard).as("il più carico nell'ultimo colore, l'altro in quello prima")
                .contains("class=\"recovery-load is-load-5\"").contains("class=\"recovery-load is-load-4\"")
                .doesNotContain("fill-opacity").contains("url(#recoveryDots)");
        assertThat(TemplatePages.element(recoveryCard, "class=\"recovery-rows\"")).as("la barra dell'elenco ha il colore del suo gruppo")
                .contains("class=\"recovery-load is-load-5\"").contains("class=\"recovery-load is-load-4\"");
        assertThat(recoveryCard.split("class=\"recovery-pain\"", -1)).as("la spalla si vede da tutte e due le parti, sui due disegni").hasSize(5);
        assertThat(recoveryCard).contains("class=\"recovery-injury\"").contains("url(#recoveryHatch)");
        assertThat(recoveryCard.split("class=\"recovery-ring\"", -1)).as("un radar per ogni pallino: due dolori e quattro infortuni, sui due disegni")
                .hasSize(13);
        assertThat(recoveryCard.split("class=\"recovery-ring is-late\"", -1)).hasSize(13);
        assertThat(recoveryCard).as("gli anelli sotto il loro pallino")
                .containsPattern("(?s)class=\"recovery-ring\"[^>]*>\\s*<circle class=\"recovery-ring is-late\"[^>]*>\\s*<circle r=\"13\" class=\"recovery-pain\"");
    }

    /** Luca, 24/12: «Togli il modello 3d [...] sostituiscilo con la silouette dettagliata [...] quella più anatomica». */
    @Test
    @DisplayName("l'interruttore mette la sagoma anatomica al posto di quella piatta, con gli stessi segni; le sue immagini si chiedono solo allora")
    void theAnatomicalDrawingIsOneTapAway() throws Exception {
        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(recoveryCard).as("piatta finché l'atleta non lo chiede, e niente più 3D").startsWith("<div class=\"recovery\">")
                .doesNotContain("data-view").doesNotContain("recovery-3d").doesNotContain(".bin");
        assertThat(TemplatePages.element(recoveryCard, "data-recovery-turn")).as("un interruttore con le due parole, sul 2D")
                .startsWith("<button type=\"button\"").contains("role=\"switch\"").contains("aria-checked=\"false\"")
                .contains("aria-label=\"Sagoma anatomica\"")
                .containsPattern("(?s)<span class=\"recovery-turn-word is-2d\">2D</span>\\s*<span class=\"recovery-turn-word is-hd\">HD</span>");
        String front = TemplatePages.element(recoveryCard, "class=\"is-anatomy\"");
        assertThat(front).startsWith("<svg").contains("viewBox=\"0 0 352 955\"").as("le immagini aspettano il comando")
                .contains("data-href=\"/img/corpo/maschio-fronte-striato.png\"").contains("data-href=\"/img/corpo/maschio-fronte-fibre.png\"")
                .doesNotContain(" href=");
        assertThat(front).as("il colore sotto le fibre, che gli stanno anche sopra")
                .containsPattern("<g mask=\"url\\(#recovery-fibres-front\\)\">\\s*<path class=\"recovery-load is-load-5\"")
                .containsPattern("(?s)</g>\\s*<image class=\"recovery-fibres\"");
        assertThat(front).as("gli stessi segni, portati sul disegno più alto").contains("url(#recoveryHatch)").contains("class=\"recovery-pain\"")
                .contains("class=\"recovery-injury\"").containsPattern("<g transform=\"translate\\(-?[\\d.]+ 0\\) scale\\(1\\.3643\\)\">");
        assertThat(recoveryCard).as("di schiena le righe del gluteo con i DOMS").contains("data-href=\"/img/corpo/maschio-retro-striato.png\"")
                .containsPattern("<g mask=\"url\\(#recovery-fibres-back\\)\">");
        assertThat(recoveryCard.split("<g>", -1)).as("sulla piatta né maschera né spostamento: due gruppi nudi per vista").hasSize(5);

        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(sheet).contains(".recovery-figure > svg.is-anatomy,\n.recovery[data-view=\"anatomy\"] .recovery-figure > svg { display: none; }")
                .contains(".recovery[data-view=\"anatomy\"] .recovery-figure > svg.is-anatomy { display: block; }")
                .contains(".recovery-fibres { mix-blend-mode: multiply; pointer-events: none; }");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains("closest('[data-recovery-turn]')").contains("box.setAttribute('data-view', 'anatomy')")
                .contains("turn.setAttribute('aria-checked', String(on))")
                .contains("box.querySelectorAll('image[data-href]')").contains("image.setAttribute('href', image.getAttribute('data-href'))");
        assertThat(Files.readString(Path.of("src/main/resources/templates/layout.html"), StandardCharsets.UTF_8))
                .doesNotContain("recovery-3d").doesNotContain("bodyModel");
    }

    /** Luca, 24/12: «Metti uno switch 2D/HD che memorizza come lo ha lasciato utente e rimane così, default 2D». */
    @Test
    @DisplayName("la sagoma si apre sul disegno su cui l'atleta l'ha lasciata: in HD la pagina chiede già le sue immagini, e l'interruttore lo dice")
    void theSilhouetteOpensOnTheDrawingItWasLeftOn() throws Exception {
        when(pages.athlete.profile()).thenReturn(Optional.of(new AthleteProfile("Luca", "luca@example.com", LocalDate.of(1990, 5, 14),
                null, null, null, SupportedLanguage.ITALIAN, Theme.DARK, Accent.PINK, null, null, null, null, null, null, "Europe/Rome",
                LookStyle.GALASSIA, true)));

        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(recoveryCard).as("il disegno anatomico è quello in vista").startsWith("<div class=\"recovery\" data-view=\"anatomy\">")
                .as("e nessuna immagine aspetta un tocco").doesNotContain("data-href");
        assertThat(TemplatePages.element(recoveryCard, "data-recovery-turn")).contains("aria-checked=\"true\"");
        assertThat(TemplatePages.element(recoveryCard, "class=\"is-anatomy\"")).contains(" href=\"/img/corpo/maschio-fronte-striato.png\"")
                .contains(" href=\"/img/corpo/maschio-fronte-fibre.png\"");
        assertThat(recoveryCard).contains(" href=\"/img/corpo/maschio-fronte-piatta.png\"").contains(" href=\"/img/corpo/maschio-retro-striato.png\"");

        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).as("il tocco lo dice all'account, e le Home preparate prima si buttano")
                .contains("fetch('/appearance/figure', { method: 'POST', credentials: 'same-origin', headers: headers, body: 'anatomical=' + on })")
                .contains("document.dispatchEvent(new CustomEvent('figure-changed'));")
                .contains("document.addEventListener('figure-changed', dimentica);");
    }

    @Test
    @DisplayName("il controller ricorda il disegno che riceve, e senza un valore vero non scrive niente")
    void theControllerRemembersTheDrawing() throws Exception {
        UserService users = mock(UserService.class);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        CurrentUser luca = new CurrentUser(UUID.randomUUID(), "luca@example.com", "Luca", Role.USER);
        when(current.get()).thenReturn(luca);
        var mvc = MockMvcBuilders.standaloneSetup(new AppearanceController(users, current)).build();

        mvc.perform(MockMvcRequestBuilders.post("/appearance/figure").param("anatomical", "true"))
                .andExpect(MockMvcResultMatchers.status().isNoContent());
        verify(users).rememberFigure(luca.id(), true);
        mvc.perform(MockMvcRequestBuilders.post("/appearance/figure").param("anatomical", "false"))
                .andExpect(MockMvcResultMatchers.status().isNoContent());
        verify(users).rememberFigure(luca.id(), false);

        mvc.perform(MockMvcRequestBuilders.post("/appearance/figure").param("anatomical", "<script>"))
                .andExpect(MockMvcResultMatchers.status().isBadRequest());
        mvc.perform(MockMvcRequestBuilders.post("/appearance/figure")).andExpect(MockMvcResultMatchers.status().isBadRequest());
        org.mockito.Mockito.verifyNoMoreInteractions(users);
    }

    @Test
    @DisplayName("la scelta sta sull'account, parte dal 2D e arriva al profilo che la Home legge")
    void theChoiceLivesOnTheAccount() {
        UUID id = UUID.randomUUID();
        UserAccount account = new UserAccount(id, "luca@example.com", "x", "Luca", null);
        assertThat(AthleteProfile.from(account).anatomicalFigure()).as("2D di partenza").isFalse();

        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(id)).thenReturn(Optional.of(account));
        new UserService(accounts, mock(UserDisciplineRepository.class), mock(UserGoalRepository.class), new WeightGuardrail(),
                mock(PasswordEncoder.class), mock(IdGenerator.class), mock(PersistentTokenRepository.class), mock(DashboardService.class),
                mock(WeightLogService.class), mock(AthleteClock.class), mock(PlatformTransactionManager.class)).rememberFigure(id, true);

        assertThat(account.isAnatomicalFigure()).isTrue();
        assertThat(AthleteProfile.from(account).anatomicalFigure()).isTrue();
    }

    /** Luca, 23/12: «Bottoni muscoli e 2d/3d sono troppo grande e grezzi», and «Muscoli non parla solo di muscoli». */
    @Test
    @DisplayName("i due comandi sono pastiglie piccole sulla stessa riga, e l'elenco si apre da «Dettagli»")
    void theTwoCommandsAreSmallChips() throws Exception {
        String list = TemplatePages.element(TemplatePages.element(pages.render(VETRO), "class=\"recovery\""), "class=\"recovery-button\"");
        assertThat(list).contains(">Dettagli</span>").contains("is-close\">Chiudi</span>").as("la parola sola, senza icona")
                .doesNotContain("<svg");

        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        String listChip = rule(css, "\n.recovery-button {");
        String turnChip = rule(css, "\n.recovery button.recovery-turn {");
        for (String chip : List.of(listChip, turnChip)) {
            assertThat(chip).contains("top: 16px;").contains("line-height: 26px;").contains("font-size: 13px;")
                    .contains("border: 1px solid var(--glass-rim);").doesNotContain("gradient");
        }
        assertThat(listChip).as("a sinistra dell'interruttore, che è largo 58 con 8 di passo").contains("right: 82px;");
        assertThat(turnChip).contains("right: 16px;").contains("width: 58px;").contains("display: flex;");
        assertThat(css).as("accesa la parola del disegno in vista, l'altra spenta ma leggibile")
                .contains(".recovery-turn-word { flex: 1; border-radius: 13px; color: var(--mut); }")
                .contains(".recovery:not([data-view=\"anatomy\"]) .recovery-turn-word.is-2d,\n.recovery[data-view=\"anatomy\"] .recovery-turn-word.is-hd {"
                        + " background: color-mix(in srgb, var(--accent) 34%, transparent); color: var(--ink); }");
        assertThat(css).as("sotto i 382 punti l'interruttore e «Chiudi» si stringono, o «Chiudi» finisce sull'angolo dell'elenco")
                .containsPattern("@media \\(max-width: 381px\\) \\{\\s*\\.recovery button\\.recovery-turn \\{ width: 48px; \\}\\s*"
                        + "\\.recovery-button \\{ right: 68px; \\}\\s*\\.recovery-list\\[open\\] \\.recovery-button \\{ padding: 0 4px; \\}\\s*\\}");
    }

    private static String rule(String css, String opening) {
        int start = css.indexOf(opening);
        assertThat(start).as(opening).isPositive();
        return css.substring(start, css.indexOf("\n}", start));
    }

    @Test
    @DisplayName("la scala del carico ha cinque colori pieni scritti da ogni tavolozza; il radar gira solo per chi non ha chiesto meno movimento")
    void theScaleAndTheRadar() throws Exception {
        Cascade css = Cascade.app();
        for (int step = 1; step <= RecoveryFigure.STEPS; step++) {
            List<Cascade.El> muscle = Cascade.chain("html[data-style=galassia]", "body", "svg", "path.recovery-load.is-load-" + step);
            assertThat(css.winner(muscle, "fill", Cascade.Context.PHONE).value()).isEqualTo("var(--load-" + step + ")");
        }
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        java.util.Set<String> scales = new java.util.HashSet<>();
        for (String palette : List.of("", "atomic", "chrome", "neon", "tiffany")) {
            int own = palette.isEmpty() ? sheet.indexOf("--accent-base:") : sheet.indexOf(":root[data-accent=\"" + palette + "\"] {\n");
            String block = sheet.substring(own, sheet.indexOf("\n}", own));
            List<String> colours = java.util.regex.Pattern.compile("--load-\\d: (#[0-9a-f]{6});").matcher(block).results()
                    .map(m -> m.group(1)).toList();
            assertThat(colours).as(palette).hasSize(RecoveryFigure.STEPS).doesNotHaveDuplicates();
            assertThat(colours).as(palette + ": «fin troppo accesi», mai l'accento pieno").noneMatch(c -> block.contains("--accent-base: " + c));
            assertThat(scales.add(colours.toString())).as(palette + ": «son tutti uguali» (Davide, 31/12)").isTrue();
        }
        assertThat(sheet).as("il bordo bianco: un pallino rosso spariva su un muscolo carico")
                .contains(".recovery-injury { fill: var(--danger); stroke: #fff; stroke-width: 3; }");
        assertThat(sheet).as("fermo, l'anello non si vede").containsPattern("\\.recovery-ring \\{[^}]*opacity: 0;[^}]*\\}");
        assertThat(sheet).containsPattern("@media \\(prefers-reduced-motion: no-preference\\) \\{\\s*\\.recovery-ring \\{ animation: recovery-radar [^}]*infinite; \\}")
                .contains("@keyframes recovery-radar");
        assertThat(sheet.split("animation: recovery-radar", -1)).as("una dichiarazione sola, dentro quel @media").hasSize(2);
    }

    @Test
    @DisplayName("l'elenco si apre dal bottone e toccando la sagoma, e dice i gruppi con la loro ora, i DOMS e dove fa male")
    void theListOfTheMuscles() throws Exception {
        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(TemplatePages.element(recoveryCard, "class=\"recovery-figures\"")).contains("data-recovery-open")
                .contains("data-tappable");
        assertThat(TemplatePages.element(recoveryCard, "class=\"recovery-list\"")).startsWith("<details")
                .contains("Gambe ancora cariche").contains("pronti lun 7:00").contains("DOMS oggi").contains("Spalla dx · dolore 3")
                .contains("Caviglia o piede sx").contains("Clavicola dx · infortunio");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains("[data-recovery-open]").contains(".recovery-list");
    }

    /** 23/12: a fracture of the ribs was not on the silhouette; the coach now reads where an injury is. */
    @Test
    @DisplayName("un infortunio letto sulle costole ha il suo pallino sulla sagoma e il suo nome nell'elenco, in italiano e in inglese")
    void aPlaceFinerThanTheZones() throws Exception {
        when(recovery.of(eq(BodyPages.ATHLETE), anyBoolean(), any(), any(), any(), any())).thenReturn(new RecoveryFigure(false,
                List.of(), List.of(new RecoveryFigure.Sore(BodyPlace.RIBS, BodyArea.Side.RIGHT, 0, true))));
        String recoveryCard = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");

        assertThat(TemplatePages.element(recoveryCard, "class=\"recovery-list\"")).contains("Costole dx · infortunio");
        assertThat(recoveryCard).as("il pallino dell'infortunio, di fronte e da dietro")
                .containsPattern("(?s)class=\"recovery-injury\".*class=\"recovery-injury\"");
        // With the calf, the ankle and the collarbone it was the fourth, and the list stopped at three: all of them are named,
        // and a row of the muscles makes room.
        Instant ready = Instant.parse("2026-09-28T05:00:00Z");
        when(recovery.of(eq(BodyPages.ATHLETE), anyBoolean(), any(), any(), any(), any())).thenReturn(new RecoveryFigure(false,
                List.of(new RecoveryFigure.Load(Muscle.QUADRICEPS, .9, ready, false), new RecoveryFigure.Load(Muscle.GLUTES, .7, ready, false),
                        new RecoveryFigure.Load(Muscle.CALVES, .5, ready, false)),
                List.of(new RecoveryFigure.Sore(BodyPlace.CALF, BodyArea.Side.BOTH, 4, false),
                        new RecoveryFigure.Sore(BodyPlace.ANKLE_FOOT, BodyArea.Side.LEFT, 0, true),
                        new RecoveryFigure.Sore(BodyPlace.COLLARBONE, BodyArea.Side.RIGHT, 0, true),
                        new RecoveryFigure.Sore(BodyPlace.RIBS, BodyArea.Side.RIGHT, 0, true))));
        String list = TemplatePages.element(pages.render(VETRO), "class=\"recovery-list\"");
        assertThat(list).contains("Polpaccio dx e sx · dolore 4").contains("Clavicola dx · infortunio").contains("Costole dx · infortunio");
        assertThat(TemplatePages.element(list, "class=\"recovery-rows\"").split("<li", -1)).as("due gruppi, per far posto").hasSize(3);

        java.util.Properties italian = new java.util.Properties();
        java.util.Properties english = new java.util.Properties();
        try (var it = Files.newBufferedReader(Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8);
                var en = Files.newBufferedReader(Path.of("src/main/resources/messages.properties"), StandardCharsets.UTF_8)) {
            italian.load(it);
            english.load(en);
        }
        for (BodyPlace place : BodyPlace.values()) {
            if (place != BodyPlace.NOWHERE) {
                assertThat(italian.getProperty(place.messageKey())).as(place.name()).isNotBlank();
                assertThat(english.getProperty(place.messageKey())).as(place.name()).isNotBlank();
            }
        }
    }

    @Test
    @DisplayName("le ultime tre osservazioni con il giorno, e quante altre ce ne sono")
    void theLastThreeObservations() throws Exception {
        String notes = TemplatePages.element(pages.render(VETRO), "id=\"memory\"");

        assertThat(notes).startsWith("<a").contains("href=\"/memory\"");
        assertThat(notes.split("<li>", -1)).hasSize(4);
        assertThat(notes).contains("Dormi meglio se ti alleni la mattina").contains("altre 1").doesNotContain("Quarta");
        assertThat(notes).contains("Ultime osservazioni");

        // Luca, 23/12: «Sono sparite le ultime osservazioni da sotto la home». The week is of Bento: here the last saved stay.
        when(pages.memory.listAll(BodyPages.ATHLETE)).thenReturn(List.of(habit("Recuperi meglio dopo due giorni facili", 9),
                habit("Il lungo ti riesce meglio al mattino", 30)));
        assertThat(TemplatePages.element(pages.render(VETRO), "id=\"memory\"")).contains("Recuperi meglio dopo due giorni facili")
                .contains("Il lungo ti riesce meglio al mattino").doesNotContain("memory-more");
        assertThat(pages.render(Map.of("style", "bento"))).as("in Bento la carta è delle nuove, della settimana").doesNotContain("id=\"memory\"");
    }

    @Test
    @DisplayName("un giorno di riposo lo dice, e chi non ha niente da mostrare non ha una sagoma vuota")
    void aRestDay() throws Exception {
        assertThat(TemplatePages.element(pages.render(VETRO), "class=\"vetro-today\"")).contains("Riposo");

        pages.controller.setRecovery(null);
        assertThat(pages.render(VETRO)).contains("has-no-figure").doesNotContain("recovery-figures");
    }

    /** Davide, 28/12, over a gym done at 17:35 that was in no programme: «Perché dice oggi riposo?». */
    @Test
    @DisplayName("un allenamento fatto oggi non è un riposo: la carta dice lo sport e i minuti, e lo apre; uno di ieri non conta")
    void aWorkoutOfTodayIsNotRest() throws Exception {
        java.util.UUID session = java.util.UUID.randomUUID();
        var noon = BodyPages.NOW.today().atTime(12, 0).atZone(BodyPages.NOW.zone());
        when(pages.dashboard.summaryFor(BodyPages.ATHLETE)).thenReturn(summaryWith(gym(noon.toInstant(), session)));
        assertThat(TemplatePages.element(pages.render(VETRO), "class=\"vetro-today\"")).doesNotContain("Riposo")
                .contains("href=\"/sessions/" + session + "\"").contains("oggi · Fatta").contains("<b>Palestra</b>")
                .contains("<small>55 min</small>");

        when(pages.dashboard.summaryFor(BodyPages.ATHLETE)).thenReturn(summaryWith(gym(noon.minusDays(1).toInstant(), session)));
        assertThat(TemplatePages.element(pages.render(VETRO), "class=\"vetro-today\"")).contains("Riposo");
    }

    private static app.myono.dto.DashboardSummary summaryWith(app.myono.dto.ActivitySummary workout) {
        return new app.myono.dto.DashboardSummary(0, null, List.of(), List.of(workout), List.of(),
                app.myono.dto.DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none());
    }

    private static app.myono.dto.ActivitySummary gym(java.time.Instant at, java.util.UUID session) {
        return new app.myono.dto.ActivitySummary(java.util.UUID.randomUUID(), at, "STRENGTH", "Parte alta", 3300, null, null, null,
                null, null, null, null, null, "IN_APP", session, null, null, null);
    }

    /** «Chiedi a myono sopra al box myono dice» (Luca, 23/12), whatever the box holds: a comment, a wait, nothing before the check-up. */
    @Test
    @DisplayName("la riga per chiedere è una sola: in Vetro sopra a quello che dice Myono, in Bento sotto")
    void theLineToAskComesFirst() throws Exception {
        BoxAdvice written = new BoxAdvice("<p>Oggi resta senza seduta.</p>", BodyPages.NOW.moment().toInstant(), BodyPages.NOW.today(), false, 1, "oggi");
        Map<String, Runnable> states = new LinkedHashMap<>();
        states.put("niente di scritto", () -> { });
        states.put("in attesa", () -> when(pages.comments.needingAdvice(eq(BodyPages.ATHLETE), any(), any(), any(), any()))
                .thenReturn(Set.of(DashboardBox.LOAD)));
        states.put("con il commento", () -> when(pages.comments.stored(eq(BodyPages.ATHLETE), any()))
                .thenReturn(new EnumMap<>(Map.of(DashboardBox.LOAD, written))));
        states.put("prima del check-up", () -> when(pages.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(true));

        for (var state : states.entrySet()) {
            state.getValue().run();
            for (String style : List.of("galassia", "bento")) {
                String home = pages.render(Map.of("style", style));
                int box = Math.max(home.indexOf("id=\"comment-load\""), home.indexOf("readiness-fallback"));
                assertThat(home.split("class=\"box-chat-ask\"", -1)).as(state.getKey() + ", " + style).hasSize(2);
                assertThat(box).as(state.getKey() + ", " + style).isPositive();
                assertThat(home.indexOf("class=\"box-chat-ask\"") < box).as(state.getKey() + ", " + style).isEqualTo("galassia".equals(style));
            }
        }
    }

    @Test
    @DisplayName("il commento che arriva da solo in Vetro non porta una seconda riga per chiedere")
    void theCommentThatArrivesHasNoLine() {
        Map<String, Object> model = new HashMap<>(Map.of("box", DashboardBox.LOAD, "boxCommentPending", false, "boxAdvice",
                new BoxAdvice("<p>Oggi resta senza seduta.</p>", BodyPages.NOW.moment().toInstant(), BodyPages.NOW.today(), false, 1, "oggi")));
        model.put("when", new AvailableInTheAppTest.Clock(BodyPages.NOW.moment().getZone()));
        assertThat(TemplatePages.view("fragments/box-comment :: comment", model)).contains("class=\"box-chat-ask\"");
        model.put("style", "galassia");
        assertThat(TemplatePages.view("fragments/box-comment :: comment", model)).contains("Oggi resta senza seduta.")
                .doesNotContain("class=\"box-chat-ask\"");
    }

    /** 30/12, Davide: «falla proprio appena percettibile e con un effetto tipo scanner in color accento da alto a basso». */
    @Test
    @DisplayName("toccata, la sagoma si muove appena e una linea dell'accento la percorre dall'alto in basso")
    void aTapScansTheBody() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        Cascade sheet = Cascade.app();
        for (String tapped : List.of("svg.is-tapped-icon", "svg.recovery-solid.is-tapped-icon")) {
            assertThat(sheet.winner(Cascade.chain("html[data-style=galassia]", "body", "div.recovery", "div.recovery-figures",
                    "figure.recovery-figure", tapped), "animation-name", Cascade.Context.PHONE).value()).isEqualTo("tap-beat-body");
        }
        assertThat(css).contains("@keyframes tap-beat-body { 40% { scale: .99; } }")
                .containsPattern("@keyframes recovery-scan \\{\\s*0% \\{ transform: translateY\\(-100%\\)[^@]*100% \\{ transform: translateY\\(0\\)")
                .containsPattern("\\.recovery-scan::before \\{[^}]*border-bottom: 2px solid color-mix\\(in srgb, var\\(--accent\\)");
        String card = TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");
        assertThat(card.split("class=\"recovery-scan\"", -1)).as("davanti e dietro").hasSize(3);
    }

    @Test
    @DisplayName("Bento resta com'è: la sua testata, una nota sola, e la sagoma solo nel foglio della condizione")
    void bentoIsAsItWas() throws Exception {
        String home = pages.render(Map.of("style", "bento"));

        assertThat(home).contains("class=\"readiness\"").doesNotContain("vetro-hero").doesNotContain("recovery-figures");
        assertThat(TemplatePages.element(home, "id=\"memory\"")).doesNotContain("memory-rows");
        verify(recovery).of(any(), anyBoolean(), any(), any(), any(), any());
    }

    /** 02/01, Davide: «Ho scritto che ho la febbre. E mi aspetto un alone rosso sulla testa». */
    @Test
    @DisplayName("con la febbre un alone rosso sulla testa in ogni disegno, ognuno con la sua sfumatura; senza, niente")
    void aFeverIsARedHaloOnTheHead() throws Exception {
        assertThat(pages.render(VETRO)).doesNotContain("recovery-fever");

        app.myono.dto.RecoveryFigure well = mock(app.myono.dto.RecoveryFigure.class);
        when(well.withFever(org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(new RecoveryFigure(false, List.of(), List.of()).withFever(true));
        when(recovery.of(eq(BodyPages.ATHLETE), anyBoolean(), any(), any(), any(), any())).thenReturn(well);
        String page = pages.render(VETRO);

        List<String> ids = java.util.regex.Pattern.compile("<radialGradient id=\"([^\"]*-fever-[^\"]*)\"").matcher(page).results()
                .map(found -> found.group(1)).toList();
        assertThat(ids).isNotEmpty().doesNotHaveDuplicates().allSatisfy(id -> assertThat(page).contains("fill=\"url(#" + id + ")\""));
        assertThat(TemplatePages.element(page, "class=\"recovery-list\"")).contains("febbre");
    }
}
