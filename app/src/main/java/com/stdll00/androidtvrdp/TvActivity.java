package com.stdll00.androidtvrdp;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.camera2.CameraManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Switch;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.freerdp.freerdpcore.services.LibFreeRDP;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class TvActivity extends Activity {
    private final TvUi ui = new TvUi(this);
    private static final int MEDIA_REQUEST = 21;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GameKeys keys = new GameKeys(main, new GameKeys.Sink() {
        @Override public void key(int vk, boolean down) {
            if (connection != null && request != null && request.profile.mode != ConnectionMode.SHADOW_VIEW) {
                connection.sendKey(vk, down);
            }
        }
        @Override public void menu() {
            swallowGestureRelease = true;
            showOverlay();
        }
    });
    private Profiles profiles;
    private Request request;
    private LibFreeRDP connection;
    private DesktopView desktop;
    private FrameLayout sessionView;
    private ScrollView overlay;
    private LatencyHud latencyHud;
    private boolean playing;
    private boolean editing;
    private boolean swallowGestureRelease;
    private String preferredProfile;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        profiles = new Profiles(this);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        if (state == null) {
            Profiles.Profile startup = profiles.startupProfile();
            if (startup != null) {
                connectOnLaunch(startup);
                return;
            }
        }
        showProfiles(null);
    }

    private void connectOnLaunch(Profiles.Profile profile) {
        preferredProfile = profile.id;
        // Shadow authenticates to Windows before receiving the listener certificate.
        // Always ask for an explicit Connect on the TV, even for a saved password.
        if (profile.mode.shadow() || profile.pin.isEmpty()) {
            connectPrompt(profile);
            return;
        }
        char[] password = profile.tlsOnly ? new char[0] : profiles.password(profile);
        if (password == null || (!profile.tlsOnly && password.length == 0)) {
            connectPrompt(profile);
            return;
        }
        // Camera and microphone access is selected separately for each session.
        request = new Request(profile, password, false, false, false);
        startConnection();
    }

    private void showProfiles(String message) {
        if (isFinishing()) {
            return;
        }
        editing = false;
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        if (attributes.preferredDisplayModeId != 0) {
            attributes.preferredDisplayModeId = 0;
            getWindow().setAttributes(attributes);
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(0);
        List<Profiles.Profile> saved = profiles.list();
        LinearLayout page = ui.screen(true);
        LinearLayout list = ui.column();
        ScrollView scroll = ui.scroll(list);
        scroll.setFillViewport(true);
        list.setGravity(Gravity.CENTER_VERTICAL);
        int width = Math.round(getResources().getDisplayMetrics().widthPixels * 0.405f);
        page.addView(scroll, new LinearLayout.LayoutParams(width, 0, 1));
        ui.gap(list, 10);
        list.addView(ui.title(getString(saved.isEmpty() ? R.string.welcome : R.string.desktops),
                saved.isEmpty() ? 38 : 32));
        if (saved.isEmpty()) {
            ui.gap(list, 12);
            TextView intro = ui.text(getString(R.string.intro), 18, TvUi.MUTED);
            intro.setLineSpacing(ui.dp(3), 1);
            list.addView(intro);
        }
        if (!TextUtils.isEmpty(message)) {
            ui.gap(list, 12);
            list.addView(ui.text(message, 16, TvUi.DANGER));
        }
        View focus = null;
        for (Profiles.Profile profile : saved) {
            ui.gap(list, focus == null ? 18 : 10);
            View connect = ui.profile(list, profile, profiles.startsOnLaunch(profile),
                    () -> connectPrompt(profile), () -> options(profile), () -> edit(profile));
            if (focus == null || profile.id.equals(preferredProfile)) {
                focus = connect;
            }
        }
        ui.gap(list, saved.isEmpty() ? 18 : 6);
        LinearLayout actions = ui.actions(list);
        Button add = ui.button(actions, R.string.add, R.drawable.ic_plus, () -> edit(null));
        ui.gap(list, 16);
        ui.hints(page);
        (focus == null ? add : focus).requestFocus();
    }

    private final class SessionOptions {
        private final Profiles.Profile draft = new Profiles.Profile();
        private final Button mode, resolution;
        private final Switch inputFirst, avc420, sound, showLatency, logLatency, alternate, startOnLaunch;

        SessionOptions(LinearLayout parent, Profiles.Profile original) {
            if (original != null) {
                draft.resolution = original.resolution;
                draft.mode = original.mode;
                draft.sessionId = original.sessionId;
            } else if (Resolution.isUhd(getWindowManager().getDefaultDisplay().getMode())) {
                draft.resolution = Resolution.UHD;
            }
            mode = ui.button(parent, R.string.connection_mode, R.drawable.ic_pc, this::chooseMode);
            resolution = ui.button(parent, R.string.resolution, R.drawable.ic_pc, null);
            resolution.setText(resolutionLabel(draft));
            resolution.setOnClickListener(view -> chooseResolution(draft, resolution));
            ui.gap(parent, 7);
            inputFirst = ui.toggle(parent, R.string.input_first, original != null && original.inputFirst);
            avc420 = ui.toggle(parent, R.string.avc, original != null && original.avc420);
            sound = ui.toggle(parent, R.string.sound, original == null || original.sound);
            showLatency = ui.toggle(parent, R.string.hud, original != null && original.showLatency);
            logLatency = ui.toggle(parent, R.string.log_latency, original == null || original.logLatency);
            alternate = ui.toggle(parent, R.string.hold, original != null && original.holdSelect);
            startOnLaunch = ui.toggle(parent, R.string.startup, original != null && profiles.startsOnLaunch(original));
            refreshMode();
        }

        private void refreshMode() {
            boolean shadow = draft.mode.shadow();
            mode.setText(draft.mode.describe(TvActivity.this, draft.sessionId));
            resolution.setEnabled(!shadow);
            resolution.setText(shadow ? getString(R.string.shadow_size) : resolutionLabel(draft));
            sound.setEnabled(!shadow);
            inputFirst.setEnabled(draft.mode != ConnectionMode.SHADOW_VIEW);
            startOnLaunch.setText(shadow ? R.string.shadow_start : R.string.startup);
        }

        private void chooseMode() {
            LinearLayout choices = ui.column();
            choices.setPadding(ui.dp(22), ui.dp(18), ui.dp(22), ui.dp(18));
            choices.addView(ui.title(getString(R.string.connection_mode), 22));
            AlertDialog dialog = new AlertDialog.Builder(TvActivity.this).setView(ui.scroll(choices)).create();
            Button selected = null;
            for (ConnectionMode choice : ConnectionMode.values()) {
                Button button = ui.button(choices, choice.label, 0, () -> {
                    dialog.dismiss();
                    if (choice.shadow()) {
                        chooseSession(choice);
                    } else {
                        draft.mode = choice;
                        refreshMode();
                    }
                });
                if (draft.mode == choice) {
                    selected = button;
                }
            }
            dialog.show();
            dialog.getWindow().setBackgroundDrawable(ui.box(0xff161425, 0, 16));
            if (selected != null) {
                selected.requestFocus();
            }
        }

        private void chooseSession(ConnectionMode choice) {
            LinearLayout form = ui.column();
            form.setPadding(ui.dp(22), ui.dp(18), ui.dp(22), ui.dp(18));
            form.addView(ui.title(getString(choice.label), 22));
            ui.gap(form, 10);
            form.addView(ui.text(getString(R.string.session_help), 16, TvUi.MUTED));
            ui.gap(form, 12);
            EditText id = ui.field(form, R.string.session_id,
                    draft.sessionId == 0 ? "" : Long.toString(draft.sessionId), InputType.TYPE_CLASS_NUMBER);
            AlertDialog dialog = new AlertDialog.Builder(TvActivity.this).setView(ui.scroll(form)).create();
            Button apply = ui.button(form, R.string.use_session, 0, () -> {
                long session = ConnectionMode.parseSession(value(id));
                if (session == 0) {
                    id.setError(getString(R.string.bad_session));
                    id.requestFocus();
                    return;
                }
                draft.sessionId = session;
                draft.mode = choice;
                refreshMode();
                dialog.dismiss();
            });
            ui.linkFields(new EditText[] {id}, apply, apply);
            dialog.show();
            dialog.getWindow().setBackgroundDrawable(ui.box(0xff161425, 0, 16));
            id.requestFocus();
        }

        boolean validFor(boolean tlsOnly) {
            if (draft.mode.shadow() && tlsOnly) {
                Toast.makeText(TvActivity.this, R.string.shadow_nla, Toast.LENGTH_LONG).show();
                mode.requestFocus();
                return false;
            }
            return true;
        }

        void linkSave(Button save) {
            // ScrollView may consume a Down press to finish scrolling the final row.
            for (View item : new View[] {mode, resolution, inputFirst, avc420, sound, showLatency,
                    logLatency, alternate, startOnLaunch}) {
                item.setOnKeyListener((view, code, event) -> {
                    if (code != KeyEvent.KEYCODE_DPAD_LEFT
                            && !(view == startOnLaunch && code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                        return false;
                    }
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        save.requestFocus();
                    }
                    return true;
                });
            }
        }

        void save(Profiles.Profile p) {
            p.mode = draft.mode;
            p.sessionId = draft.mode.shadow() ? draft.sessionId : 0;
            p.resolution = draft.resolution;
            p.inputFirst = inputFirst.isChecked();
            p.avc420 = avc420.isChecked();
            p.sound = sound.isChecked();
            p.showLatency = showLatency.isChecked();
            p.logLatency = logLatency.isChecked();
            p.holdSelect = alternate.isChecked();
            profiles.save(p);
            profiles.setStartOnLaunch(p, startOnLaunch.isChecked());
        }
    }

    private void options(Profiles.Profile profile) {
        editing = true;
        preferredProfile = profile.id;
        LinearLayout page = ui.screen(false);
        LinearLayout body = ui.body(page, getString(R.string.options_for, profile.label));
        SessionOptions settings = new SessionOptions(ui.pane(body, R.string.options), profile);
        ui.gap(body, 24);
        LinearLayout history = ui.pane(body, R.string.history);
        history.addView(ui.text(getString(R.string.history_help), 15, TvUi.MUTED));
        ui.gap(history, 10);
        LinearLayout entries = ui.column();
        history.addView(entries);
        JSONArray recent = profiles.history(profile);
        for (int i = 0; i < recent.length(); i++) {
            JSONObject entry = recent.optJSONObject(i);
            if (entry != null) {
                ui.historyItem(entries, LatencyLog.describe(this, entry));
            }
        }
        LinearLayout actions = ui.actions(page);
        Button save = ui.button(actions, R.string.save, 0, () -> {
            if (!settings.validFor(profile.tlsOnly)) {
                return;
            }
            settings.save(profile);
            showProfiles(null);
        });
        ui.button(actions, R.string.back, R.drawable.ic_back, () -> showProfiles(null));
        TextView empty = ui.text(getString(R.string.history_empty), 16, TvUi.WHITE);
        if (entries.getChildCount() == 0) {
            entries.addView(empty);
        } else {
            Button clear = ui.button(actions, R.string.history_clear, 0, null);
            clear.setOnClickListener(v -> confirm(getString(R.string.history_clear),
                    getString(R.string.history_confirm), () -> {
                        profiles.clearHistory(profile);
                        entries.removeAllViews();
                        entries.addView(empty);
                        clear.setVisibility(View.GONE);
                        save.requestFocus();
                    }));
        }
        settings.linkSave(save);
        settings.mode.requestFocus();
    }

    private void edit(Profiles.Profile original) {
        editing = true;
        if (original != null) {
            preferredProfile = original.id;
        }
        LinearLayout page = ui.screen(false);
        LinearLayout body = ui.body(page, original == null ? getString(R.string.add)
                : getString(R.string.edit, original.label));
        LinearLayout details = ui.pane(body, R.string.details);
        ui.gap(body, 24);
        LinearLayout options = ui.pane(body, R.string.options);
        Profiles.Profile p = original == null ? new Profiles.Profile() : new Profiles.Profile(original.id);
        EditText label = ui.field(details, R.string.name, original == null ? "" : original.label,
                InputType.TYPE_CLASS_TEXT);
        EditText host = ui.field(details, R.string.host, original == null ? "" : original.host,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText port = ui.field(details, R.string.port, original == null ? "3389" : Integer.toString(original.port),
                InputType.TYPE_CLASS_NUMBER);
        EditText user = ui.field(details, R.string.username, original == null ? "" : original.user,
                InputType.TYPE_CLASS_TEXT);
        EditText domain = ui.field(details, R.string.domain, original == null ? "" : original.domain,
                InputType.TYPE_CLASS_TEXT);
        SessionOptions settings = new SessionOptions(options, original);
        Switch tls = ui.toggle(options, R.string.tls, original != null && original.tlsOnly);
        LinearLayout actions = ui.actions(page);
        Button save = ui.button(actions, R.string.save, 0, () -> {
            p.host = value(host).toLowerCase(Locale.ROOT);
            if (p.host.startsWith("[") && p.host.endsWith("]")) {
                p.host = p.host.substring(1, p.host.length() - 1);
            }
            if (!validHost(p.host)) {
                host.setError(getString(R.string.bad_host));
                host.requestFocus();
                return;
            }
            try {
                p.port = Integer.parseInt(value(port));
                if (p.port < 1 || p.port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                port.setError(getString(R.string.bad_port));
                port.requestFocus();
                return;
            }
            p.label = value(label).isEmpty() ? p.host : value(label);
            p.domain = value(domain);
            p.user = value(user);
            p.tlsOnly = tls.isChecked();
            if (!settings.validFor(p.tlsOnly)) {
                return;
            }
            if (!p.tlsOnly && p.user.isEmpty()) {
                user.setError(getString(R.string.bad_user));
                user.requestFocus();
                return;
            }
            if (original != null) {
                if (p.sameAccount(original)) {
                    p.pin = original.pin;
                } else {
                    profiles.forget(original);
                    profiles.clearHistory(original);
                }
            }
            settings.save(p);
            preferredProfile = p.id;
            showProfiles(null);
        });
        if (original != null) {
            ui.button(options, R.string.forget, 0, () -> {
                profiles.forget(original);
                Toast.makeText(this, R.string.forgot, Toast.LENGTH_SHORT).show();
            });
            ui.button(options, R.string.reset, 0, () -> confirm(getString(R.string.reset_title),
                getString(R.string.reset_help), () -> {
                    original.pin = "";
                    profiles.save(original);
                    profiles.forget(original);
                    showProfiles(getString(R.string.reset_done));
                }));
            ui.button(options, R.string.delete, 0, () -> confirm(getString(R.string.delete_title, original.label),
                getString(R.string.delete_help), () -> {
                    profiles.delete(original);
                    showProfiles(null);
                }));
        }
        ui.button(actions, R.string.back, R.drawable.ic_back, () -> showProfiles(null));
        ui.linkFields(new EditText[] {label, host, port, user, domain}, settings.mode, save);
        label.requestFocus();
    }

    private static boolean validHost(String host) {
        if (!host.contains(":")) {
            return host.matches("[a-z0-9](?:[a-z0-9.-]{0,251}[a-z0-9])?");
        }
        try {
            // A literal containing a colon does not require DNS.
            return host.matches("[0-9a-f:.]+") && java.net.InetAddress.getByName(host) != null;
        } catch (java.net.UnknownHostException e) {
            return false;
        }
    }

    private static String value(EditText field) {
        return field.getText().toString().trim();
    }

    private void confirm(String title, String message, Runnable action) {
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.proceed), (ignored, which) -> action.run()).show();
        ui.styleDialog(dialog);
    }

    private String resolutionLabel(Profiles.Profile profile) {
        return getString(R.string.resolution) + "    " + getString(profile.resolution.description);
    }

    private void chooseResolution(Profiles.Profile profile, Button button) {
        LinearLayout choices = ui.column();
        choices.setPadding(ui.dp(22), ui.dp(18), ui.dp(22), ui.dp(18));
        choices.addView(ui.title(getString(R.string.resolution), 22));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(choices).create();
        Button selected = null;
        for (Resolution option : Resolution.values()) {
            Button choice = ui.button(choices, option.description, 0, () -> {
                profile.resolution = option;
                button.setText(resolutionLabel(profile));
                dialog.dismiss();
            });
            if (option == profile.resolution) {
                selected = choice;
            }
        }
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(ui.box(0xff161425, 0, 16));
        if (selected != null) {
            selected.requestFocus();
        }
    }

    private void connectPrompt(Profiles.Profile profile) {
        preferredProfile = profile.id;
        editing = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout page = ui.screen(false);
        LinearLayout body = ui.body(page, getString(R.string.connect_to, profile.label));
        LinearLayout details = ui.pane(body, R.string.signin);
        ui.gap(body, 24);
        boolean shadow = profile.mode.shadow();
        LinearLayout capture = ui.pane(body, shadow ? R.string.connection_mode : R.string.capture);
        String account = profile.tlsOnly ? "" : profile.user + "  ·  ";
        String target = shadow ? profile.host + "\n" + profile.mode.describe(this, profile.sessionId)
                : profile.endpoint() + "  ·  " + profile.resolution.label;
        details.addView(ui.text(account + target, 16, TvUi.WHITE));
        ui.gap(details, 14);
        boolean saved = profiles.hasPassword(profile);
        LinearLayout credentials = ui.column();
        details.addView(credentials);
        EditText password = ui.field(credentials, R.string.password, "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (saved) {
            password.setHint(R.string.saved);
        }
        Switch remember = ui.toggle(credentials, R.string.remember, saved);
        credentials.setVisibility(profile.tlsOnly ? View.GONE : View.VISIBLE);
        details.addView(ui.text(getString(profile.tlsOnly ? R.string.test_mode : R.string.warning), 15, TvUi.MUTED));
        Switch mic = ui.toggle(capture, R.string.mic, false);
        Switch camera = ui.toggle(capture, R.string.camera, false);
        mic.setEnabled(!shadow && hasInput());
        camera.setEnabled(!shadow && hasCamera());
        if (shadow) {
            capture.removeAllViews();
            capture.addView(ui.text(getString(R.string.shadow_notice), 16, TvUi.WHITE));
        } else if (!mic.isEnabled() || !camera.isEnabled()) {
            capture.addView(ui.text(getString(R.string.disabled), 15, TvUi.MUTED));
        }
        LinearLayout actions = ui.actions(page);
        Button connect = ui.button(actions, R.string.connect, R.drawable.ic_arrow, () -> {
            CharSequence input = password.getText();
            char[] secret;
            if (input.length() == 0 && saved) {
                secret = profiles.password(profile);
            } else {
                secret = new char[input.length()];
                TextUtils.getChars(input, 0, input.length(), secret, 0);
            }
            if (!profile.tlsOnly && (secret == null || secret.length == 0)) {
                password.setError(getString(R.string.bad_password));
                password.requestFocus();
                return;
            }
            if (!remember.isChecked() && saved) {
                profiles.forget(profile);
            }
            password.getText().clear();
            request = new Request(profile, secret, remember.isChecked(), mic.isChecked(), camera.isChecked());
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            ArrayList<String> permissions = new ArrayList<>();
            if (request.mic && !permitted(Manifest.permission.RECORD_AUDIO)) {
                permissions.add(Manifest.permission.RECORD_AUDIO);
            }
            if (request.camera && !permitted(Manifest.permission.CAMERA)) {
                permissions.add(Manifest.permission.CAMERA);
            }
            if (permissions.isEmpty()) {
                startConnection();
            } else {
                requestPermissions(permissions.toArray(new String[0]), MEDIA_REQUEST);
            }
        });
        ui.button(actions, R.string.back, R.drawable.ic_back, () -> showProfiles(null));
        if (shadow) {
            connect.setId(View.generateViewId());
            remember.setNextFocusDownId(connect.getId());
        }
        ui.linkFields(new EditText[] {password}, mic.isEnabled() ? mic : camera, remember);
        if (saved || profile.tlsOnly) {
            connect.requestFocus();
        } else {
            password.requestFocus();
        }
    }

    private boolean hasInput() {
        return getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_INPUTS).length != 0;
    }

    private boolean hasCamera() {
        try {
            return getSystemService(CameraManager.class).getCameraIdList().length != 0;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean permitted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == MEDIA_REQUEST && request != null && connection == null) {
            startConnection();
        }
    }

    private LinearLayout statusPage(String message) {
        LinearLayout page = ui.screen(false);
        LinearLayout status = ui.column();
        status.setGravity(Gravity.CENTER);
        status.addView(ui.title(message, 27));
        ui.gap(status, 16);
        LinearLayout actions = ui.actions(status);
        actions.setGravity(Gravity.CENTER);
        page.addView(status, new LinearLayout.LayoutParams(-1, 0, 1));
        return actions;
    }

    private void startConnection() {
        Request current = request;
        if (current == null) {
            return;
        }
        current.mic &= permitted(Manifest.permission.RECORD_AUDIO);
        current.camera &= permitted(Manifest.permission.CAMERA);
        playing = false;
        editing = false;
        swallowGestureRelease = false;
        LinearLayout list = statusPage(getString(current.profile.mode.shadow()
                ? R.string.shadow_wait : R.string.connecting, current.profile.label));
        ui.button(list, R.string.cancel, 0, this::closeConnection).requestFocus();
        boolean benchmarkFrames = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0
                && getIntent().getBooleanExtra("rdp_benchmark_frames", false);
        desktop = new DesktopView(this, benchmarkFrames, current.uhd, current.log);
        current.benchmarkFrames = benchmarkFrames;
        try {
            if (current.camera && !LibFreeRDP.supportsCamera()) {
                current.camera = false;
                Toast.makeText(this, getString(R.string.no_camera), Toast.LENGTH_LONG).show();
            }
            connection = LibFreeRDP.connect(this, current.options(), current.inputPriority(),
                    current.profile.sessionId, current.profile.mode == ConnectionMode.SHADOW_CONTROL, current);
        } catch (RuntimeException | LinkageError error) {
            current.clearSecret();
            request = null;
            showProfiles(error instanceof LinkageError
                ? "This APK could not load its FreeRDP libraries." : error.getMessage());
        }
    }

    private void enterDesktop() {
        playing = true;
        if (request.uhd) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.preferredDisplayModeId = Resolution.uhdModeId(getWindowManager().getDefaultDisplay());
            getWindow().setAttributes(attributes);
        }
        sessionView = new FrameLayout(this);
        desktop.attachTo(sessionView);
        if (request.mic || request.camera) {
            String sensors = (request.mic ? getString(R.string.mic) : "")
                + (request.mic && request.camera ? " + " : "") + (request.camera ? getString(R.string.camera) : "");
            TextView capture = ui.text(getString(R.string.shared, sensors), 14, TvUi.WHITE);
            capture.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
            capture.setBackground(ui.box(0xeb302643, 0, 8));
            FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
            badge.setMargins(0, ui.dp(18), ui.dp(18), 0);
            sessionView.addView(capture, badge);
        }
        latencyHud = null;
        if (request.profile.showLatency) {
            showLatencyHud();
        }
        setContentView(sessionView);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        desktop.requestFocus();
        Toast.makeText(this, request.profile.holdSelect ? getString(R.string.hold_select) : getString(R.string.hold_back),
                Toast.LENGTH_SHORT).show();
    }

    private void showOverlay() {
        if (!playing || overlay != null) {
            return;
        }
        keys.release();
        LinearLayout controls = ui.column();
        controls.setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(18));
        overlay = ui.scroll(controls);
        overlay.setBackground(ui.box(0xfa141124, 0xff665779, 18));
        controls.addView(ui.title(getString(R.string.controls), 23));
        ui.gap(controls, 7);
        String summary = desktop.summary();
        if (request.profile.mode.shadow()) {
            summary = request.profile.mode.describe(this, request.profile.sessionId) + "\n" + summary;
        }
        if (request.profile.avc420) {
            String decoder = request.avcDecoder;
            summary += decoder == null ? "\n" + getString(R.string.requested) : "\nAVC420 · " + decoder;
        }
        if (request.inputPriority()) {
            summary += "\n" + getString(R.string.input_on);
        }
        controls.addView(ui.text(summary, 14, TvUi.MUTED));
        Button resume = ui.button(controls, R.string.resume, R.drawable.ic_arrow, this::resumeDesktop);
        ui.button(controls, request.profile.showLatency ? R.string.hide_latency : R.string.show_latency,
                0, this::toggleLatencyHud);
        if (request.profile.mode != ConnectionMode.SHADOW_VIEW) {
            ui.button(controls, R.string.escape, 0, () -> keys.tap(0x1B));
            ui.button(controls, R.string.enter, 0, () -> keys.tap(0x0D));
        }
        ui.button(controls, request.camera || request.mic ? R.string.stop : R.string.disconnect,
                0, this::closeConnection);
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(ui.dp(410), -2, Gravity.CENTER);
        panel.setMargins(ui.dp(24), ui.dp(22), ui.dp(24), ui.dp(22));
        sessionView.addView(overlay, panel);
        resume.requestFocus();
    }

    private void toggleLatencyHud() {
        request.profile.showLatency = !request.profile.showLatency;
        profiles.save(request.profile);
        if (request.profile.showLatency) {
            showLatencyHud();
        } else {
            sessionView.removeView(latencyHud);
            latencyHud = null;
        }
        resumeDesktop();
    }

    private void showLatencyHud() {
        latencyHud = new LatencyHud(request, desktop);
        latencyHud.setTextSize(14);
        latencyHud.setTextColor(Color.WHITE);
        latencyHud.setBackground(ui.box(0xeb141124, 0, 8));
        latencyHud.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        badge.setMargins(ui.dp(18), ui.dp(18), ui.dp(18), 0);
        sessionView.addView(latencyHud, overlay == null ? sessionView.getChildCount()
                : sessionView.indexOfChild(overlay), badge);
    }

    private record RttSample(long millis, long receivedAt) {}

    private final class LatencyHud extends TextView {
        private final Request owner;
        private final DesktopView view;
        private long lastRefresh;
        private int lastUpdates;
        private final Runnable refresh = this::refreshNumbers;

        LatencyHud(Request owner, DesktopView view) {
            super(TvActivity.this);
            this.owner = owner;
            this.view = view;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            lastRefresh = SystemClock.elapsedRealtime();
            lastUpdates = view.drawnUpdates();
            setText("RDP RTT —   ·   — updates/s");
            postDelayed(refresh, 1000);
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(refresh);
            super.onDetachedFromWindow();
        }

        private void refreshNumbers() {
            long now = SystemClock.elapsedRealtime();
            int updates = view.drawnUpdates();
            long updatesPerSecond = Math.round(1000.0 * (updates - lastUpdates) / (now - lastRefresh));
            RttSample sample = owner.rtt;
            String rtt = sample == null ? "—" : sample.millis() + " ms";
            if (sample != null && now - sample.receivedAt() >= 5000) {
                rtt += " (" + (now - sample.receivedAt()) / 1000 + " s ago)";
            }
            setText("RDP RTT " + rtt + "   ·   " + updatesPerSecond + " updates/s");
            lastRefresh = now;
            lastUpdates = updates;
            postDelayed(refresh, 1000);
        }
    }

    private void resumeDesktop() {
        if (overlay != null) {
            sessionView.removeView(overlay);
            overlay = null;
        }
        desktop.requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (playing && request != null) {
            int code = event.getKeyCode();
            boolean gestureKey = request.profile.holdSelect
                ? code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                : code == KeyEvent.KEYCODE_BACK;
            if (swallowGestureRelease && gestureKey) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    swallowGestureRelease = false;
                    return true;
                }
                if (event.getRepeatCount() != 0) {
                    return true;
                }
                swallowGestureRelease = false;
            }
            if (overlay == null && desktop.hasFocus()) {
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT && event.getAction() == KeyEvent.ACTION_DOWN
                        && event.getRepeatCount() == 0) {
                    desktop.benchmarkRightPress();
                }
                if (keys.event(event, request.profile.holdSelect)) {
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (overlay != null) {
            resumeDesktop();
        } else if (playing) {
            keys.tap(0x1B);
        } else if (connection != null || request != null) {
            closeConnection();
        } else if (editing) {
            showProfiles(null);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            keys.release();
        }
    }

    @Override
    protected void onStop() {
        if (connection != null) {
            closeConnection();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (connection != null || request != null) {
            closeConnection();
        }
        super.onDestroy();
    }

    private void closeConnection() {
        keys.release();
        playing = false;
        overlay = null;
        if (request != null) {
            request.cancel();
        }
        if (connection != null) {
            connection.close();
            if (!isFinishing()) {
                statusPage(getString(R.string.disconnecting));
            }
        } else {
            request = null;
            showProfiles(null);
        }
    }

    private final class Request implements LibFreeRDP.Listener {
        private final Profiles.Profile profile;
        private final boolean remember;
        private final boolean uhd;
        private final LatencyLog log;
        private boolean benchmarkFrames;
        private boolean entered;
        private char[] password;
        private boolean mic;
        private boolean camera;
        private volatile boolean cancelled;
        private volatile String accepted;
        private volatile String reason;
        private volatile String avcDecoder;
        private volatile RttSample rtt;
        private volatile CountDownLatch trustDecision;
        private AlertDialog trustDialog;

        Request(Profiles.Profile profile, char[] password, boolean remember, boolean mic, boolean camera) {
            this.profile = profile;
            this.log = profile.logLatency ? new LatencyLog() : null;
            this.password = password;
            this.remember = remember;
            this.uhd = profile.mode.shadow() ? Resolution.isUhd(getWindowManager().getDefaultDisplay().getMode())
                    : profile.resolution == Resolution.UHD;
            this.mic = mic && !profile.mode.shadow();
            this.camera = camera && !profile.mode.shadow();
        }

        boolean inputPriority() {
            return profile.inputFirst && profile.mode != ConnectionMode.SHADOW_VIEW;
        }

        String[] options() {
            // The pinned build has no AV1/AV2, so bits 0 and 1 are GFX 8 and 8.1.
            // GFX 8.1 advertises AVC420 explicitly. GFX 10+ can allow AVC444 too.
            String graphics = profile.avc420 ? "/gfx:AVC420,mask:0xfffffffc" : "/gfx:AVC420:off,AVC444:off";
            List<String> options = new ArrayList<>(Arrays.asList("androidtvrdp", "/v:" + profile.endpoint(),
                profile.tlsOnly ? "/sec:tls" : "/sec:nla",
                "/network:lan", graphics, "-themes", "-wallpaper", "-menu-anims", "-clipboard",
                "-auto-reconnect", "/log-level:WARN"));
            if (profile.mode.shadow()) {
                options.add(profile.mode.shadowArgument(profile.sessionId));
            } else {
                options.add("/size:" + profile.resolution.width + "x" + profile.resolution.height);
            }
            if (profile.sound && !profile.mode.shadow()) {
                options.add("/sound");
            }
            if (mic) {
                options.add("/microphone");
            }
            if (camera) {
                options.add("/dvc:rdpecam");
            }
            return options.toArray(new String[0]);
        }

        @Override
        public boolean verify(byte[] pem, String host, int port, int flags) {
            // FreeRDP accepts the authenticated invitation fingerprint before this callback.
            // A missing or mismatched listener certificate must never replace the normal RDP pin.
            if (profile.mode.shadow()) {
                reason = getString(R.string.shadow_cert);
                return false;
            }
            if (cancelled || flags != 0 || !profile.host.equalsIgnoreCase(host) || profile.port != port) {
                reason = getString(R.string.unexpected);
                return false;
            }
            String fingerprint;
            try {
                X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(pem));
                byte[] sha = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
                StringBuilder hex = new StringBuilder(64);
                for (byte b : sha) {
                    hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
                }
                fingerprint = hex.toString();
            } catch (Exception error) {
                reason = getString(R.string.unreadable);
                return false;
            }
            if (!profile.pin.isEmpty()) {
                boolean matches = profile.pin.equals(fingerprint);
                if (!matches) {
                    reason = getString(R.string.changed);
                } else {
                    accepted = fingerprint;
                }
                return matches;
            }
            CountDownLatch answer = new CountDownLatch(1);
            trustDecision = answer;
            main.post(() -> {
                if (cancelled || request != this || answer.getCount() == 0) {
                    answer.countDown();
                    return;
                }
                trustDialog = new AlertDialog.Builder(TvActivity.this).setTitle(getString(R.string.verify))
                    .setMessage(profile.endpoint() + "\n\n" + getString(R.string.compare) + "\n\n" + fingerprint)
                    .setNegativeButton(getString(R.string.cancel), (dialog, which) -> answer.countDown())
                    .setPositiveButton(getString(R.string.trust), (dialog, which) -> {
                        accepted = fingerprint;
                        answer.countDown();
                    }).setOnCancelListener(dialog -> answer.countDown()).show();
                ui.styleDialog(trustDialog);
            });
            try {
                if (answer.await(60, TimeUnit.SECONDS) && !cancelled && fingerprint.equals(accepted)) {
                    return true;
                }
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } finally {
                answer.countDown();
                main.post(this::dismissTrust);
            }
            reason = getString(R.string.untrusted);
            return false;
        }

        @Override
        public synchronized boolean authenticate(StringBuilder user, StringBuilder domain, StringBuilder secret) {
            // FreeRDP asks for TLS-mode credentials before checking the certificate.
            // This mode is only for the unauthenticated, loopback lab.
            if (profile.tlsOnly) {
                return !cancelled;
            }
            // Only explicit Shadow connections may start SMB authentication before RDP TLS.
            if ((!profile.mode.shadow() && accepted == null) || cancelled || password == null) {
                return false;
            }
            user.setLength(0);
            user.append(profile.user);
            domain.setLength(0);
            domain.append(profile.domain);
            secret.setLength(0);
            secret.append(password);
            return true;
        }

        @Override
        public boolean allowCamera() {
            return camera && !cancelled;
        }

        @Override
        public void resize(int w, int h) {
            desktop.resize(w, h);
        }

        @Override
        public void damage(long handle, int x, int y, int w, int h) {
            desktop.update(handle, x, y, w, h);
            if ((profile.avc420 || benchmarkFrames) && avcDecoder == null) {
                String decoder = LibFreeRDP.avc420Decoder(handle);
                if (decoder != null) {
                    avcDecoder = decoder;
                    Log.i("RdpCodec", "AVC420 decoded with " + decoder);
                }
            }
        }

        @Override
        public void networkRtt(long millis) {
            rtt = new RttSample(millis, SystemClock.elapsedRealtime());
            if (log != null) {
                log.networkRtt(millis);
            }
        }

        @Override
        public void connected() {
            if (cancelled || request != this) {
                return;
            }
            if (accepted != null) {
                profile.pin = accepted;
                profiles.save(profile);
            }
            if (remember && password != null && password.length != 0) {
                try {
                    profiles.remember(profile, password);
                } catch (Exception error) {
                    Toast.makeText(TvActivity.this, getString(R.string.save_failed), Toast.LENGTH_LONG).show();
                }
            }
            clearSecret();
            if (log != null) {
                log.start(profile.showLatency);
            }
            entered = true;
            enterDesktop();
        }

        private void finishLog() {
            if (log != null) {
                log.finish(profiles, profile, avcDecoder, mic, camera);
            }
        }

        @Override
        public void finished(String error) {
            finishLog();
            dismissTrust();
            clearSecret();
            connection = null;
            request = null;
            playing = false;
            overlay = null;
            if (!cancelled && !entered && profile.mode.shadow() && reason == null) {
                reason = getString(R.string.shadow_failed);
            }
            showProfiles(reason != null && !cancelled ? reason : error);
        }

        void cancel() {
            finishLog();
            cancelled = true;
            CountDownLatch answer = trustDecision;
            if (answer != null) {
                answer.countDown();
            }
            clearSecret();
            dismissTrust();
        }

        void dismissTrust() {
            if (trustDialog != null) {
                trustDialog.dismiss();
                trustDialog = null;
            }
        }

        synchronized void clearSecret() {
            if (password != null) {
                Arrays.fill(password, '\0');
                password = null;
            }
        }
    }
}
