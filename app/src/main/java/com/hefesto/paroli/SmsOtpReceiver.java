package com.hefesto.paroli;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SmsOtpReceiver extends BroadcastReceiver {
    /** Слово-подсказка, после которого обычно идёт код. */
    private static final Pattern KEYWORD = Pattern.compile(
            "(?iu)(?:код|пароль|code|passcode|password|otp|pin|verification|verify|confirmation|"
                    + "confirm|authentication|auth|one[\\s-]?time|login|sign[\\s-]?in|token|"
                    + "подтвержд\\p{L}*|авторизац\\p{L}*|проверочн\\p{L}*|одноразов\\p{L}*|вход\\p{L}*)");
    /** Код: 4–8 цифр или 4–8 букв/цифр (обязательно хотя бы одна цифра — проверяется ниже). */
    private static final Pattern CODE = Pattern.compile(
            "(?<![0-9A-Za-z])([0-9]{4,8}|[A-Za-z0-9]{4,8})(?![0-9A-Za-z])");
    private static final Pattern SHORT_SENDER = Pattern.compile("^[0-9A-Za-z]{3,8}$");
    private static final String[] NOT_OTP = {
            "промокод", "promo code", "promocode", "скидк", "discount", "купон", "coupon",
            "доставк", "parcel", "tracking", "track number", "заказ №", "order number"
    };
    private static final int KEYWORD_WINDOW = 64;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !OtpStore.isEnabled(context)) return;
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;

        SmsMessage[] messages = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (messages == null || messages.length == 0) return;

        StringBuilder body = new StringBuilder();
        String sender = "";
        for (SmsMessage message : messages) {
            if (message == null) continue;
            if (body.length() > 0) body.append(' ');
            body.append(message.getMessageBody() == null ? "" : message.getMessageBody());
            if (sender.isEmpty() && message.getOriginatingAddress() != null) {
                sender = message.getOriginatingAddress();
            }
        }

        String code = extractCode(body.toString(), sender);
        if (code != null) {
            OtpStore.save(context, code, sender);
            // Если поле уже на экране, подставим код сразу, не дожидаясь нового события.
            OtpAccessibilityService.poke();
        }
    }

    static String extractCode(String text) {
        return extractCode(text, null);
    }

    static String extractCode(String text, String sender) {
        if (text == null || text.isEmpty()) return null;
        String compact = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replaceAll("(?<=\\d)[\\s\\-\\u2010-\\u2015]+(?=\\d)", "");
        String lower = compact.toLowerCase(Locale.ROOT);
        if (isNotOtp(lower)) return null;

        // Сначала ищем код рядом со словом-подсказкой.
        Matcher keyword = KEYWORD.matcher(compact);
        while (keyword.find()) {
            int start = keyword.end();
            int end = Math.min(compact.length(), start + KEYWORD_WINDOW);
            String code = firstCode(compact.substring(start, end));
            if (code != null) return code;
        }

        // Если подсказки нет, берём код только из похожего на OTP сообщения.
        if (!looksLikeOtp(lower, sender)) return null;
        return firstCode(compact);
    }

    private static String firstCode(String text) {
        Matcher matcher = CODE.matcher(text);
        while (matcher.find()) {
            String code = clean(matcher.group(1));
            if (code != null && code.matches(".*\\d.*") && !isYear(code)) return code;
        }
        return null;
    }

    private static boolean looksLikeOtp(String lower, String sender) {
        for (String bad : NOT_OTP) {
            if (lower.contains(bad)) return false;
        }
        if (lower.contains("код") || lower.contains("code") || lower.contains("otp")
                || lower.contains("пароль") || lower.contains("password")
                || lower.contains("подтвержд") || lower.contains("авториз")
                || lower.contains("проверочн") || lower.contains("одноразов")
                || lower.contains("verification") || lower.contains("verify")
                || lower.contains("confirmation") || lower.contains("authentication")
                || lower.contains("login") || lower.contains("token")
                || lower.contains("2fa") || lower.contains("totp")) {
            return true;
        }
        return sender != null && SHORT_SENDER.matcher(sender.trim()).matches();
    }

    private static boolean isNotOtp(String lower) {
        for (String bad : NOT_OTP) {
            if (lower.contains(bad)) return true;
        }
        return false;
    }

    private static boolean isYear(String code) {
        return code.length() == 4 && (code.startsWith("19") || code.startsWith("20"));
    }

    private static String clean(String value) {
        if (value == null) return null;
        String code = Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replaceAll("[^0-9A-Za-z]", "").toUpperCase(Locale.ROOT);
        return code.isEmpty() ? null : code;
    }
}
