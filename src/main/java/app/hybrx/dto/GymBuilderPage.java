package app.hybrx.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Quello che la pagina del builder delle schede mostra prima di chiedere la proposta (04/10): i sette
 * giorni della settimana dopo, gli avvisi sui giorni prima di una seduta dura, e cosa sa già Hybrx.
 *
 * @param days     da lunedì a domenica, la settimana dopo
 * @param warnings un avviso per ogni giorno di palestra possibile il giorno prima di una seduta dura
 * @param facts    le righe di «Cosa sa già Hybrx»
 */
public record GymBuilderPage(List<Day> days, List<Warning> warnings, Facts facts) {

    /**
     * Un giorno, come lo vede la sua casella.
     *
     * @param id      il valore che torna dal modulo ({@code DayOfWeek.name()})
     * @param label   il nome corto, nella lingua di chi guarda («mar»)
     * @param name    il nome intero, per le frasi («martedì»)
     * @param date    la data della settimana dopo
     * @param window  quando può allenarsi quel giorno, da «Stile di vita e orari» («19–21»), o null
     * @param other   la disciplina di un'altra seduta già in calendario quel giorno, o null
     * @param picked  spuntato quando la pagina si apre: c'è già una palestra in calendario quel giorno
     */
    public record Day(String id, String label, String name, LocalDate date, String window, SportType other,
            boolean picked) {
    }

    /**
     * La palestra un giorno prima di una seduta dura: la regola che il server usa già per riorganizzare
     * la settimana ({@code WeekRearranger.GYM_BEFORE_HARD}), detta prima di scegliere.
     *
     * @param id       il giorno della palestra, come {@link Day#id}
     * @param gymDay   il suo nome intero
     * @param hardDay  il nome intero del giorno dopo
     * @param kind     che seduta dura è, per la frase (ripetute, lungo)
     */
    public record Warning(String id, String gymDay, String hardDay, SessionKind kind) {
    }

    /**
     * Le righe di «Cosa sa già Hybrx»: quello che lo scrittore delle schede legge già, detto all'atleta
     * perché lo possa correggere prima di spendere una interazione.
     *
     * @param age          gli anni, o null
     * @param weightKg     il peso del profilo, o null
     * @param goals        quanti obiettivi ha
     * @param hours        se ha compilato «Stile di vita e orari»
     * @param otherSports  le altre discipline dichiarate
     * @param openInjuries quanti infortuni aperti
     * @param cards        quante schede ha già
     */
    public record Facts(Integer age, BigDecimal weightKg, int goals, boolean hours, List<SportType> otherSports,
            int openInjuries, int cards) {
    }
}
