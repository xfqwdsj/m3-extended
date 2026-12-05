package top.ltfan.m3x.backdrop.interaction

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import top.ltfan.m3x.backdrop.requireShaderEvaluation
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

/** A light emitted by an interaction source into its nearest [ProvideInteractionLighting] scope. */
@Stable
public sealed interface InteractionLight {
    public companion object {
        @Stable public val Default: InteractionLight = Config()
    }

    @Immutable public data object None : InteractionLight

    /**
     * Configures the appearance of a point light.
     *
     * @property color Sets the color of the emitted light.
     * @property radius Sets the distance from the center at which the light reaches zero.
     * @property falloff Sets a shader-compatible response from [UnitCurve.Linear] or
     *   [CubicBezier.asUnitCurve].
     * @property releaseDuration Sets the time the light takes to fade after release.
     * @throws IllegalArgumentException if the radius or release duration is negative or non-finite,
     *   or if the falloff is incompatible with shader evaluation
     */
    @Immutable
    public data class Config(
        public val color: Color = Color.White,
        public val radius: Dp = 160.dp,
        public val falloff: UnitCurve = UnitCurve.Linear,
        public val releaseDuration: Duration = 180.milliseconds,
    ) : InteractionLight {
        init {
            falloff.requireShaderEvaluation()
            require(radius.value.isFinite() && radius.value >= 0f) {
                "Interaction light radius must be finite and nonnegative"
            }
            require(releaseDuration.isFinite() && releaseDuration >= Duration.ZERO) {
                "Interaction light release duration must be finite and nonnegative"
            }
        }
    }
}

/** Creates a configured interaction light. */
public fun InteractionLight(
    color: Color = Color.White,
    radius: Dp = 160.dp,
    falloff: UnitCurve = UnitCurve.Linear,
    releaseDuration: Duration = 180.milliseconds,
): InteractionLight = InteractionLight.Config(color, radius, falloff, releaseDuration)
