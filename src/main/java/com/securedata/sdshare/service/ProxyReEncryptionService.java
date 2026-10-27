package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.PreCrypto;
import org.springframework.stereotype.Service;

import java.math.BigInteger;

/**
 * The Proxy Re-Encryption (PRE) server.
 * It transforms a capsule so that only the delegated recipient can open it. It receives only the
 * capsule and the re-encryption key: it never sees the Data Owner's secret key, the recipient's
 * secret key, or any file key.
 */
@Service
public class ProxyReEncryptionService {

    public BigInteger reEncrypt(BigInteger capsule, BigInteger reEncryptionKey) {
        return PreCrypto.reEncrypt(capsule, reEncryptionKey);
    }
}