package app.myono.controller;

import java.time.LocalDate;
import java.util.function.Supplier;

import app.myono.dto.PlanLimit;
import app.myono.service.AiBudgetGuard;

/**
 * Quello che una pagina dice dell'AI del piano, letto solo se la pagina lo chiede (lotto 5 di DA-FARE §97): perché il
 * bottone delle foto è spento, e l'avviso all'80% della settimana.
 *
 * <p><b>Perché pigro.</b> È nel modello di ogni pagina ({@link AiAllowanceAdvice}), perché le foto si caricano da otto
 * superfici - la chat, il pasto sulla home e su «Alimentazione», la scheda, il piano alimentare, analisi, referti,
 * l'ingresso, lo screenshot di un allenamento - e alcune arrivano come frammenti HTMX da controller che non le
 * conoscono. Ma la lettura costa una query, e la decisione 2026-11-22 (10), punto 6, vuole che chi non è admin non paghi
 * niente per un contatore che non vede: l'oggetto nasce vuoto, e legge {@link AiBudgetGuard#allowance} la prima volta
 * che un template chiede, una volta sola per richiesta. Una pagina senza foto né chat non legge niente.
 */
public final class AiLimits {

    private final Supplier<AiBudgetGuard.Allowance> read;
    private AiBudgetGuard.Allowance allowance;
    private boolean asked;

    public AiLimits(Supplier<AiBudgetGuard.Allowance> read) {
        this.read = read;
    }

    /** Perché le foto sono spente (le foto del piano finite, o l'AI ferma), o null se si possono mandare. */
    public PlanLimit photos() {
        AiBudgetGuard.Allowance now = allowance();
        return now == null ? null : now.photosLimit();
    }

    /** Il giorno in cui si rinnova la settimana quando la sua AI è quasi finita (oltre l'80%), altrimenti null. */
    public LocalDate weekRenewsSoon() {
        AiBudgetGuard.Allowance now = allowance();
        return now == null ? null : now.weekRenewsSoon();
    }

    /**
     * La barra di consumo del menu (28/11, {@link app.myono.dto.UsageBar}), per tutti: quanto della settimana è speso e
     * quando si ripristina; null per «Senza limiti» e per chi non è entrato. Dalla stessa lettura delle foto e dell'avviso,
     * una per pagina.
     */
    public app.myono.dto.UsageBar usage() {
        AiBudgetGuard.Allowance now = allowance();
        return now == null ? null : now.usage(java.time.Instant.now());
    }

    private AiBudgetGuard.Allowance allowance() {
        if (!asked) {
            asked = true;
            allowance = read.get();
        }
        return allowance;
    }
}
