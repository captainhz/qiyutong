package com.babeltower.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Only requests uninstall of this application; the system owns the final confirmation. */
final class UninstallHelper {
    static Intent intent(Context context) {
        return new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+context.getPackageName()));
    }
    private UninstallHelper() {}
}
