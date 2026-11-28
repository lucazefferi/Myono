package app.myono.service.push;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Le chiavi delle notifiche, dalle variabili d'ambiente (27/11): un PEM PKCS#8 (la .p8 di Apple, la chiave del service
 * account di Google), scritto in chiaro o in base64 - su Railway una variabile su più righe è scomoda. Mai nel registro.
 */
final class PushKeys {

    private PushKeys() {
    }

    /** Il testo della variabile, decodificato se è base64; com'era se è già un PEM o un JSON. */
    static String plain(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.strip();
        if (trimmed.startsWith("-----BEGIN") || trimmed.startsWith("{")) {
            return trimmed;
        }
        try {
            return new String(Base64.getMimeDecoder().decode(trimmed), StandardCharsets.UTF_8).strip();
        } catch (IllegalArgumentException notBase64) {
            return trimmed;
        }
    }

    /** La chiave privata di un PEM PKCS#8, dell'algoritmo dato ({@code EC} per Apple, {@code RSA} per Google). */
    static PrivateKey privateKey(String pem, String algorithm) throws java.security.GeneralSecurityException {
        String body = pem.replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replaceAll("\\s+", "");
        return KeyFactory.getInstance(algorithm).generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
    }

    /** Base64 per un JWT: per indirizzi, senza riempimento. */
    static String url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String url(String text) {
        return url(text.getBytes(StandardCharsets.UTF_8));
    }
}
