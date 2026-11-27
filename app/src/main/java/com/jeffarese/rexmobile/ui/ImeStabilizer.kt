package com.jeffarese.rexmobile.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Stabilizes IME visibility and bottom inset height across input method switches.
 *
 * When the user switches keyboards on Android, the old IME closes (dropping `imeAnimationTarget`
 * to 0 and animating `ime` down frame by frame) and the new IME opens ~100–250ms later. Without
 * holding the peak height briefly, the terminal header tabs flash in and out and the terminal
 * viewport collapses and re-expands.
 */
internal class ImeStabilizer(private val holdMs: Long = IME_SWITCH_HOLD_MS) {
    var stableVisible: Boolean = false
        private set
    var lockedBottomPx: Int = 0
        private set
    var opening: Boolean = false
        private set
    private var pendingHideSinceMs: Long? = null

    data class Snapshot(val visible: Boolean, val bottomPx: Int, val animateChange: Boolean)

    fun update(imeTargetBottomPx: Int, imeCurrentBottomPx: Int, navBottomPx: Int, nowMs: Long): Snapshot {
        val targetOpen = imeTargetBottomPx > navBottomPx
        if (targetOpen) {
            pendingHideSinceMs = null
            if (!stableVisible) {
                stableVisible = true
                opening = imeCurrentBottomPx < imeTargetBottomPx
                lockedBottomPx = imeTargetBottomPx
                return Snapshot(
                    visible = true,
                    bottomPx = maxOf(imeCurrentBottomPx, navBottomPx),
                    animateChange = false,
                )
            }
            lockedBottomPx = imeTargetBottomPx
            if (opening) {
                if (imeCurrentBottomPx >= imeTargetBottomPx) {
                    opening = false
                    return Snapshot(visible = true, bottomPx = imeTargetBottomPx, animateChange = false)
                }
                return Snapshot(
                    visible = true,
                    bottomPx = maxOf(imeCurrentBottomPx, navBottomPx),
                    animateChange = false,
                )
            }
            return Snapshot(visible = true, bottomPx = maxOf(imeTargetBottomPx, navBottomPx), animateChange = true)
        }

        if (stableVisible) {
            // If the initial open animation was interrupted before settling, follow it straight back down
            // instead of jumping up to the full locked height.
            if (opening) {
                stableVisible = false
                opening = false
                lockedBottomPx = 0
                pendingHideSinceMs = null
                return Snapshot(
                    visible = false,
                    bottomPx = maxOf(imeCurrentBottomPx, navBottomPx),
                    animateChange = false,
                )
            }
            val since = pendingHideSinceMs ?: nowMs.also { pendingHideSinceMs = it }
            if (nowMs - since < holdMs) {
                return Snapshot(visible = true, bottomPx = maxOf(lockedBottomPx, navBottomPx), animateChange = true)
            }
            stableVisible = false
            lockedBottomPx = 0
            pendingHideSinceMs = null
        }
        return Snapshot(visible = false, bottomPx = navBottomPx, animateChange = true)
    }

    companion object {
        const val IME_SWITCH_HOLD_MS = 350L
    }
}

data class StableImeState(
    val visible: Boolean,
    val bottomPadding: Dp,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberStableImeState(): StableImeState {
    val density = LocalDensity.current
    val orientation = LocalConfiguration.current.orientation
    val imeTargetBottom = WindowInsets.imeAnimationTarget.getBottom(density)
    val imeCurrentBottom = WindowInsets.ime.getBottom(density)
    val navBottom = WindowInsets.navigationBars.getBottom(density)

    val stabilizer = remember(orientation) { ImeStabilizer() }
    var settleTick by remember(orientation) { mutableIntStateOf(0) }

    val targetOpen = imeTargetBottom > navBottom
    LaunchedEffect(orientation, targetOpen) {
        if (!targetOpen && stabilizer.stableVisible && !stabilizer.opening) {
            delay(ImeStabilizer.IME_SWITCH_HOLD_MS + 16L)
            settleTick++
        }
    }

    // Read settleTick so recomposition runs when the hold window expires.
    @Suppress("UNUSED_EXPRESSION")
    settleTick
    val snap = stabilizer.update(
        imeTargetBottomPx = imeTargetBottom,
        imeCurrentBottomPx = imeCurrentBottom,
        navBottomPx = navBottom,
        nowMs = SystemClock.uptimeMillis(),
    )
    val rawDp = with(density) { snap.bottomPx.toDp() }.coerceAtLeast(0.dp)
    val animatedBottom = remember(orientation) { Animatable(rawDp, Dp.VectorConverter) }
    LaunchedEffect(rawDp, snap.animateChange) {
        if (snap.animateChange) {
            animatedBottom.animateTo(rawDp, tween(durationMillis = 140))
        } else {
            animatedBottom.snapTo(rawDp)
        }
    }
    val effectiveDp = if (snap.animateChange) animatedBottom.value else rawDp
    return StableImeState(visible = snap.visible, bottomPadding = effectiveDp.coerceAtLeast(0.dp))
}
