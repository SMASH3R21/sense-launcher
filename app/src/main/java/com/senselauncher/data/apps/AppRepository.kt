package com.senselauncher.data.apps

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val launcherApps: LauncherApps? =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps

    private val iconPx: Int = (context.resources.displayMetrics.density * 54f)
        .roundToInt()
        .coerceIn(96, 168)

    private val shortcutIconPx: Int = (context.resources.displayMetrics.density * 48f)
        .roundToInt()
        .coerceIn(72, 144)

    // Keep pre-rasterized ImageBitmaps cached across reloads so Compose receives identical refs
    private val appIconCache = object : LruCache<String, ImageBitmap>(250) {}
    private val shortcutIconCache = object : LruCache<String, ImageBitmap>(120) {}

    suspend fun loadLaunchableApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val ownPackage = context.packageName
        val activeKeys = HashSet<String>(resolveInfos.size)

        val apps = resolveInfos
            .asSequence()
            .filter { it.activityInfo.packageName != ownPackage }
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                val pkg = ri.activityInfo.packageName
                val activityName = ri.activityInfo.name
                val appInfo = ri.activityInfo.applicationInfo
                val label = ri.loadLabel(pm).toString().ifBlank { pkg }
                val cacheKey = "$pkg/$activityName"
                activeKeys.add(cacheKey)

                val iconBitmap = appIconCache.get(cacheKey) ?: run {
                    val rendered = runCatching { ri.loadIcon(pm) }
                        .getOrNull()
                        ?.toSafeImageBitmap(iconPx)
                    if (rendered != null) {
                        appIconCache.put(cacheKey, rendered)
                    }
                    rendered
                }

                AppInfo(
                    packageName = pkg,
                    label = label,
                    activityName = activityName,
                    icon = iconBitmap,
                    category = detectCategory(appInfo, pkg, label)
                )
            }
            .sortedBy { it.labelLower }
            .toList()

        // Evict icons for uninstalled apps
        val snapshot = appIconCache.snapshot()
        for (key in snapshot.keys) {
            if (key !in activeKeys) {
                appIconCache.remove(key)
            }
        }
        apps
    }

    fun hasShortcutHostPermission(): Boolean {
        val service = launcherApps ?: return false
        return runCatching { service.hasShortcutHostPermission() }.getOrDefault(false)
    }

    suspend fun loadAppShortcuts(packageName: String): List<AppShortcutItem> = withContext(Dispatchers.IO) {
        val service = launcherApps ?: return@withContext emptyList()
        if (!hasShortcutHostPermission()) return@withContext emptyList()

        val query = LauncherApps.ShortcutQuery().apply {
            setPackage(packageName)
            setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
        }

        val shortcuts = runCatching {
            service.getShortcuts(query, Process.myUserHandle())
        }.getOrNull().orEmpty()

        val densityDpi = context.resources.displayMetrics.densityDpi

        shortcuts
            .filter { it.isEnabled }
            .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
            .distinctBy { it.id }
            .map { info ->
                val label = info.shortLabel?.toString()?.takeIf { it.isNotBlank() }
                    ?: info.longLabel?.toString()?.takeIf { it.isNotBlank() }
                    ?: info.id
                val cacheKey = "$packageName:${info.id}"
                val icon = shortcutIconCache.get(cacheKey) ?: run {
                    val drawable = runCatching {
                        service.getShortcutIconDrawable(info, densityDpi)
                    }.getOrNull()
                    val rendered = drawable?.toSafeImageBitmap(shortcutIconPx)
                    if (rendered != null) {
                        shortcutIconCache.put(cacheKey, rendered)
                    }
                    rendered
                }

                AppShortcutItem(
                    id = info.id,
                    packageName = packageName,
                    label = label,
                    icon = icon
                )
            }
    }

    suspend fun loadShortcutIcon(packageName: String, shortcutId: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val cacheKey = "$packageName:$shortcutId"
            shortcutIconCache.get(cacheKey)?.let { return@withContext it }

            val service = launcherApps ?: return@withContext null
            if (!hasShortcutHostPermission()) return@withContext null

            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setShortcutIds(listOf(shortcutId))
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            val info = runCatching {
                service.getShortcuts(query, Process.myUserHandle())?.firstOrNull()
            }.getOrNull() ?: return@withContext null

            val drawable = runCatching {
                service.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)
            }.getOrNull() ?: return@withContext null

            drawable.toSafeImageBitmap(shortcutIconPx)?.also {
                shortcutIconCache.put(cacheKey, it)
            }
        }

    fun launchShortcut(packageName: String, shortcutId: String): Boolean {
        val service = launcherApps ?: return false
        return runCatching {
            service.startShortcut(
                packageName,
                shortcutId,
                null,
                null,
                Process.myUserHandle()
            )
            true
        }.getOrDefault(false)
    }

    fun invalidatePackageIcons(packageName: String) {
        appIconCache.snapshot().keys
            .filter { it.startsWith("$packageName/") }
            .forEach { appIconCache.remove(it) }
        shortcutIconCache.snapshot().keys
            .filter { it.startsWith("$packageName:") }
            .forEach { shortcutIconCache.remove(it) }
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

    private fun Drawable.toSafeImageBitmap(targetPx: Int): ImageBitmap? {
        return runCatching {
            val bitmap = if (this is BitmapDrawable && this.bitmap != null && !this.bitmap.isRecycled) {
                val src = this.bitmap
                if (src.width <= targetPx && src.height <= targetPx && src.width == src.height) {
                    src.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    renderDrawableToSquareBitmap(this, targetPx)
                }
            } else {
                renderDrawableToSquareBitmap(this, targetPx)
            }
            bitmap.prepareToDraw()
            bitmap.asImageBitmap()
        }.getOrNull()
    }

    private fun renderDrawableToSquareBitmap(drawable: Drawable, targetPx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val iw = drawable.intrinsicWidth
        val ih = drawable.intrinsicHeight
        if (drawable !is AdaptiveIconDrawable && iw > 0 && ih > 0 && iw != ih) {
            val scale = targetPx.toFloat() / maxOf(iw, ih).toFloat()
            val w = (iw * scale).roundToInt()
            val h = (ih * scale).roundToInt()
            val left = (targetPx - w) / 2
            val top = (targetPx - h) / 2
            drawable.setBounds(left, top, left + w, top + h)
        } else {
            drawable.setBounds(0, 0, targetPx, targetPx)
        }
        drawable.draw(canvas)
        return bitmap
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
        private val _packageChanges = MutableSharedFlow<String?>(extraBufferCapacity = 8)
        val packageChanges: SharedFlow<String?> = _packageChanges.asSharedFlow()

        fun notifyPackageChanged(packageName: String? = null) {
            _packageChanges.tryEmit(packageName)
        }
    }
}
