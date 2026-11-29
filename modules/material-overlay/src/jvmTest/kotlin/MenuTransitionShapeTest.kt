package top.ltfan.m3x.material.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.compose.animation.InterpolatedShape
import top.ltfan.m3x.material.LocalMaterialSurfaceRenderer
import top.ltfan.m3x.material.MaterialSurfaceAppearance
import top.ltfan.m3x.material.MaterialSurfaceEdge
import top.ltfan.m3x.material.MaterialSurfaceEffects
import top.ltfan.m3x.material.MaterialSurfaceRenderer
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.MaterialSurfaceStyle
import top.ltfan.m3x.material.PlainMaterialSurfaceRenderer
import top.ltfan.m3x.overlay.LocalOverlayAnimatedVisibilityScope
import top.ltfan.m3x.overlay.LocalSharedElementTransitionsEnabled
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState

class MenuTransitionShapeTest {

    @Test
    fun menuTransitionDirectionUsesEveryAnchorEdge() {
        val anchor = IntRect(100, 100, 150, 150)
        assertOffset(Offset(0f, -1f), menuTransitionDirection(anchor, IntRect(100, 150, 200, 250)))
        assertOffset(Offset(0f, 1f), menuTransitionDirection(anchor, IntRect(100, 0, 200, 100)))
        assertOffset(Offset(-1f, 0f), menuTransitionDirection(anchor, IntRect(150, 100, 250, 200)))
        assertOffset(Offset(1f, 0f), menuTransitionDirection(anchor, IntRect(0, 100, 100, 200)))
        val diagonal = 1f / sqrt(2f)
        assertOffset(
            Offset(-diagonal, -diagonal),
            menuTransitionDirection(anchor, IntRect(150, 150, 250, 250)),
        )
        assertOffset(Offset.Zero, menuTransitionDirection(anchor, IntRect(100, 120, 200, 200)))
    }

    @Test
    fun anchorSpacingUsesOnlyTheRoomRemainingAtTheWindowEdge() {
        val upstream =
            object : DropdownMenuPopupPositionProvider {
                override val transformOrigin = TransformOrigin(0f, 0.5f)

                override fun calculatePosition(
                    anchorBounds: IntRect,
                    windowSize: IntSize,
                    layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset = IntOffset(360, 100)
            }
        val position =
            AnchoredDropdownMenuPositionProvider(upstream, 4)
                .calculatePosition(
                    anchorBounds = IntRect(312, 100, 360, 148),
                    windowSize = IntSize(400, 400),
                    layoutDirection = LayoutDirection.Ltr,
                    popupContentSize = IntSize(38, 48),
                )
        assertEquals(IntOffset(362, 100), position)
    }

    @Test
    fun explicitAnchorPositionUsesUpstreamFallback() = runComposeUiTest {
        var provider: DropdownMenuPopupPositionProvider? = null
        setContent {
            val currentProvider =
                MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above)
            SideEffect {
                provider = currentProvider
            }
        }
        waitForIdle()
        val position =
            provider!!.calculatePosition(
                anchorBounds = IntRect(40, 10, 120, 50),
                windowSize = IntSize(400, 400),
                layoutDirection = LayoutDirection.Ltr,
                popupContentSize = IntSize(120, 160),
            )
        assertTrue(position.y >= 50, "The preferred above position must fall back below")
        assertTrue(position.y + 160 <= 400)
    }

    @Test
    fun anchorSpacingFollowsTheResolvedMenuEdgeAndPreservesUpstreamOrigin() = runComposeUiTest {
        val providers = mutableMapOf<MenuAnchorPosition, DropdownMenuPopupPositionProvider>()
        setContent {
            providers[MenuAnchorPosition.Below] =
                MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
            providers[MenuAnchorPosition.Above] =
                MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above)
            providers[MenuAnchorPosition.Left] =
                MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Left)
            providers[MenuAnchorPosition.Right] =
                MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Right)
        }
        waitForIdle()

        val window = IntSize(400, 400)
        val menuSize = IntSize(120, 80)
        val cases =
            listOf(
                MenuAnchorPosition.Below to IntRect(150, 160, 206, 216),
                MenuAnchorPosition.Above to IntRect(150, 220, 206, 276),
                MenuAnchorPosition.Left to IntRect(240, 150, 296, 206),
                MenuAnchorPosition.Right to IntRect(120, 150, 176, 206),
            )
        for ((anchorPosition, anchorBounds) in cases) {
            val upstream = providers.getValue(anchorPosition)
            val spaced = AnchoredDropdownMenuPositionProvider(upstream, anchorSpacing = 4)
            upstream.calculatePosition(anchorBounds, window, LayoutDirection.Ltr, menuSize)
            val position =
                spaced.calculatePosition(
                    anchorBounds = anchorBounds,
                    windowSize = window,
                    layoutDirection = LayoutDirection.Ltr,
                    popupContentSize = menuSize,
                )
            val menuBounds = IntRect(offset = position, size = menuSize)
            when (anchorPosition) {
                MenuAnchorPosition.Below -> assertEquals(4, menuBounds.top - anchorBounds.bottom)

                MenuAnchorPosition.Above -> assertEquals(4, anchorBounds.top - menuBounds.bottom)

                MenuAnchorPosition.Left -> assertEquals(4, anchorBounds.left - menuBounds.right)

                MenuAnchorPosition.Right -> assertEquals(4, menuBounds.left - anchorBounds.right)

                else -> error("Unexpected anchor position: $anchorPosition")
            }
            assertEquals(upstream.transformOrigin, spaced.transformOrigin)
        }
    }

    @Test
    fun cornerInterpolationPreservesPhysicalCornersAndClampsProgress() = runComposeUiTest {
        var progress = 0f
        val shape =
            InterpolatedShape(
                AbsoluteRoundedCornerShape(4.dp, 8.dp, 12.dp, 16.dp),
                AbsoluteRoundedCornerShape(20.dp, 24.dp, 28.dp, 32.dp),
            ) {
                progress
            }
        for (direction in LayoutDirection.entries) {
            progress = 0.5f
            val outline =
                shape.createOutline(Size(200f, 200f), direction, Density(1f)) as Outline.Rounded
            assertEquals(12f, outline.roundRect.topLeftCornerRadius.x)
            assertEquals(16f, outline.roundRect.topRightCornerRadius.x)
            progress = -0.2f
            assertEquals(4f, shape.radius(direction))
            progress = 1.2f
            assertEquals(20f, shape.radius(direction))
        }
    }

    @Test
    fun cornersFollowVisibilityEffectsMotionAndReverseContinuously() = runComposeUiTest {
        mainClock.autoAdvance = false
        var visible by mutableStateOf(false)
        var animated: Shape? = null
        val motion =
            object : MotionScheme by MotionScheme.expressive() {
                override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
                    tween(1_000, easing = LinearEasing)
            }
        setContent {
            MaterialTheme(motionScheme = motion) {
                AnimatedVisibility(visible) {
                    CompositionLocalProvider(LocalOverlayAnimatedVisibilityScope provides this) {
                        val shape =
                            rememberMenuTransitionShape(
                                RoundedCornerShape(28.dp),
                                RoundedCornerShape(4.dp),
                                Size(200f, 200f),
                            )
                        SideEffect { animated = shape }
                    }
                }
            }
        }
        runOnIdle { visible = true }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(256)
        val opening = animated!!.radius()
        assertTrue(
            opening in 20f..24f,
            "The slow effects spec must control corner progress: $opening",
        )
        runOnIdle { visible = false }
        mainClock.advanceTimeByFrame()
        val reversed = animated.radius()
        assertTrue(
            abs(reversed - opening) < 1f,
            "Reversal must preserve the current radius",
        )
        mainClock.advanceTimeBy(256)
        assertTrue(animated.radius() > reversed, "Closing must return toward the button radius")
        mainClock.advanceTimeBy(1_100)
        runOnIdle { visible = true }
        mainClock.advanceTimeBy(1_100)
        assertEquals(4f, animated.radius())
    }

    @Test
    fun expressiveCornersSettleWithoutAnImperceptibleTailOrBounce() = runComposeUiTest {
        mainClock.autoAdvance = false
        var visible by mutableStateOf(false)
        var animated: Shape? = null
        setContent {
            MaterialTheme(motionScheme = MotionScheme.expressive()) {
                AnimatedVisibility(visible) {
                    CompositionLocalProvider(LocalOverlayAnimatedVisibilityScope provides this) {
                        val shape =
                            rememberMenuTransitionShape(
                                RoundedCornerShape(28.dp),
                                RoundedCornerShape(4.dp),
                                Size(200f, 200f),
                            )
                        SideEffect { animated = shape }
                    }
                }
            }
        }
        runOnIdle { visible = true }
        mainClock.advanceTimeByFrame()
        var previous = 28f
        repeat(16) {
            mainClock.advanceTimeBy(16)
            val radius = animated!!.radius()
            assertTrue(
                radius in 4f..previous,
                "Corners must converge without bounce: $previous -> $radius",
            )
            previous = radius
        }
        assertEquals(4f, previous, "A subpixel corner tail must not keep the transition running")
        mainClock.advanceTimeBy(400)
        assertEquals(4f, animated!!.radius())
    }

    @Test fun fabMenuUsesButtonCornersWhenSharedTransitionsAreEnabled() = verifyFabMenuShape(true)

    @Test fun fabMenuKeepsMenuCornersByDefault() = verifyFabMenuShape(false)

    private fun verifyFabMenuShape(shared: Boolean) = runComposeUiTest {
        mainClock.autoAdvance = false
        var expanded by mutableStateOf(false)
        var panelShape: Shape? = null
        val renderer =
            object : MaterialSurfaceRenderer by PlainMaterialSurfaceRenderer {
                @Composable
                override fun appearance(
                    role: MaterialSurfaceRole,
                    style: MaterialSurfaceStyle?,
                    containerColor: Color,
                    contentColor: Color,
                    effects: MaterialSurfaceEffects?,
                    shape: Shape,
                    excludedEdges: Set<MaterialSurfaceEdge>,
                ): MaterialSurfaceAppearance {
                    if (role == MaterialSurfaceRole.Panel) panelShape = shape
                    return PlainMaterialSurfaceRenderer.appearance(
                        role,
                        style,
                        containerColor,
                        contentColor,
                        effects,
                        shape,
                        excludedEdges,
                    )
                }
            }
        val motion =
            object : MotionScheme by MotionScheme.expressive() {
                override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
                    tween(1_000, easing = LinearEasing)
            }
        setContent {
            MaterialTheme(motionScheme = motion) {
                CompositionLocalProvider(
                    LocalMaterialSurfaceRenderer provides renderer,
                    LocalSharedElementTransitionsEnabled provides shared,
                ) {
                    OverlayHost(remember { OverlayHostState() }) {
                        MenuFloatingActionButton(
                            expanded = { expanded },
                            onExpandedChange = { expanded = it },
                            shape = RoundedCornerShape(28.dp),
                            menuShape = RoundedCornerShape(4.dp),
                            buttonContent = { Box(Modifier.size(24.dp)) },
                            menuContent = { Box(Modifier.size(160.dp)) },
                        )
                    }
                }
            }
        }
        mainClock.advanceTimeBy(1_100)
        runOnIdle { expanded = true }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(256)
        if (shared) assertTrue(panelShape!!.radius() in 20f..24f)
        else assertEquals(4f, panelShape!!.radius())
        mainClock.advanceTimeBy(1_100)
        assertEquals(4f, panelShape.radius())
        runOnIdle { expanded = false }
        mainClock.advanceTimeBy(256)
        if (shared) assertTrue(panelShape.radius() in 8f..12f)
        else assertEquals(4f, panelShape.radius())
    }

    private fun Shape.radius(direction: LayoutDirection = LayoutDirection.Ltr): Float =
        (createOutline(Size(200f, 200f), direction, Density(1f)) as Outline.Rounded)
            .roundRect
            .topLeftCornerRadius
            .x

    private fun assertOffset(expected: Offset, actual: Offset) {
        assertTrue(
            abs(expected.x - actual.x) < 0.001f && abs(expected.y - actual.y) < 0.001f,
            "Expected $expected but was $actual",
        )
    }
}
