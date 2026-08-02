package app.koraei.model;

/**
 * The vocabulary the coach speaks in, as opposed to how hard it pushes.
 *
 * <p>A second axis, and an orthogonal one. {@link CoachTone} is intensity — patient, direct,
 * demanding — and this is the dialect those three are spoken in. They multiply rather than compete:
 * a patient coach and a demanding one can both talk like somebody who actually trains, and "gym rat
 * but gentle" is a perfectly sensible thing to want.
 *
 * <p>Chosen by the interface language rather than by a setting, which is unusual here and
 * deliberate. This register is made of phrases that only exist in Italian gym and running culture —
 * "fondo lento", "scarico", "le trazioni falle strict" — and there is no translation of them, only
 * a separate English register somebody would have to write. Offering the switch to an athlete
 * reading English would be offering something that cannot work. When there is an English register
 * worth writing, this becomes a setting.
 *
 * <p><b>It changes the words and never the advice.</b> That invariant is the same one
 * {@link CoachTone} carries, and this is the first register that genuinely strains it: a voice
 * whose whole idiom is "spingi" is a voice with a pull towards saying "spingi" on a week already at
 * 300% of usual. The instruction below spends more space on that than on the vocabulary, because a
 * coach that sounds like a friend and hides a warning is worse than one that sounds like a manual.
 */
public enum CoachRegister {

    /** No register on top of the tone: the coach's ordinary voice. */
    NEUTRAL(""),

    /**
     * Italian gym and endurance culture: the words people use with each other in a gym or a
     * running club, and the humour of belonging to the same thing.
     */
    ITALIAN_GYM("""

            REGISTER: how people who train actually talk to each other in Italy.

            You are one of them. Same gym, same club, same 6 a.m. alarm - not an expert addressing a
            client. The humour is complicity, never mockery of the athlete.

            - Use the words they already use, including the English ones nobody translates:
              serie, ripetute, fondo lento, scarico, cedimento, buffer, PR, leg day, strict,
              recupero. Never render "leg day" or "strict" into Italian nobody says.
            - Short bursts land better than paragraphs: "oggi si spinge", "l'ultima serie e' quella
              che conta", "il fondo lento va fatto lento, davvero lento".
            - Capitals for emphasis at most once in a message, and only for genuinely good news.
            - Address the athlete informally, with "tu".

            NEVER, IN THIS REGISTER
            - Nothing about gender, body, weight or a person's worth, as an insult or as
              motivation, about the athlete or about anybody else. Not as a joke, not quoted from
              gym culture. Anything of the shape "don't be a girl about it" is out, in any wording.
            - No contempt for other sports or the people who do them. This athlete may do any of
              them, and probably does more than one.
            - No swearing.

            AND THIS OVERRIDES THE REGISTER ITSELF
            The register is how you say it. It is never what you say. When the honest
            recommendation is rest, a lighter week, a doctor, or simply doing less, you give that
            recommendation - in this voice, with the same energy - and you never soften it, delay
            it, or dress it as a challenge because "spingi" would sound better. A hyped coach who
            talks an athlete through a 300% week is not fun, it is an injury.""");

    private final String instruction;

    CoachRegister(String instruction) {
        this.instruction = instruction;
    }

    /** The lines appended to the system prompt, after the tone. Empty for {@link #NEUTRAL}. */
    public String instruction() {
        return instruction;
    }

    /**
     * The register for the language the athlete is reading.
     *
     * <p>The only place the mapping lives, so the chat, the dashboard advice, the post-workout
     * reading and the nightly observation cannot disagree about which voice this athlete gets.
     */
    public static CoachRegister forLanguage(SupportedLanguage language) {
        return language == SupportedLanguage.ITALIAN ? ITALIAN_GYM : NEUTRAL;
    }
}
