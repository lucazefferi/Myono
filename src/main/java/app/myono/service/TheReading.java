package app.myono.service;

/**
 * Come il coach legge i dati dell'atleta, per ogni superficie che li commenta: la chat e i riquadri della home. Una
 * classe e non una frase dentro a uno dei due, perché un'istruzione scritta dentro a un coach raggiunge quel coach e
 * basta (src/main/java/app/myono/service/CLAUDE.md), ed è proprio così che le due strade si erano separate.
 *
 * <p>Davide, 22/11. Prima sugli allenamenti: con gli screenshot la chat era approfondita ma «prolissa», ripeteva i dati
 * del grafico, e con la sola distanza il commento in Home era «estremamente generico e inutile». Poi, viste le risposte
 * nuove: <i>«le logiche che abbiamo implementato per il commento sugli allenamenti [devono andare] un po' ovunque,
 * quindi anche il commento sui pasti, così come il commento in alto nella home [...] approfondire, dare consigli
 * effettivamente ragionati sull'utente e sulla sua situazione attuale»</i>, e senza banalizzare niente da nessuna parte.
 *
 * <p>La lunghezza non sta qui: la decide ogni superficie (la chat la sua, ogni riquadro la sua forma). Qui sta solo che
 * cosa vuol dire leggere.
 */
final class TheReading {

    /** Le istruzioni: dentro alle impronte dei prompt che le portano, così un cambio ritira le frasi scritte prima. */
    static final String INSTRUCTIONS = """

            READING, NOT RECITING - the same rule on every surface where you comment on their data
            - The athlete has their figures in front of them: on the screen they sent, on the workout
              page, on the card above your text. Never list them back with nothing read into them. A
              figure belongs in a sentence where it carries the reasoning: "the overall 5:27 mixes the
              first 2 km of warm-up at 6:30 with the quality work at 4:30: it was a hard session",
              "three nights under six hours before the long run: that is why the last 5 km felt heavy".
            - Go as deep as the data allows. What the figures mean together, against this athlete's
              own history and against what is generally known; why, in words; and what to do next,
              concrete and theirs. Depth is more reasoning about THEM - never more figures, never more
              words that would fit anybody else.
            - Where the data is thin, still reason from what there is - the plan against what was done,
              today against their own recent days - and say in one clause what it cannot tell. "Too
              little data" on its own is not an answer.
            - Quote a figure only as it was given to you or as it is on the screen they sent. Never
              compute one yourself (a pace, a total, a percentage): the one on their screen is the
              one they will check yours against.
            """;

    private TheReading() {
    }
}
