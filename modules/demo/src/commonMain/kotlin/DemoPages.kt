package top.ltfan.m3x.demo

import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.launch
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.compose.animation.AnimatedVisibilityWithBlur
import top.ltfan.m3x.compose.animation.core.withDefaultVisibilityThreshold
import top.ltfan.m3x.compose.foundation.GroupedLazyColumn
import top.ltfan.m3x.compose.foundation.item
import top.ltfan.m3x.compose.ui.layout.CornerRadii
import top.ltfan.m3x.datastore.MutableStore
import top.ltfan.m3x.demo.generated.resources.MR
import top.ltfan.m3x.demo.generated.resources.demo_alert
import top.ltfan.m3x.demo.generated.resources.demo_animate
import top.ltfan.m3x.demo.generated.resources.demo_animated_chip
import top.ltfan.m3x.demo.generated.resources.demo_blurred_entrance_and_exit
import top.ltfan.m3x.demo.generated.resources.demo_bottom_sheet
import top.ltfan.m3x.demo.generated.resources.demo_bottom_sheet_gesture_description
import top.ltfan.m3x.demo.generated.resources.demo_cancel
import top.ltfan.m3x.demo.generated.resources.demo_close
import top.ltfan.m3x.demo.generated.resources.demo_close_floating_actions
import top.ltfan.m3x.demo.generated.resources.demo_close_sheet
import top.ltfan.m3x.demo.generated.resources.demo_components_intro_description
import top.ltfan.m3x.demo.generated.resources.demo_confirm
import top.ltfan.m3x.demo.generated.resources.demo_container_shape
import top.ltfan.m3x.demo.generated.resources.demo_control
import top.ltfan.m3x.demo.generated.resources.demo_controls_and_resources
import top.ltfan.m3x.demo.generated.resources.demo_corner_metadata_unavailable
import top.ltfan.m3x.demo.generated.resources.demo_corner_policy
import top.ltfan.m3x.demo.generated.resources.demo_corner_radius_summary
import top.ltfan.m3x.demo.generated.resources.demo_corner_size_summary
import top.ltfan.m3x.demo.generated.resources.demo_dialog
import top.ltfan.m3x.demo.generated.resources.demo_disabled_action
import top.ltfan.m3x.demo.generated.resources.demo_dismiss
import top.ltfan.m3x.demo.generated.resources.demo_display_corners
import top.ltfan.m3x.demo.generated.resources.demo_done
import top.ltfan.m3x.demo.generated.resources.demo_draggable_glass_sheet
import top.ltfan.m3x.demo.generated.resources.demo_first_action
import top.ltfan.m3x.demo.generated.resources.demo_floating_layers
import top.ltfan.m3x.demo.generated.resources.demo_glass_snackbar_message
import top.ltfan.m3x.demo.generated.resources.demo_grouped_item_number
import top.ltfan.m3x.demo.generated.resources.demo_grouped_menu
import top.ltfan.m3x.demo.generated.resources.demo_keyboard_and_pointer_tooltip
import top.ltfan.m3x.demo.generated.resources.demo_live_resource_interaction_count
import top.ltfan.m3x.demo.generated.resources.demo_lower_panel_input_isolation
import top.ltfan.m3x.demo.generated.resources.demo_material_alert
import top.ltfan.m3x.demo.generated.resources.demo_material_alert_description
import top.ltfan.m3x.demo.generated.resources.demo_material_with_light
import top.ltfan.m3x.demo.generated.resources.demo_menus_and_transient_layers
import top.ltfan.m3x.demo.generated.resources.demo_modal_panels
import top.ltfan.m3x.demo.generated.resources.demo_nested_modal
import top.ltfan.m3x.demo.generated.resources.demo_nested_panel_foreground_description
import top.ltfan.m3x.demo.generated.resources.demo_nested_panel_interaction_description
import top.ltfan.m3x.demo.generated.resources.demo_open_a_dialog
import top.ltfan.m3x.demo.generated.resources.demo_open_another_panel
import top.ltfan.m3x.demo.generated.resources.demo_open_floating_actions
import top.ltfan.m3x.demo.generated.resources.demo_panel
import top.ltfan.m3x.demo.generated.resources.demo_panel_material
import top.ltfan.m3x.demo.generated.resources.demo_persistent_glass_tooltip
import top.ltfan.m3x.demo.generated.resources.demo_scrolls_beneath_the_progressive_glass_bar
import top.ltfan.m3x.demo.generated.resources.demo_section_number
import top.ltfan.m3x.demo.generated.resources.demo_show_alert
import top.ltfan.m3x.demo.generated.resources.demo_show_panel
import top.ltfan.m3x.demo.generated.resources.demo_snackbar
import top.ltfan.m3x.demo.generated.resources.demo_tooltip
import top.ltfan.m3x.demo.generated.resources.demo_unknown
import top.ltfan.m3x.demo.generated.resources.demo_window_corners
import top.ltfan.m3x.demo.generated.resources.demo_window_presentation
import top.ltfan.m3x.material.Button
import top.ltfan.m3x.material.FilterChip
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.OutlinedButton
import top.ltfan.m3x.material.TextButton
import top.ltfan.m3x.material.backdrop.BackdropSurface
import top.ltfan.m3x.material.overlay.IconButtonWithTooltip
import top.ltfan.m3x.material.overlay.MenuFloatingActionButton
import top.ltfan.m3x.material.overlay.OverlayAlertDialog
import top.ltfan.m3x.material.overlay.OverlayBottomSheet
import top.ltfan.m3x.material.overlay.OverlayDialog
import top.ltfan.m3x.material.overlay.OverlayMenu
import top.ltfan.m3x.material.overlay.OverlayMenuDefaults
import top.ltfan.m3x.material.overlay.OverlayMenuGroup
import top.ltfan.m3x.material.overlay.OverlayMenuItem
import top.ltfan.m3x.material.overlay.OverlayPlainTooltip
import top.ltfan.m3x.material.overlay.OverlaySnackbarHost
import top.ltfan.m3x.material.overlay.OverlayTooltipBox
import top.ltfan.m3x.material.overlay.rememberOverlayTooltipState
import top.ltfan.m3x.material.segmentedListGroup
import top.ltfan.m3x.material.theme.extended
import top.ltfan.m3x.settingspage.CompositeSettingsTree
import top.ltfan.m3x.settingspage.SettingsItem
import top.ltfan.m3x.settingspage.SettingsSource
import top.ltfan.m3x.settingspage.SliderCommitMode
import top.ltfan.m3x.settingspage.material.SettingsCustomOptions
import top.ltfan.m3x.settingspage.material.SettingsCustomOptionsRegistry
import top.ltfan.m3x.settingspage.material.SettingsItemOptionsProvider
import top.ltfan.m3x.settingspage.material.SettingsNumberRangeOptions
import top.ltfan.m3x.settingspage.material.SettingsPage
import top.ltfan.m3x.settingspage.material.SettingsSingleNumberOptions

@Composable
private fun DemoPageIntro(title: String, description: String) {
    Column(
        Modifier.fillMaxWidth().padding(ListItemDefaults.ContentPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun cornerRadiiText(
    resource: StringResource,
    corners: CornerRadii?,
    unknown: String,
): String =
    demoText(
        resource,
        corners?.topLeft?.toString() ?: unknown,
        corners?.topRight?.toString() ?: unknown,
        corners?.bottomRight?.toString() ?: unknown,
        corners?.bottomLeft?.toString() ?: unknown,
    )

@Composable
internal fun ComponentsPage() {
    var count by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    DemoPageHost {
        GroupedLazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = DemoContentPadding,
            spacing = 12.dp,
        ) {
            item {
                DemoPageIntro(
                    demoText(MR.strings.demo_material_with_light),
                    demoText(MR.strings.demo_components_intro_description),
                )
            }
            segmentedListGroup {
                header { Text(demoText(MR.strings.demo_container_shape)) }
                item { modifier, shapes ->
                    SegmentedListItem(shapes = shapes, modifier = modifier) {
                        val radii = MaterialTheme.extended.shapes.cornerRadii
                        val display = radii?.displayCorners
                        val window = radii?.windowCorners
                        val unknown = demoText(MR.strings.demo_unknown)
                        Column(
                            Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                if (radii == null)
                                    demoText(
                                        MR.strings.demo_corner_metadata_unavailable,
                                    )
                                else
                                    cornerRadiiText(
                                        MR.strings.demo_display_corners,
                                        display,
                                        unknown,
                                    ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                cornerRadiiText(MR.strings.demo_window_corners, window, unknown),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                demoText(
                                    MR.strings.demo_corner_policy,
                                    radii?.policy?.name ?: unknown,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                demoText(
                                    MR.strings.demo_window_presentation,
                                    radii?.windowPresentation?.toString() ?: unknown,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (radii != null) {
                                Text(
                                    demoText(
                                        MR.strings.demo_corner_radius_summary,
                                        radii.containerRadius.toString(),
                                        (radii.extraLargeIncreased.value / 32f).toString(),
                                        radii.source.name,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    demoText(
                                        MR.strings.demo_corner_size_summary,
                                        radii.extraSmall.toString(),
                                        radii.small.toString(),
                                        radii.medium.toString(),
                                        radii.large.toString(),
                                        radii.largeIncreased.toString(),
                                        radii.extraLarge.toString(),
                                        radii.extraLargeIncreased.toString(),
                                        radii.extraExtraLarge.toString(),
                                        radii.none.toString(),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            segmentedListGroup {
                header { Text(demoText(MR.strings.demo_controls_and_resources)) }
                item { modifier, shapes ->
                    SegmentedListItem(shapes = shapes, modifier = modifier) {
                        // Padding inside the collapsing content closes with its height.
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(
                                    MR.plurals.demo_live_resource_interaction_count,
                                    count,
                                    count,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            FlowRow(
                                Modifier.padding(top = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    count % 2 == 1,
                                    { count++ },
                                    label = { Text(demoText(MR.strings.demo_animated_chip)) },
                                )
                                IconButtonWithTooltip(
                                    rememberVectorPainter(Icons.Default.Info),
                                    demoText(MR.strings.demo_keyboard_and_pointer_tooltip),
                                    onClick = { count++ },
                                )
                                Button(onClick = { visible = !visible }) {
                                    Text(demoText(MR.strings.demo_animate))
                                }
                            }
                            AnimatedVisibilityWithBlur(
                                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                visible = visible,
                                enter =
                                    expandVertically(
                                        animationSpec =
                                            MaterialTheme.motionScheme
                                                .defaultSpatialSpec<IntSize>()
                                                .withDefaultVisibilityThreshold(
                                                    IntSize.VisibilityThreshold,
                                                ),
                                        clip = false,
                                    ),
                                exit =
                                    shrinkVertically(
                                        animationSpec =
                                            MaterialTheme.motionScheme
                                                .fastSpatialSpec<IntSize>()
                                                .withDefaultVisibilityThreshold(
                                                    IntSize.VisibilityThreshold,
                                                ),
                                        clip = false,
                                    ),
                                maxRadius = MaterialTheme.extended.enterExitBlurRadius,
                            ) {
                                Text(
                                    demoText(MR.strings.demo_blurred_entrance_and_exit),
                                    Modifier.fillMaxWidth().padding(top = 16.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
            }
            item {
                GlassPreview(
                    Modifier.fillMaxWidth()
                        .height(240.dp)
                        .clip(ListItemDefaults.segmentedShapes(0, 1).shape),
                ) {
                    Row(
                        Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        listOf(MaterialSurfaceRole.Control, MaterialSurfaceRole.Panel).forEach {
                            role ->
                            BackdropSurface(
                                shape = MaterialTheme.extended.shapes.full,
                                role = role,
                            ) {
                                TextButton(onClick = { count++ }) {
                                    Text(
                                        if (role == MaterialSurfaceRole.Control)
                                            demoText(MR.strings.demo_control)
                                        else demoText(MR.strings.demo_panel),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            repeat(4) { section ->
                segmentedListGroup {
                    header(key = "section-$section") {
                        Text(demoText(MR.strings.demo_section_number, section + 1))
                    }
                    items((0 until 4).toList(), key = { row -> "$section-$row" }) {
                        row,
                        modifier,
                        shapes ->
                        SegmentedListItem(
                            shapes = shapes,
                            modifier = modifier,
                            supportingContent = {
                                Text(
                                    demoText(
                                        MR.strings.demo_scrolls_beneath_the_progressive_glass_bar,
                                    ),
                                )
                            },
                        ) {
                            Text(demoText(MR.strings.demo_grouped_item_number, row + 1))
                        }
                    }
                }
            }
        }
    }
}

/** The glass in this preview samples only its local background, excluding its own pixels. */
@Composable
internal fun GlassPreview(
    modifier: Modifier = Modifier,
    hdrBackground: Boolean = false,
    backgroundContent: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = rememberBackdropLayer()
    BackdropHost(backdrop) {
        Box(modifier) {
            Box(
                Modifier.fillMaxSize()
                    .captureBackdrop(backdrop)
                    .background(demoBackground(PreviewBackground.Artwork)),
            ) {
                if (hdrBackground)
                    Canvas(Modifier.fillMaxSize()) {
                        val left = size.width * 0.08f
                        val top = size.height * 0.15f
                        val right = size.width * 0.56f
                        val bottom = size.height * 0.72f
                        clipRect(left, top, right, bottom) {
                            drawRect(
                                Color(
                                    4f,
                                    1.4f,
                                    0.25f,
                                    colorSpace = ColorSpaces.LinearExtendedSrgb,
                                ),
                                topLeft = Offset(left, top),
                                size = Size(right - left, bottom - top),
                            )
                            val stripeWidth = 5.dp.toPx()
                            var x = left - (bottom - top)
                            while (x < right) {
                                drawLine(
                                    Color(1f, 1f, 1f, colorSpace = ColorSpaces.LinearExtendedSrgb),
                                    start = Offset(x, top),
                                    end = Offset(x + bottom - top, bottom),
                                    strokeWidth = stripeWidth,
                                )
                                x += stripeWidth * 3f
                            }
                        }
                    }
                if (backgroundContent != null) backgroundContent()
                else
                    Column(Modifier.padding(16.dp)) {
                        repeat(20) {
                            Text(
                                "CONTENT · COLOR · TYPOGRAPHY",
                                color =
                                    if (it % 2 == 0) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.headlineSmall,
                            )
                        }
                    }
            }
            content()
        }
    }
}

@Composable
internal fun OverlaysPage() {
    var dialog by remember { mutableStateOf(false) }
    var alert by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var nested by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var fab by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val tooltip = rememberOverlayTooltipState(isPersistent = true)
    val snackbarMessage = demoText(MR.strings.demo_glass_snackbar_message)
    val dismissLabel = demoText(MR.strings.demo_dismiss)
    DemoPageHost {
        GroupedLazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = DemoContentPadding,
            spacing = 12.dp,
        ) {
            item {
                DemoPageIntro(
                    demoText(MR.strings.demo_floating_layers),
                    demoText(MR.strings.demo_nested_panel_interaction_description),
                )
            }
            segmentedListGroup {
                header { Text(demoText(MR.strings.demo_modal_panels)) }
                item { modifier, shapes ->
                    SegmentedListItem(shapes = shapes, modifier = modifier) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 2,
                        ) {
                            Button(
                                onClick = { dialog = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(demoText(MR.strings.demo_dialog))
                            }
                            Button(
                                onClick = { alert = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(demoText(MR.strings.demo_alert))
                            }
                            Button(
                                onClick = { sheet = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(demoText(MR.strings.demo_bottom_sheet))
                            }
                        }
                    }
                }
            }
            segmentedListGroup {
                header { Text(demoText(MR.strings.demo_menus_and_transient_layers)) }
                item { modifier, shapes ->
                    SegmentedListItem(shapes = shapes, modifier = modifier) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 2,
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) {
                                OutlinedButton(
                                    onClick = { menu = true },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(demoText(MR.strings.demo_grouped_menu))
                                }
                                OverlayMenu(
                                    expanded = { menu },
                                    onDismissRequest = { menu = false },
                                ) {
                                    OverlayMenuGroup(
                                        shapes = OverlayMenuDefaults.groupShape(0, 2),
                                    ) {
                                        OverlayMenuItem(
                                            { Text(demoText(MR.strings.demo_first_action)) },
                                            { menu = false },
                                        )
                                        OverlayMenuItem(
                                            { Text(demoText(MR.strings.demo_disabled_action)) },
                                            {},
                                            enabled = false,
                                        )
                                    }
                                    OverlayMenuGroup(
                                        shapes = OverlayMenuDefaults.groupShape(1, 2),
                                    ) {
                                        OverlayMenuItem(
                                            { Text(demoText(MR.strings.demo_open_a_dialog)) },
                                            {
                                                menu = false
                                                dialog = true
                                            },
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        snackbar.showSnackbar(
                                            snackbarMessage,
                                            actionLabel = dismissLabel,
                                            withDismissAction = true,
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(demoText(MR.strings.demo_snackbar))
                            }
                            OverlayTooltipBox(
                                tooltip = {
                                    OverlayPlainTooltip {
                                        Text(demoText(MR.strings.demo_persistent_glass_tooltip))
                                    }
                                },
                                state = tooltip,
                                modifier = Modifier.weight(1f),
                            ) {
                                OutlinedButton(
                                    onClick = { scope.launch { tooltip.show() } },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(demoText(MR.strings.demo_tooltip))
                                }
                            }
                        }
                    }
                }
            }
            item {
                GlassPreview(
                    Modifier.fillMaxWidth()
                        .height(260.dp)
                        .clip(ListItemDefaults.segmentedShapes(0, 1).shape),
                ) {
                    MenuFloatingActionButton(
                        expanded = { fab },
                        onExpandedChange = { fab = it },
                        modifier = Modifier.align(Alignment.Center),
                        buttonContent = { expanded ->
                            Icon(
                                if (expanded) Icons.Default.Close else Icons.Default.Add,
                                if (expanded) demoText(MR.strings.demo_close_floating_actions)
                                else demoText(MR.strings.demo_open_floating_actions),
                            )
                        },
                        menuContent = {
                            OverlayMenuItem(
                                { Text(demoText(MR.strings.demo_show_panel)) },
                                {
                                    fab = false
                                    dialog = true
                                },
                            )
                            OverlayMenuItem(
                                { Text(demoText(MR.strings.demo_show_alert)) },
                                {
                                    fab = false
                                    alert = true
                                },
                            )
                        },
                    )
                }
            }
        }
    }
    OverlayDialog(
        onDismissRequest = { dialog = false },
        visible = { dialog },
        sharedClipShape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                demoText(MR.strings.demo_panel_material),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                demoText(
                    MR.strings.demo_nested_panel_foreground_description,
                ),
            )
            Button(onClick = { nested = true }) {
                Text(demoText(MR.strings.demo_open_another_panel))
            }
            TextButton(onClick = { dialog = false }) {
                Text(demoText(MR.strings.demo_close))
            }
            OverlayAlertDialog(
                onDismissRequest = { nested = false },
                visible = { nested },
                confirmButton = {
                    TextButton(onClick = { nested = false }) {
                        Text(demoText(MR.strings.demo_done))
                    }
                },
                title = { Text(demoText(MR.strings.demo_nested_modal)) },
                text = {
                    Text(demoText(MR.strings.demo_lower_panel_input_isolation))
                },
            )
        }
    }
    OverlayAlertDialog(
        onDismissRequest = { alert = false },
        visible = { alert },
        confirmButton = {
            TextButton(onClick = { alert = false }) {
                Text(demoText(MR.strings.demo_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { alert = false }) {
                Text(demoText(MR.strings.demo_cancel))
            }
        },
        title = { Text(demoText(MR.strings.demo_material_alert)) },
        text = {
            Text(demoText(MR.strings.demo_material_alert_description))
        },
    )
    OverlayBottomSheet(onDismissRequest = { sheet = false }, visible = { sheet }) {
        Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                demoText(MR.strings.demo_draggable_glass_sheet),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                demoText(
                    MR.strings.demo_bottom_sheet_gesture_description,
                ),
            )
            TextButton(onClick = { sheet = false }) {
                Text(demoText(MR.strings.demo_close_sheet))
            }
        }
    }
    OverlaySnackbarHost(snackbar, Modifier.padding(bottom = 112.dp))
}

@Composable
internal fun DemoSettingsPage(store: MutableStore<DemoPreferences>) {
    val describer = remember(store) { store.settingsDescriber() }
    val commitMode =
        if (store.value.appearance.liveSliders) SliderCommitMode.WhileDragging
        else SliderCommitMode.OnRelease
    val itemOptions =
        remember(commitMode) {
            object : SettingsItemOptionsProvider {
                @Composable
                override fun <T : Number> singleNumber(
                    item: SettingsItem.Item.SingleNumber<T>,
                ): SettingsSingleNumberOptions<T> =
                    SettingsSingleNumberOptions(
                        sliderCommitMode = commitMode,
                    )

                @Composable
                override fun <T : Number> numberRange(
                    item: SettingsItem.Item.NumberRange<T>,
                ): SettingsNumberRangeOptions<T> =
                    SettingsNumberRangeOptions(
                        sliderCommitMode = commitMode,
                    )
            }
        }
    SettingsPage(
        describer,
        modifier = Modifier.fillMaxSize(),
        itemOptions = itemOptions,
        contentPadding = DemoContentPadding,
    )
}

@Composable
internal fun SettingsCatalogPage(store: MutableStore<FeatureSettings>, manual: ManualSettingsTree) {
    val generated = remember(store) { store.settingsDescriber() }
    val composite =
        remember(generated, manual) {
            CompositeSettingsTree(
                listOf(
                    SettingsSource("generated", generated, generated),
                    SettingsSource("runtime", manual),
                ),
            )
        }
    val itemOptions = remember {
        object : SettingsItemOptionsProvider {
            override val customItems = SettingsCustomOptionsRegistry {
                register(AccentRendererKey) {
                    SettingsCustomOptions(
                        editor = { _, draft, change ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Accent.entries.forEach { accent ->
                                    FilterChip(
                                        draft == accent,
                                        { change(accent) },
                                        label = { Text(accentLabel(accent)) },
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }
    SettingsPage(
        composite,
        modifier = Modifier.fillMaxSize().testTag("settings-catalog"),
        contentPadding = DemoContentPadding,
        itemOptions = itemOptions,
    )
}
