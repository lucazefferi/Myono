package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.PlanLimit;
import app.myono.service.MonthlySpend;

/**
 * Le frasi al limite del piano e di «I piani», rese come le rende la pagina, nelle due lingue (lotto 5).
 *
 * <p>Le frasi {@code ai.plan.limit.*} ricevono sempre un argomento - il giorno, o niente per «domani» - e con un argomento
 * Spring passa da {@code MessageFormat}: un apostrofo singolo sparisce e si porta via il segnaposto («l'AI ... torna {0}»
 * diventava «lAI ... torna {0}»), un doppio diventa uno. E quelle che contano usano {@code choice}, che un formato
 * sbagliato fa saltare solo quando si rende ({@code src/main/resources/CLAUDE.md}, «A key that counts»).
 */
class PlanLimitWordingTest {

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }

    @Test
    @DisplayName("ogni cosa che si ferma ha la sua frase, con l'apostrofo e il giorno al loro posto, in italiano e in inglese")
    void everyStopHasItsSentence() {
        ResourceBundleMessageSource messages = messages();
        List<String> reasons = new java.util.ArrayList<>();
        for (MonthlySpend.Stop stop : MonthlySpend.Stop.values()) {
            reasons.add(stop.name());
        }
        reasons.add(PlanLimit.AI_FOR_NOW);
        // La spesa di più giorni fatta in uno (28/11): la frase dice il giorno in cui torna.
        reasons.add(PlanLimit.SPEND_DAYS_REACHED);
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            for (String reason : reasons) {
                String key = new PlanLimit(reason, null, null, true).messageKey();
                String said = messages.getMessage(key, new Object[] {"lunedì 24"}, locale);
                assertThat(said).as(locale + " " + key).doesNotContain("''").doesNotContain("{0}").endsWith(".");
                if (locale == Locale.ITALIAN && said.contains("AI")) {
                    assertThat(said).as(key).contains("l'AI");
                }
            }
            for (String period : List.of("DAY", PlanLimit.DAYS, "WEEK", "MONTH")) {
                String said = messages.getMessage(new PlanLimit("X", period, null, true).coachBackKey(),
                        new Object[] {"10 dicembre"}, locale);
                assertThat(said).doesNotContain("{0}");
                assertThat(messages.getMessage(new PlanLimit("X", period, null, true).homeBackKey(),
                        new Object[] {"10 dicembre"}, locale)).doesNotContain("{0}").doesNotContain("''");
            }
            assertThat(messages.getMessage("ai.plan.nearly", new Object[] {"lunedì 24"}, locale))
                    .doesNotContain("''").contains("lunedì 24");
        }
        assertThat(messages.getMessage("ai.plan.limit.QUESTIONS_WEEK_REACHED", new Object[] {"lunedì 24"}, Locale.ITALIAN))
                .isEqualTo("Hai finito le domande di questa settimana: tornano lunedì 24.");
        assertThat(messages.getMessage("ai.plan.nearly", new Object[] {"lunedì 24"}, Locale.ITALIAN))
                .isEqualTo("Quasi finita l'AI della settimana: si rinnova lunedì 24.");
    }

    /**
     * Le chiavi che contano si accordano. Fino al 28/11 qui c'erano le domande e le foto di «I piani» («1 domanda al coach e 1
     * foto a settimana»), che non hanno più un numero (il limite è la spesa); la guardia resta sui giorni della prova e passa
     * alle aperture della pagina «Utenti», che contano anche loro fino a uno.
     */
    @Test
    @DisplayName("le chiavi che contano si accordano: un giorno, quattordici giorni, una apertura, nove aperture")
    void theCountedKeysAgree() {
        ResourceBundleMessageSource messages = messages();
        assertThat(messages.getMessage("plans.soon", new Object[] {1}, Locale.ITALIAN)).contains("con 1 giorno di Pro")
                .startsWith("L'abbonamento");
        assertThat(messages.getMessage("plans.soon", new Object[] {14}, Locale.ENGLISH)).contains("with 14 days of Pro");
        assertThat(messages.getMessage("admin.users.periodSub", new Object[] {"412k", 1L}, Locale.ITALIAN))
                .isEqualTo("412k token · 1 apertura");
        assertThat(messages.getMessage("admin.users.periodSubOf", new Object[] {"412k", "2,4M", 9L}, Locale.ITALIAN))
                .isEqualTo("412k / ≈2,4M token · 9 aperture");
        assertThat(messages.getMessage("admin.users.periodSubOf", new Object[] {"412k", "2.4M", 1L}, Locale.ENGLISH))
                .isEqualTo("412k / ≈2.4M tokens · 1 open");
        assertThat(messages.getMessage("plans.FREE.ai", null, Locale.ITALIAN)).as("nessun numero: il limite è la spesa")
                .doesNotContainPattern("[0-9{]");
    }
}
