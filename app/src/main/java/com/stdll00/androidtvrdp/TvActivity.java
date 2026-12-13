package com.stdll00.androidtvrdp;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.freerdp.freerdpcore.services.LibFreeRDP;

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
    private static final int ACCENT = 0xffa8dfff;
    private static final int MEDIA_REQUEST = 21;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GameKeys keys = new GameKeys(main, new GameKeys.Sink() {
        @Override public void key(int vk, boolean down) {
            if (connection != null) {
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
    private LinearLayout overlay;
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
        if (profile.pin.isEmpty()) {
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

    private int dp(int size) {
        return Math.round(getResources().getDisplayMetrics().density * size);
    }

    private LinearLayout column() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        return list;
    }

    private TextView text(String value, int sp) {
        TextView item = new TextView(this);
        item.setText(value);
        item.setTextColor(Color.WHITE);
        item.setTextSize(sp);
        item.setPadding(0, dp(6), 0, dp(6));
        return item;
    }

    private LinearLayout page(String title) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff111a29);
        LinearLayout list = column();
        list.setPadding(dp(44), dp(24), dp(44), dp(28));
        scroll.addView(list);
        setContentView(scroll);
        list.addView(text(title, 28));
        return list;
    }

    private Button button(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(new ColorStateList(
            new int[][] { { android.R.attr.state_focused }, {} },
            new int[] { Color.BLACK, Color.WHITE }));
        button.setBackgroundTintList(new ColorStateList(
            new int[][] { { android.R.attr.state_focused }, {} },
            new int[] { ACCENT, 0xff28374d }));
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        parent.addView(button);
        return button;
    }

    private CheckBox check(LinearLayout parent, String label, boolean checked) {
        CheckBox control = new CheckBox(this);
        control.setText(label);
        control.setChecked(checked);
        control.setFocusable(true);
        control.setOnFocusChangeListener((view, focused) ->
            view.setBackgroundColor(focused ? 0xff354d67 : Color.TRANSPARENT));
        parent.addView(control);
        return control;
    }

    private EditText field(LinearLayout parent, String label, String value, int type) {
        EditText field = new EditText(this);
        field.setHint(label);
        field.setText(value);
        field.setInputType(type);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setSelectAllOnFocus(true);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        parent.addView(field);
        return field;
    }

    private void showProfiles(String message) {
        if (isFinishing()) {
            return;
        }
        editing = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(0);
        LinearLayout list = page("Remote desktops");
        if (message != null && !message.isEmpty()) {
            list.addView(text(message, 17));
        }
        Button focus = null;
        for (Profiles.Profile profile : profiles.list()) {
            Button connect = button(list, "Connect to " + profile.label, () -> connectPrompt(profile));
            button(list, "Edit " + profile.label, () -> edit(profile));
            if (focus == null || profile.id.equals(preferredProfile)) {
                focus = connect;
            }
        }
        Button add = button(list, "Add a connection", () -> edit(null));
        (focus == null ? add : focus).requestFocus();
    }

    private void edit(Profiles.Profile original) {
        editing = true;
        LinearLayout list = page(original == null ? "Add a connection" : "Edit " + original.label);
        Profiles.Profile p = original == null ? new Profiles.Profile() : new Profiles.Profile(original.id);
        EditText label = field(list, "Connection name", original == null ? "" : original.label, InputType.TYPE_CLASS_TEXT);
        EditText host = field(list, "PC hostname or IP address", original == null ? "" : original.host,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText port = field(list, "Port", original == null ? "3389" : Integer.toString(original.port),
                InputType.TYPE_CLASS_NUMBER);
        EditText user = field(list, "Username", original == null ? "" : original.user, InputType.TYPE_CLASS_TEXT);
        EditText domain = field(list, "Domain (optional)", original == null ? "" : original.domain,
                InputType.TYPE_CLASS_TEXT);
        CheckBox quality = check(list, "1080p desktop (default is 720p)", original != null && original.quality);
        CheckBox avc420 = check(list, "H.264 AVC420 (experimental)", original != null && original.avc420);
        CheckBox inputFirst = check(list, "Prioritize remote input (experimental)",
                original != null && original.inputFirst);
        CheckBox sound = check(list, "Play PC audio on the TV", original == null || original.sound);
        CheckBox alternate = check(list, "Hold Select to open session controls", original != null && original.holdSelect);
        CheckBox tls = check(list, "TLS-only server (local test servers)", original != null && original.tlsOnly);
        CheckBox startOnLaunch = check(list, "Connect to this PC when the app starts",
                original != null && profiles.startsOnLaunch(original));
        button(list, "Save connection", () -> {
            p.host = value(host).toLowerCase(Locale.ROOT);
            if (p.host.startsWith("[") && p.host.endsWith("]")) {
                p.host = p.host.substring(1, p.host.length() - 1);
            }
            if (!validHost(p.host)) {
                host.setError("Enter a hostname, IPv4 or IPv6 address.");
                host.requestFocus();
                return;
            }
            try {
                p.port = Integer.parseInt(value(port));
                if (p.port < 1 || p.port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                port.setError("Enter a port from 1 to 65535.");
                port.requestFocus();
                return;
            }
            p.label = value(label).isEmpty() ? p.host : value(label);
            p.domain = value(domain);
            p.user = value(user);
            p.quality = quality.isChecked();
            p.avc420 = avc420.isChecked();
            p.inputFirst = inputFirst.isChecked();
            p.sound = sound.isChecked();
            p.holdSelect = alternate.isChecked();
            p.tlsOnly = tls.isChecked();
            if (!p.tlsOnly && p.user.isEmpty()) {
                user.setError("Enter the remote account username.");
                user.requestFocus();
                return;
            }
            if (original != null) {
                p.showLatency = original.showLatency;
                if (p.sameAccount(original)) {
                    p.pin = original.pin;
                } else {
                    profiles.forget(original);
                }
            }
            profiles.save(p);
            profiles.setStartOnLaunch(p, startOnLaunch.isChecked());
            preferredProfile = p.id;
            showProfiles(null);
        });
        if (original != null) {
            button(list, "Forget saved password", () -> {
                profiles.forget(original);
                Toast.makeText(this, "Saved password removed", Toast.LENGTH_SHORT).show();
            });
            button(list, "Reset server certificate", () -> confirm("Reset server certificate?",
                "Compare the server fingerprint again on your next connection.", () -> {
                    original.pin = "";
                    profiles.save(original);
                    profiles.forget(original);
                    showProfiles("Server trust reset.");
                }));
            button(list, "Delete connection", () -> confirm("Delete " + original.label + "?",
                "This removes the profile and its saved credentials.", () -> {
                    profiles.delete(original);
                    showProfiles(null);
                }));
        }
        button(list, "Back to connections", () -> showProfiles(null));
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
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue", (ignored, which) -> action.run()).show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }

    private void connectPrompt(Profiles.Profile profile) {
        preferredProfile = profile.id;
        editing = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout list = page("Connect to " + profile.label);
        boolean saved = profiles.hasPassword(profile);
        EditText password = field(list, saved ? "Leave blank to use saved password" : "Password", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        CheckBox remember = check(list, "Remember password on this TV", saved);
        if (profile.tlsOnly) {
            password.setVisibility(View.GONE);
            remember.setVisibility(View.GONE);
            list.addView(text("TLS test mode uses no account credentials.", 15));
        } else {
            list.addView(text("Anyone who can access the TV app can use a saved login.", 15));
        }
        CheckBox mic = check(list, "Send TV microphone to the PC for this session", false);
        CheckBox camera = check(list, "Send TV camera to the PC for this session", false);
        mic.setEnabled(hasInput());
        camera.setEnabled(hasCamera());
        if (!mic.isEnabled() || !camera.isEnabled()) {
            list.addView(text("Unavailable capture devices are disabled.", 15));
        }
        Button connect = button(list, "Connect", () -> {
            CharSequence input = password.getText();
            char[] secret;
            if (input.length() == 0 && saved) {
                secret = profiles.password(profile);
            } else {
                secret = new char[input.length()];
                TextUtils.getChars(input, 0, input.length(), secret, 0);
            }
            if (!profile.tlsOnly && (secret == null || secret.length == 0)) {
                password.setError("Enter the password for this account.");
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
        button(list, "Back to connections", () -> showProfiles(null));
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
        LinearLayout list = page("Connecting to " + current.profile.label);
        button(list, "Cancel", this::closeConnection).requestFocus();
        boolean benchmarkFrames = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0
                && getIntent().getBooleanExtra("rdp_benchmark_frames", false);
        desktop = new DesktopView(this, benchmarkFrames);
        current.benchmarkFrames = benchmarkFrames;
        try {
            if (current.camera && !LibFreeRDP.supportsCamera()) {
                current.camera = false;
                Toast.makeText(this, "Camera forwarding is unavailable in this build.", Toast.LENGTH_LONG).show();
            }
            connection = LibFreeRDP.connect(this, current.options(), current.profile.inputFirst, current);
        } catch (RuntimeException | LinkageError error) {
            current.clearSecret();
            request = null;
            showProfiles(error instanceof LinkageError
                ? "This APK could not load its FreeRDP libraries." : error.getMessage());
        }
    }

    private void enterDesktop() {
        playing = true;
        sessionView = new FrameLayout(this);
        sessionView.addView(desktop, new FrameLayout.LayoutParams(-1, -1));
        if (request.mic || request.camera) {
            String sensors = (request.mic ? "Microphone" : "")
                + (request.mic && request.camera ? " + " : "") + (request.camera ? "Camera" : "");
            TextView capture = text(sensors + " permitted for this session", 14);
            capture.setPadding(dp(12), dp(5), dp(12), dp(5));
            capture.setBackgroundColor(0xff26364d);
            FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
            badge.setMargins(0, dp(18), dp(18), 0);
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
        Toast.makeText(this, request.profile.holdSelect ? "Hold Select for controls" : "Hold Back for controls",
                Toast.LENGTH_SHORT).show();
    }

    private void showOverlay() {
        if (!playing || overlay != null) {
            return;
        }
        keys.release();
        overlay = column();
        overlay.setPadding(dp(26), dp(18), dp(26), dp(18));
        overlay.setBackgroundColor(0xff111a29);
        overlay.addView(text("Session controls", 22));
        String summary = desktop.summary();
        if (request.profile.avc420) {
            String decoder = request.avcDecoder;
            summary += decoder == null ? "\nAVC420 requested" : "\nAVC420 · " + decoder;
        }
        if (request.profile.inputFirst) {
            summary += "\nInput priority enabled";
        }
        overlay.addView(text(summary, 14));
        Button resume = button(overlay, "Resume", this::resumeDesktop);
        button(overlay, request.profile.showLatency ? "Hide latency display" : "Show latency display",
                this::toggleLatencyHud);
        button(overlay, "Send Escape", () -> keys.tap(0x1B));
        button(overlay, "Send Enter", () -> keys.tap(0x0D));
        button(overlay, request.camera || request.mic
            ? "Stop capture and disconnect" : "Disconnect", this::closeConnection);
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(dp(400), -2, Gravity.CENTER);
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
        latencyHud.setBackgroundColor(0xdc111a29);
        latencyHud.setPadding(dp(8), dp(4), dp(8), dp(4));
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        badge.setMargins(dp(18), dp(18), dp(18), 0);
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
                page("Disconnecting…");
            }
        } else {
            request = null;
            showProfiles(null);
        }
    }

    private final class Request implements LibFreeRDP.Listener {
        private final Profiles.Profile profile;
        private final boolean remember;
        private boolean benchmarkFrames;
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
            this.password = password;
            this.remember = remember;
            this.mic = mic;
            this.camera = camera;
        }

        String[] options() {
            // The pinned build has no AV1/AV2, so bits 0 and 1 are GFX 8 and 8.1.
            // GFX 8.1 advertises AVC420 explicitly. GFX 10+ can allow AVC444 too.
            String graphics = profile.avc420 ? "/gfx:AVC420,mask:0xfffffffc" : "/gfx:AVC420:off,AVC444:off";
            List<String> options = new ArrayList<>(Arrays.asList("androidtvrdp", "/v:" + profile.endpoint(),
                profile.tlsOnly ? "/sec:tls" : "/sec:nla", profile.quality ? "/size:1920x1080" : "/size:1280x720",
                "/network:lan", graphics, "-themes", "-wallpaper", "-menu-anims", "-clipboard",
                "-auto-reconnect", "/log-level:WARN"));
            if (profile.sound) {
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
            if (cancelled || flags != 0 || !profile.host.equalsIgnoreCase(host) || profile.port != port) {
                reason = "Unexpected server endpoint.";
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
                reason = "The server certificate could not be read.";
                return false;
            }
            if (!profile.pin.isEmpty()) {
                boolean matches = profile.pin.equals(fingerprint);
                if (!matches) {
                    reason = "Server certificate changed. Verify it with the PC before resetting trust in Edit.";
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
                trustDialog = new AlertDialog.Builder(TvActivity.this).setTitle("Verify the PC")
                    .setMessage(profile.endpoint() + "\n\nCompare the SHA-256 fingerprint on the PC.\n\n" + fingerprint)
                    .setNegativeButton("Cancel", (dialog, which) -> answer.countDown())
                    .setPositiveButton("Trust matching fingerprint", (dialog, which) -> {
                        accepted = fingerprint;
                        answer.countDown();
                    }).setOnCancelListener(dialog -> answer.countDown()).show();
                trustDialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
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
            reason = "The server fingerprint was not confirmed.";
            return false;
        }

        @Override
        public synchronized boolean authenticate(StringBuilder user, StringBuilder domain, StringBuilder secret) {
            // FreeRDP asks for TLS-mode credentials before checking the certificate.
            // This mode is only for the unauthenticated, loopback lab.
            if (profile.tlsOnly) {
                return !cancelled;
            }
            if (accepted == null || cancelled || password == null) {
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
                    Toast.makeText(TvActivity.this, "Could not remember the password.", Toast.LENGTH_LONG).show();
                }
            }
            clearSecret();
            enterDesktop();
        }

        @Override
        public void finished(String error) {
            dismissTrust();
            clearSecret();
            connection = null;
            request = null;
            playing = false;
            overlay = null;
            showProfiles(reason != null && !cancelled ? reason : error);
        }

        void cancel() {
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
