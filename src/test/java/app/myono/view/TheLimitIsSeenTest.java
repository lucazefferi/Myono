package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.util.HtmlUtils;

import app.myono.controller.AiAllowanceAdvice;
import app.myono.controller.AiLimits;
import app.myono.controller.DashboardCommentController;
import app.myono.dto.ChatReply;
import app.myono.dto.GymCoachReply;
import app.myono.dto.PlanLimit;
import app.myono.model.DashboardBox;
import app.myono.model.PlanInForce;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AiBudgetGuard;
import app.myono.service.DashboardCommentService;
import app.myono.service.MonthlySpend;
import app.myono.service.RenewalMonth;

/**
 * Il limite che si vede (lotto 5 di DA-FARE §97; DECISIONI 2026-11-21 (8), regole 5 e 8; 2026-11-22 (10), punti 5 e 6; le
 * catture approvate 0-limite, 0-avviso).
 *
 * <p><b>Prima</b> (lotto 4): al limite la chat scriveva in rosso una frase provvisoria senza il giorno («torna con la
 * settimana nuova»), il bottone delle foto restava acceso fino al rifiuto del server, la home mostrava la frase del piano
 * come un errore con «Riprova», nessuno avvisava all'80% della settimana, e «Rimasti oggi» con le sue barre era nel menu di
 * tutti. Qui ogni pezzo, reso: il mese del piano va dal 10 novembre al 10 dicembre e oggi è venerdì 20, quindi la
 * settimana si rinnova martedì 24 e il mese il 10 dicembre.
 */
class TheLimitIsSeenTest {

    private static final LocalDate ORIGIN = LocalDate.of(2026, 11, 10);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);

    private static MonthlySpend.Standing standing(MonthlySpend.Stop spend, MonthlySpend.Stop questions,
            MonthlySpend.Stop photos, boolean nearly) {
        return new MonthlySpend.Standing(RenewalMonth.containing(ORIGIN, TODAY), TODAY, spend, questions, photos, nearly,
                0, 0, 0);
    }

    private static AiBudgetGuard.Allowance allowance(PlanInForce plan, MonthlySpend.Standing standing) {
        return new AiBudgetGuard.Allowance(3, 15, 10, 16, plan == PlanInForce.UNLIMITED, standing, plan, true);
    }

    /** Il testo che si legge: senza i tag, con gli apostrofi veri. */
    private static String read(String markup) {
        return HtmlUtils.htmlUnescape(markup.replaceAll("(?s)<svg.*?</svg>", "").replaceAll("<[^>]*>", " "))
                .replaceAll("\\s+", " ");
    }

    /** Il filo che la chat rende a htmx dopo un rifiuto del piano con questo limite. */
    private static String threadAt(PlanLimit limit, String reasonKey) {
        CoachPages.Chat chat = new CoachPages.Chat().answering(ChatReply.unavailable(reasonKey).atThePlanLimit(limit));
        return CoachPages.render(chat.send(true, null, "message", "Ho mangiato tardi, posso spostare il lungo a stasera?"));
    }

    @Test
    @DisplayName("in chat, ogni stop del piano dice che cosa e il giorno vero, in un fumetto di Myono con «Vedi i piani»")
    void theChatSaysTheDayOfEveryStop() {
        Map<String, AiBudgetGuard.Allowance> stops = Map.of(
                "Per oggi hai usato l'AI che il tuo piano ti dà: torna domani.",
                allowance(PlanInForce.TRIAL, standing(MonthlySpend.Stop.SPEND_DAY_REACHED, null, null, true)),
                "Per questa settimana hai usato l'AI che il tuo piano ti dà: torna martedì 24.",
                allowance(PlanInForce.TRIAL, standing(MonthlySpend.Stop.SPEND_WEEK_REACHED, null, null, true)),
                "Per questo mese hai usato l'AI che il tuo piano ti dà: torna il 10 dicembre.",
                allowance(PlanInForce.TRIAL, standing(MonthlySpend.Stop.SPEND_MONTH_REACHED, null, null, true)),
                "Hai finito le domande di questa settimana: tornano martedì 24.",
                allowance(PlanInForce.FREE, standing(null, MonthlySpend.Stop.QUESTIONS_WEEK_REACHED, null, false)));
        stops.forEach((sentence, now) -> {
            String thread = threadAt(now.questionsLimit(), "ai.plan.weekReached");
            assertThat(read(thread)).as(sentence).contains(sentence);
            assertThat(thread).contains("bubble bubble-coach plan-limit-bubble").doesNotContain("alert-error");
            assertThat(thread).as("«Vedi i piani» porta a «I piani»").contains("href=\"/abbonamento\"").contains("Vedi i piani");
            assertThat(thread).as("la domanda torna nella casella").contains("data-question-kept=\"false\"");
        });

        PlanLimit photos = allowance(PlanInForce.FREE, standing(null, null, MonthlySpend.Stop.PHOTOS_WEEK_REACHED, false))
                .photosLimit();
        assertThat(read(threadAt(photos, "ai.plan.photosWeekReached")))
                .contains("Hai finito le foto di questa settimana: tornano martedì 24.");

        PlanLimit pro = allowance(PlanInForce.PRO,
                standing(MonthlySpend.Stop.SPEND_WEEK_REACHED, null, null, true)).questionsLimit();
        assertThat(threadAt(pro, "ai.plan.weekReached")).as("il Pro, senza un piano sopra dal 24/11, vede solo quando torna")
                .contains("torna martedì 24").doesNotContain("/abbonamento");
    }

    @Test
    @DisplayName("le foto spente: la graffetta della chat ha l'aspetto e lo stato dello spento, e dice perché")
    void thePhotoButtonIsOff() {
        CoachPages.Chat chat = new CoachPages.Chat();
        AiBudgetGuard.Allowance off = allowance(PlanInForce.FREE,
                standing(null, null, MonthlySpend.Stop.PHOTOS_WEEK_REACHED, false));
        String clip = clip(CoachPages.render(chat.get("/chat", Map.of("aiLimits", new AiLimits(() -> off)))));
        assertThat(clip).contains("aria-disabled=\"true\"").contains("photo-off").contains("disabled=\"disabled\"");
        assertThat(read(clip)).contains("Hai finito le foto di questa settimana: tornano martedì 24.");

        AiBudgetGuard.Allowance today = allowance(PlanInForce.PRO,
                standing(null, null, MonthlySpend.Stop.PHOTOS_DAY_REACHED, false));
        String todayClip = clip(CoachPages.render(chat.get("/chat", Map.of("aiLimits", new AiLimits(() -> today)))));
        assertThat(todayClip).as("le foto del giorno del Pro finite: spenta anche lei").contains("aria-disabled=\"true\"");
        assertThat(read(todayClip)).contains("Hai finito le foto di oggi: tornano domani.");

        AiBudgetGuard.Allowance on = allowance(PlanInForce.PRO, standing(null, null, null, false));
        String lit = clip(CoachPages.render(chat.get("/chat", Map.of("aiLimits", new AiLimits(() -> on)))));
        assertThat(lit).doesNotContain("aria-disabled").doesNotContain("photo-off").doesNotContain("disabled=");
    }

    private static String clip(String page) {
        Matcher m = Pattern.compile("(?s)<label class=\"chat-clip[^>]*>.*?</label>").matcher(page);
        assertThat(m.find()).as("la graffetta c'è").isTrue();
        return m.group();
    }

    @Test
    @DisplayName("lo spento della graffetta è quello di .btn:disabled, e non il grigio di riposo")
    void theOffClipLooksOff() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("bento", "galassia")) {
            List<Cascade.El> off = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "form.chat-form", "label.chat-clip.photo-off[aria-disabled=true]");
            assertThat(css.winner(off, "background", Cascade.Context.PHONE).value()).as(style).isEqualTo("var(--surface-2)");
            assertThat(css.winner(off, "color", Cascade.Context.PHONE).value()).as(style).isEqualTo("var(--mut2)");
            assertThat(css.winner(off, "cursor", Cascade.Context.PHONE).value()).as(style).isEqualTo("not-allowed");
            assertThat(css.winner(off, "opacity", Cascade.Context.PHONE).value()).as(style).isEqualTo(".72");
            List<Cascade.El> on = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "form.chat-form", "label.chat-clip");
            assertThat(css.winner(on, "background", Cascade.Context.PHONE).value()).as(style).isEqualTo("var(--field)");
        }
    }

    /**
     * Ogni campo che manda una foto al modello si spegne con le foto del piano, e porta la frase: un campo nuovo che se ne
     * dimentica resterebbe acceso fino al rifiuto del server. Non il caricamento dei {@code .FIT} (non chiama il modello),
     * né la foto del profilo, la cartolina e lo sfondo di «Il tuo 2026», che restano sul telefono o nel profilo.
     */
    @Test
    @DisplayName("ogni campo che manda una foto al modello si spegne con il piano, e dice perché")
    void everyPhotoFieldGoesOff() throws IOException {
        List<String> notTheModel = List.of("user/profile.html", "fragments/story.html", "recap/year.html");
        Path root = Path.of("src/main/resources/templates");
        List<Path> pages;
        try (var walk = Files.walk(root)) {
            pages = walk.filter(p -> p.toString().endsWith(".html")).toList();
        }
        int seen = 0;
        for (Path page : pages) {
            String name = root.relativize(page).toString().replace('\\', '/');
            String source = Files.readString(page, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
            Matcher field = Pattern.compile("(?s)<input type=\"file\"[^>]*>").matcher(source);
            while (field.find()) {
                String tag = field.group();
                if (!tag.contains("accept=\"image/*\"") || notTheModel.contains(name)) {
                    continue;
                }
                seen++;
                assertThat(tag).as(name + ": il campo si spegne").contains("th:disabled=\"${photosOff != null}\"");
                assertThat(source).as(name + ": la ragione la legge aiLimits").contains("aiLimits.photos()");
                if (!name.equals("chat/index.html")) {
                    assertThat(source).as(name + ": e sotto c'è la frase con «Vedi i piani»")
                            .contains("fragments/plan-limit :: photos(${photosOff})");
                }
            }
        }
        assertThat(seen).as("la chat, il pasto, la scheda, il piano alimentare, analisi e referti (un foglio solo dal 24/11), "
                + "l'integrazione di una voce, l'ingresso, lo screenshot").isGreaterThanOrEqualTo(8);
    }

    @Test
    @DisplayName("l'avviso all'80% della settimana: oltre la soglia sì, sotto no, a settimana finita no, «Senza limiti» no")
    void theWarningIsOnlyPastTheThreshold() {
        CoachPages.Chat chat = new CoachPages.Chat();
        String warning = "Quasi finita l'AI della settimana: si rinnova martedì 24.";

        AiBudgetGuard.Allowance nearly = allowance(PlanInForce.PRO, standing(null, null, null, true));
        String page = read(CoachPages.render(chat.get("/chat", Map.of("aiLimits", new AiLimits(() -> nearly)))));
        assertThat(page).contains(warning).doesNotContain("%");

        AiBudgetGuard.Allowance under = allowance(PlanInForce.PRO, standing(null, null, null, false));
        assertThat(read(CoachPages.render(chat.get("/chat", Map.of("aiLimits", new AiLimits(() -> under))))))
                .doesNotContain("Quasi finita");

        AiBudgetGuard.Allowance over = allowance(PlanInForce.PRO,
                standing(MonthlySpend.Stop.SPEND_WEEK_REACHED, null, null, true));
        assertThat(over.weekRenewsSoon()).as("a settimana finita parla il fumetto, non «quasi»").isNull();
        AiBudgetGuard.Allowance dayOnly = allowance(PlanInForce.PRO,
                standing(MonthlySpend.Stop.SPEND_DAY_REACHED, null, null, true));
        assertThat(dayOnly.weekRenewsSoon()).as("il giorno fermo, la settimana quasi finita: vero").isEqualTo(
                LocalDate.of(2026, 11, 24));
        AiBudgetGuard.Allowance unlimited = allowance(PlanInForce.UNLIMITED, standing(null, null, null, true));
        assertThat(unlimited.weekRenewsSoon()).as("l'admin «Senza limiti»").isNull();
    }

    /**
     * La Home al tetto del piano (regola 8 della 2026-11-21 (8): «i commenti della Home diventano testo di base»). Fino
     * all'unione con il lotto 6 il riquadro teneva il consiglio di prima, firmato «Myono dice», con sotto «Il coach torna…»:
     * un commento del coach che diceva che il coach non c'era. Ora è come il Gratuito - niente commento del modello, e
     * sulla carta Oggi la nota scritta da Java (sotto) - con la riga grigia di quando torna.
     */
    @Test
    @DisplayName("la Home al tetto del piano: niente rosso, niente «Riprova» e niente consiglio di prima; quando il coach torna")
    void theHomeSaysWhenTheCoachIsBack() {
        UUID athlete = UUID.randomUUID();
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.unavailable("ai.plan.weekReached"));
        Map<DashboardBox, app.myono.dto.BoxAdvice> onFile = new HashMap<>();
        onFile.put(DashboardBox.LOAD, new app.myono.dto.BoxAdvice("Ieri hai spinto: oggi un lento corto.",
                java.time.Instant.parse("2026-11-21T07:00:00Z"), LocalDate.of(2026, 11, 21), true, 1, null));
        when(comments.stored(any())).thenReturn(onFile);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "d@example.com", "Davide", app.myono.model.Role.USER));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.PRO,
                standing(MonthlySpend.Stop.SPEND_WEEK_REACHED, null, null, true)));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = new DashboardCommentController(comments, currentUser, mock(app.myono.service.PainFollowUp.class),
                mock(app.myono.service.AthleteClock.class), new app.myono.service.AthleteTouches(), budget)
                .comment("load", true, true, model);
        Map<String, Object> rendered = new HashMap<>(model);
        rendered.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String markup = TemplatePages.view(view, rendered);

        assertThat(markup).doesNotContain("alert-error").doesNotContain("action=\"/dashboard/comment/load\"");
        assertThat(read(markup)).contains("Il coach torna martedì 24.").doesNotContain("hai usato l'AI");
        assertThat(markup).as("il consiglio di prima non resta, e nemmeno la firma del coach")
                .doesNotContain("Ieri hai spinto").doesNotContain("ai-feedback").doesNotContain("Myono dice");
    }

    /**
     * Solo la parte automatica finita (il 25% del giorno dal 01/12; della settimana prima), con la chat aperta: Davide, 28/11, ha letto «Il coach torna
     * domani» sotto i riquadri, e la chat gli rispondeva. Si sono fermati i commenti della Home, e la riga dice quello.
     */
    @Test
    @DisplayName("la Home con solo i commenti fermi: «I commenti della Home tornano domani», non «Il coach torna»")
    void onlyTheHomeCommentsStop() {
        UUID athlete = UUID.randomUUID();
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.unavailable("ai.plan.dayReached"));
        when(comments.stored(any())).thenReturn(new HashMap<>());
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "d@example.com", "Davide", app.myono.model.Role.USER));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.PRO, new MonthlySpend.Standing(
                RenewalMonth.containing(ORIGIN, TODAY), TODAY, null, null, null, false, 0, 0, 0,
                MonthlySpend.Stop.SPEND_DAY_REACHED, null, null, null)));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = new DashboardCommentController(comments, currentUser, mock(app.myono.service.PainFollowUp.class),
                mock(app.myono.service.AthleteClock.class), new app.myono.service.AthleteTouches(), budget)
                .comment("load", true, true, model);
        Map<String, Object> rendered = new HashMap<>(model);
        rendered.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        assertThat(read(TemplatePages.view(view, rendered))).contains("I commenti della Home tornano domani")
                .doesNotContain("Il coach torna");
    }

    /**
     * Ferme tutte e due, la chat e i commenti fino a domani (dal 01/12 la parte automatica è del giorno, e la settimana non la
     * ferma più): il coach torna domani.
     */
    @Test
    @DisplayName("la chat e i commenti fermi fino a domani: «Il coach torna domani»")
    void theCoachLineSaysTheChatsDay() {
        UUID athlete = UUID.randomUUID();
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.unavailable("ai.plan.dayReached"));
        when(comments.stored(any())).thenReturn(new HashMap<>());
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "d@example.com", "Davide", app.myono.model.Role.USER));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.PRO, new MonthlySpend.Standing(
                RenewalMonth.containing(ORIGIN, TODAY), TODAY, MonthlySpend.Stop.SPEND_DAY_REACHED, null, null, false, 0, 0,
                0, MonthlySpend.Stop.SPEND_DAY_REACHED, null, null, null)));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = new DashboardCommentController(comments, currentUser, mock(app.myono.service.PainFollowUp.class),
                mock(app.myono.service.AthleteClock.class), new app.myono.service.AthleteTouches(), budget)
                .comment("load", true, true, model);
        Map<String, Object> rendered = new HashMap<>(model);
        rendered.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));

        assertThat(read(TemplatePages.view(view, rendered))).contains("Il coach torna domani");
    }

    /**
     * Il rovescio sulla carta Oggi: il riquadro al tetto arriva vuoto (sopra), e la nota di Java deve essere già nella
     * pagina per vedersi. Prima stava solo dove il commento mancava; con un commento salvato la pagina non l'aveva, e al
     * tetto la carta restava con la sola riga grigia. Ora c'è sempre, subito prima del riquadro, e il foglio la nasconde
     * finché il riquadro ha un commento ({@code .readiness-fallback:has(+ .box-comment .ai-feedback)}).
     */
    @Test
    @DisplayName("la carta Oggi ha la nota di Java anche con un commento salvato, subito prima del riquadro che la nasconde")
    void theTodayCardKeepsItsNoteUnderTheComment() {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new app.myono.dto.DashboardSummary(100, 1.0, java.util.List.of(), java.util.List.of(),
                java.util.List.of(), app.myono.dto.DashboardSummary.PlannedWeek.none(),
                app.myono.dto.ConditionToday.none()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new app.myono.dto.DailyCheckInForm());
        model.put("boxComments", Map.of(DashboardBox.LOAD, new app.myono.dto.BoxAdvice("Ieri hai spinto: oggi un lento corto.",
                java.time.Instant.parse("2026-11-22T07:00:00Z"), LocalDate.of(2026, 11, 22), false, 1, null)));
        model.put("boxPending", java.util.Set.of(DashboardBox.LOAD));
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);

        assertThat(page).contains("Ieri hai spinto");
        assertThat(page).as("la nota, e subito dopo il riquadro: il foglio la nasconde con il commento, la mostra senza")
                .containsPattern("(?s)<p class=\"muted readiness-note readiness-fallback\">.*?</p>\\s*<div class=\"box-comment\"");
        String css;
        try {
            css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        assertThat(css).contains(".readiness-fallback:has(+ .box-comment .ai-feedback) { display: none; }");
    }

    /**
     * La barra di consumo per tutti (28/11, DECISIONI 2026-11-28): il menu di un atleta la legge da {@code aiLimits}, una
     * lettura alla prima pagina che la chiede; fino al 28/11 «Rimasti oggi» era solo degli admin.
     */
    @Test
    @DisplayName("la barra di consumo è nel menu di tutti, dalla lettura sola di aiLimits")
    void theBarIsInEveryonesDrawer() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(athlete, "g@example.com", "Giulia",
                app.myono.model.Role.USER)));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        AiAllowanceAdvice advice = new AiAllowanceAdvice(current, budget, mock(app.myono.service.AiSpendMeter.class),
                mock(app.myono.controller.CurrentAthlete.class));
        AiLimits limits = advice.limits();
        verify(budget, never()).allowance(athlete);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.PRO, week("0.35")));

        assertThat(limits.usage()).as("un atleta Pro: la barra").isNotNull();
        assertThat(limits.photos()).isNull();
        verify(budget, org.mockito.Mockito.times(1)).allowance(athlete);
    }

    @Test
    @DisplayName("il menu dice la settimana usata e quando si rinnova; «Senza limiti» niente")
    void theDrawerSaysTheWeek() {
        Map<String, Object> model = new HashMap<>();
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        model.put("aiLimits", new AiLimits(() -> allowance(PlanInForce.PRO, week("0.35"))));
        String drawer = read(TemplatePages.view("fragments/ai-allowance :: counters", model));
        assertThat(drawer).contains("Questa settimana").contains("50% usato").contains("Si rinnova martedì 24");
        // E si rilegge quando il menu si apre (revisione del 28/11): Home, Calendario e Chat cambiano senza ridisegnare il
        // menu, e la barra restava alla cifra del primo caricamento.
        assertThat(TemplatePages.view("fragments/ai-allowance :: counters", model)).contains("id=\"ai-usage\"")
                .contains("hx-get=\"/ai/usage\"").contains("hx-trigger=\"drawer-opened\"");
        assertThat(new app.myono.controller.AiSpendController().usage()).isEqualTo("fragments/ai-allowance :: counters");

        model.put("aiLimits", new AiLimits(() -> allowance(PlanInForce.UNLIMITED, null)));
        assertThat(TemplatePages.view("fragments/ai-allowance :: counters", model)).doesNotContain("ai-left");
        model.put("aiLimits", null);
        assertThat(TemplatePages.view("fragments/ai-allowance :: counters", model)).doesNotContain("ai-left");
    }

    /** Una settimana del Pro di prova, 0,70 $, con {@code dollars} spesi. */
    private static MonthlySpend.Standing week(String dollars) {
        return new MonthlySpend.Standing(RenewalMonth.containing(ORIGIN, TODAY), TODAY, null, null, null, false, 0, 0, 0,
                null, new java.math.BigDecimal(dollars), new java.math.BigDecimal("0.70"), null);
    }
}
