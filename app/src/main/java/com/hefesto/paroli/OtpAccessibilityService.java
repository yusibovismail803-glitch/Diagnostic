package com.hefesto.paroli;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.Locale;

public class OtpAccessibilityService extends AccessibilityService {
    private static final long FILL_DELAY_MS = 250L;
    private static final long CLIP_CLEAR_MS = 45000L;
    private static volatile OtpAccessibilityService active;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pending;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        active = this;
    }

    @Override
    public void onDestroy() {
        if (active == this) active = null;
        if (pending != null) handler.removeCallbacks(pending);
        pending = null;
        super.onDestroy();
    }

    /** Новый код пришёл — сразу пробуем вставить его в поле на экране. */
    static void poke() {
        OtpAccessibilityService service = active;
        if (service != null) service.scheduleFill(0L);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || !OtpStore.isEnabled(this)) return;
        if (getPackageName().equals(event.getPackageName())) return;

        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_VIEW_FOCUSED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }

        scheduleFill(FILL_DELAY_MS);
    }

    private void scheduleFill(long delay) {
        if (pending != null) handler.removeCallbacks(pending);
        pending = new Runnable() {
            @Override
            public void run() {
                pending = null;
                tryFill();
            }
        };
        handler.postDelayed(pending, delay);
    }

    private void tryFill() {
        String code = OtpStore.code(this);
        if (code == null || OtpStore.wasJustFilled(this, code)) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        AccessibilityNodeInfo target = findOtpField(focused);
        if (target == null) target = findOtpField(root);
        if (target == null || !target.isEditable()) return;

        CharSequence existing = target.getText();
        if (existing != null && existing.length() > 0) return;

        Bundle arguments = new Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, code);
        boolean filled = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments);

        if (filled) {
            OtpStore.markFilled(this, code);
            return;
        }

        try {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("OTP", code));
                Toast.makeText(this, R.string.otp_copied, Toast.LENGTH_SHORT).show();
                scheduleClipboardClear(clipboard, code);
            }
        } catch (Exception ignored) {
        }
    }

    private void scheduleClipboardClear(final ClipboardManager clipboard, final String code) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    ClipData clip = clipboard.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0) {
                        CharSequence current = clip.getItemAt(0).coerceToText(OtpAccessibilityService.this);
                        if (code.contentEquals(current)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                clipboard.clearPrimaryClip();
                            } else {
                                clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }, CLIP_CLEAR_MS);
    }

    private AccessibilityNodeInfo findOtpField(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() && isOtpField(node)) return node;

        int children = node.getChildCount();
        for (int i = 0; i < children; i++) {
            AccessibilityNodeInfo found = findOtpField(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private boolean isOtpField(AccessibilityNodeInfo node) {
        if (node == null) return false;

        int inputType = node.getInputType();
        int variation = inputType & InputType.TYPE_MASK_VARIATION;
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
            return false;
        }

        StringBuilder text = new StringBuilder();
        append(text, node.getHintText());
        append(text, node.getContentDescription());
        append(text, node.getViewIdResourceName());
        append(text, node.getText());
        String token = text.toString().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
        if (token.contains("password") || token.contains("passwd") || token.contains("pwd")
                || token.contains("пароль") || token.contains("промокод") || token.contains("promo")
                || token.contains("coupon") || token.contains("купон") || token.contains("скидк")
                || token.contains("индекс") || token.contains("postcode") || token.contains("zip")) {
            return false;
        }
        if (token.contains("otp")
                || token.contains("onetimecode")
                || token.contains("onetimepassword")
                || token.contains("verificationcode")
                || token.contains("verifycode")
                || token.contains("securitycode")
                || token.contains("smscode")
                || token.contains("authcode")
                || token.contains("2fa")
                || token.contains("totp")
                || token.contains("смс")
                || token.contains("одноразов")
                || token.contains("проверочн")
                || token.contains("подтвержд")) {
            return true;
        }

        int cls = inputType & InputType.TYPE_MASK_CLASS;
        return (token.contains("code") || token.contains("код") || token.contains("pin"))
                && (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE);
    }

    private void append(StringBuilder builder, CharSequence value) {
        if (value == null) return;
        if (builder.length() > 0) builder.append(' ');
        builder.append(value);
    }

    @Override
    public void onInterrupt() {
    }
}
