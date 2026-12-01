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
        final List<AutofillId> newPasswordIds = new ArrayList<>();
        final List<AutofillId> currentPasswordIds = new ArrayList<>();
        final List<AutofillId> unknownPasswordIds = new ArrayList<>();
        final List<AutofillId> usernameIds = new ArrayList<>();
        final List<AutofillId> emailIds = new ArrayList<>();
    }

    private static class Entry {
        String site;
        String login;
        String password;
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

            FillResponse.Builder response = new FillResponse.Builder();
            boolean anyDataset = false;

            String email = prefs.getString(EMAIL_KEY, "");
            if (email != null && !email.isEmpty()) {
                String emailLabel = localizedEmailLabel(prefs);
                for (AutofillId emailId : parsed.emailIds) {
                    Dataset.Builder dataset = new Dataset.Builder();
                    dataset.setValue(emailId, AutofillValue.forText(email), presentation(emailLabel));
                    response.addDataset(dataset.build());
                    anyDataset = true;
                }
            }

            if (!parsed.passwordIds.isEmpty()) {
                boolean hasNew = !parsed.newPasswordIds.isEmpty();
                boolean hasCurrent = !parsed.currentPasswordIds.isEmpty();
                boolean suggestGenerated = hasNew || !hasCurrent;
                boolean suggestAccount = hasCurrent || !hasNew;

                List<AutofillId> generatedTargets = new ArrayList<>();
                if (hasNew) {
                    generatedTargets.addAll(parsed.newPasswordIds);
                    generatedTargets.addAll(parsed.unknownPasswordIds);
                } else {
                    generatedTargets.addAll(parsed.passwordIds);
                }

                List<AutofillId> accountTargets = new ArrayList<>();
                if (hasCurrent) {
                    accountTargets.addAll(parsed.currentPasswordIds);
                    accountTargets.addAll(parsed.unknownPasswordIds);
                } else {
                    accountTargets.addAll(parsed.passwordIds);
                }

                if (suggestGenerated) {
                    String generated = generatePassword();
                    Dataset.Builder dataset = new Dataset.Builder();
                    for (AutofillId id : generatedTargets) {
                        dataset.setValue(id, AutofillValue.forText(generated),
                                presentation(localized(R.string.autofill_generate)));
                    }
                    response.addDataset(dataset.build());
                    anyDataset = true;
                }

                String app = parsed.packageName != null ? parsed.packageName : "";
                String domain = parsed.webDomain != null ? parsed.webDomain : "";
                List<Entry> entries = loadEntries(app, domain);
                if (suggestAccount) {
                    for (Entry entry : entries) {
                        Dataset.Builder dataset = new Dataset.Builder();
                        String label = entry.site + " · " + (entry.login.isEmpty() ? "•••" : entry.login);
                        if (!parsed.usernameIds.isEmpty()) {
                            dataset.setValue(parsed.usernameIds.get(0), AutofillValue.forText(entry.login),
                                    presentation(entry.login));
                        }
                        for (AutofillId id : accountTargets) {
                            dataset.setValue(id, AutofillValue.forText(entry.password), presentation(label));
                        }
                        response.addDataset(dataset.build());
                        anyDataset = true;
                    }
                }

                List<AutofillId> saveIds = new ArrayList<>();
                if (!parsed.usernameIds.isEmpty()) saveIds.add(parsed.usernameIds.get(0));
                saveIds.addAll(parsed.passwordIds);
                if (!saveIds.isEmpty()) {
                    int types = SaveInfo.SAVE_DATA_TYPE_PASSWORD;
                    if (!parsed.usernameIds.isEmpty()) types |= SaveInfo.SAVE_DATA_TYPE_USERNAME;
                    response.setSaveInfo(new SaveInfo.Builder(types, saveIds.toArray(new AutofillId[0])).build());
                }
            }

            if (!anyDataset) {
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
        boolean newPassword = false;
        boolean currentPassword = false;
        String[] hints = node.getAutofillHints();
        if (hints != null) {
            for (String hint : hints) {
                if (hint == null) continue;
                String h = fieldToken(hint);
                int flags = passwordFlags(h);
                if ((flags & 1) != 0) password = true;
                if ((flags & 2) != 0 || h.contains("signup") || h.contains("register")) newPassword = true;
                if ((flags & 4) != 0 || h.contains("signin") || h.contains("login")) currentPassword = true;
                if (h.contains("username") || h.contains("login")) username = true;
                if (h.contains("email")) {
                    username = true;
                    email = true;
                }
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
            int flags = passwordFlags(idEntry);
            if ((flags & 1) != 0) password = true;
            if ((flags & 2) != 0) newPassword = true;
            if ((flags & 4) != 0) currentPassword = true;
        }
        CharSequence hintText = node.getHint();
        if (hintText != null) {
            int flags = passwordFlags(hintText.toString());
            if ((flags & 1) != 0) password = true;
            if ((flags & 2) != 0) newPassword = true;
            if ((flags & 4) != 0) currentPassword = true;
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
                        if (value.contains("newpassword")) newPassword = true;
                        if (value.contains("currentpassword")) currentPassword = true;
                        if (value.contains("username")) username = true;
                        if (value.contains("email")) {
                            username = true;
                            email = true;
                        }
                    }
                    if ("name".equals(name) || "id".equals(name)) {
                        int flags = passwordFlags(value);
                        if ((flags & 1) != 0) password = true;
                        if ((flags & 2) != 0) newPassword = true;
                        if ((flags & 4) != 0) currentPassword = true;
                    }
                }
            }
        }
        if (newPassword) currentPassword = false;

        AutofillId id = node.getAutofillId();
        if (id != null) {
            if (password) {
                addUnique(parsed.passwordIds, id);
                if (newPassword) addUnique(parsed.newPasswordIds, id);
                else if (currentPassword) addUnique(parsed.currentPasswordIds, id);
                else addUnique(parsed.unknownPasswordIds, id);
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
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private int passwordFlags(String value) {
        String token = fieldToken(value);
        if (token.isEmpty()) return 0;
        int flags = 0;
        if (token.contains("password") || token.contains("passwd") || token.contains("pwd")) flags |= 1;
        if (token.contains("new") || token.contains("confirm") || token.contains("repeat")
                || token.contains("signup") || token.contains("register") || token.contains("create")) flags |= 2;
        if (token.contains("current") || token.contains("old") || token.contains("signin")
                || token.contains("login")) flags |= 4;
        return flags;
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

    private List<Entry> loadEntries(String app, String domain) {
        List<Entry> result = new ArrayList<>();
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        try {
            JSONArray array = new JSONArray(prefs.getString(ENTRIES_KEY, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                String site = object.optString("site", "");
                String login = object.optString("login", "");
                String password = object.optString("password", "");
                if (password.isEmpty()) continue;
                boolean match = (!domain.isEmpty() && matches(site, domain))
                        || (!app.isEmpty() && matches(site, app));
                if (!match) continue;
                Entry entry = new Entry();
                entry.site = site.isEmpty() ? (!domain.isEmpty() ? domain : app) : site;
                entry.login = login;
                entry.password = password;
                result.add(entry);
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private boolean matches(String site, String app) {
        String a = normalize(site);
        String b = normalize(app);
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        for (String token : tokens(a)) {
            if (b.contains(token)) return true;
        }
        for (String token : tokens(b)) {
            if (a.contains(token)) return true;
        }
        return false;
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase()
                .replace("https://", "")
                .replace("http://", "")
                .replace("www.", "");
    }

    private List<String> tokens(String value) {
        List<String> result = new ArrayList<>();
        String[] parts = value.split("[./:@?&=_-]+");
        for (String part : parts) {
            if (part.length() < 3) continue;
            if (part.equals("com") || part.equals("org") || part.equals("net") || part.equals("edu")
                    || part.equals("io") || part.equals("app") || part.equals("android")
                    || part.equals("mobile") || part.equals("client")) continue;
            result.add(part);
        }
        return result;
    }

    private void saveEntry(String site, String login, String password) {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        try {
            JSONArray array = new JSONArray(prefs.getString(ENTRIES_KEY, "[]"));
            JSONObject existing = null;
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                if (object.optString("site", "").equalsIgnoreCase(site)
                        && object.optString("login", "").equalsIgnoreCase(login)) {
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
            prefs.edit().putString(ENTRIES_KEY, array.toString()).apply();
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
