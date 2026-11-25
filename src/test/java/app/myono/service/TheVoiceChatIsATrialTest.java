package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.security.AdminAccounts;
import app.myono.service.PlanFeatures.Feature;

/**
 * <b>La chat vocale è una prova, e chi la vede lo decide un interruttore</b> (25/11, {@link VoiceChat}).
 *
 * <p>Luca, il giorno stesso: <i>«comunque è una prova»</i>. Parte per i soli admin - va provata su un iPhone vero prima
 * che la veda un atleta, e l'informativa non ne parla ancora - e aprirla a tutti è una riga di configurazione, con il
 * piano che decide (Pro e Premium). Il confine è il server: la pagina che non disegna il bottone è una comodità.
 */
class TheVoiceChatIsATrialTest {

    private final UUID admin = UUID.randomUUID();
    private final UUID athlete = UUID.randomUUID();

    private AdminAccounts admins() {
        AdminAccounts admins = mock(AdminAccounts.class);
        when(admins.isAdmin(admin)).thenReturn(true);
        return admins;
    }

    @Test
    @DisplayName("spenta, o con un valore che non è fra i tre: nessuno la vede e nessun turno a voce passa, nemmeno di un admin")
    void offIsTheClosedSide() {
        for (String value : new String[] {"off", "", "  ", "tutti", null}) {
            VoiceChat voice = new VoiceChat(PlanFeatures.everything(), admins(), value);
            assertThat(voice.offeredTo(admin)).as("«%s»", value).isFalse();
            assertThat(voice.refusalFor(admin)).as("«%s»", value).isEqualTo(VoiceChat.CLOSED_KEY);
        }
    }

    @Test
    @DisplayName("per gli admin, la partenza: la vede e la fa solo chi è in ADMIN_ACCOUNTS, qualunque piano abbiano gli altri")
    void adminsOnlyAtTheStart() {
        VoiceChat voice = new VoiceChat(TestPlans.on(PlanInForce.PREMIUM), admins(), "admins");

        assertThat(voice.offeredTo(admin)).isTrue();
        assertThat(voice.refusalFor(admin)).isNull();
        assertThat(voice.offeredTo(athlete)).as("un Premium che non è admin").isFalse();
        assertThat(voice.refusalFor(athlete)).isEqualTo(VoiceChat.CLOSED_KEY);
    }

    @Test
    @DisplayName("aperta a tutti la vedono tutti, e decide il piano: Pro, Premium e prova sì, il Gratuito legge la frase del piano")
    void openToEveryoneThePlanDecides() {
        for (PlanInForce plan : PlanInForce.values()) {
            VoiceChat voice = new VoiceChat(TestPlans.on(plan), AdminAccounts.none(), "PLANS");
            assertThat(voice.offeredTo(athlete)).as("%s la vede", plan).isTrue();
            assertThat(voice.inThePlanOf(athlete)).as("%s", plan).isEqualTo(plan != PlanInForce.FREE);
            assertThat(voice.refusalFor(athlete)).as("%s", plan)
                    .isEqualTo(plan == PlanInForce.FREE ? Feature.VOICE_CHAT.messageKey() : null);
        }
    }

    @Test
    @DisplayName("chiusa per le prove che non ne parlano: nessuno")
    void closedForTheTestsThatDoNotCare() {
        assertThat(VoiceChat.closed().offeredTo(athlete)).isFalse();
        assertThat(VoiceChat.closed().refusalFor(athlete)).isEqualTo(VoiceChat.CLOSED_KEY);
    }
}
