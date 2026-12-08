/*
 * Copyright 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.ltfan.m3x.material.overlay

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope.SharedContentState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirst
import androidx.compose.ui.util.fastFirstOrNull
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ltfan.m3x.compose.animation.blurTransition
import top.ltfan.m3x.compose.ui.accessibility.SpatialMotionEnabled
import top.ltfan.m3x.material.IconButton
import top.ltfan.m3x.material.MaterialSurfaceEffects
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.TextButton
import top.ltfan.m3x.material.materialSurface
import top.ltfan.m3x.material.rememberSurfaceAppearance
import top.ltfan.m3x.material.theme.extended
import top.ltfan.m3x.overlay.OverlayHandle
import top.ltfan.m3x.overlay.OverlayHost

/**
 * Hosts a [SnackbarHostState] above the overlay content: the current snackbar is drawn on a
 * backdrop surface in the lower area of the window, and each snackbar is dismissed after its
 * duration has elapsed.
 *
 * Interactive use requires an enclosing [OverlayHost]. In inspection-mode previews without one, the
 * snackbar is composed in place without host-managed ordering, modal isolation, back dispatch, or
 * backdrop stacking.
 *
 * @param hostState state of the snackbar queue
 * @param modifier modifier applied to the host
 * @param effects optional surface effects for the default snackbar
 * @param snackbar content used to draw the current snackbar
 * @param sharedContentState the optional shared bounds state for the snackbar and its source page
 *   element, usually created with `rememberSharedContentState`. A snackbar with a null shared state
 *   uses its own appearance animation.
 * @param sharedClipShape the clip shape for shared bounds drawn in the overlay, typically the
 *   snackbar shape
 */
@Composable
public fun OverlaySnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    effects: MaterialSurfaceEffects? = null,
    snackbar: @Composable (SnackbarData) -> Unit = { OverlaySnackbar(it, effects = effects) },
    sharedContentState: SharedContentState? = null,
    sharedClipShape: Shape = SnackbarDefaults.shape,
) {
    val currentSnackbarData = hostState.currentSnackbarData
    val accessibilityManager = LocalAccessibilityManager.current
    LaunchedEffect(currentSnackbarData) {
        if (currentSnackbarData != null) {
            val duration =
                currentSnackbarData.visuals.duration.toDuration(
                    currentSnackbarData.visuals.actionLabel != null,
                    accessibilityManager,
                )
            delay(duration)
            currentSnackbarData.dismiss()
        }
    }

    val paneTitle = OverlayStrings.snackbarPaneTitle()
    val entry = remember { OverlayHandle() }

    // The snackbar host stays in the overlay for as long as it is composed, and each snackbar
    // animates in and out inside the entry.
    MaterialOverlay(
        entry,
        modal = false,
        // The entry stays visible while the host is composed. It reads the current snackbar
        // directly in its content. The snackbar and its layer compose together, so a new message
        // appears without waiting for the owner to forward it.
        visible = { true },
        enter = EnterTransition.None,
        exit = ExitTransition.None,
    ) {
        val currentSnackbar = hostState.currentSnackbarData
        Box(
            modifier =
                modifier
                    // The host fills the window so the current snackbar is drawn in the lower
                    // area of the window, above the content of the page.
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.BottomCenter,
        ) {
            OverlaySnackbarTransition(current = currentSnackbar) { data ->
                Box(
                    Modifier.overlaySharedBounds(sharedContentState, sharedClipShape).semantics {
                        // A snackbar that is leaving stays composed until it has faded out, so
                        // only the current message announces itself and offers the dismiss
                        // action: a message that has left is no longer read and cannot be
                        // dismissed again.
                        if (data === currentSnackbar) {
                            liveRegion = LiveRegionMode.Polite
                            this.paneTitle = paneTitle
                            dismiss {
                                data.dismiss()
                                true
                            }
                        }
                    },
                ) {
                    snackbar(data)
                }
            }
        }
    }
}

/**
 * Each snackbar keeps its measured size while its layers animate foreground blur, opacity, and
 * scale. Retain outgoing messages until their animations finish.
 */
@Composable
private fun OverlaySnackbarTransition(
    current: SnackbarData?,
    content: @Composable (SnackbarData) -> Unit,
) {
    val spatialMotion = SpatialMotionEnabled
    val motionScheme = MaterialTheme.motionScheme
    val items = remember { mutableStateListOf<SnackbarData>() }
    if (current != null && items.none { it === current }) {
        items.add(current)
    }
    Box {
        items.toList().forEach { item ->
            key(item) {
                val visible = item === current
                // The animation starts from the hidden value, so a snackbar that appears is
                // animated into place; an item that leaves is removed once it has faded out.
                val alpha = remember { Animatable(0f) }
                val scale = remember { Animatable(0.8f) }
                LaunchedEffect(visible, spatialMotion) {
                    coroutineScope {
                        launch {
                            alpha.animateTo(
                                if (visible) 1f else 0f,
                                motionScheme.fastEffectsSpec(),
                            )
                        }
                        launch {
                            if (spatialMotion) {
                                scale.animateTo(
                                    if (visible) 1f else 0.8f,
                                    motionScheme.fastSpatialSpec(),
                                )
                            } else {
                                scale.snapTo(1f)
                            }
                        }
                    }
                    if (!visible) items.remove(item)
                }
                Box(
                    Modifier.blurTransition(
                            { alpha.value },
                            maxRadius = MaterialTheme.extended.enterExitBlurRadius,
                        )
                        .graphicsLayer {
                            scaleX = if (spatialMotion) scale.value else 1f
                            scaleY = if (spatialMotion) scale.value else 1f
                        },
                ) {
                    content(item)
                }
            }
        }
    }
}

/**
 * Shows a [SnackbarData] message with an action when it has a label and a dismiss control when
 * requested by its visuals. The selected surface renderer determines its container treatment.
 * Request a dismiss control for [SnackbarDuration.Indefinite] to give users a way to close it.
 *
 * @param snackbarData data for the current snackbar from [SnackbarHostState]
 * @param modifier modifier applied to the snackbar
 * @param actionOnNewLine whether the action is placed on its own line below the message. Use this
 *   layout for a long action label.
 * @param shape the shape of the snackbar
 * @param containerColor the container color of the snackbar
 * @param contentColor the content color of the snackbar
 * @param actionColor color of the action label
 * @param actionContentColor the content color of the action
 * @param dismissActionContentColor the content color of the dismiss action
 * @param effects optional renderer-specific effects applied to the snackbar surface
 */
@Composable
public fun OverlaySnackbar(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier,
    actionOnNewLine: Boolean = false,
    shape: Shape = SnackbarDefaults.shape,
    containerColor: Color = SnackbarDefaults.color,
    contentColor: Color = SnackbarDefaults.contentColor,
    actionColor: Color = SnackbarDefaults.actionColor,
    actionContentColor: Color = SnackbarDefaults.actionContentColor,
    dismissActionContentColor: Color = SnackbarDefaults.dismissActionContentColor,
    effects: MaterialSurfaceEffects? = null,
) {
    val actionLabel = snackbarData.visuals.actionLabel
    val actionComposable: (@Composable () -> Unit)? =
        if (actionLabel != null) {
            @Composable {
                TextButton(
                    colors = MaterialButtonDefaults.textButtonColors(contentColor = actionColor),
                    onClick = { snackbarData.performAction() },
                    content = { Text(actionLabel) },
                )
            }
        } else {
            null
        }
    val dismissActionComposable: (@Composable () -> Unit)? =
        if (snackbarData.visuals.withDismissAction) {
            @Composable {
                val dismissLabel = OverlayStrings.snackbarDismiss()
                OverlayTooltipBox(
                    tooltip = { OverlayPlainTooltip { Text(dismissLabel) } },
                    state = rememberOverlayTooltipState(),
                ) {
                    IconButton(
                        onClick = { snackbarData.dismiss() },
                        content = {
                            Icon(Icons.Filled.Close, contentDescription = dismissLabel)
                        },
                    )
                }
            }
        } else {
            null
        }

    OverlaySnackbar(
        modifier = modifier.padding(12.dp),
        action = actionComposable,
        dismissAction = dismissActionComposable,
        actionOnNewLine = actionOnNewLine,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        actionContentColor = actionContentColor,
        dismissActionContentColor = dismissActionContentColor,
        effects = effects,
        content = { Text(snackbarData.visuals.message) },
    )
}

/**
 * Shows custom snackbar content in a container drawn by the selected surface renderer. The inline
 * layout centers the controls vertically alongside the message.
 *
 * @param modifier modifier applied to the snackbar
 * @param action an optional control for the snackbar's action. Use the theme's inverse primary
 *   color when you need a Material color for a custom action.
 * @param dismissAction an optional control that lets users close a snackbar that stays visible
 *   indefinitely. Use the theme's inverse on-surface color for a custom dismiss control.
 * @param actionOnNewLine whether the action is placed on its own line below the message. Use this
 *   layout for a long action label.
 * @param shape the shape of the snackbar
 * @param containerColor the container color of the snackbar
 * @param contentColor the content color of the snackbar
 * @param actionContentColor the content color of the action
 * @param dismissActionContentColor the content color of the dismiss action
 * @param effects optional renderer-specific effects applied to the snackbar surface
 * @param content the message of the snackbar
 */
@Composable
public fun OverlaySnackbar(
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null,
    dismissAction: @Composable (() -> Unit)? = null,
    actionOnNewLine: Boolean = false,
    shape: Shape = SnackbarDefaults.shape,
    containerColor: Color = SnackbarDefaults.color,
    contentColor: Color = SnackbarDefaults.contentColor,
    actionContentColor: Color = SnackbarDefaults.actionContentColor,
    dismissActionContentColor: Color = SnackbarDefaults.dismissActionContentColor,
    effects: MaterialSurfaceEffects? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        contentColor = contentColor,
    ) {
        val appearance =
            rememberSurfaceAppearance(
                MaterialSurfaceRole.InversePanel,
                containerColor = containerColor,
                contentColor = contentColor,
                effects = effects,
                shape = shape,
            )
        Box(Modifier.materialSurface(appearance, shape)) {
            val textStyle = MaterialTheme.typography.bodyMedium
            val actionTextStyle = MaterialTheme.typography.labelLarge
            CompositionLocalProvider(
                LocalTextStyle provides textStyle,
                LocalContentColor provides appearance.contentColor,
            ) {
                if (actionOnNewLine && action != null) {
                    NewLineButtonSnackbar(
                        text = content,
                        action = action,
                        dismissAction = dismissAction,
                        actionTextStyle = actionTextStyle,
                        actionContentColor = actionContentColor,
                        dismissActionContentColor = dismissActionContentColor,
                    )
                } else {
                    OneRowSnackbar(
                        text = content,
                        action = action,
                        dismissAction = dismissAction,
                        actionTextStyle = actionTextStyle,
                        actionTextColor = actionContentColor,
                        dismissActionColor = dismissActionContentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun NewLineButtonSnackbar(
    text: @Composable () -> Unit,
    action: @Composable () -> Unit,
    dismissAction: @Composable (() -> Unit)?,
    actionTextStyle: TextStyle,
    actionContentColor: Color,
    dismissActionContentColor: Color,
) {
    Column(
        modifier =
            Modifier.widthIn(max = ContainerMaxWidth)
                .fillMaxWidth()
                .padding(start = HorizontalSpacing),
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(vertical = SnackbarVerticalPadding)
                    .padding(end = HorizontalSpacing),
        ) {
            text()
        }

        Row(
            Modifier.align(Alignment.End)
                .padding(
                    bottom = ActionButtonBottomPadding,
                    end = if (dismissAction == null) HorizontalSpacingButtonSide else 0.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides actionContentColor,
                LocalTextStyle provides actionTextStyle,
                content = action,
            )
            if (dismissAction != null) {
                CompositionLocalProvider(
                    LocalContentColor provides dismissActionContentColor,
                    content = dismissAction,
                )
            }
        }
    }
}

@Composable
private fun OneRowSnackbar(
    text: @Composable () -> Unit,
    action: @Composable (() -> Unit)?,
    dismissAction: @Composable (() -> Unit)?,
    actionTextStyle: TextStyle,
    actionTextColor: Color,
    dismissActionColor: Color,
) {
    val textTag = "text"
    val actionTag = "action"
    val dismissActionTag = "dismissAction"
    Layout(
        {
            Box(Modifier.layoutId(textTag).padding(vertical = SnackbarVerticalPadding)) {
                text()
            }
            if (action != null) {
                Box(Modifier.layoutId(actionTag)) {
                    CompositionLocalProvider(
                        LocalContentColor provides actionTextColor,
                        LocalTextStyle provides actionTextStyle,
                        content = action,
                    )
                }
            }
            if (dismissAction != null) {
                Box(Modifier.layoutId(dismissActionTag)) {
                    CompositionLocalProvider(
                        LocalContentColor provides dismissActionColor,
                        content = dismissAction,
                    )
                }
            }
        },
        modifier =
            Modifier.padding(
                start = HorizontalSpacing,
                end = if (dismissAction == null) TextEndExtraSpacing else 0.dp,
            ),
    ) { measurables, constraints ->
        val minContainerHeight = SingleLineContainerHeight.roundToPx()
        val containerWidth = min(constraints.maxWidth, ContainerMaxWidth.roundToPx())
        val actionButtonPlaceable =
            measurables.fastFirstOrNull { it.layoutId == actionTag }?.measure(constraints)
        val dismissButtonPlaceable =
            measurables.fastFirstOrNull { it.layoutId == dismissActionTag }?.measure(constraints)
        val actionButtonWidth = actionButtonPlaceable?.width ?: 0
        val dismissButtonWidth = dismissButtonPlaceable?.width ?: 0
        val extraSpacingWidth = if (dismissButtonWidth == 0) TextEndExtraSpacing.roundToPx() else 0
        val textMaxWidth =
            (containerWidth - actionButtonWidth - dismissButtonWidth - extraSpacingWidth)
                .coerceAtLeast(constraints.minWidth)
        val textPlaceable =
            measurables
                .fastFirst { it.layoutId == textTag }
                .measure(constraints.copy(minHeight = 0, maxWidth = textMaxWidth))

        val containerHeight =
            maxOf(
                minContainerHeight,
                textPlaceable.height,
                actionButtonPlaceable?.height ?: 0,
                dismissButtonPlaceable?.height ?: 0,
            )

        val dismissButtonPlaceX = containerWidth - dismissButtonWidth
        val actionButtonPlaceX = dismissButtonPlaceX - actionButtonWidth

        layout(containerWidth, containerHeight) {
            textPlaceable.placeRelative(0, (containerHeight - textPlaceable.height) / 2)
            actionButtonPlaceable?.placeRelative(
                actionButtonPlaceX,
                (containerHeight - actionButtonPlaceable.height) / 2,
            )
            dismissButtonPlaceable?.placeRelative(
                dismissButtonPlaceX,
                (containerHeight - dismissButtonPlaceable.height) / 2,
            )
        }
    }
}

/**
 * Converts the [SnackbarDuration] of this snackbar to the time it is shown, taking the recommended
 * timeout of the accessibility manager into account.
 *
 * @param hasAction whether the snackbar has an action
 * @param accessibilityManager the accessibility manager of the platform, if any
 */
internal fun SnackbarDuration.toDuration(
    hasAction: Boolean,
    accessibilityManager: AccessibilityManager?,
): Duration {
    val original =
        when (this) {
            SnackbarDuration.Indefinite -> Duration.INFINITE
            SnackbarDuration.Long -> 10000.milliseconds
            SnackbarDuration.Short -> 4000.milliseconds
        }
    if (accessibilityManager == null) {
        return original
    }
    return accessibilityManager
        .calculateRecommendedTimeoutMillis(
            original.inWholeMilliseconds,
            containsIcons = true,
            containsText = true,
            containsControls = hasAction,
        )
        .milliseconds
}

private val ContainerMaxWidth = 600.dp
private val HorizontalSpacing = 16.dp
private val HorizontalSpacingButtonSide = 8.dp
private val TextEndExtraSpacing = 8.dp

// Hosted snackbar content uses Material's internal spacing and container dimensions.
private val SnackbarVerticalPadding = 14.dp
private val ActionButtonBottomPadding = 4.dp
private val SingleLineContainerHeight = 48.dp
