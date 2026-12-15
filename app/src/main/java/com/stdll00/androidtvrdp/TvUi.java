package com.stdll00.androidtvrdp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextClock;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Shared remote-friendly controls. Sizes use TV density and system font scaling. */
final class TvUi {
    static final int WHITE = 0xfff8f7ff;
    static final int MUTED = 0xffc2bed6;
    static final int LILAC = 0xffccb2ff;
    static final int DARK = 0xff17112c;
    static final int DANGER = 0xffffa693;
    private static final int PANEL = 0xf0211e35;
    private static final int EDGE = 0xff45405b;
    private static final int[] FOCUSED = {android.R.attr.state_focused};
    private static final int[] PRESSED = {android.R.attr.state_pressed};
    private static final int[] DISABLED = {-android.R.attr.state_enabled};
    private static final int[] DEFAULT = {};
    private final Activity activity;

    TvUi(Activity activity) {
        this.activity = activity;
    }

    int dp(int size) {
        return Math.round(activity.getResources().getDisplayMetrics().density * size);
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    void gap(LinearLayout parent, int size) {
        parent.addView(new android.widget.Space(activity), dp(size), dp(size));
    }

    TextView text(String label, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    TextView title(String label, int size) {
        TextView view = text(label, size, WHITE);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setLetterSpacing(-0.02f);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    GradientDrawable box(int color, int edge, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (edge != 0) {
            shape.setStroke(dp(edge == WHITE || edge == LILAC ? 2 : 1), edge);
        }
        return shape;
    }

    private Drawable icon(int resource, int size, ColorStateList tint) {
        Drawable image = activity.getDrawable(resource).mutate();
        image.setTintList(tint);
        image.setBounds(0, 0, dp(size), dp(size));
        return image;
    }

    private void prefix(TextView view, int drawable, int size, int color) {
        view.setCompoundDrawablesRelative(icon(drawable, size, ColorStateList.valueOf(color)), null, null, null);
        view.setCompoundDrawablePadding(dp(9));
    }

    LinearLayout screen(boolean home) {
        FrameLayout root = new FrameLayout(activity);
        ImageView background = new ImageView(activity);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        background.setImageResource(R.drawable.desktop);
        root.addView(background, MATCH_PARENT, MATCH_PARENT);
        LinearLayout page = column();
        if (!home) {
            page.setBackgroundColor(0xe3090816);
        }
        page.setPadding(dp(48), dp(24), dp(48), dp(24));
        root.addView(page, MATCH_PARENT, MATCH_PARENT);
        LinearLayout header = row();
        TextView brand = title("Android TV RDP", 19);
        prefix(brand, R.drawable.ic_logo, 29, LILAC);
        header.addView(brand, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextClock clock = new TextClock(activity);
        clock.setTextSize(17);
        clock.setTextColor(WHITE);
        header.addView(clock);
        page.addView(header);
        activity.setContentView(root);
        return page;
    }

    void hints(LinearLayout page) {
        LinearLayout hints = row();
        hint(hints, R.drawable.ic_dpad, R.string.navigate);
        hint(hints, R.drawable.ic_select, R.string.select);
        hint(hints, R.drawable.ic_back, R.string.back);
        page.addView(hints);
    }

    private void hint(LinearLayout hints, int drawable, int label) {
        TextView view = text(activity.getString(label), 14, MUTED);
        prefix(view, drawable, 18, WHITE);
        hints.addView(view);
        gap(hints, 24);
    }

    ScrollView scroll(View content) {
        ScrollView scroll = new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);
        return scroll;
    }

    LinearLayout pane(LinearLayout parent, int heading) {
        LinearLayout pane = column();
        TextView label = title(activity.getString(heading), 17);
        label.setTextColor(LILAC);
        pane.addView(label);
        gap(pane, 8);
        LinearLayout items = column();
        items.setPadding(0, 0, dp(6), 0);
        pane.addView(scroll(items), MATCH_PARENT, MATCH_PARENT);
        parent.addView(pane, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return items;
    }

    LinearLayout body(LinearLayout page, String heading) {
        gap(page, 14);
        page.addView(title(heading, 28));
        gap(page, 16);
        LinearLayout body = row();
        page.addView(body, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        gap(page, 12);
        return body;
    }

    LinearLayout actions(LinearLayout page) {
        LinearLayout bar = row();
        page.addView(bar);
        return bar;
    }

    private ColorStateList foreground(int normal) {
        return new ColorStateList(new int[][] {DISABLED, PRESSED, FOCUSED, DEFAULT},
                new int[] {0xff9993ad, DARK, DARK, normal});
    }

    private void decorate(View view, boolean input) {
        StateListDrawable background = new StateListDrawable();
        background.addState(DISABLED, box(0xaa191729, 0, 11));
        background.addState(PRESSED, box(0xffae8bec, WHITE, 11));
        background.addState(FOCUSED, input ? box(0xff302643, LILAC, 11) : box(LILAC, WHITE, 11));
        background.addState(DEFAULT, box(PANEL, EDGE, 11));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.setDefaultFocusHighlightEnabled(false);
        }
        view.setStateListAnimator(null);
        view.setBackgroundTintList(null);
        view.setBackground(background);
        view.setMinimumHeight(dp(48));
        view.setFocusable(true);
        view.setPadding(dp(15), dp(9), dp(15), dp(9));
    }

    void styleButton(Button button, int icon, int color) {
        decorate(button, false);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextSize(17);
        button.setLetterSpacing(0);
        ColorStateList tint = foreground(color);
        button.setTextColor(tint);
        if (icon != 0) {
            button.setCompoundDrawablesRelative(icon(icon, 21, tint), null, null, null);
            button.setCompoundDrawablePadding(dp(10));
        }
    }

    Button button(LinearLayout parent, int label, int icon, Runnable action) {
        Button button = new Button(activity);
        button.setText(label);
        boolean destructive = label == R.string.delete || label == R.string.stop
                || label == R.string.disconnect || label == R.string.history_clear;
        styleButton(button, icon, destructive ? DANGER : WHITE);
        if (action != null) {
            button.setOnClickListener(view -> action.run());
        }
        boolean vertical = parent.getOrientation() == LinearLayout.VERTICAL;
        if (parent.getChildCount() > 0) {
            gap(parent, vertical ? 8 : 12);
        }
        parent.addView(button, vertical ? MATCH_PARENT : WRAP_CONTENT, WRAP_CONTENT);
        return button;
    }

    void styleDialog(AlertDialog dialog) {
        dialog.getWindow().setBackgroundDrawable(box(0xff161425, EDGE, 16));
        Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        styleButton(cancel, 0, WHITE);
        styleButton(dialog.getButton(AlertDialog.BUTTON_POSITIVE), 0, WHITE);
        cancel.requestFocus();
    }

    Switch toggle(LinearLayout parent, int label, boolean checked) {
        Switch control = new Switch(activity);
        decorate(control, false);
        control.setText(label);
        control.setTextSize(16);
        control.setTextColor(foreground(WHITE));
        control.setSwitchPadding(dp(10));
        int[] on = {android.R.attr.state_checked};
        GradientDrawable track = box(WHITE, 0, 12);
        track.setSize(dp(42), dp(22));
        control.setTrackDrawable(track);
        control.setTrackTintList(new ColorStateList(new int[][] {on, DEFAULT},
                new int[] {0xff6940c7, 0xff69667d}));
        control.setSwitchMinWidth(dp(42));
        GradientDrawable thumb = box(WHITE, 0, 12);
        thumb.setSize(dp(18), dp(18));
        control.setThumbDrawable(new android.graphics.drawable.InsetDrawable(thumb, dp(2)));
        control.setThumbTintList(ColorStateList.valueOf(WHITE));
        control.setChecked(checked);
        parent.addView(control);
        gap(parent, 7);
        return control;
    }

    // Single-line fields can consume D-pad keys even when the cursor cannot move.
    void linkFields(EditText[] fields, View options, View action) {
        for (int index = 0; index < fields.length; index++) {
            EditText field = fields[index];
            View above = index > 0 ? fields[index - 1] : null;
            View below = index + 1 < fields.length ? fields[index + 1] : action;
            field.setOnKeyListener((view, code, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    return below.requestFocus();
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP && above != null) {
                    return above.requestFocus();
                }
                return code == KeyEvent.KEYCODE_DPAD_RIGHT && options.isEnabled()
                        && field.getSelectionEnd() == field.length() && options.requestFocus();
            });
        }
        options.setNextFocusLeftId(fields[0].getId());
    }

    EditText field(LinearLayout parent, int label, String value, int type) {
        TextView caption = text(activity.getString(label), 15, MUTED);
        parent.addView(caption);
        gap(parent, 4);
        EditText field = new EditText(activity);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        decorate(field, true);
        field.setTextSize(17);
        field.setTextColor(WHITE);
        field.setHintTextColor(MUTED);
        field.setText(value);
        // setSingleLine replaces the password transformation on Android 9.
        field.setSingleLine(true);
        field.setInputType(type);
        field.setSaveEnabled(false);
        field.setSelectAllOnFocus(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        parent.addView(field);
        gap(parent, 9);
        return field;
    }

    void historyItem(LinearLayout parent, String label) {
        TextView view = text(label, 15, WHITE);
        decorate(view, false);
        view.setTextColor(foreground(WHITE));
        view.setLineSpacing(dp(3), 1);
        parent.addView(view);
        gap(parent, 8);
    }

    View profile(LinearLayout parent, Profiles.Profile profile, boolean startup,
                 Runnable open, Runnable options, Runnable edit) {
        LinearLayout row = row();
        LinearLayout connect = row();
        decorate(connect, false);
        connect.setClickable(true);
        connect.setContentDescription(activity.getString(R.string.connect_to, profile.label));
        connect.setOnClickListener(v -> open.run());
        ImageView pc = new ImageView(activity);
        pc.setImageDrawable(icon(R.drawable.ic_pc, 26, foreground(LILAC)));
        pc.setDuplicateParentStateEnabled(true);
        connect.addView(pc, dp(26), dp(26));
        gap(connect, 14);
        LinearLayout labels = column();
        labels.setDuplicateParentStateEnabled(true);
        TextView name = title(profile.label, 19);
        name.setMaxLines(1);
        name.setDuplicateParentStateEnabled(true);
        name.setTextColor(foreground(WHITE));
        labels.addView(name);
        gap(labels, 3);
        String detail = startup ? activity.getString(R.string.auto) + "  ·  " : "";
        String subtitle = profile.mode.shadow() ? profile.mode.describe(activity, profile.sessionId)
                : profile.resolution.label + "  ·  " + profile.endpoint();
        TextView address = text(detail + subtitle, 14, MUTED);
        address.setMaxLines(1);
        address.setEllipsize(TextUtils.TruncateAt.END);
        address.setDuplicateParentStateEnabled(true);
        address.setTextColor(foreground(MUTED));
        labels.addView(address);
        connect.addView(labels, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        row.addView(connect, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        Button settings = button(row, R.string.quick_options, 0, options);
        settings.setContentDescription(activity.getString(R.string.options_for, profile.label));
        settings.setPadding(dp(10), 0, dp(10), 0);
        settings.getLayoutParams().height = MATCH_PARENT;
        gap(row, 8);
        ImageView pencil = new ImageView(activity);
        decorate(pencil, false);
        pencil.setPadding(dp(16), 0, dp(16), 0);
        pencil.setImageDrawable(icon(R.drawable.ic_edit, 20, foreground(WHITE)));
        pencil.setContentDescription(activity.getString(R.string.edit, profile.label));
        pencil.setOnClickListener(v -> edit.run());
        row.addView(pencil, dp(54), MATCH_PARENT);
        parent.addView(row);
        return connect;
    }
}
