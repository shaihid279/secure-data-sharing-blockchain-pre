package com.securedata.sdshare.security;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigInteger;

public final class SessionKeys {

    /** The signed-in user's unwrapped PRE secret key. It lives only in server memory, for this session. */
    public static final String PRE_SECRET = "PRE_SECRET";

    public static BigInteger requireSecret(HttpSession session) {
        Object value = session.getAttribute(PRE_SECRET);
        if (value instanceof BigInteger secret) {
            return secret;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your session has expired. Please sign in again.");
    }

    private SessionKeys() {
    }
}