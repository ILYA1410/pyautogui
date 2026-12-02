package io.github.ilya1410.pyautogui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;
import android.widget.TextView;

final class Ui {
    static final int BACKGROUND = 0xFF0F1621;
    static final int SURFACE = 0xFF1D293B;
    static final int INK = 0xFFECF3FC;
    static final int SUBTLE = 0xFFADBED3;
    static final int ACCENT = 0xFF79E2CA;

    private Ui() { }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, String words, int size, int color) {
        TextView text = new TextView(context);
        text.setText(words);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    static Button button(Context context, String words) {
        Button button = new Button(context);
        button.setText(words);
        button.setAllCaps(false);
        button.setTextColor(INK);
        button.setBackgroundTintList(ColorStateList.valueOf(0xFF2C3F55));
        return button;
    }

    static GradientDrawable background(Context context, int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        return drawable;
    }
}
