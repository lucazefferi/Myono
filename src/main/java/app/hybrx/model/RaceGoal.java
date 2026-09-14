package app.hybrx.model;

import java.util.Locale;
import java.util.Optional;
import java.util.Arrays;

/**
 * La gara per cui si sta preparando un ciclo, e quindi la matematica con cui si prepara.
 *
 * <p>Tre valori e non dodici, deliberatamente. <i>"Maratona e Hyrox rappresentano il banco di prova
 * perfetto per l'algoritmo, perché richiedono una gestione spietata del volume e incastri
 * millimetrici tra meccanica di corsa e forza pura."</i> La mezza sta con la maratona perché e' la
 * stessa aritmetica con numeri piu' piccoli — volume settimanale, progressione del lungo, soglia —
 * mentre Hyrox e' un'altra materia: la corsa compromessa non si allena allungando il lungo.
 *
 * <p>Separato da {@link AthleteGoal}, che dice cosa l'atleta vuole in generale e vive da sempre nel
 * profilo. Questo dice per quale gara, con quale data, c'e' un ciclo aperto adesso — un atleta che ha
 * spuntato MARATHON fra i suoi obiettivi non ha per questo un blocco di preparazione in corso, e i
 * due non vanno confusi: il primo e' un'inclinazione, il secondo e' un contratto con una data.
 *
 * <p>Insieme chiuso come {@link SportType} e {@link SupportedLanguage}, e per lo stesso motivo: il
 * valore arriva da un modulo, e validarlo contro un vocabolario fisso vuol dire che uno inatteso puo'
 * solo essere ignorato, mai salvato e mai rimandato indietro.
 */
public enum RaceGoal {

    /** 42,195 km. Il lungo della domenica e' il piano; tutto il resto lo protegge. */
    MARATHON(Family.ENDURANCE),

    /** 21,097 km. Stessa forma, scala piu' corta, meno settimane di scarico. */
    HALF_MARATHON(Family.ENDURANCE),

    /**
     * Otto chilometri di corsa spezzati da otto stazioni di forza.
     *
     * <p>La difficolta' non e' correre un chilometro ne' spingere una slitta, e' correre il
     * chilometro DOPO la slitta. Per questo e' una famiglia a se': un piano che tratta la corsa e la
     * palestra come due discipline separate nella stessa settimana allena due sport, non questo.
     */
    HYROX(Family.HYBRID);

    /**
     * Due matematiche, non tre.
     *
     * <p>Serve a non scrivere {@code if (goal == MARATHON || goal == HALF_MARATHON)} in ogni punto
     * che deve decidere: quella riga, ripetuta, e' il posto esatto in cui una quarta gara di
     * endurance verrebbe dimenticata.
     */
    public enum Family { ENDURANCE, HYBRID }

    private final Family family;

    RaceGoal(Family family) {
        this.family = family;
    }

    public Family family() {
        return family;
    }

    public boolean isEndurance() {
        return family == Family.ENDURANCE;
    }

    /** La chiave nel bundle: {@code cycle.goal.marathon} e le sue sorelle. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Dal modulo al valore, e niente se non e' uno dei tre.
     *
     * <p>{@link Optional} e non un valore di ripiego: qui non esiste una gara ragionevole da
     * assumere. Un ciclo aperto su una gara sbagliata sarebbe peggio di un ciclo non aperto.
     */
    public static Optional<RaceGoal> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(goal -> goal.name().equals(trimmed)).findFirst();
    }
}
