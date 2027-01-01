package com.neuromaniac.phantom.ui.shortcut

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.neuromaniac.phantom.PrivacyKitApplication
import com.neuromaniac.phantom.R
import com.neuromaniac.phantom.data.RootAppController
import com.neuromaniac.phantom.data.SlotMetaCodec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val EXTRA_PROFILE_ID = "profileId"
private const val EXTRA_APP_ID = "appId"
private const val EXTRA_SLOT_ID = "slotId"

/**
 * No-UI trampoline target for home-screen shortcuts pinned from profile details or session slots.
 * Replays the exact same guard, swap, and active-profile export path as in-app actions.
 */
class ShortcutLaunchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as PrivacyKitApplication).container
        val appId = intent.getStringExtra(EXTRA_APP_ID)
        val slotId = intent.getStringExtra(EXTRA_SLOT_ID)

        if (!appId.isNullOrBlank() && !slotId.isNullOrBlank()) {
            if (!SlotMetaCodec.isValidPackageName(appId) || !SlotMetaCodec.isValidSlotId(slotId)) {
                Toast.makeText(this, getString(R.string.shortcut_invalid), Toast.LENGTH_SHORT).show()
                finish()
                return
            }
            lifecycleScope.launch {
                val slot = RootAppController.getSlot(appId, slotId)
                if (slot == null) {
                    Toast.makeText(this@ShortcutLaunchActivity, getString(R.string.shortcut_missing), Toast.LENGTH_SHORT).show()
                    finish()
                    return@launch
                }
                val profile = container.profileRepository.ensureAppProfile(appId)
                container.profileLauncher.checkPreLaunchGuard(profile, this@ShortcutLaunchActivity)?.let { err ->
                    Toast.makeText(this@ShortcutLaunchActivity, err, Toast.LENGTH_LONG).show()
                    finish()
                    return@launch
                }
                val currentActiveSlotId = container.appPreferences.activeSlotId(appId).first()
                if (currentActiveSlotId != slotId) {
                    val swapRes = RootAppController.restoreSlot(
                        packageName = appId,
                        slotId = slotId,
                        currentActiveSlotId = currentActiveSlotId,
                    )
                    if (!swapRes.success) {
                        Toast.makeText(this@ShortcutLaunchActivity, swapRes.message, Toast.LENGTH_LONG).show()
                        finish()
                        return@launch
                    }
                }
                container.profileRepository.applySlotIdentity(
                    profile = profile,
                    rulesRaw = slot.rulesEncoded,
                    valuesRaw = slot.valuesJson,
                    model = slot.deviceModel,
                    manufacturer = slot.deviceManufacturer,
                )
                container.appPreferences.setActiveSlotId(appId, slotId)
                val updated = container.profileRepository.observeForApp(appId).first().firstOrNull() ?: profile
                container.profileLauncher.launch(updated, this@ShortcutLaunchActivity)?.let { error ->
                    Toast.makeText(this@ShortcutLaunchActivity, error, Toast.LENGTH_LONG).show()
                }
                finish()
            }
            return
        }

        val profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1L)
        if (profileId < 0) {
            finish()
            return
        }
        lifecycleScope.launch {
            val profile = container.profileRepository.observeById(profileId).first()
            if (profile == null) {
                Toast.makeText(this@ShortcutLaunchActivity, "This profile no longer exists", Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            container.profileLauncher.launch(profile, this@ShortcutLaunchActivity)?.let { error ->
                Toast.makeText(this@ShortcutLaunchActivity, error, Toast.LENGTH_LONG).show()
            }
            finish()
        }
    }

    companion object {
        fun intentFor(context: Context, profileId: Long): Intent =
            Intent(context, ShortcutLaunchActivity::class.java)
                .putExtra(EXTRA_PROFILE_ID, profileId)
                .setAction(Intent.ACTION_VIEW)

        fun intentForSlot(context: Context, appId: String, slotId: String): Intent =
            Intent(context, ShortcutLaunchActivity::class.java)
                .putExtra(EXTRA_APP_ID, appId)
                .putExtra(EXTRA_SLOT_ID, slotId)
                .setAction(Intent.ACTION_VIEW)
    }
}
