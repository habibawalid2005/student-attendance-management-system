package database;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Verifies encoded hashes produced by {@link PasswordHasher} without changing that class. */
public final class PasswordHashVerifier {
    private static final String FORMAT_ID = "pbkdf2-sha256";
    private static final int MAX_ITERATIONS = 10_000_000;

    private PasswordHashVerifier() {
    }

    /** Returns whether the supplied password matches a PasswordHasher hash. */
    public static boolean verify(String password, String encodedHash) throws GeneralSecurityException {
        if (password == null || password.isBlank() || encodedHash == null) {
            return false;
        }

        String[] parts = encodedHash.split("\\$", -1);
        if (parts.length != 5 || !parts[0].isEmpty() || !FORMAT_ID.equals(parts[1])) {
            return false;
        }

        final int iterations;
        final byte[] salt;
        final byte[] expectedHash;
        try {
            iterations = Integer.parseInt(parts[2]);
            salt = Base64.getDecoder().decode(parts[3]);
            expectedHash = Base64.getDecoder().decode(parts[4]);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (iterations < 1 || iterations > MAX_ITERATIONS || salt.length < 16 || expectedHash.length != 32) {
            Arrays.fill(salt, (byte) 0);
            Arrays.fill(expectedHash, (byte) 0);
            return false;
        }

        char[] passwordChars = password.toCharArray();
        PBEKeySpec keySpec = new PBEKeySpec(passwordChars, salt, iterations, expectedHash.length * 8);
        try {
            byte[] actualHash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(keySpec)
                    .getEncoded();
            try {
                return MessageDigest.isEqual(expectedHash, actualHash);
            } finally {
                Arrays.fill(actualHash, (byte) 0);
            }
        } finally {
            keySpec.clearPassword();
            Arrays.fill(passwordChars, '\0');
            Arrays.fill(salt, (byte) 0);
            Arrays.fill(expectedHash, (byte) 0);
        }
    }
}
