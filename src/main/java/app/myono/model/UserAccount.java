package app.myono.model;


import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import app.myono.dto.AthleteIntake;
import jakarta.persistence.Column;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;


/**
 * A registered athlete — the platform's own account, independent from any wearable or third-party
 * service (spec §1.2, "identity separation"). Devices come and go; this row and everything hanging
 * off it stay.
 *
 * <p>Named {@code UserAccount} rather than {@code User} to avoid constant confusion with Spring
 * Security's own {@code User} class.
 *
 * <p>The entity never leaves the {@code user} module: callers receive DTOs instead (spec §4.4),
 * which is also what keeps JPA lazy-loading out of the Thymeleaf templates.
 *
 * <p><b>{@code @DynamicUpdate}</b>: a save writes the columns that changed, not the whole row. A
 * whole-row update written from a copy read a moment earlier puts back whatever another request
 * wrote in between - the AI allowance window (scan S-101), and in the same way an account status or
 * a password hash changed at that instant. Row by row it costs nothing: this entity is written a few
 * times a day per athlete.
 */
@Entity
@DynamicUpdate
@Table(name = "users")
public class UserAccount {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Stored normalized (trimmed + lower-cased); a functional unique index enforces uniqueness. */
    @Column(name = "email", nullable = false, length = 320)
    private String email;

    /** BCrypt hash with the {bcrypt} prefix added by DelegatingPasswordEncoder (spec §7.2). */
    @Column(name = "password_hash", nullable = false, length = 72)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role = Role.USER;

    @Column(name = "display_name", nullable = false, length = 80)
    private String displayName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(name = "weight_kg", precision = 5, scale = 2)
    private BigDecimal weightKg;

    /** Monday-to-Sunday Home reminder preference, encoded as seven stable bits. */
    @Column(name = "weight_reminder_days_mask", nullable = false)
    private short weightReminderDaysMask;

    @Column(name = "height_cm", precision = 5, scale = 2)
    private BigDecimal heightCm;

    /** Declared max heart rate; when null the analytics module estimates it as 220 − age. */
    @Column(name = "max_hr")
    private Short maxHr;

    /**
     * The weight the athlete is aiming for, up or down.
     *
     * <p>On the account rather than on the goal row that asks for it (losing or gaining weight), so
     * it survives the goal being unticked and comes back when they change their mind — which is
     * what somebody toggling a checkbox expects, and what a value stored against the row would not
     * do.
     */
    @Column(name = "target_weight_kg", precision = 5, scale = 2)
    private BigDecimal targetWeightKg;

    /** Waist circumference in centimetres; optional input to the body-fat estimate. */
    @Column(name = "waist_cm", precision = 5, scale = 1)
    private BigDecimal waistCm;

    /**
     * Sex and weekly activity level: inputs to the formulas, not decoration.
     *
     * <p>Stored as ids to match the CHECK constraints in V17 and to stay readable in the database,
     * and parsed defensively on the way out like every other enum-backed column here.
     */
    @Column(name = "sex", length = 8)
    private String sex;

    @Column(name = "lifestyle", length = 16)
    private String lifestyle;

    /** Come si definisce: ibrido, corridore, powerlifter... Null: non l'ha detto. */
    @Column(name = "athlete_type", length = 16)
    private String athleteType;

    /**
     * Dove si allena (V253, 25/11): la palestra completa, quella piccola, casa con i manubri, il corpo libero. Null: non
     * l'ha detto, e il piano sceglie come per la palestra completa.
     */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "training_place", length = 16)
    private GymPlace trainingPlace;

    /** Corsa e palestra in giorni diversi. Null: non l'ha detto, e lo si ricava dallo storico. */
    @Column(name = "separate_run_and_gym")
    private Boolean separateRunAndGym;

    /** Mai due attivita' uguali in giorni di fila (30/10, «Organizza»). Null: non l'ha detto, e si possono. */
    @Column(name = "alike_days_apart")
    private Boolean alikeDaysApart;

    /**
     * «Quando approvo io» (V204, 05/11): con {@link #alikeDaysApart} vero, quando tenerle separate farebbe saltare una seduta
     * l'anteprima di «Riorganizza» chiede.
     */
    @Column(name = "alike_asks", nullable = false)
    private boolean alikeAsks;

    /** Neck and hip, for the Navy body-fat estimate. Optional, like the waist they go with. */
    @Column(name = "neck_cm", precision = 4, scale = 1)
    private BigDecimal neckCm;

    @Column(name = "hip_cm", precision = 5, scale = 1)
    private BigDecimal hipCm;

    /**
     * The athlete's own daily ceilings for the nutrition monitor. Null means "use the estimate".
     *
     * <p>Five independent fields rather than one object, because they are consulted independently:
     * somebody who wants 200 g of protein has said nothing about their fat target, and deriving the
     * other three is still the right answer for them. Null is the ordinary state, and it has to stay
     * distinguishable from zero — clearing the field must go back to the estimate, not set a ceiling
     * of nothing.
     */
    @Column(name = "target_kcal")
    private Integer targetKcal;

    @Column(name = "target_protein_g")
    private Short targetProteinG;

    @Column(name = "target_carbs_g")
    private Short targetCarbsG;

    @Column(name = "target_fat_g")
    private Short targetFatG;


    /**
     * When the athlete explicitly consented to processing health data (GDPR art. 9). Required at
     * registration: no consent, no account.
     */
    @Column(name = "health_consent_at", nullable = false)
    private Instant healthConsentAt;

    /**
     * La versione dell'informativa in vigore: quella a cui dice di sì chi si registra oggi, e quella
     * che le due pagine scrivono in cima ({@code TheConsentNamesTheTextItWasGivenToTest} le tiene
     * uguali). Chi cambia il testo la alza.
     */
    public static final String POLICY_VERSION = "1.49";

    /**
     * The set of phone readings the application has (V279): 1 until 09/12, 2 with resting heart rate and HRV. Raise it
     * with a new reading, and everybody past the setup is asked again on the home.
     */
    public static final short PHONE_READS_NOW = 2;

    /**
     * La versione dell'informativa accettata alla registrazione, con il consenso di
     * {@link #healthConsentAt} (scan S-034). Vuota per gli account nati prima del 25/09/2026, quando
     * la versione non si salvava.
     */
    @Column(name = "consented_policy_version", length = 8)
    private String consentedPolicyVersion;

    /**
     * Preferred UI language, stored as a tag ({@code "en"}, {@code "it"}) so the column stays
     * readable in the database and matches the CHECK constraint in the migration.
     */
    @Column(name = "preferred_language", nullable = false, length = 5)
    private String preferredLanguage = SupportedLanguage.DEFAULT.tag();

    /**
     * Preferred colour theme, always {@code "dark"} since 03/10 and read by nobody: the column leaves in two
     * releases ({@code docs/lavoro/DA-FARE.md} §24). The CHECK still allows {@code "light"}, which older rows may hold.
     */
    @Column(name = "preferred_theme", nullable = false, length = 8)
    private String preferredTheme = Theme.DEFAULT.id();

    /**
     * Preferred accent colour, stored as its id to match the CHECK constraint in V16 and to stay
     * readable in the database. Separate from the theme: see {@link Accent}.
     */
    @Column(name = "preferred_accent", nullable = false, length = 16)
    private String preferredAccent = Accent.DEFAULT.id();

    /**
     * Preferred interface style, Bento or Vetro (V226), stored as its id like the accent: the CHECK in the migration
     * and {@link LookStyle} hold the same two values.
     */
    @Column(name = "preferred_style", nullable = false, length = 16)
    private String preferredStyle = LookStyle.DEFAULT.id();

    /** Which drawing the silhouette of the home opens on (V303): the anatomical one when true, the flat one otherwise. */
    @Column(name = "anatomical_figure", nullable = false)
    private boolean anatomicalFigure;

    /**
     * When the guided setup was finished or waved away; null while it is still open.
     *
     * <p>What has been answered is never stored: it is read from the account's own contents ({@code OnboardingService}).
     */
    @Column(name = "onboarding_done_at")
    private Instant onboardingDoneAt;

    /** The guide from the first Home to «Nuovo piano» (V308); null for who entered before it existed. */
    @Enumerated(EnumType.STRING)
    @Column(name = "plan_guide", length = 16)
    private PlanGuide planGuide;

    /**
     * When the athlete chose the consents of the phone's readings - all, some or none (V263, 29/11): on their first Home since
     * 28/12, in the setup before. Null until then.
     */
    @Column(name = "phone_reads_chosen_at")
    private Instant phoneReadsChosenAt;

    /** Which set of phone readings the athlete saw when choosing the consents (V279); see {@link #PHONE_READS_NOW}. */
    @Column(name = "phone_reads_seen", nullable = false)
    private short phoneReadsSeen;

    /**
     * When the athlete let the Myono team study their plans' outcomes without their name (V305, 25/12); null if never given
     * or switched off. Off until switched on: it is health data (GDPR art. 9).
     */
    @Column(name = "research_consent_at")
    private Instant researchConsentAt;

    /** The phone said at sign-up, to send the right app (V311); null for who was here before. */
    @Enumerated(EnumType.STRING)
    @Column(name = "signup_phone")
    private SignupPhone signupPhone;

    /** When the athlete asked for the news of the beta (V312); null if never, or taken back. */
    @Column(name = "news_consent_at")
    private Instant newsConsentAt;

    /** The last answer to the research question, from the home's pop-up or the switch; null until then (V305). */
    @Column(name = "research_answered_at")
    private Instant researchAnsweredAt;

    /**
     * The three answers taken before anything is written for this athlete. See {@code AthleteIntake}
     * for what each one is and why they exist; V48 for the columns.
     *
     * <p>Kept on the account rather than per plan, because they are facts about the athlete and not
     * about one request: a shoulder that will not take an overhead press is the same shoulder whether
     * the request is a gym schedule, a running week or a day of meals.
     */
    @Column(name = "intake_intent", columnDefinition = "text")
    private String intakeIntent;

    @Column(name = "intake_limitations", columnDefinition = "text")
    private String intakeLimitations;

    @Column(name = "intake_diet_conditions", columnDefinition = "text")
    private String intakeDietConditions;

    /**
     * Whether the athlete has said outright that there is nothing to declare about food.
     *
     * <p>Not the same as an empty {@link #intakeDietConditions}, and the difference is the reason the
     * column exists: a blank field is a question nobody answered, and no food plan may be written on
     * the assumption that silence means "no allergies".
     */
    @Column(name = "intake_no_diet_conditions", nullable = false)
    private boolean intakeNoDietConditions;

    @Column(name = "intake_updated_at")
    private Instant intakeUpdatedAt;

    /**
     * How direct the coach is, and how direct the nutrition side is, stored as ids to match the
     * CHECK constraints in V20.
     *
     * <p>Two settings, because somebody who wants to be pushed in the gym does not necessarily want
     * to be pushed about what they ate. Wording only: see {@link CoachTone}.
     */
    @Column(name = "coach_tone", nullable = false, length = 10)
    private String coachTone = CoachTone.DEFAULT.id();

    @Column(name = "nutrition_tone", nullable = false, length = 10)
    private String nutritionTone = CoachTone.DEFAULT.id();

    /**
     * The athlete's IANA time zone, reported by their browser, or null when it is not known yet.
     *
     * <p>Decides where their midnight falls, which is what the nutrition day and the daily
     * expenditure reset on. Null falls back to the configured default; see {@code AthleteClock}.
     */
    @Column(name = "time_zone", length = 64)
    private String timeZone;

    /**
     * Quando finisce la finestra dell'allowance AI in corso.
     *
     * <p>Sta qui e non si ricalcola a ogni lettura, ed e' tutta la correzione: il conteggio partiva
     * dalla mezzanotte nel fuso dell'atleta, e il fuso lo cambia l'atleta. Con offset da UTC-12 a
     * UTC+14 esiste sempre un fuso la cui mezzanotte e' appena passata, quindi bastava cambiarlo per
     * riportare a zero il conteggio del giorno. Deciso all'apertura e scritto, cambiare fuso a meta'
     * giornata non sposta piu' niente.
     *
     * <p><b>E lo scrive una query sola, mai il salvataggio dell'entita'</b> ({@code updatable =
     * false}, {@link app.myono.repository.UserAccountRepository#openAllowanceWindow}). Un salvataggio
     * dell'aspetto o del peso letto un attimo prima dell'apertura riscriveva la riga intera, con la
     * finestra di prima: la domanda dopo ne apriva una nuova e le righe gia' spese non contavano piu'
     * (scan S-101). Alternare tema chiaro e scuro mentre si fa una domanda bastava ad azzerare i
     * tetti per atleta.
     */
    @Column(name = "ai_allowance_from", updatable = false)
    private Instant aiAllowanceFrom;

    @Column(name = "ai_allowance_until", updatable = false)
    private Instant aiAllowanceUntil;

    /**
     * Whether this account may sign in, and why not when it may not.
     *
     * <p>V70, in place of the {@code enabled} boolean that used to say the same thing with one word
     * too few. PENDING unless the sign-up says otherwise ({@code SelfActivation}, 31/12); from there an admin writes ACTIVE.
     */
    @Column(name = "account_status", nullable = false, length = 16)
    private String accountStatus = AccountStatus.PENDING.id();

    /**
     * The saved plan - Gratuito or Pro (V245; the Premium went with V250, 24/11) - which decides how much AI this athlete may spend.
     *
     * <p>A string for the same reason the status above is one: the column is the truth, the enum
     * reads it defensively, and a value nobody recognises falls to the smaller allowance rather
     * than the larger. Written by hand until the «Utenti» page and, one day, a payment provider — see
     * {@link AthletePlan}. The plan in force (a trial, an admin without limits) is computed from this row by
     * {@code AthletePlans} and never stored.
     */
    @Column(name = "plan", nullable = false, length = 10)
    private String plan = AthletePlan.FREE.id();

    /**
     * Il giorno da cui parte il mese del Pro (V245; DECISIONI 2026-11-22 (10), punto 4), o null. Lo scriverà
     * chi assegna il piano - la pagina «Utenti», un comando SQL, i pagamenti - mai un salvataggio dell'account: per
     * questo non è aggiornabile da qui, come la finestra dell'AI sopra (S-101).
     */
    @Column(name = "plan_since", updatable = false)
    private Instant planSince;

    /**
     * Quando finisce la prova di 14 giorni (del Pro dal 24/11; prima del Premium), o null se non c'è né c'è stata (V245). La scrive soltanto
     * {@link app.myono.repository.UserAccountRepository#startTrial}, con un UPDATE condizionato: un salvataggio
     * dell'account letto prima che la prova partisse non la può togliere.
     */
    @Column(name = "trial_ends_at", updatable = false)
    private Instant trialEndsAt;

    /**
     * La prova spetta e non è ancora partita (V245). <b>Vero per un account nuovo</b>: è questo default, e non quello
     * della colonna (falso, per gli iscritti di prima della V245, che per decisione di Luca non la ricevono), a darla a
     * chi si iscrive. Parte all'attivazione, e da lì torna falso con lo stesso UPDATE di {@link #trialEndsAt}.
     */
    @Column(name = "trial_owed", nullable = false, updatable = false)
    private boolean trialOwed = true;

    /**
     * Vale solo per un admin: falso è «Senza limiti», vero è l'admin che vive il piano salvato in {@link #plan}, con i
     * suoi tetti, per provarlo (V245; DECISIONI 2026-11-21 (8), regola 9). Lo scriverà la pagina «Utenti».
     */
    @Column(name = "admin_lives_plan", nullable = false, updatable = false)
    private boolean adminLivesPlan;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /** Required by JPA. */
    protected UserAccount() {
    }

    public UserAccount(UUID id, String email, String passwordHash, String displayName, Instant healthConsentAt) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.healthConsentAt = healthConsentAt;
        this.consentedPolicyVersion = POLICY_VERSION;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Role getRole() {
        return role;
    }

    /** Quando l'account è nato: l'annuncio in chat del 05/11 va solo agli account di prima ({@code CoachNudges}). */
    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(BigDecimal weightKg) {
        this.weightKg = weightKg;
    }

    public int getWeightReminderDaysMask() {
        return weightReminderDaysMask;
    }

    public void setWeightReminderDaysMask(int mask) {
        WeightReminderSchedule.validate(mask);
        this.weightReminderDaysMask = (short) mask;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(BigDecimal heightCm) {
        this.heightCm = heightCm;
    }

    public Short getMaxHr() {
        return maxHr;
    }

    public void setMaxHr(Short maxHr) {
        this.maxHr = maxHr;
    }

    public BigDecimal getTargetWeightKg() {
        return targetWeightKg;
    }

    public void setTargetWeightKg(BigDecimal targetWeightKg) {
        this.targetWeightKg = targetWeightKg;
    }

    public BigDecimal getWaistCm() {
        return waistCm;
    }

    public void setWaistCm(BigDecimal waistCm) {
        this.waistCm = waistCm;
    }

    public Sex getSex() {
        return Sex.fromId(sex).orElse(null);
    }

    public void setSex(Sex value) {
        this.sex = value == null ? null : value.id();
    }

    /** Null when the athlete has not answered; callers apply {@link Lifestyle#DEFAULT} themselves. */
    public Lifestyle getLifestyle() {
        return Lifestyle.fromId(lifestyle).orElse(null);
    }

    public void setLifestyle(Lifestyle value) {
        this.lifestyle = value == null ? null : value.id();
    }

    /** Null quando non l'ha detto, e nessuno sceglie per lui: vedi {@link AthleteType}. */
    public AthleteType getAthleteType() {
        return AthleteType.fromId(athleteType).orElse(null);
    }

    public void setAthleteType(AthleteType value) {
        this.athleteType = value == null ? null : value.id();
    }

    /** Dove si allena, o null se non l'ha detto. */
    public GymPlace getTrainingPlace() {
        return trainingPlace;
    }

    public void setTrainingPlace(GymPlace trainingPlace) {
        this.trainingPlace = trainingPlace;
    }

    public Boolean getSeparateRunAndGym() {
        return separateRunAndGym;
    }

    public void setSeparateRunAndGym(Boolean value) {
        this.separateRunAndGym = value;
    }

    public Boolean getAlikeDaysApart() {
        return alikeDaysApart;
    }

    public void setAlikeDaysApart(Boolean value) {
        this.alikeDaysApart = value;
    }

    public boolean isAlikeAsks() {
        return alikeAsks;
    }

    public void setAlikeAsks(boolean value) {
        this.alikeAsks = value;
    }

    public BigDecimal getNeckCm() {
        return neckCm;
    }

    public void setNeckCm(BigDecimal neckCm) {
        this.neckCm = neckCm;
    }

    public BigDecimal getHipCm() {
        return hipCm;
    }

    public void setHipCm(BigDecimal hipCm) {
        this.hipCm = hipCm;
    }

    public Integer getTargetKcal() {
        return targetKcal;
    }

    public void setTargetKcal(Integer targetKcal) {
        this.targetKcal = targetKcal;
    }

    public Short getTargetProteinG() {
        return targetProteinG;
    }

    public void setTargetProteinG(Short targetProteinG) {
        this.targetProteinG = targetProteinG;
    }

    public Short getTargetCarbsG() {
        return targetCarbsG;
    }

    public void setTargetCarbsG(Short targetCarbsG) {
        this.targetCarbsG = targetCarbsG;
    }

    public Short getTargetFatG() {
        return targetFatG;
    }

    public void setTargetFatG(Short targetFatG) {
        this.targetFatG = targetFatG;
    }


    public SupportedLanguage getPreferredLanguage() {
        // Parsed defensively: if the column ever held an unexpected value, the UI falls back to the
        // default language instead of failing to render.
        return SupportedLanguage.fromTagOrDefault(preferredLanguage);
    }

    public void setPreferredLanguage(SupportedLanguage language) {
        this.preferredLanguage = language.tag();
    }

    public void setPreferredTheme(Theme theme) {
        this.preferredTheme = theme.id();
    }

    public Accent getPreferredAccent() {
        // Parsed defensively, like the theme and the language: an unexpected value in the column
        // falls back to the brand colour rather than reaching the page.
        return Accent.fromIdOrDefault(preferredAccent);
    }

    public void setPreferredAccent(Accent accent) {
        this.preferredAccent = accent.id();
    }

    public LookStyle getPreferredStyle() {
        // Parsed defensively, like the accent: an unexpected value falls back to the default.
        return LookStyle.fromIdOrDefault(preferredStyle);
    }

    public void setPreferredStyle(LookStyle style) {
        this.preferredStyle = style.id();
    }

    public boolean isAnatomicalFigure() {
        return anatomicalFigure;
    }

    public void setAnatomicalFigure(boolean anatomicalFigure) {
        this.anatomicalFigure = anatomicalFigure;
    }

    public Instant getOnboardingDoneAt() {
        return onboardingDoneAt;
    }

    /**
     * Closes the guided setup, and opens the guide to the first plan unless there is one already. Only ever called by
     * {@code OnboardingService}, which keeps it idempotent.
     */
    public void finishOnboarding(boolean hasAPlan) {
        this.onboardingDoneAt = Instant.now();
        this.planGuide = hasAPlan ? PlanGuide.DONE : PlanGuide.FIRST;
    }

    public PlanGuide getPlanGuide() {
        return planGuide;
    }

    /** The guide took the athlete to «Nuovo piano»: until a plan exists it comes back, and can be put off. */
    public void followThePlanGuide() {
        if (planGuide == PlanGuide.FIRST) {
            planGuide = PlanGuide.AGAIN;
        }
    }

    /** The guide is over: a plan exists, or it was put off after the first time. Nothing for who never had it. */
    public void endThePlanGuide() {
        if (planGuide != null) {
            planGuide = PlanGuide.DONE;
        }
    }

    public Instant getPhoneReadsChosenAt() {
        return phoneReadsChosenAt;
    }

    /** I consensi del telefono scelti, la prima volta: una scelta rifatta non sposta la data. */
    public void choosePhoneReads(Instant when) {
        if (phoneReadsChosenAt == null) {
            phoneReadsChosenAt = when;
        }
        phoneReadsSeen = PHONE_READS_NOW;
    }

    /**
     * True for an athlete past the setup who chose the consents before the newest phone reading existed: the home holds
     * the news sheet until «I tuoi consensi» is opened (09/12).
     */
    public boolean hasNewPhoneReadsToSee() {
        return onboardingDoneAt != null && !phoneNeverAsked() && phoneReadsSeen < PHONE_READS_NOW;
    }

    /** A newcomer who has not answered «Collega il telefono» yet: every reading is new to them, and none is news. */
    private boolean phoneNeverAsked() {
        return planGuide != null && phoneReadsChosenAt == null;
    }

    /** «I tuoi consensi» opened: the athlete has seen every phone reading there is now. True if it was news. */
    public boolean seeThePhoneReads() {
        if (!hasNewPhoneReadsToSee()) {
            return false;
        }
        phoneReadsSeen = PHONE_READS_NOW;
        return true;
    }

    /**
     * The one pop-up the home holds: an athlete past the setup is never asked two things at once. On the first day the phone's
     * consents, then the guide to the first plan (28/12); then the news about the phone, and the research consent.
     */
    public enum HomeAsk { NONE, PHONE_CHOICE, PLAN_GUIDE, PLAN_GUIDE_AGAIN, PHONE_READS, RESEARCH }

    private static final java.time.Duration FIRST_WEEK = java.time.Duration.ofDays(7);

    /**
     * What the home asks this athlete now (25/12). The phone's consents only where there is a phone to read ({@code phoneHere}):
     * in a browser they wait for the app, and nothing newer about the phone is told to who has not chosen yet. The research
     * question leaves a newcomer's first week alone.
     */
    public HomeAsk homeAsk(boolean phoneHere, Instant now) {
        if (onboardingDoneAt == null) {
            return HomeAsk.NONE;
        }
        if (phoneNeverAsked() && phoneHere) {
            return HomeAsk.PHONE_CHOICE;
        }
        if (planGuide == PlanGuide.FIRST || planGuide == PlanGuide.AGAIN) {
            return planGuide == PlanGuide.FIRST ? HomeAsk.PLAN_GUIDE : HomeAsk.PLAN_GUIDE_AGAIN;
        }
        if (hasNewPhoneReadsToSee()) {
            return HomeAsk.PHONE_READS;
        }
        boolean firstWeek = planGuide != null && now.isBefore(onboardingDoneAt.plus(FIRST_WEEK));
        return researchAnsweredAt == null && !firstWeek ? HomeAsk.RESEARCH : HomeAsk.NONE;
    }

    /** The research answer: yes keeps the first date it was given on, no takes it away. */
    public void answerResearch(boolean yes, Instant when) {
        researchAnsweredAt = when;
        researchConsentAt = !yes ? null : researchConsentAt == null ? when : researchConsentAt;
    }

    /** The news: yes keeps the first date it was given on, no takes it away. */
    public void answerNews(boolean yes, Instant when) {
        newsConsentAt = !yes ? null : newsConsentAt == null ? when : newsConsentAt;
    }

    public Instant getNewsConsentAt() {
        return newsConsentAt;
    }

    public SignupPhone getSignupPhone() {
        return signupPhone;
    }

    public void setSignupPhone(SignupPhone signupPhone) {
        this.signupPhone = signupPhone;
    }

    public Instant getResearchConsentAt() {
        return researchConsentAt;
    }

    public Instant getResearchAnsweredAt() {
        return researchAnsweredAt;
    }

    /**
     * The three answers taken before a plan is written. See {@code AthleteIntake}.
     *
     * <p>Read and written together, because they are one act: the athlete is answering three
     * questions on one form, and a setter each would let half an answer be stored.
     */
    public AthleteIntake getIntake() {
        return new AthleteIntake(
                intakeIntent, intakeLimitations, intakeDietConditions, intakeNoDietConditions);
    }

    public void setIntake(AthleteIntake intake) {
        this.intakeIntent = intake.intent();
        this.intakeLimitations = intake.limitations();
        this.intakeDietConditions = intake.dietConditions();
        this.intakeNoDietConditions = intake.noDietConditions();
        this.intakeUpdatedAt = Instant.now();
    }

    /** Parsed defensively, like every other enum-backed column: an odd value reads as balanced. */
    public CoachTone getCoachTone() {
        return CoachTone.fromIdOrDefault(coachTone);
    }

    public void setCoachTone(CoachTone tone) {
        this.coachTone = tone.id();
    }

    public CoachTone getNutritionTone() {
        return CoachTone.fromIdOrDefault(nutritionTone);
    }

    public void setNutritionTone(CoachTone tone) {
        this.nutritionTone = tone.id();
    }

    /** The stored zone id, or null. Validated before it is written; see {@code AthleteClock}. */
    public String getTimeZone() {
        return timeZone;
    }

    public void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    public Instant getAiAllowanceFrom() {
        return aiAllowanceFrom;
    }

    public Instant getAiAllowanceUntil() {
        return aiAllowanceUntil;
    }

    /**
     * La finestra in memoria, come l'ha appena scritta {@code UserAccountRepository.openAllowanceWindow}:
     * questa copia non arriva al database (le colonne non sono aggiornabili), serve a chi rilegge
     * l'account nella stessa transazione. I due istanti insieme perche' descrivono una cosa sola.
     */
    public void openAiAllowanceWindow(Instant from, Instant until) {
        this.aiAllowanceFrom = from;
        this.aiAllowanceUntil = until;
    }

    public AccountStatus getAccountStatus() {
        return AccountStatus.fromIdOrPending(accountStatus);
    }

    public AthletePlan getPlan() {
        return AthletePlan.fromIdOrFree(plan);
    }

    /** Il giorno da cui parte il mese del piano, o null: vedi il campo. */
    public Instant getPlanSince() {
        return planSince;
    }

    /** La fine della prova, o null: vedi il campo. */
    public Instant getTrialEndsAt() {
        return trialEndsAt;
    }

    /** Se la prova spetta e non è ancora partita: vedi il campo. */
    public boolean isTrialOwed() {
        return trialOwed;
    }

    /** Per un admin: se vive il suo piano salvato invece di «Senza limiti». */
    public boolean isAdminLivesPlan() {
        return adminLivesPlan;
    }

    /** Il consenso dell'iscrizione, per la pagina «I tuoi consensi» (23/10). */
    public Instant getHealthConsentAt() {
        return healthConsentAt;
    }

    /** La versione dell'informativa accettata, o null per gli account di prima del 25/09/2026. */
    public String getConsentedPolicyVersion() {
        return consentedPolicyVersion;
    }

    public void setAccountStatus(AccountStatus status) {
        this.accountStatus = status.id();
    }

    /**
     * What Spring Security asks: may this account sign in.
     *
     * <p>Derived from the status and never stored beside it. Two fields deciding one thing are two
     * truths free to contradict each other, and the one that would win is whichever the sign-in path
     * happened to read.
     */
    public boolean isEnabled() {
        return getAccountStatus().canSignIn();
    }

}
