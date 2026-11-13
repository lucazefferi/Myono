package app.myono.security;

import java.security.SecureRandom;

/**
 * Il generatore sicuro dell'applicazione, uno solo (13/11, SpotBugs DMI_RANDOM_USED_ONLY_ONCE): la chiave del «ricordami»
 * e il sale dei log ne creavano uno nuovo per un valore solo. Funzionava, ma un {@code SecureRandom} si crea una volta e
 * si tiene; e così chi ne ha bisogno in futuro ha un posto dove prenderlo.
 */
public final class Randomness {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Randomness() {
    }

    /** Tanti byte casuali quanti ne chiede, dal generatore sicuro. */
    public static byte[] bytes(int count) {
        byte[] random = new byte[count];
        RANDOM.nextBytes(random);
        return random;
    }
}
