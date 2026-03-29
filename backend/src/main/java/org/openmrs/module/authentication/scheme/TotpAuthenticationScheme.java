package org.openmrs.module.authentication.scheme;

import org.apache.commons.codec.binary.Base32;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.authentication.filter.AuthenticationFilter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.servlet.http.HttpSession;
import java.nio.ByteBuffer;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;

/**
 * Validates a 6-digit TOTP token (RFC 6238 / HOTP RFC 4226) against the
 * TOTP secret stored in the user's person attribute.
 *
 * Accepts the current 30-second window plus one window of clock drift in
 * either direction.
 */
public class TotpAuthenticationScheme {

    private static final String HMAC_ALGO       = "HmacSHA1";
    private static final int    TOTP_DIGITS     = 6;
    private static final long   TIME_STEP_SECS  = 30L;
    private static final int    ALLOWED_DRIFT   = 1;   // windows either side
    private static final String SECRET_ATTR_KEY = "authentication.totp.secret";

    /**
     * Validates the supplied token for the given user.
     *
     * @param user  the authenticated (primary factor) user
     * @param token the 6-digit token submitted by the user
     * @return true if the token is valid
     */
    public boolean validate(User user, String token) {
        if (user == null || token == null || token.length() != TOTP_DIGITS) return false;

        String secret = getUserSecret(user);
        if (secret == null || secret.isEmpty()) return false;

        byte[] key = new Base32().decode(secret.toUpperCase());
        long   counter = Instant.now().getEpochSecond() / TIME_STEP_SECS;

        for (int drift = -ALLOWED_DRIFT; drift <= ALLOWED_DRIFT; drift++) {
            if (generateTotp(key, counter + drift).equals(token)) return true;
        }
        return false;
    }

    /**
     * Marks the TOTP challenge as satisfied in the session so subsequent
     * requests are no longer intercepted by {@link AuthenticationFilter}.
     */
    public void markChallengeComplete(HttpSession session) {
        session.removeAttribute(AuthenticationFilter.AUTH_CHALLENGE_ATTR);
    }

    // -------------------------------------------------------------------------

    private String getUserSecret(User user) {
        return Context.getUserService()
            .getUserAttribute(user, SECRET_ATTR_KEY);
    }

    private String generateTotp(byte[] key, long counter) {
        try {
            byte[] msg  = ByteBuffer.allocate(8).putLong(counter).array();
            Mac    mac  = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(key, HMAC_ALGO));
            byte[] hash = mac.doFinal(msg);

            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset]     & 0x7F) << 24)
                       | ((hash[offset + 1] & 0xFF) << 16)
                       | ((hash[offset + 2] & 0xFF) <<  8)
                       |  (hash[offset + 3] & 0xFF);

            int otp = binary % (int) Math.pow(10, TOTP_DIGITS);
            return String.format("%0" + TOTP_DIGITS + "d", otp);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new RuntimeException("TOTP generation failed", e);
        }
    }
}
