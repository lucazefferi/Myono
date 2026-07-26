package app.koraei.service.strava;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Encrypts OAuth tokens at rest; the key itself only comes from the environment. */
@Component
public class TokenCipher {

    private static final int IV_BYTES = 12;
    private final StravaProperties properties;
    private final SecureRandom random = new SecureRandom();

    public TokenCipher(StravaProperties properties) {
        this.properties = properties;
    }

    public String encrypt(String plaintext) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Cannot encrypt provider token", e);
        }
    }

    public String decrypt(String encoded) {
        byte[] value = Base64.getDecoder().decode(encoded);
        if (value.length <= IV_BYTES) {
            throw new IllegalStateException("Invalid encrypted provider token");
        }
        byte[] iv = java.util.Arrays.copyOfRange(value, 0, IV_BYTES);
        byte[] encrypted = java.util.Arrays.copyOfRange(value, IV_BYTES, value.length);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Cannot decrypt provider token", e);
        }
    }

    private SecretKeySpec key() {
        byte[] decoded = Base64.getDecoder().decode(properties.tokenEncryptionKey());
        if (decoded.length != 32) {
            throw new IllegalStateException("STRAVA_TOKEN_ENCRYPTION_KEY must contain 32 base64-encoded bytes");
        }
        return new SecretKeySpec(decoded, "AES");
    }
}
