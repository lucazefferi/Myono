package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ConsentRow;
import app.myono.model.OnboardingStep;
import app.myono.model.PhoneRead;

/**
 * Il passo dei consensi dell'ingresso (29/11). Luca: «se schiaccio salute, esce dall'onboarding e mi porta direttamente
 * all'home page», e «Deve essere obbligatorio vedere e scegliere i consensi, non accettarli». Ogni comando del passo sta
 * sotto /welcome/sync, l'unico indirizzo che il cancello fa passare con l'ingresso aperto (la revisione indipendente:
 * /consensi e /import tornavano al passo senza fare niente); il passo non si salta, e «Avanti» registra la scelta.
 */
class TheConsentsStepStaysInTheSetupTest {

    private static OnboardingPages pages() {
        OnboardingPages pages = new OnboardingPages();
        when(pages.consents.phoneRows(any())).thenReturn(List.of(
                new ConsentRow(PhoneRead.STEPS, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.ENERGY, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.SLEEP, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.WORKOUTS, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.LOCATION, ConsentRow.State.ON, null)));
        when(pages.consents.grantFrom(any(), any(), any())).thenReturn(true);
        return pages;
    }

    @Test
    @DisplayName("il passo: «Scegli i tuoi consensi», le righe con i comandi sotto /welcome/sync, «Accendi tutti», niente «salta»")
    void theStepKeepsEverythingInside() {
        String whole = pages().page(OnboardingStep.SYNC);
        String page = whole.substring(whole.indexOf("Scegli i tuoi consensi"), whole.lastIndexOf("</main>"));
        assertThat(page).contains("Scegli i tuoi consensi").contains("Accendi tutti")
                .contains("action=\"/welcome/sync/tutti\"").contains("action=\"/welcome/sync\"")
                .contains("action=\"/welcome/sync/lettura/gps\"").contains("action=\"/welcome/sync/consenso/sonno\"")
                .as("niente che porti fuori dall'ingresso").doesNotContain("action=\"/consensi/")
                .doesNotContain("href=\"/connections").doesNotContain("href=\"/import\"")
                .as("e non si salta").doesNotContain("/welcome/sync/skip");
    }

    @Test
    @DisplayName("«Avanti» registra la scelta anche con tutto spento, e un salto chiesto a mano torna al passo")
    void continuingIsTheChoice() {
        OnboardingPages pages = pages();
        assertThat(pages.post("/welcome/sync/skip").getModelAndView().getViewName()).isEqualTo("redirect:/welcome/sync");
        verify(pages.onboarding, never()).choosePhoneReads(any(), any());

        assertThat(pages.post("/welcome/sync").getModelAndView().getViewName()).startsWith("redirect:/welcome/");
        verify(pages.onboarding).choosePhoneReads(eq(OnboardingPages.ATHLETE), any());
        verify(pages.consents, never()).grantFrom(any(), any(), any());
    }

    @Test
    @DisplayName("«Accendi tutti» concede ogni lettura con un consenso, e torna al passo perché il telefono chieda il permesso")
    void allOnGrantsEveryReading() {
        OnboardingPages pages = pages();
        assertThat(pages.post("/welcome/sync/tutti").getModelAndView().getViewName())
                .isEqualTo("redirect:/welcome/sync?telefono#consensi-telefono");
        for (PhoneRead read : PhoneRead.values()) {
            if (read.consentScope() != null) {
                verify(pages.consents).grantFrom(eq(OnboardingPages.ATHLETE), eq(read), any());
            }
        }
        verify(pages.consents, never()).grantFrom(any(), eq(PhoneRead.LOCATION), any());
        verify(pages.onboarding).choosePhoneReads(eq(OnboardingPages.ATHLETE), any());
    }

    @Test
    @DisplayName("un interruttore e il sì di un pop-up, dentro all'ingresso, tornano al passo")
    void aSwitchComesBack() {
        OnboardingPages pages = pages();
        assertThat(pages.post("/welcome/sync/lettura/gps", "acceso", "false").getModelAndView().getViewName())
                .isEqualTo("redirect:/welcome/sync#consensi-telefono");
        verify(pages.consents).switchTo(eq(OnboardingPages.ATHLETE), eq(PhoneRead.LOCATION), eq(false), any());
        assertThat(pages.post("/welcome/sync/consenso/sonno").getModelAndView().getViewName())
                .isEqualTo("redirect:/welcome/sync#consensi-telefono");
        verify(pages.consents).grantFrom(eq(OnboardingPages.ATHLETE), eq(PhoneRead.SLEEP), any());
        assertThat(pages.post("/welcome/sync/lettura/passi", "acceso", "forse").getResponse().getStatus())
                .as("un interruttore non si indovina").isEqualTo(400);
        verify(pages.consents, never()).switchTo(any(), eq(PhoneRead.STEPS), anyBoolean(), any());
    }
}
