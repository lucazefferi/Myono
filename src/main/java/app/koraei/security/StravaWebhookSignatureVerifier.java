package app.koraei.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Authenticates Strava webhook POSTs before any payload is trusted.
 *
 * <p>Strava signs the exact request body with HMAC-SHA256. The signature header has the form
 * {@code t=<unix-seconds>,v1=<hex-hmac>} and the signed bytes are {@code timestamp + "." + rawBody}.
 * The body must therefore be verified before Jackson parses it: re-serialising JSON can change
 * whitespace or key order and would verify bytes Strava never sent.
 *
 * <p>A five-minute timestamp window prevents a captured valid request from being replayed forever.
 * An absent signing secret fails closed; manual Strava sync still works, but push events are refused
 * until the deployment is configured.
 */
@Component
public class StravaWebhookSignatureVerifier {

    static final long MAX_SKEW_SECONDS = 300;
    private static final String HMAC_SHA256 = "HmacSHA256";

    private final byte[] signingSecret;

    public StravaWebhookSignatureVerifier(
            @Value("${app.strava.webhook-signing-secret:}") String signingSecret) {
        this.signingSecret = signingSecret == null
                ? new byte[0]
                : signingSecret.getBytes(StandardCharsets.UTF_8);
    }

    /** Verifies a signature against the current wall clock. */
    public boolean verify(String signatureHeader, byte[] rawBody) {
        return verify(signatureHeader, rawBody, Instant.now().getEpochSecond());
    }

    /** Package-visible clock seam keeps replay-window tests deterministic. */
    boolean verify(String signatureHeader, byte[] rawBody, long nowEpochSecond) {
        if (signingSecret.length == 0 || signatureHeader == null || rawBody == null) {
            return false;
        }

        Signature signature = parse(signatureHeader);
        if (signature == null
                || signature.timestamp() < nowEpochSecond - MAX_SKEW_SECONDS
                || signature.timestamp() > nowEpochSecond + MAX_SKEW_SECONDS) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(signingSecret, HMAC_SHA256));
            mac.update((signature.timestamp() + ".").getBytes(StandardCharsets.UTF_8));
            byte[] expected = mac.doFinal(rawBody);
            byte[] received = HexFormat.of().parseHex(signature.hexDigest());
            return MessageDigest.isEqual(expected, received);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    private static Signature parse(String header) {
        String timestamp = null;
        String digest = null;
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            if ("t".equals(pair[0])) {
                timestamp = pair[1];
            } else if ("v1".equals(pair[0])) {
                digest = pair[1];
            }
        }
        if (timestamp == null || digest == null || digest.length() != 64) {
            return null;
        }
        try {
            return new Signature(Long.parseLong(timestamp), digest);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private record Signature(long timestamp, String hexDigest) {
    }
}
