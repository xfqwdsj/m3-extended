/*
 * Copyright 2025 Kyant
 *
 * Modified for M3X.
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

package top.ltfan.m3x.material.backdrop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.time.Duration
import top.ltfan.m3x.backdrop.BackdropEffectScope
import top.ltfan.m3x.backdrop.LocalBackdrop
import top.ltfan.m3x.backdrop.LocalBackdropHdrHeadroom
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberCombinedBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.drawBackdrop
import top.ltfan.m3x.backdrop.effects.indicatorLens
import top.ltfan.m3x.backdrop.interaction.InteractionLight
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.interaction.interactionLight
import top.ltfan.m3x.backdrop.interaction.interactionLightSource
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.backdrop.shadow.innerShadow
import top.ltfan.m3x.backdrop.shadow.shadow
import top.ltfan.m3x.compose.foundation.gestures.DampedDragState
import top.ltfan.m3x.compose.ui.accessibility.BackgroundTransparencyEnabled
import top.ltfan.m3x.material.FloatingBottomBarRenderer
import top.ltfan.m3x.material.FloatingBottomBarVisuals
import top.ltfan.m3x.material.MaterialSurfaceEffects
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.ProvideFloatingBottomBarTabScale
import top.ltfan.m3x.material.backdrop.theme.GlassMaterials
import top.ltfan.m3x.material.backdrop.theme.backdrop
import top.ltfan.m3x.material.theme.extended

/** Backdrop-specific effects for the floating indicator's press progress. */
public class BackdropIndicatorEffects(public val block: BackdropEffectScope.(Float) -> Unit) :
    MaterialSurfaceEffects

/** Supplies a Backdrop indicator effect chain to the renderer-independent bar. */
public fun backdropIndicatorEffects(
    block: BackdropEffectScope.(Float) -> Unit,
): MaterialSurfaceEffects = BackdropIndicatorEffects(block)

/**
 * Optical integration for the ordinary floating bar's single interaction and layout implementation.
 */
public object BackdropFloatingBottomBarRenderer : FloatingBottomBarRenderer {
    @Composable
    override fun appearance(shape: Shape): FloatingBottomBarVisuals {
        val colorScheme = MaterialTheme.colorScheme
        val accentColor = colorScheme.primary
        (val control, val floatingBarRollOff, val presetIndicator = indicatorEffects) =
            MaterialTheme.extended.backdrop
        val bar =
            remember(control, floatingBarRollOff) {
                control.copy(
                    style =
                        control.style adjust@{
                            val select = optics ?: return@adjust
                            optics = { dark ->
                                val optics = select(dark)
                                if (!dark || optics.face.luminanceRollOff == 0f) optics
                                else
                                    optics.copy(
                                        face =
                                            optics.face.copy(
                                                luminanceRollOff = floatingBarRollOff,
                                            ),
                                    )
                            }
                        },
                )
            }
        val appearance =
            rememberMaterialAppearance(
                MaterialSurfaceRole.Control,
                material = bar,
                containerColor = colorScheme.surface,
                contentColor = colorScheme.onSurface,
                shape = shape,
            )
        val containerColor =
            if (LocalBackdrop.current == null) appearance.fallback else appearance.tint
        val highlightColor = colorScheme.onSurface

        val reduceTransparency = !BackgroundTransparencyEnabled
        val sourceBackdrop = LocalBackdrop.current?.backdrop
        // Export the panel before its children. Only the selected glyphs need a second recording.
        val panel =
            if (sourceBackdrop != null) rememberLayerBackdrop(tileMode = TileMode.Decal) else null
        val tabsBackdrop =
            if (sourceBackdrop != null) rememberLayerBackdrop(tileMode = TileMode.Decal) else null
        val combinedBackdrop =
            if (sourceBackdrop != null && panel != null && tabsBackdrop != null) {
                rememberCombinedBackdrop(sourceBackdrop, panel)
            } else {
                null
            }

        fun GraphicsLayerScope.panelScale(progress: Float): Float =
            lerp(1f, 1f + 16.dp.toPx() / size.width, progress)

        return object : FloatingBottomBarVisuals {
            override val hasSource: Boolean = sourceBackdrop != null
            override val hasIndicatorSource: Boolean = combinedBackdrop != null
            override val containerColor: Color = containerColor
            override val contentColor: Color = appearance.contentColor

            @Composable
            override fun Modifier.barModifier(spatialPressFraction: () -> Float): Modifier {
                return if (sourceBackdrop == null) this
                else
                    materialBackdropSurface(
                        appearance,
                        shape,
                        exportedBackdrop = panel,
                        observeInput = false,
                        layerBlock = {
                            scaleX = panelScale(spatialPressFraction())
                            scaleY = scaleX
                        },
                    )
            }

            @Composable
            override fun Modifier.indicatorModifier(
                dampedDragAnimation: DampedDragState,
                pressFraction: () -> Float,
                indicatorEffects: MaterialSurfaceEffects?,
            ): Modifier {
                val custom = indicatorEffects as BackdropIndicatorEffects? ?: presetIndicator
                val split =
                    custom === GlassMaterials.Indicator &&
                        !reduceTransparency &&
                        isRuntimeShaderSupported()
                val headroom = LocalBackdropHdrHeadroom.current
                return if (combinedBackdrop == null || tabsBackdrop == null) {
                    background(colorScheme.surfaceContainerHighest, shape)
                        .border(1.dp, colorScheme.outline, shape)
                } else {
                    drawBackdrop(
                            backdrop =
                                if (split) combinedBackdrop
                                else rememberCombinedBackdrop(combinedBackdrop, tabsBackdrop),
                            shape = { shape },
                            layerBlock = {
                                if (
                                    !appearance.reduceMotion && size.width > 0f && size.height > 0f
                                ) {
                                    val lift = 16.dp.toPx() * dampedDragAnimation.scaleProgress
                                    val stretch =
                                        (abs(dampedDragAnimation.velocity) / 10f).fastCoerceIn(
                                            0f,
                                            .15f,
                                        )
                                    scaleX = (1f + lift / size.width) * (1f + stretch)
                                    scaleY = (1f + lift / size.height) / (1f + stretch)
                                }
                            },
                        ) {
                            val lifted = split && pressFraction() > 0f
                            val optics = image {
                                source()
                                if (!reduceTransparency) {
                                    effects {
                                        if (lifted)
                                            indicatorLens(
                                                pressFraction(),
                                                content = false,
                                                headroom = headroom,
                                            )
                                        else if (!split) custom.block(this, pressFraction())
                                    }
                                }
                            }
                            val material = image {
                                replace(optics)
                                if (!lifted) clipSurface()
                            }
                            val lighting = appearance.style.interactionLighting()
                            group {
                                val shadowConfig = appearance.style.shadow()
                                if (shadowConfig is Shadow.Config)
                                    shadow(
                                        shadowConfig.copy(
                                            alpha = shadowConfig.alpha * pressFraction(),
                                        ),
                                    )
                                else shadow(shadowConfig)
                                draw(material)
                                // The lens stroke extends beyond the face. Keep the resting tint
                                // on the original outline throughout the optical transition.
                                paint(compositingStrategy = CompositingStrategy.Auto) {
                                    val progress = pressFraction()
                                    val outline = shape.createOutline(size, layoutDirection, this)
                                    drawOutline(
                                        outline,
                                        highlightColor.copy(alpha = 0.1f),
                                        alpha = 1f - progress,
                                    )
                                    if (!split)
                                        drawOutline(
                                            outline,
                                            highlightColor.copy(alpha = 0.03f * progress),
                                        )
                                }
                                if (lighting is InteractionLighting.Config)
                                    interactionLight(lighting)
                                materialHighlight(
                                    appearance.style.highlight(),
                                    input,
                                    opacityScale = pressFraction(),
                                )
                            }
                            foreground {
                                innerShadow(appearance.style.innerShadow())
                            }
                        }
                        .then(
                            if (split)
                                Modifier.drawBackdrop(backdrop = tabsBackdrop, shape = { shape }) {
                                    source()
                                    effects { indicatorLens(pressFraction(), content = true) }
                                    clipSurface()
                                }
                            else Modifier,
                        )
                }
            }

            @Composable
            override fun Modifier.interactionModifier(): Modifier =
                interactionLightSource(
                    light = {
                        if (
                            sourceBackdrop != null &&
                                appearance.material.interactiveLighting &&
                                appearance.lighting.enabled
                        )
                            if (appearance.reduceMotion)
                                InteractionLight.Config(
                                    color = appearance.lighting.color,
                                    radius = appearance.lighting.radius,
                                    releaseDuration = Duration.ZERO,
                                )
                            else
                                InteractionLight.Config(
                                    color = appearance.lighting.color,
                                    radius = appearance.lighting.radius,
                                )
                        else InteractionLight.None
                    },
                )

            @Composable
            override fun TabCapture(
                panelOffset: () -> Float,
                spatialPressFraction: () -> Float,
                pressFraction: () -> Float,
                tabContent: @Composable RowScope.() -> Unit,
            ) {
                if (panel != null && tabsBackdrop != null)
                    ProvideFloatingBottomBarTabScale(
                        scale = { lerp(1f, 1.2f, spatialPressFraction()) },
                    ) {
                        Row(
                            Modifier.clearAndSetSemantics {}
                                .alpha(0f)
                                .graphicsLayer {
                                    translationX = panelOffset()
                                    scaleX = panelScale(spatialPressFraction())
                                    scaleY = scaleX
                                }
                                .layerBackdrop(tabsBackdrop)
                                .height(64.dp)
                                .padding(4.dp)
                                .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                            verticalAlignment = Alignment.CenterVertically,
                            content = {
                                CompositionLocalProvider(
                                    LocalContentColor provides appearance.contentColor,
                                ) {
                                    tabContent()
                                }
                            },
                        )
                    }
            }
        }
    }
}
