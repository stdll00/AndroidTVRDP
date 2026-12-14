package com.stdll00.androidtvrdp;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class Profiles {
    private static final String STARTUP_PROFILE = "startup-profile";

    static final class Profile {
        final String id;
        String label = "";
        String host = "";
        int port = 3389;
        String domain = "";
        String user = "";
        String pin = "";
        Resolution resolution = Resolution.HD;
        ConnectionMode mode = ConnectionMode.RDP;
        long sessionId;
        boolean avc420;
        boolean inputFirst;
        boolean showLatency;
        boolean logLatency = true;
        boolean sound = true;
        boolean holdSelect;
        boolean tlsOnly;

        Profile() {
            this(UUID.randomUUID().toString());
        }

        Profile(String id) {
            this.id = id;
        }

        String endpoint() {
            return (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
        }

        boolean sameAccount(Profile other) {
            return other != null && host.equals(other.host) && port == other.port
                && user.equals(other.user) && domain.equals(other.domain) && tlsOnly == other.tlsOnly;
        }

        byte[] associatedData() throws JSONException {
            return new JSONArray().put(1).put(id).put(host).put(port).put(user)
                .put(domain).put(tlsOnly).toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    private final SharedPreferences records;

    Profiles(Context context) {
        records = context.getSharedPreferences("profiles", Context.MODE_PRIVATE);
    }

    List<Profile> list() {
        List<Profile> profiles = new ArrayList<>();
        for (String key : records.getAll().keySet()) {
            if (!key.startsWith("profile-")) {
                continue;
            }
            try {
                JSONObject data = new JSONObject(records.getString(key, ""));
                Profile p = new Profile(key.substring("profile-".length()));
                p.label = data.getString("label");
                p.host = data.getString("host");
                p.port = data.getInt("port");
                p.user = data.getString("user");
                p.domain = data.getString("domain");
                p.pin = data.optString("pin");
                p.resolution = Resolution.load(data);
                p.avc420 = data.optBoolean("avc420");
                p.inputFirst = data.optBoolean("inputFirst");
                p.showLatency = data.optBoolean("showLatency");
                p.logLatency = data.optBoolean("logLatency", true);
                p.sound = data.optBoolean("sound", true);
                p.holdSelect = data.optBoolean("holdSelect");
                p.tlsOnly = data.optBoolean("tlsOnly");
                p.mode = ConnectionMode.valueOf(data.optString("mode", "RDP"));
                if (p.mode.shadow()) {
                    p.sessionId = ConnectionMode.parseSession(data.optString("sessionId"));
                    if (p.sessionId == 0 || p.tlsOnly || p.user.isEmpty()) {
                        continue;
                    }
                }
                profiles.add(p);
            } catch (JSONException | IllegalArgumentException ignored) {
                // Ignore a damaged profile record.
            }
        }
        profiles.sort(Comparator.comparing(profile -> profile.label, String.CASE_INSENSITIVE_ORDER));
        return profiles;
    }

    void save(Profile p) {
        try {
            JSONObject data = new JSONObject()
                .put("label", p.label).put("host", p.host).put("port", p.port)
                .put("user", p.user).put("domain", p.domain).put("pin", p.pin)
                .put("mode", p.mode.name()).put("sessionId", p.sessionId)
                .put("desktopHeight", p.resolution.height).put("avc420", p.avc420).put("inputFirst", p.inputFirst)
                .put("sound", p.sound).put("logLatency", p.logLatency)
                .put("showLatency", p.showLatency).put("holdSelect", p.holdSelect).put("tlsOnly", p.tlsOnly);
            records.edit().putString("profile-" + p.id, data.toString()).apply();
        } catch (JSONException e) {
            throw new IllegalArgumentException("Invalid profile", e);
        }
    }

    JSONArray history(Profile p) {
        try {
            return new JSONArray(records.getString("latency-" + p.id, "[]"));
        } catch (JSONException ignored) {
            return new JSONArray();
        }
    }

    void appendHistory(Profile p, JSONObject entry) {
        JSONArray previous = history(p);
        JSONArray recent = new JSONArray().put(entry);
        for (int i = 0; i < previous.length() && recent.length() < 20; i++) {
            JSONObject item = previous.optJSONObject(i);
            if (item != null) {
                recent.put(item);
            }
        }
        records.edit().putString("latency-" + p.id, recent.toString()).apply();
    }

    void clearHistory(Profile p) {
        records.edit().remove("latency-" + p.id).apply();
    }

    boolean hasPassword(Profile p) {
        return records.contains("secret-" + p.id);
    }

    Profile startupProfile() {
        String id = records.getString(STARTUP_PROFILE, null);
        if (id != null) {
            for (Profile profile : list()) {
                if (profile.id.equals(id)) {
                    return profile;
                }
            }
        }
        return null;
    }

    boolean startsOnLaunch(Profile profile) {
        return profile.id.equals(records.getString(STARTUP_PROFILE, null));
    }

    void setStartOnLaunch(Profile profile, boolean enabled) {
        if (enabled) {
            records.edit().putString(STARTUP_PROFILE, profile.id).apply();
        } else if (startsOnLaunch(profile)) {
            records.edit().remove(STARTUP_PROFILE).apply();
        }
    }

    void delete(Profile p) {
        forget(p);
        SharedPreferences.Editor edit = records.edit().remove("profile-" + p.id).remove("latency-" + p.id);
        if (startsOnLaunch(p)) {
            edit.remove(STARTUP_PROFILE);
        }
        edit.apply();
    }

    void forget(Profile p) {
        records.edit().remove("secret-" + p.id).commit();
        try {
            keystore().deleteEntry("rdp-" + p.id);
        } catch (Exception ignored) {
            // The encrypted record has already been removed.
        }
    }

    void remember(Profile p, char[] password) throws Exception {
        KeyStore store = keystore();
        String alias = "rdp-" + p.id;
        SecretKey key = (SecretKey) store.getKey(alias, null);
        if (key == null) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            key = generator.generateKey();
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        cipher.updateAAD(p.associatedData());
        ByteBuffer encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password));
        byte[] clear = new byte[encoded.remaining()];
        encoded.get(clear);
        try {
            byte[] encrypted = cipher.doFinal(clear);
            byte[] iv = cipher.getIV();
            byte[] record = ByteBuffer.allocate(1 + iv.length + encrypted.length)
                .put((byte) 1).put(iv).put(encrypted).array();
            if (!records.edit().putString("secret-" + p.id,
                    Base64.encodeToString(record, Base64.NO_WRAP)).commit()) {
                throw new GeneralSecurityException("Could not store the secret");
            }
        } finally {
            Arrays.fill(clear, (byte) 0);
            if (encoded.hasArray()) {
                Arrays.fill(encoded.array(), (byte) 0);
            }
        }
    }

    char[] password(Profile p) {
        String saved = records.getString("secret-" + p.id, null);
        if (saved == null) {
            return null;
        }
        try {
            byte[] record = Base64.decode(saved, Base64.NO_WRAP);
            if (record.length < 29 || record[0] != 1) {
                throw new GeneralSecurityException("Invalid secret format");
            }
            SecretKey key = (SecretKey) keystore().getKey("rdp-" + p.id, null);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, record, 1, 12));
            cipher.updateAAD(p.associatedData());
            byte[] clear = cipher.doFinal(record, 13, record.length - 13);
            try {
                CharBuffer chars = StandardCharsets.UTF_8.decode(ByteBuffer.wrap(clear));
                char[] result = new char[chars.remaining()];
                chars.get(result);
                if (chars.hasArray()) {
                    Arrays.fill(chars.array(), '\0');
                }
                return result;
            } finally {
                Arrays.fill(clear, (byte) 0);
            }
        } catch (Exception e) {
            forget(p);
            return null;
        }
    }

    private static KeyStore keystore() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        return keyStore;
    }
}
