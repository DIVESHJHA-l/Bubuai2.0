package com.example.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.example.accessibility.ActionExecutionResult

data class LaunchableApp(
    val label: String,
    val packageName: String
)

class InstalledAppLauncher(private val context: Context) {

    private val aliasPackages = mapOf(
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "youtube" to listOf("com.google.android.youtube"),
        "chrome" to listOf("com.android.chrome", "com.chrome.beta"),
        "instagram" to listOf("com.instagram.android"),
        "messages" to listOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"),
        "sms" to listOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
        "gmail" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps"),
        "camera" to listOf("com.android.camera2", "com.google.android.GoogleCamera", "com.sec.android.app.camera"),
        "phone" to listOf("com.google.android.dialer", "com.android.dialer"),
        "dialer" to listOf("com.google.android.dialer", "com.android.dialer"),
        "spotify" to listOf("com.spotify.music"),
        "telegram" to listOf("org.telegram.messenger"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "calendar" to listOf("com.google.android.calendar")
    )

    fun listInstalledApps(): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) null else LaunchableApp(label, pkg)
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    fun openApp(query: String): ActionExecutionResult {
        val clean = query.trim()
        val lower = clean.lowercase()

        if (lower == "settings" || lower == "android settings" || lower == "setting") {
            return try {
                val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                ActionExecutionResult(true, "Opened Android Settings.", verified = true)
            } catch (e: Exception) {
                ActionExecutionResult(false, "Failed to open Settings: ${e.localizedMessage}")
            }
        }

        val pm = context.packageManager
        // 1. Direct package name check
        if (clean.contains(".")) {
            pm.getLaunchIntentForPackage(clean)?.let { launchIntent ->
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return ActionExecutionResult(true, "Launched $clean.", verified = true)
            }
        }

        // 2. Installed apps fuzzy match
        val installed = listInstalledApps()
        val exactMatch = installed.firstOrNull { it.label.equals(clean, ignoreCase = true) }
        val startsWithMatch = installed.firstOrNull { it.label.lowercase().startsWith(lower) }
        val containsMatch = installed.firstOrNull { it.label.lowercase().contains(lower) }

        val target = exactMatch ?: startsWithMatch ?: containsMatch
        if (target != null) {
            val launchIntent = pm.getLaunchIntentForPackage(target.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return ActionExecutionResult(
                    true,
                    "Launched ${target.label} (${target.packageName}).",
                    verified = true
                )
            }
        }

        // 3. Alias packages fallback
        val aliasCandidates = aliasPackages.entries
            .firstOrNull { lower.contains(it.key) }
            ?.value
            .orEmpty()
        for (pkg in aliasCandidates) {
            pm.getLaunchIntentForPackage(pkg)?.let { launchIntent ->
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return ActionExecutionResult(true, "Launched $clean ($pkg).", verified = true)
            }
        }

        return ActionExecutionResult(
            false,
            "App '$clean' is not installed or has no launchable activity on this device."
        )
    }
}
