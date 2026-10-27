package com.securedata.sdshare.crypto;

/** Unchecked wrapper for every cryptographic failure (tampering, wrong key, bad input). */
public class CryptoException extends RuntimeException {

    public CryptoException(String message) {
        super(message);
    }

    public CryptoException(String message, Throwable cause) {
        super(message, cause);
    }
}