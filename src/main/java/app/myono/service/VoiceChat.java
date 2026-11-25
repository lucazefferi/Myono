package app.myono.service;

import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.myono.security.AdminAccounts;

/**
 * Chi può fare la chat vocale con il coach in chat: l'interruttore della prova e il piano, in un posto solo per la
 * pagina e per il server (25/11, in prova).
 *
 * <p><b>Cos'è.</b> In chat l'atleta parla e il coach risponde a voce, a turni: il telefono trasforma la voce in
 * testo (come la dettatura) e legge la risposta. Al server arriva solo il testo, sulla strada di ogni messaggio
 * ({@code POST /chat/messages} con {@code voice=1}), e ogni scambio è una domanda della chat: stessi tetti, stesso registro.
 *
 * <p><b>Perché una classe.</b> Sono due domande con due risposte diverse - «si disegna il bottone?» e «questo turno a voce
 * passa?» - e le fanno la pagina e il controller: scritte in due posti, la pagina che nasconde il comando sarebbe diventata
 * il confine. Il piano resta di {@link PlanFeatures} ({@link PlanFeatures.Feature#VOICE_CHAT}); qui c'è solo a chi è
 * aperta la prova.
 *
 * <p><b>L'interruttore</b> ({@code app.voice-chat.audience}): {@code off} nessuno, {@code admins} solo gli account di
 * {@code ADMIN_ACCOUNTS} (la partenza: va provata su un iPhone vero prima che la veda un atleta, e l'informativa non ne
 * parla ancora), {@code plans} tutti, con il piano che decide. Un valore che non è fra i tre è {@code off}, il lato chiuso.
 */
@Service
public class VoiceChat {

    /** A chi è aperta la prova. */
    enum Audience {
        OFF, ADMINS, PLANS;

        static Audience from(String configured) {
            if (configured == null) {
                return OFF;
            }
            try {
                return valueOf(configured.strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                return OFF;
            }
        }
    }

    /** La frase di un turno a voce mandato da chi la chat vocale non la vede: una pagina rimasta aperta, una richiesta a mano. */
    public static final String CLOSED_KEY = "chat.voice.closed";

    private final PlanFeatures features;
    private final AdminAccounts admins;
    private final Audience audience;

    @Autowired
    public VoiceChat(PlanFeatures features, AdminAccounts admins,
            @Value("${app.voice-chat.audience:admins}") String audience) {
        this.features = features;
        this.admins = admins;
        this.audience = Audience.from(audience);
    }

    /** Chiusa per tutti: per le prove che costruiscono il controller a mano senza parlare della chat vocale. */
    public static VoiceChat closed() {
        return new VoiceChat(PlanFeatures.everything(), AdminAccounts.none(), "off");
    }

    /**
     * Se la pagina della chat disegna il bottone della chat vocale per questo atleta. Con {@code plans} lo vede anche chi ha
     * un piano che non la include: toccandolo legge la frase del piano, come per ogni funzione chiusa.
     */
    public boolean offeredTo(UUID userId) {
        return switch (audience) {
            case OFF -> false;
            case ADMINS -> admins.isAdmin(userId);
            case PLANS -> true;
        };
    }

    /**
     * Perché un turno a voce di questo atleta non passa, come chiave di una frase; null quando passa. Il confine è questo,
     * non il bottone: {@code voice=1} lo scrive chi manda la richiesta.
     */
    public String refusalFor(UUID userId) {
        if (!offeredTo(userId)) {
            return CLOSED_KEY;
        }
        return features.allows(userId, PlanFeatures.Feature.VOICE_CHAT) ? null
                : PlanFeatures.Feature.VOICE_CHAT.messageKey();
    }

    /** Se il piano di questo atleta ha la chat vocale: la pagina, per scegliere fra il bottone e la frase del piano. */
    public boolean inThePlanOf(UUID userId) {
        return features.allows(userId, PlanFeatures.Feature.VOICE_CHAT);
    }
}
