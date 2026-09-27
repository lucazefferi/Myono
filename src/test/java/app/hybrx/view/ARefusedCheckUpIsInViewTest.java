package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DailyCheckInForm;

/**
 * Un check-up rifiutato si vede, con quello che era stato scritto (taglio 7, D10, 26/09).
 *
 * <p><b>Prima.</b> Un valore manomesso a 6, rifiutato dalla validazione: con lo script il foglio tornava
 * aperto con la frase in vista; <b>senza script la frase era a 736 punti su 800, sotto la barra in basso</b>
 * (misurato). E il contatore «0/5» senza script restava a zero con quattro scelte fatte - e la barra
 * d'avanzamento diceva allo screen reader «0 di 5» (critica della pagina, E10).
 *
 * <p><b>Ora.</b> Il rifiuto rimanda alla frase ({@code /check-up#checkin-errore}, con lo scarto della barra
 * in alto e in basso), la frase porta {@code data-arrive-here} sulla pagina del check-up - non sulla home,
 * dove il foglio è chiuso e il segno spegnerebbe il ripristino della posizione -, e tutto
 * l'avanzamento nasce {@code hidden} e lo scopre lo script. «Tue considerazioni» resta chiusa (la richiesta
 * scritta è <i>«chiuso di default ed espandibile»</i>), con dentro il testo scritto; la frase sta fuori
 * dalla piega.
 */
class ARefusedCheckUpIsInViewTest {

    @Test
    @DisplayName("un valore manomesso rimanda alla frase, e la frase si porta in vista")
    void aRefusalLandsOnItsSentence() {
        CoachPages.CheckUp page = new CoachPages.CheckUp();

        BodyPages.Answer refused = page.post("/check-up", "sleepQuality", "6", "fatigueLevel", "2",
                "sorenessLevel", "1", "stressLevel", "2", "motivationLevel", "4",
                "feedback", "Il ginocchio destro fa male da due settimane");
        assertThat(refused.redirect()).isEqualTo("/check-up#checkin-errore");

        String main = CoachPages.render(page.get(refused.flash()));
        String error = TemplatePages.element(main, "id=\"checkin-errore\"");
        assertThat(error).contains("data-arrive-here").contains("Scegli un valore da 1 a 5");

        String take = TemplatePages.element(main, "class=\"card your-take\"");
        assertThat(take).as("la piega resta chiusa, con dentro le parole")
                .contains("Il ginocchio destro fa male da due settimane");
        assertThat(take.substring(0, take.indexOf('>'))).doesNotContain("open");
        assertThat(main.indexOf("id=\"checkin-errore\""))
                .as("la frase sta fuori dalla piega, prima delle scale")
                .isLessThan(main.indexOf("class=\"checkin-metrics\""));
    }

    @Test
    @DisplayName("dalla home il rifiuto torna alla home, e la frase non porta il segno")
    void fromTheHomeTheSentenceDoesNotMoveThePage() {
        CoachPages.CheckUp page = new CoachPages.CheckUp();
        BodyPages.Answer refused = page.post("/check-in", "sleepQuality", "6", "fatigueLevel", "2",
                "sorenessLevel", "1", "stressLevel", "2", "motivationLevel", "4");
        assertThat(refused.redirect()).isEqualTo("/dashboard");

        Map<String, Object> model = new HashMap<>(refused.flash());
        model.put("dailyCheckIn", null);
        String door = TemplatePages.view("fragments/daily-check-in :: door", model);
        assertThat(TemplatePages.element(door, "checkin-error")).isNotEmpty().doesNotContain("data-arrive-here");
    }

    @Test
    @DisplayName("senza script l'avanzamento non si disegna: lo scopre lo script")
    void theProgressIsTheScripts() {
        Map<String, Object> model = new HashMap<>();
        model.put("checkInForm", new DailyCheckInForm());
        model.put("standaloneCheckUp", true);
        String sheet = TemplatePages.view("fragments/daily-check-in :: dialog", model);
        String progress = TemplatePages.element(sheet, "class=\"checkin-progress\"");
        assertThat(progress.substring(0, progress.indexOf('>'))).contains("hidden");
        assertThat(Optional.of(sheet)).isPresent();
    }
}
