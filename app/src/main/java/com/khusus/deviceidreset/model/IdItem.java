package com.khusus.deviceidreset.model;

/**
 * One resettable device identifier and its before/after values.
 */
public final class IdItem {

    public enum Kind {
        ANDROID_ID,
        SERIAL,
        BUILD_SERIAL,
        BUILD_FINGERPRINT,
        GSF_ID,
        IMEI,
        WIFI_MAC,
        BT_MAC,
        BOOT_ID
    }

    public enum Status {
        PENDING,
        WORKING,
        SUCCESS,
        FAILED,
        SKIPPED
    }

    public final Kind kind;
    public String current;
    public String replacement;
    public Status status;
    public String note;

    public IdItem(Kind kind, String current) {
        this.kind = kind;
        this.current = current == null ? "" : current;
        this.status = Status.PENDING;
        this.note = "";
    }

    public boolean changed() {
        return status == Status.SUCCESS
                && replacement != null && !replacement.isEmpty()
                && !replacement.equals(current);
    }
}
