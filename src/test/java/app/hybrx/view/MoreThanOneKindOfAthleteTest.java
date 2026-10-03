package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.AthleteType;
import app.hybrx.model.OnboardingStep;

/**
 * «Che atleta sei» con più di una risposta (Luca, 03/10: <i>«nella sezione parlami di te durante l'onboarding sotto
 * la domanda che atleta sei che è facoltativa deve esserci la possibilità di spuntare più discipline
 * contemporaneamente»</i>).
 *
 * <p>Il dato è uno, e lo scrivono due moduli: «Parlami di te» della configurazione e il foglio «Che atleta sei» del
 * profilo. Tre cose che si rompono senza dire niente: il controller legge la richiesta in una
 * {@code Map<String, String>}, che di un nome ripetuto tiene <b>il primo valore</b> - con le caselle, il campo
 * nascosto vuoto, quindi nessuna spunta salvata mai; «nessuna spunta» e «modulo senza le caselle» (una scheda
 * aperta prima del rilascio, che manda {@code athleteType} al singolare) devono arrivare diversi al servizio, o la
 * seconda cancella; e la riga del profilo dice le spunte in breve, che a 360 punti non sono nove nomi.
 */
class MoreThanOneKindOfAthleteTest {

    @Test
    @DisplayName("il foglio del profilo: ogni spunta arriva al servizio, non solo la prima")
    void theSheetSendsEveryTick() {
        var page = new AccountPages.Profile();

        page.post("/profile/tipo", "athleteTypes", "", "athleteTypes", "runner", "athleteTypes", "hybrid");

        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(page.users).updateProfile(eq(AccountPages.ATHLETE), form.capture(), eq(List.of("athleteTypes")));
        assertThat(AthleteType.fromJoined(form.getValue().getAthleteTypes()))
                .containsExactly(AthleteType.HYBRID, AthleteType.RUNNER);
    }

    @Test
    @DisplayName("«Parlami di te»: ogni spunta arriva al servizio, con il resto del passo")
    void theBodyStepSendsEveryTick() {
        OnboardingPages pages = new OnboardingPages();

        pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", "1993-04-12", "weightKg", "62",
                "heightCm", "168", "sex", "female",
                "athleteTypes", "", "athleteTypes", "hybrid", "athleteTypes", "powerlifter");

        ArgumentCaptor<ProfileForm> form = ArgumentCaptor.forClass(ProfileForm.class);
        verify(pages.users).updateProfile(eq(OnboardingPages.ATHLETE), form.capture(), any());
        assertThat(AthleteType.fromJoined(form.getValue().getAthleteTypes()))
                .containsExactly(AthleteType.HYBRID, AthleteType.POWERLIFTER);
    }

    /**
     * Il campo nascosto vuoto parte sempre con le caselle: senza spunte arriva vuoto, e il servizio toglie quelle di
     * prima; un modulo senza le caselle non lo manda, arriva null, e il servizio non tocca niente
     * ({@code UserService.updateProfile}; sul database, {@code MoreThanOneKindOfAthleteIT}).
     */
    @Test
    @DisplayName("nessuna spunta arriva vuota; un modulo senza le caselle arriva «non chiesto»")
    void noTickIsNotNotAsked() {
        var none = new AccountPages.Profile();
        none.post("/profile/tipo", "athleteTypes", "");
        ArgumentCaptor<ProfileForm> cleared = ArgumentCaptor.forClass(ProfileForm.class);
        verify(none.users).updateProfile(eq(AccountPages.ATHLETE), cleared.capture(), any());
        assertThat(cleared.getValue().getAthleteTypes()).isEmpty();

        var oldTab = new AccountPages.Profile();
        oldTab.post("/profile/tipo", "athleteType", "runner");
        ArgumentCaptor<ProfileForm> untouched = ArgumentCaptor.forClass(ProfileForm.class);
        verify(oldTab.users).updateProfile(eq(AccountPages.ATHLETE), untouched.capture(), any());
        assertThat(untouched.getValue().getAthleteTypes()).as("non chiesto: le spunte restano").isNull();
    }

    @Test
    @DisplayName("le spunte salvate tornano spuntate, nel foglio e nel passo")
    void theTicksComeBackTicked() {
        AthleteProfile both = withTypes(AthleteType.RUNNER, AthleteType.POWERLIFTER);

        String sheet = TemplatePages.element(new AccountPages.Profile(both).page(Map.of()), "id=\"tipo\"");
        String body = new OnboardingPages(both).page(OnboardingStep.BODY);

        for (String page : List.of(sheet, body)) {
            assertThat(ticked(page)).containsExactly("runner", "powerlifter");
        }
    }

    @Test
    @DisplayName("un passo rifiutato torna con le spunte che erano state date")
    void aRefusedStepKeepsTheTicks() {
        OnboardingPages pages = new OnboardingPages();

        MvcResult refused = pages.post("/welcome/body", "displayName", "Giulia Rossi", "birthDate", "1993-04-12",
                "weightKg", "abc", "heightCm", "168", "sex", "female",
                "athleteTypes", "", "athleteTypes", "triathlete", "athleteTypes", "fitness");

        verify(pages.users, never()).updateProfile(any(), any(), any());
        assertThat(ticked(OnboardingPages.render(refused))).containsExactly("triathlete", "fitness");
    }

    @Test
    @DisplayName("la riga del profilo: «Non detto», un nome, due nomi, due nomi e quante altre")
    void theRowSaysTheTicksShort() {
        assertThat(row(withTypes())).isEqualTo("Non detto");
        assertThat(row(withTypes(AthleteType.RUNNER))).isEqualTo("Corridore");
        assertThat(row(withTypes(AthleteType.RUNNER, AthleteType.HYBRID))).isEqualTo("Ibrido · Corridore");
        assertThat(row(withTypes(AthleteType.HYBRID, AthleteType.RUNNER, AthleteType.HYROX, AthleteType.FITNESS)))
                .isEqualTo("Ibrido · Corridore +2");
    }

    /** Il profilo di prova di Giulia, con queste spunte. */
    private static AthleteProfile withTypes(AthleteType... types) {
        AthleteProfile g = AccountPages.Profile.giulia();
        return new AthleteProfile(g.displayName(), g.email(), g.birthDate(), g.weightKg(), g.heightCm(),
                g.declaredMaxHr(), g.preferredLanguage(), g.preferredTheme(), g.preferredAccent(), g.sex(),
                g.lifestyle(), AthleteType.fromIds(java.util.Arrays.stream(types).map(AthleteType::id)
                        .toArray(String[]::new)),
                g.waistCm(), g.neckCm(), g.hipCm(), g.timeZone(), g.onboardingPending());
    }

    /** Gli id delle caselle spuntate, nell'ordine della pagina. */
    private static List<String> ticked(String page) {
        Matcher box = Pattern.compile("<input type=\"checkbox\" name=\"athleteTypes\" value=\"([a-z]+)\"([^>]*)>")
                .matcher(page);
        List<String> ticked = new java.util.ArrayList<>();
        while (box.find()) {
            if (box.group(2).contains("checked")) {
                ticked.add(box.group(1));
            }
        }
        return ticked;
    }

    /** Il valore a destra della riga «Che atleta sei». */
    private static String row(AthleteProfile profile) {
        String page = new AccountPages.Profile(profile).page(Map.of());
        String tile = TemplatePages.element(page, "data-sheet-open=\"tipo\"");
        Matcher state = Pattern.compile("class=\"record-state\"[^>]*>([^<]*)<").matcher(tile);
        assertThat(state.find()).as("la riga ha il suo valore").isTrue();
        return state.group(1).strip();
    }
}
