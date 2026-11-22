package app.myono.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * La pagina «App» degli admin, com'è disegnata nella cattura approvata (lotto 7 di DA-FARE §97): per cosa si usa Myono,
 * contato senza sapere chi.
 *
 * @param days       il periodo, in giorni (7, 30 o 90)
 * @param active     gli atleti attivi del periodo: chi ha aperto l'app almeno una volta
 * @param uses       gli usi di tutte le funzioni del periodo
 * @param features   le funzioni, dalla più usata
 * @param pairs      «Iniziate e finite»
 * @param devices    le aperture per dispositivo
 * @param limits     i limiti toccati, per piano
 * @param cohortFrom il primo giorno della settimana degli iscritti di «Chi torna»
 * @param cohortTo   l'ultimo
 * @param enrolled   gli iscritti di quella settimana
 * @param returning  «Chi torna»: dopo 1, 7 e 30 giorni
 * @param styles     gli stili degli attivi
 * @param accents    le palette degli attivi
 */
public record AppUsagePage(int days, long active, long uses, List<Bar> features, List<Bar> pairs, List<Bar> devices,
        List<Limits> limits, LocalDate cohortFrom, LocalDate cohortTo, long enrolled, List<Bar> returning,
        List<Bar> styles, List<Bar> accents) {

    public AppUsagePage {
        features = features == null ? null : Collections.unmodifiableList(new ArrayList<>(features));
        pairs = pairs == null ? null : Collections.unmodifiableList(new ArrayList<>(pairs));
        devices = devices == null ? null : Collections.unmodifiableList(new ArrayList<>(devices));
        limits = limits == null ? null : Collections.unmodifiableList(new ArrayList<>(limits));
        returning = returning == null ? null : Collections.unmodifiableList(new ArrayList<>(returning));
        styles = styles == null ? null : Collections.unmodifiableList(new ArrayList<>(styles));
        accents = accents == null ? null : Collections.unmodifiableList(new ArrayList<>(accents));
    }

    /**
     * Una barra: la chiave del suo nome, la riga piccola (una chiave e i suoi due numeri) e la percentuale.
     *
     * @param nameKey la chiave del nome
     * @param subKey  la chiave della riga piccola, con {@code first} e {@code second} come argomenti
     * @param first   il primo numero della riga piccola
     * @param second  il secondo, o null dove la riga ne ha uno solo
     * @param percent la percentuale, da 0 a 100
     */
    public record Bar(String nameKey, String subKey, long first, Long second, int percent) {

        /** La classe della barra, a passi di cinque: {@code fill-0} solo per lo zero, almeno {@code fill-5} se c'è. */
        public String fill() {
            if (percent <= 0) {
                return "fill-0";
            }
            return "fill-" + Math.min(100, Math.max(5, Math.round(percent / 5f) * 5));
        }
    }

    /** Un piano, e quante volte i suoi atleti hanno toccato i limiti di domande, foto e spesa. */
    public record Limits(String planKey, long questions, long photos, long spend) {

        public long total() {
            return questions + photos + spend;
        }
    }
}
