package top.ltfan.m3x.material.overlay

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import top.ltfan.m3x.compose.animation.core.withDefaultVisibilityThreshold

/** Uses expressive motion toward the menu and a quicker settle toward the FAB. */
internal fun MotionScheme.menuSharedBoundsSpec(expanded: Boolean) =
    (if (expanded) slowSpatialSpec<Rect>() else fastEffectsSpec()).withDefaultVisibilityThreshold(
        Rect.VisibilityThreshold,
    )

@Composable
internal fun rememberMenuSharedBoundsTransform(expanded: () -> Boolean): BoundsTransform {
    val currentExpanded by rememberUpdatedState(expanded)
    val motionScheme = MaterialTheme.motionScheme
    return remember(motionScheme) {
        BoundsTransform { _, _ -> motionScheme.menuSharedBoundsSpec(currentExpanded()) }
    }
}
