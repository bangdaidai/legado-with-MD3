package io.legado.app.help.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledTaskBackgroundPolicyTest {
    @Test
    fun vendorClassificationDoesNotInferPermission() {
        assertEquals(BackgroundVendor.ZTE, classifyBackgroundVendor("NUBIA", "RedMagic"))
        assertEquals(BackgroundVendor.CUSTOM_ANDROID, classifyBackgroundVendor("Xiaomi", "Redmi"))
        assertEquals(BackgroundVendor.OTHER, classifyBackgroundVendor("Google", "Pixel"))
    }

    @Test
    fun restrictionGuidesToSettingsNotBatteryRequest() {
        val state = ScheduledTaskBackgroundState(true, true, BackgroundVendor.OTHER)
        assertTrue(state.shouldShowFirstGuide)
        assertFalse(state.primaryIsBatteryRequest)
    }

    @Test
    fun ordinaryDefaultOptimizationDoesNotInterruptFirstEnable() {
        val state = ScheduledTaskBackgroundState(false, false, BackgroundVendor.OTHER)
        assertFalse(state.shouldShowFirstGuide)
        assertTrue(state.primaryIsBatteryRequest)
    }
}
