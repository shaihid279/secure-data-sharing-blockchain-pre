package com.securedata.sdshare.model;

public enum TxType {
    USER_REGISTERED("User registered"),
    USER_STATUS_CHANGED("Account status changed"),
    FILE_UPLOADED("File uploaded"),
    DEVICE_REGISTERED("Device registered"),
    FILE_DELETED("File deleted"),
    PASSWORD_CHANGED("Password changed"),
    ACCESS_EXPIRED("Access expired"),
    ACCESS_REQUESTED("Access requested"),
    ACCESS_GRANTED("Access granted"),
    ACCESS_REVOKED("Access revoked"),
    REQUEST_REJECTED("Request rejected"),
    FILE_DOWNLOADED("File downloaded"),
    ACCESS_DENIED("Access denied");

    private final String label;

    TxType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}