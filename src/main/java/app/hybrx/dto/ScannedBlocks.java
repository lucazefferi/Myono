package app.hybrx.dto;

/**
 * Quello che si e' letto dalla foto di una scheda a blocchi, prima che arrivi alla pagina (09/10).
 *
 * <p>Come {@link ScannedSchedule}: un fallimento e' un valore, non un'eccezione, e la foto non si tiene. A differenza
 * della palestra, qui non si crea niente: il modulo riempie la pagina dei blocchi, e la scheda nasce quando l'atleta
 * preme «Salva».
 *
 * @param form       il nome e i blocchi letti, scritti come li scrive la pagina; null quando non c'e' niente
 * @param messageKey la chiave della frase che dice perche' non c'e' niente; null quando c'e'
 */
public record ScannedBlocks(PlanBlocksForm form, String messageKey) {

    public static ScannedBlocks read(PlanBlocksForm form) {
        return new ScannedBlocks(form, null);
    }

    public static ScannedBlocks unavailable(String messageKey) {
        return new ScannedBlocks(null, messageKey);
    }

    /** Vero quando il modello ha risposto e c'e' almeno un blocco da mostrare. */
    public boolean isRead() {
        return messageKey == null && form != null && !form.getBlocks().isEmpty();
    }
}
