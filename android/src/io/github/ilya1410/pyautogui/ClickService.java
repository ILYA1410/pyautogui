package io.github.ilya1410.pyautogui;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;

public final class ClickService extends AccessibilityService {
    static ClickService connected;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<Integer> pressed = new HashSet<>();
    private final Runnable nextTap = this::tap;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            hidePanel();
        }
    };

    private WindowManager windows;
    private WindowManager.LayoutParams panelLayout;
    private LinearLayout panel;
    private TextView status;
    private Button toggle;
    private View picker;
    private Settings saved, plan;
    private Point target;
    private boolean receiverRegistered;
    private long runId, taps, burstStarted;
    private int tapInBurst;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = this;
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        reloadSettings();
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenOff, filter);
            }
            receiverRegistered = true;
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent ignored) { }

    @Override public void onInterrupt() {
        closePicker();
        stop("Interrupted");
    }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private void disconnect() {
        if (connected == this) connected = null;
        hidePanel();
        pressed.clear();
        if (receiverRegistered) {
            unregisterReceiver(screenOff);
            receiverRegistered = false;
        }
    }

    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (panel == null) return;
        closePicker();
        stop("Display changed");
        panelLayout.x = 0;
        panelLayout.y = 0;
        windows.updateViewLayout(panel, panelLayout);
    }

    void reloadSettings() {
        saved = new Settings(this);
    }

    boolean showPanel() {
        reloadSettings();
        if (panel != null) return true;
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 5));
        panel.setBackground(Ui.background(this, Ui.SURFACE, 18));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView grip = Ui.text(this, "↕", 19, Ui.ACCENT);
        grip.setContentDescription("Drag to move the controls");
        grip.setGravity(Gravity.CENTER);
        row.addView(grip, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 44)));
        toggle = Ui.button(this, "Start");
        Button pick = Ui.button(this, "Pick");
        Button close = Ui.button(this, "Hide");
        row.addView(toggle);
        row.addView(pick);
        row.addView(close);
        panel.addView(row);
        status = Ui.text(this, "", 12, Ui.SUBTLE);
        status.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        panel.addView(status);

        panelLayout = overlay(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT);
        grip.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int initialX, initialY;

            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = event.getRawX();
                    downY = event.getRawY();
                    initialX = panelLayout.x;
                    initialY = panelLayout.y;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    Point screen = Settings.screenSize(windows);
                    panelLayout.x = clamp(initialX + Math.round(event.getRawX() - downX), screen.x - panel.getWidth());
                    panelLayout.y = clamp(initialY + Math.round(event.getRawY() - downY), screen.y - panel.getHeight());
                    windows.updateViewLayout(panel, panelLayout);
                }
                return true;
            }
        });
        toggle.setOnClickListener(view -> toggleRun());
        pick.setOnClickListener(view -> openPicker());
        close.setOnClickListener(view -> hidePanel());
        try {
            windows.addView(panel, panelLayout);
        } catch (WindowManager.BadTokenException | SecurityException error) {
            panel = null;
            status = null;
            toggle = null;
            return false;
        }
        status.setText(saved.target(windows) == null ? "Pick a target" : "Ready");
        return true;
    }

    void hidePanel() {
        closePicker();
        stop("Stopped");
        if (panel == null) return;
        windows.removeViewImmediate(panel);
        panel = null;
        status = null;
        toggle = null;
    }

    private void openPicker() {
        if (!showPanel() || picker != null) return;
        stop("Pick a target");
        LinearLayout layer = new LinearLayout(this);
        layer.setOrientation(LinearLayout.VERTICAL);
        layer.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        layer.setBackgroundColor(0x400F1621);
        layer.setPadding(0, Ui.dp(this, 20), 0, 0);
        TextView instructions = Ui.text(this, "Tap the target anywhere on screen", 16, Ui.INK);
        instructions.setGravity(Gravity.CENTER);
        instructions.setPadding(Ui.dp(this, 15), Ui.dp(this, 10), Ui.dp(this, 15), Ui.dp(this, 10));
        instructions.setBackground(Ui.background(this, Ui.SURFACE, 14));
        layer.addView(instructions);
        Button cancel = Ui.button(this, "Cancel");
        layer.addView(cancel);
        cancel.setOnClickListener(view -> { closePicker(); status.setText("Selection canceled"); });
        layer.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                Point point = new Point((int) event.getRawX(), (int) event.getRawY());
                saved.saveTarget(point, windows);
                closePicker();
                status.setText(covered(point) ? "Move the panel away from the target" : "Ready · " + point.x + ", " + point.y);
            }
            return true;
        });
        try {
            windows.addView(layer, overlay(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT));
            picker = layer;
        } catch (WindowManager.BadTokenException | SecurityException error) {
            status.setText("Android could not open the picker");
        }
    }

    private void closePicker() {
        if (picker == null) return;
        windows.removeViewImmediate(picker);
        picker = null;
    }

    private static WindowManager.LayoutParams overlay(int width, int height) {
        WindowManager.LayoutParams layout = new WindowManager.LayoutParams(width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        layout.gravity = Gravity.TOP | Gravity.LEFT;
        return layout;
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_UP) return pressed.remove(code);
        if (event.getAction() != KeyEvent.ACTION_DOWN || panel == null || !event.hasNoModifiers()) return false;
        int key = code - KeyEvent.KEYCODE_F1;
        if (key != saved.toggleKey && key != saved.stopKey && key != saved.pickKey) return false;
        if (event.getRepeatCount() != 0 || !pressed.add(code)) return true;
        if (key == saved.stopKey) {
            closePicker();
            stop("Stopped");
        } else if (key == saved.pickKey) {
            if (picker == null) openPicker();
            else { closePicker(); status.setText("Selection canceled"); }
        } else if (picker == null) {
            toggleRun();
        }
        return true;
    }

    private void toggleRun() {
        if (plan != null) {
            stop("Stopped");
            return;
        }
        Point point = saved.target(windows);
        if (point == null) {
            status.setText("Pick a target on this display");
        } else if (covered(point)) {
            status.setText("Move the panel away from the target");
        } else {
            target = point;
            plan = saved;
            runId++;
            taps = 0;
            tapInBurst = 0;
            toggle.setText("Stop");
            status.setText(plan.delay == 0 ? "Running" : "Starting soon…");
            handler.postDelayed(nextTap, plan.delay);
        }
    }

    private boolean covered(Point point) {
        int[] location = new int[2];
        panel.getLocationOnScreen(location);
        return new Rect(location[0], location[1], location[0] + panel.getWidth(),
                location[1] + panel.getHeight()).contains(point.x, point.y);
    }

    private void tap() {
        if (plan == null) return;
        if (covered(target)) {
            stop("Panel is over the target");
            return;
        }
        if (tapInBurst == 0) burstStarted = SystemClock.uptimeMillis();
        final long activeRun = runId;
        Path path = new Path();
        path.moveTo(target.x, target.y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, plan.hold)).build();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gesture) {
                if (activeRun != runId) return;
                completeTap();
            }

            @Override public void onCancelled(GestureDescription gesture) {
                if (activeRun == runId) stop("Tap interrupted");
            }
        }, handler);
        if (!accepted) stop("Android rejected the tap");
    }

    private void completeTap() {
        taps++;
        tapInBurst++;
        status.setText("Running · " + taps + " taps");
        if (tapInBurst < plan.burst) {
            handler.postDelayed(nextTap, plan.gap);
            return;
        }
        if (plan.limit > 0 && taps >= (long) plan.limit * plan.burst) {
            stop("Completed");
            return;
        }
        tapInBurst = 0;
        handler.postAtTime(nextTap, burstStarted + plan.interval);
    }

    private void stop(String reason) {
        handler.removeCallbacks(nextTap);
        runId++;
        plan = null;
        if (panel == null) return;
        toggle.setText("Start");
        status.setText(taps == 0 ? reason : reason + " · " + taps + " taps");
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }
}
