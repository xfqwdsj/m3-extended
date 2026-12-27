# Effects and sampling

Effects transform the source in declaration order. A blur followed by a color filter therefore
filters the blurred result. Use `effects { ... }` to process the current result, or capture a reusable
branch with `image { source(); effects { ... } }`. An explicit render declaration replaces
the inherited declaration; `BackdropRenderDefaults.SourceOnly` draws the unprocessed source.

## Choose a built-in effect

Choose effects by the transformation the component needs. For example, `blur` softens source detail,
`lens` refracts it near a shaped boundary, and color filters adjust the processed result. Compose
these operations in an effects producer, using its density to convert layout distances to pixels.

The [effect declarations](../../modules/backdrop/src/commonMain/kotlin/effects) contain argument validation.
Blur and lens distances are finite and non-negative. Lens keeps an analytic path for centered
rectangles and circular corners that fit their quadrants. Other outlines refract along the same
flattened boundary model as contour highlights. The contour lens uses a band on both sides of the
boundary, with a symmetric sampling allowance for outlines whose normals can face any direction.

Check [platform capabilities](platforms-and-hdr.md) when an effect is unavailable. In particular,
`progressiveBlur` preserves its input and requests no coverage when runtime shaders are
unavailable. Select an approximation explicitly when the component needs one.

## Keep coverage, sampling, and layout separate

`BackdropInsets` changes the visible effect and callback region per physical side: positive values
extend it, negative values contract it. It leaves layout and foreground shape alone. An effect can
also request visible coverage with `cover(insets)`. Those requests must be non-negative and merge
by the maximum on each side, then add to the caller's insets.

Sampling room is calculated outside that visible region. It supplies neighbors a blur or refraction
reads without widening what is drawn. `BackdropExtension` reports the final recording room in
pixels. For example, two serial effects that each read eight pixels past their input need sixteen
pixels of input support; taking the larger individual radius would under-record the source.

## Align progressive blur and a painted mask

`BackdropRamp` combines anchors, endpoint intensities, and a `UnitCurve`. An axis starts at the
content side of a surface and grows toward its far edge. `BackdropEdge.Start` and `End` resolve
through layout direction; `BackdropInsets` always uses physical sides.

`UnitCurve.Linear` and responses created by `CubicBezier.asUnitCurve()` can be
evaluated on the CPU and in runtime shaders. A Bézier response uses unit endpoints
and x controls in `[0, 1]`. The y controls can extend past that interval when the
response stays within it. The response may rise and fall inside the interval.
Painted masks and layered blur also accept caller-defined `UnitCurve` implementations.

`BackdropRampAnchors.Auto` spans the surface. `offsets(plateau, fade)` and `ratio(plateau, fade)` let
the span reach into or past it: the fade extends beyond the content side, and the plateau reaches
toward the far side. Ratio anchors measure against the axis's content thickness. A custom axis can
exclude window insets from that content range.

Use the same ramp for blur and a mask when both should transition over the same span:

```kotlin
val ramp = BackdropRamp(anchors = BackdropRampAnchors.offsets(16.dp, 32.dp))
// In the effects producer:
progressiveBlur(radius = 24.dp.toPx(), edge = BackdropEdge.Top, ramp = ramp)
```

Progressive blur evaluates the curve per pixel in two Gaussian passes. Endpoint intensities are
finite, non-negative radius multipliers, and the resulting radii must be finite. Alpha blur
requires endpoints in `[0, 1]`. Painted ramps multiply the fill color's alpha by their sampled
intensity. Blur anchors must resolve to a finite increasing span and can add visible coverage.
Changing caller insets clips that span without moving its anchors.

`BackdropFill` is a fill description for consumers: brush, optional alpha, and optional ramp.
Its color constructor wraps a specified color in `SolidColor`; unspecified fill or alpha delegates
that choice to the consuming component, which resolves them through its theme.

Use the color or brush overload of `drawBackdropFill` to paint a resolved fill. Strength multiplies
the fill's alpha and ramp intensity. A painted ramp samples the curve into gradient stops, whereas
progressive blur evaluates it directly. Retain `BackdropFillRampCache` for repeated fill drawing,
or remember the brush from `ramp.brush(...)` to reuse its sampled color list across frames.
`clipToGrownShape` matches the extended surface clip: rounded corners keep their radius and custom
shapes resolve against the extended size.

## Choose a progressive blur algorithm

`effects { progressiveBlur(radius, edge, ramp) }` evaluates a spatially varying Gaussian blur
in two runtime-shader passes on the surface grid. The image-scope `progressiveBlur` can use a
reduced internal grid for large receivers whose ramps stay soft across the surface. Ramps with
a clear end use the surface grid to preserve sharp detail.
`layeredProgressiveBlur(radius, edge, ramp, levels = 8)` is an image-scope operation: it
independently blurs the current image at uniformly spaced radii and
mixes adjacent levels with premultiplied weights. The level count includes the unchanged input.
Each branch records the bounds of its active band within the request and the input it needs for
sampling. The shared source records one rectangle enclosing those input regions. Constant ramps
sample at most two levels. Levels with zero weight across the ramp are omitted. The receiver reuses
gradient brushes and branch layers as the radius animates. Choose the count for the consuming
component and measure its rendering cost. Native uniform blur and the two-pass spatial shader use
different kernels.

```kotlin
import top.ltfan.m3x.backdrop.isRenderEffectSupported
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.backdrop.effects.layeredProgressiveBlur
import top.ltfan.m3x.backdrop.effects.progressiveBlur

// Inside a render declaration:
if (isRuntimeShaderSupported()) {
    effects { progressiveBlur(radius, edge, ramp) }
} else if (isRenderEffectSupported()) {
    layeredProgressiveBlur(radius, edge, ramp, levels = 8)
}
```

The consuming component selects the route, settings, animations and alternative fills. Both
algorithms preserve their input and request no ramp coverage when their required capability is
absent or the radius is zero. Radius, endpoint intensities and the layered level count are validated
before these early returns; anchors are resolved only when the algorithm runs.

The layered algorithm reads the result before the call, including preceding effects and painting.
Every level reads that same result; blur levels are not serial blur stages. Gradient weights sample
the shared curve using `ramp.stops`, with level crossings inserted so only adjacent levels mix.
Constant-weight intervals retain their endpoints. `ramp.stops` specifies the initial curve sample
count, and crossings can add stops to the final gradient.
Weights are complementary before color and render-target quantization.
`levels` controls blur radii independently of gradient precision. Logical directions, anchors and
coverage follow the same ramp geometry as the shader algorithm.

Neither algorithm applies a separate alpha fade. Blur can still redistribute the source's alpha.
Extended coverage can still contain source pixels where blur intensity reaches zero. Apply a
separate mask when that area should disappear.
Graph operations also provide other visual alternatives. In the following render-declaration
fragment, `rampCache` is a `BackdropFillRampCache` retained by the consuming component:

```kotlin
val original = current
val softened = image {
    replace(original)
    effects {
        blur(radius)
        coverRamp(ramp, edge)
    }
}
val coverage = image {
    effects { coverRamp(ramp, edge) }
    paint { room ->
        // This translates the surface ramp to the expanded recording coordinates.
        val origin = room.extension.originInNode
        translate(origin.x, origin.y) {
            drawBackdropFill(
                ramped = true,
                color = Color.White,
                ramp = ramp,
                domain = Size(
                    room.size.width + room.extension.left + room.extension.right,
                    room.size.height + room.extension.top + room.extension.bottom,
                ),
                cache = rampCache,
                edge = edge,
                surfaceSize = room.size,
                leadingInset = if (edge.side(layoutDirection).isVertical)
                    room.extension.top else room.extension.left,
            )
        }
    }
}
replace(softened)
mask(coverage) // Fades the uniformly blurred image's coverage.
// Alternatively: mix(original, softened, coverage) retains an original-image contribution.
```

The examples use `mask` to change coverage and `mix` to interpolate two images. Both retain the
uniform blur radius used to produce the softened image. The component decides whether either appearance
is an appropriate substitute. See [Render graphs](render-graphs.md) for their composition semantics.

## Custom effects

`effect(RenderEffect, sampling)`, `effect(sampling) { }`, and `runtimeShaderEffect` require a
`BackdropSampling` contract.
It maps an output rectangle to the complete required input rectangle in surface-local pixels,
independent of the expanded layer origin. Declare all reads, including interpolation neighbors.

| Contract | Intended lookup |
| --- | --- |
| `Identity` | Read the same coordinate. |
| `outsets(left, top, right, bottom)` | Read a fixed neighborhood around the output. |
| `translated(dx, dy)` | Read the output shifted by a fixed offset. |
| Custom `requiredInput` | Bound a remapping whose footprint depends on the output region. |

For example, registering a platform effect that reads up to eight pixels on every side:

```kotlin
effects {
    effect(customEffect, sampling = BackdropSampling.outsets(8f, 8f, 8f, 8f))
}
```

The resolver walks from the last stage to the first, propagating each input request into its
predecessor. Each input request rounds outward to complete texels before the predecessor resolves
its sampling; a fractional remapping can therefore require additional upstream pixels. Recording
bounds union the visible output and every intermediate request, including
translated regions that do not overlap the output. Contracts must be deterministic, finite, and
non-inverted. Validation checks rectangle shape, while the effect author must prove it covers
the actual reads.

### Construct an effect from resolved geometry

`effect(sampling) { }` registers a deferred factory. Its `BackdropEffectContext` supplies `size`,
`shape`, `layoutDirection`, an immutable `density` conversion value, the final graph `extension`,
and the active stage's `inputBounds`. Bounds use surface-local pixels; adding the extension's
left/top margins maps them to storage coordinates. The final extension includes other branches'
requirements, while `inputBounds` belongs to this stage's backward sampling request.

Read the context during the factory invocation. It is a read-only view of active build geometry,
not a snapshot to retain. Factories return a platform `RenderEffect`; graph registration belongs
to the surrounding `BackdropEffectScope`. Unsupported render-effect platforms skip the factory.
The factory's shader cache uses stage-local keys: equal keys in different stages identify separate
mutable shaders, while repeated resolutions reuse a stage's cached instance. A source change under
one key replaces that shader; the receiver releases caches when the process node is omitted
or detached. Display refresh invalidates recorded layers and reuses compiled programs. Custom
factories own their complete sampling declaration just like built-ins. A factory returning an
opaque native filter chain also owns that chain's internal sampling. Register neighboring-pixel
shaders as separate stages so the executor can retain their intermediate input images.

User-defined `BackdropEffectScope` extensions can register platform effects through this factory or
use `runtimeShaderEffect` for a single-input shader. The latter manages shader-stage keys, input
bounds and platform adapters. See [BackdropEffectContext](../../modules/backdrop/src/commonMain/kotlin/BackdropEffectContext.kt)
for the factory context and [Render graphs](render-graphs.md#extend-the-declaration-language) for
composition extensions.

The effects producer runs once per resolution. Stage construction and runtime-shader uniform blocks
run after the extension is resolved. Read `extension` inside the uniform block when translating
between layer and surface coordinates. The executor supplies complete input texels to sampled
stages. Android retains GPU
intermediate images before neighboring-pixel custom effects and runtime shaders because its native
shader-effect factory cannot express their sampling radius. Skiko supplies pixel-aligned input
and output domains through native image filters, including remappings whose output lies outside
the input region. These backend choices preserve declaration order and require no caller-inserted
layers. Native Gaussian filters and same-coordinate stages retain safe filter composition.
See [BackdropSampling](../../modules/backdrop/src/commonMain/kotlin/BackdropSampling.kt),
[BackdropEffectScope](../../modules/backdrop/src/commonMain/kotlin/BackdropEffectScope.kt), and the
[custom-effect entry points](../../modules/backdrop/src/commonMain/kotlin/effects/RenderEffect.kt).

A same-coordinate gain shader can use `Identity` because it reads no neighbors. This fragment goes
inside an effects producer and imports `top.ltfan.m3x.backdrop.effects.runtimeShaderEffect`:

```kotlin
runtimeShaderEffect(
    key = "surface-gain",
    shaderString = """
        uniform shader content;
        uniform float gain;
        half4 main(float2 position) {
            half4 sampled = content.eval(position);
            return half4(sampled.rgb * gain, sampled.a);
        }
    """.trimIndent(),
    uniformShaderName = "content",
    sampling = BackdropSampling.Identity,
) {
    setFloatUniform("gain", 1.2f)
}
```

It scales premultiplied RGB while retaining alpha. If you change the shader to offset or spread its
lookups, change the sampling declaration with it; the library cannot infer reads from shader code.

## Shared effect configurations

`BackdropColorControls`, `BackdropLens` and `BackdropBlur` are immutable configurations shared by
styles and explicit graph composition. Effect-scope `colorControls(config)` and `lens(config)` use
the existing algorithms. `vibrancy(saturation)` adds saturation as a serial stage; `vibrancy()`
retains its 1.5 setting and cached filter. Earlier brightness, contrast and saturation processing
remain in the chain. Styled surfaces with neutral optics use the effect-scope lens so it can share the filter chain with
blur and color processing. Contour lenses copy pixels directly where the resolved geometry
certifies that they are beyond refraction range.

Image-scope `blur(config)` and `blur { config }` accept all explicit blur algorithms. The producer
form separates a retained topology selector from resolution-time parameters. Switching between
layered and filter algorithms redeclares a modifier graph; independent renderer hosts redeclare
when changing that topology. Uniform/shader parameter changes resolve the existing filter chain;
layered parameter changes reuse compatible primitive renderers and branch pools. No algorithm
selection implies automatic fallback or alpha fading. Image-scope `fill(config)` and `fill { config }`
share the style fill implementation, including brush opacity, independent ramp geometry and caching.

## Declare ordered glass optics

Use `effects { }` for serial image filters. Use `optics { }` on the image receiver when the
stages need the same source samples and contour. Import `top.ltfan.m3x.backdrop.effects.optics`.
The block reads the current image by default. Pass `input = original` to sample a retained image.

```kotlin
optics {
    blur(BackdropBlur.Uniform(5.dp, downsample = BackdropDownsample.Adaptive))
    lens(BackdropLens.Regular.copy(normalMix = .5f))
    blurFill(BackdropBlurFill(8.dp, lighten = .9f, normal = .5f))
    face(BackdropFace(saturation = 1.2f))
    edgeBleed(BackdropEdgeBleed.Regular)
}
```

Any subsequence in this order shares one optical primitive. Its uniform blur selects the sampling
level, the lens directs the rays, and blur fill samples the same source at a larger radius.
The face adjusts the result before the edge transfer. Repeating a stage or moving backwards
starts a new primitive that samples the previous result. For example, `face(a)` followed by
`face(b)` applies both in order. Separate blocks let the graph expose an intermediate result
or insert a custom operation. An empty block without a finish leaves the destination unchanged.
Without runtime shaders the block retains the uniform blur, or the fill radius when blur is absent.

When `BackdropLens.chromaticAberration`
is enabled, the same node adds the reference seven-band spectral response with configurable
displacement and height. The default Regular and Clear recipes keep that path disabled.
`BackdropLens.normalMix` blends the boundary direction toward an aspect-corrected radial direction
while preserving normal magnitude. `depthEffect` adds a unit center direction after that blend.
A new `BackdropLens` defaults to `normalMix = 0f` and `depthEffect = false`. The
[liquid glass preset](../design-system/materials.md#m7-presets-select-optics-independently-of-theme-content)
sets `normalMix` to `0.5f` for panels and `0f` for controls. It leaves `depthEffect` disabled.
Regular uses one frost weight across the inner refraction band.

`BackdropBlur.Uniform.downsample` selects the source pyramid
resolution. `BackdropDownsample.Full` is the low-level default. `Fixed(scale)` accepts a linear
factor from 0.125 through 1. Regular and Clear use `Adaptive`, which divides 50 dp by the limiting
side and clamps the factor to 0.25–0.5. The mip blur radii follow the sampled resolution. Rays,
contours, shadow masks, output bounds and foreground content stay in surface coordinates.
Platform blur, progressive blur and custom effect chains retain their own sampling policies.

On runtime-shader backends, passing a `BackdropGlassFinish` as `optics(finish = …)` replaces the current
image with a completed glass surface. The shader combines the optical result and original input,
applies contour coverage, outer shadow, dimming, solid tint, interaction lights and KeyFill in
drawing order. Rectangles and circular rounded corners use analytic geometry and a Gaussian shadow
approximation. Freeform shapes pack native path coverage and shadow into a separate atlas tile.
Rasterizing the contour before a presentation transform can change antialiasing at the edge.
For the standard KeyFill presets, `prepareGlassShaders()` can run on a worker before opening an
overlay. Skiko shares immutable source-boundary, downsample, analytic and path programs across
renderers. Uniforms and shader children remain local. Default G2 contours supply their unit
cubics and arcs for direct lens and ring queries, retaining the original path for coverage and shadow.
Other freeform paths store endpoints and rounding
residuals in F16 textures. Up to three 128-segment groups use independent fields. Longer paths
share a texture across up to 64 pages per batch (8192 segments). Queries skip pages only when
their bounds exclude both ray crossings and nearby edges. Fields combine crossing parity for
containment and nearest distance for shading. Larger paths require additional batches and may
exceed backend shader or sampler limits. The lens and displaced ring can share a [cached signed
field](../backdrops.md#configure-contour-highlight-preparation) while the source changes.
Android prepares source strings. GPU pipeline creation depends on the destination and backend.

The renderer combines requested levels and read rectangles for consumers with matching input,
storage and contour tile requirements. Each 13-tap level retains its original texel grid. Clamp
reads pack only the required region plus interpolation neighbours. Repeat, Mirror and Decal keep
the full sampled levels. Levels below the first read only feed later gathers. Finishing requires
L0 for the original input, while full-resolution L0-only optics without a finish bypass the atlas.

Android propagates the packed rectangles back through the gather footprints and records cropped
runtime-effect inputs. The final effect needs backing space for both the atlas and visible result,
and rejects pixels outside the output before evaluating the optical fields. Skiko can replay
pictures on the destination canvas or materialize the levels as bitmaps for raster rendering.
Offscreen timings include backend-specific recording and synchronization costs.
