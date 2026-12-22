package com.neuromaniac.phantom.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.neuromaniac.phantom.data.model.AppInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Resolves installed apps via PackageManager without eagerly decoding icons,
 * backed by an in-memory cache and a lightweight disk cache for instant startup.
 */
class AppResolver(private val context: Context) {
    private val cache = mutableMapOf<String, AppInfo>()
    private val prefs by lazy { context.getSharedPreferences("phantom_apps_cache", Context.MODE_PRIVATE) }

    fun resolve(packageName: String): AppInfo = synchronized(cache) {
        cache.getOrPut(packageName) {
            val pm = context.packageManager
            runCatching {
                val info = pm.getApplicationInfo(packageName, 0)
                val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                AppInfo(
                    id = packageName,
                    name = pm.getApplicationLabel(info).toString(),
                    packageName = packageName,
                    icon = null,
                    isSystem = isSystem,
                )
            }.getOrDefault(AppInfo(id = packageName, name = packageName, packageName = packageName))
        }
    }

    fun loadCachedApps(): List<AppInfo> {
        val raw = prefs.getString("apps_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<AppInfo>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("p")
                if (pkg.isBlank()) continue
                val app = AppInfo(
                    id = pkg,
                    name = o.optString("n", pkg),
                    packageName = pkg,
                    icon = null,
                    isSystem = o.optBoolean("s", false),
                )
                list += app
                synchronized(cache) { cache.putIfAbsent(pkg, app) }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun saveCachedApps(apps: List<AppInfo>) {
        runCatching {
            val arr = JSONArray()
            for (app in apps) {
                arr.put(
                    JSONObject().apply {
                        put("p", app.packageName)
                        put("n", app.name)
                        put("s", app.isSystem)
                    },
                )
            }
            prefs.edit().putString("apps_v1", arr.toString()).apply()
        }
    }

    fun listLaunchableApps(): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .asSequence()
            .map { it.activityInfo.packageName }
            .filter { it != context.packageName }
            .distinct()
            .map { resolve(it) }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    /** Fast pass: only resolves user apps + explicit packages (e.g., already-enabled system apps). */
    fun listUserAppsFast(extraPackages: Set<String> = emptySet()): List<AppInfo> {
        val pm = context.packageManager
        val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        if (installed.isEmpty()) return listLaunchableApps()
        return installed
            .asSequence()
            .filter { it.packageName != context.packageName }
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName in extraPackages }
            .map { info -> resolveFromInfo(pm, info) }
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    fun listAllApps(includeSystem: Boolean = true): List<AppInfo> {
        val pm = context.packageManager
        val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        if (installed.isEmpty()) return listLaunchableApps()
        return installed
            .asSequence()
            .filter { it.packageName != context.packageName }
            .filter { includeSystem || (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map { info -> resolveFromInfo(pm, info) }
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    private fun resolveFromInfo(pm: android.content.pm.PackageManager, info: ApplicationInfo): AppInfo {
        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        return synchronized(cache) {
            cache.getOrPut(info.packageName) {
                AppInfo(
                    id = info.packageName,
                    name = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName),
                    packageName = info.packageName,
                    icon = null,
                    isSystem = isSystem,
                )
            }
        }
    }
}
