package com.stdll00.androidtvrdp;

import android.view.Display;

import org.json.JSONObject;

enum Resolution {
    HD(1280, 720, "720p", R.string.low),
    FULL_HD(1920, 1080, "1080p", R.string.high),
    UHD(3840, 2160, "4K", R.string.uhd);

    final int width;
    final int height;
    final String label;
    final int description;

    Resolution(int width, int height, String label, int description) {
        this.width = width;
        this.height = height;
        this.label = label;
        this.description = description;
    }

    static Resolution load(JSONObject data) {
        int height = data.optInt("desktopHeight", 0);
        for (Resolution option : values()) {
            if (option.height == height) {
                return option;
            }
        }
        return data.optBoolean("quality") ? FULL_HD : HD;
    }

    static boolean isUhd(Display.Mode mode) {
        return mode.getPhysicalWidth() >= UHD.width && mode.getPhysicalHeight() >= UHD.height;
    }

    static int uhdModeId(Display display) {
        Display.Mode current = display.getMode();
        if (isUhd(current)) {
            return current.getModeId();
        }
        Display.Mode best = null;
        for (Display.Mode mode : display.getSupportedModes()) {
            if (isUhd(mode) && (best == null || mode.getRefreshRate() > best.getRefreshRate())) {
                best = mode;
            }
        }
        return best == null ? 0 : best.getModeId();
    }
}
