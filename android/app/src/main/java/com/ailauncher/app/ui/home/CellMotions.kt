package com.ailauncher.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import com.ailauncher.app.domain.home.HomeItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** v20: remembers where each item of a grid was, so one whose place changes travels there. */
internal class CellMotions(
    private val scope: CoroutineScope,
) {
    private class Known(
        val item: HomeItem,
        var target: Offset,
    ) {
        var way: Animatable<Offset, AnimationVector2D>? = null
    }

    private val known = mutableMapOf<Long, Known>()
    private var gridSize = IntSize.Zero
    private var wasEditing = false
    private var arrived by mutableIntStateOf(0)

    fun place(
        items: List<HomeItem>,
        size: IntSize,
        cell: Size,
        editing: Boolean,
        travels: (HomeItem) -> Boolean,
    ): List<(() -> Offset)?> {
        arrived
        val sameGrid = size == gridSize || editing != wasEditing
        gridSize = size
        wasEditing = editing
        known.keys.retainAll(items.mapTo(HashSet()) { it.id })
        return items.map { item ->
            val target = Offset(item.x * cell.width, item.y * cell.height)
            val was = known[item.id]?.takeIf { it.item.spanX == item.spanX && it.item.spanY == item.spanY }
            if (was == null || !sameGrid || !travels(item)) {
                known[item.id] = Known(item, target)
                return@map null
            }
            if (was.target != target) travel(was, target)
            was.way?.let { way -> { way.value - target } }
        }
    }

    private fun travel(
        item: Known,
        target: Offset,
    ) {
        val way = item.way ?: Animatable(item.target, Offset.VectorConverter, Offset.VisibilityThreshold)
        item.way = way
        item.target = target
        scope.launch {
            way.animateTo(target, spring(0.9f, 700f, Offset.VisibilityThreshold))
            item.way = null
            arrived++
        }
    }
}
