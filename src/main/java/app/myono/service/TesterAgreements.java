package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.repository.AgreementRepository;
import app.myono.repository.AgreementRepository.Accepted;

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
 *
 * <p><b>Oppure si rifirma</b>: una card che alza anche {@code signAgainFrom} non vale più nella versione di prima, e chi
 * l'aveva accettata torna alla card come se non l'avesse mai vista, con il cancello dell'ingresso davanti. L'NDA dal 09/11,
 * versione 2 per il nuovo nome (Luca: <i>«Accordi fai versione 2 da rifirmare per tutti e spiega all'inizio che è per il
 * rebranding»</i>): un accordo firmato sul nome di prima si riaccetta su «Myono», con nome, cognome e data di nascita.
 */
@Service
public class TesterAgreements {

    /** Le card, nell'ordine in cui si accettano, con la versione del loro testo di adesso. */
    public enum Card {
        /**
         * L'accordo di riservatezza, non divulgazione e non concorrenza: per primo (Luca, 07/11). Versione 2 dal 09/11, il
         * nome nuovo, da rifirmare per tutti; versione 3 dal 14/11, la 2 senza il nome di prima, da leggere e non da rifirmare.
         */
        NDA(3, 2),
        /** «Ogni giorno, 2 minuti» e «Prova almeno una volta». */
        DAILY(1, 1),
        /** «Cosa segnalarci». */
        REPORT(1, 1),
        /** «Condividi i tuoi allenamenti» e «Da sapere», con «Accetto le condizioni». */
        SHARE(1, 1);

        private final int version;
        /** La versione più vecchia che vale ancora: una accettata prima di questa si accetta di nuovo, non si legge in Home. */
        private final int signAgainFrom;

        Card(int version, int signAgainFrom) {
            this.version = version;
            this.signAgainFrom = signAgainFrom;
        }

        public int version() {
            return version;
        }

        /** Se un'accettazione in questa versione vale ancora: da {@code signAgainFrom} in su. */
        boolean stillHolds(Accepted accepted) {
            return accepted != null && accepted.version() >= signAgainFrom;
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
    public static final String VERSION = "v3";

    /** Com'è andato un «Accetta e continua». */
    public enum Outcome {
        /** Accettata: c'è la card dopo. */
        NEXT,
        /** Accettata l'ultima: il percorso è finito. */
        DONE,
        /** Non è la card che manca (fuori ordine, o già accettata): niente di scritto. */
        OUT_OF_ORDER,
        /** Manca una spunta che la card chiede: niente di scritto. */
        NEEDS_TICK,
        /** L'NDA senza nome, cognome o una data di nascita che regge: niente di scritto. */
        NEEDS_IDENTITY,
        /** L'NDA con la data di nascita di chi non ha {@link #NDA_YEARS} anni: niente di scritto. */
        TOO_YOUNG
    }

    /** Il nome e il cognome si scrivono fino a qui, come la colonna. */
    public static final int NAME_MOST = app.myono.dto.TextLimits.PERSON_NAME;

    /** Una data di nascita regge fino a qui, e non è nel futuro. */
    static final int OLDEST_YEARS = 110;

    /**
     * L'età per accettare l'NDA: sedici anni, come l'account ({@link app.myono.model.AccountAge#MINIMUM}). Luca, 26/11:
     * «Abbassa il limite di iscrizione all'applicazione a 16 anni compiuti», e alla domanda sull'NDA «NDA anche a 16»,
     * sapendo che un accordo firmato da un minorenne resta annullabile (art. 2 e 1425 c.c.). Fino ad allora era la maggiore
     * età (Luca, 07/11), e in beta chi aveva 16 o 17 anni si iscriveva e non entrava. Il giorno del sedicesimo compleanno si
     * accetta.
     */
    static final int NDA_YEARS = app.myono.model.AccountAge.MINIMUM;

    /**
     * Per quanto si tengono le righe di un account che non c'è più (Luca, 07/11: «devono rimanere anche a noi disponibili per
     * tutelarci»): dieci anni dall'accettazione, la prescrizione ordinaria (art. 2946 c.c.). Una proposta, da confermare con
     * il legale; l'informativa privacy la dice.
     */
    public static final int KEPT_YEARS = 10;

    /** Chi accetta l'NDA, come l'ha scritto nella card: nome, cognome e data di nascita. */
    public record Identity(String firstName, String lastName, LocalDate birthDate) {

        /** Senza spazi in testa e in coda, e mai null. */
        Identity trimmed() {
            return new Identity(firstName == null ? "" : firstName.strip(), lastName == null ? "" : lastName.strip(),
                    birthDate);
        }

        AgreementRepository.Identity forTheRegister() {
            return new AgreementRepository.Identity(firstName, lastName, birthDate);
        }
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

    /**
     * Ogni card con la sua accettazione, se c'è e vale ancora, nell'ordine del percorso. Una query. Un'NDA firmata nella
     * versione 1 qui non è accettata: la card torna da firmare.
     */
    @Transactional(readOnly = true)
    public List<Seen> seen(UUID userId) {
        Map<String, Accepted> accepted = agreements.accepted(userId);
        List<Seen> seen = new ArrayList<>();
        for (Card card : Card.values()) {
            Accepted one = accepted.get(card.name());
            seen.add(new Seen(card, card.stillHolds(one) ? one : null));
        }
        return seen;
    }

    /** La prima card mai accettata, o accettata in una versione che non vale più, o vuoto se il percorso è fatto. */
    @Transactional(readOnly = true)
    public Optional<Card> firstMissing(UUID userId) {
        return firstMissingOf(agreements.accepted(userId));
    }

    static Optional<Card> firstMissingOf(Map<String, Accepted> accepted) {
        for (Card card : Card.values()) {
            if (!card.stillHolds(accepted.get(card.name()))) {
                return Optional.of(card);
            }
        }
        return Optional.empty();
    }

    /**
     * «Accetta e continua» su una card. Solo la prima che manca, e con le spunte che chiede: l'NDA l'accordo e
     * l'approvazione specifica, l'ultima «Accetto le condizioni». Quando non ne manca più nessuna - con l'ultima, o con
     * l'NDA rifirmata da chi aveva già accettato le altre - il percorso finito in {@code users}, nella versione di adesso.
     */
    @Transactional
    public Outcome accept(UUID userId, Card card, boolean accepted, boolean clausesApproved, Identity identity,
            LocalDate today, Instant now) {
        Optional<Card> missing = firstMissing(userId);
        if (missing.isEmpty() || missing.get() != card) {
            return Outcome.OUT_OF_ORDER;
        }
        if (card == Card.NDA && !isWhole(identity, today)) {
            return Outcome.NEEDS_IDENTITY;
        }
        if (card == Card.NDA && identity.birthDate().isAfter(today.minusYears(NDA_YEARS))) {
            return Outcome.TOO_YOUNG;
        }
        if ((card == Card.NDA && !(accepted && clausesApproved)) || (card.isLast() && !accepted)) {
            return Outcome.NEEDS_TICK;
        }
        agreements.accept(userId, card.name(), card.version(), now,
                card == Card.NDA ? identity.trimmed().forTheRegister() : null);
        if (card.isLast() || firstMissing(userId).isEmpty()) {
            agreements.finish(userId, VERSION, now);
            return Outcome.DONE;
        }
        return Outcome.NEXT;
    }

    /**
     * Chi accetta l'NDA, come l'ha scritto: nome e cognome non vuoti e non più lunghi della colonna, e una data di nascita
     * da {@link #OLDEST_YEARS} anni fa a oggi. Che abbia l'età lo dice {@link #NDA_YEARS}, con la sua frase.
     */
    static boolean isWhole(Identity identity, LocalDate today) {
        if (identity == null || identity.birthDate() == null || today == null) {
            return false;
        }
        Identity trimmed = identity.trimmed();
        return !trimmed.firstName().isEmpty() && trimmed.firstName().length() <= NAME_MOST
                && !trimmed.lastName().isEmpty() && trimmed.lastName().length() <= NAME_MOST
                && !identity.birthDate().isAfter(today)
                && identity.birthDate().isAfter(today.minusYears(OLDEST_YEARS));
    }

    /** Chi ha accettato l'NDA, per la rilettura; vuoto se non l'ha ancora accettato. */
    @Transactional(readOnly = true)
    public Optional<Identity> identity(UUID userId) {
        return agreements.identity(userId).map(found -> new Identity(found.firstName(), found.lastName(),
                found.birthDate()));
    }

    /**
     * Toglie le righe di account che non ci sono più, accettate più di {@link #KEPT_YEARS} anni fa: di notte, a fette. Quelle
     * di un account che c'è restano con lui.
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "${app.agreements.purge-cron:0 50 3 * * *}",
            zone = "Europe/Rome")
    public void purgeOld() {
        Instant before = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).minusYears(KEPT_YEARS).toInstant();
        app.myono.util.SlicedPurge.run(limit -> agreements.deleteOrphansAcceptedBefore(before, limit));
    }

    /** Il momento in cui il percorso è stato accettato tutto, o vuoto. */
    @Transactional(readOnly = true)
    public Optional<Instant> finishedAt(UUID userId) {
        return agreements.finishedAt(userId);
    }

    /**
     * Le card accettate in una versione più vecchia di quella di adesso che vale ancora: la nota in Home dice cosa è
     * cambiato. Quelle da rifirmare non sono qui: le chiede il cancello.
     */
    @Transactional(readOnly = true)
    public List<Card> changed(UUID userId) {
        return changedOf(agreements.accepted(userId), currentVersions());
    }

    static List<Card> changedOf(Map<String, Accepted> accepted, Map<Card, Integer> current) {
        List<Card> changed = new ArrayList<>();
        for (Card card : Card.values()) {
            Accepted seen = accepted.get(card.name());
            if (card.stillHolds(seen) && seen.version() < current.get(card)) {
                changed.add(card);
            }
        }
        return changed;
    }

    /** La nota letta: la riga della versione di adesso, per una card già accettata in una di prima. */
    @Transactional
    public void readTheChange(UUID userId, Card card, Instant now) {
        if (changed(userId).contains(card)) {
            agreements.accept(userId, card.name(), card.version(), now,
                    card == Card.NDA ? agreements.identity(userId).orElse(null) : null);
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
