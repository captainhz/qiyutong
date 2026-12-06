package com.babeltower.app;

import android.app.Activity;
import android.os.Build;
import android.util.DisplayMetrics;
import java.util.Locale;

/** Read runtime window/density instead of mistaking physical panel PPI for Android densityDpi. */
final class DeviceInfo {
    static String describe(Activity activity) {
        DisplayMetrics m=activity.getResources().getDisplayMetrics();
        DisplayMetrics display=new DisplayMetrics();
        String panel;
        try {
            activity.getWindowManager().getDefaultDisplay().getRealMetrics(display);
            panel=display.widthPixels+" × "+display.heightPixels+" px（系统报告）";
        } catch(RuntimeException e) { panel="固件未提供显示参数"; }
        int width=m.widthPixels,height=m.heightPixels;
        if(Build.VERSION.SDK_INT>=30) {
            android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();
            width=bounds.width(); height=bounds.height();
        }
        String version="0.5.1";
        try { version=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName; }
        catch(android.content.pm.PackageManager.NameNotFoundException ignored) {}
        return Build.MANUFACTURER+" "+Build.MODEL
            +"\nAndroid "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT
            +"\n显示范围："+panel
            +"\n当前窗口："+width+" × "+height+" px"
            +String.format(Locale.ROOT,"\n布局资源：%.0f × %.0f dp",m.widthPixels/m.density,m.heightPixels/m.density)
            +"\n逻辑 densityDpi："+m.densityDpi
            +String.format(Locale.ROOT,"\n字体缩放：%.2f",activity.getResources().getConfiguration().fontScale)
            +"\n祺语通 "+version+" · 中文优先 2:1"
            +"\n注意：面板 300 PPI 不等于 Android 逻辑 densityDpi。";
    }
}
