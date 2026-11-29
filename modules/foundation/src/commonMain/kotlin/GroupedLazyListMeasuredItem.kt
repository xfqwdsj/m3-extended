/*
 * Copyright 2020 The Android Open Source Project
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

import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed

internal interface GroupedLazyLayoutMeasuredItem {
    val index: Int
    val key: Any
    val placeables: List<Placeable>
    val horizontalAxisSize: Int
    val verticalAxisSize: Int
    val horizontalAxisSpacing: Int
    val verticalAxisSpacing: Int
    val constraints: Constraints
    val lane: Int
    val span: Int

    fun getOffset(placeableIndex: Int): IntOffset

    fun position(
        horizontalAxisOffset: Int,
        verticalAxisOffset: Int,
        layoutWidth: Int,
        layoutHeight: Int,
    )

    fun makeNonScrollable()

    fun getParentData(index: Int): Any?
}

/** One measured item of a grouped lazy list. Multiple placeables may result from a single item. */
internal class GroupedLazyListMeasuredItem(
    override val index: Int,
    override val placeables: List<Placeable>,
    private val isVertical: Boolean,
    private val horizontalAlignment: Alignment.Horizontal?,
    private val verticalAlignment: Alignment.Vertical?,
    private val layoutDirection: LayoutDirection,
    private val reverseLayout: Boolean,
    private val beforeContentPadding: Int,
    private val afterContentPadding: Int,
    private val spacingAfter: Int,
    private val visualOffset: IntOffset,
    override val key: Any,
    override val contentType: Any?,
    override val groupIndex: Int,
    override val isStickyHeader: Boolean,
    private val animator: GroupedLazyLayoutItemAnimator,
    override val constraints: Constraints,
) : GroupedLazyListItemInfo, GroupedLazyLayoutMeasuredItem {
    override var offset: Int = 0
        private set

    override val size: Int
    override val lane: Int = 0
    override val span: Int = 1
    override val horizontalAxisSize: Int
    override val verticalAxisSize: Int
    override val horizontalAxisSpacing: Int
    override val verticalAxisSpacing: Int
    val crossAxisSize: Int
    var nonScrollableItem: Boolean = false

    private var mainAxisLayoutSize: Int = Unset
    private var minMainAxisOffset: Int = 0
    private var maxMainAxisOffset: Int = 0
    private val placeableOffsets: IntArray

    init {
        var mainAxisSize = 0
        var maxCrossAxis = 0
        placeables.fastForEach {
            mainAxisSize += if (isVertical) it.height else it.width
            maxCrossAxis = maxOf(maxCrossAxis, if (!isVertical) it.height else it.width)
        }
        size = mainAxisSize
        crossAxisSize = maxCrossAxis
        placeableOffsets = IntArray(placeables.size * 2)
        if (isVertical) {
            verticalAxisSpacing = spacingAfter
            verticalAxisSize = size
            horizontalAxisSize = crossAxisSize
            horizontalAxisSpacing = 0
        } else {
            verticalAxisSpacing = 0
            verticalAxisSize = crossAxisSize
            horizontalAxisSize = size
            horizontalAxisSpacing = spacingAfter
        }
    }

    val mainAxisSizeWithSpacings: Int
        get() = (size + spacingAfter).coerceAtLeast(0)

    override fun getParentData(index: Int) = placeables[index].parentData

    override fun position(
        horizontalAxisOffset: Int,
        verticalAxisOffset: Int,
        layoutWidth: Int,
        layoutHeight: Int,
    ) {
        position(
            mainAxisOffset = horizontalAxisOffset,
            layoutWidth = layoutWidth,
            layoutHeight = layoutHeight,
        )
    }

    override fun makeNonScrollable() {
        nonScrollableItem = true
    }

    fun position(mainAxisOffset: Int, layoutWidth: Int, layoutHeight: Int) {
        offset = mainAxisOffset
        mainAxisLayoutSize = if (isVertical) layoutHeight else layoutWidth
        @Suppress("NAME_SHADOWING") var mainAxisOffset = mainAxisOffset
        placeables.fastForEachIndexed { index, placeable ->
            val indexInArray = index * 2
            if (isVertical) {
                placeableOffsets[indexInArray] =
                    requireNotNull(horizontalAlignment) {
                            "null horizontalAlignment when isVertical == true"
                        }
                        .align(placeable.width, layoutWidth, layoutDirection)
                placeableOffsets[indexInArray + 1] = mainAxisOffset
                mainAxisOffset += placeable.height
            } else {
                placeableOffsets[indexInArray] = mainAxisOffset
                placeableOffsets[indexInArray + 1] =
                    requireNotNull(verticalAlignment) {
                            "null verticalAlignment when isVertical == false"
                        }
                        .align(placeable.height, layoutHeight)
                mainAxisOffset += placeable.width
            }
        }
        minMainAxisOffset = -beforeContentPadding
        maxMainAxisOffset = mainAxisLayoutSize + afterContentPadding
    }

    fun updateMainAxisLayoutSize(mainAxisLayoutSize: Int) {
        this.mainAxisLayoutSize = mainAxisLayoutSize
        maxMainAxisOffset = mainAxisLayoutSize + afterContentPadding
    }

    override fun getOffset(placeableIndex: Int) =
        if (placeableIndex == 0 && placeables.isEmpty()) {
            if (isVertical) IntOffset(0, offset) else IntOffset(offset, 0)
        } else {
            IntOffset(
                placeableOffsets[placeableIndex * 2],
                placeableOffsets[placeableIndex * 2 + 1],
            )
        }

    fun applyScrollDelta(delta: Int, updateAnimations: Boolean) {
        if (nonScrollableItem) return
        offset += delta
        repeat(placeableOffsets.size) { index ->
            val oddEven = index and 1
            if ((isVertical && oddEven != 0) || (!isVertical && oddEven == 0)) {
                placeableOffsets[index] += delta
            }
        }
        if (updateAnimations) {
            repeat(placeables.size) { index ->
                val animation = animator.getAnimation(key, index)
                if (animation != null) {
                    animation.targetOffset =
                        animation.targetOffset.copy { mainAxis -> mainAxis + delta }
                }
            }
        }
    }

    fun place(scope: Placeable.PlacementScope, isLookingAhead: Boolean) =
        with(scope) {
            require(mainAxisLayoutSize != Unset) { "position() should be called first" }
            repeat(placeables.size) { index ->
                val placeable = placeables[index]
                val minOffset = minMainAxisOffset - placeable.mainAxisSize
                val maxOffset = maxMainAxisOffset
                var offset = getOffset(index)
                val animation = animator.getAnimation(key, index)
                val layer: GraphicsLayer?
                if (animation != null) {
                    if (isLookingAhead) {
                        animation.lookaheadOffset = offset
                    } else {
                        val targetOffset =
                            if (
                                animation.lookaheadOffset !=
                                    GroupedLazyLayoutItemAnimation.NotInitialized
                            ) {
                                animation.lookaheadOffset
                            } else {
                                offset
                            }
                        val animatedOffset = targetOffset + animation.placementDelta
                        if (
                            (targetOffset.mainAxis <= minOffset &&
                                animatedOffset.mainAxis <= minOffset) ||
                                (targetOffset.mainAxis >= maxOffset &&
                                    animatedOffset.mainAxis >= maxOffset)
                        ) {
                            animation.cancelPlacementAnimation()
                        }
                        offset = animatedOffset
                    }
                    layer = animation.layer
                } else {
                    layer = null
                }
                if (reverseLayout) {
                    offset = offset.copy { mainAxisOffset ->
                        mainAxisLayoutSize - mainAxisOffset - placeable.mainAxisSize
                    }
                }
                offset += visualOffset
                if (!isLookingAhead) {
                    animation?.placementOffset =
                        if (!isVertical && layoutDirection == LayoutDirection.Rtl) {
                            offset.copy { mainAxisOffset ->
                                (mainAxisLayoutSize + beforeContentPadding + afterContentPadding) -
                                    mainAxisOffset -
                                    placeable.mainAxisSize
                            }
                        } else {
                            offset
                        }
                }
                if (isVertical) {
                    if (layer != null) placeable.placeWithLayer(offset, layer)
                    else placeable.placeWithLayer(offset)
                } else {
                    if (layer != null) placeable.placeRelativeWithLayer(offset, layer)
                    else placeable.placeRelativeWithLayer(offset)
                }
            }
        }

    private val IntOffset.mainAxis
        get() = if (isVertical) y else x

    private val Placeable.mainAxisSize
        get() = if (isVertical) height else width

    private inline fun IntOffset.copy(mainAxisMap: (Int) -> Int): IntOffset =
        if (isVertical) IntOffset(x, mainAxisMap(y)) else IntOffset(mainAxisMap(x), y)
}

private const val Unset = Int.MIN_VALUE
