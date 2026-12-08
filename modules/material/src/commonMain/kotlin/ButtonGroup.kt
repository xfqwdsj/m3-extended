/*
 * Copyright 2024 The Android Open Source Project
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

package top.ltfan.m3x.material

import androidx.annotation.FloatRange
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.ButtonGroup as MaterialButtonGroup
import androidx.compose.material3.ButtonGroupDefaults as MaterialButtonGroupDefaults
import androidx.compose.material3.ButtonGroupMenuState
import androidx.compose.material3.ButtonGroupScope as MaterialButtonGroupScope
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuItem as MaterialDropdownMenuItem
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import top.ltfan.m3x.material.theme.extended

/**
 * Arranges buttons horizontally and moves overflowing items into a dropdown menu.
 *
 * Children using [ButtonGroupScope.animateWidth] expand when pressed and compress their neighbors.
 * Its compression limit bounds how much width each child can give up. Use
 * [ButtonGroupScope.clickableItem] for standard items, or [ButtonGroupScope.customItem] to supply
 * custom content.
 *
 * @param overflowIndicator composable shown at the end of the group when items overflow. It
 *   receives the [ButtonGroupMenuState] for presenting the menu.
 * @param modifier modifier applied to the group
 * @param expandedRatio the fraction of the pressed item's resting width requested as growth by
 *   compressing its neighbors. The default comes from [MaterialButtonGroupDefaults.ExpandedRatio].
 *   A value of zero disables width changes. A value of one requests twice the resting width,
 *   subject to available space and the neighbors' compression limits.
 * @param horizontalArrangement horizontal arrangement of the items
 * @param verticalAlignment default vertical alignment of the items
 * @param content items registered through [ButtonGroupScope]. Custom items use
 *   [ButtonGroupScope.animateWidth] on their group content to participate in width animation.
 */
@Composable
public fun ButtonGroup(
    overflowIndicator: @Composable (ButtonGroupMenuState) -> Unit,
    modifier: Modifier = Modifier,
    @FloatRange(0.0) expandedRatio: Float = MaterialButtonGroupDefaults.ExpandedRatio,
    horizontalArrangement: Arrangement.Horizontal =
        MaterialButtonGroupDefaults.HorizontalArrangement,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: ButtonGroupScope.() -> Unit,
): Unit =
    MaterialButtonGroup(
        overflowIndicator = overflowIndicator,
        modifier = modifier,
        expandedRatio = expandedRatio,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
        content = { ButtonGroupScope(this).content() },
    )

/** Registers theme-aware group items and configures the layout of custom items. */
public class ButtonGroupScope internal constructor(private val delegate: MaterialButtonGroupScope) {
    /**
     * Allocates remaining width in proportion to the weight of each weighted sibling, after
     * accounting for items that use their natural width.
     *
     * @param weight positive weight used to allocate the remaining width relative to the total
     *   weight of all weighted siblings.
     */
    public fun Modifier.weight(weight: Float): Modifier = with(delegate) { weight(weight) }

    /**
     * Overrides the group's default vertical alignment for this item.
     *
     * @param alignment vertical alignment within the group
     */
    public fun Modifier.align(alignment: Alignment.Vertical): Modifier =
        with(delegate) { align(alignment) }

    /**
     * Expands a pressed item by taking width from its neighbors. The default compression limit
     * follows Material's button end padding.
     *
     * @param interactionSource source the group observes for press interactions
     */
    public fun Modifier.animateWidth(interactionSource: InteractionSource): Modifier =
        with(delegate) { animateWidth(interactionSource) }

    /**
     * Expands a pressed item by taking width from its neighbors and limits how much width this item
     * can give up when a neighbor is pressed.
     *
     * @param interactionSource source the group observes for press interactions
     * @param compressionLimit maximum width this item can give up
     */
    public fun Modifier.animateWidth(
        interactionSource: InteractionSource,
        compressionLimit: Dp,
    ): Modifier = with(delegate) { animateWidth(interactionSource, compressionLimit) }

    /**
     * Registers custom content with separate representations for the group and its overflow menu.
     * Apply [animateWidth] to the group representation to participate in press animation.
     *
     * @param buttonGroupContent item shown when it fits in the group
     * @param menuContent the item displayed in the overflow menu, given its [ButtonGroupMenuState]
     */
    public fun customItem(
        buttonGroupContent: @Composable () -> Unit,
        menuContent: @Composable (ButtonGroupMenuState) -> Unit,
    ): Unit = delegate.customItem(buttonGroupContent, menuContent)

    /**
     * Adds an action using a themed button in the group and an action item in the overflow menu.
     * Activating it from the menu also dismisses the menu.
     *
     * @param onClick action invoked on activation
     * @param label text shown in the group and menu
     * @param icon optional leading icon
     * @param weight positive share of remaining width, or [Float.NaN] for natural width
     * @param enabled whether the item accepts activation
     */
    public fun clickableItem(
        onClick: () -> Unit,
        label: String,
        icon: (@Composable () -> Unit)? = null,
        weight: Float = Float.NaN,
        enabled: Boolean = true,
    ) {
        addItem(null, onClick, label, icon, weight, enabled)
    }

    /**
     * Adds a themed toggle button that keeps its checked state when shown as a checkable item in
     * the overflow menu. Activating it from the menu also dismisses the menu.
     *
     * @param checked current checked state
     * @param label text shown in the group and menu
     * @param onCheckedChange callback receiving the proposed checked state
     * @param icon optional leading icon
     * @param weight positive share of remaining width, or [Float.NaN] for natural width
     * @param enabled whether the item accepts activation
     */
    public fun toggleableItem(
        checked: Boolean,
        label: String,
        onCheckedChange: (Boolean) -> Unit,
        icon: (@Composable () -> Unit)? = null,
        weight: Float = Float.NaN,
        enabled: Boolean = true,
    ) {
        addItem(checked, { onCheckedChange(!checked) }, label, icon, weight, enabled)
    }

    private fun addItem(
        checked: Boolean?,
        onClick: () -> Unit,
        label: String,
        icon: (@Composable () -> Unit)? = null,
        weight: Float = Float.NaN,
        enabled: Boolean = true,
    ) {
        require(weight > 0f || weight.isNaN()) {
            "invalid weight $weight; must be greater than zero or Float.NaN"
        }
        delegate.customItem(
            buttonGroupContent = {
                val source = remember { MutableInteractionSource() }
                val padding =
                    if (icon != null) MaterialButtonDefaults.ButtonWithIconContentPadding
                    else MaterialButtonDefaults.ContentPadding
                val layoutDirection = LocalLayoutDirection.current
                val modifier =
                    with(delegate) {
                        Modifier.animateWidth(
                                source,
                                padding.calculateEndPadding(layoutDirection),
                            )
                            .then(
                                if (weight.isNaN()) Modifier
                                else Modifier.weight(weight.coerceAtMost(Float.MAX_VALUE)),
                            )
                    }
                val content: @Composable RowScope.() -> Unit = {
                    icon?.let {
                        it()
                        Spacer(Modifier.size(MaterialButtonDefaults.IconSpacing))
                    }
                    Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                }
                if (checked == null)
                    Button(
                        onClick,
                        modifier,
                        enabled,
                        contentPadding = padding,
                        interactionSource = source,
                        content = content,
                    )
                else
                    ToggleButton(
                        checked,
                        { onClick() },
                        modifier = modifier,
                        enabled = enabled,
                        contentPadding = padding,
                        interactionSource = source,
                        content = content,
                    )
            },
            menuContent = { state ->
                val activate = {
                    onClick()
                    state.dismiss()
                }
                if (checked == null) {
                    MaterialDropdownMenuItem(
                        shape = MenuDefaults.standaloneItemShape,
                        text = { Text(label) },
                        leadingIcon = icon,
                        enabled = enabled,
                        onClick = activate,
                    )
                } else {
                    CheckableDropdownMenuItem(
                        checked = checked,
                        onCheckedChange = { activate() },
                        text = { Text(label) },
                        shapes = MenuDefaults.itemShapes(),
                        leadingIcon = icon,
                        enabled = enabled,
                    )
                }
            },
        )
    }
}

/** Provides theme-aware shapes and an overflow control for expressive button groups. */
public object ButtonGroupDefaults {
    /**
     * Resolves the shapes for the leading button in a connected group. By default the outer corners
     * follow the extended theme and the inner corners follow Material.
     *
     * @param shape resting shape override
     * @param pressedShape pressed shape override
     * @param checkedShape checked shape override, defaulting to the extended full shape
     */
    @Composable
    public fun connectedLeadingButtonShapes(
        shape: Shape? = null,
        pressedShape: Shape? = null,
        checkedShape: Shape? = null,
    ): ToggleButtonShapes {
        val upstream = MaterialButtonGroupDefaults.connectedLeadingButtonShapes()
        return upstream.copy(
            shape = shape ?: themedConnectedShape(upstream.shape, true),
            pressedShape = pressedShape ?: themedConnectedShape(upstream.pressedShape, true),
            checkedShape = resolvedFullShape(checkedShape),
        )
    }

    /**
     * Resolves the shapes for a middle button in a connected group. By default the resting and
     * pressed corners follow Material and use the extended theme's shape factory.
     *
     * @param shape resting shape override
     * @param pressedShape pressed shape override
     * @param checkedShape checked shape override, defaulting to the extended full shape
     */
    @Composable
    public fun connectedMiddleButtonShapes(
        shape: Shape? = null,
        pressedShape: Shape? = null,
        checkedShape: Shape? = null,
    ): ToggleButtonShapes {
        val upstream = MaterialButtonGroupDefaults.connectedMiddleButtonShapes()
        return upstream.copy(
            shape = shape ?: themedConnectedShape(upstream.shape, null),
            pressedShape = pressedShape ?: themedConnectedShape(upstream.pressedShape, null),
            checkedShape = resolvedFullShape(checkedShape),
        )
    }

    /**
     * Resolves the shapes for the trailing button in a connected group. By default the outer
     * corners follow the extended theme and the inner corners follow Material.
     *
     * @param shape resting shape override
     * @param pressedShape pressed shape override
     * @param checkedShape checked shape override, defaulting to the extended full shape
     */
    @Composable
    public fun connectedTrailingButtonShapes(
        shape: Shape? = null,
        pressedShape: Shape? = null,
        checkedShape: Shape? = null,
    ): ToggleButtonShapes {
        val upstream = MaterialButtonGroupDefaults.connectedTrailingButtonShapes()
        return upstream.copy(
            shape = shape ?: themedConnectedShape(upstream.shape, false),
            pressedShape = pressedShape ?: themedConnectedShape(upstream.pressedShape, false),
            checkedShape = resolvedFullShape(checkedShape),
        )
    }

    /**
     * Opens the overflow menu of a [ButtonGroup] using a filled icon button. The container uses the
     * extended full shape by default.
     *
     * @param menuState the [ButtonGroupMenuState] used to present and dismiss the overflow menu
     * @param modifier the [Modifier] applied to the overflow indicator
     * @param enabled whether the button accepts input. When disabled, the button appears disabled
     *   and exposes its disabled state to accessibility services.
     * @param shape the shape of the button's container
     * @param colors the colors used for the button in each state. See
     *   [IconButtonDefaults.filledIconButtonColors].
     * @param interactionSource an optional hoisted [MutableInteractionSource] for observing and
     *   emitting interactions, including when previewing the button's states. With a null source,
     *   the button handles its interactions internally.
     */
    @Composable
    public fun OverflowIndicator(
        menuState: ButtonGroupMenuState,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        shape: Shape = MaterialTheme.extended.shapes.full,
        colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(),
        interactionSource: MutableInteractionSource? = null,
    ): Unit =
        MaterialButtonGroupDefaults.OverflowIndicator(
            menuState = menuState,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            colors = colors,
            interactionSource = interactionSource,
        )
}

@Composable
private fun themedConnectedShape(shape: Shape, leading: Boolean?): Shape {
    (val factory, val full) = MaterialTheme.extended.shapes
    val cornerBasedFull = full as? CornerBasedShape
    return if (shape is CornerBasedShape)
        factory.logical(
            if (leading == true) cornerBasedFull?.topStart ?: shape.topStart else shape.topStart,
            if (leading == false) cornerBasedFull?.topEnd ?: shape.topEnd else shape.topEnd,
            if (leading == false) cornerBasedFull?.bottomEnd ?: shape.bottomEnd
            else shape.bottomEnd,
            if (leading == true) cornerBasedFull?.bottomStart ?: shape.bottomStart
            else shape.bottomStart,
        )
    else full
}
