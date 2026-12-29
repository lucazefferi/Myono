package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.BodyWeightField;
import app.myono.dto.DisciplineChoice;
import app.myono.dto.GoalsForm;
import app.myono.dto.TextLimits;
import app.myono.model.UserAccount;
import app.myono.model.WeightEntry;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.WeightEntryRepository;
import app.myono.service.AthleteClock;
import app.myono.service.WeightLogService;

/**
 * Il peso del corpo e i km si scrivono con la virgola, e quello che il campo ferma il server lo rifiuta
 * con una frase sua (taglio 6, D4, 26/09).
 *
 * <p><b>Prima.</b> Il peso di {@code /weight}, il peso target e i km degli obiettivi erano
 * {@code type="number"}: digitati con la tastiera in Chromium italiano, «62,5» diventava 625 (fermato
 * con «Il valore deve essere ≤ 400», senza dire che era la virgola), «7,5» diventava 75 e si salvava, e
 * i km «12,5» diventavano 125, validi, salvati in silenzio. Il campo del peso mostrava «62.00». E il
 * server faceva il contrario: la virgola la legge, ma «abc» sulla pesata era una pagina «Non trovato»
 * e sugli obiettivi un 400 - e «٦٢», «6.25e1» o «+62», che il campo non lascia partire, passavano.
 *
 * <p><b>Il «non scrive» si guarda sull'entità</b> (critica del server, E5): la pesata di oggi esiste
 * già, e un rifiuto che la cambiasse lo farebbe con {@code reweigh}, senza {@code save}. Quindi il
 * servizio vero, sui repository finti, e il peso della pesata e dell'account letti dopo.
 */
class TheBodyWeightTakesACommaTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 26);

    @Test
    @DisplayName("la forma del peso: la virgola e il punto, fino a due decimali, solo cifre ASCII")
    void theShapeOfAWeight() {
        for (String reads : new String[] {"62", "62,5", "62.5", "62,55", "7", "400", " 62,5 "}) {
            assertThat(BodyWeightField.unreadable(reads)).as("«%s» si legge", reads).isFalse();
        }
        assertThat(BodyWeightField.parse("62,5")).isEqualByComparingTo("62.5");
        for (String refused : new String[] {"abc", "62,555", "٦٢", "6.25e1", "+62", "-62", "62,", ",5",
                "1000", "62 5", "62,5kg", "0x3E"}) {
            assertThat(BodyWeightField.unreadable(refused)).as("«%s» non è un peso", refused).isTrue();
            assertThat(refused).as("e il campo lo ferma con lo stesso pattern").doesNotMatch(BodyWeightField.PATTERN);
        }
        assertThat(BodyWeightField.unreadable("")).as("il vuoto non è illeggibile: è «manca»").isFalse();
        assertThat(BodyWeightField.forTheFlash("1".repeat(100_000)))
                .as("il flash tiene al più un carattere oltre il campo")
                .hasSize(TextLimits.BODY_WEIGHT + 1);
    }

    @Test
    @DisplayName("la forma dei km: anche «12,5», e niente oltre i 2000 che prima sparivano in silenzio")
    void theShapeOfAWeek() {
        for (String reads : new String[] {"12,5", "12.5", "50", "2000", "0"}) {
            assertThat(DisciplineChoice.unreadableKm(reads)).as("«%s» si legge", reads).isFalse();
        }
        for (String refused : new String[] {"12,5x", "٥٠", "+50", "1e3", "2000,5", "5000", "12,555"}) {
            assertThat(DisciplineChoice.unreadableKm(refused)).as("«%s» non è una distanza", refused).isTrue();
        }
    }

    @Test
    @DisplayName("/weight: il campo è di testo, con la forma del server, e dice il peso come si legge")
    void theWeightFieldTakesTheComma() {
        BodyPages.Weight server = new BodyPages.Weight();
        String page = BodyPages.render("weight/index", server.get(Map.of()).model());

        String field = field(page, "weightKg");
        assertThat(field).contains("type=\"text\"").contains("inputmode=\"decimal\"")
                .contains("pattern=\"" + BodyWeightField.PATTERN + "\"")
                .contains("maxlength=\"" + TextLimits.BODY_WEIGHT + "\"")
                .as("62,00 si scrive «62», come il carico di una serie, non «62.00»")
                .contains("value=\"62\"")
                .as("e il title è la frase del rifiuto, che il browser mostra quando il pattern ferma")
                .contains("title=\"Scrivi il peso in chilogrammi");
    }

    @Test
    @DisplayName("/weight: «abc», «٦٢», «6.25e1», «+62» sono rifiutati con una frase, senza 404, e niente si scrive")
    void anUnreadableWeightIsRefusedAndWritesNothing() {
        for (String typed : new String[] {"abc", "٦٢", "6.25e1", "+62"}) {
            Scales scales = new Scales();

            BodyPages.Answer answer = scales.server.post(typed);

            assertThat(answer.status()).as("«%s»: un redirect, non una pagina d'errore", typed).isEqualTo(302);
            assertThat(answer.flash()).containsEntry("weightError", "weight.error.unreadable")
                    .containsEntry("weightTyped", typed);
            assertThat(scales.today.getWeightKg()).as("«%s»: la pesata di oggi resta 62,00", typed)
                    .isEqualByComparingTo("62.00");
            assertThat(scales.account.getWeightKg()).as("e il peso del profilo").isEqualByComparingTo("62.00");
            verify(scales.entries, never()).save(any());
            // Il rifiuto è del controller, prima del servizio: chiamarlo con un null oggi non scrive, ma
            // è un rifiuto che regge solo finché il servizio legge null come «manca».
            verify(scales.service, never()).record(any(), any());
        }
    }

    @Test
    @DisplayName("/weight: «625» è fuori scala e non scrive; «62,5» si legge e si scrive")
    void theScaleStillDecides() {
        Scales refused = new Scales();
        BodyPages.Answer tooHeavy = refused.server.post("625");
        assertThat(tooHeavy.flash()).containsEntry("weightError", "weight.error.range")
                .containsEntry("weightTyped", "625");
        assertThat(refused.today.getWeightKg()).isEqualByComparingTo("62.00");
        assertThat(refused.account.getWeightKg()).isEqualByComparingTo("62.00");

        Scales accepted = new Scales();
        BodyPages.Answer written = accepted.server.post("62,5");
        assertThat(written.flash()).doesNotContainKey("weightError");
        assertThat(accepted.today.getWeightKg()).isEqualByComparingTo("62.50");
        assertThat(accepted.account.getWeightKg()).isEqualByComparingTo("62.50");
    }

    @Test
    @DisplayName("/weight: dopo un rifiuto il campo ha quello che era stato scritto, e la frase si vede")
    void aRefusedWeightComesBackAsTyped() {
        BodyPages.Weight server = new BodyPages.Weight();
        String page = BodyPages.render("weight/index",
                server.get(Map.of("weightError", "weight.error.unreadable", "weightTyped", "62,5kg")).model());

        assertThat(field(page, "weightKg")).contains("value=\"62,5kg\"");
        assertThat(page).contains("Scrivi il peso in chilogrammi");
    }

    @Test
    @DisplayName("/goals: il peso target e i km di testo, con la virgola")
    void theGoalsFieldsTakeTheComma() {
        BodyPages.Goals server = new BodyPages.Goals();
        String page = BodyPages.render("user/goals", server.get().model());

        // No pattern: «Gestire il peso» hides it, and a hidden field that is wrong stops the send without a word (28/12).
        assertThat(field(page, "targetWeightKg")).contains("type=\"text\"").contains("inputmode=\"decimal\"")
                .doesNotContain("pattern=")
                .contains("maxlength=\"" + TextLimits.BODY_WEIGHT + "\"")
                .contains("value=\"60\"");
        // Since 16/12 «Obiettivi» does not ask the km (a plan does): they travel hidden as they were saved, with the comma.
        String km = field(page, "disciplines[" + BodyPages.Goals.running() + "].weeklyKm");
        assertThat(km).contains("type=\"hidden\"").contains("value=\"12,5\"").doesNotContain("pattern=");
    }

    @Test
    @DisplayName("/goals: un peso target o dei km illeggibili tornano com'erano scritti, e niente si salva")
    void anUnreadableGoalIsRefusedAndSavesNothing() {
        for (String typed : new String[] {"abc", "٦٢", "6.25e1"}) {
            BodyPages.Goals server = new BodyPages.Goals();

            BodyPages.Answer answer = server.post("targetWeightKg", typed);

            assertThat(answer.status()).as("«%s»: la pagina, non un 400", typed).isEqualTo(200);
            assertThat(answer.view()).isEqualTo("user/goals");
            assertThat(answer.model()).containsEntry("errorKey", "goals.error.targetWeightInvalid");
            verify(server.users, never()).updateGoals(any(), any(), any());
            String page = BodyPages.render("user/goals", answer.model());
            assertThat(field(page, "targetWeightKg")).contains("value=\"" + typed + "\"");
        }

        BodyPages.Goals km = new BodyPages.Goals();
        String name = "disciplines[" + BodyPages.Goals.running() + "].weeklyKm";
        BodyPages.Answer refused = km.post(name, "12,5x");
        assertThat(refused.model()).containsEntry("errorKey", "goals.error.kmInvalid");
        verify(km.users, never()).updateGoals(any(), any(), any());
        String page = BodyPages.render("user/goals", refused.model());
        assertThat(field(page, name)).contains("value=\"12,5x\"");

        // Un campo che il binding non legge e che non ha un controllo suo: il modulo a metà non si salva.
        BodyPages.Goals half = new BodyPages.Goals();
        BodyPages.Answer unreadable = half.post("goals[0].obstacles", "tre");
        assertThat(unreadable.model()).containsEntry("errorKey", "goals.error.unreadable");
        verify(half.users, never()).updateGoals(any(), any(), any());
    }

    /**
     * Il binder di Spring fa crescere la lista delle discipline fino all'indice che la richiesta nomina, e
     * legge «disciplines[001]» come la riga 1: la forma dei km si guarda per ogni indice, non solo per
     * quelli di una o due cifre che la pagina scrive. Prima «٦٢» all'indice 150 o 001 passava la forma e
     * si salvava come 62 (verifica del server, M1, 26/09).
     */
    @Test
    @DisplayName("/goals: i km scritti a un indice di tre cifre, o con gli zeri davanti, passano anche loro per la forma")
    void theKmShapeHoldsAtAnyIndex() {
        for (String[] form : new String[][] {
                {"disciplines[150].sport", "running", "disciplines[150].selected", "true",
                        "disciplines[150].weeklyKm", "٦٢"},
                {"disciplines[150].sport", "running", "disciplines[150].selected", "true",
                        "disciplines[150].weeklyKm", "6.25e1"},
                {"disciplines[001].weeklyKm", "٦٢"}}) {
            BodyPages.Goals server = new BodyPages.Goals();

            BodyPages.Answer answer = server.post(form);

            assertThat(answer.model()).as(String.join(" ", form)).containsEntry("errorKey", "goals.error.kmInvalid");
            verify(server.users, never()).updateGoals(any(), any(), any());
        }
        BodyPages.Goals padded = new BodyPages.Goals();
        String second = app.myono.model.SportType.declarable().get(1).id();
        @SuppressWarnings("unchecked")
        Map<String, String> typed = (Map<String, String>) padded.post("disciplines[001].weeklyKm", "٦٢")
                .model().get("goalsTyped");
        assertThat(typed).as("e torna nel campo della riga che il binder legge, la 1").containsEntry(second, "٦٢");
    }

    /**
     * Quello che torna dopo un rifiuto è tagliato un carattere oltre il campo, e il taglio si prova
     * passando dal controller: una funzione giusta che nessuno chiama non protegge niente (S-201; verifica
     * delle prove, V5 e V6).
     */
    @Test
    @DisplayName("/weight e /goals: un valore respinto lungo un megabyte torna tagliato un carattere oltre il campo")
    void aRefusedValueComesBackCut() {
        String huge = "a".repeat(100_000);
        Scales scales = new Scales();
        assertThat((String) scales.server.post(huge).flash().get("weightTyped"))
                .hasSize(TextLimits.BODY_WEIGHT + 1);

        BodyPages.Goals goals = new BodyPages.Goals();
        BodyPages.Answer refused = goals.post("targetWeightKg", huge,
                "disciplines[" + BodyPages.Goals.running() + "].weeklyKm", huge);
        @SuppressWarnings("unchecked")
        Map<String, String> typed = (Map<String, String>) refused.model().get("goalsTyped");
        assertThat(typed.get("targetWeightKg")).hasSize(TextLimits.BODY_WEIGHT + 1);
        assertThat(typed.get(app.myono.model.SportType.RUNNING.id())).hasSize(DisciplineChoice.LONGEST_KM + 1);
    }

    @Test
    @DisplayName("/goals: «60,5» e «12,5» si leggono e si salvano come 60,5 e 12,5")
    void theCommaIsSaved() {
        BodyPages.Goals server = new BodyPages.Goals();

        BodyPages.Answer answer = server.post("targetWeightKg", "60,5");

        assertThat(answer.redirect()).isEqualTo("/goals");
        ArgumentCaptor<GoalsForm> saved = ArgumentCaptor.forClass(GoalsForm.class);
        verify(server.users).updateGoals(any(), saved.capture(), any());
        assertThat(saved.getValue().getTargetWeightKg()).isEqualByComparingTo("60.5");
        AthleteDiscipline running = saved.getValue().getDisciplines().get(BodyPages.Goals.running()).toDiscipline();
        assertThat(running.weeklyKm()).isEqualByComparingTo("12.5");
    }

    /** Il servizio vero del peso, su repository finti: la pesata di oggi a 62,00, e l'account. */
    private static final class Scales {
        final WeightEntryRepository entries = mock(WeightEntryRepository.class);
        final UserAccountRepository users = mock(UserAccountRepository.class);
        final WeightEntry today = new WeightEntry(BodyPages.ATHLETE, TODAY, new BigDecimal("62.00"));
        final UserAccount account = new UserAccount(BodyPages.ATHLETE, "giulia@example.com", "hash", "Giulia",
                Instant.parse("2026-07-01T08:00:00Z"));
        final BodyPages.Weight server;
        /** Il servizio vero, spiato: un rifiuto della forma non lo chiama nemmeno. */
        final WeightLogService service;

        Scales() {
            AthleteClock clock = mock(AthleteClock.class);
            when(clock.today(BodyPages.ATHLETE)).thenReturn(TODAY);
            when(entries.findByKeyUserIdAndKeyWeighedOn(BodyPages.ATHLETE, TODAY)).thenReturn(Optional.of(today));
            account.setWeightKg(new BigDecimal("62.00"));
            when(users.findById(BodyPages.ATHLETE)).thenReturn(Optional.of(account));
            service = org.mockito.Mockito.spy(new WeightLogService(entries, users, clock));
            server = new BodyPages.Weight(service);
        }
    }

    /** What is written in the box of the meal: a text that grows since 29/12, so its words are between the tags. */
    static String mealIn(String page) {
        Matcher box = Pattern.compile("<textarea\\b[^>]*\\bname=\"meal\"[^>]*>([^<]*)</textarea>").matcher(page);
        assertThat(box.find()).as("la casella del pasto c'è").isTrue();
        return box.group(1);
    }

    /** Il tag d'apertura del campo con questo {@code name}. */
    static String field(String page, String name) {
        Matcher tag = Pattern.compile("<input\\b[^>]*\\bname=\"" + Pattern.quote(name) + "\"[^>]*>").matcher(page);
        assertThat(tag.find()).as("il campo " + name + " c'è").isTrue();
        return tag.group();
    }
}
