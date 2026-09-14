package app.hybrx.model;

import java.util.Locale;

/**
 * Che tipo di seduta è una giornata del programma.
 *
 * <p>Sette voci e non "corsa/palestra": la distinzione fra due corse non è il mezzo, è <b>cosa
 * chiedono al corpo</b>. Un lento da 10 km e 6×1000 in soglia sono due sedute che non si possono
 * scambiare di posto nella settimana, e un'applicazione che le chiama tutte e due "corsa" non ha
 * modo di saperlo — è il motivo per cui il configuratore manuale, che chiede chilometri e minuti,
 * non può scrivere un programma.
 *
 * <p>{@link #COMPROMISED} è la voce che esiste per Hyrox e per niente altro: <i>"la sfida dell'atleta
 * ibrido non è correre 8 km o spingere una slitta, ma correre 1 km a un ritmo dignitoso dopo aver
 * spinto una slitta pesantissima"</i>. Correre e spingere nella stessa settimana è cross-training;
 * correre <em>subito dopo</em> aver spinto è un'altra materia, e senza un nome proprio nessuno la
 * programma.
 */
public enum SessionKind {

    /** Il fondo facile. È la maggior parte del volume di chiunque, ed è quello che la gente taglia. */
    EASY_RUN(true),

    /** Il lungo. In maratona è il programma; tutto il resto lo protegge. */
    LONG_RUN(true),

    /** Ripetute: la seduta che si misura, con un bersaglio di passo e un recupero. */
    QUALITY(true),

    /** Corsa compromessa: frazioni di corsa alternate a stazioni. Hyrox e niente altro. */
    COMPROMISED(true),

    /** Sala pesi. */
    STRENGTH(false),

    /** Circuito metabolico a tempo. */
    METCON(false),

    /**
     * La gara.
     *
     * <p>Sta nel programma e non solo sul calendario: la settimana della gara è una settimana di
     * allenamento come le altre — due sgambate corte e il giorno — e un programma che finisce con
     * un lungo da 6 km la domenica in cui si corre la maratona è un programma che non sa perché
     * esiste. È anche l'unica seduta che non cade dove decide il generatore: cade il giorno che
     * l'atleta ha segnato.
     */
    RACE(true),

    /** Riposo, che è una seduta come le altre e va scritto come tale. */
    REST(false);

    private final boolean running;

    SessionKind(boolean running) {
        this.running = running;
    }

    /** Se contribuisce al chilometraggio settimanale. */
    public boolean isRunning() {
        return running;
    }

    public boolean isRest() {
        return this == REST;
    }

    /** La chiave nel bundle: {@code programme.kind.long_run} e le sue sorelle. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Il colore del pallino sul calendario.
     *
     * <p><i>"Un pallino magenta pieno per i lavori di intensità, un contorno azzurro per lo scarico o
     * la Zona 2."</i> Due classi e non sette: quello che l'occhio deve distinguere a colpo d'occhio è
     * <b>quanto costa</b> una giornata, non che mezzo usa. Sette colori sarebbero una legenda da
     * imparare, e nessuno impara una legenda per guardare una settimana.
     */
    public String intensityClass() {
        return switch (this) {
            case RACE, QUALITY, COMPROMISED, METCON -> "hard";
            case LONG_RUN, STRENGTH -> "moderate";
            case EASY_RUN -> "easy";
            case REST -> "rest";
        };
    }
}
