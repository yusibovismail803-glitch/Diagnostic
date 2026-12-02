package com.hefesto.paroli;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SmsOtpReceiver extends BroadcastReceiver {
    private static final Pattern LABELED = Pattern.compile(
            "(?iu)(?:код|code|otp|pin|пароль|password|verification|verify|подтвержд\\p{L}*|авторизац\\p{L}*)[^0-9A-Z]{0,40}([0-9]{4,8}|[A-Z0-9]{4,8})");
    private static final Pattern DIGITS = Pattern.compile("(?<!\\d)(\\d{4,8})(?!\\d)");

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

        String code = extractCode(body.toString());
        if (code != null) OtpStore.save(context, code, sender);
    }

    static String extractCode(String text) {
        if (text == null || text.isEmpty()) return null;
        String compact = text.replaceAll("(?<=\\d)[\\s-]+(?=\\d)", "");

        Matcher labeled = LABELED.matcher(compact);
        while (labeled.find()) {
            String code = clean(labeled.group(1));
            if (code != null && code.matches(".*\\d.*")) return code;
        }

        Matcher digits = DIGITS.matcher(compact);
        if (digits.find()) return clean(digits.group(1));
        return null;
    }

    private static String clean(String value) {
        if (value == null) return null;
        String code = value.replaceAll("[^0-9A-Za-z]", "").toUpperCase();
        return code.isEmpty() ? null : code;
    }
}
