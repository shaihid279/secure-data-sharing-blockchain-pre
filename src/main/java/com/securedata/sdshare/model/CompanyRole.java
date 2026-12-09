package com.securedata.sdshare.model;

public enum CompanyRole {
    HEAD("Company head"), EMPLOYEE("Employee");

    private final String label;

    CompanyRole(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}