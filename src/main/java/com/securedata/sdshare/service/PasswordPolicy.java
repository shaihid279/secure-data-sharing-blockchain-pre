package com.securedata.sdshare.service;

public final class PasswordPolicy {

    public static final String REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^\\w\\s]).{10,64}$";
    public static final String MESSAGE = "Use 10-64 characters with upper-case, lower-case, a digit and a symbol.";

    private PasswordPolicy() {
    }

    public static boolean isStrong(String password) {
        return password != null && password.matches(REGEX);
    }
}