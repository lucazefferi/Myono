package app.myono.dto;

/**
 * What happened when a meal was logged: it went in, or it did not and why.
 *
 * <p>Until 02/10 it also carried the coach's sentence about the meal, written by the model in the same
 * reply as the figures and shown once under the log. Luca took it out: <i>«Elimina questo commento
 * automatico che parte a ogni caricamento di un pasto [...] dovrebbe costare meno a noi in token. Se
 * utente vuole un commento clicca il bottone "come sto andando"»</i> - every meal paid for the sentence
 * and for the second check that read it. The record stays because «nothing went wrong» and «why it
 * went wrong» are still two answers ({@code docs/DECISIONI.md} 2026-10-02).
 *
 * @param errorKey i18n key for why nothing was logged; null when the meal went in
 */
public record MealLogged(String errorKey) {

    public static MealLogged failed(String errorKey) {
        return new MealLogged(errorKey);
    }

    public static MealLogged ok() {
        return new MealLogged(null);
    }
}
