package app.myono.dto;

import java.math.BigDecimal;
import java.util.List;

import app.myono.model.SportType;

/**
 * Quello che la pagina del builder delle schede mostra prima di chiedere la proposta (04/10): quante volte a settimana
 * propone, e cosa sa già Myono. Fino al 14/10 c'erano i sette giorni della settimana dopo da spuntare, con gli avvisi
 * sui giorni prima di una seduta dura; Luca li ha tolti (<i>«togli selezione dei giorni e lascia solo quante volte a
 * settimana»</i>): i giorni li sceglie Myono, con le stesse regole - fino al 28/11 una funzione di Java, da allora il coach che progetta
 * le schede, che riceve la settimana riga per riga ({@code GymBuilder.week}).
 *
 * @param times quante volte a settimana, già scelto quando la pagina si apre: le palestre già in calendario la
 *              settimana dopo, o tre
 * @param facts le righe di «Cosa sa già Myono»
 */
public record GymBuilderPage(int times, Facts facts) {

    /**
     * Le righe di «Cosa sa già Myono»: quello che lo scrittore delle schede legge già, detto all'atleta
     * perché lo possa correggere prima di spendere una interazione.
     *
     * @param age          gli anni, o null
     * @param weightKg     il peso del profilo, o null
     * @param goals        quanti obiettivi ha
     * @param otherSports  le altre discipline dichiarate
     * @param openInjuries quanti infortuni aperti
     * @param cards        quante schede ha già
     */
    public record Facts(Integer age, BigDecimal weightKg, int goals, List<SportType> otherSports,
            int openInjuries, int cards) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Facts {
            otherSports = otherSports == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(otherSports));
        }
    }
}
