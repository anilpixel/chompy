package com.jeffarese.rexmobile.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneResizePolicyTest {
    @Test
    fun keyboardOpenHeightOnlyShrinkDoesNotTriggerRemoteResize() {
        val full = RemoteSize(columns = 42, rows = 46)
        val withKeyboard = RemoteSize(columns = 42, rows = 24)
        assertFalse(shouldSendPhoneResize(requested = full, remote = full, target = withKeyboard, force = false))
    }

    @Test
    fun keyboardCloseBackToFullHeightDoesNotTriggerRemoteResize() {
        val full = RemoteSize(columns = 42, rows = 46)
        assertFalse(shouldSendPhoneResize(requested = full, remote = full, target = full, force = false))
    }

    @Test
    fun openingFirstWithKeyboardThenClosingExpandsOnceToFullHeight() {
        val withKeyboard = RemoteSize(columns = 42, rows = 24)
        val full = RemoteSize(columns = 42, rows = 46)
        assertTrue(shouldSendPhoneResize(requested = withKeyboard, remote = withKeyboard, target = full, force = false))
    }

    @Test
    fun columnChangeFromPinchOrRotationAlwaysResizes() {
        val portrait = RemoteSize(columns = 42, rows = 46)
        val landscape = RemoteSize(columns = 92, rows = 20)
        assertTrue(shouldSendPhoneResize(requested = portrait, remote = portrait, target = landscape, force = false))

        val zoomedIn = RemoteSize(columns = 34, rows = 38)
        assertTrue(shouldSendPhoneResize(requested = portrait, remote = portrait, target = zoomedIn, force = false))
    }

    @Test
    fun uiChromeToggleSmallRowDeltaDoesNotTriggerRemoteResize() {
        val base = RemoteSize(columns = 42, rows = 43)
        // Collapsing header / closing search bar / hiding Claude strip (+3 rows)
        assertFalse(shouldSendPhoneResize(requested = base, remote = base, target = RemoteSize(42, 46), force = false))
        // Opening search bar / expanding header (-3 rows)
        assertFalse(shouldSendPhoneResize(requested = base, remote = base, target = RemoteSize(42, 40), force = false))
    }

    @Test
    fun forceResizeAlwaysSends() {
        val full = RemoteSize(columns = 42, rows = 46)
        val withKeyboard = RemoteSize(columns = 42, rows = 24)
        assertTrue(shouldSendPhoneResize(requested = full, remote = full, target = withKeyboard, force = true))
    }

    @Test
    fun desktopWidenedRemoteAlwaysResizesBackEvenIfRequestedMatchesTarget() {
        val phone = RemoteSize(columns = 42, rows = 46)
        val desktop = RemoteSize(columns = 160, rows = 48)
        assertTrue(shouldSendPhoneResize(requested = phone, remote = desktop, target = phone, force = false))
    }

    @Test
    fun unknownRemoteSizeDoesNotBlindlyResize() {
        val phone = RemoteSize(columns = 42, rows = 46)
        assertFalse(shouldSendPhoneResize(requested = null, remote = null, target = phone, force = false))
    }
}
