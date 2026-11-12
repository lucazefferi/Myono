package app.myono.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.repository.WelcomeRepository;

/**
 * La carta di benvenuto in cima alla home: «Da dove cominci?», con «Crea il primo piano» e «Fai il check-up».
 *
 * <p><b>Chiesto così</b> (Luca, 07/11): <i>«Chi si iscrive d'ora in poi e anche chi è già iscritto deve vedere il messaggio
 * di benvenuto. Crea il primo piano o fa il check-up. E chi è già iscritto [...] deve avere l'opzione di spuntare "l'ho già
 * fatto", ma solo chi è già iscritto. Chi accederà d'ora in poi non deve poter mettere "l'ho già fatto", ma anzi metti a
 * tutti "lo faccio dopo"»</i>; e <i>«Le carte spariscono quando crei un piano, fai il check-up, oppure con l'ho già fatto,
 * oppure anche solo toccandolo sopra, venendo rimandati alla sezione corretta. Poi l'utente può decidere dopo se farlo.»</i>
 *
 * <p>Quindi ogni tocco sulla carta la spegne per sempre, e la spengono anche un piano creato e un check-up fatto, da
 * qualunque strada. Finché c'è, «Imposta il tuo piano» ({@link PlanNudge}) non si mostra: due carte grandi che chiedono la
 * stessa cosa. Niente qui chiama il modello.
 */
@Service
public class Welcome {

    /** Dove porta ogni comando della carta; tutti la spengono. */
    public enum Go {
        PLAN("/piani/nuovo"), CHECK_UP("/check-up?compila=true"), DONE_ALREADY("/dashboard"), LATER("/dashboard");

        private final String to;

        Go(String to) {
            this.to = to;
        }

        public String to() {
            return to;
        }

        /** Il valore del bottone, o vuoto per uno che la carta non manda. */
        public static Optional<Go> of(String raw) {
            return switch (raw == null ? "" : raw) {
                case "piano" -> Optional.of(PLAN);
                case "checkup" -> Optional.of(CHECK_UP);
                case "fatto" -> Optional.of(DONE_ALREADY);
                case "dopo" -> Optional.of(LATER);
                default -> Optional.empty();
            };
        }
    }

    /**
     * La carta da disegnare.
     *
     * @param wasMember l'account c'era prima della carta: le offre anche «L'ho già fatto»
     */
    public record Card(boolean wasMember) {
    }

    private final WelcomeRepository welcomes;

    public Welcome(WelcomeRepository welcomes) {
        this.welcomes = welcomes;
    }

    /** La carta di questo atleta, o vuoto se è sparita. Una query sulla riga dell'account. */
    public Optional<Card> showsFor(UUID userId) {
        return userId == null ? Optional.empty() : welcomes.pending(userId).map(Card::new);
    }

    /**
     * Un comando della carta: la spegne e dice dove andare. «L'ho già fatto» lo ha solo chi era iscritto prima: a un account
     * nuovo vale come «Lo faccio dopo», che spegne la carta lo stesso.
     */
    public String tapped(UUID userId, Go go) {
        Go where = go == Go.DONE_ALREADY && showsFor(userId).map(card -> !card.wasMember()).orElse(false) ? Go.LATER : go;
        welcomes.done(userId);
        return where.to();
    }

    /** Un piano creato o un check-up fatto: la carta non serve più. */
    public void done(UUID userId) {
        if (userId != null) {
            welcomes.done(userId);
        }
    }
}
