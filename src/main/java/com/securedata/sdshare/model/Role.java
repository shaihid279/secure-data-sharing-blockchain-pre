package com.securedata.sdshare.model;

public enum Role {
    DATA_OWNER("Data Owner"),
    AUTHORIZED_USER("Authorized User"),
    ADMIN("Administrator");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}