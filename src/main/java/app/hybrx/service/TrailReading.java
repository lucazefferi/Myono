package app.hybrx.service;

/**
 * Come si legge un trail accanto alle corse, per ogni coach che ne parla: la chat, i riquadri della home, il voto
 * dell'allenamento. Una classe e non una frase in uno dei tre, perché un'istruzione scritta dentro a un coach raggiunge
 * quel coach e basta (src/main/java/app/hybrx/service/CLAUDE.md).
 *
 * <p>Luca, 16/10, con «Non hai fatto questo allenamento - Corsa 15/10» il giorno di un trail di 4 km e il voto
 * «Discreta»: <i>«trail running deve valere come una corsa (e deve anche considerare che il fondo e lo sforzo è
 * diverso) [...] allinea tutto»</i>. Il trail chiude la corsa in programma e conta nella settimana dal 13/10
 * ({@link app.hybrx.model.SportType#twin()}), e il voto lo paragona con le corse: al passo della strada, un trail esce
 * sempre peggio di com'è andato.
 */
final class TrailReading {

    /** Le istruzioni: dentro alle impronte dei prompt che le portano, così un cambio ritira le frasi scritte prima. */
    static final String INSTRUCTIONS = """

            TRAIL AND RUNNING
            - A TRAIL workout is a run: it counts as the run of its day in the plan and in the week,
              and it belongs in every comparison with their runs. HIKING is the same for WALKING.
            - But the ground and the climb make the same effort slower. Never judge a trail's pace one
              to one against a road run: weigh it with the heart rate at that pace and the climb, and
              compare it with their earlier trails first. A trail slower than their road pace at the
              same or a lower heart rate is not a worse session, and saying so is part of reading it.
            """;

    private TrailReading() {
    }
}
