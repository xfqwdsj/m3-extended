# Rendering architecture

Backdrop separates source acquisition, effect resolution, and surface presentation. Keeping these
contracts distinct lets one recorded source serve several receivers with different sampling needs
and boundary policies.

## Follow a frame

A source supplies pixels for the receiver's request. The receiver resolves its visual producers
and propagates sampling requirements backwards through the effect chain before recording. Deferred
effect construction then uses those resolved bounds, and presentation combines the processed source
with the component's own drawing.

The concrete draw and export ordering is in [Sources and surfaces](sources-and-surfaces.md).
The sampling coordinate contract is in [Effects and sampling](effects-and-sampling.md).

A unified declaration describes ordered image operations and optional fixed surface phases.
Styled surfaces resolve `BackdropStyle` fields at their use position and apply fixed optical and
presentation phases. A `surface { }` declaration retains caller-selected optical order within its
surface phases. The renderer plans reuse after resolving input footprints. Equivalent surface or
shape clips, masks and composites with the same inputs and request can share one recording across
output roles. Callback nodes retain independent observation. Lowering shares single-consumer SrcOver drawing and fuses the
[first destination chain](render-graphs.md#share-a-destination-or-a-shader) of an isolated recording.
Sampled dependencies and explicit layers retain image boundaries. Sampling geometry is resolved before
placement configures surface isolation. The enclosing layer covers the visible background and
foreground, including their shadow outsets. Sampling halos and additional exports keep their own
storage. Actual measurement resolves size-dependent bounds before
enclosing isolation layers are placed. Global position changes update source mapping without resolving
optics. Measured size changes retain image and fixed-surface declarations that did not read
`size` while declaring their structure. Nested scopes share the current measured size; effect and
drawing callbacks receive that updated geometry. Declaration-time `size` reads rebuild the graph
on resizing, preserving size-dependent branches and captured constants. Density, layout direction,
shape and producer changes invalidate the declaration.
Background alpha below one uses one output covering source, shadow and background drawings.
Custom `BackdropDecoration` renderers share receiver resource ownership and invocation-scoped input
views with graph rendering. Their declared bounds contribute to placement outsets.

`BackdropRenderDefaults` supplies the root declaration and insets. `surface { }` uses the same image
operations at any nesting level, so it shares effect, primitive and resource lifecycle machinery.
Reachable process slots own effect contexts whose shader caches support uniform updates across
resolutions. A changed source under an existing shader key replaces that shader.

For structural variants, each renderer generates source on a cache miss and reuses the mutable
shader for uniform updates. Variant keys contain only the inputs that change the generated source.
Omitting a process slot or detaching releases its cache. Display refresh preserves shader caches
and invalidates recorded layers.

Skiko compiles each fixed built-in program on first use. Rough reflection filters and parallel
light bands reuse programs across tiles of the same renderer. Each tile and filter axis owns its
own uniforms.
The renderer retains up to eight exact roughness capacities and two band signatures. Android
creates mutable shaders directly from source.

Each contour renderer keeps one idle GPU SDF bake shader keyed by boundary algorithm, segment
capacity and group size. A bake takes exclusive ownership until recording finishes and rebinds
geometry even when the program matches. Overlapping generations never share mutable uniforms.
A superseded bake releases its shader on return; detaching releases the idle shader.

Layered progressive blur retains its branch layers and records each branch in surface coordinates
over the band where it contributes, including its sampling room. It retains gradient weights
across radius updates and reuses layers for levels that remain active when the ramp changes.
The fused path pools pyramids by input, sampling scale, storage geometry and optional contour tile.
Resolution unions compatible consumers’ read rectangles and level spans before packing the atlas.
A retained layer source also owns [shared recordings](../../modules/backdrop/src/commonMain/kotlin/effects/SharedSampling.kt)
across receivers. Integer translations preserve texel centers. A later receiver can use a covered
window when the source, graphics context, epoch, density, level phase, filter support, matte and
edge behavior agree. Reduced-resolution grids share only identical windows to preserve texel phase.
The final reader releases the recording. Android can clamp source coordinates
in the first gather and original-level lookup, keeping the expanded area virtual.
On Android and Skiko picture replay, a stacked glass panel with a single masked pyramid can retain a source-aligned window across
resizes when all lower layers have matching bounds and translations, clamp their edges, and
the deepest level has an integral source stride. The material sampler applies any fractional
translation. On Android, eligible panels use the continuous distance field for full-resolution
coverage and for the offset mask of broad shadows. Only the shadow mask is blurred at half
resolution. The retained levels and interior tile can occupy the fully covered part of this
mask when both fit with filtering guards. Otherwise the mask sits beside or below the levels,
keeping the previous arrangement across near ties. Cached fields with limited bounds and
arbitrary paths retain native outline coverage. Other stack configurations use the ordinary
source renderer.
Replay snapshots include the recording revision of every layer in stack order. A stable window
preserves the sampling grid across resizes, while updated recordings still refresh the pixels.
Skiko picture replay binds the coverage and shadow mask separately from the source atlas.
Each receiver retains its mask across source updates. Compatible receivers share source levels
regardless of contour, while changes to the storage window still require matching sample positions.
GPU display lists keep
referenced predecessor layers alive. Raster construction drops unpacked predecessors once consumed.
Full-resolution L0-only optics bypass the pool unless completion needs the original input. Each consumer binds
its own optical and lighting uniforms. Changes to lighting membership invalidate the receiving
primitive while keeping the source pyramid available for reuse.
Composite paints are retained; SrcOver layer draws with alpha 1 bypass the extra save-layer
operation. Shadow renderers retain native paint configuration and immutable inner-blur effects
across geometry-only recordings. Color and radius changes update the affected resources;
refresh and release clear their retained configuration.

Contour shader variants are retained by structural signature. Geometry and visual uniforms update
with each recording and each selection of a retained variant.
Contour primitives retain snapshot-observed outlines by shape, size, layout direction and density.
The `ContourShape` contract supplies ordered lines, arcs and cubic Béziers. The Capsule module
provides structured contours from its existing outline geometry. For default G2 geometry,
`Contour.continuousBoundary` carries the original unit curves and resolved physical corners.
The glass field evaluates a single corner near the edge and compares all four support values
where asymmetric corners can compete inside. Segment consumers flatten these contours on demand.
Optical parameter changes retain the contour; shape snapshot reads still invalidate it.
Curve subdivision accumulates coordinates in primitive float storage, preserving segment order
and the pixel flatness tolerance while avoiding per-coordinate boxing during resizing.
Highlighter searches with at least 32 segment slots use contiguous groups and their enclosing
bounds. A group whose distance lower bound cannot improve the selected boundary skips its
segment tests. The same grouping applies during signed distance field baking.
Remaining segments retain declaration order and the nearest-boundary tolerance;
the full contour remains available for outward-normal fallback. Group bounds share geometry
lifetime and refresh when padded uniform capacity changes.

Angular highlight profiles store ordered absolute-angle intervals and precomputed uniform arrays.
`AngleArc` from ltmath uses a start and a signed sweep, so cross-zero arcs remain continuous.
Profiles share closed-endpoint tolerance; the shader corrects native atan approximation before
testing intervals. Hard cuts use the same absolute range evaluation. Each response uses the
nearest-contour geometry.

## Keep ownership local

Recording belongs to the source producer; processing and presentation resources belong to their
consuming modifier nodes. Image-composition scopes share graph ownership; only the root receiver
scope selects foreground and exported outputs. DSL receiver boundaries keep nested declarations
from accidentally targeting an outer output. A node releases its layers and dependent caches when
its rendering role ends. Shared interaction state belongs to the provider and input owners that define its lifetime.
Receivers observe window-local light presence separately from drawing inputs. An empty window
selects the image preceding interior lighting, leaving its lighting nodes unreachable. Retaining
declaration positions preserves subsequent primitive renderers and their owned caches; only
reachable lighting nodes receive rendering resources. Interior lighting checks the finite support
of each light against affine receiver bounds before creating or binding its runtime shader. Corner
bounds include coordinate-rounding room; perspective receivers retain the general field path.
Movement updates this coverage check while retaining shader and primitive identity. Zero-intensity
lights whose support overlaps the receiver remain configured. Presence changes resolve the declaration;
source movement, intensity and membership changes within a nonempty window update recording
without resolving the effect chain.
Caller-supplied resources retain caller ownership across library refreshes.

[BackdropSourceRenderer](../../modules/backdrop/src/commonMain/kotlin/internal/BackdropSourceRenderer.kt)
keeps boundary resources per receiver. Sharing a backdrop therefore does not share the receiver's
boundary policy or temporary sampling buffers. Export domains describe visible output in layer
pixels, rounded outward after storage translation. They exclude unused sampling padding; buffer
allocation and source-domain bounds serve separate contracts.

[BackdropRenderer](../../modules/backdrop/src/commonMain/kotlin/BackdropRenderer.kt) owns
intermediate images and primitive renderers per receiver. Resolution traverses only reachable
images, propagates all input requests backwards, and constructs deferred effects after the final
storage extension is known. Each reachable transform retains an inverse matrix, refreshed and
validated during forward domain resolution and reused for backward sampling requests. Unused
transform slots and renderer closure release those matrices.
Source domains and sampling requests have separate bounds. Surface
clipping bounds its upstream request by the extended outline, retaining one pixel of antialiasing room.
Graph recording evaluates the current outline before reusing owned rounded-path geometry. Generic outlines
retain their fill rule when rebuilt for extended coverage.
A wider shadow branch still contributes its complete output bounds to graph storage without
forcing the clipped material's filters to sample that entire branch. Identity processing stages
and SrcOver draws with alpha 1 over a transparent base reuse their input storage;
resolution still observes their declarations and retains their complete sampling and coverage.
Adjacent native filters share one recording when each intermediate has a single consumer and
its sampling can be represented by the backend. On Android, a neighboring-pixel custom effect
or runtime shader retains a GPU image of its predecessor. The executor lowers effect stages
into retained recording passes within and across effect blocks; pointwise stages and native
Gaussian filters still compose where safe. Pass input recordings round sampling requests outward
to complete texels, independently of visible output clipping and finite source domains. Resizing
or changing uniforms reuses compatible pass layers; omission, refresh and closure release them.
Resolution reuses pass descriptors, fusion lists and input-retention flags. Each receiver retains
native blur filters and their sampling contracts by positive-radius declaration position. Equal
radius and tile policy reuse a filter; changed parameters replace it, and unused trailing slots
are released. Native filter composition is reused while both child effect identities remain
unchanged. Effect producers and deferred factories still run in their observing phases on each
resolution, preserving snapshot dependencies and geometry-dependent effects.
An exclusively consumed source records directly into that filtered layer. Independent foreground,
export and primitive readers retain their own shared images; fusion preserves every declared
sampling request and effect observation.
Within a graph recording, each shared image records once; presentation and export share it.
Each reachable node retains its latest successful output key and version. A reusable node compares
its own declaration, resolved request/storage, native pass identities, direct dependency versions and
observed drawing inputs. Dirty versions propagate only through consuming nodes. A managed
`LayerBackdrop` publishes a source revision after successful recording, replacement, clearing and
detachment, so equal bounds or object identity never imply equal pixels. On Skiko, retained
children can change their composition or layer properties without reading that state during
capture. For a layer sampled by the Mip pipeline, application snapshot changes schedule a
capture after recomposition. The producer queues its draw before notifying consumers and
publishes a single revision for that recording. Sampling the new revision renews this observation.
Revision notifications alone do not schedule captures. JVM also tracks child draw reads.
Global layout notifications cover position-only child changes.
Background, foreground and export retain independent snapshot observations in their drawing order,
so reused recordings keep their dependencies when opacity or child content changes. Geometry,
interaction membership and resource refreshes also invalidate recording. A visibility
transition prepares the active outputs and releases unused source-boundary resources.
The modifier can draw source-independent, single-consumer SrcOver operations and geometry commands
into the enclosing layer without a graph recording. Direct drawing applies to the background at
alpha one and to the foreground independently. A receiver with an export layer uses recorded
outputs. Source independence is derived from every reachable graph input, so fills, paints, clipping,
transforms, composites, masks and other operations share one rule. A source-free output always skips
source sampling; an isolated graph, shared image or unsupported compositing operation retains its
own recording when that output requires it. A source-free surface begins with a transparent
`group { }` or image and selects `CompositingStrategy.Auto` for paint that can join its consumer.

Fractional background alpha applies once through a receiver-owned presentation layer. Returning to
one releases that layer.
The selected export image is prepared before export recording, preserving the same graph-image
sharing across background and export.
Ordinary intermediate layers store the outward-rounded pixels requested from that node, with
surface-clip storage limited to its outline bounds and antialiasing room. Storage origins and sizes
resolve with the graph; integer placement preserves surface-local drawing coordinates. Native effect
layers retain the shared filter storage origin so their sampling coordinates remain consistent. Draw-scope and brush
sizes remain the surface size independently of intermediate storage dimensions.
Geometry wrappers and SrcOver composites use automatic compositing while retaining recorded
clipping. Paint defaults to offscreen isolation and exposes a compositing strategy for callers
whose drawing can compose directly into its consumer. Custom drawing, masks and primitives retain
offscreen isolation for destination blending; native effects also require offscreen rendering.

[ProcessedBackdropFrame](../../modules/backdrop/src/commonMain/kotlin/ProcessedBackdropFrame.kt) carries
same-draw graph and interaction information for primitives. It is invalidated before replacing its
underlying resources. Every intermediate uses the native rendering path, keeping intermediate pixels
in graphics resources.

Effect packages declare graph primitives through scope extensions. Public primitive registration
validates graph ownership and delegates execution to the receiver. Each primitive declares a
finite output domain and independent input sampling. Typed per-receiver renderers prepare after
all storage requests resolve; borrowed input views draw dependencies without exposing mutable
graph layers. Empty image domains contribute no visible extent. Display refresh drops transient
layers while preserving shader caches; omission, incompatible renderer keys and detach release
the renderer and its resource owner. [Custom primitives](custom-primitives.md) defines this contract.

Public deferred factories use `BackdropEffectContext` to read the final geometry and active stage
input. The context exposes `Density` and scopes shader keys by stage position. Each stage looks up
its shaders in the receiver's effect cache.

## Invalidate at the phase that consumes state

Declaration and resolution observers schedule placement invalidation. Placement coalesces both,
rebuilds an invalid declaration first, then resolves its effect parameters and updates isolation
bounds before drawing. This order also covers state shared by algorithm selection and its
parameters, independently of snapshot observer notification order. Drawing performs the same
pending-work check when needed. Changing between layered and filter blur changes topology;
parameter animation within a selected algorithm retains the graph. The topology selector is a
retained derived state whose equality separates structural from parameter dependencies.

Visual producers are observed by drawing or effect resolution. Explicit producers avoid reading
replaced style defaults, and inherited producers resolve locals at the modifier's use position.
Position-only updates invalidate receivers that sample a source, export a layer, or execute a
primitive or `drawWithContent` callback. Receivers with surface-local drawing reuse it during
translation. Changes to size, density, font scale, layout direction, or observed geometry inputs
resolve the graph before drawing.
Sampling extension is resolved before isolation placement so recording and isolation use consistent origins.

Surface isolation captures size, density, and layout direction during measurement, then configures
its retained layer during placement. Observed layer properties and render epochs invalidate
placement, allowing group-alpha changes without remeasuring a parent. Skiko isolation filters use
the expanded buffer coordinates: the surface origin lies at the left and top recording margins,
and the filter covers both margins on each axis.
[EpochResourceOwner](../../modules/backdrop/src/commonMain/kotlin/internal/EpochResourceOwner.kt) creates a
replacement before releasing the previous resource. A `LayerBackdrop` retains identity across
owned-layer refreshes, and consumers observe replacement/recording state before early returns so
an initially empty or detached source can become visible on a later recording.

## Resolve the nearest contour

Rectangles and rounded rectangles with circular corners use analytic bounds and radius uniforms.
Other outlines use cached flattened boundary geometry, while the original fill-rule-aware outline
clip preserves holes, concavities, and disconnected regions. Elliptical or unsuitable rounded
outlines keep the generic path.

Contour geometry can certify a central rectangle containing no boundary. Generic paths use
the bounds of their flattened segments, including holes and disconnected contours. Analytic
rectangles and circular rounded rectangles use the diagonal inset of the largest corner. The
renderer shrinks the certificate by the maximum band width and antialiasing room and rounds inward
to pixel boundaries.

Each highlight path has a pixel budget for one complete output tile. Larger outputs split into four
bands around the certified transparent interior; shapes without a usable interior always retain one
complete tile.

Independently recorded tiles retain one pixel of neighboring storage for presentation interpolation.
Disjoint output clips partition those edges while the original outline owns outer-edge antialiasing.
Shader origins translate tile coordinates into surface coordinates. Each tile evaluates bevel
lighting in those shared surface coordinates. When environment reflection is enabled, the graph
requests source pixels for the configured travel, filtering, and pixel footprint. Each tile records
its destination and reflection input in separate regions of one shader input layer. Receivers reuse
compatible layers and release unused ones as the layout contracts.

Basic highlights use a clipped uniform stroke whose color, gain, width, and opacity are drawing
parameters. The fixed-band contour shades an inner band and blends it over the destination. When its
environment is enabled, a graph stage weights exterior source pixels more strongly and applies the
requested Gaussian blur before shading. Key/fill highlights evaluate the post-material destination
inside the contour mask; their optional diffuse pair extends the sharp key and fill inward without
retaining another source image. The fused glass finish adds an exterior stroke and an offset
inner ring to diffuse key/fill. Clear omits the ring.

Generic shaders retain power-of-two segment storage and pass the active segment count as a
uniform. Segment, group and containment traversal stop at that count, including partially filled
groups. Active count changes reuse the shader program while the remaining shader signature
stays unchanged.
Highlight passes bound the search by the maximum directional band width plus antialiasing and
coordinate-tolerance margins. Segment and
group bounds reject candidates beyond that limit before a nearest candidate exists; pixels
outside the limit skip containment probes. The search retains enough extra distance room for
a chain of near-ties in declaration order. Unbounded geometry queries retain the complete search.
Once a nearest candidate exists, a segment's axis-aligned distance lower bound can reject
candidates beyond that distance plus a float guard.
Remaining candidates retain declaration order and the nearest-boundary tie tolerance. Storage
padding stays outside active traversal; degenerate active segments are skipped, preserving
nearest-boundary and containment results. Geometry caches segment orientation only when its
normal probe is separated from every boundary segment; uncertain segments retain the
containment probe at draw time. These conditions matter for thin features and nearby contours.
When every segment has a certified normal and the complete receiving surface lies within
the certificate coordinate domain, the shader variant uses retained signs directly. Its cache
signature includes this specialization, so changes in geometry or surface size select the matching
variant. Other generic contours retain containment classification.
Transparent interior rejection belongs to output geometry, keeping it outside shader traversal.
The containment loop keeps uniform participation and gates crossing work within each iteration,
preserving per-pixel execution masks when certified and uncertified segments share a pixel group.
Segment and group rejection also gate work within the traversal body. The nearest-boundary
function returns after normal classification; the distance limit gates containment work while
the caller rejects responses outside the visible band.

Larger contours build a temporary group-bound index while generating orientation certificates.
It rejects disjoint segment groups and containment groups outside the query's vertical range.
Small contours use direct scans; the resulting certificate persists with geometry while its
construction index is released.

The physical contour uses the nearest boundary position and outward normal to derive a bevel
normal. `widthProfile` scales the physical bevel width, and the radial profile determines the
slope used for directional light and the height used for reflection. Exclusions apply to the
nearest boundary normal. The renderer combines directional diffuse and specular light with the
material in linear extended sRGB before premultiplied output.

Follow [HighlightRenderer](../../modules/backdrop/src/commonMain/kotlin/highlight/HighlightRenderer.kt),
[BoundaryGeometry](../../modules/backdrop/src/commonMain/kotlin/internal/BoundaryGeometry.kt),
[FlattenedBoundaryGeometry](../../modules/backdrop/src/commonMain/kotlin/internal/FlattenedBoundaryGeometry.kt),
and the shared [flattened contour](../../modules/shape/src/commonMain/kotlin/FlattenedContour.kt)
implementation when changing this path. [Styles and decorations](styles-and-decorations.md) covers the
public parameters, and
[Backdrop integration](../backdrops.md#configure-contour-highlight-preparation) describes SDF
preparation.

## Write and place shader source

Keep production AGSL in top-level declarations in a feature-specific `*Shader.kt` file in the
owning package. Keep the whole program and its private fragments together. Renderers, effects, and
geometry can select, cache, configure, and bind those declarations.
A factory for a fixed program can live with its source, as in
[`LensRefractionShader.kt`](../../modules/backdrop/src/commonMain/kotlin/effects/LensRefractionShader.kt).
Tests can keep shader fixtures next to the behavior they exercise.

Include `Shader` in the names of source properties, source-producing functions, and named fragments.
Use names such as `AngleShader`, `contourLensShader`, and `geometryShaderFunctions` to identify the
code at its use site. Use `ShaderSource` where the name needs to distinguish text from a shader
factory or instance. Annotate source properties, source-producing functions, and string parameters
that accept shader code with `@Language("AGSL")`. The receiving parameter can supply the
annotation for an inline literal. Prefer `const val` for fixed text when the initializer supports
it. Use a function when Kotlin inputs determine the source.

Format the AGSL as it appears in Kotlin. Use two spaces per shader block level. A simple embedded
shader statement block can stay flush with the surrounding template. Indent complex blocks to show
their nesting in the source. Use raw string templates for constants and for large programs with
several fragments or inline substitutions. In a multiline concatenation, a leading `"" +` lets the
Kotlin formatter align the pieces. Keep assembled shader behavior and control flow intact when
changing source layout.

## Platform adapters

Common code owns rendering contracts and orchestration. Platform adapters supply native rendering
operations and resource-refresh signals. The source-set hierarchy and target coverage belong to the
[module build](../../modules/backdrop/build.gradle.kts); platform behavior and fallback boundaries are described
in [Platforms and HDR](platforms-and-hdr.md). Validate display behavior at the platform boundary as
well as testing the shared calculations.
