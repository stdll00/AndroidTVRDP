package com.stdll00.androidtvrdp;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** One connected session. Only the RDP callback writes from a worker thread. */
final class LatencyLog {
    private long started;
    private long startedAt;
    private boolean hud;
    private long rttCount;
    private long rttTotal;
    private long rttMax;
    private long draws;
    private long drawTotalNs;
    private long drawMaxNs;
    private int width;
    private int height;

    void start(boolean showLatency) {
        startedAt = System.currentTimeMillis();
        started = SystemClock.elapsedRealtime();
        hud = showLatency;
    }

    // Keep early network reports from connection negotiation as well.
    synchronized void networkRtt(long millis) {
        if (millis >= 0) {
            rttCount++;
            rttTotal += millis;
            rttMax = Math.max(rttMax, millis);
        }
    }

    void drawn(long nanos, int w, int h) {
        width = w;
        height = h;
        draws++;
        drawTotalNs += nanos;
        drawMaxNs = Math.max(drawMaxNs, nanos);
    }

    synchronized void finish(Profiles profiles, Profiles.Profile p, String decoder, boolean mic, boolean camera) {
        if (started == 0) {
            return;
        }
        long duration = Math.max(1, SystemClock.elapsedRealtime() - started);
        started = 0;
        try {
            JSONObject entry = new JSONObject()
                    .put("time", startedAt).put("durationMs", duration)
                    .put("desktopHeight", p.resolution.height).put("width", width).put("height", height)
                    .put("mode", p.mode.name())
                    .put("inputFirst", p.inputFirst && p.mode != ConnectionMode.SHADOW_VIEW).put("avc420", p.avc420).put("decoder", decoder)
                    .put("sound", p.sound && !p.mode.shadow()).put("mic", mic).put("camera", camera)
                    .put("holdSelect", p.holdSelect).put("hudAtStart", hud)
                    .put("rttCount", rttCount).put("draws", draws);
            if (rttCount > 0) {
                entry.put("rttAvgMs", (double) rttTotal / rttCount).put("rttMaxMs", rttMax);
            }
            if (draws > 0) {
                entry.put("drawAvgMs", drawTotalNs / 1e6 / draws).put("drawMaxMs", drawMaxNs / 1e6);
            }
            profiles.appendHistory(p, entry);
        } catch (JSONException ignored) {
            // A malformed diagnostic must never prevent disconnect.
        }
    }

    private static String metric(Context c, JSONObject entry, String prefix, long count) {
        if (count == 0) {
            return c.getString(R.string.no_samples);
        }
        return c.getString(R.string.latency_metric, entry.optDouble(prefix + "AvgMs"),
                entry.optDouble(prefix + "MaxMs"), count);
    }

    static String describe(Context c, JSONObject entry) {
        Resolution requested = Resolution.load(entry);
        ConnectionMode mode;
        try {
            mode = ConnectionMode.valueOf(entry.optString("mode", "RDP"));
        } catch (IllegalArgumentException ignored) {
            return c.getString(R.string.no_samples);
        }
        String size = c.getString(mode.label);
        long draws = entry.optLong("draws");
        if (mode.shadow()) {
            if (draws > 0) {
                size += " · " + entry.optInt("width") + "×" + entry.optInt("height");
            }
        } else {
            size += " · " + requested.label;
        }
        if (!mode.shadow() && draws > 0 && (requested.width != entry.optInt("width") || requested.height != entry.optInt("height"))) {
            size += " → " + entry.optInt("width") + "×" + entry.optInt("height");
        }
        String time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(new Date(entry.optLong("time")));
        List<String> flags = new ArrayList<>();
        if (entry.optBoolean("inputFirst")) flags.add(c.getString(R.string.input_short));
        if (entry.optBoolean("avc420")) flags.add(entry.has("decoder")
                ? "AVC420 (" + entry.optString("decoder") + ")" : c.getString(R.string.avc_requested));
        if (entry.optBoolean("sound")) flags.add(c.getString(R.string.sound_short));
        if (entry.optBoolean("mic")) flags.add(c.getString(R.string.mic));
        if (entry.optBoolean("camera")) flags.add(c.getString(R.string.camera));
        if (entry.optBoolean("holdSelect")) flags.add(c.getString(R.string.hold_short));
        if (entry.optBoolean("hudAtStart")) flags.add("HUD");
        long duration = Math.max(1, entry.optLong("durationMs"));
        return c.getString(R.string.history_item, size, time, duration / 1000,
                flags.isEmpty() ? c.getString(R.string.none_enabled) : String.join(" · ", flags),
                metric(c, entry, "rtt", entry.optLong("rttCount")), metric(c, entry, "draw", draws),
                draws * 1000.0 / duration);
    }
}
