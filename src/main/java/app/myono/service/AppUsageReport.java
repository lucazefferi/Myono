package app.myono.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AppUsagePage;
import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.PlanInForce;
import app.myono.model.UsedFeature;
import app.myono.repository.AppUsageRepository;
import app.myono.security.AdminAccounts;

/**
 * La pagina «App» degli admin: per cosa si usa Myono, contato senza sapere chi (DECISIONI 2026-11-21 (8), regola 10;
 * 2026-11-22 (10), punto 8; lotto 7 di DA-FARE §97).
 *
 * <p><b>Da dove viene ogni numero.</b> Le funzioni che lasciano una riga con l'atleta si contano dalla loro tabella - gli
 * usi e le persone diverse ({@link AppUsageRepository#featuresSince}); quella che non ne lascia (aprire «Riorganizza la
 * settimana») solo negli usi, dal contatore anonimo ({@link FeatureUses}), e la riga non dice persone. Il dispositivo, le
 * letture riuscite delle schede, i piani aperti e i limiti toccati vengono dai contatori; «chi torna» dalle aperture e
 * dalla data d'iscrizione; temi e palette dalle preferenze salvate degli atleti attivi. Gli attivi sono chi ha aperto
 * l'app nel periodo ({@code app_opens}): la tabella nasce con V246, quindi nei primi giorni sono pochi.
 *
 * <p><b>Niente cache</b>: la pagina si apre di rado e mette insieme i dati di tutti, e una cache con dati di più atleti
 * vuole un criterio che qui non c'è ({@code CacheKeyTenantTest}). Cinque query per pagina, nessuna per atleta o per
 * funzione.
 */
@Service
public class AppUsageReport {

    /** I periodi che la pagina offre; un altro valore è il periodo di partenza. */
    public static final List<Integer> PERIODS = List.of(7, 30, 90);
    public static final int DEFAULT_PERIOD = 30;

    /** Le funzioni della pagina: la chiave della query o del contatore, e il suo nome. */
    enum Feature {
        COACH_QUESTION, MEAL_PHOTO, WORKOUT_STARTED, MEAL_WORDS, CHECK_UP, WEIGHT, WORKOUT_BY_HAND, REPLAN,
        CARD_CREATED, CARD_PHOTO, LAB_OR_REPORT, PLAN_CREATED, DIET_PLAN;

        String nameKey() {
            return "admin.app.feature." + name();
        }
    }

    /** I piani che possono toccare un limite, nell'ordine della cattura. */
    private static final List<PlanInForce> LIMITED = List.of(PlanInForce.FREE, PlanInForce.TRIAL, PlanInForce.PRO,
            PlanInForce.PREMIUM);

    private final AppUsageRepository usage;
    /** Chi non si conta (25/11): gli admin, cioè chi costruisce l'app e non chi la usa. */
    private final AdminAccounts admins;
    private final Clock clock;

    @Autowired
    public AppUsageReport(AppUsageRepository usage, AdminAccounts admins) {
        this(usage, admins, Clock.systemUTC().withZone(AppOpens.ZONE));
    }

    AppUsageReport(AppUsageRepository usage, AdminAccounts admins, Clock clock) {
        this.usage = usage;
        this.admins = admins;
        this.clock = clock;
    }

    /** Il periodo chiesto, se è uno dei tre; altrimenti quello di partenza. */
    public static int periodOf(Integer asked) {
        return asked != null && PERIODS.contains(asked) ? asked : DEFAULT_PERIOD;
    }

    /** La pagina per gli ultimi {@code days} giorni, oggi compreso, nel fuso di Roma. */
    @Transactional(readOnly = true)
    public AppUsagePage of(int days) {
        int period = periodOf(days);
        LocalDate today = LocalDate.now(clock);
        LocalDate since = today.minusDays(period - 1L);
        // Senza gli admin (25/11, Luca: «Vogliamo vedere cosa fanno gli utenti non i founder e creatori»): le letture con
        // l'atleta lasciano fuori i loro account; i contatori anonimi non li hanno contati (FeatureUses.count).
        String[] notCounted = admins.emails().toArray(String[]::new);
        Map<String, Long> counters = usage.usesSince(since);

        List<AppUsageRepository.FeatureCount> counted = new ArrayList<>(
                usage.featuresSince(since.atStartOfDay(AppOpens.ZONE).toInstant(), notCounted));
        long replans = counters.getOrDefault(UsedFeature.REPLAN_OPENED.name(), 0L);
        if (replans > 0) {
            counted.add(new AppUsageRepository.FeatureCount(Feature.REPLAN.name(), replans, -1));
        }
        long total = counted.stream().mapToLong(AppUsageRepository.FeatureCount::uses).sum();
        List<AppUsagePage.Bar> features = counted.stream()
                .sorted(Comparator.comparingLong(AppUsageRepository.FeatureCount::uses).reversed()
                        .thenComparing(count -> Feature.valueOf(count.feature()).ordinal()))
                .map(count -> new AppUsagePage.Bar(Feature.valueOf(count.feature()).nameKey(),
                        count.people() < 0 ? "admin.app.uses" : "admin.app.usesAndPeople", count.uses(),
                        count.people() < 0 ? null : count.people(), percent(count.uses(), total)))
                .toList();

        AppUsageRepository.StartedAndFinished pairs = usage.startedAndFinishedSince(
                since.atStartOfDay(AppOpens.ZONE).toInstant(), notCounted);
        long cardsRead = counters.getOrDefault(UsedFeature.CARD_PHOTO_READ.name(), 0L);
        long plansOpened = counters.getOrDefault(UsedFeature.PLAN_FORM_OPENED.name(), 0L);
        List<AppUsagePage.Bar> started = List.of(
                pair("workouts", pairs.workoutsStarted(), pairs.workoutsClosed()),
                pair("cardPhotos", pairs.cardPhotos(), cardsRead),
                pair("plans", plansOpened, pairs.plansSaved()),
                pair("mealPhotos", pairs.mealPhotos(), pairs.mealsFromPhotos()));

        long iphone = counters.getOrDefault(UsedFeature.OPEN_IPHONE.name(), 0L);
        long android = counters.getOrDefault(UsedFeature.OPEN_ANDROID.name(), 0L);
        long web = counters.getOrDefault(UsedFeature.OPEN_WEB.name(), 0L);
        long opens = iphone + android + web;
        List<AppUsagePage.Bar> devices = List.of(
                new AppUsagePage.Bar("admin.app.device.iphone", "admin.app.opens", iphone, null, percent(iphone, opens)),
                new AppUsagePage.Bar("admin.app.device.android", "admin.app.opens", android, null,
                        percent(android, opens)),
                new AppUsagePage.Bar("admin.app.device.web", "admin.app.opens", web, null, percent(web, opens)));

        List<AppUsagePage.Limits> limits = LIMITED.stream().map(plan -> new AppUsagePage.Limits(
                "privacy.plan." + plan.id(),
                counters.getOrDefault(UsedFeature.limitOf(plan, UsedFeature.Limit.QUESTIONS).name(), 0L),
                counters.getOrDefault(UsedFeature.limitOf(plan, UsedFeature.Limit.PHOTOS).name(), 0L),
                counters.getOrDefault(UsedFeature.limitOf(plan, UsedFeature.Limit.SPEND).name(), 0L))).toList();

        // La settimana d'iscrizione che ha già avuto i suoi trenta giorni: quella finita trentun giorni fa.
        LocalDate cohortTo = today.minusDays(31);
        LocalDate cohortFrom = cohortTo.minusDays(6);
        AppUsageRepository.Returning back = usage.returningOf(cohortFrom, cohortTo, AppOpens.ZONE.getId(), notCounted);
        List<AppUsagePage.Bar> returning = List.of(
                returned("1", back.afterOne(), back.enrolled()),
                returned("7", back.afterSeven(), back.enrolled()),
                returned("30", back.afterThirty(), back.enrolled()));

        List<AppUsageRepository.LookCount> looks = usage.looksOfTheActiveSince(since, notCounted);
        long active = looks.stream().mapToLong(AppUsageRepository.LookCount::athletes).sum();
        List<AppUsagePage.Bar> styles = new ArrayList<>();
        for (LookStyle style : LookStyle.values()) {
            long n = looks.stream().filter(look -> style.id().equals(look.style()))
                    .mapToLong(AppUsageRepository.LookCount::athletes).sum();
            styles.add(new AppUsagePage.Bar("style." + style.id(), "admin.app.people", n, null, percent(n, active)));
        }
        List<AppUsagePage.Bar> accents = new ArrayList<>();
        for (Accent accent : Accent.values()) {
            long n = looks.stream().filter(look -> accent.id().equals(look.accent()))
                    .mapToLong(AppUsageRepository.LookCount::athletes).sum();
            accents.add(new AppUsagePage.Bar("accent." + accent.id(), "admin.app.people", n, null,
                    percent(n, active)));
        }
        accents.sort(Comparator.comparingLong(AppUsagePage.Bar::first).reversed());

        return new AppUsagePage(period, active, total, features, started, devices, limits, cohortFrom, cohortTo,
                back.enrolled(), returning, styles, accents);
    }

    /** Una riga di «Iniziate e finite»: quanti iniziati, quanti finiti, e quanti dei primi sono arrivati in fondo. */
    private static AppUsagePage.Bar pair(String key, long started, long finished) {
        return new AppUsagePage.Bar("admin.app.pair." + key, "admin.app.pair." + key + ".sub", started, finished,
                percent(Math.min(finished, started), started));
    }

    private static AppUsagePage.Bar returned(String days, long back, long enrolled) {
        return new AppUsagePage.Bar("admin.app.back." + days, "admin.app.back.sub", back, enrolled,
                percent(back, enrolled));
    }

    /** La percentuale arrotondata; zero su un totale vuoto, non una divisione per zero. */
    static int percent(long part, long whole) {
        return whole <= 0 ? 0 : (int) Math.round(part * 100.0 / whole);
    }
}
