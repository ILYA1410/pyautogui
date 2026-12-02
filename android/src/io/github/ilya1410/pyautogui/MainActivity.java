package io.github.ilya1410.pyautogui;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private final String[] keys = {"F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12"};
    private LinearLayout content, card;
    private TextView serviceState;
    private EditText interval, burst, gap, hold, limit, delay;
    private Spinner toggleKey, stopKey, pickKey;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Settings settings = new Settings(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BACKGROUND);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int outer = Ui.dp(this, 20);
        content.setPadding(outer, outer, outer, outer);
        scroll.addView(content);
        if (Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        } else {
            scroll.setFitsSystemWindows(true);
        }
        setContentView(scroll);

        TextView title = Ui.text(this, "PyAutoGUI Clicker", 29, Ui.INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        content.addView(title);
        content.addView(Ui.text(this, "Configure timed taps and control them over other apps.", 15, Ui.SUBTLE));
        section("Controls");
        serviceState = Ui.text(this, "", 14, Ui.SUBTLE);
        card.addView(serviceState);
        Button access = Ui.button(this, "Open Accessibility Settings");
        access.setOnClickListener(view -> startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        card.addView(access);

        Button show = Ui.button(this, "Save & Show Floating Controls");
        show.setTextColor(Ui.BACKGROUND);
        show.setBackgroundTintList(ColorStateList.valueOf(Ui.ACCENT));
        show.setOnClickListener(view -> {
            if (!save()) return;
            ClickService service = ClickService.connected;
            if (service == null) {
                Toast.makeText(this, "Enable PyAutoGUI Clicker controls in Accessibility Settings.", Toast.LENGTH_LONG).show();
            } else if (service.showPanel()) {
                moveTaskToBack(true);
            } else {
                Toast.makeText(this, "Android could not show the floating controls.", Toast.LENGTH_LONG).show();
            }
        });
        card.addView(show);
        Button hide = Ui.button(this, "Stop & Hide Floating Controls");
        hide.setOnClickListener(view -> {
            if (ClickService.connected != null) ClickService.connected.hidePanel();
        });
        card.addView(hide);

        section("Timing");
        interval = numeric("Interval between burst starts (ms)", settings.interval);
        burst = numeric("Taps per burst", settings.burst);
        gap = numeric("Gap within a burst (ms)", settings.gap);
        hold = numeric("Tap duration (ms)", settings.hold);
        limit = numeric("Burst limit (0 = continuous)", settings.limit);
        delay = numeric("Start delay (ms)", settings.delay);

        section("Hardware keyboard");
        card.addView(Ui.text(this, "Shortcuts are active while the floating controls are visible.", 14, Ui.SUBTLE));
        toggleKey = shortcut("Start / stop", settings.toggleKey);
        stopKey = shortcut("Emergency stop", settings.stopKey);
        pickKey = shortcut("Pick target", settings.pickKey);

        Button save = Ui.button(this, "Save Settings");
        save.setOnClickListener(view -> {
            if (save()) Toast.makeText(this, "Settings saved.", Toast.LENGTH_SHORT).show();
        });
        content.addView(save);
        content.setFocusableInTouchMode(true);
        content.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        ClickService service = ClickService.connected;
        Point point = new Settings(this).target(getWindowManager());
        String targetText = point == null ? "No target on this display." : "Target: " + point.x + ", " + point.y;
        serviceState.setText((service == null ? "Accessibility service is off.\n" : "Accessibility service is ready.\n") + targetText);
    }

    private void section(String name) {
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.background(this, Ui.SURFACE, 16));
        int padding = Ui.dp(this, 15);
        card.setPadding(padding, padding, padding, padding);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = Ui.dp(this, 16);
        content.addView(card, layout);
        TextView heading = Ui.text(this, name, 18, Ui.ACCENT);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, 0, 0, Ui.dp(this, 8));
        card.addView(heading);
    }

    private void field(String name, View control) {
        control.setId(View.generateViewId());
        TextView label = Ui.text(this, name, 14, Ui.SUBTLE);
        label.setPadding(0, Ui.dp(this, 6), 0, 0);
        label.setLabelFor(control.getId());
        card.addView(label);
        card.addView(control, new LinearLayout.LayoutParams(-1, -2));
    }

    private EditText numeric(String name, int initial) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine();
        input.setTextSize(17);
        input.setTextColor(Ui.INK);
        input.setText(Integer.toString(initial));
        field(name, input);
        return input;
    }

    private Spinner shortcut(String name, int initial) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, keys);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(initial);
        spinner.setMinimumHeight(Ui.dp(this, 44));
        field(name, spinner);
        return spinner;
    }

    private boolean save() {
        Settings settings = new Settings(this);
        try {
            settings.interval = read(interval, Settings.MIN_INTERVAL, 3600000);
            settings.burst = read(burst, 1, Settings.MAX_BURST);
            settings.gap = read(gap, 0, 60000);
            settings.hold = read(hold, Settings.MIN_HOLD, 500);
            settings.limit = read(limit, 0, 1000000);
            settings.delay = read(delay, 0, 60000);
        } catch (IllegalArgumentException error) {
            return false;
        }
        settings.toggleKey = toggleKey.getSelectedItemPosition();
        settings.stopKey = stopKey.getSelectedItemPosition();
        settings.pickKey = pickKey.getSelectedItemPosition();
        if (settings.toggleKey == settings.stopKey || settings.toggleKey == settings.pickKey || settings.stopKey == settings.pickKey) {
            Toast.makeText(this, "Assign a different key to each action.", Toast.LENGTH_LONG).show();
            return false;
        }
        settings.save();
        if (ClickService.connected != null) ClickService.connected.reloadSettings();
        return true;
    }

    private static int read(EditText input, int min, int max) {
        int value;
        try { value = Integer.parseInt(input.getText().toString()); }
        catch (NumberFormatException error) { value = -1; }
        if (value >= min && value <= max) return value;
        input.setError("Enter a value from " + min + " to " + max + ".");
        input.requestFocus();
        throw new IllegalArgumentException();
    }
}
