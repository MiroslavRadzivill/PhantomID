package com.neuromaniac.phantom.ui.profilestab

import com.neuromaniac.phantom.data.model.AppInfo
import com.neuromaniac.phantom.data.model.RandomDevicePresets
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilesLabelTest {

    @Test
    fun friendlyLabel_mapsKnownModelCodesAndFallsBackCleanly() {
        assertEquals(
            "Samsung Galaxy S25 Ultra (SM-S938B)",
            RandomDevicePresets.friendlyLabel("SM-S938B", "samsung"),
        )
        assertEquals(
            "ASUS ROG Phone 9 (ASUS_AI2501)",
            RandomDevicePresets.friendlyLabel("ASUS_AI2501", "asus"),
        )
        assertEquals(
            "OnePlus 13 (CPH2653)",
            RandomDevicePresets.friendlyLabel("CPH2653", "OnePlus"),
        )
        assertEquals(
            "Google Pixel 9 Pro",
            RandomDevicePresets.friendlyLabel("Pixel 9 Pro", "Google"),
        )
        assertEquals(
            "Sony XQ-EC54",
            RandomDevicePresets.friendlyLabel("XQ-EC54", "Sony"),
        )
    }

    @Test
    fun formatProfileRowSummary_staysCompactAndMarksUninstalled() {
        assertEquals(
            "Samsung Galaxy S25 Ultra",
            stripModelCodeSuffix("Samsung Galaxy S25 Ultra (SM-S938B)"),
        )
        val installed = ProfileRowItem(
            profileId = 1L,
            appId = "com.example.utool",
            appInfo = AppInfo("com.example.utool", "Utool", null, false),
            appName = "Utool",
            isInstalled = true,
            deviceLabel = "Samsung Galaxy S25 Ultra",
            deviceCode = "SM-S938B",
            isRandomPerLaunch = false,
        )
        assertEquals("Samsung Galaxy S25 Ultra • фикс.", formatProfileRowSummary(installed))

        val removed = installed.copy(isInstalled = false, isRandomPerLaunch = true)
        assertEquals("Samsung Galaxy S25 Ultra • рандом • удалено", formatProfileRowSummary(removed))
    }
}
