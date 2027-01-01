package app.myono.service;



import java.util.Map;
import java.util.ArrayList;
import app.myono.model.Experience;
import app.myono.model.SportType;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GoalsForm;
import app.myono.dto.AthleteIntake;
import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.MacroTargetForm;
import app.myono.model.AccountStatus;
import app.myono.model.AthleteGoal;
import app.myono.dto.AthleteProfile;
import app.myono.dto.AuthenticationView;
import app.myono.dto.CoachTones;
import app.myono.dto.ProfileForm;
import app.myono.exception.NotFoundException;
import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.CoachTone;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Profile reads and updates (RF-03).
 *
 * <p>Every method takes the user id explicitly instead of reaching for the security context
 * internally. That keeps the service easy to test and makes the tenant boundary visible in each
 * signature — the caller (a controller) is the one that resolves identity, always from the server
 * side (spec §7.6).
 */
@Service
public class UserService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserAccountRepository users;
    private final UserDisciplineRepository disciplines;
    private final UserGoalRepository goals;
    private final WeightGuardrail guardrail;
    private final PasswordEncoder passwordEncoder;
    private final IdGenerator idGenerator;
    /**
     * The remembered devices, so a password change can revoke them.
     *
     * <p>Spring's repository rather than one of ours: the rows belong to its remember-me service and
     * it is the only thing that writes them. Injected here because "changing my password signs my
     * other devices out" is a rule about accounts, and this is where accounts live.
     */
    private final PersistentTokenRepository rememberedDevices;
    /*
      Le figure della home sono in cache per quindici minuti per atleta, e i bersagli settimanali che
      si scrivono qui sotto ne sono il denominatore: quante sedute e quanti chilometri vuoi fare in
      una settimana. Cambiarli senza svuotare quella cache lascia la home a raccontare la settimana
      di prima - e nel caso peggiore a non raccontare piu' niente, perche' senza bersagli l'anello
      della condizione fisica non ha un rapporto da disegnare e sparisce del tutto.

      E' esattamente quello che e' successo: "dove e' finito il cerchio in alto con x/100". Nessuna
      riga di layout, nessun dato perso - le figure erano quelle di un momento in cui i bersagli non
      c'erano ancora, tenute per un quarto d'ora.
    */
    private final DashboardService dashboard;
    /** Keeps the current profile weight and today's single daily reading as one fact. */
    private final WeightLogService weights;
    private final AthleteClock clock;
    /** The one write of {@link #changePassword}, with the hashes computed before it (14/11). */
    private final org.springframework.transaction.support.TransactionTemplate inOneTransaction;

    public UserService(UserAccountRepository users, UserDisciplineRepository disciplines,
            UserGoalRepository goals, WeightGuardrail guardrail,
            PasswordEncoder passwordEncoder, IdGenerator idGenerator,
            PersistentTokenRepository rememberedDevices, DashboardService dashboard,
            WeightLogService weights, AthleteClock clock,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        this.clock = clock;
        this.inOneTransaction = new org.springframework.transaction.support.TransactionTemplate(transactions);
        this.rememberedDevices = rememberedDevices;
        this.users = users;
        this.disciplines = disciplines;
        this.goals = goals;
        this.guardrail = guardrail;
        this.passwordEncoder = passwordEncoder;
        this.idGenerator = idGenerator;
        this.dashboard = dashboard;
        this.weights = weights;
    }

    /**
     * Il lunedi' della settimana in corso per questo atleta, che e' la settimana da proteggere
     * quando i bersagli cambiano. Nel suo fuso: una modifica fatta di lunedi' notte in Italia
     * appartiene gia' al lunedi', non alla domenica che in UTC sarebbe ancora.
     */
    private java.time.LocalDate thisMonday(UUID userId) {
        return clock.today(userId).with(java.time.DayOfWeek.MONDAY);
    }

    /**
     * Creates an account with an already-hashed password.
     *
     * <p>Called by the {@code auth} module, which owns the policy around registration — password
     * rules, anti-enumeration wording, throttling — while this module owns the table. Hashing stays
     * with the caller so this method cannot be handed a plaintext password by mistake.
     *
     * @param passwordHash an encoded hash, never plaintext
     * @return the new account's id, and whether it opened by itself ({@link SelfActivation})
     * @throws org.springframework.dao.DataIntegrityViolationException when the email was taken
     *     concurrently; the unique index is the only place that can settle that race
     */
    @Transactional
    public Created createAccount(String email, String passwordHash, String displayName,
            Instant healthConsentAt, LocalDate birthDate) {
        UserAccount account = new UserAccount(
                idGenerator.newId(), normalizeEmail(email), passwordHash, displayName.trim(), healthConsentAt);
        // La data di nascita arriva dalla registrazione: le zone di frequenza, il fabbisogno
        // calorico e il punteggio di condizione fisica hanno tutti bisogno di un'eta', e chiederla
        // subito e' quello che fa funzionare la prima schermata invece di mostrarne una calcolata
        // su un valore di riserva.
        account.setBirthDate(birthDate);
        AccountStatus status = selfActivation == null ? AccountStatus.PENDING
                : selfActivation.statusFor(account.getEmail());
        account.setAccountStatus(status);
        users.save(account);
        return new Created(account.getId(), status);
    }

    /**
     * What the sign-up asked besides the account (31/12): the disciplines, without a level, which the setup then does not ask
     * again; calisthenics alone is the gym with its place; the phone the app is sent for; the news, only when ticked.
     */
    @Transactional
    public void keepSignUpAnswers(UUID userId, app.myono.dto.SignUpAnswers said) {
        UserAccount account = require(userId);
        account.setSignupPhone(said.phone());
        account.answerNews(said.news(), Instant.now());
        java.util.Set<app.myono.model.SignupSport> sports = said.sports();
        if (sports.contains(app.myono.model.SignupSport.CALISTHENICS)
                && !sports.contains(app.myono.model.SignupSport.STRENGTH)) {
            account.setTrainingPlace(app.myono.model.GymPlace.CALISTHENICS);
        }
        String other = app.myono.model.PlannedSession.cleanSportName(said.otherSport());
        List<AthleteDiscipline> chosen = java.util.Arrays.stream(app.myono.model.SignupSport.values()).filter(sports::contains)
                .map(app.myono.model.SignupSport::discipline).distinct()
                .filter(sport -> sport != app.myono.model.SportType.OTHER || other != null)
                .map(sport -> new AthleteDiscipline(sport, null, null, AthleteDiscipline.Level.NOTHING_DECLARED,
                        sport == app.myono.model.SportType.OTHER ? other : null))
                .toList();
        if (!chosen.isEmpty()) {
            disciplines.replaceAll(userId, chosen, thisMonday(userId), AthleteDiscipline.Asked.NOTHING);
        }
    }

    /** The phone said at sign-up, or null. */
    @Transactional(readOnly = true)
    public app.myono.model.SignupPhone signupPhoneOf(UUID userId) {
        return users.findById(userId).map(UserAccount::getSignupPhone).orElse(null);
    }

    /** A new account: its id, and the status it was born with (31/12). */
    public record Created(UUID id, AccountStatus status) {
    }

    /** Who opens by themselves; null for the tests that build this class by hand, where every account waits. */
    private SelfActivation selfActivation;

    @org.springframework.beans.factory.annotation.Autowired
    void setSelfActivation(SelfActivation selfActivation) {
        this.selfActivation = selfActivation;
    }

    /**
     * Deletes an account: the remembered devices by hand, then every row that belongs to it
     * through the schema's cascades (RF-12).
     *
     * <p>Relying on {@code ON DELETE CASCADE} rather than deleting table by table is deliberate:
     * a new table added later inherits the behaviour from its foreign key, whereas a hand-written
     * deletion routine has to be remembered.
     *
     * <p><b>One table has no foreign key to inherit from.</b> {@code persistent_logins} is Spring's,
     * keyed on the username as text, so no cascade reaches it — and this method's javadoc said
     * "every row" for months while the athlete's email and last-used dates stayed behind, for ever,
     * after a deletion the privacy notice promised was immediate. Worse than the leftover: a device
     * still holding the cookie could sign into a <em>new</em> account registered under the same
     * address within thirty days, because the series was still in the table and the username
     * resolved to whoever owned it now. Security audit of September 2026, M-2. The email is read
     * before the row goes, because afterwards there is nothing to read it from.
     *
     * <p>The row goes with a {@code DELETE} that counts ({@link UserAccountRepository#deleteTheAccountRow}),
     * not with Hibernate's {@code remove}: a second deletion that waited on the first finds nothing, and
     * that is an answer rather than a 500 (taglio 9, D8, E10).
     *
     * @return true when this call deleted the account, false when it was already gone
     */
    @Transactional
    public boolean deleteAccount(UUID userId) {
        users.findById(userId).ifPresent(account ->
                rememberedDevices.removeUserTokens(account.getEmail()));
        return users.deleteTheAccountRow(userId) > 0;
    }

    /**
     * Cosa l'atleta ha accettato iscrivendosi: il trattamento dei dati di salute (art. 9) e la versione dell'informativa,
     * per la parte «Il tuo account» della pagina «I tuoi consensi» (23/10). Senza interruttore: senza il primo non c'è
     * l'account.
     */
    public record AccountConsent(Instant healthConsentAt, String policyVersion, Instant researchConsentAt,
            Instant researchAnsweredAt, Instant newsConsentAt) {

        public AccountConsent(Instant healthConsentAt, String policyVersion) {
            this(healthConsentAt, policyVersion, null, null, null);
        }

        /** The research consent is on (25/12). */
        public boolean researchOn() {
            return researchConsentAt != null;
        }
    }

    @Transactional(readOnly = true)
    public java.util.Optional<AccountConsent> accountConsentOf(UUID userId) {
        return users.findById(userId).map(account -> new AccountConsent(account.getHealthConsentAt(),
                account.getConsentedPolicyVersion(), account.getResearchConsentAt(), account.getResearchAnsweredAt(),
                account.getNewsConsentAt()));
    }

    /** The research answer, from the home's pop-up or the switch of «I tuoi consensi» (25/12). */
    @Transactional
    public void answerResearch(UUID userId, boolean yes) {
        users.findById(userId).ifPresent(account -> account.answerResearch(yes, Instant.now()));
    }

    /** The news of the beta, on or off, from the switch of «I tuoi consensi» (31/12). */
    @Transactional
    public void answerNews(UUID userId, boolean yes) {
        users.findById(userId).ifPresent(account -> account.answerNews(yes, Instant.now()));
    }

    /**
     * Writes back a hash Spring Security recomputed after a successful login.
     *
     * <p>The hash only: the password was just verified against the old one, so this is a change of
     * encoding and not of credential, and it must not revoke the remembered devices the way
     * {@link #changePassword} does - the athlete did nothing. Called through
     * {@code UserDetailsPasswordService}; see {@code DatabaseUserDetailsService}.
     */
    @Transactional
    public void storeRehashedPassword(String email, String newHash) {
        users.findByEmailIgnoreCase(email).ifPresent(account -> {
            account.setPasswordHash(newHash);
            users.save(account);
        });
    }

    /** The pop-up the home holds for this athlete, if any ({@link UserAccount#homeAsk}). */
    @Transactional(readOnly = true)
    public UserAccount.HomeAsk homeAskOf(UUID userId, boolean phoneHere) {
        return users.findById(userId).map(account -> account.homeAsk(phoneHere, Instant.now())).orElse(UserAccount.HomeAsk.NONE);
    }

    /** The first answer about the phone's readings, whatever it was (28/12): the home asks it once. */
    @Transactional
    public void choosePhoneReads(UUID userId) {
        users.findById(userId).ifPresent(account -> account.choosePhoneReads(Instant.now()));
    }

    /** The guide's button: the athlete is on their way to «Nuovo piano». Back without a plan, they find it with «Più tardi». */
    @Transactional
    public void followThePlanGuide(UUID userId) {
        users.findById(userId).ifPresent(UserAccount::followThePlanGuide);
    }

    /** The guide is over: a plan is there, or the athlete put it off the second time. */
    @Transactional
    public void endThePlanGuide(UUID userId) {
        users.findById(userId).ifPresent(UserAccount::endThePlanGuide);
    }

    /** «I tuoi consensi» opened: the news sheet stops opening on the home. True if the athlete had it. */
    @Transactional
    public boolean seeThePhoneReads(UUID userId) {
        return users.findById(userId).map(UserAccount::seeThePhoneReads).orElse(false);
    }

    /** Looks up an account for sign-in. Case-insensitive, matching the unique index on the table. */
    @Transactional(readOnly = true)
    public Optional<AuthenticationView> findForAuthentication(String email) {
        return users.findByEmailIgnoreCase(email).map(AuthenticationView::from);
    }

    @Transactional(readOnly = true)
    public boolean emailInUse(String email) {
        return users.existsByEmailIgnoreCase(normalizeEmail(email));
    }

    /** How many accounts were opened after {@code since}, whatever their state. */
    public long registeredSince(Instant since) {
        return users.countCreatedSince(since);
    }

    /**
     * Trims and lower-cases the address, so {@code Mario.Rossi@Example.com} and {@code
     * mario.rossi@example.com} can never become two accounts.
     */
    private String normalizeEmail(String rawEmail) {
        return rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    /** Dove si allena l'atleta (V253), o null se non l'ha detto. */
    @Transactional(readOnly = true)
    public app.myono.model.GymPlace trainingPlaceOf(UUID userId) {
        return users.findById(userId).map(UserAccount::getTrainingPlace).orElse(null);
    }

    /** Il luogo che arriva dal foglio del profilo: uno dei quattro per id, o null. */
    static app.myono.model.GymPlace placeOf(String id) {
        return id == null ? null : java.util.Arrays.stream(app.myono.model.GymPlace.values())
                .filter(place -> place.id().equals(id.strip())).findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public AthleteProfile getProfile(UUID userId) {
        return AthleteProfile.from(require(userId));
    }

    /**
     * The profile, or nothing when the account is gone: for the one caller for which that is an answer
     * and not an error, the second «Elimina l'account» of a double tap ({@code GdprService}, taglio 9, D8).
     */
    @Transactional(readOnly = true)
    public Optional<AthleteProfile> findProfile(UUID userId) {
        return users.findById(userId).map(AthleteProfile::from);
    }

    /**
     * Why this birth date cannot be written, or null: the sixteen years of an account, counted on the
     * service's day ({@link AthleteClock#serviceToday}). A blank date passes - whether it is required is the
     * screen's question. The one rule every road that writes the date asks, and {@link #updateProfile}
     * asks it before writing (taglio 10, D5 with critica del server E6 and E7, 27/09).
     */
    public String ageRefusal(java.time.LocalDate birthDate) {
        return birthDate == null || app.myono.model.AccountAge.oldEnough(birthDate, clock.serviceToday())
                ? null : "validation.birthDate.tooYoung";
    }

    /**
     * Writes these fields of the profile form, and no other (taglio 9, D4 and J2, 27/09).
     *
     * <p>The profile page was one long form writing every column: open in two tabs, whoever saved second
     * wrote back the values of their page - and the old weight of the second tab came back and was
     * recorded as today's weigh-in. A sheet of the profile now sends its own fields and writes only
     * those; with {@code @DynamicUpdate} on the account the UPDATE names only the columns that changed,
     * so two sheets saved at the same instant both land ({@code TwoProfileSheetsBothLandIT}). The rule of
     * {@code src/main/java/CLAUDE.md}, «due gesti sulla stessa riga».
     *
     * <p><b>A birth date under sixteen is not written</b>, and nothing else is: the key of the refusal comes
     * back for the caller to show under the field. Every road that writes the date comes here - the guided
     * setup's body step and the profile's «Età e sesso» - so the rule has one home (taglio 10, D5 with critica
     * del server E6, 27/09): it was an annotation on the form, with the machine's clock, and a step that bound
     * the whole form could write a date the rule had never seen.
     *
     * @param fields the names of {@link ProfileForm} properties to write
     * @return null when written, or the message key of the refusal
     */
    @Transactional
    public String updateProfile(UUID userId, ProfileForm form, java.util.Collection<String> fields) {
        if (!ProfileForm.FIELDS.containsAll(fields)) {
            throw new IllegalArgumentException("Not a field of the profile: " + fields);
        }
        if (fields.contains("birthDate")) {
            String tooYoung = ageRefusal(form.getBirthDate());
            if (tooYoung != null) {
                return tooYoung;
            }
        }
        UserAccount account = require(userId);
        if (fields.contains("displayName")) {
            account.setDisplayName(form.getDisplayName().trim());
        }
        if (fields.contains("birthDate")) {
            account.setBirthDate(form.getBirthDate());
        }
        if (fields.contains("weightKg")) {
            BigDecimal requestedWeight = form.getWeightKg();
            BigDecimal previousWeight = account.getWeightKg();
            if (requestedWeight == null) {
                // Clearing the current profile value is not a weigh-in and must not erase history.
                account.setWeightKg(null);
            } else if (previousWeight == null || previousWeight.compareTo(requestedWeight) != 0) {
                // WeightLogService owns rounding, validation and the one-row-per-local-day upsert. Calling
                // it here makes the reverse direction as strong as a weigh-in: both writes share this
                // transaction, so a profile save cannot leave today's chart on another value.
                String refusal = weights.record(userId, requestedWeight);
                if (refusal != null) {
                    throw new IllegalArgumentException("Validated profile weight was rejected: " + refusal);
                }
            }
        }
        if (fields.contains("heightCm")) {
            account.setHeightCm(form.getHeightCm());
        }
        if (fields.contains("maxHr")) {
            account.setMaxHr(form.getMaxHr());
        }
        // Validated against the enums here, so a hand-made request can only ever clear them: an
        // unrecognised value becomes "unset", never a stored string the formulas would trip over.
        if (fields.contains("sex")) {
            account.setSex(Sex.fromId(form.getSex()).orElse(null));
        }
        if (fields.contains("lifestyle")) {
            account.setLifestyle(Lifestyle.fromId(form.getLifestyle()).orElse(null));
        }
        // Un valore che non e' dell'elenco diventa "non l'ha detto", non un errore: l'elenco chiuso
        // sta nel menu, e quello che arriva da una richiesta fatta a mano non deve poter scrivere
        // un'etichetta che il coach poi legge come se fosse dell'atleta.
        if (fields.contains("athleteType")) {
            account.setAthleteType(app.myono.model.AthleteType.fromId(form.getAthleteType()).orElse(null));
        }
        // Dove si allena (V253): un valore fuori dall'elenco è «non l'ha detto», come il tipo di atleta - mai
        // GymPlace.fromId, che per un valore sconosciuto risponde «palestra completa».
        if (fields.contains("trainingPlace")) {
            account.setTrainingPlace(placeOf(form.getTrainingPlace()));
        }
        if (fields.contains("waistCm")) {
            account.setWaistCm(form.getWaistCm());
        }
        if (fields.contains("neckCm")) {
            account.setNeckCm(form.getNeckCm());
        }
        if (fields.contains("hipCm")) {
            account.setHipCm(form.getHipCm());
        }
        if (fields.contains("preferredLanguage")) {
            account.setPreferredLanguage(SupportedLanguage.fromTagOrDefault(form.getPreferredLanguage()));
        }
        // Not the theme: the appearance controls live in the top bar (AppearanceController). No explicit
        // save() for the account: the entity is managed inside this transaction, so JPA flushes the
        // changes on commit - and only the columns that changed (@DynamicUpdate).
        return null;
    }

    /** The goals this athlete has selected, in the vocabulary's order. */
    @Transactional(readOnly = true)
    public List<AthleteGoal> getGoals(UUID userId) {
        return goals.findFor(userId);
    }

    /**
     * The same selection with whatever each goal carries, for the coach's context.
     *
     * <p>Separate from {@link #getGoals}: the dashboard only needs to know which categories are
     * ticked, and making every one of those reads carry three more columns would be paid for by all
     * of them to serve one caller.
     */
    @Transactional(readOnly = true)
    public List<UserGoalRepository.SelectedGoal> getDetailedGoals(UUID userId) {
        return goals.findDetailedFor(userId);
    }

    /** The page's current state: the ticked goals, the target weight and the disciplines. */
    @Transactional(readOnly = true)
    public GoalsForm getGoalsForm(UUID userId) {
        UserAccount account = require(userId);
        return GoalsForm.of(goals.findDetailedFor(userId), account.getTargetWeightKg(),
                disciplines.findFor(userId));
    }

    /**
     * Applies every goals-page guardrail without writing anything.
     *
     * <p>The conversational coach uses this before it stores a proposal for confirmation. Showing
     * an athlete a change, accepting their confirmation, and only then discovering that the target
     * is invalid would turn confirmation into a best-effort promise. The same private rule is used
     * by the real write below, so preview and execution cannot drift.
     *
     * @return null when the complete form is valid, or the same message key the page would show
     */
    @Transactional(readOnly = true)
    public String validateGoals(UUID userId, GoalsForm form) {
        return goalsRefusal(require(userId), form);
    }

    /**
     * Saves the goals page.
     *
     * <p>The guardrail runs before anything is written, and a refusal writes nothing at all — not the
     * goals, not the disciplines. Storing half a form because one field was refused would leave the
     * athlete looking at a page that disagrees with what they submitted.
     *
     * <p>The target weight is cleared when no goal that carries one is ticked, or maintenance is (see
     * {@link GoalsForm#wantsWeightTarget}): a number nothing
     * refers to would keep influencing the coach's context long after the athlete stopped aiming at it.
     *
     * @param asked what the page asked for besides the goals: the onboarding sports page asks the
     *     level, and there emptying it clears it (scan S-148)
     * @return null when it was saved, or a message key explaining the refusal
     */
    @Transactional
    public String updateGoals(UUID userId, GoalsForm form, AthleteDiscipline.Asked asked) {
        UserAccount account = require(userId);
        String refusal = goalsRefusal(account, form);
        if (refusal != null) {
            return refusal;
        }

        BigDecimal target = form.wantsWeightTarget() ? form.getTargetWeightKg() : null;
        account.setTargetWeightKg(target);
        goals.replaceAll(userId, form.selectedWithDetails());
        // The weekly targets moved here from the profile: they are intentions, they belong with the
        // goals they serve, and they are the denominator of the dashboard's percentage.
        disciplines.replaceAll(userId, form.selectedDisciplines(), thisMonday(userId), asked);
        dashboard.invalidate(userId);
        return null;
    }

    /**
     * Saves the disciplines alone, for a page that shows nothing else of {@link GoalsForm} (28/12, «Cosa ti piace fare?»): a
     * target weight of before, no longer valid beside a corrected height, was a refusal with no field to answer it in.
     */
    @Transactional
    public void updateDisciplines(UUID userId, GoalsForm form, AthleteDiscipline.Asked asked) {
        require(userId);
        disciplines.replaceAll(userId, form.selectedDisciplines(), thisMonday(userId), asked);
        dashboard.invalidate(userId);
    }

    /**
     * «Da quanto ti alleni?» of «Nuovo piano» (01/01): how long each of these sports has been practised. The rest of the profile
     * stays; a sport it did not have is added, because its level is read from there every time the plan is written again.
     */
    @Transactional
    public void saysHowLong(UUID userId, Map<SportType, Experience> years) {
        require(userId);
        List<AthleteDiscipline> before = disciplines.findFor(userId);
        List<AthleteDiscipline> all = new ArrayList<>();
        for (AthleteDiscipline row : before) {
            Experience said = years.get(row.sport());
            all.add(said == null ? row : row.practisedFor(said));
        }
        years.forEach((sport, said) -> {
            if (before.stream().noneMatch(row -> row.sport() == sport)) {
                all.add(new AthleteDiscipline(sport, null, null, null).practisedFor(said));
            }
        });
        if (!all.equals(before)) {
            disciplines.replaceAll(userId, all, thisMonday(userId), AthleteDiscipline.Asked.LEVEL);
            dashboard.invalidate(userId);
        }
    }

    /** One source of truth for both the confirmation preview and the committed write. */
    private String goalsRefusal(UserAccount account, GoalsForm form) {
        /*
          Dimagrire e mettere massa sono l'uno il contrario dell'altro.

          Spuntati insieme non sono un obiettivo ambizioso: sono due istruzioni opposte, e portano
          un numero solo - il peso target - che non puo' essere insieme una soglia da non superare e
          una da raggiungere. Il coach leggerebbe entrambi e sceglierebbe da solo quale ignorare.

          Rifiutato qui e non solo nella pagina: la pagina lo impedisce con uno script, e uno script
          si puo' non avere. La ricomposizione resta libera - e' come cambia il corpo, meno grasso e
          piu' muscolo - quindi non e' in contraddizione con nessuna delle due.
        */
        List<AthleteGoal> wanted = form.selected();
        // Tre direzioni sullo stesso numero e non piu' due: dimagrire, prendere peso, mantenerlo.
        // Contate invece di confrontate a coppie, cosi' la quarta - se mai arrivera' - e' un valore
        // in weightDirections() e nient'altro.
        if (wanted.stream().filter(AthleteGoal.weightDirections()::contains).count() > 1) {
            return "goals.error.weightBothWays";
        }

        /*
          Un numero scritto senza aver detto cosa farne.

          Il peso obiettivo viene tenuto solo se e' spuntato un obiettivo che lo usa - dimagrire,
          prendere peso o, dal 28/11, la ricomposizione, e mai con il mantenimento - e azzerato altrimenti, perche' un numero a cui non punta piu' niente
          continuerebbe a entrare nel contesto del coach molto dopo che l'atleta ha smesso di
          mirarci. La regola e' giusta e resta.

          Quello che non andava e' il silenzio. Il campo si vede per tutta l'area "peso", quindi
          l'atleta ci scriveva dentro senza spuntare nessuna delle tre direzioni, premeva Avanti, e
          il numero spariva: nessun messaggio, nessun campo rosso, e nella pagina peso "non hai un
          peso obiettivo". Riportato cosi': "il peso target che seleziono in onboarding deve finire
          nel peso target della pagina peso".

          Ora se ne accorge. Il rifiuto scatta solo quando NESSUNA delle tre direzioni e' spuntata:
          con "mantenimento" il numero viene comunque azzerato, anche accanto alla ricomposizione, ma li' e' l'atleta ad aver detto che
          il peso a cui punta e' quello di adesso, e passare da "dimagrire 70" a "mantenimento" deve
          restare una spunta sola, non una spunta piu' una cancellazione a mano.
        */
        // E la ricomposizione, che porta il numero anche lei (28/11, Davide: «Ricomposizione deve valere come obiettivo»).
        boolean saysWhatToDoWithIt = wanted.stream().anyMatch(AthleteGoal.weightDirections()::contains)
                || wanted.contains(AthleteGoal.BODY_RECOMPOSITION);
        if (form.getTargetWeightKg() != null && !saysWhatToDoWithIt) {
            return "goals.error.targetWithoutDirection";
        }

        BigDecimal target = form.wantsWeightTarget() ? form.getTargetWeightKg() : null;

        String refusal = guardrail.reject(target, account.getHeightCm(), account.getWeightKg());
        if (refusal != null) {
            return refusal;
        }
        return null;
    }

    /**
     * Saves the palette chosen from the top bar, and with it the ground it is drawn on; and the style, Bento or Vetro,
     * chosen from the selector beside it (12/11).
     *
     * <p>Null means "leave it as it is", for each of the two: each selector posts only its own. The theme is not a separate choice any more (29/09: each palette
     * carries its own ground and the light/dark switch is off), so the stored theme follows the palette:
     * a column that said "light" next to a dark palette would only be a lie waiting to be read.
     */
    @Transactional
    public void updateAppearance(UUID userId, Accent accent, LookStyle style) {
        if (accent == null && style == null) {
            return;
        }
        UserAccount account = require(userId);
        if (accent != null) {
            account.setPreferredAccent(accent);
            account.setPreferredTheme(accent.theme());
        }
        if (style != null) {
            account.setPreferredStyle(style);
        }
    }

    /**
     * Remembers which drawing the athlete left the silhouette of the home on (24/12): the anatomical one, or the flat one.
     * On the account like the palette, so it is the same on their other devices.
     */
    @Transactional
    public void rememberFigure(UUID userId, boolean anatomical) {
        require(userId).setAnatomicalFigure(anatomical);
    }

    /** How direct this athlete has asked the coach to be, on training and on eating. */
    @Transactional(readOnly = true)
    public CoachTones getCoachTones(UUID userId) {
        UserAccount account = require(userId);
        return new CoachTones(account.getCoachTone(), account.getNutritionTone());
    }

    /**
     * Saves the two tone settings.
     *
     * <p>Both are validated against the enum before they are stored, so a hand-made request can
     * only ever set one of the three — and an unrecognised value becomes the middle setting rather
     * than being written. A tone is not a free-text instruction to the model and must never become
     * one: that would be a way of editing the system prompt from a form field.
     */
    @Transactional
    public void updateCoachTones(UUID userId, String coachTone, String nutritionTone) {
        UserAccount account = require(userId);
        account.setCoachTone(CoachTone.fromIdOrDefault(coachTone));
        account.setNutritionTone(CoachTone.fromIdOrDefault(nutritionTone));
    }

    /**
     * Come l'atleta organizza la settimana, detto da lui in «Organizza»: corsa e palestra separate o no, e due attivita'
     * uguali in giorni di fila (30/10).
     *
     * <p>Quello che lo storico dice al posto suo quando non l'ha detto sta in {@code WeekHabits}, e
     * non qui: questo e' cio' che ha scelto, e le due cose si mostrano diverse. I giorni in cui non si
     * allena non sono piu' qui dal 29/10: dal 13/11 sono i giorni «no» dei suoi piani, e un tocco in «Riorganizza la
     * settimana» per una settimana ({@code AvailableWeek.restDays}).
     */
    @Transactional(readOnly = true)
    public WeekPreferences getWeekPreferences(UUID userId) {
        UserAccount account = require(userId);
        return new WeekPreferences(account.getSeparateRunAndGym(), account.getAlikeDaysApart(), account.isAlikeAsks());
    }

    /** Corsa e palestra. Null vuol dire "non l'ha detto", e lo storico torna a decidere per lui. */
    @Transactional
    public void updateWeekPreferences(UUID userId, Boolean separateRunAndGym) {
        require(userId).setSeparateRunAndGym(separateRunAndGym);
    }

    /**
     * Due attivita' uguali di fila, con la parola del modulo: {@code mai}, {@code chiedi} («Quando approvo io», 05/11: «mai», e
     * chiede quando costerebbe una seduta) o qualunque altra cosa per «si puo'», che e' il default (Davide, 30/10).
     */
    @Transactional
    public void updateAlike(UUID userId, String choice) {
        UserAccount account = require(userId);
        account.setAlikeDaysApart(ALIKE_NEVER.equals(choice) || ALIKE_ASK.equals(choice));
        account.setAlikeAsks(ALIKE_ASK.equals(choice));
    }

    /** Le tre parole di «Due attività uguali di fila», nei moduli di «Organizza» e di «Nuovo piano». */
    public static final String ALIKE_YES = "si";
    public static final String ALIKE_NEVER = "mai";
    public static final String ALIKE_ASK = "chiedi";

    /**
     * Le scelte sulla settimana.
     *
     * @param separateRunAndGym null vuol dire "non l'ha detto"
     * @param alikeDaysApart    vero quando non vuole due attivita' uguali in giorni di fila; null o falso: si possono
     * @param alikeAsks         «Quando approvo io» (05/11): separate, e si chiede quando costerebbe una seduta
     */
    public record WeekPreferences(Boolean separateRunAndGym, Boolean alikeDaysApart, boolean alikeAsks) {

        /** Senza «Quando approvo io». */
        public WeekPreferences(Boolean separateRunAndGym, Boolean alikeDaysApart) {
            this(separateRunAndGym, alikeDaysApart, false);
        }

        public boolean neverAlikeBackToBack() {
            return Boolean.TRUE.equals(alikeDaysApart);
        }

        /** Se l'anteprima deve chiedere prima di far saltare una seduta per tenerle separate. */
        public boolean asksForAlike() {
            return alikeAsks && neverAlikeBackToBack();
        }

        /** La parola del modulo per la risposta di adesso: {@code si}, {@code mai}, {@code chiedi}, o null mai data. */
        public String alikeChoice() {
            return alikeDaysApart == null ? null : asksForAlike() ? ALIKE_ASK : alikeDaysApart ? ALIKE_NEVER : ALIKE_YES;
        }
    }

    /**
     * The three answers taken before a plan is written, for pre-filling the form that asks them.
     *
     * <p>Pre-filled rather than blank, and that is what makes "the questions are always there" bearable
     * rather than tedious: an athlete who declared a shoulder last month confirms it in a glance
     * instead of typing it again, and one whose shoulder is better deletes it.
     */
    @Transactional(readOnly = true)
    public AthleteIntake getIntake(UUID userId) {
        return require(userId).getIntake();
    }

    /**
     * Stores what the athlete answered, immediately before a plan is generated from it.
     *
     * <p>Written even when every field is empty, because "I have nothing to declare" is an answer and
     * the form is where it is given. What is not stored is a partial one: the entity takes all four at
     * once for the same reason the macro targets do — three questions on one form are one act.
     */
    @Transactional
    public void saveIntake(UUID userId, AthleteIntakeForm form) {
        require(userId).setIntake(form.cleaned());
    }

    /** The athlete's own nutrition ceilings; a null field means "use the estimate". */
    @Transactional(readOnly = true)
    public MacroTargetForm getMacroTargets(UUID userId) {
        UserAccount account = require(userId);
        return new MacroTargetForm(
                account.getTargetKcal(),
                account.getTargetProteinG() == null ? null : account.getTargetProteinG().intValue(),
                account.getTargetCarbsG() == null ? null : account.getTargetCarbsG().intValue(),
                account.getTargetFatG() == null ? null : account.getTargetFatG().intValue());
    }

    /**
     * Saves the athlete's own nutrition ceilings.
     *
     * <p>All four are written, including the ones left empty: clearing a field is how the athlete
     * hands that number back to the estimate, so an empty field has to store null rather than be
     * skipped. Nothing is written at all when a value is out of range — the same rule as the goals
     * page, because a form that saved three fields and refused the fourth would leave the athlete
     * looking at a page that disagrees with what they submitted.
     *
     * @return null when saved, or a message key explaining the refusal
     */
    @Transactional
    public String updateMacroTargets(UUID userId, MacroTargetForm form) {
        String refusal = NutritionTargets.reject(form);
        if (refusal != null) {
            return refusal;
        }
        UserAccount account = require(userId);
        account.setTargetKcal(form.getKcal());
        account.setTargetProteinG(shortOrNull(form.getProteinG()));
        account.setTargetCarbsG(shortOrNull(form.getCarbsG()));
        account.setTargetFatG(shortOrNull(form.getFatG()));
        // Quattro campi e non piu' cinque: l'idratazione e' uscita dal monitor, e la colonna che
        // ne teneva il bersaglio e' stata tolta con la migrazione V56.
        return null;
    }

    private static Short shortOrNull(Integer value) {
        return value == null ? null : value.shortValue();
    }

    /**
     * The sports this athlete says they train, with their weekly targets.
     *
     * <p>Read separately from {@link #getProfile} rather than folded into it: the dashboard needs
     * the profile on every page and the disciplines only where something depends on them, and
     * joining them would make every page pay for both.
     */
    @Transactional(readOnly = true)
    public List<AthleteDiscipline> getDisciplines(UUID userId) {
        return disciplines.findFor(userId);
    }

    /**
     * Le discipline come erano all'inizio di una settimana, per giudicare quella settimana.
     *
     * <p>Distinta da {@link #getDisciplines} e non al suo posto: quasi tutti i lettori vogliono
     * sapere cosa l'atleta allena <em>adesso</em> — il modulo, la scheda in palestra, il piano da
     * scrivere — e per loro il valore corrente e' quello giusto. Solo chi <b>giudica una settimana
     * gia' cominciata</b> deve usare questa, o un obiettivo alzato oggi allunga all'indietro una
     * settimana che l'atleta ha pianificato con un altro numero.
     */
    @Transactional(readOnly = true)
    public List<AthleteDiscipline> disciplinesForWeek(UUID userId, java.time.LocalDate weekMonday) {
        return disciplines.findForWeek(userId, weekMonday);
    }

    /**
     * Reads the athlete's UI language, used at login to apply their saved preference (spec: the
     * frontend is bilingual EN/IT and the default follows the account, not the browser).
     */
    @Transactional(readOnly = true)
    public SupportedLanguage getPreferredLanguage(UUID userId) {
        return require(userId).getPreferredLanguage();
    }

    /**
     * Stores the language the athlete just switched to.
     *
     * <p>Because {@code ?lang=} changed a cookie and nothing else, and the column it left behind is
     * what the nightly jobs read — so an athlete on Italian pages got an English observation at
     * three in the morning, correctly, from a value nobody had set. A switch is a preference.
     */
    @Transactional
    public void updatePreferredLanguage(UUID userId, SupportedLanguage language) {
        require(userId).setPreferredLanguage(language);
    }

    /**
     * Changes the password after verifying the current one (spec §7.2).
     *
     * <p>Requiring the current password means a hijacked session cannot be turned into permanent
     * account takeover without also knowing the password.
     *
     * <p><b>The two hashes outside the transaction</b> (14/11): each may wait up to two seconds for the password slot
     * ({@code BoundedPasswordEncoder}), and inside a transaction the wait held one of the ten connections of the
     * database. So the check and the new hash come first, and the write after, in a transaction of its own - which
     * writes only if the hash is still the one that was checked: a password changed meanwhile by another request is
     * not overwritten by one checked against the password before it. The comparison is the database's, in the
     * {@code UPDATE} ({@link UserAccountRepository#replacePasswordHash}): read in Java it held for one request at a
     * time, and two at once both wrote.
     *
     * @return {@code true} when the password was changed, {@code false} when the current password
     *     did not match
     */
    public boolean changePassword(UUID userId, String currentPassword, String newPassword) {
        String checked = require(userId).getPasswordHash();

        if (!passwordEncoder.matches(currentPassword, checked)) {
            securityLog.warn("Password change rejected: wrong current password userId={}", userId);
            return false;
        }

        String replacement = passwordEncoder.encode(newPassword);
        boolean changed = Boolean.TRUE.equals(inOneTransaction.execute(status -> {
            if (users.replacePasswordHash(userId, checked, replacement) == 0) {
                return false;
            }
            UserAccount account = require(userId);
            // Every remembered device, gone. Changing a password is how somebody responds to thinking
            // their account is not theirs alone any more, and a remember-me cookie that survived it
            // would be the intruder staying signed in while the owner believes they have shut the door.
            // Spring's own repository, by username, which is what its cookie carries.
            rememberedDevices.removeUserTokens(account.getEmail());
            return true;
        }));
        if (!changed) {
            securityLog.warn("Password change rejected: the password changed meanwhile userId={}", userId);
            return false;
        }
        securityLog.info("Password changed userId={}, remembered devices revoked", userId);
        return true;
    }

    private UserAccount require(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new NotFoundException("No account with id " + userId));
    }
}
