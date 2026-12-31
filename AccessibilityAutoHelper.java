package com.neonhud.navi;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;
import java.util.LinkedHashSet;
import java.util.Set;

public final class AccessibilityAutoHelper {
    public static final String PERM_WRITE_SECURE_SETTINGS = "android.permission.WRITE_SECURE_SETTINGS";

    private AccessibilityAutoHelper() {
    }

    public static boolean hasWriteSecureSettings(Context context) {
        return context.checkSelfPermission(PERM_WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    public static String fullComponentName(Context context) {
        return context.getPackageName() + "/" + ScreenReaderService.class.getName();
    }

    public static String shortComponentName(Context context) {
        return context.getPackageName() + "/." + ScreenReaderService.class.getSimpleName();
    }

    public static String adbGrantCommand(Context context) {
        return "adb shell pm grant " + context.getPackageName() + " " + PERM_WRITE_SECURE_SETTINGS;
    }

    public static boolean isAccessibilityEnabled(Context context) {
        String enabled = Settings.Secure.getString(
                context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        );
        if (enabled == null || enabled.isEmpty()) {
            return false;
        }
        String full = fullComponentName(context);
        String shortName = shortComponentName(context);
        for (String item : enabled.split(":")) {
            String trimmed = item.trim();
            if (trimmed.equals(full) || trimmed.equals(shortName)) {
                return true;
            }
        }
        return false;
    }

    public static boolean setAccessibilityEnabled(Context context, boolean enable) {
        if (!hasWriteSecureSettings(context)) {
            NaviState.log("접근성 자동 제어 실패: WRITE_SECURE_SETTINGS 권한 없음");
            return false;
        }
        try {
            ContentResolver cr = context.getContentResolver();
            String current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            Set<String> services = new LinkedHashSet<>();
            if (current != null && !current.isEmpty()) {
                for (String item : current.split(":")) {
                    String trimmed = item.trim();
                    if (!trimmed.isEmpty()) {
                        services.add(trimmed);
                    }
                }
            }
            String full = fullComponentName(context);
            String shortName = shortComponentName(context);
            services.remove(full);
            services.remove(shortName);
            if (enable) {
                services.add(full);
            }
            StringBuilder sb = new StringBuilder();
            for (String item : services) {
                if (sb.length() > 0) {
                    sb.append(':');
                }
                sb.append(item);
            }
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, sb.toString());
            if (enable) {
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            } else if (services.isEmpty()) {
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            }
            NaviState.log("접근성 자동 제어: " + (enable ? "ON" : "OFF"));
            return true;
        } catch (RuntimeException e) {
            NaviState.log("접근성 자동 제어 오류: " + e.getMessage());
            return false;
        }
    }
}
