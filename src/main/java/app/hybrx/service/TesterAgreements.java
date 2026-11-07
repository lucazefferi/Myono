package app.hybrx.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.repository.AgreementRepository;
import app.hybrx.repository.AgreementRepository.Accepted;

/**
 * Il percorso del test, a card (07/11, DA-FARE §67b; V214).
 *
 * <p>Luca, 04/11: <i>«il messaggio è diviso in card e in fondo a ogni card [...] metti un bottone "accetta e continua" che
 * apre la card successiva [...] non possono fare nessun'altra operazione finché non hanno completato tutte le card»</i>; e il
 * 07/11: <i>«L'NDA va per prima ancora di spuntare le richieste che abbiamo per il beta test»</i>, <i>«Se un giorno il testo
 * cambia, si manda una nota in home con il dettaglio di ciò che è cambiato»</i>, <i>«aggiungi la versione accanto alla data
 * [...] e crea anche la tabella agreements»</i>.
 *
 * <p>Quattro card in ordine ({@link Card}): l'accordo di riservatezza, poi le tre del messaggio del test. Si accetta solo la
 * prima che manca; l'NDA chiede due spunte (l'accordo, e l'approvazione specifica delle clausole che la legge vuole approvate
 * a parte), l'ultima la spunta «Accetto le condizioni», e con l'ultima il percorso è finito. Il cancello dell'ingresso
 * ({@code OnboardingGate}) porta alla prima che manca da ogni pagina, prima dell'onboarding.
 *
 * <p><b>Un testo che cambia</b> alza la versione della sua card qui, con una frase {@code tester.changed.<card>.<versione>}
 * che dice cosa è cambiato: chi aveva accettato la versione di prima non rifà il percorso, legge la nota in Home
 * ({@link #changed}) e la segna letta, che scrive la riga della versione nuova.
 */
@Service
public class TesterAgreements {

    /** Le card, nell'ordine in cui si accettano, con la versione del loro testo di adesso. */
    public enum Card {
        /** L'accordo di riservatezza, non divulgazione e non concorrenza: per primo (Luca, 07/11). */
        NDA(1),
        /** «Ogni giorno, 2 minuti» e «Prova almeno una volta». */
        DAILY(1),
        /** «Cosa segnalarci». */
        REPORT(1),
        /** «Condividi i tuoi allenamenti» e «Da sapere», con «Accetto le condizioni». */
        SHARE(1);

        private final int version;

        Card(int version) {
            this.version = version;
        }

        public int version() {
            return version;
        }

        /** Come si scrive nell'indirizzo e nelle chiavi delle frasi. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public boolean isLast() {
            return ordinal() == values().length - 1;
        }

        /** «1 di 4». */
        public int number() {
            return ordinal() + 1;
        }

        public static Optional<Card> of(String id) {
            for (Card card : values()) {
                if (card.id().equals(id)) {
                    return Optional.of(card);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * La versione del percorso intero, scritta accanto al momento in {@code users}: si alza con la versione di una card, e
     * dice a quale insieme di testi era stato detto sì.
     */
    public static final String VERSION = "v1";

    /** Com'è andato un «Accetta e continua». */
    public enum Outcome {
        /** Accettata: c'è la card dopo. */
        NEXT,
        /** Accettata l'ultima: il percorso è finito. */
        DONE,
        /** Non è la card che manca (fuori ordine, o già accettata): niente di scritto. */
        OUT_OF_ORDER,
        /** Manca una spunta che la card chiede: niente di scritto. */
        NEEDS_TICK
    }

    /** Una card come la si mostra: accettata o no, in che versione, e quando. */
    public record Seen(Card card, Accepted accepted) {

        public boolean isAccepted() {
            return accepted != null;
        }
    }

    private final AgreementRepository agreements;

    public TesterAgreements(AgreementRepository agreements) {
        this.agreements = agreements;
    }

    /** Ogni card con la sua accettazione, se c'è, nell'ordine del percorso. Una query. */
    @Transactional(readOnly = true)
    public List<Seen> seen(UUID userId) {
        Map<String, Accepted> accepted = agreements.accepted(userId);
        List<Seen> seen = new ArrayList<>();
        for (Card card : Card.values()) {
            seen.add(new Seen(card, accepted.get(card.name())));
        }
        return seen;
    }

    /** La prima card mai accettata, o vuoto se il percorso è fatto. */
    @Transactional(readOnly = true)
    public Optional<Card> firstMissing(UUID userId) {
        return firstMissingOf(agreements.accepted(userId));
    }

    static Optional<Card> firstMissingOf(Map<String, Accepted> accepted) {
        for (Card card : Card.values()) {
            if (!accepted.containsKey(card.name())) {
                return Optional.of(card);
            }
        }
        return Optional.empty();
    }

    /**
     * «Accetta e continua» su una card. Solo la prima che manca, e con le spunte che chiede: l'NDA l'accordo e
     * l'approvazione specifica, l'ultima «Accetto le condizioni». Con l'ultima, il percorso finito in {@code users}.
     */
    @Transactional
    public Outcome accept(UUID userId, Card card, boolean accepted, boolean clausesApproved, Instant now) {
        Optional<Card> missing = firstMissing(userId);
        if (missing.isEmpty() || missing.get() != card) {
            return Outcome.OUT_OF_ORDER;
        }
        if ((card == Card.NDA && !(accepted && clausesApproved)) || (card.isLast() && !accepted)) {
            return Outcome.NEEDS_TICK;
        }
        agreements.accept(userId, card.name(), card.version(), now);
        if (card.isLast()) {
            agreements.finish(userId, VERSION, now);
            return Outcome.DONE;
        }
        return Outcome.NEXT;
    }

    /** Il momento in cui il percorso è stato accettato tutto, o vuoto. */
    @Transactional(readOnly = true)
    public Optional<Instant> finishedAt(UUID userId) {
        return agreements.finishedAt(userId);
    }

    /** Le card accettate in una versione più vecchia di quella di adesso: la nota in Home dice cosa è cambiato. */
    @Transactional(readOnly = true)
    public List<Card> changed(UUID userId) {
        return changedOf(agreements.accepted(userId), currentVersions());
    }

    static List<Card> changedOf(Map<String, Accepted> accepted, Map<Card, Integer> current) {
        List<Card> changed = new ArrayList<>();
        for (Card card : Card.values()) {
            Accepted seen = accepted.get(card.name());
            if (seen != null && seen.version() < current.get(card)) {
                changed.add(card);
            }
        }
        return changed;
    }

    /** La nota letta: la riga della versione di adesso, per una card già accettata in una di prima. */
    @Transactional
    public void readTheChange(UUID userId, Card card, Instant now) {
        if (changed(userId).contains(card)) {
            agreements.accept(userId, card.name(), card.version(), now);
        }
    }

    private static Map<Card, Integer> currentVersions() {
        Map<Card, Integer> current = new EnumMap<>(Card.class);
        for (Card card : Card.values()) {
            current.put(card, card.version());
        }
        return current;
    }
}
