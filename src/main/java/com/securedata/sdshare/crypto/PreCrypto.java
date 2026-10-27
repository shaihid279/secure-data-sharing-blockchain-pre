package com.securedata.sdshare.crypto;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Identity-bound, unidirectional and non-interactive Proxy Re-Encryption (PRE) built on
 * ElGamal over a 2048-bit safe-prime group (RFC 3526, group 14), using only java.math.BigInteger.
 *
 * Group: p = 2q + 1 (safe prime), g = 2 generates the subgroup of prime order q.
 *
 *   Key pair of user U        : secret u, public U = g^u
 *   Encrypt for owner A       : pick r, capsule Z = g^r, file key K = KDF(A^r)
 *   Owner decrypts            : K = KDF(Z^a)
 *   Re-encryption key A -> B  : pick x, X = g^x, d = H(X, B, identity(B), B^x), rk = a * d^-1 mod q
 *                               (only the Data Owner can compute it, using B's PUBLIC key)
 *   Proxy re-encrypts         : Z' = Z^rk   (the proxy never sees a, b or any file key)
 *   Recipient decrypts        : d = H(X, B, identity(B), X^b), K = KDF(Z'^d) = KDF(g^(r*a))
 *
 * The token d binds the re-encryption key to the recipient's identity (e-mail address).
 * Known limitation (documented in the report): a collusion between the proxy and the
 * recipient can recover the delegation secret of that single delegation.
 */
public final class PreCrypto {

    private static final String PRIME_HEX =
            "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74"
                    + "020BBEA63B139B22514A08798E3404DDEF9519B3CD3A431B302B0A6DF25F1437"
                    + "4FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7ED"
                    + "EE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3DC2007CB8A163BF05"
                    + "98DA48361C55D39A69163FA8FD24CF5F83655D23DCA3AD961C62F356208552BB"
                    + "9ED529077096966D670C354E4ABC9804F1746C08CA18217C32905E462E36CE3B"
                    + "E39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF695581718"
                    + "3995497CEA956AE515D2261898FA051015728E5A8AACAA68FFFFFFFFFFFFFFFF";

    public static final BigInteger P = new BigInteger(PRIME_HEX, 16);
    public static final BigInteger Q = P.subtract(BigInteger.ONE).shiftRight(1);
    public static final BigInteger G = BigInteger.TWO;

    private static final int ELEMENT_BYTES = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record PreKeyPair(BigInteger secret, BigInteger publicKey) {
    }

    /** Result of encrypting a fresh file key for an owner. */
    public record Encapsulation(BigInteger capsule, byte[] key) {
    }

    /** Re-encryption key held by the proxy, plus the public token X sent along with it. */
    public record ReKey(BigInteger reKey, BigInteger token) {
    }

    private PreCrypto() {
    }

    public static PreKeyPair generateKeyPair() {
        BigInteger secret = randomScalar();
        return new PreKeyPair(secret, G.modPow(secret, P));
    }

    public static Encapsulation encapsulate(BigInteger ownerPublic) {
        requireGroupElement(ownerPublic);
        BigInteger r = randomScalar();
        return new Encapsulation(G.modPow(r, P), kdf(ownerPublic.modPow(r, P)));
    }

    public static byte[] decapsulateOwner(BigInteger capsule, BigInteger ownerSecret) {
        requireGroupElement(capsule);
        return kdf(capsule.modPow(ownerSecret, P));
    }

    public static ReKey generateReKey(BigInteger ownerSecret, BigInteger recipientPublic, String recipientIdentity) {
        requireGroupElement(recipientPublic);
        BigInteger x = randomScalar();
        BigInteger token = G.modPow(x, P);
        BigInteger d = tokenScalar(token, recipientPublic, recipientIdentity, recipientPublic.modPow(x, P));
        BigInteger rk = ownerSecret.multiply(d.modInverse(Q)).mod(Q);
        return new ReKey(rk, token);
    }

    /** Executed by the Proxy Re-Encryption server: it only needs the capsule and the re-encryption key. */
    public static BigInteger reEncrypt(BigInteger capsule, BigInteger reKey) {
        requireGroupElement(capsule);
        return capsule.modPow(reKey, P);
    }

    public static byte[] decapsulateRecipient(BigInteger reEncryptedCapsule, BigInteger token,
                                              BigInteger recipientSecret, BigInteger recipientPublic,
                                              String recipientIdentity) {
        requireGroupElement(reEncryptedCapsule);
        requireGroupElement(token);
        BigInteger d = tokenScalar(token, recipientPublic, recipientIdentity, token.modPow(recipientSecret, P));
        return kdf(reEncryptedCapsule.modPow(d, P));
    }

    public static boolean isGroupElement(BigInteger y) {
        return y != null
                && y.compareTo(BigInteger.ONE) > 0
                && y.compareTo(P.subtract(BigInteger.ONE)) < 0
                && y.modPow(Q, P).equals(BigInteger.ONE);
    }

    public static String toHex(BigInteger value) {
        return value.toString(16);
    }

    public static BigInteger fromHex(String hex) {
        return new BigInteger(hex, 16);
    }

    private static void requireGroupElement(BigInteger y) {
        if (!isGroupElement(y)) {
            throw new CryptoException("Value is not a valid element of the PRE group");
        }
    }

    private static BigInteger randomScalar() {
        return new BigInteger(Q.bitLength() + 64, RANDOM).mod(Q.subtract(BigInteger.ONE)).add(BigInteger.ONE);
    }

    private static BigInteger tokenScalar(BigInteger token, BigInteger recipientPublic, String identity, BigInteger dh) {
        MessageDigest md = digest("SHA-512");
        md.update("SDS-PRE-TOKEN-v1".getBytes(StandardCharsets.UTF_8));
        md.update(fixed(token));
        md.update(fixed(recipientPublic));
        byte[] id = identity.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        md.update((id.length + ":").getBytes(StandardCharsets.UTF_8));
        md.update(id);
        md.update(fixed(dh));
        return new BigInteger(1, md.digest()).mod(Q.subtract(BigInteger.ONE)).add(BigInteger.ONE);
    }

    private static byte[] kdf(BigInteger groupElement) {
        MessageDigest md = digest("SHA-256");
        md.update("SDS-PRE-FILE-KEY-v1".getBytes(StandardCharsets.UTF_8));
        md.update(fixed(groupElement));
        return md.digest();
    }

    private static byte[] fixed(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] out = new byte[ELEMENT_BYTES];
        int len = Math.min(raw.length, ELEMENT_BYTES);
        System.arraycopy(raw, raw.length - len, out, ELEMENT_BYTES - len, len);
        return out;
    }

    private static MessageDigest digest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new CryptoException(algorithm + " is not available", e);
        }
    }
}