package app.myono.security;

import java.time.Duration;

/** Le verifiche di Cloudflare delle prove: spenta, o accesa verso un Cloudflare finto. */
public final class Turnstiles {

    private Turnstiles() {
    }

    /** Senza chiavi: la pagina non mostra il widget e ogni modulo passa, come prima del 21/11. */
    public static Turnstile off() {
        return new Turnstile("", "", "https://challenges.cloudflare.com/turnstile/v0/siteverify");
    }

    /** Accesa, con le chiavi finte, verso {@code verifyUrl}. */
    public static Turnstile at(String verifyUrl, Duration timeout) {
        return new Turnstile("chiave-pubblica-di-prova", "segreto-di-prova", verifyUrl, timeout);
    }
}
