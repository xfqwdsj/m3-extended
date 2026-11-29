/*
 * Copyright 2021 The Android Open Source Project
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

package top.ltfan.m3x.compose.foundation

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.fastRoundToInt

internal class GroupedLazyParentSizeModifier(
    private val fraction: Float,
    private val width: State<Int>?,
    private val height: State<Int>?,
    private val inspectorName: String,
) : ModifierNodeElement<GroupedLazyParentSizeNode>() {
    override fun create(): GroupedLazyParentSizeNode =
        GroupedLazyParentSizeNode(fraction, width, height)

    override fun update(node: GroupedLazyParentSizeNode) {
        node.fraction = fraction
        node.width = width
        node.height = height
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GroupedLazyParentSizeModifier) return false
        return fraction == other.fraction && width == other.width && height == other.height
    }

    override fun hashCode(): Int {
        var result = width.hashCode()
        result = 31 * result + height.hashCode()
        return 31 * result + fraction.hashCode()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = inspectorName
        value = fraction
    }
}

internal class GroupedLazyParentSizeNode(
    var fraction: Float,
    var width: State<Int>?,
    var height: State<Int>?,
) : LayoutModifierNode, Modifier.Node() {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val resolvedWidth =
            width?.let {
                if (it.value != Constraints.Infinity) {
                    (it.value * fraction).fastRoundToInt()
                } else {
                    Constraints.Infinity
                }
            } ?: Constraints.Infinity
        val resolvedHeight =
            height?.let {
                if (it.value != Constraints.Infinity) {
                    (it.value * fraction).fastRoundToInt()
                } else {
                    Constraints.Infinity
                }
            } ?: Constraints.Infinity
        val childConstraints =
            Constraints(
                minWidth =
                    if (resolvedWidth != Constraints.Infinity) resolvedWidth
                    else constraints.minWidth,
                minHeight =
                    if (resolvedHeight != Constraints.Infinity) resolvedHeight
                    else constraints.minHeight,
                maxWidth =
                    if (resolvedWidth != Constraints.Infinity) resolvedWidth
                    else constraints.maxWidth,
                maxHeight =
                    if (resolvedHeight != Constraints.Infinity) resolvedHeight
                    else constraints.maxHeight,
            )
        val placeable = measurable.measure(childConstraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
