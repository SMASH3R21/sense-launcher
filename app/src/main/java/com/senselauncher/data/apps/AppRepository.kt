package com.senselauncher.data.apps

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    suspend fun loadLaunchableApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val ownPackage = context.packageName

        resolveInfos
            .asSequence()
            .filter { it.activityInfo.packageName != ownPackage }
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                val pkg = ri.activityInfo.packageName
                val appInfo = ri.activityInfo.applicationInfo
                val label = ri.loadLabel(pm).toString().ifBlank { pkg }
                val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                AppInfo(
                    packageName = pkg,
                    label = label,
                    activityName = ri.activityInfo.name,
                    icon = icon,
                    category = detectCategory(appInfo, pkg, label)
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun launchApp(packageName: String): Boolean {
        val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openWebSearch(query: String) {
        val url = "https://www.google.com/search?q=${Uri.encode(query)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun isDefaultLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == context.packageName
    }

    fun requestDefaultLauncher() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
                return
            }
        }
        val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun detectCategory(appInfo: ApplicationInfo, pkg: String, label: String): AppCategory {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return AppCategory.MEDIA
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.SOCIAL
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return AppCategory.PRODUCTIVITY
                ApplicationInfo.CATEGORY_MAPS,
                ApplicationInfo.CATEGORY_NEWS -> return AppCategory.TOOLS
            }
        }

        val text = "${pkg.lowercase()} ${label.lowercase()}"
        return when {
            listOf("whatsapp", "telegram", "instagram", "twitter", "discord", "reddit", "signal", "snapchat", "tiktok", "facebook", "messenger").any { it in text } ->
                AppCategory.SOCIAL
            listOf("spotify", "youtube", "netflix", "music", "podcast", "twitch", "vlc", "prime", "gallery", "photos", "camera", "soundcloud").any { it in text } ->
                AppCategory.MEDIA
            listOf("slack", "notion", "docs", "sheets", "drive", "gmail", "outlook", "calendar", "notes", "keep", "tasks", "linear", "jira", "zoom", "teams", "meet", "office").any { it in text } ->
                AppCategory.PRODUCTIVITY
            listOf("bank", "pay", "wallet", "venmo", "cash", "paypal", "robinhood", "coinbase", "finance", "upi", "gpay", "phonepe", "paytm").any { it in text } ->
                AppCategory.FINANCE
            listOf("amazon", "shop", "ebay", "store", "walmart", "flipkart", "uber", "eats", "doordash", "swiggy", "zomato").any { it in text } ->
                AppCategory.SHOPPING
            listOf("settings", "calculator", "clock", "alarm", "maps", "weather", "files", "browser", "chrome", "firefox", "brave", "translate", "authenticator", "password").any { it in text } ->
                AppCategory.TOOLS
            listOf("game", "chess", "minecraft", "pubg", "clash", "roblox").any { it in text } ->
                AppCategory.GAMES
            else -> AppCategory.OTHER
        }
    }

    companion object {
        private val _packageChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val packageChanges: SharedFlow<Unit> = _packageChanges.asSharedFlow()

        fun notifyPackageChanged() {
            _packageChanges.tryEmit(Unit)
        }
    }
}
