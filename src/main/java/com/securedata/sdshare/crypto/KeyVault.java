package com.securedata.sdshare.crypto;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Protects each user's PRE secret key at rest.
 * The secret is encrypted with AES-256-GCM under a key derived from the user's password
 * (PBKDF2-HMAC-SHA256, 210,000 iterations), so the database never holds a usable private key.
 */
public final class KeyVault {

    private static final int SALT_LENGTH = 16;
    private static final int ITERATIONS = 210_000;
    private static final byte[] AAD = "SDS-KEY-VAULT-v1".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private KeyVault() {
    }

    public static String wrap(BigInteger secret, char[] password) {
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] blob = AesGcm.encrypt(deriveKey(password, salt), secret.toByteArray(), AAD);
        byte[] out = new byte[SALT_LENGTH + blob.length];
        System.arraycopy(salt, 0, out, 0, SALT_LENGTH);
        System.arraycopy(blob, 0, out, SALT_LENGTH, blob.length);
        return Base64.getEncoder().encodeToString(out);
    }

    public static BigInteger unwrap(String wrapped, char[] password) {
        byte[] all = Base64.getDecoder().decode(wrapped);
        byte[] salt = Arrays.copyOfRange(all, 0, SALT_LENGTH);
        byte[] blob = Arrays.copyOfRange(all, SALT_LENGTH, all.length);
        return new BigInteger(AesGcm.decrypt(deriveKey(password, salt), blob, AAD));
    }

    private static byte[] deriveKey(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new CryptoException("Key derivation failed", e);
        } finally {
            spec.clearPassword();
        }
    }
}