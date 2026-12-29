# Material system

## M1. Choose a role by surface purpose

Components choose native Material or a selected surface renderer according to their visual
contract. With Backdrop rendering, `M3xBackdropTheme` assigns a material to each role,
`material(role)` resolves it, and `ProvideBackdropMaterial` overrides one role in a subtree. The
baseline behavior below belongs to that adapter.

| Role | Purpose and baseline behavior |
| --- | --- |
| `Control` | Compact interactive glass using `GlassMaterials.RegularSmall` |
| `Panel` | Dialogs and other panels using `GlassMaterials.RegularMedium` when the renderer draws the container |
| `Menu` | Popup menus inherit `Panel` unless the theme supplies a menu override |
| `LargePanel` | Bottom sheets use `GlassMaterials.RegularLarge` in Regular and inherit `Panel` when the override is null |
| `Surface` | Explicit decorative content backing; vibrancy without its own highlight/shadow/inner shadow, leaving elevation to the consuming component |
| `InversePanel` | Transient feedback using the inverse Material container/foreground pair and fixed supplied colors |
| `ScrollEdge` | Progressive separation over scrolling content, with a shared blur/fill profile and interaction lighting disabled by default |

A role chooses material behavior once selected. Components determine geometry, placement and whether
their default appearance comes from native Material or the renderer; explicit progressive fills also
determine the room used for their ramp. `Surface` is available in the default theme for an explicit
ornate component surface. General content surfaces begin with native Material colors, elevation and
border, then select the renderer when their design requires source processing, optical decorations,
shared interaction light or a custom Backdrop graph. Selecting `Surface` enables its shared
interaction-light capability while leaving elevation decoration to the consuming component.

Source: [roles and baseline materials](../../modules/material-backdrop/src/commonMain/kotlin/theme/M3xBackdropTheme.kt).

## M2. Effect precedence

Appearance resolves in this order:

1. On a selected renderer surface, a component surface style overrides the corresponding theme role.
2. Reduced transparency selects an empty optical chain and opaque tint.
3. Otherwise, explicit component `effects` replaces the entire optical chain, including built-in
   adaptation color controls and the style's optical fields.
4. Without explicit effects, optional background adaptation and style color controls precede the
   fused optical fields: blur, inner/outer refraction, blur fill, face color, and edge bleed.
   `BackdropBlurEnabled` gates the style blur and its source pyramid.

Uniform mip optics with a solid fill, zero insets, no adaptation or color controls and either
KeyFill or no highlight can complete the background in the optical shader. The outer shadow,
tint, dimming and interaction lights share that pass. Inner shadow follows child content.
Ramps, custom drawing and other highlight models retain the corresponding graph operations.
See [effects and sampling](../backdrop/effects-and-sampling.md) for atlas and backend behavior.
Backends without runtime shaders retain the blur-only optical fallback.

Component APIs expose renderer-neutral `MaterialSurfaceStyle` for a surface baseline and
`MaterialSurfaceEffects` for an explicit replacement chain. `M3xBackdropMaterial` and
`BackdropSurfaceEffects` provide their Backdrop implementations at the adapter boundary.

`BackdropBlurEnabled` resolves the master switch and reduced transparency for built-in backgrounds.
`BlurAnimationEnabled` separately resolves foreground motion. Disabling the master switch preserves
an available background source and stacking. A caller-supplied effect chain owns its own blur
policy. The parameterized `BackdropStyle` supplies blur, fill, decorations, receiving light opacity,
and page insets. `M3xBackdropLighting` configures emitted light color, radius, and its global gate.
A material's `render` declaration replaces the complete graph for surfaces that need Backdrop's render DSL. `BackdropSurface` also
accepts `render` directly for a single surface; it takes precedence over the material declaration.
Its content overload uses a Box and supplies the resolved content color; the content-free overload
uses a Spacer. `rememberBackdropSurfaceAppearance` and `Modifier.materialBackdropSurface` expose
the same theme resolution and drawing for caller-owned containers, including explicit presence.
The Backdrop adapter for `Modifier.materialSurface` uses automatic compositing for built-in
non-progressive surfaces. Compose isolates group opacity and layer effects as needed. Child
drawing that uses destination-dependent blending should isolate its own target. Custom render
graphs and explicit effect chains retain surface isolation.

`ProvideBackdropTheme` supplies appearance through `BackdropStyle` and the graph through
`BackdropRenderDefaults`.
The default declaration uses `styledSurface`, which resolves optical fields at the receiving
modifier. Low-level `Modifier.backdropSurface` inherits that declaration or the control material's
complete custom `render`. Outside a render defaults provider its default draws the unprocessed source;
pass `render = { styledSurface() }` to select the styled phases explicitly. A nested control material
override updates both defaults. Built-in declarations apply the transparency, blur and interaction
light gates; a complete custom declaration owns its rendering policy. Lens processing follows the
resolved silhouette.

Construct or derive a style with `BackdropStyle { ... }` or `baseStyle { ... }`. Omitted fields
inherit at the receiver; assigning `null` clears an override, while neutral values such as
`BackdropBlur.None` explicitly disable a stage. `BackdropStyle.Default` and `NoEffects` supply
complete values. Native uniform, progressive, and layered progressive algorithms retain their
algorithm, edge and ramp. M3X's progressive mode selects an algorithm for a uniform scroll-edge
radius; an explicit native progressive configuration selects its own algorithm and geometry.
Use style fields for theme optics, a component's explicit `effects` for a complete optical-chain
replacement, and `render` for a custom graph.

Source: [appearance resolution](../../modules/material-backdrop/src/commonMain/kotlin/BackdropSurface.kt).
Regression: [receiving style inheritance](../../modules/material-bundle/src/jvmTest/kotlin/BackdropThemeRenderingTest.kt),
[native algorithms](../../modules/material-backdrop/src/jvmTest/kotlin/BackdropStyleAlgorithmsTest.kt), and
[style filling](../../modules/material-backdrop/src/jvmTest/kotlin/BackdropSurfaceRenderTest.kt).

## M3. Material colors remain the base

An unspecified material tint uses the component container color. Content uses the supplied Material
foreground; `InversePanel` starts from the inverse surface pair. Fixed adaptation preserves those
choices. `tintAlpha` controls a sourced surface and `fallbackAlpha` controls its source-free tint.
`dimmingAlpha` adds black over the sampled background for a material that requests dimming.
`style.fill` supplies a `BackdropFill`: a null brush delegates to the Material role tint; an
explicit brush, including transparent fill, takes precedence. Its optional alpha multiplies the
brush opacity and its ramp controls filling independently of blur. Presets delegate to Material.

Background adaptation changes foreground only when the material also enables
`adaptiveContentColor` and a sample is available. It selects black/white using the local appearance
and hysteresis. Reading theme brightness alone is insufficient to describe an adapted surface.

Source: [surface color resolution](../../modules/material-backdrop/src/commonMain/kotlin/BackdropSurface.kt).
Regression: [inverse panels](../../modules/material/src/jvmTest/kotlin/InversePanelRenderingTest.kt).

## M4. Source absence is a supported appearance

Built-in surfaces draw the role's fallback tint when no backdrop handle is provided. The low-level
`Modifier.backdropSurface` adds no drawing in that case; its caller supplies an ordinary background.
An `OverlayHost` without a page source preserves that absence for built-in nested surfaces even
though it maintains internal capture layers.

A scroll edge whose built-in blur is disabled raises tint strength to at least `fallbackAlpha`.
Explicit fill opacity still controls an explicitly configured fill. Reduced transparency makes
ordinary role tint opaque and flattens progressive filling. Increased contrast resolves the final
foreground and container together and uses an opaque fallback when the source is unknown.

Sources: [low-level surface](../../modules/backdrop/src/commonMain/kotlin/Backdrop.kt) and
[built-in fallback](../../modules/material-backdrop/src/commonMain/kotlin/BackdropSurface.kt).
Regressions: [rendered fallback](../../modules/material-backdrop/src/jvmTest/kotlin/BackdropFallbackRenderingTest.kt)
and [overlay fallback](../../modules/overlay/src/composeTest/kotlin/OverlayFallbackTest.kt).

## M5. Background adaptation is local and opt-in

`BackdropAdaptation.Fixed` is the baseline for every supplied preset. Set a material to `Background`
to request local SDR appearance sampling. Sampling is enabled only with an available source and
without reduced transparency. Each adapted surface owns its thumbnail and result; `BackdropHost`
batches readbacks. One surface's result does not represent the whole page or another surface.
The sampler's initial fallback keeps supplied content colors usable before a result arrives.

Source: [appearance state and batching](../../modules/backdrop/src/commonMain/kotlin/BackdropAppearance.kt).
Regressions: [appearance resolution](../../modules/backdrop/src/commonTest/kotlin/BackdropAppearanceTest.kt)
and [batched readback](../../modules/backdrop/src/jvmTest/kotlin/BackdropAppearanceBatchTest.kt).

## M6. Progressive blur and fill are coordinated inputs

The `ScrollEdge` role uses its `ramp` when converting uniform style blur to progressive blur.
Progressive filling is requested by a component fill or a ramp in the style fill. An explicit fill
ramp takes precedence over the material ramp for filling, and an explicit brush/alpha controls the
fill. An app bar with `scrollBehavior` coordinates blur and
fill with the role's sampled ramp and current presence, including the drawing room beyond the bar.
Without a behavior its material stays within the bar and preserves explicit fill brush and opacity
without ramping. `backdropEnabled = false` leaves drawing to an enclosing container and preserves
its source for controls. Controls sample the page composed with the exported bar background,
including while that background fades or contributes no pixels.

`Modifier.backdropScrollEdge` applies the same rendering to any container or edge strip. It accepts
an edge and a caller-owned `visible` condition, such as `scrollState.canScrollForward`; presence
animates with the theme's effects motion. Zero presence contributes no background pixels,
so a translucent capture preserves the scene beneath it. Positive finite blur motion changes radius
and fill strength without also fading the complete background.
`progressive = false` keeps automatic uniform blur and filling inside a static container. Explicit
native progressive blur retains its configured geometry. App bars use this shared resolution and
drawing path, adapting their Material overlap state to visibility.
`rememberScrollEdgePresence` exposes the same animation independently, and
`BackdropScrollEdgeDefaults.progressiveBlur` supplies image-level processing for custom graphs.

For a blur-only strip, pass `fill = BackdropFill.None`. A material override can supply a fractional
`BackdropRamp()` for a thin horizontal edge instead of the theme's bar-oriented plateau and fade.
Capture the complete background and controls, with the edge overlays outside that capture. An
opaque finite strip uses a clamped source boundary: `TileMode.Decal` deliberately returns
transparent exterior samples, which blend the original sharp content back through a blurred edge.
For an unprocessed background copy, pass `render = { source() }` to select source pixels explicitly.

A surface's role alone does not make its tint progressive. Reduced transparency flattens the
fill to the surface, preserving readable opaque backing. The fill's extension must fit its ramp;
clipping it to the original layout bounds can leave a visible seam.

`LocalProgressiveBlurMode` defaults to `Auto`, which selects the full shader or an eight-level
approximation. A surface's `progressiveBlurMode` overrides it. `Full` requires shader support and
otherwise draws no material background or decorations; the bar then preserves the enclosing source.
`Layered(levels)` selects the approximation directly. `Alpha` uniformly blurs the image and applies
the ramp to that image's alpha, independently of filling. These selections remain subject to the
master blur switch, per-surface `blurEnabled`, and accessibility. Disabling blur retains tint
fallback, and reduced transparency retains opaque backing even with `Full`. Without uniform blur
support, the approximation modes use material tint fallback. Explicit effects and complete render
graphs retain their own processing policy.

Regressions: [public surfaces and algorithms](../../modules/material-backdrop/src/jvmTest/kotlin/PublicBackdropSurfaceTest.kt),
[fill behavior](../../modules/material-backdrop/src/jvmTest/kotlin/BackdropFillTest.kt),
[fill brush](../../modules/material-backdrop/src/jvmTest/kotlin/BackdropFillBrushTest.kt), and
[scroll-edge room](../../modules/material-backdrop/src/jvmTest/kotlin/ScrollEdgeAreaTest.kt).

## M7. Presets select optics independently of theme content

`BackdropPresets.liquidGlass(diffusion = .5f)` accepts a value from 0 (most transparent) to
1 (most tinted). Controls, dialogs, menus and sheets keep their Regular 5 dp frost and 8 dp
fill radius. Diffusion adjusts the fill weights, face color and dark luminance response.
The independent `panelNormalMix` parameter defaults to `.5f` for dialogs, menus, sheets, tooltips
and snackbars. It steers refraction from the boundary normal (`0f`) toward the aspect-corrected
radial direction (`1f`) while preserving displacement magnitude. Controls use the boundary normal.
The floating bottom bar uses the control material. When dark luminance roll-off is active,
`floatingBarRollOff` sets its strength for the bar.
`GlassMaterials.Clear` is a separate component recipe with a 0.75 dp frost and a single inner ray.
Sourced controls and panels use the face without an extra
Material tint by default. Set `tintAlpha` to blend a container color over the face. Inverse panels
keep the inverse container tint for their foreground. `MaterialBlur` uses the blur-only Material
treatment. Customize with `copy` from the selected preset to retain untouched roles. The bar exports
its panel before drawing tab content. With transparency enabled and runtime shaders available,
the default indicator refracts the page and panel together and samples selected tab content
through a separate lens. Custom indicator effects receive the combined image. Dialogs with `Color.Unspecified` retain
content-owned backgrounds. A sourced liquid glass dialog uses a black scrim at 8% in light
appearance and 20% in dark appearance. Explicit dialog scrim colors take precedence. Plain
and blur-only panels retain the Material scrim.

Regular appearance selects the light or dark face and blur fill. Fixed adaptation follows the
Material environment, while `BackdropAdaptation.Background` uses the batched luminance sample with
hysteresis. At default diffusion, dark Regular uses saturation `1.3`, black/white `.125/1.125`, no face fill and
darken-side blur fill. Its luminance roll-off is `.4` for Small and `.65` for Medium and
Large. Medium and Large share optical values. Clear keeps one recipe across appearances.

Use `PreloadGlass()` once inside the window's root `Box` to prepare the shared preset programs.
The [demo](../../modules/demo/src/commonMain/kotlin/DemoApp.kt) enables this for glass by default.
`GlassPreload.Shaders` prepares shared programs on a worker. Skiko compiles immutable effects,
while Android prepares source strings and compiles each runtime shader when it is created.
`GlassPreload.Render` also schedules a temporary isolated draw on the window target.
`GlassPreload.Disabled` skips both steps. The render pass can move
driver compilation into an early frame. Select a suitable time to mount the preloader, and keep
it mounted across navigation. Nested themes and surface hosts do not schedule extra draws.
Inspection, reduced transparency, disabled blur and missing runtime shaders skip preparation.

The exact optical tuning is owned by
[BackdropPresets](../../modules/material-backdrop/src/commonMain/kotlin/BackdropPresets.kt) and the
[role definitions](../../modules/material-backdrop/src/commonMain/kotlin/theme/M3xBackdropTheme.kt).
Regressions: [preset stability](../../modules/material-theming/src/commonTest/kotlin/BackdropPresetTest.kt) and
[runtime replacement](../../modules/material-theming/src/composeTest/kotlin/BackdropThemeTest.kt).
