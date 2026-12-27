package com.abaga129.tekisuto.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.abaga129.tekisuto.data.prefs.AppSettings
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The apps in which the floating button appears when the whitelist is on. */
@Singleton
class AppWhitelistRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: AppSettings,
) {
    data class App(val packageName: String, val appName: String)

    private val gson = Gson()
    private val listType = object : TypeToken<List<App>>() {}.type

    /** Package names, re-emitted whenever the whitelist or its on/off switch changes. */
    val whitelist: Flow<Whitelist> = settings.observe(AppSettings.Keys.ENABLE_APP_WHITELIST, AppSettings.Keys.APP_WHITELIST) {
        Whitelist(whitelistEnabled, readApps().mapTo(HashSet()) { it.packageName })
    }

    data class Whitelist(val enabled: Boolean, val packages: Set<String>) {
        /** True if the floating button may show in [packageName]. */
        fun allows(packageName: String): Boolean = !enabled || packageName in packages
    }

    fun setSelected(app: App, selected: Boolean) {
        val apps = readApps().filterNot { it.packageName == app.packageName }
        settings.whitelistJson = gson.toJson(if (selected) apps + app else apps)
    }

    fun selectedPackages(): Set<String> = readApps().mapTo(HashSet()) { it.packageName }

    /** Launchable, non-system apps other than this one, sorted by name. */
    suspend fun installedApps(): List<App> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.applicationInfo }
            // Preinstalled apps (browsers, readers) count too: anything with a launcher icon.
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .map { App(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.appName.lowercase() }
    }

    private fun readApps(): List<App> =
        runCatching { gson.fromJson<List<App>>(settings.whitelistJson, listType) }.getOrNull().orEmpty()
}
