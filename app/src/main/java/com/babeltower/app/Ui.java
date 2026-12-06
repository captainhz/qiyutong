package com.babeltower.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static int BG, PANEL, TARGET, TEXT, MUTED, MINT, GOLD;
    static boolean INK;
    static { palette(true); }
    private static void palette(boolean ink) {
        INK=ink;
        BG=ink?Color.WHITE:Color.rgb(16,23,25);
        PANEL=ink?Color.rgb(245,245,245):Color.rgb(25,34,37);
        TARGET=ink?Color.WHITE:Color.rgb(25,43,41);
        TEXT=ink?Color.rgb(15,15,15):Color.rgb(237,243,239);
        MUTED=ink?Color.rgb(75,75,75):Color.rgb(158,177,175);
        MINT=ink?Color.BLACK:Color.rgb(103,222,197);
        GOLD=ink?Color.rgb(35,35,35):Color.rgb(236,195,133);
    }
    static void configure(android.app.Activity activity) {
        palette(new Preferences(activity).inkMode());
        activity.getWindow().setStatusBarColor(BG); activity.getWindow().setNavigationBarColor(BG);
        int flags=INK?android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:0;
        if(android.os.Build.VERSION.SDK_INT>=26 && INK) flags|=android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        activity.getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    static int dp(Context c, float n) { return (int)(c.getResources().getDisplayMetrics().density*n+.5f); }
    static GradientDrawable box(Context c, int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(c,radius));
        if(INK) d.setStroke(dp(c,1),Color.rgb(80,80,80));
        return d;
    }
    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    static TextView text(Context c, String value, int size, int color) {
        TextView t = new TextView(c); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(c,3),1); return t;
    }
    static TextView title(Context c, String value, int size) {
        TextView t = text(c,value,size,TEXT); t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t;
    }
    static Button button(Context c, String label, boolean primary) {
        Button b = new Button(c); b.setText(label); b.setTextSize(15); b.setAllCaps(false);
        b.setTextColor(primary ? BG : TEXT); b.setBackground(box(c,primary ? MINT : PANEL,14));
        b.setMinHeight(dp(c,48)); b.setMinimumHeight(dp(c,48)); b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c,12),dp(c,6),dp(c,12),dp(c,6)); return b;
    }
    static void applySystemInsets(android.view.View viewport) {
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            viewport.setOnApplyWindowInsetsListener((view,insets) -> {
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return insets;
            });
            viewport.requestApplyInsets();
        }
    }
    static LinearLayout.LayoutParams full(Context c, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2); p.topMargin=dp(c,margin); return p;
    }
}
