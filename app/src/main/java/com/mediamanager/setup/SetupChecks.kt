package com.mediamanager.setup

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.mediamanager.automation.AutomationService
import com.mediamanager.automation.rules.RulesRepository
import com.mediamanager.data.db.Platform
import com.mediamanager.data.db.SettingsEntity
import java.util.Locale

data class Check(
    val id: String,
    val label: String,
    /** null = the app can't verify it; the author ticks it by hand. */
    val ok: Boolean?,
    val detail: String = "",
    val fix: Intent? = null,
    /** Posting can't run while this fails. */
    val blocking: Boolean = true,
)

class SetupChecks(private val context: Context, private val rules: RulesRepository) {

    fun installedPackage(p: Platform): String? = p.packageNames.firstOrNull { pkg ->
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
    }

    fun installedVersion(p: Platform): String? = installedPackage(p)?.let { pkg ->
        runCatching { context.packageManager.getPackageInfo(pkg, 0).versionName }.getOrNull()
    }

    fun accessibilityOn(): Boolean {
        if (AutomationService.instance != null) return true
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(context, AutomationService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun currentLanguage(): String = Locale.getDefault().toLanguageTag()

    fun all(settings: SettingsEntity): List<Check> {
        val km = context.getSystemService(KeyguardManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        val am = context.getSystemService(AlarmManager::class.java)
        val version = installedVersion(Platform.TIKTOK)
        val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        return listOf(
            Check("a11y", "Accessibility service on", accessibilityOn(), fix = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
            Check("battery", "Battery optimisation off", pm.isIgnoringBatteryOptimizations(context.packageName),
                fix = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)),
            Check("alarms", "Exact alarms allowed", am.canScheduleExactAlarms(), fix = appSettings),
            Check("notifications", "Notifications allowed", NotificationManagerCompat.from(context).areNotificationsEnabled(),
                fix = appSettings, blocking = false),
            Check("lock", "Screen lock is Swipe or None (no PIN)", !km.isDeviceSecure, fix = Intent(Settings.ACTION_SECURITY_SETTINGS)),
            Check("tiktok", "TikTok installed", version != null,
                detail = if (version == null) "TikTok is not installed" else "TikTok $version"),
            Check("tiktok-version", "TikTok version tested with the screen rules", if (version == null) null else rules.isTested(Platform.TIKTOK, version),
                detail = if (version == null || rules.isTested(Platform.TIKTOK, version)) ""
                else "TikTok $version, rules tested on ${rules.load(Platform.TIKTOK).supportedAppVersions.joinToString()}. " +
                    "Posting still runs; it stops safely on any screen the rules don't know.",
                blocking = false),
            Check("language", "Tablet language unchanged", settings.setupLanguage == null || settings.setupLanguage == currentLanguage(),
                detail = "Saved: ${settings.setupLanguage ?: "-"}, now: ${currentLanguage()}"),
            Check("autoupdate", "TikTok auto-update off (Play Store)", if (settings.confirmedAutoUpdateOff) true else null, blocking = false),
            Check("autostart", "Brand autostart setting allowed (if your tablet has one)", if (settings.confirmedAutostart) true else null, blocking = false),
        )
    }

    /** Reasons posting can't run right now. Empty = ready. */
    fun blockingProblems(settings: SettingsEntity): List<String> =
        all(settings).filter { it.blocking && it.ok == false }.map { if (it.detail.isNotEmpty()) "${it.label}: ${it.detail}" else it.label }
}
