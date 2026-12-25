package com.neuromaniac.phantom.ui.profilestab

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
    fun formatGroupSummary_listsAppsAndSpoofMode() {
        val g = TemplateGroup(
            groupKey = "k",
            templateName = "Samsung Galaxy S25 Ultra (SM-S938B)",
            appNames = listOf("Instagram", "Telegram", "TikTok", "YouTube"),
            randomCount = 1,
            profileCount = 4,
            representativeProfileId = 1L,
        )
        assertEquals(
            "Instagram, Telegram, TikTok и ещё 1 • рандом: 1 из 4",
            formatGroupSummary(g),
        )
    }
}
