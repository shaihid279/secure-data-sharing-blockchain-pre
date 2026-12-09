package com.securedata.sdshare.model;

public enum OrganizationType {
    GOVERNMENT("Government organization", "Government",
            "A government-issued employee ID card or appointment letter, and a letter or e-mail from an official government address."),
    LARGE_COMPANY("Large company or enterprise", "Large company",
            "An employment letter or ID card, and the company registration certificate or an official company letterhead."),
    HEALTHCARE("Hospital or healthcare institution", "Healthcare institution",
            "A staff ID card or appointment letter, and the institution's registration or licence certificate."),
    EDUCATION("University or research institute", "Education and research",
            "A staff or faculty ID card, and a letter from the institution or its official website profile page."),
    OTHER("Other registered organization", "Organization",
            "An ID card or authorisation letter, and the registration certificate of the organization.");

    private final String label;
    private final String badge;
    private final String documentHint;

    OrganizationType(String label, String badge, String documentHint) {
        this.label = label;
        this.badge = badge;
        this.documentHint = documentHint;
    }

    public String getLabel() { return label; }
    public String getBadge() { return badge; }
    public String getDocumentHint() { return documentHint; }

    public static OrganizationType parse(String value) {
        try {
            return valueOf(value == null ? "" : value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Please choose the type of your organization.");
        }
    }
}