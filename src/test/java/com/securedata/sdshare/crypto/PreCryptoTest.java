package com.securedata.sdshare.crypto;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class PreCryptoTest {

    private static final String RECIPIENT = "bob@example.com";

    @Test
    void ownerCanDecryptOwnFile() {
        PreCrypto.PreKeyPair owner = PreCrypto.generateKeyPair();
        PreCrypto.Encapsulation enc = PreCrypto.encapsulate(owner.publicKey());
        assertArrayEquals(enc.key(), PreCrypto.decapsulateOwner(enc.capsule(), owner.secret()));
    }

    @Test
    void recipientDecryptsAfterProxyReEncryption() {
        PreCrypto.PreKeyPair owner = PreCrypto.generateKeyPair();
        PreCrypto.PreKeyPair bob = PreCrypto.generateKeyPair();
        PreCrypto.Encapsulation enc = PreCrypto.encapsulate(owner.publicKey());

        PreCrypto.ReKey reKey = PreCrypto.generateReKey(owner.secret(), bob.publicKey(), RECIPIENT);
        BigInteger reEncrypted = PreCrypto.reEncrypt(enc.capsule(), reKey.reKey());

        byte[] bobKey = PreCrypto.decapsulateRecipient(reEncrypted, reKey.token(), bob.secret(), bob.publicKey(), RECIPIENT);
        assertArrayEquals(enc.key(), bobKey);
    }

    @Test
    void otherUsersAndWrongIdentitiesCannotDeriveTheKey() {
        PreCrypto.PreKeyPair owner = PreCrypto.generateKeyPair();
        PreCrypto.PreKeyPair bob = PreCrypto.generateKeyPair();
        PreCrypto.PreKeyPair eve = PreCrypto.generateKeyPair();
        PreCrypto.Encapsulation enc = PreCrypto.encapsulate(owner.publicKey());
        PreCrypto.ReKey reKey = PreCrypto.generateReKey(owner.secret(), bob.publicKey(), RECIPIENT);
        BigInteger reEncrypted = PreCrypto.reEncrypt(enc.capsule(), reKey.reKey());

        assertFalse(java.util.Arrays.equals(enc.key(),
                PreCrypto.decapsulateRecipient(reEncrypted, reKey.token(), eve.secret(), eve.publicKey(), RECIPIENT)));
        assertFalse(java.util.Arrays.equals(enc.key(),
                PreCrypto.decapsulateRecipient(reEncrypted, reKey.token(), bob.secret(), bob.publicKey(), "mallory@example.com")));
    }

    @Test
    void aesGcmDetectsTampering() {
        byte[] key = PreCrypto.encapsulate(PreCrypto.generateKeyPair().publicKey()).key();
        byte[] aad = "file.enc".getBytes(StandardCharsets.UTF_8);
        byte[] blob = AesGcm.encrypt(key, "sensor,22.5".getBytes(StandardCharsets.UTF_8), aad);
        assertEquals("sensor,22.5", new String(AesGcm.decrypt(key, blob, aad), StandardCharsets.UTF_8));
        blob[blob.length - 1] ^= 1;
        assertThrows(CryptoException.class, () -> AesGcm.decrypt(key, blob, aad));
    }

    @Test
    void keyVaultRequiresTheCorrectPassword() {
        BigInteger secret = PreCrypto.generateKeyPair().secret();
        String wrapped = KeyVault.wrap(secret, "Str0ng#Passw0rd".toCharArray());
        assertEquals(secret, KeyVault.unwrap(wrapped, "Str0ng#Passw0rd".toCharArray()));
        assertThrows(CryptoException.class, () -> KeyVault.unwrap(wrapped, "wrong-password".toCharArray()));
    }
}