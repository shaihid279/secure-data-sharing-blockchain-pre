package com.securedata.sdshare.model;

public enum AlertType {
    LOGIN_FAILED("Failed sign-in"),
    LOGIN_UNKNOWN_ACCOUNT("Sign-in attempt for an unknown account"),
    LOGIN_LOCKED_ATTEMPT("Sign-in attempt on a locked account"),
    LOGIN_DISABLED_ATTEMPT("Sign-in attempt on a disabled account"),
    ACCOUNT_LOCKED("Account locked"),
    LOGIN_SUCCESS("Successful sign-in"),
    NEW_IP_LOGIN("Sign-in from a new IP address"),
    UNAUTHORIZED_DOWNLOAD("Unauthorized download attempt"),
    FORBIDDEN_PAGE("Forbidden page access"),
    INVALID_DEVICE_KEY("Invalid device key"),
    BLOCKED_REQUEST_ATTEMPT("Request from a blocked user"),
    REQUESTER_BLOCKED("Requester blocked automatically");

    private final String label;

    AlertType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
} 