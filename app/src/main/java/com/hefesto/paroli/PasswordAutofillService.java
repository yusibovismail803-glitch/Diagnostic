package com.hefesto.paroli;

import android.app.assist.AssistStructure;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.Dataset;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveInfo;
import android.service.autofill.SaveRequest;
import android.text.InputType;
import android.util.Pair;
import android.view.ViewStructure;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class PasswordAutofillService extends AutofillService {
    private static final String PREFS = "vault";
    private static final String ENTRIES_KEY = "vault.entries.v1";
    private static final String EMAIL_KEY = "vault.email.v1";
    private static final String EMAIL_LABEL_PREFIX = "vault.email.label.";
    private static final String LANG_KEY = "vault.lang.v1";
    private static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
    private static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String DIGITS = "0123456789";
    private static final String SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/";
    private static final int LENGTH = 18;

    private static class Parsed {
        String packageName;
        String webDomain;
        final List<AutofillId> passwordIds = new ArrayList<>();
        final List<AutofillId> usernameIds = new ArrayList<>();
        final List<AutofillId> emailIds = new ArrayList<>();
        final List<AutofillId> otpIds = new ArrayList<>();
    }

    @Override
    public void onFillRequest(FillRequest request, CancellationSignal cancellationSignal, FillCallback callback) {
        try {
            List<FillContext> contexts = request.getFillContexts();
            if (contexts == null || contexts.isEmpty()) {
                callback.onSuccess(null);
                return;
            }
            AssistStructure structure = contexts.get(contexts.size() - 1).getStructure();
            Parsed parsed = parse(structure);
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            List<JSONObject> savedEntries = matchingEntries(prefs, parsed);
            boolean hasSavedEntry = !savedEntries.isEmpty()
                    && (!parsed.passwordIds.isEmpty()
                    || !parsed.usernameIds.isEmpty()
                    || !parsed.emailIds.isEmpty());

            FillResponse.Builder response = new FillResponse.Builder();
            boolean anyDataset = false;
            boolean hasSaveInfo = false;

            boolean savedHasLogin = false;
            if (hasSavedEntry) {
                for (JSONObject entry : savedEntries) {
                    if (!entry.optString("login", "").isEmpty()) {
                        savedHasLogin = true;
                        break;
                    }
                }
            }

            String email = prefs.getString(EMAIL_KEY, "");
            if (!savedHasLogin && email != null && !email.isEmpty()) {
                String emailLabel = localizedEmailLabel(prefs);
                for (AutofillId emailId : parsed.emailIds) {
                    Dataset.Builder dataset = new Dataset.Builder();
                    dataset.setValue(emailId, AutofillValue.forText(email), presentation(emailLabel));
                    response.addDataset(dataset.build());
                    anyDataset = true;
                }
            }

            String otp = OtpStore.isEnabled(this) ? OtpStore.code(this) : null;
            if (otp != null && !parsed.otpIds.isEmpty()) {
                String sender = OtpStore.sender(this);
                if (sender.length() > 32) sender = sender.substring(0, 32);
                String label = localized(R.string.autofill_sms_code)
                        + (sender.isEmpty() ? "" : " · " + sender) + ": " + otp;
                for (AutofillId otpId : parsed.otpIds) {
                    Dataset.Builder dataset = new Dataset.Builder();
                    dataset.setValue(otpId, AutofillValue.forText(otp), presentation(label));
                    response.addDataset(dataset.build());
                    anyDataset = true;
                }
            }

            if (hasSavedEntry) {
                for (JSONObject entry : savedEntries) {
                    String password = entry.optString("password", "");
                    String login = entry.optString("login", "");
                    boolean hasPassword = !parsed.passwordIds.isEmpty() && !password.isEmpty();
                    boolean hasLogin = !login.isEmpty()
                            && (!parsed.usernameIds.isEmpty() || !parsed.emailIds.isEmpty());
                    if (!hasPassword && !hasLogin) continue;

                    String label = savedLabel(entry);
                    Dataset.Builder dataset = new Dataset.Builder();
                    if (hasPassword) {
                        for (AutofillId id : parsed.passwordIds) {
                            dataset.setValue(id, AutofillValue.forText(password), presentation(label));
                        }
                    }
                    if (hasLogin) {
                        for (AutofillId id : parsed.usernameIds) {
                            dataset.setValue(id, AutofillValue.forText(login), presentation(label));
                        }
                        for (AutofillId id : parsed.emailIds) {
                            dataset.setValue(id, AutofillValue.forText(login), presentation(label));
                        }
                    }
                    response.addDataset(dataset.build());
                    anyDataset = true;
                }
            }

            if (!parsed.passwordIds.isEmpty()) {
                if (!hasSavedEntry) {
                    String generated = generatePassword();

                    Dataset.Builder dataset = new Dataset.Builder();
                    for (AutofillId id : parsed.passwordIds) {
                        dataset.setValue(id, AutofillValue.forText(generated),
                                presentation(localized(R.string.autofill_generate)));
                    }
                    response.addDataset(dataset.build());
                    anyDataset = true;
                }

                List<AutofillId> saveIds = new ArrayList<>();
                if (!parsed.usernameIds.isEmpty()) saveIds.add(parsed.usernameIds.get(0));
                saveIds.addAll(parsed.passwordIds);
                if (!saveIds.isEmpty()) {
                    int types = SaveInfo.SAVE_DATA_TYPE_PASSWORD;
                    if (!parsed.usernameIds.isEmpty()) types |= SaveInfo.SAVE_DATA_TYPE_USERNAME;
                    response.setSaveInfo(new SaveInfo.Builder(types, saveIds.toArray(new AutofillId[0])).build());
                    hasSaveInfo = true;
                }
            }

            if (!anyDataset && !hasSaveInfo) {
                callback.onSuccess(null);
                return;
            }
            callback.onSuccess(response.build());
        } catch (Exception e) {
            callback.onFailure("Autofill error");
        }
    }

    @Override
    public void onSaveRequest(SaveRequest request, SaveCallback callback) {
        try {
            List<FillContext> contexts = request.getFillContexts();
            if (contexts != null && !contexts.isEmpty()) {
                AssistStructure structure = contexts.get(contexts.size() - 1).getStructure();
                Parsed parsed = parse(structure);
                String password = firstValue(structure, parsed.passwordIds);
                if (password != null && !password.isEmpty()) {
                    String login = firstValue(structure, parsed.usernameIds);
                    String site = parsed.webDomain != null && !parsed.webDomain.isEmpty()
                            ? parsed.webDomain
                            : (parsed.packageName != null && !parsed.packageName.isEmpty()
                                    ? parsed.packageName : "app");
                    saveEntry(site, login == null ? "" : login, password);
                }
            }
            callback.onSuccess();
        } catch (Exception e) {
            callback.onFailure("Save error");
        }
    }

    private Parsed parse(AssistStructure structure) {
        Parsed parsed = new Parsed();
        for (int i = 0; i < structure.getWindowNodeCount(); i++) {
            AssistStructure.WindowNode window = structure.getWindowNodeAt(i);
            if (window != null) traverse(window.getRootViewNode(), parsed);
        }
        return parsed;
    }

    private void traverse(AssistStructure.ViewNode node, Parsed parsed) {
        if (node == null) return;

        if (parsed.packageName == null) {
            String idPackage = node.getIdPackage();
            if (idPackage != null && idPackage.length() > 0 && !idPackage.startsWith("android")) {
                parsed.packageName = idPackage;
            }
        }
        if (parsed.webDomain == null || parsed.webDomain.isEmpty()) {
            String domain = node.getWebDomain();
            if (domain != null && !domain.isEmpty()) {
                parsed.webDomain = domain;
            }
        }

        boolean password = false;
        boolean username = false;
        boolean email = false;
        boolean otp = false;
        String[] hints = node.getAutofillHints();
        if (hints != null) {
            for (String hint : hints) {
                if (hint == null) continue;
                String h = fieldToken(hint);
                if (isPasswordToken(h)) password = true;
                if (h.contains("username") || h.contains("login")) username = true;
                if (h.contains("email")) {
                    username = true;
                    email = true;
                }
                if (isOtpToken(h)) otp = true;
            }
        }
        int variation = node.getInputType() & InputType.TYPE_MASK_VARIATION;
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) {
            password = true;
        }
        if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) {
            username = true;
            email = true;
        }

        String idEntry = node.getIdEntry();
        if (idEntry != null) {
            if (isPasswordToken(idEntry)) password = true;
            if (isOtpToken(idEntry)) otp = true;
        }
        CharSequence hintText = node.getHint();
        if (hintText != null) {
            if (isPasswordToken(hintText.toString())) password = true;
            if (isOtpToken(hintText.toString())) otp = true;
        }

        int inputClass = node.getInputType() & InputType.TYPE_MASK_CLASS;
        if (inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE) {
            String hintToken = hintText == null ? "" : fieldToken(hintText.toString());
            String idToken = idEntry == null ? "" : fieldToken(idEntry);
            if (hasCodeWord(hintToken) || hasCodeWord(idToken)) otp = true;
        }

        ViewStructure.HtmlInfo htmlInfo = node.getHtmlInfo();
        if (htmlInfo != null) {
            List<Pair<String, String>> attributes = htmlInfo.getAttributes();
            if (attributes != null) {
                for (Pair<String, String> attribute : attributes) {
                    if (attribute == null) continue;
                    String name = fieldToken(attribute.first);
                    String value = fieldToken(attribute.second);
                    if ("type".equals(name) && "password".equals(value)) password = true;
                    if ("autocomplete".equals(name)) {
                        if (value.contains("password")) password = true;
                        if (value.contains("username")) username = true;
                        if (value.contains("email")) {
                            username = true;
                            email = true;
                        }
                        if (value.contains("onetimecode") || value.contains("otp")) otp = true;
                    }
                    if ("name".equals(name) || "id".equals(name)) {
                        if (isPasswordToken(value)) password = true;
                        if (isOtpToken(value)) otp = true;
                    }
                }
            }
        }
        AutofillId id = node.getAutofillId();
        if (id != null) {
            if (otp) {
                addUnique(parsed.otpIds, id);
            } else if (password) {
                addUnique(parsed.passwordIds, id);
            } else {
                if (username) addUnique(parsed.usernameIds, id);
                if (email) addUnique(parsed.emailIds, id);
            }
        }

        int children = node.getChildCount();
        for (int i = 0; i < children; i++) traverse(node.getChildAt(i), parsed);
    }

    private String fieldToken(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private boolean isPasswordToken(String value) {
        String token = fieldToken(value);
        return token.contains("password") || token.contains("passwd") || token.contains("pwd")
                || token.contains("пароль");
    }

    private boolean isOtpToken(String value) {
        String token = fieldToken(value);
        if (token.contains("password") || token.contains("passwd") || token.contains("pwd")
                || token.contains("пароль") || token.contains("промокод") || token.contains("promo")
                || token.contains("coupon") || token.contains("купон") || token.contains("скидк")) {
            return false;
        }
        return token.contains("otp")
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
                || token.contains("подтвержд");
    }

    private boolean hasCodeWord(String token) {
        return token.contains("code") || token.contains("код") || token.contains("pin");
    }

    private void addUnique(List<AutofillId> list, AutofillId id) {
        for (AutofillId existing : list) {
            if (existing.equals(id)) return;
        }
        list.add(id);
    }

    private String firstValue(AssistStructure structure, List<AutofillId> ids) {
        for (AutofillId id : ids) {
            String value = findValue(structure, id);
            if (value != null && !value.isEmpty()) return value;
        }
        return null;
    }

    private String findValue(AssistStructure structure, AutofillId target) {
        for (int i = 0; i < structure.getWindowNodeCount(); i++) {
            AssistStructure.WindowNode window = structure.getWindowNodeAt(i);
            if (window == null) continue;
            String value = findValue(window.getRootViewNode(), target);
            if (value != null) return value;
        }
        return null;
    }

    private String findValue(AssistStructure.ViewNode node, AutofillId target) {
        if (node == null) return null;
        AutofillId id = node.getAutofillId();
        if (id != null && id.equals(target)) {
            AutofillValue value = node.getAutofillValue();
            if (value != null && value.isText()) return value.getTextValue().toString();
        }
        int children = node.getChildCount();
        for (int i = 0; i < children; i++) {
            String value = findValue(node.getChildAt(i), target);
            if (value != null) return value;
        }
        return null;
    }

    private List<JSONObject> matchingEntries(SharedPreferences prefs, Parsed parsed) {
        List<JSONObject> result = new ArrayList<>();
        try {
            String plain = VaultStore.readEntries(this, null);
            if (plain == null) return result;
            JSONArray array = new JSONArray(plain);
            for (int i = 0; i < array.length(); i++) {
                JSONObject entry = array.optJSONObject(i);
                if (entry == null) continue;
                if (entry.optString("password", "").isEmpty()) continue;
                if (!siteMatches(entry.optString("site", ""), parsed)) continue;
                result.add(entry);
            }
            Collections.sort(result, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject a, JSONObject b) {
                    return Long.compare(b.optLong("updatedAt", 0L), a.optLong("updatedAt", 0L));
                }
            });
            if (result.size() > 3) result = new ArrayList<>(result.subList(0, 3));
        } catch (Exception ignored) {
        }
        return result;
    }

    private boolean siteMatches(String savedSite, Parsed parsed) {
        String saved = normalizeSite(savedSite);
        if (saved.isEmpty()) return false;

        String domain = normalizeSite(parsed.webDomain);
        if (!domain.isEmpty()) {
            if (saved.equals(domain)) return true;
            if (saved.endsWith("." + domain)) return true;
            if (domain.endsWith("." + saved)) return true;
        }

        String packageName = parsed.packageName == null ? "" : parsed.packageName;
        return !packageName.isEmpty() && saved.equalsIgnoreCase(packageName);
    }

    private String normalizeSite(String value) {
        if (value == null) return "";
        String site = value.trim().toLowerCase(Locale.ROOT);
        site = site.replaceFirst("^[a-z][a-z0-9+.-]*://", "");
        int slash = site.indexOf('/');
        if (slash >= 0) site = site.substring(0, slash);
        int colon = site.indexOf(':');
        if (colon >= 0) site = site.substring(0, colon);
        while (site.startsWith("www.")) site = site.substring(4);
        return site;
    }

    private String savedLabel(JSONObject entry) {
        String site = entry.optString("site", "");
        String login = entry.optString("login", "");
        if (!login.isEmpty() && !site.isEmpty()) return login + " • " + site;
        if (!login.isEmpty()) return login;
        if (!site.isEmpty()) return site;
        return localized(R.string.app_name);
    }

    private void saveEntry(String site, String login, String password) {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        try {
            String raw = prefs.getString(VaultStore.KEY_ENVELOPE, null);
            if (raw == null || !VaultStore.isEnvelope(raw)) {
                // Хранилище ещё не переведено на шифрование: пишем как раньше,
                // иначе пароли, сохранённые автозаполнением, просто терялись.
                saveLegacyEntry(prefs, site, login, password);
                return;
            }
            String key = VaultStore.deviceKeyFromEnvelope(raw);
            String plain = VaultStore.decryptEntries(raw, key);
            if (key == null || plain == null) return;   // без ключа устройства не пишем
            JSONArray array = new JSONArray(plain);
            JSONObject existing = null;
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                String existingLogin = object.optString("login", "");
                if (object.optString("site", "").equalsIgnoreCase(site)
                        && (existingLogin.equalsIgnoreCase(login)
                        || (existingLogin.isEmpty() && !login.isEmpty()))) {
                    existing = object;
                    break;
                }
            }
            long now = System.currentTimeMillis();
            if (existing == null) {
                JSONObject object = new JSONObject();
                object.put("id", Long.toString(now, 36) + "-" + new SecureRandom().nextInt(1000000));
                object.put("site", site);
                object.put("login", login);
                object.put("password", password);
                object.put("createdAt", now);
                object.put("updatedAt", now);
                array.put(object);
            } else {
                existing.put("password", password);
                existing.put("updatedAt", now);
            }
            VaultStore.writeEntries(this, array.toString(), key);
            // старое незашифрованное хранилище больше не нужно
            if (prefs.contains(ENTRIES_KEY)) prefs.edit().remove(ENTRIES_KEY).apply();
        } catch (Exception ignored) {
        }
    }

    /** Запись в ещё не зашифрованное хранилище (до перехода на конверт). */
    private void saveLegacyEntry(SharedPreferences prefs, String site, String login, String password) {
        try {
            JSONArray array;
            try {
                array = new JSONArray(prefs.getString(ENTRIES_KEY, "[]"));
            } catch (Exception bad) {
                array = new JSONArray();
            }
            JSONObject existing = null;
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) continue;
                String existingLogin = object.optString("login", "");
                if (object.optString("site", "").equalsIgnoreCase(site)
                        && (existingLogin.equalsIgnoreCase(login)
                        || (existingLogin.isEmpty() && !login.isEmpty()))) {
                    existing = object;
                    break;
                }
            }
            long now = System.currentTimeMillis();
            if (existing == null) {
                JSONObject object = new JSONObject();
                object.put("id", Long.toString(now, 36) + "-" + new SecureRandom().nextInt(1000000));
                object.put("site", site);
                object.put("login", login);
                object.put("password", password);
                object.put("createdAt", now);
                object.put("updatedAt", now);
                array.put(object);
            } else {
                existing.put("password", password);
                existing.put("updatedAt", now);
            }
            prefs.edit().putString(ENTRIES_KEY, array.toString()).commit();
        } catch (Exception ignored) {
        }
    }

    private String generatePassword() {
        SecureRandom random = new SecureRandom();
        List<Character> chars = new ArrayList<>();
        chars.add(pick(LOWER, random));
        chars.add(pick(UPPER, random));
        chars.add(pick(DIGITS, random));
        chars.add(pick(SYMBOLS, random));
        String pool = LOWER + UPPER + DIGITS + SYMBOLS;
        while (chars.size() < LENGTH) chars.add(pick(pool, random));
        Collections.shuffle(chars, random);
        StringBuilder builder = new StringBuilder();
        for (Character c : chars) builder.append(c.charValue());
        return builder.toString();
    }

    private char pick(String source, SecureRandom random) {
        return source.charAt(random.nextInt(source.length()));
    }

    private String localized(int resId) {
        String lang = getSharedPreferences(PREFS, MODE_PRIVATE).getString(LANG_KEY, "");
        if (lang == null || lang.isEmpty()) return getString(resId);
        try {
            Locale locale = new Locale(lang);
            Configuration config = new Configuration(getResources().getConfiguration());
            config.setLocale(locale);
            Context context = createConfigurationContext(config);
            return context.getString(resId);
        } catch (Exception e) {
            return getString(resId);
        }
    }

    private String localizedEmailLabel(SharedPreferences prefs) {
        String lang = prefs.getString(LANG_KEY, "");
        if (lang != null && !lang.isEmpty()) {
            String label = prefs.getString(EMAIL_LABEL_PREFIX + lang, "");
            if (label != null && !label.isEmpty()) return label;
        }
        return localized(R.string.autofill_email);
    }

    private RemoteViews presentation(String label) {
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.autofill_dataset);
        views.setTextViewText(R.id.autofill_label, label);
        return views;
    }
}
