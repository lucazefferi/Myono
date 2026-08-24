package app.koraei.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class StravaWebhookSignatureVerifierTest {

    private static final String SECRET = "webhook-secret";
    private static final long NOW = 1_800_000_000L;
    private static final byte[] BODY = "{\"owner_id\":10}".getBytes(StandardCharsets.UTF_8);

    private final StravaWebhookSignatureVerifier verifier =
            new StravaWebhookSignatureVerifier(SECRET);

    @Test
    void acceptsAValidFreshSignatureOverTheExactRawBody() throws Exception {
        String header = signed(NOW, BODY);
        assertThat(verifier.verify(header, BODY, NOW)).isTrue();
    }

    @Test
    void rejectsAModifiedBody() throws Exception {
        String header = signed(NOW, BODY);
        byte[] changed = "{\"owner_id\":11}".getBytes(StandardCharsets.UTF_8);
        assertThat(verifier.verify(header, changed, NOW)).isFalse();
    }

    @Test
    void rejectsMissingMalformedAndWrongSignatures() throws Exception {
        assertThat(verifier.verify(null, BODY, NOW)).isFalse();
        assertThat(verifier.verify("not-a-signature", BODY, NOW)).isFalse();
        assertThat(verifier.verify("t=" + NOW + ",v1=" + "00".repeat(32), BODY, NOW)).isFalse();
    }

    @Test
    void rejectsRequestsOutsideTheFiveMinuteReplayWindow() throws Exception {
        assertThat(verifier.verify(signed(NOW - 301, BODY), BODY, NOW)).isFalse();
        assertThat(verifier.verify(signed(NOW + 301, BODY), BODY, NOW)).isFalse();
        assertThat(verifier.verify(signed(NOW - 300, BODY), BODY, NOW)).isTrue();
    }

    @Test
    void refusesEverythingWhenTheSigningSecretIsNotConfigured() throws Exception {
        var unconfigured = new StravaWebhookSignatureVerifier("");
        assertThat(unconfigured.verify(signed(NOW, BODY), BODY, NOW)).isFalse();
    }

    private static String signed(long timestamp, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
        String digest = HexFormat.of().formatHex(mac.doFinal(body));
        return "t=" + timestamp + ",v1=" + digest;
    }
}
