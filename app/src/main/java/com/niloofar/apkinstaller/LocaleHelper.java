package com.niloofar.apkinstaller;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;

import java.util.Locale;

public final class LocaleHelper {
    public static final String DEFAULT_LANGUAGE = "en";
    public static final String[] CODES = {"en", "fa", "ru", "zh", "es"};

    private static final String PREFS = "installer";
    private static final String KEY = "app_language";

    private LocaleHelper() {
    }

    public static String getLanguage(Context context) {
        String code = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, DEFAULT_LANGUAGE);
        if (!isSupported(code)) code = DEFAULT_LANGUAGE;
        return code;
    }

    public static void setLanguage(Context context, String code) {
        if (!isSupported(code)) code = DEFAULT_LANGUAGE;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, code).apply();
    }

    public static boolean isSupported(String code) {
        for (String c : CODES) {
            if (c.equals(code)) return true;
        }
        return false;
    }

    public static int indexOf(String code) {
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equals(code)) return i;
        }
        return 0;
    }

    public static String nativeName(String code) {
        if ("fa".equals(code)) return "فارسی";
        if ("ru".equals(code)) return "Русский";
        if ("zh".equals(code)) return "中文";
        if ("es".equals(code)) return "Español";
        return "English";
    }

    public static Context onAttach(Context context) {
        return wrap(context, getLanguage(context));
    }

    public static Context wrap(Context context, String code) {
        Locale locale = Locale.forLanguageTag(code);
        Locale.setDefault(locale);
        Configuration config = new Configuration(context.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            config.setLocales(new android.os.LocaleList(locale));
        } else {
            config.setLocale(locale);
        }
        config.setLayoutDirection(locale);
        return context.createConfigurationContext(config);
    }
}