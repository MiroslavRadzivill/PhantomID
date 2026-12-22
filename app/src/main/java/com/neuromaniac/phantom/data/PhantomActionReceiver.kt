package com.neuromaniac.phantom.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.neuromaniac.phantom.PrivacyKitApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PhantomActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RESET_IDENTITY) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME)?.takeIf { it.isNotBlank() } ?: return
        val appLabel = intent.getStringExtra(EXTRA_APP_LABEL)?.takeIf { it.isNotBlank() } ?: packageName

        val app = context.applicationContext as? PrivacyKitApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = app.container.profileRepository
                val current = repo.observeForApp(packageName).first().let { list ->
                    list.firstOrNull { !it.archived } ?: list.firstOrNull()
                } ?: repo.ensureAppProfile(packageName)

                val updated = repo.regenerateAllStaticValues(current, activate = current.archived)
                val rootResult = RootAppController.reincarnateClean(packageName)
                app.container.appPreferences.setActiveSlotId(packageName, null)

                val modelLabel = listOfNotNull(
                    updated.customDeviceManufacturer ?: updated.identifierValues["build_manufacturer"],
                    updated.customDeviceName ?: updated.identifierValues["build_model"],
                ).joinToString(" ").ifBlank { "Новый профиль" }
                val androidId = updated.identifierValues["android_id"]?.take(8) ?: "—"

                val title = if (rootResult.success) {
                    "Сброшено: $appLabel"
                } else {
                    "ID обновлён: $appLabel"
                }
                val shortText = "$modelLabel • ID: $androidId…"
                val detailText = if (rootResult.success) {
                    "Новая личность: $modelLabel\nAndroid ID: $androidId…\nДанные приложения, внешние маркеры и песочница очищены."
                } else {
                    "Новая личность: $modelLabel\nAndroid ID: $androidId…\n${rootResult.message}"
                }

                PhantomNotifier.postActionNotification(
                    context = context,
                    packageName = packageName,
                    appLabel = appLabel,
                    title = title,
                    shortText = shortText,
                    detailText = detailText,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_RESET_IDENTITY = "com.neuromaniac.phantom.ACTION_RESET_IDENTITY"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_APP_LABEL = "app_label"
    }
}
