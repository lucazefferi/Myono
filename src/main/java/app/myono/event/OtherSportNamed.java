package app.myono.event;

import java.util.UUID;

/**
 * Un atleta ha scritto il nome di uno sport che l'app non ha («Motocross»), e nessuno ha ancora letto cosa carica.
 *
 * <p>Un evento e non una chiamata, per la stessa ragione di {@link UnreadExercisesSeen}: chi chiede cosa carica una
 * seduta ({@code NamedSports}) sta sotto agli strumenti del coach, e il lettore ({@code SportNameReader}) sta sopra al
 * client del modello. Una dipendenza diretta chiuderebbe il cerchio fra i bean. E la lettura non deve far aspettare chi
 * salva una seduta: parte dopo, in sottofondo.
 *
 * @param name il nome come l'atleta l'ha scritto, già ripulito da chi lo salva
 */
public record OtherSportNamed(UUID userId, String name) {
}
