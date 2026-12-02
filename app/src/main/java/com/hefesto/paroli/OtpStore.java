package com.hefesto.paroli;

import android.content.Context;
import android.content.SharedPreferences;

final class OtpStore {
    private static final String PREFS = "vault";
    private static final String ENABLED_KEY = "vault.otp.enabled";
    private static final String CODE_KEY = "vault.otp.code";
    private static final String TIME_KEY = "vault.otp.time";
    private static final String SENDER_KEY = "vault.otp.sender";
    private static final String FILLED_CODE_KEY = "vault.otp.filled.code";
    private static final String FILLED_TIME_KEY = "vault.otp.filled.time";
    private static final long TTL_MS = 5 * 60 * 1000L;
    private static final long FILL_GUARD_MS = 20 * 1000L;

    private OtpStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(ENABLED_KEY, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(ENABLED_KEY, enabled).apply();
        if (!enabled) clear(context);
    }

    static void save(Context context, String code, String sender) {
        if (code == null || code.isEmpty()) return;
        prefs(context).edit()
                .putString(CODE_KEY, code)
                .putLong(TIME_KEY, System.currentTimeMillis())
                .putString(SENDER_KEY, sender == null ? "" : sender)
                .remove(FILLED_CODE_KEY)
                .remove(FILLED_TIME_KEY)
                .apply();
    }

    static String code(Context context) {
        SharedPreferences p = prefs(context);
        String code = p.getString(CODE_KEY, "");
        long time = p.getLong(TIME_KEY, 0L);
        if (code == null || code.isEmpty()) return null;
        if (System.currentTimeMillis() - time > TTL_MS) {
            clear(context);
            return null;
        }
        return code;
    }

    static String sender(Context context) {
        SharedPreferences p = prefs(context);
        long time = p.getLong(TIME_KEY, 0L);
        if (System.currentTimeMillis() - time > TTL_MS) return null;
        String sender = p.getString(SENDER_KEY, "");
        return sender == null ? "" : sender;
    }

    static void clear(Context context) {
        prefs(context).edit()
                .remove(CODE_KEY)
                .remove(TIME_KEY)
                .remove(SENDER_KEY)
                .remove(FILLED_CODE_KEY)
                .remove(FILLED_TIME_KEY)
                .apply();
    }

    static boolean wasJustFilled(Context context, String code) {
        SharedPreferences p = prefs(context);
        String filled = p.getString(FILLED_CODE_KEY, "");
        long time = p.getLong(FILLED_TIME_KEY, 0L);
        return code != null && code.equals(filled)
                && System.currentTimeMillis() - time < FILL_GUARD_MS;
    }

    static void markFilled(Context context, String code) {
        prefs(context).edit()
                .putString(FILLED_CODE_KEY, code == null ? "" : code)
                .putLong(FILLED_TIME_KEY, System.currentTimeMillis())
                .apply();
    }
}
