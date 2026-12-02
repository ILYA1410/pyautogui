package io.github.ilya1410.pyautogui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.view.Display;
import android.view.WindowManager;

final class Settings {
    static final int MIN_INTERVAL = 30;
    static final int MIN_HOLD = 10;
    static final int MAX_BURST = 100;

    private final SharedPreferences preferences;
    int interval, burst, gap, hold, limit, delay, toggleKey, stopKey, pickKey;

    Settings(Context context) {
        preferences = context.getSharedPreferences("clicker", Context.MODE_PRIVATE);
        interval = preferences.getInt("interval", 150);
        burst = preferences.getInt("burst", 1);
        gap = preferences.getInt("gap", 30);
        hold = preferences.getInt("hold", 25);
        limit = preferences.getInt("limit", 0);
        delay = preferences.getInt("delay", 1500);
        toggleKey = preferences.getInt("toggleKey", 5);
        stopKey = preferences.getInt("stopKey", 6);
        pickKey = preferences.getInt("pickKey", 7);
    }

    void save() {
        preferences.edit().putInt("interval", interval).putInt("burst", burst)
                .putInt("gap", gap).putInt("hold", hold).putInt("limit", limit).putInt("delay", delay)
                .putInt("toggleKey", toggleKey).putInt("stopKey", stopKey).putInt("pickKey", pickKey).apply();
    }

    void saveTarget(Point point, WindowManager windows) {
        Point screen = screenSize(windows);
        preferences.edit().putInt("x", point.x).putInt("y", point.y)
                .putInt("width", screen.x).putInt("height", screen.y)
                .putInt("rotation", rotation(windows)).apply();
    }

    Point target(WindowManager windows) {
        Point screen = screenSize(windows);
        if (screen.x != preferences.getInt("width", -1) || screen.y != preferences.getInt("height", -1)
                || rotation(windows) != preferences.getInt("rotation", -1)) {
            return null;
        }
        int x = preferences.getInt("x", -1);
        int y = preferences.getInt("y", -1);
        return x >= 0 && x < screen.x && y >= 0 && y < screen.y ? new Point(x, y) : null;
    }

    @SuppressWarnings("deprecation")
    private static int rotation(WindowManager windows) {
        return windows.getDefaultDisplay().getRotation();
    }

    @SuppressWarnings("deprecation")
    static Point screenSize(WindowManager windows) {
        Display display = windows.getDefaultDisplay();
        Point size = new Point();
        display.getRealSize(size);
        return size;
    }
}
