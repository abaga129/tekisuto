package com.abaga129.tekisuto.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-wide settings that don't belong to a profile. Per-profile settings live in
 * [com.abaga129.tekisuto.data.db.entity.ProfileEntity].
 */
@Singleton
class AppSettings @Inject constructor(
    @ApplicationContext context: Context,
) {
    val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    var currentProfileId: Long
        get() = prefs.getLong(Keys.CURRENT_PROFILE_ID, NO_PROFILE)
        set(value) = prefs.edit { putLong(Keys.CURRENT_PROFILE_ID, value) }

    /** False after the user chose "Exit Tekisuto" from the floating menu. */
    var floatingButtonVisible: Boolean
        get() = prefs.getBoolean(Keys.FLOATING_BUTTON_VISIBLE, true)
        set(value) = prefs.edit { putBoolean(Keys.FLOATING_BUTTON_VISIBLE, value) }

    var floatingButtonX: Int
        get() = prefs.getInt(Keys.FLOATING_BUTTON_X, 100)
        set(value) = prefs.edit { putInt(Keys.FLOATING_BUTTON_X, value) }

    var floatingButtonY: Int
        get() = prefs.getInt(Keys.FLOATING_BUTTON_Y, 100)
        set(value) = prefs.edit { putInt(Keys.FLOATING_BUTTON_Y, value) }

    /** When on, the floating button only appears in whitelisted apps. */
    var whitelistEnabled: Boolean
        get() = prefs.getBoolean(Keys.ENABLE_APP_WHITELIST, false)
        set(value) = prefs.edit { putBoolean(Keys.ENABLE_APP_WHITELIST, value) }

    /** JSON list of `{packageName, appName}`; read through the whitelist repository. */
    var whitelistJson: String
        get() = prefs.getString(Keys.APP_WHITELIST, "[]") ?: "[]"
        set(value) = prefs.edit { putString(Keys.APP_WHITELIST, value) }

    /** Emits [read] now and again whenever one of [keys] changes. */
    fun <T> observe(vararg keys: String, read: AppSettings.() -> T): Flow<T> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key in keys) trySend(read())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    object Keys {
        const val CURRENT_PROFILE_ID = "current_profile_id"
        const val FLOATING_BUTTON_VISIBLE = "floating_button_visible"
        const val FLOATING_BUTTON_X = "floating_button_x"
        const val FLOATING_BUTTON_Y = "floating_button_y"
        const val ENABLE_APP_WHITELIST = "enable_app_whitelist"
        const val APP_WHITELIST = "app_whitelist"
    }

    companion object {
        const val NO_PROFILE = -1L
    }
}
