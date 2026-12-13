package database;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Creates salted, deliberately expensive password hashes using JDK cryptography. */
public final class PasswordHasher {
    private static final int ITERATIONS = 600_000;
    private static final int SALT_LENGTH_BYTES = 16;
    private static final int HASH_LENGTH_BITS = 256;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    /**
     * Hashes a nonblank password with PBKDF2-HMAC-SHA256 and a fresh random salt.
     * The output includes its algorithm, work factor, salt, and derived key.
     */
    public static String hash(String password) throws GeneralSecurityException {
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("A nonblank password is required.");
        }

        byte[] salt = new byte[SALT_LENGTH_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        char[] passwordChars = password.toCharArray();
        PBEKeySpec keySpec = new PBEKeySpec(passwordChars, salt, ITERATIONS, HASH_LENGTH_BITS);
        try {
            byte[] derivedKey = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(keySpec)
                    .getEncoded();
            try {
                return "$pbkdf2-sha256$" + ITERATIONS + "$"
                        + Base64.getEncoder().withoutPadding().encodeToString(salt) + "$"
                        + Base64.getEncoder().withoutPadding().encodeToString(derivedKey);
            } finally {
                Arrays.fill(derivedKey, (byte) 0);
            }
        } finally {
            keySpec.clearPassword();
            Arrays.fill(passwordChars, '\0');
            Arrays.fill(salt, (byte) 0);
        }
    }
}
