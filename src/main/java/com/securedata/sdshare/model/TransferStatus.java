package com.securedata.sdshare.model;

public enum TransferStatus {
    PENDING_SENDER_HEAD("Waiting for the sending head", true),
    DELIVERED("Delivered to the receiving head", true),
    FORWARDED("Forwarded to an employee", false),
    KEPT("Kept by the receiving head", false),
    REJECTED_BY_SENDER_HEAD("Declined by the sending head", false),
    DECLINED_BY_RECIPIENT("Declined by the receiving head", false),
    CANCELLED("Cancelled by the sender", false);

    private final String label;
    private final boolean open;

    TransferStatus(String label, boolean open) {
        this.label = label;
        this.open = open;
    }

    public String getLabel() { return label; }

    /** True while somebody still has to act on the transfer. */
    public boolean isOpen() { return open; }
}