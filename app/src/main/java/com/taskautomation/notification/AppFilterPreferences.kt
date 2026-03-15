package com.taskautomation.notification

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Stores and resolves which apps are allowed to feed notifications into the app.
 * FIX: Uses getInstalledApplications() to show ALL apps including Gmail.
 */
object AppFilterPreferences {

    private const val PREFS_NAME = "task_auto_filters"
    private const val KEY_SELECTED_PACKAGES = "selected_packages"
    private const val KEY_FILTER_ENABLED = "filter_enabled"

    data class FilterableApp(
        val packageName: String,
        val label: String
    )

    /**
     * Get all apps that have a launcher activity (i.e. visible in app drawer).
     * Excludes our own app.
     */
    fun getInstalledApps(context: Context): List<FilterableApp> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(launcherIntent, 0)
        val ownPackage = context.packageName

        return resolveInfos
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != ownPackage }
            .map { pkgName ->
                val appName = try {
                    val appInfo = pm.getApplicationInfo(pkgName, 0)
                    pm.getApplicationLabel(appInfo).toString()
                } catch (e: PackageManager.NameNotFoundException) {
                    pkgName
                }
                FilterableApp(packageName = pkgName, label = appName)
            }
            .sortedBy { it.label.lowercase() }
    }

    fun isFilterEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FILTER_ENABLED, false)
    }

    fun getSelectedPackages(context: Context): Set<String> {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_SELECTED_PACKAGES, emptySet())
            ?.toSet()
            ?: emptySet()
    }

    fun saveSelectedPackages(context: Context, packageNames: Set<String>, enabled: Boolean = true) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FILTER_ENABLED, enabled)
            .putStringSet(KEY_SELECTED_PACKAGES, packageNames)
            .apply()
    }

    fun clearFilter(context: Context) {
        saveSelectedPackages(context, emptySet(), enabled = false)
    }

    fun isPackageAllowed(context: Context, packageName: String): Boolean {
        if (!isFilterEnabled(context)) return true
        return packageName in getSelectedPackages(context)
    }
}
