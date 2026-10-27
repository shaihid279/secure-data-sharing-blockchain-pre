package com.securedata.sdshare.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyTest {

    @Test
    void acceptsStrongPasswords() {
        assertTrue(PasswordPolicy.isStrong("Str0ng#Passw0rd"));
        assertTrue(PasswordPolicy.isStrong("Admin@12345!"));
    }

    @Test
    void rejectsWeakPasswords() {
        assertFalse(PasswordPolicy.isStrong(null));
        assertFalse(PasswordPolicy.isStrong("short1A!"));
        assertFalse(PasswordPolicy.isStrong("alllowercase1234!"));
        assertFalse(PasswordPolicy.isStrong("NOLOWERCASE1234!"));
        assertFalse(PasswordPolicy.isStrong("NoDigitsHere!!!"));
        assertFalse(PasswordPolicy.isStrong("NoSymbolsHere1234"));
    }
}