package com.yusibov.diagnostic

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesKeys
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.rxjava3.RxPreferenceDataStoreBuilder
import androidx.datastore.preferences.rxjava3.RxDataStore
import androidx.datastore.preferences.rxjava3.edit
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers

private val THEME_MODE_KEY = intPreferencesKey("theme_mode")
private val ACCENT_COLOR_KEY = intPreferencesKey("accent_color")
private val AUTO_REFRESH_KEY = booleanPreferencesKey("auto_refresh")
private val REFRESH_INTERVAL_KEY = intPreferencesKey("refresh_interval")

enum class ThemeMode(val value: Int) {
    SYSTEM(0), LIGHT(1), DARK(2)
}

enum class AccentColor(val value: Int, val nameRes: Int, val color: Long) {
    BLUE(0, R.string.accent_blue, 0xFF1E88E5),
    GREEN(1, R.string.accent_green, 0xFF43A047),
    ORANGE(2, R.string.accent_orange, 0xFFFF6A1F),
    PURPLE(3, R.string.accent_purple, 0xFF8E24AA),
    TEAL(4, R.string.accent_teal, 0xFF00897B),
    PINK(5, R.string.accent_pink, 0xFFEC407A),
    RED(6, R.string.accent_red, 0xFFE53935),
    AMBER(7, R.string.accent_amber, 0xFFFFB300)
}

class ThemeSettings(private val context: Context) {
    private val dataStore: RxDataStore<Preferences> = RxPreferenceDataStoreBuilder(
        context, "theme_settings"
    ).build()

    val themeMode: Flowable<ThemeMode> = dataStore.data
        .map { prefs -> ThemeMode.values().firstOrNull { it.value == prefs[THEME_MODE_KEY] } ?: ThemeMode.SYSTEM }
        .onErrorReturn { ThemeMode.SYSTEM }

    val accentColor: Flowable<AccentColor> = dataStore.data
        .map { prefs -> AccentColor.values().firstOrNull { it.value == prefs[ACCENT_COLOR_KEY] } ?: AccentColor.ORANGE }
        .onErrorReturn { AccentColor.ORANGE }

    val autoRefresh: Flowable<Boolean> = dataStore.data
        .map { prefs -> prefs[AUTO_REFRESH_KEY] ?: true }
        .onErrorReturn { true }

    val refreshInterval: Flowable<Int> = dataStore.data
        .map { prefs -> prefs[REFRESH_INTERVAL_KEY] ?: 2000 }
        .onErrorReturn { 2000 }

    fun setThemeMode(mode: ThemeMode): Completable =
        dataStore.updateDataAsync { it[THEME_MODE_KEY] = mode.value }.subscribeOn(Schedulers.io())

    fun setAccentColor(color: AccentColor): Completable =
        dataStore.updateDataAsync { it[ACCENT_COLOR_KEY] = color.value }.subscribeOn(Schedulers.io())

    fun setAutoRefresh(enabled: Boolean): Completable =
        dataStore.updateDataAsync { it[AUTO_REFRESH_KEY] = enabled }.subscribeOn(Schedulers.io())

    fun setRefreshInterval(intervalMs: Int): Completable =
        dataStore.updateDataAsync { it[REFRESH_INTERVAL_KEY] = intervalMs }.subscribeOn(Schedulers.io())

    suspend fun getThemeMode(): ThemeMode = dataStore.data
        .firstOrError()
        .map { prefs -> ThemeMode.values().firstOrNull { it.value == prefs[THEME_MODE_KEY] } ?: ThemeMode.SYSTEM }
        .blockingGet()

    suspend fun getAccentColor(): AccentColor = dataStore.data
        .firstOrError()
        .map { prefs -> AccentColor.values().firstOrNull { it.value == prefs[ACCENT_COLOR_KEY] } ?: AccentColor.ORANGE }
        .blockingGet()
}