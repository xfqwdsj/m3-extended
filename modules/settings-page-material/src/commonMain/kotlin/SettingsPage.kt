package top.ltfan.m3x.settingspage.material

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.createChildTransition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFirst
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.fastLastOrNull
import androidx.compose.ui.util.fastMap
import androidx.compose.ui.util.fastMapNotNull
import androidx.compose.ui.util.fastMapTo
import dev.icerock.moko.resources.compose.stringResource
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import top.ltfan.m3x.compose.animation.BlurEnterExit
import top.ltfan.m3x.compose.animation.blurEnterExit
import top.ltfan.m3x.compose.animation.blurTransition
import top.ltfan.m3x.compose.animation.core.withDefaultVisibilityThreshold
import top.ltfan.m3x.compose.animation.rememberInterpolatedShape
import top.ltfan.m3x.compose.foundation.GroupedLazyColumn
import top.ltfan.m3x.compose.foundation.GroupedLazyListScope
import top.ltfan.m3x.compose.foundation.GroupedLazyListState
import top.ltfan.m3x.compose.foundation.rememberGroupedLazyListState
import top.ltfan.m3x.compose.ui.accessibility.SpatialMotionEnabled
import top.ltfan.m3x.material.OutlinedButton
import top.ltfan.m3x.material.SegmentedListGroupScope
import top.ltfan.m3x.material.Switch
import top.ltfan.m3x.material.TextButton
import top.ltfan.m3x.material.overlay.OverlayAlertDialogButtons
import top.ltfan.m3x.material.overlay.OverlayAlertDialogContent
import top.ltfan.m3x.material.overlay.OverlayDialog
import top.ltfan.m3x.material.overlay.OverlayMenu
import top.ltfan.m3x.material.overlay.OverlayMenuItem
import top.ltfan.m3x.material.overlay.sharedBoundsWithMotion
import top.ltfan.m3x.material.segmentedListGroup
import top.ltfan.m3x.material.theme.extended
import top.ltfan.m3x.overlay.LocalOverlayAnimatedVisibilityScope
import top.ltfan.m3x.overlay.LocalSharedElementTransitionsEnabled
import top.ltfan.m3x.overlay.OverlayNavigationTransition
import top.ltfan.m3x.overlay.localSharedTransitionScope
import top.ltfan.m3x.overlay.rememberOverlayNavigationTransition
import top.ltfan.m3x.resource.Resource
import top.ltfan.m3x.resource.compose.composeResource
import top.ltfan.m3x.resource.compose.resolve
import top.ltfan.m3x.settingspage.CompositeSettingsTree
import top.ltfan.m3x.settingspage.NumberType
import top.ltfan.m3x.settingspage.SettingsCommit
import top.ltfan.m3x.settingspage.SettingsItem
import top.ltfan.m3x.settingspage.SettingsItems
import top.ltfan.m3x.settingspage.SettingsNumbers
import top.ltfan.m3x.settingspage.SettingsPersistence
import top.ltfan.m3x.settingspage.SettingsPersistenceStatus
import top.ltfan.m3x.settingspage.SettingsSource
import top.ltfan.m3x.settingspage.SettingsTree
import top.ltfan.m3x.settingspage.SettingsValidation
import top.ltfan.m3x.settingspage.SettingsValue
import top.ltfan.m3x.settingspage.SettingsValues
import top.ltfan.m3x.settingspage.compose.SettingsEditSession
import top.ltfan.m3x.settingspage.compose.SettingsPresentationError
import top.ltfan.m3x.settingspage.compose.reportFailure
import top.ltfan.m3x.settingspage.material.generated.resources.MR
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_cancel
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_custom_editor_missing
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_from
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_invalid_bounds
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_invalid_number
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_invalid_step
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_loading
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_not_finite
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_out_of_bounds
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_range_order
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_read_failed
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_restore_default
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_retry
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_save
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_selected_count
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_to
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_too_long
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_too_short
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_unavailable
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_value
import top.ltfan.m3x.settingspage.material.generated.resources.m3x_settings_write_failed
import top.ltfan.m3x.settingspage.sliderMappingOrNull

private val LocalSettingsRowAvailable = compositionLocalOf { { true } }

/**
 * Supplies localized action labels and error text for the Material settings presentation.
 *
 * Resource adapters can localize each property independently. Use
 * [SettingsPresentationError.localizedMessage] to resolve error labels for caller-owned UI.
 *
 * @property loading This status appears while a settings source is loading.
 * @property readFailed This label describes an initial read failure.
 * @property writeFailed This label describes a failed write.
 * @property retry This label identifies the action that retries persistence.
 * @property cancel This label identifies the action that discards an editor draft.
 * @property save This label identifies the action that confirms an editor draft.
 * @property restoreDefault This label identifies the action that restores a setting's default.
 * @property from This label identifies the start of a numeric range.
 * @property to This label identifies the end of a numeric range.
 * @property selectedCount This function formats a multi-selector summary using its selected count.
 * @property invalidNumber This label describes invalid numeric input.
 * @property unavailable This label describes an unavailable setting action.
 * @property value This label identifies a standalone numeric input.
 * @property customEditorMissing This function formats the missing editor message using its ID.
 */
public class SettingsPageLabels(
    public val loading: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_loading)
    },
    public val readFailed: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_read_failed)
    },
    public val writeFailed: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_write_failed)
    },
    public val retry: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_retry)
    },
    public val cancel: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_cancel)
    },
    public val save: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_save)
    },
    public val restoreDefault: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_restore_default)
    },
    public val from: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_from)
    },
    public val to: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_to)
    },
    public val selectedCount: (Int) -> Resource<String> = { count ->
        composeResource { stringResource(MR.strings.m3x_settings_selected_count, count) }
    },
    public val invalidNumber: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_invalid_number)
    },
    public val unavailable: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_unavailable)
    },
    public val value: Resource<String> = composeResource {
        stringResource(MR.strings.m3x_settings_value)
    },
    public val customEditorMissing: (String) -> Resource<String> = { id ->
        composeResource { stringResource(MR.strings.m3x_settings_custom_editor_missing, id) }
    },
)

/**
 * Holds the current editor and its presentation state for a settings page.
 *
 * The page discards a draft whenever the active editor closes without confirmation. Keep the same
 * instance across recompositions to preserve presentation state and the current draft.
 *
 * @property transitionState The active item's ID is the target of this presentation transition.
 * @property editSession This session holds the active item, its draft, and any input or commit
 *   error.
 * @property activeItem This property identifies the edited item and is `null` when no editor is
 *   open.
 * @property draft This property holds the uncommitted value and is `null` without an active draft.
 * @property error This property reports the current input or commit failure and is `null`
 *   otherwise.
 */
@Stable
public class SettingsPageState {
    private var presentationState by mutableStateOf(SeekableTransitionState<String?>(null))
    public val transitionState: SeekableTransitionState<String?>
        get() = presentationState

    internal fun releasePresentation() {
        dismiss()
        presentationState = SeekableTransitionState(null)
    }

    private var session by mutableStateOf(SettingsEditSession())
    public val editSession: SettingsEditSession
        get() = session

    public val activeItem: SettingsItem.Item<*>?
        get() = editSession.activeItem

    public val draft: Any?
        get() = editSession.draft

    public val error: SettingsPresentationError.EditFailed?
        get() = activeItem?.let { item ->
            editSession.error?.let { SettingsPresentationError.EditFailed(item, it) }
        }

    /**
     * Starts a fresh draft from the current value of a visible, enabled item.
     *
     * @param item setting to edit
     */
    public fun open(item: SettingsItem.Item<*>) {
        if (!item.enabled || !item.shouldShow) return
        session = SettingsEditSession().apply { open(item) }
    }

    /**
     * Replaces the current draft and clears the previous edit error.
     *
     * @param value proposed value for the active setting
     */
    public fun changeDraft(value: Any?) {
        editSession.changeDraft(value)
    }

    /** Records an input error for the current session and keeps the last draft. */
    public fun invalidInput() {
        editSession.invalidInput()
    }

    /** Dismisses the active editor and discards its session. */
    public fun dismiss() {
        // Hosted exit content retains its captured session until the dialog finishes drawing.
        session = SettingsEditSession()
    }

    /** Closes the active editor by calling [dismiss]. */
    public fun close() {
        dismiss()
    }

    /**
     * Validates the active draft and submits it for a local write. The caller owns dismissal.
     *
     * @return whether the write was accepted locally
     */
    public fun confirm(): Boolean = editSession.confirm()
}

private class SettingsGroupVisibilityRecord(
    var root: SettingsItem,
    initiallyVisible: Boolean,
) {
    val visibility = MutableTransitionState(initiallyVisible)
    val rows = linkedMapOf<String, SettingsVisibilityRecord>()
    val rowOrder = mutableListOf<String>()
}

private class SettingsVisibilityRecord(
    var item: SettingsItem.Item<*>,
    initiallyVisible: Boolean,
) {
    val visibility = MutableTransitionState(initiallyVisible)
    var firstSegment by mutableStateOf(false)
    var lastSegment by mutableStateOf(false)
    var segmentShape by mutableStateOf<Shape?>(null)
}

/** Inserts a new ID beside its nearest visible neighbor, preferring the preceding neighbor. */
private fun insertByVisibleNeighbors(
    order: MutableList<String>,
    visibleIds: List<String>,
    position: Int,
) {
    val id = visibleIds[position]
    if (order.isEmpty() || (position > 0 && order.last() == visibleIds[position - 1])) {
        order.add(id)
        return
    }
    for (index in position - 1 downTo 0) {
        val previous = order.indexOf(visibleIds[index])
        if (previous >= 0) {
            order.add(previous + 1, id)
            return
        }
    }
    for (index in position + 1 until visibleIds.size) {
        val next = order.indexOf(visibleIds[index])
        if (next >= 0) {
            order.add(next, id)
            return
        }
    }
    order.add(id)
}

/** A rendered settings group: its root item and the rows the page currently shows for it. */
private typealias RenderedSettingsGroup = Pair<SettingsItem, List<SettingsItem.Item<*>>>

/** Whether a source with this status still contributes its items to the page. */
private fun SettingsPersistenceStatus.isReadable(): Boolean = this == Ready || this is WriteFailed

/** The groups and their visible rows that every readable source of the page renders, in order. */
private fun List<Pair<SettingsSource, SettingsPersistenceStatus>>.readableGroups():
    List<RenderedSettingsGroup> = buildList {
    this@readableGroups.fastForEach { [source, status] ->
        if (status.isReadable()) {
            for (root in source.tree.items) root.collectVisibleGroups(this)
        }
    }
}

private fun SettingsItem.collectVisibleGroups(destination: MutableList<RenderedSettingsGroup>) {
    if (!shouldShow) return
    val rows = ArrayList<SettingsItem.Item<*>>()
    when (this) {
        is Category -> {
            val children = children
            for (child in children) child.collectVisibleRows(rows)
            if (rows.isNotEmpty()) destination.add(this to rows)
            for (child in children) {
                if (child is Category) child.collectVisibleGroups(destination)
            }
        }
        is SettingsItem.Item<*> -> {
            collectVisibleRows(rows)
            if (rows.isNotEmpty()) destination.add(this to rows)
        }
    }
}

private fun SettingsItem.collectVisibleRows(destination: MutableList<SettingsItem.Item<*>>) {
    if (!shouldShow || this !is SettingsItem.Item<*>) return
    destination.add(this)
    for (child in children.orEmpty()) child.collectVisibleRows(destination)
}

/** Whether any readable source of the page still renders the item with [itemId]. */
private fun List<Pair<SettingsSource, SettingsPersistenceStatus>>.rendersItem(
    itemId: String,
): Boolean = fastAny { [source, status] ->
    status.isReadable() && source.tree.items.any { it.hasVisibleGroupRow(itemId) }
}

private fun SettingsItem.hasVisibleGroupRow(itemId: String): Boolean {
    if (!shouldShow) return false
    return when (this) {
        is Category ->
            children.any { it.hasVisibleRow(itemId) } ||
                children.any { it is Category && it.hasVisibleGroupRow(itemId) }
        is SettingsItem.Item<*> -> hasVisibleRow(itemId)
    }
}

private fun SettingsItem.hasVisibleRow(itemId: String): Boolean =
    shouldShow &&
        this is SettingsItem.Item<*> &&
        (id == itemId || children.orEmpty().any { it.hasVisibleRow(itemId) })

private fun List<String>.hasVisibleNeighbor(
    rowIndex: Int,
    visibleLazyKeys: Set<String>,
): Boolean =
    this[rowIndex] in visibleLazyKeys ||
        getOrNull(rowIndex - 1)?.let { it in visibleLazyKeys } == true ||
        getOrNull(rowIndex + 1)?.let { it in visibleLazyKeys } == true

/**
 * Registers every group and row of [currentGroups] and marks them visible. A row that left the tree
 * while still on screen keeps its record and is marked invisible so it can animate out. Returns
 * whether the registry changed.
 */
private fun updateVisibilityRegistry(
    groups: MutableMap<String, SettingsGroupVisibilityRecord>,
    groupOrder: MutableList<String>,
    currentGroups: List<RenderedSettingsGroup>,
    visibleLazyKeys: Set<String>,
    firstVisibleContent: Boolean,
): Boolean {
    var changed = false
    val currentGroupOrder = currentGroups.fastMap { it.first.id }
    currentGroups.fastForEachIndexed { groupIndex, [root, visibleRows] ->
        var adjacentGroupIsVisible = false
        val group =
            groups.getOrPut(root.id) {
                insertByVisibleNeighbors(groupOrder, currentGroupOrder, groupIndex)
                if (!firstVisibleContent) {
                    val groupOrderIndex = groupOrder.indexOf(root.id)
                    val previousGroup = groupOrder.getOrNull(groupOrderIndex - 1)?.let(groups::get)
                    val nextGroup = groupOrder.getOrNull(groupOrderIndex + 1)?.let(groups::get)
                    adjacentGroupIsVisible =
                        previousGroup?.rowOrder?.lastOrNull()?.let { it in visibleLazyKeys } ==
                            true ||
                            nextGroup?.root?.id?.let { it in visibleLazyKeys } == true ||
                            nextGroup?.rowOrder?.firstOrNull()?.let { it in visibleLazyKeys } ==
                                true
                }
                changed = true
                SettingsGroupVisibilityRecord(root, firstVisibleContent)
            }
        group.root = root
        group.visibility.targetState = true
        val visibleIds = visibleRows.fastMapTo(mutableSetOf()) { it.id }
        val visibleOrderIds = visibleRows.fastMap { it.id }
        visibleRows.fastForEachIndexed { rowIndex, item ->
            val row =
                group.rows.getOrPut(item.id) {
                    insertByVisibleNeighbors(group.rowOrder, visibleOrderIds, rowIndex)
                    changed = true
                    val initiallyVisible =
                        firstVisibleContent ||
                            (!adjacentGroupIsVisible &&
                                root.id !in visibleLazyKeys &&
                                !visibleOrderIds.hasVisibleNeighbor(rowIndex, visibleLazyKeys))
                    SettingsVisibilityRecord(item, initiallyVisible)
                }
            row.item = item
            row.visibility.targetState = true
        }
        val firstSegment = group.rowOrder.fastFirst { it in visibleIds }
        val lastSegment = checkNotNull(group.rowOrder.fastLastOrNull { it in visibleIds })
        group.rows.values.toList().fastForEach { row ->
            when (val id = row.item.id) {
                in visibleIds -> {
                    row.firstSegment = id == firstSegment
                    row.lastSegment = id == lastSegment
                }

                in visibleLazyKeys -> row.visibility.targetState = false
                else -> {
                    group.rows.remove(id)
                    group.rowOrder.remove(id)
                    changed = true
                }
            }
        }
    }
    return changed
}

/**
 * Marks every registered group that left [currentGroupIds] invisible and drops the records of the
 * rows that have already left the screen. Returns whether the registry changed.
 */
private fun pruneMissingVisibilityRecords(
    groups: MutableMap<String, SettingsGroupVisibilityRecord>,
    groupOrder: MutableList<String>,
    currentGroupIds: Set<String>,
    visibleLazyKeys: Set<String>,
): Boolean {
    var changed = false
    groups.values.toList().fastForEach { group ->
        if (group.root.id !in currentGroupIds) {
            group.visibility.targetState = false
            group.rows.values.toList().fastForEach { row ->
                row.visibility.targetState = false
                if (row.item.id !in visibleLazyKeys) {
                    group.rows.remove(row.item.id)
                    group.rowOrder.remove(row.item.id)
                    changed = true
                }
            }
            if (
                group.root.id !in visibleLazyKeys && group.rows.keys.none { it in visibleLazyKeys }
            ) {
                groups.remove(group.root.id)
                groupOrder.remove(group.root.id)
                changed = true
            }
        }
    }
    return changed
}

/**
 * Drops the records whose exit animation has settled and whose IDs [targets] no longer render.
 * Returns whether the registry changed.
 */
private fun pruneSettledVisibilityRecords(
    groups: MutableMap<String, SettingsGroupVisibilityRecord>,
    groupOrder: MutableList<String>,
    targets: Pair<Set<String>, Set<String>>,
): Boolean {
    var changed = false
    groups.values.toList().fastForEach { group ->
        group.rows.values.toList().fastForEach { row ->
            if (
                row.visibility.isIdle &&
                    !row.visibility.currentState &&
                    !row.visibility.targetState &&
                    row.item.id !in targets.second
            ) {
                group.rows.remove(row.item.id)
                group.rowOrder.remove(row.item.id)
                changed = true
            }
        }
        if (
            !group.visibility.targetState &&
                group.rows.isEmpty() &&
                group.root.id !in targets.first &&
                (group.root !is Category ||
                    (group.visibility.isIdle && !group.visibility.currentState))
        ) {
            groups.remove(group.root.id)
            groupOrder.remove(group.root.id)
            changed = true
        }
    }
    return changed
}

/** The visibility pair of every registered group and row, keyed by ID. */
private fun visibilitySnapshot(
    groups: Map<String, SettingsGroupVisibilityRecord>,
): List<Pair<String, Pair<Boolean, Boolean>>> =
    groups.values.flatMap { group ->
        listOf(group.root.id to (group.visibility.currentState to group.visibility.targetState)) +
            group.rows.values.map { row ->
                row.item.id to (row.visibility.currentState to row.visibility.targetState)
            }
    }

/** Page state and presentation dependencies shared by the settings rows. */
private class SettingsPageContext(
    val sharedTransition: SharedTransitionScope,
    val sharedElementTransitionsEnabled: Boolean,
    val state: SettingsPageState,
    val transition: Transition<String?>,
    val navigationTransition: OverlayNavigationTransition,
    val sharedShapes: Map<String, Shape>,
    val labels: SettingsPageLabels,
    val switchColorsCache: SettingsSwitchRowColorsCache,
    val sourceStatuses: List<Pair<SettingsSource, SettingsPersistenceStatus>>,
    val itemSpacingAfter: MutableMap<String, Dp>,
    val groupSpacingBefore: MutableMap<String, Dp>,
    val coroutineScope: CoroutineScope,
    val onError: (SettingsPresentationError) -> Unit,
)

/**
 * Renders a Material 3 Expressive settings page with segmented rows, optional category headings,
 * and modal editors.
 *
 * ### Host requirements
 * - Mount the page in the application's Material theme.
 * - Mount interactive pages inside an `OverlayHost`, which owns editor presentation and Back
 *   handling.
 * - Shared row/editor transitions are opt-in through [LocalSharedElementTransitionsEnabled] and are
 *   disabled by default and by reduced motion. Without them, an open editor leaves its row in place
 *   and uses the ordinary [OverlayDialog] presentation.
 * - Keep a generated describer stable for as long as the page displays its tree.
 *
 * ### Presentation configuration
 * [presentation] adds overrides to [LocalSettingsPresentation]. Each property follows
 * [SettingsPresentation]'s specificity and scope rules.
 *
 * ### Error delivery
 * [onError] receives persistence and edit failures. Persistence failures are reported once per
 * observed status transition. Edit failures are reported for each rejected user action. The caller
 * uses these events to present errors and offer recovery.
 *
 * @param store the settings tree to render
 * @param modifier the modifier applied to the page container
 * @param state retained editor and presentation-transition state for this page
 * @param lazyListState state for observing and controlling the grouped list
 * @param contentPadding padding around the list content
 * @param groupSpacing space between independently animated setting groups
 * @param editorShape the dialog shape, also used as the target shape when shared row transitions
 *   are enabled
 * @param labels localized action text and presentation-error labels
 * @param presentation local overrides for this settings content
 * @param onError receives structured failures without coupling the page to an error UI
 */
@Composable
public fun SettingsPage(
    store: SettingsTree,
    modifier: Modifier = Modifier,
    state: SettingsPageState = remember { SettingsPageState() },
    lazyListState: GroupedLazyListState = rememberGroupedLazyListState(),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    groupSpacing: Dp = 12.dp,
    editorShape: Shape = MaterialTheme.shapes.extraLarge,
    labels: SettingsPageLabels = remember { SettingsPageLabels() },
    presentation: SettingsPresentation? = null,
    onError: (SettingsPresentationError) -> Unit = {},
) {
    ProvideSettingsPresentation(presentation ?: Empty) {
        SettingsPageContent(
            store,
            modifier,
            state,
            lazyListState,
            contentPadding,
            groupSpacing,
            editorShape,
            labels,
            onError,
        )
    }
}

@Composable
private fun SettingsPageContent(
    store: SettingsTree,
    modifier: Modifier,
    state: SettingsPageState,
    lazyListState: GroupedLazyListState,
    contentPadding: PaddingValues,
    groupSpacing: Dp,
    editorShape: Shape,
    labels: SettingsPageLabels,
    onError: (SettingsPresentationError) -> Unit,
) {
    val sharedElementTransitionsEnabled =
        LocalSharedElementTransitionsEnabled.current && SpatialMotionEnabled
    DisposableEffect(state) {
        onDispose { state.releasePresentation() }
    }
    val transition = rememberTransition(state.transitionState)
    val navigationTransition =
        rememberOverlayNavigationTransition(
            state.transitionState,
            transition,
            state.activeItem?.id,
            null,
            isVisible = { id, key -> id != null && key == "setting:$id" },
        )
    val coroutineScope = rememberCoroutineScope()
    val switchColorsCache = remember { SettingsSwitchRowColorsCache() }
    val visibilityGroups = remember { linkedMapOf<String, SettingsGroupVisibilityRecord>() }
    val groupOrder = remember { mutableListOf<String>() }
    val itemSpacingAfter = remember { mutableStateMapOf<String, Dp>() }
    val groupSpacingBefore = remember { mutableStateMapOf<String, Dp>() }
    var visibilityRevision by remember { mutableStateOf(0) }
    val visibilityInitialized = remember { mutableStateOf(false) }
    val rootItems = store.items
    if (store !is CompositeSettingsTree) SettingsItems.requireUniqueIds(rootItems)
    val sources =
        if (store is CompositeSettingsTree) {
            store.sources
        } else {
            listOf(SettingsSource("default", store, store as? SettingsPersistence))
        }
    val activeItem = state.activeItem
    val sourceStatuses = rememberSourceStatuses(sources, onError)
    val visibleLazyKeys by
        remember(lazyListState) {
            derivedStateOf {
                lazyListState.layoutInfo.visibleItemsInfo.mapTo(mutableSetOf()) {
                    it.key.toString()
                }
            }
        }
    val currentGroups = sourceStatuses.readableGroups()
    val firstVisibleContent = !visibilityInitialized.value
    val currentGroupIds = currentGroups.fastMapTo(mutableSetOf()) { [root, _] -> root.id }
    val currentRowIds = mutableSetOf<String>()
    currentGroups.fastForEach { [_, rows] -> rows.fastMapTo(currentRowIds) { it.id } }
    val activeEligibleState =
        remember(activeItem, sourceStatuses) {
            derivedStateOf {
                activeItem != null &&
                    activeItem.enabled &&
                    activeItem.shouldShow &&
                    sourceStatuses.rendersItem(activeItem.id)
            }
        }
    val activeEligible by activeEligibleState
    LaunchedEffect(activeItem?.id, activeEligible) {
        if (activeItem != null && !activeEligible) state.close()
    }
    val latestTargets by rememberUpdatedState(currentGroupIds to currentRowIds)
    var registryChanged =
        updateVisibilityRegistry(
            groups = visibilityGroups,
            groupOrder = groupOrder,
            currentGroups = currentGroups,
            visibleLazyKeys = visibleLazyKeys,
            firstVisibleContent = firstVisibleContent,
        )
    if (currentGroups.isNotEmpty()) visibilityInitialized.value = true
    if (
        pruneMissingVisibilityRecords(
            groups = visibilityGroups,
            groupOrder = groupOrder,
            currentGroupIds = currentGroupIds,
            visibleLazyKeys = visibleLazyKeys,
        )
    ) {
        registryChanged = true
    }
    SideEffect {
        if (registryChanged) visibilityRevision++
    }
    val groupsForRender =
        remember(visibilityRevision) { groupOrder.fastMapNotNull { visibilityGroups[it] } }
    LaunchedEffect(Unit) {
        snapshotFlow {
            visibilityRevision
            visibilitySnapshot(visibilityGroups)
        }
            .collect {
                if (pruneSettledVisibilityRecords(visibilityGroups, groupOrder, latestTargets)) {
                    visibilityRevision++
                }
            }
    }
    localSharedTransitionScope {
        val editors = remember(state) { mutableStateMapOf<String, SettingsEditSession>() }
        state.activeItem?.let { editors[it.id] = state.editSession }
        LaunchedEffect(state, transition) {
            snapshotFlow {
                Triple(
                    transition.currentState,
                    transition.targetState,
                    transition.isRunning || isTransitionActive,
                )
            }
                .collect { [current, target, running] ->
                    if (!running && current == target) {
                        editors.keys.toList().fastForEach { id ->
                            if (id != target) editors.remove(id)
                        }
                    }
                }
        }
        val motionScheme = MaterialTheme.motionScheme
        val sharedShapes =
            if (sharedElementTransitionsEnabled) {
                editors.keys
                    .mapNotNull { id ->
                        key(id) {
                            val row =
                                remember(id) {
                                    visibilityGroups.values.firstNotNullOfOrNull { it.rows[id] }
                                }
                            val sourceShape = row?.segmentShape
                            if (row == null || sourceShape == null) {
                                null
                            } else {
                                val editorVisibility =
                                    transition.createChildTransition(
                                        label = "SettingsEditorShape",
                                    ) {
                                        it == id
                                    }
                                id to
                                    editorVisibility.rememberInterpolatedShape(
                                        start = sourceShape,
                                        end = editorShape,
                                        animationSpec = motionScheme.slowEffectsSpec(),
                                        isExpanded = { it },
                                    )
                            }
                        }
                    }
                    .toMap()
            } else emptyMap()
        val pageContext =
            SettingsPageContext(
                sharedTransition = this,
                sharedElementTransitionsEnabled = sharedElementTransitionsEnabled,
                state = state,
                transition = transition,
                navigationTransition = navigationTransition,
                sharedShapes = sharedShapes,
                labels = labels,
                switchColorsCache = switchColorsCache,
                sourceStatuses = sourceStatuses,
                itemSpacingAfter = itemSpacingAfter,
                groupSpacingBefore = groupSpacingBefore,
                coroutineScope = coroutineScope,
                onError = onError,
            )
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            groupsForRender.fastForEachIndexed { groupIndex, group ->
                key(group.root.id) {
                    SettingsGroupBoundarySpacing(
                        group = group,
                        groupIndex = groupIndex,
                        groupSpacing = groupSpacing,
                        groupSpacingBefore = groupSpacingBefore,
                    )
                }
            }
            GroupedLazyColumn(
                modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth(),
                state = lazyListState,
                contentPadding = contentPadding,
                itemSpacing = { previousKey, _ -> itemSpacingAfter[previousKey.toString()] },
                groupSpacing = { _, nextKey -> groupSpacingBefore[nextKey.toString()] },
            ) {
                settingsLoadingRows(sourceStatuses, labels)
                groupsForRender.fastForEachIndexed { _, group ->
                    settingsGroup(group, pageContext)
                }
            }
        }

        editors.forEach { [id, session] ->
            val active = session.activeItem ?: return@forEach
            key(id) {
                SettingsEditorDialog(
                    active = active,
                    session = session,
                    editorShape = editorShape,
                    eligible = { state.activeItem?.id == id && activeEligible },
                    context = pageContext,
                    onDismiss = { state.dismiss() },
                )
            }
        }
    }
}

/**
 * The status of every source of the page. A read or write failure is reported to [onError] once per
 * observed status transition.
 */
@Composable
private fun rememberSourceStatuses(
    sources: List<SettingsSource>,
    onError: (SettingsPresentationError) -> Unit,
): List<Pair<SettingsSource, SettingsPersistenceStatus>> {
    val currentOnError by rememberUpdatedState(onError)
    return sources.map { source ->
        key(source.id, source.persistence) {
            val status = source.persistence?.status?.collectAsState()?.value ?: Ready
            LaunchedEffect(status) {
                when (status) {
                    is ReadFailed ->
                        currentOnError(SettingsPresentationError.ReadFailed(source, status.cause))
                    is WriteFailed ->
                        currentOnError(SettingsPresentationError.WriteFailed(source, status.cause))
                    else -> Unit
                }
            }
            source to status
        }
    }
}

/** Records a loading row for each source that is still reading. */
private fun GroupedLazyListScope.settingsLoadingRows(
    sourceStatuses: List<Pair<SettingsSource, SettingsPersistenceStatus>>,
    labels: SettingsPageLabels,
) {
    sourceStatuses.fastForEach { [source, status] ->
        if (status == SettingsPersistenceStatus.Loading)
            segmentedListGroup {
                item(key = "${source.id}:status-loading", contentType = "settings-loading") { shapes
                    ->
                    SegmentedListItem(shapes = shapes) {
                        Text(labels.loading.resolve())
                    }
                }
            }
    }
}

/** Records a category heading and its independently animated segments. */
private fun GroupedLazyListScope.settingsGroup(
    group: SettingsGroupVisibilityRecord,
    context: SettingsPageContext,
) {
    val root = group.root
    segmentedListGroup(itemSpacing = 0.dp) {
        if (root is Category) {
            header(
                key = root.id,
                contentType = "settings-category",
                modifier = { Modifier.settingsGroupHeader(group) },
            ) {
                SettingsCategoryHeader(root)
            }
        }
        group.rowOrder.fastForEach { id ->
            group.rows[id]?.let { record ->
                settingsRowItem(record, group, context)
            }
        }
    }
}

/** Publishes the animated distance before a group to the grouped-list measurement strategy. */
@Composable
private fun SettingsGroupBoundarySpacing(
    group: SettingsGroupVisibilityRecord,
    groupIndex: Int,
    groupSpacing: Dp,
    groupSpacingBefore: MutableMap<String, Dp>,
) {
    val root = group.root
    val firstItemKey = if (root is Category) root.id else group.rowOrder.firstOrNull() ?: root.id
    val gap by
        animateDpAsState(
            targetValue =
                if (groupIndex == 0 || !group.visibility.targetState) 0.dp else groupSpacing,
            animationSpec =
                if (!SpatialMotionEnabled) snap()
                else
                    MaterialTheme.motionScheme
                        .fastSpatialSpec<Dp>()
                        .withDefaultVisibilityThreshold(Dp.VisibilityThreshold),
            label = "settings-group-gap-${root.id}",
        )
    SideEffect { groupSpacingBefore[firstItemKey] = gap.coerceAtLeast(0.dp) }
    DisposableEffect(firstItemKey) {
        onDispose { groupSpacingBefore.remove(firstItemKey) }
    }
}

/** The modifier that animates a category header into and out of the list. */
@Composable
private fun Modifier.settingsGroupHeader(
    group: SettingsGroupVisibilityRecord,
): Modifier {
    val root = group.root
    val reduceMotion = !SpatialMotionEnabled
    val groupTransition = rememberTransition(group.visibility)
    val headerFraction by
        groupTransition.animateFloat(
            transitionSpec = { MaterialTheme.motionScheme.fastEffectsSpec() },
            label = "settings-header-${root.id}",
        ) { visible ->
            if (visible) 1f else 0f
        }
    return blurTransition(
            { headerFraction },
            maxRadius = MaterialTheme.extended.enterExitBlurRadius,
        )
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val layoutFraction =
                if (reduceMotion) (if (group.visibility.targetState) 1f else 0f)
                else headerFraction.coerceIn(0f, 1f)
            val height = (placeable.height * layoutFraction).roundToInt()
            layout(placeable.width, height) { placeable.place(0, 0) }
        }
}

/** The label and optional description a category header renders. */
@Composable
private fun SettingsCategoryHeader(root: SettingsItem.Category) {
    val modifier = LocalSettingsPresentation.current.category(root.id)?.titleModifier ?: Modifier
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(root.resources.label.resolve())
        root.resources.description?.resolve()?.let { description ->
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Records one settings segment by its stable row ID. */
private fun SegmentedListGroupScope.settingsRowItem(
    record: SettingsVisibilityRecord,
    group: SettingsGroupVisibilityRecord,
    context: SettingsPageContext,
) {
    val entry = record.item
    item(key = entry.id, contentType = entry::class.simpleName) { _ ->
        with(context.sharedTransition) { SettingsRowEntry(record, group, context) }
    }
}

/**
 * Renders a settings row and animates its visibility. A hidden sizing copy reserves its space while
 * the editor is open.
 */
@Composable
private fun SharedTransitionScope.SettingsRowEntry(
    record: SettingsVisibilityRecord,
    group: SettingsGroupVisibilityRecord,
    context: SettingsPageContext,
) {
    val entry = record.item
    val motionScheme = MaterialTheme.motionScheme
    val visibleState = record.visibility
    val reduceMotion = !SpatialMotionEnabled
    val resolvedOptions = LocalSettingsPresentation.current.resolve(entry)
    val rowOptions = resolvedOptions?.row
    val shapes =
        rowOptions?.shapes
            ?: settingsSegmentShapes(record.firstSegment, record.lastSegment).let {
                if (entry is Switch) it.settingsSwitchShapes() else it
            }
    val colors =
        rowOptions?.colors
            ?: ListItemDefaults.segmentedColors().let {
                if (entry is Switch) context.switchColorsCache.resolve(it) else it
            }
    SideEffect { record.segmentShape = shapes.shape }
    val sharedShape = context.sharedShapes[entry.id]
    val gap =
        animateDpAsState(
            targetValue = if (record.lastSegment) 0.dp else ListItemDefaults.SegmentedGap,
            animationSpec =
                if (reduceMotion) snap()
                else
                    motionScheme
                        .fastSpatialSpec<Dp>()
                        .withDefaultVisibilityThreshold(
                            Dp.VisibilityThreshold,
                        ),
            label = "settings-segment-gap",
        )
    SideEffect { context.itemSpacingAfter[entry.id] = gap.value.coerceAtLeast(0.dp) }
    DisposableEffect(entry.id) {
        onDispose { context.itemSpacingAfter.remove(entry.id) }
    }
    AnimatedVisibility(
        visibleState = visibleState,
        enter =
            if (reduceMotion) EnterTransition.None
            else
                expandVertically(
                    animationSpec =
                        MaterialTheme.motionScheme
                            .fastSpatialSpec<IntSize>()
                            .withDefaultVisibilityThreshold(IntSize.VisibilityThreshold),
                    clip = true,
                ),
        exit =
            if (reduceMotion) ExitTransition.None
            else
                shrinkVertically(
                    animationSpec =
                        MaterialTheme.motionScheme
                            .fastSpatialSpec<IntSize>()
                            .withDefaultVisibilityThreshold(IntSize.VisibilityThreshold),
                    clip = true,
                ),
        modifier = Modifier.fillMaxWidth().testTag("settings-row:${entry.id}"),
    ) {
        CompositionLocalProvider(
            LocalSettingsRowAvailable provides
                {
                    group.visibility.targetState &&
                        visibleState.targetState &&
                        group.root.shouldShow &&
                        record.item.enabled &&
                        record.item.shouldShow &&
                        context.sourceStatuses.rendersItem(entry.id)
                },
        ) {
            BlurEnterExit(
                maxRadius = MaterialTheme.extended.enterExitBlurRadius,
                enterSpec = motionScheme.defaultEffectsSpec(),
                exitSpec = motionScheme.fastEffectsSpec(),
            ) {
                Box {
                    Box(Modifier.alpha(0f).clearAndSetSemantics {}) {
                        SettingsRow(
                            entry,
                            context.labels,
                            onOpen = {},
                            interactive = false,
                            modifier = Modifier,
                            onError = {},
                            sharedText = null,
                            shapes = shapes,
                            colors = colors,
                            listItemOptions = rowOptions,
                            resolvedOptions = resolvedOptions,
                        )
                    }
                    context.transition.AnimatedVisibility(
                        visible = {
                            !context.sharedElementTransitionsEnabled || it != entry.id
                        },
                        enter = EnterTransition.None,
                        exit = ExitTransition.None,
                    ) {
                        val sharedState =
                            if (context.sharedElementTransitionsEnabled) {
                                rememberSharedContentState("setting:${entry.id}")
                            } else {
                                null
                            }
                        val morph = sharedShape.takeIf {
                            sharedState != null && isTransitionActive && sharedState.isMatchFound
                        }
                        val containerShape = morph ?: shapes.shape
                        val rowSharedText =
                            if (sharedState == null) null
                            else SettingsSharedText("setting:${entry.id}", this)

                        Box(
                            Modifier.then(
                                    if (sharedState == null) Modifier
                                    else
                                        Modifier.sharedBoundsWithMotion(
                                            sharedContentState = sharedState,
                                            animatedVisibilityScope = this,
                                            resizeMode = ResizeMode.RemeasureToBounds,
                                            renderInOverlayDuringTransition =
                                                context.state.activeItem?.id == entry.id,
                                            shape = containerShape,
                                        ),
                                )
                                .testTag("settings-segment-container:${entry.id}")
                                .then(
                                    if (morph == null) Modifier
                                    else {
                                        val color =
                                            if (visibleState.targetState && entry.enabled)
                                                colors.containerColor
                                            else colors.disabledContainerColor
                                        Modifier.clip(morph).background(color)
                                    },
                                )
                                .then(
                                    if (visibleState.targetState) Modifier
                                    else Modifier.clearAndSetSemantics {},
                                ),
                        ) {
                            Box(
                                if (sharedState == null) Modifier
                                else
                                    Modifier.blurEnterExit(
                                        maxRadius = MaterialTheme.extended.enterExitBlurRadius,
                                        enterSpec = motionScheme.defaultEffectsSpec(),
                                        exitSpec = motionScheme.fastEffectsSpec(),
                                        fade = false,
                                    ),
                            ) {
                                SettingsRow(
                                    entry,
                                    context.labels,
                                    onOpen = {
                                        if (visibleState.targetState) {
                                            context.state.open(entry)
                                        }
                                    },
                                    onError = context.onError,
                                    interactive = visibleState.targetState,
                                    modifier = Modifier,
                                    sharedText = rowSharedText,
                                    shapes = if (morph == null) shapes else sharedSettingsRowShapes,
                                    colors = colors,
                                    listItemOptions = rowOptions,
                                    resolvedOptions = resolvedOptions,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The dialog that edits the active item. When shared transitions are enabled, its texts share their
 * strings with the row the editor was opened from.
 *
 * The hosted content reads [eligible] live so hiding an ancestor disables editor actions
 * immediately. It keeps the supplied [session] readable through exit after the page clears its
 * active editor.
 */
@Composable
private fun SharedTransitionScope.SettingsEditorDialog(
    active: SettingsItem.Item<*>,
    session: SettingsEditSession,
    editorShape: Shape,
    eligible: () -> Boolean,
    context: SettingsPageContext,
    onDismiss: () -> Unit,
) {
    val state = context.state
    val labels = context.labels
    val currentPresentation by rememberUpdatedState(LocalSettingsPresentation.current)
    val sharedState =
        if (context.sharedElementTransitionsEnabled) {
            rememberSharedContentState("setting:${active.id}")
        } else {
            null
        }
    val sharedShape = context.sharedShapes[active.id]
    OverlayDialog(
        navigationTransition = context.navigationTransition,
        navigationContentKey = "setting:${active.id}",
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding().widthIn(min = 280.dp, max = 560.dp).fillMaxWidth(),
        visible = { state.activeItem?.id == active.id },
        sharedContentState = sharedState,
        sharedClipShape = sharedShape ?: editorShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        val presentation = currentPresentation
        val resolvedOptions = presentation.resolve(active)
        val customEditor = (resolvedOptions as? CustomOptions)?.editor
        val reduceMotion = !SpatialMotionEnabled
        val overlayVisibility = LocalOverlayAnimatedVisibilityScope.current
        val editorSharedText =
            if (sharedState == null || overlayVisibility == null || reduceMotion) null
            else SettingsSharedText("setting:${active.id}", overlayVisibility)
        val save: () -> Unit = {
            if (eligible() && state.confirm()) onDismiss() else state.error?.let(context.onError)
        }
        BoxWithConstraints {
            OverlayAlertDialogContent(
                modifier = Modifier.heightIn(max = maxHeight * 0.9f).fillMaxWidth(),
                icon = null,
                title = {
                    Text(
                        active.resources.label.resolve(),
                        Modifier.settingsSharedLabel(editorSharedText),
                    )
                },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        active.resources.description?.resolve()?.let {
                            Text(it, Modifier.settingsSharedDescription(editorSharedText))
                        }
                        SettingsItemEditor(
                            active,
                            session,
                            labels,
                            save,
                            interactive = eligible(),
                            onError = context.onError,
                            sharedText = editorSharedText,
                            resolvedOptions = resolvedOptions,
                            presentation = presentation,
                        )
                    }
                },
                buttons = {
                    OverlayAlertDialogButtons(
                        confirmButton = {
                            TextButton(
                                enabled =
                                    eligible() && (active !is Custom<*> || customEditor != null),
                                onClick = save,
                            ) {
                                Text(labels.save.resolve())
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = onDismiss) { Text(labels.cancel.resolve()) }
                        },
                    )
                },
                buttonContentColor = MaterialTheme.colorScheme.primary,
                iconContentColor = MaterialTheme.colorScheme.secondary,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Resolves a structured validation issue with the Material renderer's localized strings.
 *
 * Call this helper in composition. The structured issue remains suitable for non-text presentations
 * such as an error icon or accessibility announcement.
 *
 * @return the localized user-facing validation message
 */
@Composable
public fun SettingsValidation.Issue.localizedMessage(): String =
    when (this) {
        is TooShort -> stringResource(MR.strings.m3x_settings_too_short, minimum)
        is TooLong -> stringResource(MR.strings.m3x_settings_too_long, maximum)
        NotFinite -> stringResource(MR.strings.m3x_settings_not_finite)
        InvalidBounds -> stringResource(MR.strings.m3x_settings_invalid_bounds)
        is OutOfBounds -> stringResource(MR.strings.m3x_settings_out_of_bounds, minimum, maximum)
        is InvalidStep -> stringResource(MR.strings.m3x_settings_invalid_step, step)
        RangeOrder -> stringResource(MR.strings.m3x_settings_range_order)
    }

/**
 * Renders one setting as a Material 3 segmented list row.
 *
 * ### Interaction
 * - Switch items expose checked state, [Role.Switch], and commit immediately.
 * - Items that accept precise input open their editor through [onOpen].
 * - Other clickable rows delegate activation to [onOpen].
 * - Restore-default gestures use the item's declared default when reset is enabled and the row is
 *   interactive.
 *
 * ### Appearance precedence
 * [presentation] adds overrides to [LocalSettingsPresentation]. Shapes and colors resolve
 * independently. Switch rows use their normal shape and colors when checked by default.
 *
 * @param item the setting to render
 * @param labels localized interaction text used by the row
 * @param onOpen requests the modal editor for items that provide one
 * @param modifier the modifier applied to the row surface
 * @param interactive whether user input is currently accepted
 * @param onError receives failures from immediate edits and restore-default actions
 * @param sharedText optional shared text identity used by a surrounding transition
 * @param presentation local overrides for this settings content
 */
@Composable
public fun SettingsRow(
    item: SettingsItem.Item<*>,
    labels: SettingsPageLabels,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    onError: (SettingsPresentationError) -> Unit = {},
    sharedText: SettingsSharedText? = null,
    presentation: SettingsPresentation? = null,
) {
    val resolvedOptions = currentSettingsPresentation(presentation).resolve(item)
    val listItemOptions = resolvedOptions?.row
    val shapes =
        listItemOptions?.shapes
            ?: ListItemDefaults.shapes().let {
                if (item is Switch) it.settingsSwitchShapes() else it
            }
    val colors =
        listItemOptions?.colors
            ?: if (item is Switch) rememberSettingsSwitchRowColors()
            else ListItemDefaults.segmentedColors()
    SettingsRow(
        item,
        labels,
        onOpen,
        modifier,
        interactive,
        onError,
        sharedText,
        shapes,
        colors,
        listItemOptions,
        resolvedOptions,
    )
}

@Composable
private fun SettingsRow(
    item: SettingsItem.Item<*>,
    labels: SettingsPageLabels,
    onOpen: () -> Unit,
    modifier: Modifier,
    interactive: Boolean,
    onError: (SettingsPresentationError) -> Unit,
    sharedText: SettingsSharedText?,
    shapes: ListItemShapes,
    colors: ListItemColors,
    listItemOptions: SettingsListItemOptions?,
    resolvedOptions: SettingsItemOptions?,
) {
    val currentInteractive = rememberUpdatedState(interactive)
    val currentItem = rememberUpdatedState(item)
    val currentAvailability = rememberUpdatedState(LocalSettingsRowAvailable.current)
    val eligibilityState =
        remember(item.id) {
            derivedStateOf {
                currentInteractive.value &&
                    currentItem.value.enabled &&
                    currentItem.value.shouldShow &&
                    currentItem.value.resetMode == Menu &&
                    currentAvailability.value()
            }
        }
    val eligible by eligibilityState
    var menuExpanded by remember(item.id) { mutableStateOf(false) }
    val restoreLabel = labels.restoreDefault.resolve()
    var menuAnchor by remember(item.id) { mutableStateOf<Offset?>(null) }
    val openMenu = { position: Offset? ->
        if (eligible && item.defaultValue != null) {
            menuAnchor = position
            menuExpanded = true
        }
    }
    val currentOpenMenu = rememberUpdatedState(openMenu)
    LaunchedEffect(item.id, eligible) {
        if (!eligible) menuExpanded = false
    }
    Box(Modifier.fillMaxWidth().restoreDefaultGestures(eligible) { currentOpenMenu.value(it) }) {
        SettingsRowContent(
            item,
            labels,
            onOpen,
            modifier
                .semantics {
                    if (eligible) {
                        onLongClick(label = restoreLabel) {
                            currentOpenMenu.value(null)
                            true
                        }
                    }
                }
                .fillMaxWidth(),
            interactive,
            onError,
            sharedText,
            shapes,
            colors,
            listItemOptions,
            resolvedOptions,
        )
        if (item.resetMode == Menu) {
            SettingsRestoreDefaultMenu(
                label = restoreLabel,
                expanded = { menuExpanded && eligibilityState.value },
                eligible = { eligibilityState.value },
                anchor = { menuAnchor },
                onDismiss = { menuExpanded = false },
                onRestore = {
                    SettingsCommit.tryRestoreDefault(item).reportFailure(item, onError)
                },
            )
        }
    }
}

/** The menu that restores the default value of a row, anchored at the pointer that opened it. */
@Composable
private fun SettingsRestoreDefaultMenu(
    label: String,
    expanded: () -> Boolean,
    eligible: () -> Boolean,
    anchor: () -> Offset?,
    onDismiss: () -> Unit,
    onRestore: () -> Unit,
) {
    val currentAnchor = rememberUpdatedState(anchor)
    val positionProvider =
        MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    val pointerPositionProvider =
        remember(positionProvider) {
            pointerMenuPositionProvider(positionProvider) { currentAnchor.value() }
        }
    OverlayMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        popupPositionProvider = pointerPositionProvider,
    ) {
        OverlayMenuItem(
            text = { Text(label) },
            enabled = eligible(),
            onClick = {
                onDismiss()
                if (eligible()) onRestore()
            },
        )
    }
}

/**
 * Anchors the menu at [pointer] inside the row bounds. When the pointer is absent,
 * [positionProvider] receives the full row bounds.
 *
 * [pointer] is a provider because the row records the pointer in the gesture that opens the menu
 * while the menu is placed afterward, so the position must be read at placement time rather than
 * captured when the menu is composed.
 */
private fun pointerMenuPositionProvider(
    positionProvider: DropdownMenuPopupPositionProvider,
    pointer: () -> Offset?,
): DropdownMenuPopupPositionProvider =
    object : DropdownMenuPopupPositionProvider by positionProvider {
        override fun calculatePosition(
            anchorBounds: IntRect,
            windowSize: IntSize,
            layoutDirection: LayoutDirection,
            popupContentSize: IntSize,
        ): IntOffset {
            val anchor =
                pointer()?.let {
                    val x = anchorBounds.left + it.x.roundToInt()
                    val y = anchorBounds.top + it.y.roundToInt()
                    IntRect(x, y, x, y)
                } ?: anchorBounds
            return positionProvider.calculatePosition(
                anchor,
                windowSize,
                layoutDirection,
                popupContentSize,
            )
        }
    }

private fun Modifier.restoreDefaultGestures(
    enabled: Boolean,
    onRestore: (Offset) -> Unit,
): Modifier =
    if (!enabled) this
    else
        pointerInput(enabled) {
                awaitEachGesture {
                    val pass = PointerEventPass.Initial
                    val down = awaitFirstDown(pass = pass)
                    if (down.type == Touch || down.type == Stylus) {
                        try {
                            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                waitForUpOrCancellation(pass = pass)
                            }
                        } catch (_: PointerEventTimeoutCancellationException) {
                            onRestore(down.position)
                            waitForUpOrCancellation(pass = pass)?.consume()
                        }
                    }
                }
            }
            .pointerInput(enabled) {
                awaitPointerEventScope {
                    while (true) {
                        val press = awaitPointerEvent(PointerEventPass.Initial)
                        if (
                            press.type == Press &&
                                press.changes.any { it.type == Mouse } &&
                                press.buttons.isSecondaryPressed
                        ) {
                            val pointerPosition = press.changes.first().position
                            press.changes.forEach { it.consume() }
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                                if (event.type == Release || event.changes.none { it.pressed })
                                    break
                            }
                            onRestore(pointerPosition)
                        }
                    }
                }
            }

@Composable
private fun SettingsRowContent(
    item: SettingsItem.Item<*>,
    labels: SettingsPageLabels,
    onOpen: () -> Unit,
    modifier: Modifier,
    interactive: Boolean,
    onError: (SettingsPresentationError) -> Unit,
    sharedText: SettingsSharedText?,
    shapes: ListItemShapes,
    colors: ListItemColors,
    listItemOptions: SettingsListItemOptions?,
    resolvedOptions: SettingsItemOptions?,
) {
    val finite = (item as? SingleNumber<*>)?.type as? Finite<*>
    val mapping = remember(finite) { finite?.sliderMappingOrNull() }
    if (item is SingleNumber<*> && finite != null && (mapping != null || finite.type == Slider)) {
        val options = resolvedOptions as? SettingsNumericOptions
        SliderSettingsRow(
            item,
            finite,
            interactive,
            onOpen,
            modifier,
            onError,
            options?.sliderCommitMode ?: OnRelease,
            sharedText,
            shapes,
            colors,
            listItemOptions,
            options?.input?.sliderColors,
        )
        return
    }
    if (item is NumberRange<*> && item.usesSliderBounds()) {
        val options = resolvedOptions as? SettingsNumberRangeOptions
        RangeSliderSettingsRow(
            item,
            labels,
            interactive,
            onOpen,
            modifier,
            onError,
            sharedText,
            shapes,
            colors,
            listItemOptions,
            options,
        )
        return
    }
    SettingsListItem(
        item,
        labels,
        onOpen,
        modifier,
        interactive,
        onError,
        sharedText,
        shapes,
        colors,
        listItemOptions,
        resolvedOptions,
    )
}

/** Whether either bound of the range renders as a slider instead of a plain row. */
@Composable
private fun SettingsItem.Item.NumberRange<*>.usesSliderBounds(): Boolean {
    val startType = startType as? Finite<*>
    val endType = endType as? Finite<*>
    val startSlider =
        remember(startType) { startType?.sliderMappingOrNull() != null } ||
            startType?.type == Slider
    val endSlider =
        remember(endType) { endType?.sliderMappingOrNull() != null } || endType?.type == Slider
    return startSlider || endSlider
}

// The shared surface clips the row's indication while it moves between endpoints.
private val sharedSettingsRowShapes =
    ListItemShapes(
        shape = RectangleShape,
        selectedShape = RectangleShape,
        pressedShape = RectangleShape,
        focusedShape = RectangleShape,
        hoveredShape = RectangleShape,
        draggedShape = RectangleShape,
    )

/** The plain list row of an item that neither renders nor edits as a slider. */
@Composable
private fun SettingsListItem(
    item: SettingsItem.Item<*>,
    labels: SettingsPageLabels,
    onOpen: () -> Unit,
    modifier: Modifier,
    interactive: Boolean,
    onError: (SettingsPresentationError) -> Unit,
    sharedText: SettingsSharedText?,
    shapes: ListItemShapes,
    colors: ListItemColors,
    listItemOptions: SettingsListItemOptions?,
    resolvedOptions: SettingsItemOptions?,
) {
    val title = item.resources.label.resolve()
    val description = item.resources.description?.resolve()
    val icon = item.resources.icon?.resolve() as? Painter
    val summary =
        when (item) {
            is Switch -> description
            is Selector<*> -> item.value.resources.label.resolve()
            is MultiSelector<*> -> labels.selectedCount(item.value.size).resolve()
            else -> description ?: item.value.toString()
        }
    val enabled = item.enabled && interactive
    val listItemModifier = modifier.semantics {
        if (item is Switch) {
            role = Role.Switch
            toggleableState = ToggleableState(item.value)
        }
        stateDescription = summary.orEmpty()
    }
    val supportingContent: (@Composable () -> Unit)? =
        summary
            ?.takeIf { it.isNotBlank() }
            ?.let { summaryText ->
                {
                    val summaryModifier =
                        when (item) {
                            is Selector<*> ->
                                Modifier.settingsSharedValue(sharedText, item.value.id)
                            !is MultiSelector<*> if description != null ->
                                Modifier.settingsSharedDescription(sharedText)

                            else -> Modifier
                        }
                    Text(summaryText, summaryModifier)
                }
            }
    val leadingContent: (@Composable () -> Unit)? = icon?.let {
        { Icon(it, contentDescription = null) }
    }
    val trailingContent: (@Composable () -> Unit)? =
        if (item is Switch) {
            val colors =
                (resolvedOptions as? SettingsSwitchOptions)?.switchColors ?: SwitchDefaults.colors()
            val content: @Composable () -> Unit = {
                Switch(
                    item.value,
                    onCheckedChange = null,
                    enabled = item.enabled && interactive,
                    colors = colors,
                )
            }
            content
        } else null
    val content: @Composable () -> Unit = {
        Text(title, Modifier.settingsSharedLabel(sharedText))
    }
    if (item is Switch) {
        SegmentedListItem(
            checked = item.value,
            onCheckedChange = { checked ->
                SettingsCommit.tryCommit(item, checked).reportFailure(item, onError)
            },
            shapes = shapes,
            enabled = enabled,
            supportingContent = supportingContent,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            modifier = listItemModifier,
            verticalAlignment =
                listItemOptions?.verticalAlignment ?: ListItemDefaults.verticalAlignment(),
            colors = colors,
            elevation = listItemOptions?.elevation ?: ListItemDefaults.elevation(),
            contentPadding = listItemOptions?.contentPadding ?: ListItemDefaults.ContentPadding,
            content = content,
        )
    } else {
        SegmentedListItem(
            onClick = onOpen,
            shapes = shapes,
            enabled = enabled,
            supportingContent = supportingContent,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            modifier = listItemModifier,
            verticalAlignment =
                listItemOptions?.verticalAlignment ?: ListItemDefaults.verticalAlignment(),
            colors = colors,
            elevation = listItemOptions?.elevation ?: ListItemDefaults.elevation(),
            contentPadding = listItemOptions?.contentPadding ?: ListItemDefaults.ContentPadding,
            content = content,
        )
    }
}

/**
 * Renders the editor body for one setting inside the caller's presentation.
 *
 * ### Editing contract
 * - Controls edit [SettingsEditSession.draft]. Input failures are recorded in the session and
 *   reported through [onError].
 * - Text field keyboard actions can request confirmation through [onSave].
 * - The surrounding presentation owns confirmation and dismissal.
 *
 * Text and precise numeric inputs use state-based Expressive outlined fields with tonal colors. The
 * presentation can override the field colors.
 *
 * ### Custom items
 * Register the item's key with [SettingsPresentation.Builder.custom] and supply the configuration
 * through [presentation] or [ProvideSettingsPresentation]. The editor receives the item's typed
 * draft. A missing editor is reported as [SettingsPresentationError.MissingCustomEditor].
 *
 * @param item the setting whose draft is being edited
 * @param state the edit session containing the active item and draft
 * @param labels localized labels used by built-in editors
 * @param onSave requests confirmation from the surrounding presentation
 * @param modifier the modifier applied to the editor body
 * @param onError receives invalid-input and missing-renderer failures
 * @param sharedText optional shared text identity used by a surrounding transition
 * @param presentation local overrides for this settings content
 */
@Composable
public fun SettingsItemEditor(
    item: SettingsItem.Item<*>,
    state: SettingsEditSession,
    labels: SettingsPageLabels,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    onError: (SettingsPresentationError) -> Unit = {},
    sharedText: SettingsSharedText? = null,
    presentation: SettingsPresentation? = null,
) {
    val effectivePresentation = currentSettingsPresentation(presentation)
    SettingsItemEditor(
        item,
        state,
        labels,
        onSave,
        modifier,
        interactive = true,
        onError = onError,
        sharedText = sharedText,
        resolvedOptions = effectivePresentation.resolve(item),
        presentation = effectivePresentation,
    )
}

@Composable
private fun SettingsItemEditor(
    item: SettingsItem.Item<*>,
    state: SettingsEditSession,
    labels: SettingsPageLabels,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    interactive: Boolean,
    onError: (SettingsPresentationError) -> Unit = {},
    sharedText: SettingsSharedText? = null,
    resolvedOptions: SettingsItemOptions?,
    presentation: SettingsPresentation,
) {
    val currentOnError by rememberUpdatedState(onError)
    val currentInteractive = rememberUpdatedState(interactive && item.enabled)
    val customEditor = (resolvedOptions as? CustomOptions)?.editor
    val focusManager = LocalFocusManager.current
    LaunchedEffect(interactive) {
        if (!interactive) focusManager.clearFocus(force = true)
    }
    LaunchedEffect(item, customEditor) {
        if (item is Custom<*> && customEditor == null) {
            currentOnError(SettingsPresentationError.MissingCustomEditor(item))
        }
    }
    Column(modifier.settingsEditorInput(interactive)) {
        val enabled = item.enabled && interactive
        when (item) {
            is Selector<*> ->
                SelectorEditor(
                    item,
                    state,
                    enabled,
                    sharedText,
                    presentation,
                )

            is MultiSelector<*> ->
                MultiSelectorEditor(
                    item,
                    state,
                    enabled,
                    presentation,
                )

            is Text ->
                TextEditor(
                    item,
                    state,
                    enabled,
                    onSave,
                    (resolvedOptions as? SettingsTextOptions)?.textFieldColors,
                )

            is SingleNumber<*> ->
                NumberEditor(
                    item,
                    state,
                    labels,
                    enabled = enabled,
                    onError = onError,
                    textFieldColors =
                        (resolvedOptions as? SettingsNumericOptions)?.input?.textFieldColors,
                )

            is NumberRange<*> ->
                RangeEditor(
                    item,
                    state,
                    labels,
                    enabled = enabled,
                    onError = onError,
                    options = resolvedOptions as? SettingsNumberRangeOptions,
                )

            is Custom<*> ->
                if (customEditor != null) {
                    customEditor(item, state.draft) { draft ->
                        if (currentInteractive.value) state.changeDraft(draft)
                    }
                }

            is Switch -> Unit
        }
    }
}

/** Blocks every pointer event while the editor is not interactive. */
private fun Modifier.settingsEditorInput(interactive: Boolean): Modifier =
    then(if (interactive) Modifier else Modifier.clearAndSetSemantics {}).pointerInput(
        interactive,
    ) {
        if (!interactive)
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach {
                    it.consume()
                }
            }
    }

/** The radio group that selects one option of [item]. */
@Composable
private fun SelectorEditor(
    item: SettingsItem.Item.Selector<*>,
    state: SettingsEditSession,
    enabled: Boolean,
    sharedText: SettingsSharedText?,
    presentation: SettingsPresentation,
) {
    @Suppress("UNCHECKED_CAST") val values = item.options as List<SettingsValue<Any?>>
    Column(
        Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        values.forEachIndexed { index, option ->
            val current = state.draft as? SettingsValue<*>
            val selected = current?.id == option.id
            val optionOptions = presentation.radioOption(item.id, option.id)
            val listItemOptions = optionOptions?.row
            val shapes =
                listItemOptions?.shapes ?: ListItemDefaults.segmentedShapes(index, values.size)
            val colors = listItemOptions?.colors ?: ListItemDefaults.segmentedColors()
            SegmentedListItem(
                selected = selected,
                onClick = { state.changeDraft(if (selected) current else option) },
                shapes = shapes,
                enabled = enabled,
                supportingContent = option.resources.description?.resolve()?.let { { Text(it) } },
                trailingContent = {
                    RadioButton(
                        selected,
                        onClick = null,
                        enabled = enabled,
                        colors = optionOptions?.radioButtonColors ?: RadioButtonDefaults.colors(),
                    )
                },
                verticalAlignment =
                    listItemOptions?.verticalAlignment ?: ListItemDefaults.verticalAlignment(),
                colors = colors,
                elevation = listItemOptions?.elevation ?: ListItemDefaults.elevation(),
                contentPadding = listItemOptions?.contentPadding ?: ListItemDefaults.ContentPadding,
                content = {
                    Text(
                        option.resources.label.resolve(),
                        Modifier.settingsSharedValue(sharedText, option.id),
                    )
                },
            )
        }
    }
}

/** The checkbox list that toggles the options of [item] in the draft. */
@Composable
private fun MultiSelectorEditor(
    item: SettingsItem.Item.MultiSelector<*>,
    state: SettingsEditSession,
    enabled: Boolean,
    presentation: SettingsPresentation,
) {
    @Suppress("UNCHECKED_CAST") val selected = state.draft as Set<SettingsValue<Any?>>
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        @Suppress("UNCHECKED_CAST")
        (item.options as List<SettingsValue<Any?>>).forEachIndexed { index, option ->
            val checked = SettingsValues.containsId(selected, option.id)
            val optionOptions = presentation.checkboxOption(item.id, option.id)
            val listItemOptions = optionOptions?.row
            val shapes =
                listItemOptions?.shapes
                    ?: ListItemDefaults.segmentedShapes(index, item.options.size)
            val colors = listItemOptions?.colors ?: ListItemDefaults.segmentedColors()
            SegmentedListItem(
                checked = checked,
                onCheckedChange = { checkedNow ->
                    state.changeDraft(
                        if (checkedNow) SettingsValues.withOption(selected, option)
                        else SettingsValues.withoutOption(selected, option.id).toSet(),
                    )
                },
                shapes = shapes,
                enabled = enabled,
                trailingContent = {
                    Checkbox(
                        checked,
                        onCheckedChange = null,
                        enabled = enabled,
                        colors = optionOptions?.checkboxColors ?: CheckboxDefaults.colors(),
                    )
                },
                verticalAlignment =
                    listItemOptions?.verticalAlignment ?: ListItemDefaults.verticalAlignment(),
                colors = colors,
                elevation = listItemOptions?.elevation ?: ListItemDefaults.elevation(),
                contentPadding = listItemOptions?.contentPadding ?: ListItemDefaults.ContentPadding,
                content = { Text(option.resources.label.resolve()) },
            )
        }
    }
}

/** The single-line or multiline text field that edits the draft of [item]. */
@Composable
private fun TextEditor(
    item: SettingsItem.Item.Text,
    state: SettingsEditSession,
    enabled: Boolean,
    onSave: () -> Unit,
    textFieldColors: TextFieldColors?,
) {
    val draft = state.draft as String
    val textState = key(state, item.id) { rememberTextFieldState(draft) }
    val focus = remember(state, item.id) { FocusRequester() }
    LaunchedEffect(state, textState, draft) {
        if (textState.text.toString() != draft) textState.setTextAndPlaceCursorAtEnd(draft)
    }
    LaunchedEffect(state, textState) {
        snapshotFlow { textState.text.toString() }.drop(1).collect(state::changeDraft)
    }
    LaunchedEffect(state, item.id) { focus.requestFocus() }
    OutlinedTextField(
        state = textState,
        label = { Text(item.resources.label.resolve()) },
        lineLimits =
            if (item.multiline) TextFieldLineLimits.MultiLine() else TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(imeAction = if (item.multiline) Default else Done),
        onKeyboardAction = {
            state.changeDraft(textState.text.toString())
            onSave()
        },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        enabled = enabled,
        labelPosition = TextFieldLabelPosition.Inside(),
        shape = OutlinedTextFieldDefaults.roundedShape,
        colors = textFieldColors ?: OutlinedTextFieldDefaults.tonalColors(),
    )
}

/**
 * Renders an editable numeric value and optional stepper controls.
 *
 * ### Controls
 * - A precise-entry field is available when the [NumberType] permits direct input.
 * - A finite non-slider descriptor that has no slider mapping also gets a stepper.
 *
 * ### Draft and confirmation
 * - Parseable input and stepper changes update [SettingsEditSession.draft].
 * - A parse failure marks the session invalid and reports `SettingsEditError.InvalidInput` through
 *   [onError].
 * - Call [SettingsEditSession.confirm] to run model validation and submit the draft. Read
 *   [SettingsEditSession.error] after a rejected confirmation.
 *
 * The precise-entry field uses a state-based Expressive outlined field. It takes its colors from
 * [LocalSettingsPresentation] when supplied and otherwise uses the tonal defaults.
 *
 * @param item the numeric setting to edit
 * @param state the session containing the numeric draft
 * @param labels localized field labels
 * @param modifier the modifier applied to the editor column
 * @param onError receives parse failures while editing
 */
@Composable
public fun NumberEditor(
    item: SettingsItem.Item.SingleNumber<*>,
    state: SettingsEditSession,
    labels: SettingsPageLabels,
    modifier: Modifier = Modifier,
    onError: (SettingsPresentationError) -> Unit = {},
) {
    val options = LocalSettingsPresentation.current.resolve(item) as? SettingsNumericOptions
    NumberEditor(
        item,
        state,
        labels,
        modifier,
        enabled = true,
        onError = onError,
        textFieldColors = options?.input?.textFieldColors,
    )
}

@Composable
private fun NumberEditor(
    item: SettingsItem.Item.SingleNumber<*>,
    state: SettingsEditSession,
    labels: SettingsPageLabels,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onError: (SettingsPresentationError) -> Unit = {},
    textFieldColors: TextFieldColors?,
) {
    val current = state.draft as Number
    val finite = item.type as? Finite<*>
    val textState = key(state, item.id) { rememberTextFieldState(current.toString()) }
    val currentOnError by rememberUpdatedState(onError)
    LaunchedEffect(state, item, textState) {
        snapshotFlow { textState.text.toString() }
            .drop(1)
            .collect { input ->
                val parsed = SettingsNumbers.parse(input, item.type.kind)
                if (parsed == null) {
                    state.invalidInput()
                    currentOnError(SettingsPresentationError.EditFailed(item, InvalidInput))
                } else state.changeDraft(parsed)
            }
    }
    val mapping = remember(finite) { finite?.sliderMappingOrNull() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (finite != null && finite.type != Slider && mapping == null) {
            NumberStepper(
                current,
                finite,
                enabled = enabled,
                onChange = {
                    textState.setTextAndPlaceCursorAtEnd(it.toString())
                    state.changeDraft(it)
                },
            )
        }
        if (finite?.allowInput != false)
            OutlinedTextField(
                state = textState,
                label = { Text(labels.value.resolve()) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                labelPosition = TextFieldLabelPosition.Inside(),
                shape = OutlinedTextFieldDefaults.roundedShape,
                colors = textFieldColors ?: OutlinedTextFieldDefaults.tonalColors(),
            )
    }
}

/**
 * Renders editable start and end values for a numeric range.
 *
 * ### Controls
 * - Each endpoint uses its own numeric descriptor to determine whether it offers precise entry or a
 *   stepper.
 * - A stepper is shown for a finite non-slider endpoint that has no slider mapping.
 *
 * ### Draft and confirmation
 * - Both inputs must parse before the editor replaces [SettingsEditSession.draft] with a pair.
 * - If either input fails to parse, the session records `SettingsEditError.InvalidInput` and
 *   reports it through [onError].
 * - Call [SettingsEditSession.confirm] to validate the endpoints and their ordering and submit the
 *   pair. Read [SettingsEditSession.error] after a rejected confirmation.
 *
 * Both precise-entry fields use state-based Expressive outlined fields. Each endpoint takes its
 * colors from [LocalSettingsPresentation] when supplied and otherwise uses the tonal defaults.
 *
 * @param item the range setting to edit
 * @param state the session containing the range draft
 * @param labels localized start, end, and value labels
 * @param modifier the modifier applied to the editor column
 * @param onError receives parse failures while editing
 */
@Composable
public fun RangeEditor(
    item: SettingsItem.Item.NumberRange<*>,
    state: SettingsEditSession,
    labels: SettingsPageLabels,
    modifier: Modifier = Modifier,
    onError: (SettingsPresentationError) -> Unit = {},
) {
    val options = LocalSettingsPresentation.current.resolve(item) as? SettingsNumberRangeOptions
    RangeEditor(item, state, labels, modifier, enabled = true, onError = onError, options = options)
}

@Composable
private fun RangeEditor(
    item: SettingsItem.Item.NumberRange<*>,
    state: SettingsEditSession,
    labels: SettingsPageLabels,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onError: (SettingsPresentationError) -> Unit = {},
    options: SettingsNumberRangeOptions?,
) {
    (val first, val second) = state.draft as Pair<*, *>
    val start = first as Number
    val end = second as Number
    val finite = item.startType as? Finite<*>
    val endFinite = item.endType as? Finite<*>
    val startText = key(state, item.id, "start") { rememberTextFieldState(start.toString()) }
    val endText = key(state, item.id, "end") { rememberTextFieldState(end.toString()) }
    val currentOnError by rememberUpdatedState(onError)
    LaunchedEffect(state, item, startText, endText) {
        snapshotFlow { startText.text.toString() to endText.text.toString() }
            .drop(1)
            .collect { [startInput, endInput] ->
                updateRangeDraft(startInput, endInput, item, state, currentOnError)
            }
    }
    val startMapping = remember(finite) { finite?.sliderMappingOrNull() }
    val endMapping = remember(endFinite) { endFinite?.sliderMappingOrNull() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (finite != null && finite.type != Slider && startMapping == null) {
            NumberStepper(
                start,
                finite,
                onChange = {
                    startText.setTextAndPlaceCursorAtEnd(it.toString())
                    updateRangeDraft(
                        startText.text.toString(),
                        endText.text.toString(),
                        item,
                        state,
                        onError,
                    )
                },
            )
        }
        if (endFinite != null && endFinite.type != Slider && endMapping == null) {
            NumberStepper(
                end,
                endFinite,
                onChange = {
                    endText.setTextAndPlaceCursorAtEnd(it.toString())
                    updateRangeDraft(
                        startText.text.toString(),
                        endText.text.toString(),
                        item,
                        state,
                        onError,
                    )
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (finite?.allowInput != false) {
                OutlinedTextField(
                    state = startText,
                    label = { Text(labels.from.resolve()) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    labelPosition = TextFieldLabelPosition.Inside(),
                    shape = OutlinedTextFieldDefaults.roundedShape,
                    colors =
                        options?.start?.textFieldColors ?: OutlinedTextFieldDefaults.tonalColors(),
                )
            }
            if (endFinite?.allowInput != false) {
                OutlinedTextField(
                    state = endText,
                    label = { Text(labels.to.resolve()) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    labelPosition = TextFieldLabelPosition.Inside(),
                    shape = OutlinedTextFieldDefaults.roundedShape,
                    colors =
                        options?.end?.textFieldColors ?: OutlinedTextFieldDefaults.tonalColors(),
                )
            }
        }
    }
}

/**
 * Shows a numeric value with controls for stepping up and down. A control is disabled when its step
 * would leave the value unchanged.
 *
 * @param value current numeric value
 * @param finite numeric descriptor for the bounds and step rules
 * @param onChange callback receiving the next value
 * @param modifier modifier applied to the stepper
 * @param enabled whether the step controls accept input
 */
@Composable
public fun NumberStepper(
    value: Number,
    finite: NumberType.Finite<*>,
    onChange: (Number) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val previous = SettingsNumbers.stepNumber(value, finite, increase = false)
    val next = SettingsNumbers.stepNumber(value, finite, increase = true)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        OutlinedButton(
            enabled = enabled && previous != value,
            onClick = { onChange(previous) },
        ) {
            Text("−")
        }
        Text(value.toString(), modifier = Modifier.padding(12.dp))
        OutlinedButton(
            enabled = enabled && next != value,
            onClick = { onChange(next) },
        ) {
            Text("+")
        }
    }
}

private fun updateRangeDraft(
    startText: String,
    endText: String,
    item: SettingsItem.Item.NumberRange<*>,
    state: SettingsEditSession,
    onError: (SettingsPresentationError) -> Unit,
) {
    val parsedStart = SettingsNumbers.parse(startText, item.startType.kind)
    val parsedEnd = SettingsNumbers.parse(endText, item.endType.kind)
    if (parsedStart == null || parsedEnd == null) {
        state.invalidInput()
        onError(SettingsPresentationError.EditFailed(item, InvalidInput))
    } else state.changeDraft(parsedStart to parsedEnd)
}
