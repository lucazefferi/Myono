package app.myono.security;

import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.repository.UserAccountRepository;

/**
 * Chi è admin: le email di {@code ADMIN_ACCOUNTS}, e nessun altro.
 *
 * <p><b>Perché esiste.</b> Fino al 22/11 erano due liste con le stesse due email: {@code AI_UNLIMITED_ACCOUNTS} per gli
 * account senza tetti all'AI e {@code AI_CONTEXT_ACCOUNTS} per chi vede il contesto della chat e il consumo nel menu.
 * Luca, 22/11: <i>«Io le unificherei, renderei un solo ruolo admin, adesso solo per Davide e Luca»</i>, e poi <i>«il
 * codice deve leggere subito admin account. Se manca quella variabile, semplicemente nessun account è admin, stop. Le
 * variabili vecchie le toglierò»</i>. Quindi un ruolo, una variabile, e nessun ripiego sulle due di prima
 * ({@code docs/DECISIONI.md} 2026-11-21 (8), regola 9).
 *
 * <p><b>Una variabile e non una colonna, di proposito.</b> È una proprietà del deployment, non della persona: nessuna
 * pagina, nessuna richiesta e nessuna sessione rubata dell'app può aggiungere un account all'elenco, e chi gestisce
 * Railway lo vede intero in un posto solo. Chi lo chiede passa sempre da qui, con l'id della sessione: mai da un
 * parametro del browser.
 *
 * <p><b>Solo un account attivo.</b> Un'email in elenco che non ha ancora un account - un refuso, un admin futuro, un
 * account cancellato e riaperto - la può registrare chiunque, perché la registrazione non verifica l'email: un account
 * in attesa o sospeso non è admin, e lo diventa solo quando qualcuno lo attiva (revisione del 22/11).
 *
 * <p><b>{@code Role.ADMIN} non conta niente.</b> La colonna {@code users.role} diventa un {@code ROLE_ADMIN} di Spring,
 * che nessuna regola guarda e che si scrive con un comando SQL: chi è admin lo dice soltanto questa classe, e una pagina
 * per gli admin chiede qui, mai a {@code hasRole("ADMIN")}.
 *
 * <p>La risposta per un atleta si tiene in una cache con un tetto e una scadenza, come ogni cache: è una lettura che non
 * si vuole a ogni chiamata del modello. Una variabile cambiata su Railway riavvia il servizio, e la cache con lui. <b>Dieci
 * minuti dalla lettura</b> ({@link #REMEMBERED_FOR}), non dodici ore dall'ultimo uso (revisione del 22/11): con la
 * scadenza dall'ultimo uso un admin che lavora non usciva mai dalla cache, e sospeso con un comando SQL teneva i poteri
 * finché il servizio non ripartiva. Ora li perde entro dieci minuti, come un piano cambiato a mano ({@code AthletePlans}).
 */
@Component
public class AdminAccounts {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserAccountRepository accounts;
    /** Minuscole e senza spazi: le email si salvano minuscole, e l'elenco si scrive a mano. */
    private final Set<String> emails;
    /** Quanto resta in memoria una risposta, dalla lettura: un admin sospeso con SQL perde i poteri entro questo tempo. */
    static final Duration REMEMBERED_FOR = Duration.ofMinutes(10);

    private final Cache<UUID, Boolean> adminById;

    @org.springframework.beans.factory.annotation.Autowired
    public AdminAccounts(UserAccountRepository accounts, @Value("${app.admin-accounts:}") String configured) {
        this(accounts, configured, com.github.benmanes.caffeine.cache.Ticker.systemTicker());
    }

    /** Con l'orologio della cache che si vuole: per le prove, che fanno passare i dieci minuti. */
    AdminAccounts(UserAccountRepository accounts, String configured, com.github.benmanes.caffeine.cache.Ticker ticker) {
        this.adminById = Caffeine.newBuilder().ticker(ticker)
                .maximumSize(10_000).expireAfterWrite(REMEMBERED_FOR).build();
        this.accounts = accounts;
        this.emails = configured == null ? Set.of() : Arrays.stream(configured.split(","))
                .map(String::strip)
                .filter(entry -> !entry.isEmpty())
                .map(entry -> entry.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        if (!emails.isEmpty()) {
            // Il numero, mai gli indirizzi: un'email è una persona, e questo registro va dove vanno i registri.
            securityLog.warn("{} admin account(s) configured", emails.size());
        }
    }

    /** Nessun admin: per le prove che costruiscono le classi a mano. */
    public static AdminAccounts none() {
        return new AdminAccounts(null, "");
    }

    /**
     * Le email dell'elenco, minuscole e in ordine: per la pagina «Utenti», che mette le righe degli admin in cima con una
     * query sola invece di chiederlo riga per riga. Mai nel registro, mai in una pagina.
     */
    public java.util.List<String> emails() {
        return emails.stream().sorted().toList();
    }

    /**
     * Se questa email è nell'elenco, qualunque sia lo stato dell'account, con il confronto di {@link #isAdmin} (minuscole):
     * per «Attiva» della pagina «Utenti», che rifiuta un account in attesa con l'email di un admin. La registrazione non
     * verifica l'email, e uno sconosciuto può registrarsi con quella di un admin non ancora iscritto: attivato dalla
     * pagina, sarebbe admin (Luca, 22/11). Quell'attivazione resta un comando SQL ({@code OPERAZIONI.md} §1.1).
     */
    public boolean listed(String email) {
        return email != null && emails.contains(email.toLowerCase(Locale.ROOT));
    }

    /**
     * Se un account con questa email e questo stato è admin, senza leggere niente: la stessa regola di {@link #isAdmin}
     * (in elenco e attivo), per chi ha già la riga in mano - la pagina «Utenti», che ne ha una per atleta.
     */
    public boolean isAdmin(String email, app.myono.model.AccountStatus status) {
        return email != null && status != null && status.canSignIn()
                && emails.contains(email.toLowerCase(Locale.ROOT));
    }

    /**
     * Dimentica la risposta per questo atleta: la chiama chi cambia il suo stato (la pagina «Utenti» che attiva un
     * account), perché un account attivato adesso abbia la risposta giusta subito e non fra dieci minuti.
     */
    public void forget(UUID userId) {
        if (userId != null) {
            adminById.invalidate(userId);
        }
    }

    /**
     * Se questo atleta è admin. Falso per un id che manca, per un account che non c'è o che non può entrare (in attesa,
     * sospeso), e per tutti quando {@code ADMIN_ACCOUNTS} è vuota: in quel caso non legge niente.
     */
    public boolean isAdmin(UUID userId) {
        if (emails.isEmpty() || userId == null) {
            return false;
        }
        return adminById.get(userId, id -> accounts.findById(id)
                .map(account -> account.isEnabled() && account.getEmail() != null
                        && emails.contains(account.getEmail().toLowerCase(Locale.ROOT)))
                .orElse(false));
    }
}
