package app.myono.model;

/**
 * Le chiavi dei contatori anonimi di {@code feature_uses} (V246): quante volte al giorno, senza chi.
 *
 * <p><b>Perché un enum.</b> La pagina «App» degli admin (DECISIONI 2026-11-21 (8), regola 10; 2026-11-22 (10), punto 8)
 * conta le persone dalle tabelle che hanno già l'atleta; qui c'è solo quello che non lascia una riga sua. La chiave la
 * sceglie il codice che conta, mai un valore che arriva da una richiesta: un contatore che prendesse il nome dal browser
 * sarebbe una tabella che chiunque riempie di righe nuove. Il {@code CHECK} della colonna tiene lo stesso elenco
 * ({@code EveryStoredEnumFitsItsCheckIT}).
 *
 * <p>Un valore nuovo è una riga qui, una nel {@code CHECK} con una migrazione, e chi lo legge nella pagina.
 */
public enum UsedFeature {

    /** «Riorganizza la settimana» aperto: il foglio non salva niente finché non si applica, quindi nessuna riga lo dice. */
    REPLAN_OPENED,

    /** La pagina «Nuovo piano» aperta: i piani salvati sono in {@code macro_cycles}, gli aperti solo qui. */
    PLAN_FORM_OPENED,

    /** Una scheda letta da una foto: le foto mandate sono nel registro delle chiamate, le letture riuscite solo qui. */
    CARD_PHOTO_READ,

    /** Un'apertura dall'app su iPhone. */
    OPEN_IPHONE,

    /** Un'apertura dall'app su Android. */
    OPEN_ANDROID,

    /** Un'apertura dal sito, in un browser. */
    OPEN_WEB,

    LIMIT_FREE_QUESTIONS,
    LIMIT_FREE_PHOTOS,
    LIMIT_FREE_SPEND,
    LIMIT_TRIAL_QUESTIONS,
    LIMIT_TRIAL_PHOTOS,
    LIMIT_TRIAL_SPEND,
    LIMIT_PRO_QUESTIONS,
    LIMIT_PRO_PHOTOS,
    LIMIT_PRO_SPEND,
    LIMIT_PREMIUM_QUESTIONS,
    LIMIT_PREMIUM_PHOTOS,
    LIMIT_PREMIUM_SPEND;

    /**
     * Quale limite si tocca: le domande al coach (il secchio del giorno, o i messaggi in chat della settimana del
     * Gratuito), le foto (il secchio del giorno, o le foto del mese del Gratuito), la spesa (il tetto in euro del giorno,
     * della settimana o del mese del piano, e il tetto in token del giorno). Tre e non otto, di proposito: la pagina «App»
     * dice per piano quale limite si tocca, e quale periodo lo dice il registro ({@code AI request refused: ...}).
     */
    public enum Limit {
        QUESTIONS, PHOTOS, SPEND
    }

    /**
     * Il contatore di un limite toccato da chi vive questo piano, o null per chi non ne ha uno da contare: un admin
     * «Senza limiti» non tocca i limiti di un piano.
     */
    public static UsedFeature limitOf(PlanInForce plan, Limit limit) {
        if (plan == null || plan == PlanInForce.UNLIMITED || limit == null) {
            return null;
        }
        return valueOf("LIMIT_" + plan.name() + "_" + limit.name());
    }
}
