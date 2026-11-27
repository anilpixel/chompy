package com.jeffarese.rexmobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeStabilizerTest {
    private val nav = 84

    @Test
    fun openingKeyboardFollowsAnimationImmediately() {
        val s = ImeStabilizer(holdMs = 350L)

        val closed = s.update(imeTargetBottomPx = 0, imeCurrentBottomPx = 0, navBottomPx = nav, nowMs = 0)
        assertFalse(closed.visible)
        assertEquals(nav, closed.bottomPx)

        // First frame of IME opening animation
        val f1 = s.update(imeTargetBottomPx = 920, imeCurrentBottomPx = 280, navBottomPx = nav, nowMs = 16)
        assertTrue(f1.visible)
        assertEquals(280, f1.bottomPx)
        assertFalse(f1.animateChange)

        val f2 = s.update(imeTargetBottomPx = 920, imeCurrentBottomPx = 640, navBottomPx = nav, nowMs = 32)
        assertEquals(640, f2.bottomPx)

        val settled = s.update(imeTargetBottomPx = 920, imeCurrentBottomPx = 920, navBottomPx = nav, nowMs = 64)
        assertTrue(settled.visible)
        assertEquals(920, settled.bottomPx)
    }

    @Test
    fun switchingImeNeverCollapsesOrFlashesTabs() {
        val s = ImeStabilizer(holdMs = 350L)
        // Keyboard open and settled at 920px
        s.update(920, 920, nav, 100)

        // Old IME starts closing: target drops to 0, current animates down 920 -> 600 -> 200 -> 0
        val d1 = s.update(0, 600, nav, 116)
        assertTrue(d1.visible)
        assertEquals(920, d1.bottomPx)

        val d2 = s.update(0, 200, nav, 150)
        assertTrue(d2.visible)
        assertEquals(920, d2.bottomPx)

        val d3 = s.update(0, 0, nav, 220)
        assertTrue(d3.visible)
        assertEquals(920, d3.bottomPx)

        // 180ms later, new IME opens with slightly different height (860px)
        val n1 = s.update(860, 120, nav, 296)
        assertTrue(n1.visible)
        assertEquals(860, n1.bottomPx)
        assertTrue(n1.animateChange)
    }

    @Test
    fun genuineDismissReleasesAfterHoldWindow() {
        val s = ImeStabilizer(holdMs = 350L)
        s.update(920, 920, nav, 50)

        // Dismiss starts at t=100
        val start = s.update(0, 400, nav, 100)
        assertTrue(start.visible)
        assertEquals(920, start.bottomPx)

        // Still held just before the 350ms window ends (t=449)
        val during = s.update(0, 0, nav, 449)
        assertTrue(during.visible)
        assertEquals(920, during.bottomPx)

        // Released once hold window elapses (t=450)
        val after = s.update(0, 0, nav, 450)
        assertFalse(after.visible)
        assertEquals(nav, after.bottomPx)
    }

    @Test
    fun rapidBackToBackImeSwitchesStayStable() {
        val s = ImeStabilizer(holdMs = 350L)
        s.update(900, 900, nav, 0)

        // Switch 1: 900 -> 0 (200ms) -> 840
        assertEquals(900, s.update(0, 0, nav, 50).bottomPx)
        assertEquals(840, s.update(840, 0, nav, 250).bottomPx)

        // Switch 2: 840 -> 0 (250ms) -> 960
        val mid = s.update(0, 300, nav, 400)
        assertTrue(mid.visible)
        assertEquals(840, mid.bottomPx)

        val finalSnap = s.update(960, 200, nav, 650)
        assertTrue(finalSnap.visible)
        assertEquals(960, finalSnap.bottomPx)
    }

    @Test
    fun interruptingInitialOpenDoesNotJumpToFullHeight() {
        val s = ImeStabilizer(holdMs = 350L)

        // Keyboard starts opening toward 920px, currently at 280px
        val f1 = s.update(imeTargetBottomPx = 920, imeCurrentBottomPx = 280, navBottomPx = nav, nowMs = 16)
        assertTrue(f1.visible)
        assertEquals(280, f1.bottomPx)

        // User cancels/dismisses mid-open: target drops to 0 while current is 240px
        val cancel = s.update(imeTargetBottomPx = 0, imeCurrentBottomPx = 240, navBottomPx = nav, nowMs = 32)
        assertFalse(cancel.visible)
        assertEquals(240, cancel.bottomPx)
        assertFalse(cancel.animateChange)

        // Continues down to nav bar immediately without jumping to 920px
        val end = s.update(imeTargetBottomPx = 0, imeCurrentBottomPx = 0, navBottomPx = nav, nowMs = 64)
        assertFalse(end.visible)
        assertEquals(nav, end.bottomPx)
    }
}
