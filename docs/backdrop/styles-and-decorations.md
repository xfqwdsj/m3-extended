# Styles and decorations

`drawBackdrop` accepts one declaration for surface drawing and image composition. Effects, fill,
highlights and shadows work at the root and inside `image` or `layer` blocks. Single-consumer,
associative drawing can share its destination recording; a sampled result or explicit `layer`
retains its own compositing boundary.

## Construct and apply a style

```kotlin
val glass = BackdropStyle {
    blur = { BackdropBlur.Uniform(8.dp) }
    fill = { BackdropFill(tint) }
    highlight = { Highlight.Default }
}
val panel = glass {
    blur = { BackdropBlur.LayeredProgressive(16.dp, BackdropEdge.Top) }
    fill = null
}
ProvideBackdropStyle(glass) {
    Box(Modifier.drawBackdrop(backdrop, shape = { RoundedCornerShape(24.dp) }) {
        styledSurface(panel)
    })
}
```

`BackdropStyle { }` creates immutable overrides. `style { }` derives an independent value;
its raw constructor and mutable builder are private implementation details. Producers remain delayed and derivation
copies their references without retaining a parent chain. Later assignments replace earlier ones.
An unset field retains its previous configuration when deriving. Assigning `null` clears that
override and restores the receiving position's theme, including when the base had an explicit value.
Use `None` or a neutral value to disable an effect; a transparent value remains explicitly configured.
An empty block reuses the original value. Equality compares producer references without running them.

`ProvideBackdropStyle(style)` merges explicit producers over its parent. `Default` resets all fields;
`NoEffects` explicitly selects neutral optical processing, transparent fill, no insets and disabled
decorations. An empty style overrides nothing. Construction reads no CompositionLocal.
`styledSurface()` and `styledSurface(style = null)` apply the receiving theme.
Only inherited fields read theme defaults. Drawing and effect parameters stay observed in their
consuming phases, so fill-color and blur-radius animations do not rebuild the graph.

Reading `style.blur()` directly uses `BackdropStyle.Default` for an absent field.
Use `style.resolveAgainst(parent)` to supply a parent without evaluating producers.
Inside the builder the same fields are nullable overrides, so deriving a style preserves inheritance.

`optics` receives the selected `appearanceDark` value and returns the complete
`BackdropOptics` for that appearance. Material supplies the selector from the theme and optional
background adaptation. Returning `BackdropOptics.None` selects the serial filter path. The configured lens still applies.

```kotlin
val panel = BackdropStyle.Default {
    blur = { BackdropBlur.Uniform(5.dp) }
    lens = { BackdropLens.Regular }
    optics = { dark ->
        BackdropOptics(
            face = BackdropFace(saturation = if (dark) 1.3f else 1.2f),
            blurFill = BackdropBlurFill(8.dp, normal = .5f),
        )
    }
}
```

Uniform blur with active optics on a runtime-shader backend uses
[ordered glass optics](effects-and-sampling.md#declare-ordered-glass-optics).
Use `BackdropFace.saturation` for this path. The serial filter path uses `vibrancy`.
Style assignments configure fixed slots. Use the image receiver's `optics { }` to specify order.

`styledSurface` belongs only to the root `BackdropRenderScope`. It owns one background and one
foreground with this fixed order:

1. Optical processing through the glass or serial filter path, then shape clipping.
2. Background: outer shadow, processed source, fill, additive interior interaction light, then the
   contour highlight.
3. Compose child content.
4. Foreground: inner shadow.

Vibrancy appends saturation to the existing color processing. `BackdropBlur` explicitly selects
uniform, shader-progressive or layered-progressive blur; unsupported-platform behavior follows the
selected algorithm. The library chooses no fallback. A fill's ramp and edge request their
own coverage independently of blur. A null fill brush paints nothing and null alpha means one in
this pipeline; consumers may resolve those values through their own theme before constructing it.
Modifier insets override style insets. `backgroundAlpha` fades the complete background independently
of foreground and child content; exports retain the graph's selected image and presentation opacity.

A root accepts one `styledSurface`, without another root `surface` or existing foreground.
`foreground { }` keeps replacement semantics for free composition; after `styledSurface` use
`appendForeground { }` to add drawing without replacing the fixed foreground. Additional
background drawing uses ordinary `image`, `group`, `draw`, `paint` and `primitive` operations.
`decoration(value, processedSource)` exposes stateful decoration drawing at any graph position,
with the same automatic compositing and renderer-resource reuse as surface decorations.
Style configuration contains no arbitrary optical or drawing callbacks.

## Compose surface phases

`surface { }` remains a separate graph-composition API, also available in images and explicit
layers. An unset appearance slot inherits its delayed producer at the modifier's use position.
A setter replaces that slot; repeated `effects { }` blocks append stages while replacing inherited
optical processing. Drawing callbacks and decoration declarations append within their phases.
This API lets the caller compose surface phases through its own declaration receiver.

Read optical parameters inside `effects { }`, decoration configuration inside `surface { }`, and
drawing values inside paint callbacks. Each read then invalidates the phase that consumes it:

```kotlin
Modifier.drawBackdrop(
    backdrop,
    shape = { shape },
) {
    surface {
        effects { blur(animatedRadius.value.dp.toPx()) }
        highlight(if (enabled.value) Highlight.Default else Highlight.None)
    }
    val overlay = layer {
        fill(Color.White.copy(alpha = .1f))
        highlight(Highlight.Default)
    }
    draw(overlay)
}
```

Inside `surface { }`, `paintSurface { room -> ... }` draws above its source and fill, clipped to visible coverage.
`paintForeground { room -> ... }` draws after that surface’s foreground decorations. Both callbacks draw into the
current destination. Use an explicit `layer { }` when drawing requires an independent compositing boundary.
Stateful extensions use `BackdropDecoration`, with `drawBehind`, `drawSurface` or `drawForeground`;
see [custom rendering](custom-primitives.md#surface-decorations).

`BackdropRenderDefaults` separately supplies `render` and `insets` to graph receivers. Its `SourceOnly`
is an empty render declaration. See [Render graphs](render-graphs.md) for composition and export.

## Shape the contour response

`Highlight.Contour`, also built by `Highlight(...)` or `Highlight { ... }`, shades a bevel on the
inside of the outline. Its width, height, and radial profile determine the surface normal used for
directional lighting.

The default `HighlightEnvironment.None` uses directional lights alone. Set `environment` to
`HighlightEnvironment.Plane` to reflect the source image or `HighlightEnvironment.ParallelLightBand`
to use exterior source pixels as contour lighting. Styled and declarative surfaces use the original
input before effects and fill. In an explicit graph, pass the image to `highlight(config, environment)`.
`sampling` selects how plane reflection integrates the pixel footprint. `contourColorSpread` adds
plane-reflection color along the contour tangent.

Use `Highlight.FixedBand()` for the fixed-color inner band with the two-sided directional response.
Its default `environmentEnabled = false` uses the fixed color alone. Set `environmentEnabled = true`
to add Gaussian-filtered source color. `blurRadius` sets the filter radius and zero uses the source
directly. FixedBand accepts absolute normal arcs and separate `AngleProfile` values for width and
fixed-light strength. Styled surfaces supply the original source image to either contour model.

Use `Highlight.KeyFill()` for the sharp key/fill edge response. It reads the destination after
material tint and applies the Regular vibrant color matrix. `includeDiffuse = true` adds the native
52° diffuse pair and its long inward tail. `clear = true` selects the Clear matrix. The standard
glass presets combine both pairs, while `FixedBand` remains available as an independent fixed
band effect.

Use `highlight(Highlight.Basic())` for a uniform inner stroke with its own width, color, gain, and
opacity. On platforms without runtime shaders, a contour uses a native inner stroke from its
configured fixed color or strongest directional light.

Backdrop interprets `top.ltfan.math.Angle` in physical screen coordinates. `ScreenAngle` names
left at 0°, top at 90°, right at 180°, and bottom at 270°. Positive angles turn clockwise.
The same convention applies to outward normals and light source sides.
`HighlightLight.sourceAngle = 0.degrees` lights the object's left side.

`AngleProfile` maps absolute outward-normal angles to non-negative responses.
`Highlight.Contour.widthProfile` uses that response as a physical bevel-width multiplier. Its
default is `AngleProfile.constant(1f)`.

```kotlin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.angleProfile
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.highlight
import top.ltfan.math.degrees

highlight {
    width = 4.dp
    height = 2.dp
    widthProfile = angleProfile {
        response(0.degrees, 90.degrees, .5f, 1f)
        mirror(90.degrees)
    }
    lights = listOf(HighlightLight(270.degrees, Color.White.copy(alpha = .05f)))
}
```

`response(range, fromValue, toValue, curve)` declares a directed arc. `AngleArc`
supports point ranges, cross-zero ranges and `AngleArc.Full`; undefined angles evaluate to zero.
Later declarations replace earlier values in their interval. `mirror(axis)` appends reflected
copies of the preceding declarations with their response order preserved along each arc. Immutable
profiles can be evaluated on the CPU and transformed with `rotated(delta)` or `mirrored()`.

`disabledNormalAngles: Set<AngleArc>` suppresses lighting at
absolute physical outward-normal angles. `MaterialSurfaceEdge.Bottom` maps to the physical 270°
point range.

Highlight angles are physical and do not mirror automatically in RTL. `BackdropEdge.Start` and
`BackdropEdge.End` remain the reading-order APIs for effects that need logical sides. Callers that
want mirrored lighting can mirror the profile with `mirrored()`, each light direction with
`ScreenAngle.mirror()`, and each disabled arc with `reflected(ScreenAngle.Top)`. Horizontal
mirroring maps `θ` to `180° - θ` in the same clockwise convention.

## Color and geometry

The renderer derives the bevel normal from the nearest contour, the angular width response, and the
radial height profile. It evaluates directional diffuse and specular lighting in linear extended
sRGB and clips the result through the original outline, including holes and disconnected contours.

`ContourShape` can supply ordered line, arc and cubic segments. Rectangle and circular-corner
rounded outlines use analytic geometry. Backdrop can use a supplied single contour for other
shapes and falls back to the ordinary outline for absent or multiple loops. Capsule implements
the [shape contract](../design-system/shapes.md#s2-factories-preserve-the-role-model).

For image or video rendering, provide `LocalHighlightPrecision` with a `HighlightPrecision` value
around the receiver. Set `contourFlatness` in local output pixels, `sdfResolutionDivisor` to the
number of output pixels per SDF texel, and `edgeSamples` or `interiorSamples` to the desired pixel
integration counts. A divisor of one requests full-resolution sampling. The field still stores
eight-bit distance and normal channels and falls back to contour evaluation when unavailable.
Use `LocalHighlightSdfSettings` to select when the field is prepared.

## Shadows

Outer and inner shadows are independent primitives. Their parameter objects retain radius, offset,
color and alpha; configuration factories and `copy` produce configured values, while `None` omits
rendering. The call site owns shape, ordering and source selection. Interaction lighting is opt-in
through its provider registry; see [Interaction lighting](interaction-lighting.md).
