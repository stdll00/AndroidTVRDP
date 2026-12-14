package com.stdll00.androidtvrdp;

import android.content.Context;

/** Stored names are stable. Legacy profiles without a mode use normal RDP. */
enum ConnectionMode {
    RDP(R.string.mode_rdp),
    SHADOW_VIEW(R.string.mode_view),
    SHADOW_CONTROL(R.string.mode_control);

    final int label;

    ConnectionMode(int label) {
        this.label = label;
    }

    boolean shadow() {
        return this != RDP;
    }

    static long parseSession(String value) {
        if (!value.matches("[0-9]{1,10}")) {
            return 0;
        }
        long id = Long.parseLong(value);
        return id <= 0xffffffffL ? id : 0;
    }

    String describe(Context context, long session) {
        return context.getString(label) + (shadow() ? " · ID " + session : "");
    }

    String shadowArgument(long id) {
        if (!shadow() || id < 1 || id > 0xffffffffL) {
            throw new IllegalArgumentException("Invalid Windows session");
        }
        return "/shadow:" + id + (this == SHADOW_CONTROL ? ",control" : "");
    }
}
